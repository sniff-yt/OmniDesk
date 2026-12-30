package com.omnidesk.app.qemu.vnc

import android.graphics.Bitmap
import android.net.LocalSocket
import android.net.LocalSocketAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

sealed interface VncState {
    data object Disconnected : VncState
    data class Connecting(val host: String, val port: Int) : VncState
    data class Connected(val desktopName: String, val width: Int, val height: Int) : VncState
    data class Error(val message: String) : VncState
}

/**
 * Internal pure-Kotlin display transport client supporting both private local Unix
 * domain sockets (for embedded in-app QEMU with zero open TCP ports) and loopback TCP.
 */
class RfbClient(
    private val onLog: (String) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val framebufferLock = Any()

    private var connectionJob: Job? = null
    private var transportCloseable: Closeable? = null
    private var socketClosedCheck: () -> Boolean = { true }
    private var output: DataOutputStream? = null

    private var width = 0
    private var height = 0
    private var pixelBuffer = IntArray(0)
    private var bitmap: Bitmap? = null

    private val _state = MutableStateFlow<VncState>(VncState.Disconnected)
    val state: StateFlow<VncState> = _state.asStateFlow()

    private val _frameVersion = MutableStateFlow(0L)
    val frameVersion: StateFlow<Long> = _frameVersion.asStateFlow()

    val currentWidth: Int get() = synchronized(framebufferLock) { width }
    val currentHeight: Int get() = synchronized(framebufferLock) { height }

    fun withBitmap(block: (Bitmap) -> Unit) {
        synchronized(framebufferLock) {
            val bmp = bitmap ?: return
            if (!bmp.isRecycled) {
                block(bmp)
            }
        }
    }

    /**
     * Connects to QEMU's private filesystem Unix socket inside the app sandbox.
     * No network port is opened and no external viewer is required.
     */
    fun connectUnixSocket(socketPath: String, password: String = "") {
        disconnect()
        _state.value = VncState.Connecting("local", 0)
        onLog("Attaching embedded display pipe: $socketPath")

        connectionJob = scope.launch {
            try {
                val local = LocalSocket(LocalSocket.SOCKET_STREAM)
                local.connect(LocalSocketAddress(socketPath, LocalSocketAddress.Namespace.FILESYSTEM))
                transportCloseable = local
                socketClosedCheck = { !local.isConnected }
                runSession(local.inputStream, local.outputStream, password) {
                    runCatching { local.soTimeout = 0 }
                }
            } catch (e: Exception) {
                if (_state.value !is VncState.Disconnected) {
                    val msg = e.message ?: e::class.java.simpleName
                    _state.value = VncState.Error(msg)
                    onLog("Display pipe error: $msg")
                }
            } finally {
                closeSocketQuietly()
            }
        }
    }

    fun connect(host: String, port: Int, password: String = "") {
        disconnect()
        _state.value = VncState.Connecting(host, port)
        onLog("Connecting display to $host:$port...")

        connectionJob = scope.launch {
            try {
                val sock = Socket()
                sock.tcpNoDelay = true
                sock.connect(InetSocketAddress(host, port), 5000)
                sock.soTimeout = 15000
                transportCloseable = sock
                socketClosedCheck = { sock.isClosed }
                runSession(sock.getInputStream(), sock.getOutputStream(), password) {
                    sock.soTimeout = 0
                }
            } catch (e: Exception) {
                if (_state.value !is VncState.Disconnected) {
                    val msg = e.message ?: e::class.java.simpleName
                    _state.value = VncState.Error(msg)
                    onLog("Display error: $msg")
                }
            } finally {
                closeSocketQuietly()
            }
        }
    }

    private suspend fun runSession(
        rawIn: InputStream,
        rawOut: OutputStream,
        password: String,
        onStreamActive: () -> Unit,
    ) {
        val input = DataInputStream(BufferedInputStream(rawIn, 65536))
        val out = DataOutputStream(BufferedOutputStream(rawOut, 16384))
        output = out

        val negotiatedVersion = performProtocolHandshake(input, out)
        performSecurityHandshake(input, out, negotiatedVersion, password)

        // ClientInit (shared = 1)
        out.writeByte(1)
        out.flush()

        // ServerInit
        val initWidth = input.readUnsignedShort()
        val initHeight = input.readUnsignedShort()
        input.skipBytes(16) // Server pixel format (we override below)
        val nameLen = input.readInt().coerceIn(0, 1024)
        val nameBytes = ByteArray(nameLen)
        input.readFully(nameBytes)
        val desktopName = String(nameBytes, Charsets.UTF_8).ifBlank { "VM Display" }

        allocateFramebuffer(initWidth.coerceAtLeast(1), initHeight.coerceAtLeast(1))
        sendSetPixelFormat(out)
        sendSetEncodings(out)

        _state.value = VncState.Connected(desktopName, width, height)
        onLog("Display attached: $desktopName (${width}x$height)")

        // Request first full framebuffer
        sendFramebufferUpdateRequest(out, incremental = false)
        onStreamActive()

        // Main framebuffer loop
        while (!socketClosedCheck()) {
            val msgType = input.readUnsignedByte()
            when (msgType) {
                0 -> { // FramebufferUpdate
                    input.readUnsignedByte() // padding
                    val rectCount = input.readUnsignedShort()
                    for (i in 0 until rectCount) {
                        val rx = input.readUnsignedShort()
                        val ry = input.readUnsignedShort()
                        val rw = input.readUnsignedShort()
                        val rh = input.readUnsignedShort()
                        val encoding = input.readInt()
                        handleRectangle(input, rx, ry, rw, rh, encoding)
                    }
                    synchronized(framebufferLock) {
                        bitmap?.setPixels(pixelBuffer, 0, width, 0, 0, width, height)
                    }
                    _frameVersion.value += 1L
                    if (_state.value is VncState.Connected) {
                        _state.value = VncState.Connected(desktopName, currentWidth, currentHeight)
                    }
                    writeMutex.withLock {
                        sendFramebufferUpdateRequest(out, incremental = true)
                    }
                }
                1 -> { // SetColorMapEntries
                    input.skipBytes(3)
                    val count = input.readUnsignedShort()
                    input.skipBytes(count * 6)
                }
                2 -> { /* Bell */ }
                3 -> { // ServerCutText
                    input.skipBytes(3)
                    val textLen = input.readInt().coerceIn(0, 1024 * 1024)
                    input.skipBytes(textLen)
                }
                else -> {
                    onLog("Unhandled display message type: $msgType")
                    break
                }
            }
        }
    }

    fun disconnect() {
        _state.value = VncState.Disconnected
        connectionJob?.cancel()
        connectionJob = null
        closeSocketQuietly()
    }

    fun requestFullRefresh() {
        val out = output ?: return
        scope.launch {
            runCatching {
                writeMutex.withLock {
                    sendFramebufferUpdateRequest(out, incremental = false)
                }
            }
        }
    }

    fun sendPointer(x: Int, y: Int, buttonMask: Int) {
        val out = output ?: return
        val w = currentWidth
        val h = currentHeight
        if (w <= 0 || h <= 0) return
        val clampedX = x.coerceIn(0, w - 1)
        val clampedY = y.coerceIn(0, h - 1)
        scope.launch {
            runCatching {
                writeMutex.withLock {
                    writePointerLocked(out, clampedX, clampedY, buttonMask)
                }
            }
        }
    }

    /**
     * Moves pointer to (x, y), pauses briefly so relative PS/2 guests settle,
     * then sends button-down + hold + button-up sequentially under writeMutex.
     */
    fun sendClick(x: Int, y: Int, buttonMask: Int = 1) {
        val out = output ?: return
        val w = currentWidth
        val h = currentHeight
        if (w <= 0 || h <= 0) return
        val clampedX = x.coerceIn(0, w - 1)
        val clampedY = y.coerceIn(0, h - 1)
        scope.launch {
            runCatching {
                writeMutex.withLock {
                    writePointerLocked(out, clampedX, clampedY, 0)
                    kotlinx.coroutines.delay(22)
                    writePointerLocked(out, clampedX, clampedY, buttonMask)
                    kotlinx.coroutines.delay(38)
                    writePointerLocked(out, clampedX, clampedY, 0)
                }
            }
        }
    }

    fun sendRightClick(x: Int, y: Int) = sendClick(x, y, buttonMask = 4)

    fun sendDoubleClick(x: Int, y: Int) {
        val out = output ?: return
        val w = currentWidth
        val h = currentHeight
        if (w <= 0 || h <= 0) return
        val clampedX = x.coerceIn(0, w - 1)
        val clampedY = y.coerceIn(0, h - 1)
        scope.launch {
            runCatching {
                writeMutex.withLock {
                    writePointerLocked(out, clampedX, clampedY, 0)
                    kotlinx.coroutines.delay(22)
                    writePointerLocked(out, clampedX, clampedY, 1)
                    kotlinx.coroutines.delay(32)
                    writePointerLocked(out, clampedX, clampedY, 0)
                    kotlinx.coroutines.delay(65)
                    writePointerLocked(out, clampedX, clampedY, 1)
                    kotlinx.coroutines.delay(32)
                    writePointerLocked(out, clampedX, clampedY, 0)
                }
            }
        }
    }

    private fun writePointerLocked(out: DataOutputStream, x: Int, y: Int, buttonMask: Int) {
        out.writeByte(5) // PointerEvent
        out.writeByte(buttonMask and 0xFF)
        out.writeShort(x)
        out.writeShort(y)
        out.flush()
    }

    fun sendKey(keysym: Int, down: Boolean) {
        val out = output ?: return
        scope.launch {
            runCatching {
                writeMutex.withLock {
                    out.writeByte(4) // KeyEvent
                    out.writeByte(if (down) 1 else 0)
                    out.writeShort(0) // padding
                    out.writeInt(keysym)
                    out.flush()
                }
            }
        }
    }

    fun sendKeyTap(keysym: Int) {
        scope.launch {
            runCatching {
                writeMutex.withLock {
                    val out = output ?: return@withLock
                    writeKeyLocked(out, keysym, true)
                    out.flush()
                    kotlinx.coroutines.delay(25)
                    writeKeyLocked(out, keysym, false)
                    out.flush()
                }
            }
        }
    }

    fun sendKeyCombo(vararg keysyms: Int) {
        scope.launch {
            runCatching {
                writeMutex.withLock {
                    val out = output ?: return@withLock
                    keysyms.forEach { ks -> writeKeyLocked(out, ks, true) }
                    out.flush()
                    kotlinx.coroutines.delay(25)
                    keysyms.reversed().forEach { ks -> writeKeyLocked(out, ks, false) }
                    out.flush()
                }
            }
        }
    }

    fun sendText(text: String) {
        scope.launch {
            runCatching {
                writeMutex.withLock {
                    val out = output ?: return@withLock
                    for (ch in text) {
                        val ks = X11Keysyms.fromChar(ch)
                        val needsShift = DisplayKeyMapper.needsShift(ch)
                        if (needsShift) {
                            writeKeyLocked(out, X11Keysyms.SHIFT_L, true)
                            out.flush()
                            kotlinx.coroutines.delay(10)
                        }
                        writeKeyLocked(out, ks, true)
                        out.flush()
                        kotlinx.coroutines.delay(18)
                        writeKeyLocked(out, ks, false)
                        out.flush()
                        if (needsShift) {
                            kotlinx.coroutines.delay(10)
                            writeKeyLocked(out, X11Keysyms.SHIFT_L, false)
                            out.flush()
                        }
                        kotlinx.coroutines.delay(15)
                    }
                }
            }
        }
    }

    private fun writeKeyLocked(out: DataOutputStream, keysym: Int, down: Boolean) {
        out.writeByte(4)
        out.writeByte(if (down) 1 else 0)
        out.writeShort(0)
        out.writeInt(keysym)
    }

    private fun performProtocolHandshake(input: DataInputStream, out: DataOutputStream): Int {
        val versionBytes = ByteArray(12)
        input.readFully(versionBytes)
        val serverVersion = String(versionBytes, Charsets.US_ASCII)
        val negotiated = when {
            serverVersion.startsWith("RFB 003.008") -> {
                out.write("RFB 003.008\n".toByteArray(Charsets.US_ASCII))
                38
            }
            serverVersion.startsWith("RFB 003.007") -> {
                out.write("RFB 003.007\n".toByteArray(Charsets.US_ASCII))
                37
            }
            else -> {
                out.write("RFB 003.003\n".toByteArray(Charsets.US_ASCII))
                33
            }
        }
        out.flush()
        return negotiated
    }

    private fun performSecurityHandshake(
        input: DataInputStream,
        out: DataOutputStream,
        version: Int,
        password: String,
    ) {
        val selectedType: Int = if (version >= 37) {
            val count = input.readUnsignedByte()
            if (count == 0) {
                val reason = readReasonString(input)
                throw IllegalStateException("VNC rejected connection: $reason")
            }
            val types = ByteArray(count)
            input.readFully(types)
            val chosen = when {
                types.any { it.toInt() == 1 } -> 1 // None
                types.any { it.toInt() == 2 } -> 2 // VNC Auth
                else -> throw IllegalStateException("Unsupported VNC security types: ${types.joinToString()}")
            }
            out.writeByte(chosen)
            out.flush()
            chosen
        } else {
            val type = input.readInt()
            if (type == 0) {
                val reason = readReasonString(input)
                throw IllegalStateException("VNC rejected connection: $reason")
            }
            type
        }

        if (selectedType == 2) {
            val challenge = ByteArray(16)
            input.readFully(challenge)
            out.write(encryptVncChallenge(challenge, password))
            out.flush()
        }

        if (version == 38 || selectedType == 2) {
            val result = input.readInt()
            if (result != 0) {
                val reason = if (version >= 38) readReasonString(input) else "Authentication failed"
                throw IllegalStateException(reason)
            }
        }
    }

    private fun sendSetPixelFormat(out: DataOutputStream) {
        out.writeByte(0) // SetPixelFormat
        out.writeByte(0)
        out.writeByte(0)
        out.writeByte(0)
        // 32bpp little-endian RGBX
        out.writeByte(32) // bits-per-pixel
        out.writeByte(24) // depth
        out.writeByte(0)  // big-endian-flag (little endian)
        out.writeByte(1)  // true-color-flag
        out.writeShort(255) // red-max
        out.writeShort(255) // green-max
        out.writeShort(255) // blue-max
        out.writeByte(16) // red-shift
        out.writeByte(8)  // green-shift
        out.writeByte(0)  // blue-shift
        out.writeByte(0)
        out.writeByte(0)
        out.writeByte(0)
        out.flush()
    }

    private fun sendSetEncodings(out: DataOutputStream) {
        val encodings = intArrayOf(
            ENCODING_COPYRECT,
            ENCODING_RAW,
            ENCODING_DESKTOP_SIZE,
        )
        out.writeByte(2) // SetEncodings
        out.writeByte(0) // padding
        out.writeShort(encodings.size)
        encodings.forEach { out.writeInt(it) }
        out.flush()
    }

    private fun sendFramebufferUpdateRequest(out: DataOutputStream, incremental: Boolean) {
        val w = currentWidth
        val h = currentHeight
        if (w <= 0 || h <= 0) return
        out.writeByte(3) // FramebufferUpdateRequest
        out.writeByte(if (incremental) 1 else 0)
        out.writeShort(0)
        out.writeShort(0)
        out.writeShort(w)
        out.writeShort(h)
        out.flush()
    }

    private fun handleRectangle(
        input: DataInputStream,
        rx: Int,
        ry: Int,
        rw: Int,
        rh: Int,
        encoding: Int,
    ) {
        when (encoding) {
            ENCODING_DESKTOP_SIZE -> {
                if (rw > 0 && rh > 0) {
                    allocateFramebuffer(rw, rh)
                    onLog("Display resized to ${rw}x$rh")
                }
            }
            ENCODING_RAW -> {
                val byteCount = rw * rh * 4
                val raw = ByteArray(byteCount)
                input.readFully(raw)
                synchronized(framebufferLock) {
                    var src = 0
                    for (y in ry until (ry + rh)) {
                        if (y < 0 || y >= height) {
                            src += rw * 4
                            continue
                        }
                        val rowOffset = y * width
                        for (x in rx until (rx + rw)) {
                            if (x in 0 until width) {
                                val b = raw[src].toInt() and 0xFF
                                val g = raw[src + 1].toInt() and 0xFF
                                val r = raw[src + 2].toInt() and 0xFF
                                pixelBuffer[rowOffset + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                            }
                            src += 4
                        }
                    }
                }
            }
            ENCODING_COPYRECT -> {
                val srcX = input.readUnsignedShort()
                val srcY = input.readUnsignedShort()
                synchronized(framebufferLock) {
                    val temp = IntArray(rw * rh)
                    for (row in 0 until rh) {
                        val sy = srcY + row
                        if (sy in 0 until height && srcX in 0 until width) {
                            val copyLen = minOf(rw, width - srcX)
                            System.arraycopy(pixelBuffer, sy * width + srcX, temp, row * rw, copyLen)
                        }
                    }
                    for (row in 0 until rh) {
                        val dy = ry + row
                        if (dy in 0 until height && rx in 0 until width) {
                            val copyLen = minOf(rw, width - rx)
                            System.arraycopy(temp, row * rw, pixelBuffer, dy * width + rx, copyLen)
                        }
                    }
                }
            }
            else -> throw IllegalStateException("Unsupported RFB encoding: $encoding")
        }
    }

    private fun allocateFramebuffer(newWidth: Int, newHeight: Int) {
        synchronized(framebufferLock) {
            if (width == newWidth && height == newHeight && bitmap != null && !bitmap!!.isRecycled) return
            width = newWidth
            height = newHeight
            pixelBuffer = IntArray(newWidth * newHeight)
            bitmap = Bitmap.createBitmap(newWidth, newHeight, Bitmap.Config.ARGB_8888)
        }
    }

    private fun readReasonString(input: DataInputStream): String {
        val len = input.readInt().coerceIn(0, 1024)
        val buf = ByteArray(len)
        input.readFully(buf)
        return String(buf, Charsets.UTF_8)
    }

    private fun closeSocketQuietly() {
        runCatching { transportCloseable?.close() }
        transportCloseable = null
        socketClosedCheck = { true }
        output = null
    }

    companion object {
        const val ENCODING_RAW = 0
        const val ENCODING_COPYRECT = 1
        const val ENCODING_DESKTOP_SIZE = -223

        /**
         * RFB VNC Authentication reverses the bit order of each byte in the 8-byte DES key.
         */
        fun encryptVncChallenge(challenge: ByteArray, password: String): ByteArray {
            val keyBytes = ByteArray(8)
            val passBytes = password.toByteArray(Charsets.ISO_8859_1)
            for (i in 0 until minOf(8, passBytes.size)) {
                keyBytes[i] = reverseBits(passBytes[i])
            }
            val cipher = Cipher.getInstance("DES/ECB/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "DES"))
            return cipher.doFinal(challenge)
        }

        internal fun reverseBits(value: Byte): Byte {
            var b = value.toInt() and 0xFF
            var reversed = 0
            repeat(8) {
                reversed = (reversed shl 1) or (b and 1)
                b = b shr 1
            }
            return reversed.toByte()
        }
    }
}
