package com.omnidesk.app.lan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import com.omnidesk.app.display.DisplayController
import com.omnidesk.app.qemu.vnc.RfbClient
import com.omnidesk.app.qemu.vnc.VncState
import com.omnidesk.app.qemu.vnc.X11Keysyms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

data class LanServerStatus(
    val running: Boolean = false,
    val url: String = "",
    val tvUrl: String = "",
    val ipAddress: String = "127.0.0.1",
    val port: Int = 8080,
    val connectedViewers: Int = 0,
    val framesSent: Long = 0L,
    val error: String? = null,
)

/**
 * Pure-Kotlin embedded HTTP + MJPEG receiver streaming the REAL booted OS framebuffer
 * (Native ARM64 Linux or QEMU Android-x86 / Bliss OS / TinyCore / CorePlus) to:
 * - Any PC/tablet browser (`/`)
 * - 10-foot Smart TV browsers (`/tv` — Google TV, Samsung Tizen, LG webOS, Fire TV, VIDAA, etc.)
 * with D-Pad cursor & remote/keyboard forwarding straight into the live RFB session.
 */
class LanDesktopServer(
    private val displayController: DisplayController,
    private val rfbClientProvider: () -> RfbClient?,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val viewerCount = AtomicInteger(0)
    private var totalFramesSent = 0L

    private val _status = MutableStateFlow(LanServerStatus(ipAddress = detectLocalIp()))
    val status: StateFlow<LanServerStatus> = _status.asStateFlow()

    fun start(preferredPort: Int = 8080) {
        if (_status.value.running) return
        val ip = detectLocalIp()
        val socket = runCatching { ServerSocket(preferredPort) }
            .getOrElse { runCatching { ServerSocket(0) }.getOrNull() }
        if (socket == null) {
            _status.value = LanServerStatus(running = false, ipAddress = ip, error = "Unable to bind local port $preferredPort")
            return
        }
        serverSocket = socket
        val boundPort = socket.localPort
        val baseUrl = "http://$ip:$boundPort"
        _status.value = LanServerStatus(
            running = true,
            url = baseUrl,
            tvUrl = "$baseUrl/tv",
            ipAddress = ip,
            port = boundPort,
            connectedViewers = 0,
            framesSent = totalFramesSent,
        )

        acceptJob = scope.launch {
            while (isActive && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                launch { handleClient(client) }
            }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        viewerCount.set(0)
        _status.value = _status.value.copy(running = false, connectedViewers = 0)
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { sock ->
            runCatching {
                sock.soTimeout = 10_000
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1].substringBefore("?")

                var contentLength = 0
                while (true) {
                    val header = reader.readLine() ?: break
                    if (header.isEmpty()) break
                    if (header.lowercase().startsWith("content-length:")) {
                        contentLength = header.substringAfter(":").trim().toIntOrNull() ?: 0
                    }
                }
                val body = if (contentLength > 0 && contentLength <= 16_384) {
                    val chars = CharArray(contentLength)
                    val read = reader.read(chars, 0, contentLength)
                    if (read > 0) String(chars, 0, read) else ""
                } else {
                    ""
                }

                val out = BufferedOutputStream(sock.getOutputStream())
                when {
                    method == "GET" && path == "/" -> sendHtml(out, buildViewerHtml())
                    method == "GET" && path == "/tv" -> sendHtml(out, buildTvReceiverHtml())
                    method == "GET" && path == "/api/status" -> sendJson(out, buildStatusJson())
                    method == "GET" && path == "/frame.jpg" -> {
                        val jpg = captureJpegFrame()
                        if (jpg != null) sendBytes(out, "image/jpeg", jpg)
                        else sendText(out, "204 No Content", "text/plain", "")
                    }
                    method == "GET" && path == "/stream.mjpeg" -> {
                        sock.soTimeout = 0
                        streamMjpeg(out)
                    }
                    method == "POST" && path == "/input" -> {
                        handleInputPost(body)
                        sendJson(out, JSONObject().put("ok", true).toString())
                    }
                    method == "POST" && path == "/key" -> {
                        handleKeyPost(body)
                        sendJson(out, JSONObject().put("ok", true).toString())
                    }
                    else -> sendText(out, "404 Not Found", "text/plain", "Not Found")
                }
            }
        }
    }

    private suspend fun streamMjpeg(out: BufferedOutputStream) {
        val boundary = "omnideskframe"
        val headers = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: multipart/x-mixed-replace; boundary=$boundary\r\n" +
            "Cache-Control: no-cache, no-store, must-revalidate\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray())
        out.flush()

        val active = viewerCount.incrementAndGet()
        _status.value = _status.value.copy(connectedViewers = active)
        try {
            while (_status.value.running) {
                val frame = captureJpegFrame()
                if (frame != null) {
                    val partHeader = "--$boundary\r\nContent-Type: image/jpeg\r\nContent-Length: ${frame.size}\r\n\r\n"
                    out.write(partHeader.toByteArray())
                    out.write(frame)
                    out.write("\r\n".toByteArray())
                    out.flush()
                    totalFramesSent++
                    if (totalFramesSent % 5L == 0L) {
                        _status.value = _status.value.copy(framesSent = totalFramesSent)
                    }
                }
                delay(110)
            }
        } finally {
            val remaining = viewerCount.decrementAndGet().coerceAtLeast(0)
            _status.value = _status.value.copy(connectedViewers = remaining)
        }
    }

    private fun handleInputPost(body: String) {
        runCatching {
            val json = JSONObject(body)
            val nx = json.optDouble("nx", 0.5).toFloat().coerceIn(0f, 1f)
            val ny = json.optDouble("ny", 0.5).toFloat().coerceIn(0f, 1f)
            val rfb = rfbClientProvider() ?: return
            if (rfb.currentWidth > 0 && rfb.currentHeight > 0) {
                rfb.sendClick((nx * rfb.currentWidth).toInt(), (ny * rfb.currentHeight).toInt(), 1)
            }
        }
    }

    private fun handleKeyPost(body: String) {
        runCatching {
            val rfb = rfbClientProvider() ?: return
            when (JSONObject(body).optString("action")) {
                "ESC" -> rfb.sendKeyTap(X11Keysyms.ESCAPE)
                "SUPER" -> rfb.sendKeyTap(X11Keysyms.SUPER_L)
                "TAB" -> rfb.sendKeyTap(X11Keysyms.TAB)
                "ENTER" -> rfb.sendKeyTap(X11Keysyms.RETURN)
                "CAD" -> rfb.sendKeyCombo(X11Keysyms.CONTROL_L, X11Keysyms.ALT_L, X11Keysyms.DELETE)
            }
        }
    }

    private fun captureJpegFrame(): ByteArray? {
        val rfb = rfbClientProvider()
        if (rfb != null && rfb.state.value is VncState.Connected) {
            var copy: Bitmap? = null
            rfb.withBitmap { src -> copy = src.copy(Bitmap.Config.ARGB_8888, false) }
            if (copy != null) {
                val out = runCatching {
                    val baos = ByteArrayOutputStream()
                    copy!!.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                    baos.toByteArray()
                }.getOrNull()
                copy?.recycle()
                if (out != null) return out
            }
        }
        val bmp: Bitmap = displayController.captureExternalBitmap() ?: renderStandbyFrame()
        return runCatching {
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 78, baos)
            baos.toByteArray()
        }.getOrNull()
    }

    private fun renderStandbyFrame(): Bitmap {
        val w = 960
        val h = 540
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint().apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.parseColor("#0B1020"), Color.parseColor("#1E293B"), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 22f
            textAlign = Paint.Align.CENTER
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            textSize = 19f
            textAlign = Paint.Align.CENTER
        }
        val clock = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        canvas.drawText("OmniDesk Real OS Receiver", w / 2f, h * 0.36f, titlePaint)
        canvas.drawText("${Build.MANUFACTURER} ${Build.MODEL}  ·  $clock", w / 2f, h * 0.48f, accentPaint)
        canvas.drawText("Boot Native Linux (Openbox / XFCE4 / LXQt / MATE)", w / 2f, h * 0.60f, subPaint)
        canvas.drawText("or Rooted Android-x86 / TinyCore in the OS tab to stream live.", w / 2f, h * 0.66f, subPaint)
        canvas.drawText("Remote: D-Pad moves cursor · OK clicks · M = Super · E = Esc", w / 2f, h * 0.80f, accentPaint)
        return bmp
    }

    private fun buildStatusJson(): String {
        val rfb = rfbClientProvider()
        val live = rfb?.state?.value as? VncState.Connected
        return JSONObject()
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("osLive", live != null)
            .put("osName", live?.desktopName ?: "Standby")
            .put("resolution", if (live != null) "${live.width}x${live.height}" else "Standby")
            .put("viewers", _status.value.connectedViewers)
            .toString()
    }

    private fun buildViewerHtml(): String = """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>OmniDesk OS Stream</title>
          <style>
            * { box-sizing: border-box; margin: 0; padding: 0; }
            body { background: #090d16; color: #f8fafc; font-family: system-ui, sans-serif; display: flex; flex-direction: column; height: 100vh; }
            header { display: flex; align-items: center; gap: 10px; padding: 10px 16px; background: #111827; border-bottom: 1px solid #1f2937; flex-wrap: wrap; }
            header h1 { font-size: 14px; font-weight: 600; margin-right: auto; }
            button, a.btn { background: #1e293b; color: #f8fafc; border: 1px solid #334155; border-radius: 999px; padding: 6px 12px; font-size: 12px; cursor: pointer; text-decoration: none; }
            main { flex: 1; display: flex; align-items: center; justify-content: center; overflow: hidden; padding: 12px; }
            img { max-width: 100%; max-height: 100%; border-radius: 10px; cursor: crosshair; background: #0f172a; }
            .hint { font-size: 11px; color: #94a3b8; }
          </style>
        </head>
        <body>
          <header>
            <h1>OmniDesk · Real OS Stream</h1>
            <span class="hint" id="meta">Connecting...</span>
            <button onclick="sendKey('SUPER')">Super</button>
            <button onclick="sendKey('ESC')">Esc</button>
            <button onclick="sendKey('CAD')">Ctrl+Alt+Del</button>
            <a class="btn" href="/tv">TV Mode</a>
            <button onclick="document.documentElement.requestFullscreen?.()">Fullscreen</button>
          </header>
          <main><img id="screen" src="/stream.mjpeg" alt="OmniDesk OS stream" /></main>
          <script>
            const img = document.getElementById('screen');
            img.addEventListener('click', (e) => {
              const r = img.getBoundingClientRect();
              fetch('/input', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ nx: (e.clientX - r.left) / r.width, ny: (e.clientY - r.top) / r.height }) });
            });
            function sendKey(action) {
              fetch('/key', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ action }) });
            }
            async function poll() {
              try {
                const d = await (await fetch('/api/status')).json();
                document.getElementById('meta').textContent = d.device + ' · ' + d.osName + ' · ' + d.resolution + (d.osLive ? ' · LIVE' : '');
              } catch {}
            }
            poll();
            setInterval(poll, 3000);
          </script>
        </body>
        </html>
    """.trimIndent()

    private fun buildTvReceiverHtml(): String = """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>OmniDesk TV</title>
          <style>
            * { box-sizing: border-box; margin: 0; padding: 0; }
            html, body { width: 100%; height: 100%; overflow: hidden; background: #000; font-family: system-ui, sans-serif; }
            #stage { position: relative; width: 100vw; height: 100vh; display: flex; align-items: center; justify-content: center; padding: 1.5vh 1.5vw; }
            #screen { width: 100%; height: 100%; object-fit: contain; cursor: none; }
            #cursor { position: fixed; width: 20px; height: 20px; border-radius: 50%; background: #fff; border: 3px solid #0f172a; box-shadow: 0 0 0 2px #38bdf8; pointer-events: none; transform: translate(-50%, -50%); left: 50%; top: 50%; z-index: 20; }
            #hud { position: fixed; left: 2vw; bottom: 2vh; background: rgba(15,23,42,0.78); color: #e2e8f0; padding: 8px 16px; border-radius: 999px; font-size: 14px; display: flex; gap: 14px; align-items: center; z-index: 30; transition: opacity 0.4s; }
            #hud.fade { opacity: 0.25; }
            .pill { background: #1e293b; border-radius: 999px; padding: 3px 10px; color: #38bdf8; font-weight: 600; }
          </style>
        </head>
        <body>
          <div id="stage"><img id="screen" src="/stream.mjpeg" alt="OmniDesk TV" /></div>
          <div id="cursor"></div>
          <div id="hud">
            <span class="pill" id="brand">OmniDesk TV</span>
            <span id="meta">Connecting...</span>
            <span>D-Pad: Move · OK: Click · M: Super · E: Esc</span>
          </div>
          <script>
            const img = document.getElementById('screen');
            const cursor = document.getElementById('cursor');
            const hud = document.getElementById('hud');
            let cx = 0.5, cy = 0.5, hudTimer = null;
            function bumpHud() { hud.classList.remove('fade'); clearTimeout(hudTimer); hudTimer = setTimeout(() => hud.classList.add('fade'), 4000); }
            function moveCursor(dx, dy) { cx = Math.min(0.99, Math.max(0.01, cx + dx)); cy = Math.min(0.99, Math.max(0.01, cy + dy)); cursor.style.left = (cx * 100) + 'vw'; cursor.style.top = (cy * 100) + 'vh'; bumpHud(); }
            function clickAt(nx, ny) { fetch('/input', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ nx, ny }) }); bumpHud(); }
            function sendKey(action) { fetch('/key', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ action }) }); bumpHud(); }
            document.addEventListener('keydown', (e) => {
              const step = e.shiftKey ? 0.08 : 0.035;
              switch (e.key) {
                case 'ArrowLeft': moveCursor(-step, 0); break;
                case 'ArrowRight': moveCursor(step, 0); break;
                case 'ArrowUp': moveCursor(0, -step); break;
                case 'ArrowDown': moveCursor(0, step); break;
                case 'Enter': case ' ': clickAt(cx, cy); break;
                case 'm': case 'M': sendKey('SUPER'); break;
                case 'e': case 'E': case 'Escape': sendKey('ESC'); break;
                case 'f': case 'F': document.documentElement.requestFullscreen?.(); break;
              }
            });
            img.addEventListener('click', (e) => {
              const r = img.getBoundingClientRect();
              cx = (e.clientX - r.left) / r.width; cy = (e.clientY - r.top) / r.height;
              cursor.style.left = e.clientX + 'px'; cursor.style.top = e.clientY + 'px';
              clickAt(cx, cy);
            });
            img.addEventListener('error', () => { setTimeout(() => { img.src = '/stream.mjpeg?t=' + Date.now(); }, 1500); });
            async function poll() {
              try {
                const d = await (await fetch('/api/status')).json();
                document.getElementById('brand').textContent = d.osName;
                document.getElementById('meta').textContent = d.device + ' · ' + d.resolution + (d.osLive ? ' · LIVE' : ' · Standby');
              } catch {}
            }
            poll(); bumpHud(); setInterval(poll, 3000);
          </script>
        </body>
        </html>
    """.trimIndent()

    private fun sendHtml(out: BufferedOutputStream, html: String) = sendText(out, "200 OK", "text/html; charset=utf-8", html)
    private fun sendJson(out: BufferedOutputStream, json: String) = sendText(out, "200 OK", "application/json", json)

    private fun sendText(out: BufferedOutputStream, status: String, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers = "HTTP/1.1 $status\r\nContent-Type: $contentType\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun sendBytes(out: BufferedOutputStream, contentType: String, bytes: ByteArray) {
        val headers = "HTTP/1.1 200 OK\r\nContent-Type: $contentType\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun detectLocalIp(): String = runCatching {
        val ifaces = NetworkInterface.getNetworkInterfaces()
        while (ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            if (!iface.isUp || iface.isLoopback) continue
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    val host = addr.hostAddress.orEmpty()
                    if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) return host
                }
            }
        }
        "127.0.0.1"
    }.getOrDefault("127.0.0.1")
}
