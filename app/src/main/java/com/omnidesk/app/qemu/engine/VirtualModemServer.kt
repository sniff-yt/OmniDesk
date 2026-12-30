package com.omnidesk.app.qemu.engine

import android.net.LocalSocket
import android.net.LocalSocketAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.io.File

/**
 * Pure-Kotlin virtual Hayes 56K AT modem attached to QEMU's COM1 serial port
 * over a private Unix domain socket inside the app sandbox.
 *
 * Lets DOS, Windows 95/98/XP, HyperTerminal, BBS clients, and Dial-Up Networking
 * initialize, query, dial, and hang up a simulated modem cleanly.
 */
class VirtualModemServer(
    private val onLog: (String) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var socket: LocalSocket? = null

    fun start(socketPath: String) {
        stop()
        job = scope.launch {
            var connected = false
            repeat(30) {
                if (!isActive) return@launch
                if (File(socketPath).exists()) {
                    val ok = runCatching {
                        val ls = LocalSocket(LocalSocket.SOCKET_STREAM)
                        ls.connect(LocalSocketAddress(socketPath, LocalSocketAddress.Namespace.FILESYSTEM))
                        socket = ls
                        connected = true
                        onLog("Virtual 56K modem attached on COM1")
                        handleClient(ls)
                    }.isSuccess
                    if (ok || connected) return@launch
                }
                delay(300)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        runCatching { socket?.close() }
        socket = null
    }

    private fun handleClient(ls: LocalSocket) {
        val input = ls.inputStream
        val output = BufferedOutputStream(ls.outputStream, 1024)
        val cmdBuf = StringBuilder()
        var echoOn = true
        var verbose = true
        var quiet = false
        var online = false

        fun writeRaw(text: String) {
            runCatching {
                output.write(text.toByteArray(Charsets.US_ASCII))
                output.flush()
            }
        }

        fun sendResult(verboseText: String, numericCode: String) {
            if (quiet) return
            if (verbose) writeRaw("\r\n$verboseText\r\n") else writeRaw("$numericCode\r")
        }

        val state = ModemState()
        val buf = ByteArray(256)
        while (job?.isActive == true) {
            val n = runCatching { input.read(buf) }.getOrDefault(-1)
            if (n <= 0) break
            for (i in 0 until n) {
                val ch = (buf[i].toInt() and 0xFF).toChar()
                if (online) {
                    cmdBuf.append(ch)
                    if (cmdBuf.endsWith("+++")) {
                        cmdBuf.clear()
                        online = false
                        sendResult("OK", "0")
                    } else if (cmdBuf.length > 16) {
                        cmdBuf.delete(0, cmdBuf.length - 16)
                    }
                    continue
                }
                if (echoOn) {
                    runCatching {
                        output.write(ch.code)
                        output.flush()
                    }
                }
                when (ch) {
                    '\r', '\n' -> {
                        val line = cmdBuf.toString().trim()
                        cmdBuf.clear()
                        if (line.isEmpty()) continue
                        val reply = processAtCommand(line, state)
                        echoOn = state.echoOn
                        verbose = state.verbose
                        quiet = state.quiet
                        online = state.online
                        if (reply.dialNumber != null) {
                            onLog("Dialing ${reply.dialNumber}…")
                            Thread.sleep(350)
                        }
                        if (reply.verboseText.isNotEmpty()) {
                            sendResult(reply.verboseText, reply.numericCode)
                        }
                    }
                    '\b', '\u007F' -> {
                        if (cmdBuf.isNotEmpty()) cmdBuf.deleteCharAt(cmdBuf.length - 1)
                    }
                    else -> {
                        if (cmdBuf.length < 128) cmdBuf.append(ch)
                    }
                }
            }
        }
    }

    data class ModemState(
        var echoOn: Boolean = true,
        var verbose: Boolean = true,
        var quiet: Boolean = false,
        var online: Boolean = false,
    )

    data class AtReply(
        val verboseText: String,
        val numericCode: String,
        val dialNumber: String? = null,
    )

    companion object {
        /**
         * Pure Hayes AT command interpreter (directly unit-testable).
         */
        fun processAtCommand(rawLine: String, state: ModemState): AtReply {
            val upper = rawLine.trim().uppercase()
            if (!upper.startsWith("AT")) {
                return AtReply("ERROR", "4")
            }
            val body = upper.removePrefix("AT")
            if (body.isEmpty()) {
                return AtReply("OK", "0")
            }
            return when {
                body.startsWith("Z") -> {
                    state.echoOn = true
                    state.verbose = true
                    state.quiet = false
                    state.online = false
                    AtReply("OK", "0")
                }
                body.startsWith("DT") || body.startsWith("DP") || body.startsWith("D") -> {
                    val number = body.removePrefix("DT").removePrefix("DP").removePrefix("D").trim()
                    state.online = true
                    AtReply("CONNECT 57600", "1", dialNumber = number.ifEmpty { "0" })
                }
                body.startsWith("H") -> {
                    state.online = false
                    AtReply("OK", "0")
                }
                body.startsWith("I") -> {
                    AtReply("OmniDesk Virtual 56K Hayes Modem\r\nOK", "0")
                }
                body == "E0" -> {
                    state.echoOn = false
                    AtReply("OK", "0")
                }
                body == "E1" -> {
                    state.echoOn = true
                    AtReply("OK", "0")
                }
                body == "V0" -> {
                    state.verbose = false
                    AtReply("OK", "0")
                }
                body == "V1" -> {
                    state.verbose = true
                    AtReply("OK", "0")
                }
                body == "Q0" -> {
                    state.quiet = false
                    AtReply("OK", "0")
                }
                body == "Q1" -> {
                    state.quiet = true
                    AtReply("", "0")
                }
                // Standard modem init strings used by Windows 95/98/XP Dial-Up Networking
                body.startsWith("&") || body.startsWith("S") || body.startsWith("M") ||
                    body.startsWith("L") || body.startsWith("X") || body.startsWith("N") ||
                    body.startsWith("W") || body.startsWith("E") || body.startsWith("V") ||
                    body.startsWith("Q") -> AtReply("OK", "0")
                else -> AtReply("OK", "0")
            }
        }
    }
}
