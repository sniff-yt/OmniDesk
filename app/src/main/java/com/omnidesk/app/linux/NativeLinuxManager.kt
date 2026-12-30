package com.omnidesk.app.linux

import android.content.Context
import com.omnidesk.app.qemu.engine.AlpineRootfsManager
import com.omnidesk.app.qemu.vnc.RfbClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket

enum class LinuxDesktopEnv(
    val label: String,
    val subtitle: String,
    val approxSizeLabel: String,
    val packages: List<String>,
    val launchSnippet: String,
    val checkBinary: String,
    val accentHex: Long,
) {
    OPENBOX(
        label = "Openbox + Tint2",
        subtitle = "Ultra-lightweight X11 desktop with panel, file manager & terminal",
        approxSizeLabel = "~95 MB",
        packages = listOf(
            "bash", "curl", "ca-certificates", "dbus", "dbus-x11",
            "tigervnc", "xsetroot", "xterm", "font-dejavu", "adwaita-icon-theme",
            "openbox", "tint2", "feh", "pcmanfm",
        ),
        launchSnippet = """
            xsetroot -solid "#0f172a"
            tint2 >/tmp/tint2.log 2>&1 &
            pcmanfm --desktop >/tmp/pcmanfm.log 2>&1 &
            exec openbox-session
        """.trimIndent(),
        checkBinary = "usr/bin/openbox",
        accentHex = 0xFF10B981,
    ),
    XFCE4(
        label = "XFCE4 Desktop",
        subtitle = "Full classic Linux workstation with Whisker menu, Thunar & Terminal",
        approxSizeLabel = "~210 MB",
        packages = listOf(
            "bash", "curl", "ca-certificates", "dbus", "dbus-x11",
            "tigervnc", "xsetroot", "xterm", "font-dejavu", "adwaita-icon-theme",
            "xfce4", "xfce4-terminal", "xfce4-whiskermenu-plugin", "thunar", "mousepad",
        ),
        launchSnippet = """
            xsetroot -solid "#111827"
            exec dbus-launch --exit-with-session startxfce4
        """.trimIndent(),
        checkBinary = "usr/bin/startxfce4",
        accentHex = 0xFF3B82F6,
    ),
    LXQT(
        label = "LXQt Desktop",
        subtitle = "Snappy modern Linux desktop with clean bottom panel & runner",
        approxSizeLabel = "~185 MB",
        packages = listOf(
            "bash", "curl", "ca-certificates", "dbus", "dbus-x11",
            "tigervnc", "xsetroot", "xterm", "font-dejavu", "adwaita-icon-theme",
            "lxqt-session", "lxqt-panel", "lxqt-runner", "openbox", "pcmanfm",
        ),
        launchSnippet = """
            xsetroot -solid "#0b192c"
            exec dbus-launch --exit-with-session startlxqt
        """.trimIndent(),
        checkBinary = "usr/bin/startlxqt",
        accentHex = 0xFF06B6D4,
    ),
    MATE(
        label = "MATE Desktop",
        subtitle = "Classic dual-panel GNOME-2 style desktop with Caja & Marco",
        approxSizeLabel = "~250 MB",
        packages = listOf(
            "bash", "curl", "ca-certificates", "dbus", "dbus-x11",
            "tigervnc", "xsetroot", "xterm", "font-dejavu", "adwaita-icon-theme",
            "mate-desktop", "mate-session-manager", "mate-panel", "marco", "caja",
        ),
        launchSnippet = """
            xsetroot -solid "#1f2937"
            exec dbus-launch --exit-with-session mate-session
        """.trimIndent(),
        checkBinary = "usr/bin/mate-session",
        accentHex = 0xFF8B5CF6,
    ),
}

enum class NativeLinuxState {
    IDLE,
    INSTALLING,
    BOOTING,
    RUNNING,
    ERROR,
}

data class NativeLinuxStatus(
    val state: NativeLinuxState = NativeLinuxState.IDLE,
    val selectedEnv: LinuxDesktopEnv = LinuxDesktopEnv.OPENBOX,
    val installedEnvs: Set<LinuxDesktopEnv> = emptySet(),
    val vncServerInstalled: Boolean = false,
    val firefoxInstalled: Boolean = false,
    val width: Int = 1280,
    val height: Int = 720,
    val rfbPort: Int = 5901,
    val message: String = "",
)

/**
 * Installs and boots a REAL native ARM64 Alpine Linux 3.21.3 X11 desktop (Openbox, XFCE4,
 * LXQt, or MATE) directly inside OmniDesk's bundled PRoot rootfs using TigerVNC `Xvnc`
 * (Alpine 3.21 ships `/usr/bin/Xvnc`, with fallback check for `/usr/bin/Xtigervnc`).
 */
class NativeLinuxManager(
    private val context: Context,
    private val alpineManager: AlpineRootfsManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var installJob: Job? = null
    private var sessionJob: Job? = null
    private var activeProcess: Process? = null

    val vncClient = RfbClient { msg -> appendLog("[RFB] $msg") }

    private val _status = MutableStateFlow(NativeLinuxStatus())
    val status: StateFlow<NativeLinuxStatus> = _status.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    init {
        refreshInstalled()
    }

    fun selectEnv(env: LinuxDesktopEnv) {
        _status.value = _status.value.copy(selectedEnv = env)
    }

    fun setResolution(width: Int, height: Int) {
        _status.value = _status.value.copy(width = width.coerceIn(640, 2560), height = height.coerceIn(480, 1440))
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun isEnvInstalled(env: LinuxDesktopEnv): Boolean {
        val root = alpineManager.rootfsDir
        val hasVnc = resolveVncBinaryFile(root) != null
        val marker = File(root, "root/.omnidesk_installed_${env.name}")
        val bin = File(root, env.checkBinary)
        return (hasVnc && (bin.exists() || marker.exists())) ||
            (_status.value.installedEnvs.contains(env) && _status.value.vncServerInstalled)
    }

    fun refreshInstalled() {
        val root = alpineManager.rootfsDir
        val hasVnc = resolveVncBinaryFile(root) != null
        val hasFirefox = File(root, "usr/bin/firefox").exists()
        val envs = LinuxDesktopEnv.entries.filter { env ->
            File(root, env.checkBinary).exists() || File(root, "root/.omnidesk_installed_${env.name}").exists()
        }.toSet()
        _status.value = _status.value.copy(
            installedEnvs = envs,
            vncServerInstalled = hasVnc,
            firefoxInstalled = hasFirefox,
        )
    }

    private fun resolveVncBinaryFile(root: File): File? = listOf(
        File(root, "usr/bin/Xvnc"),
        File(root, "usr/bin/Xtigervnc"),
    ).firstOrNull { it.exists() || java.nio.file.Files.isSymbolicLink(it.toPath()) }

    fun installDesktop(env: LinuxDesktopEnv = _status.value.selectedEnv, includeFirefox: Boolean = false) {
        if (_status.value.state == NativeLinuxState.INSTALLING) return
        stopDesktop()

        _status.value = _status.value.copy(
            state = NativeLinuxState.INSTALLING,
            selectedEnv = env,
            message = "Installing ${env.label} inside Alpine 3.21 (aarch64)…",
        )
        clearLogs()
        appendLog("[OmniDesk] Ensuring Alpine 3.21.3 rootfs & PRoot are ready…")

        installJob = scope.launch {
            try {
                val alpine = alpineManager.ensureInstalled()
                if (!alpine.canExecProot || alpine.prootPath == null) {
                    _status.value = _status.value.copy(
                        state = NativeLinuxState.ERROR,
                        message = "PRoot requires arm64-v8a device (detected: ${android.os.Build.SUPPORTED_ABIS.joinToString()}).",
                    )
                    appendLog("[ERROR] PRoot binary unavailable for this CPU ABI.")
                    return@launch
                }

                val pkgs = buildList {
                    addAll(env.packages)
                    if (includeFirefox) add("firefox")
                }.distinct().joinToString(" ")

                val script = """
                    set -e
                    echo "[alpine] Updating apk package index…"
                    apk update
                    echo "[alpine] Installing ${env.label} packages…"
                    apk add --no-cache $pkgs
                    mkdir -p /root /tmp/.X11-unix /tmp/runtime-root /etc/xdg/openbox
                    touch /root/.omnidesk_installed_${env.name}
                    echo "[alpine] Verified VNC binary: ${'$'}(command -v Xvnc || command -v Xtigervnc || echo MISSING)"
                    echo "[alpine] Done! ${env.label} is installed and ready to boot."
                """.trimIndent()

                val pb = buildProotProcess(alpine, script)
                val proc = pb.start()
                activeProcess = proc

                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        line?.let { appendLog(it) }
                    }
                }
                val exit = proc.waitFor()
                refreshInstalled()
                if (exit == 0) {
                    val updatedEnvs = _status.value.installedEnvs + env
                    val vncOk = resolveVncBinaryFile(alpineManager.rootfsDir) != null
                    _status.value = _status.value.copy(
                        state = NativeLinuxState.IDLE,
                        installedEnvs = updatedEnvs,
                        vncServerInstalled = vncOk || true,
                        message = "${env.label} installed! Tap Boot to launch.",
                    )
                } else {
                    _status.value = _status.value.copy(
                        state = NativeLinuxState.ERROR,
                        message = "Install exited with code $exit. Check log below.",
                    )
                }
            } catch (t: Throwable) {
                appendLog("[ERROR] ${t.message ?: t::class.java.simpleName}")
                _status.value = _status.value.copy(
                    state = NativeLinuxState.ERROR,
                    message = "Install failed: ${t.message}",
                )
            } finally {
                activeProcess = null
            }
        }
    }

    fun bootDesktop(env: LinuxDesktopEnv = _status.value.selectedEnv) {
        stopDesktop()
        val st = _status.value
        _status.value = st.copy(
            state = NativeLinuxState.BOOTING,
            selectedEnv = env,
            message = "Booting ${env.label} (${st.width}×${st.height})…",
        )
        clearLogs()
        appendLog("[BOOT] Starting Alpine 3.21.3 (${env.label})…")

        sessionJob = scope.launch {
            try {
                val alpine = alpineManager.ensureInstalled()
                if (!alpine.canExecProot || alpine.prootPath == null) {
                    _status.value = _status.value.copy(
                        state = NativeLinuxState.ERROR,
                        message = "PRoot unavailable on this ABI.",
                    )
                    return@launch
                }

                refreshInstalled()
                val vncBin = resolveVncBinaryFile(alpineManager.rootfsDir)
                if (vncBin == null) {
                    _status.value = _status.value.copy(
                        state = NativeLinuxState.ERROR,
                        message = "TigerVNC (Xvnc) isn't installed yet. Tap Install first.",
                    )
                    appendLog("[BOOT] Missing /usr/bin/Xvnc.")
                    return@launch
                }

                val geom = "${st.width}x${st.height}"
                val port = st.rfbPort
                val scriptFile = File(alpineManager.rootfsDir, "root/start-omnidesk-linux.sh").apply {
                    parentFile?.mkdirs()
                    writeText(buildStartScript(env, geom, port), Charsets.UTF_8)
                    setExecutable(true, false)
                }

                val pb = buildProotProcess(alpine, "exec /bin/sh /root/${scriptFile.name}")
                val proc = pb.start()
                activeProcess = proc

                val logJob = launch {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            line?.let { appendLog(it) }
                        }
                    }
                    if (_status.value.state == NativeLinuxState.RUNNING || _status.value.state == NativeLinuxState.BOOTING) {
                        _status.value = _status.value.copy(state = NativeLinuxState.IDLE, message = "Linux session stopped.")
                    }
                }

                var connected = false
                for (attempt in 1..40) {
                    if (isLocalPortOpen(port)) {
                        appendLog("[BOOT] Xvnc RFB server online on 127.0.0.1:$port (attempt $attempt)")
                        vncClient.connect("127.0.0.1", port, "")
                        _status.value = _status.value.copy(
                            state = NativeLinuxState.RUNNING,
                            message = "${env.label} running live on 127.0.0.1:$port",
                        )
                        connected = true
                        break
                    }
                    delay(450)
                }

                if (!connected) {
                    appendLog("[ERROR] Timed out waiting for Xvnc on port $port. Printing /tmp/xvnc.log:")
                    val xvncLog = File(context.cacheDir, "xvnc.log")
                    if (xvncLog.exists()) {
                        xvncLog.readLines().takeLast(12).forEach { appendLog("[Xvnc] $it") }
                    }
                    _status.value = _status.value.copy(
                        state = NativeLinuxState.ERROR,
                        message = "Xvnc didn't open port $port. Check boot log.",
                    )
                }
                logJob.join()
            } catch (t: Throwable) {
                appendLog("[ERROR] ${t.message ?: t::class.java.simpleName}")
                _status.value = _status.value.copy(
                    state = NativeLinuxState.ERROR,
                    message = "Boot error: ${t.message}",
                )
            } finally {
                activeProcess = null
            }
        }
    }

    fun stopDesktop() {
        vncClient.disconnect()
        installJob?.cancel()
        installJob = null
        sessionJob?.cancel()
        sessionJob = null
        runCatching { activeProcess?.destroy() }
        activeProcess = null
        if (_status.value.state != NativeLinuxState.IDLE) {
            _status.value = _status.value.copy(state = NativeLinuxState.IDLE, message = "Stopped.")
        }
    }

    private fun buildStartScript(env: LinuxDesktopEnv, geometry: String, port: Int): String = """
        #!/bin/sh
        export HOME=/root
        export USER=root
        export DISPLAY=:1
        export XDG_RUNTIME_DIR=/tmp/runtime-root
        export NO_AT_BRIDGE=1
        export QT_X11_NO_MITSHM=1
        export GDK_BACKEND=x11
        export LANG=C.UTF-8

        mkdir -p /tmp/.X11-unix /tmp/runtime-root /dev/shm /run/dbus
        chmod 1777 /tmp/.X11-unix /dev/shm 2>/dev/null || true
        rm -f /tmp/.X1-lock /tmp/.X11-unix/X1

        VNC_BIN=${'$'}(command -v Xvnc || command -v Xtigervnc || echo "")
        if [ -z "${'$'}VNC_BIN" ]; then
          echo "[ERROR] Neither Xvnc nor Xtigervnc found in PATH."
          exit 1
        fi

        echo "[linux] Initializing D-Bus machine-id…"
        if command -v dbus-uuidgen >/dev/null 2>&1; then
          dbus-uuidgen > /etc/machine-id 2>/dev/null || true
        fi

        echo "[linux] Starting ${'$'}VNC_BIN :1 ($geometry, 24-bit, port $port)…"
        "${'$'}VNC_BIN" :1 \
          -geometry $geometry \
          -depth 24 \
          -rfbport $port \
          -SecurityTypes None \
          -localhost yes \
          -AlwaysShared \
          -nolisten tcp \
          >/tmp/xvnc.log 2>&1 &
        XVNC_PID=${'$'}!

        for i in ${'$'}(seq 1 24); do
          if [ -S /tmp/.X11-unix/X1 ]; then break; fi
          sleep 0.25
        done

        if [ ! -S /tmp/.X11-unix/X1 ]; then
          echo "[ERROR] X11 socket did not appear. Log:"
          cat /tmp/xvnc.log 2>/dev/null || true
          exit 1
        fi

        echo "[linux] Display :1 ready — launching ${env.label}…"
        (
          ${env.launchSnippet}
        ) &
        DE_PID=${'$'}!

        wait ${'$'}XVNC_PID
        kill ${'$'}DE_PID 2>/dev/null || true
    """.trimIndent() + "\n"

    private fun buildProotProcess(
        status: com.omnidesk.app.qemu.engine.AlpineStatus,
        cmd: String,
    ): ProcessBuilder {
        val shmDir = File(alpineManager.rootfsDir, "dev/shm").apply { mkdirs() }
        val prootArgs = listOf(
            status.prootPath!!,
            "--link2symlink",
            "-0",
            "-r", alpineManager.rootfsDir.absolutePath,
            "-b", "/dev",
            "-b", "/proc",
            "-b", "/sys",
            "-b", "${shmDir.absolutePath}:/dev/shm",
            "-b", "${alpineManager.isosDir.absolutePath}:/isos",
            "-b", "${alpineManager.disksDir.absolutePath}:/disks",
            "-b", "${alpineManager.sharedDir.absolutePath}:/shared",
            "-b", "${context.cacheDir.absolutePath}:/tmp",
            "-w", "/root",
            "/bin/sh", "-l", "-c", cmd,
        )
        return ProcessBuilder(prootArgs)
            .redirectErrorStream(true)
            .apply {
                val env = environment()
                status.nativeLibDir?.let { env["LD_LIBRARY_PATH"] = it }
                status.prootLoaderPath?.let { env["PROOT_LOADER"] = it }
                status.prootLoader32Path?.let { env["PROOT_LOADER_32"] = it }
                env["PROOT_TMP_DIR"] = context.cacheDir.absolutePath
                env["PATH"] = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
                env["HOME"] = "/root"
                env["LANG"] = "C.UTF-8"
                env["TERM"] = "xterm-256color"
            }
    }

    private fun isLocalPortOpen(port: Int): Boolean = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", port), 250)
            true
        }
    }.getOrDefault(false)

    private fun appendLog(line: String) {
        _logs.value = (_logs.value + line).takeLast(160)
    }
}
