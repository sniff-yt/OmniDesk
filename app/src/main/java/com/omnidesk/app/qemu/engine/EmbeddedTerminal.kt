package com.omnidesk.app.qemu.engine

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

data class TerminalLine(
    val text: String,
    val isCommand: Boolean = false,
    val isError: Boolean = false,
)

enum class TerminalShellMode(val label: String) {
    ALPINE("Alpine 3.21"),
    HOST("Android sh"),
}

/**
 * In-app terminal backed by the bundled official Alpine Linux 3.21.3 (aarch64) minirootfs.
 * - Uses PRoot chroot when `libproot.so` / `proot` is present (enabling full `apk` package management).
 * - Otherwise operates cleanly inside the extracted Alpine rootfs directory with host `/system/bin/sh`
 *   so users can inspect Alpine files, download ISOs, check `/dev/kvm`, and bootstrap Termux/QEMU.
 */
class EmbeddedTerminal(
    private val context: Context,
    private val alpineManager: AlpineRootfsManager,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeProcess: Process? = null
    private var activeJob: Job? = null

    private var workingDir: File = File(alpineManager.rootfsDir, "root").apply { mkdirs() }

    private val _mode = MutableStateFlow(TerminalShellMode.ALPINE)
    val mode: StateFlow<TerminalShellMode> = _mode.asStateFlow()

    private val _alpineStatus = MutableStateFlow(alpineManager.getStatus())
    val alpineStatus: StateFlow<AlpineStatus> = _alpineStatus.asStateFlow()

    private val _lines = MutableStateFlow<List<TerminalLine>>(emptyList())
    val lines: StateFlow<List<TerminalLine>> = _lines.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _cwdLabel = MutableStateFlow("localhost:~#")
    val cwdLabel: StateFlow<String> = _cwdLabel.asStateFlow()

    init {
        scope.launch {
            val status = alpineManager.ensureInstalled()
            _alpineStatus.value = status
            printBanner(status)
        }
    }

    fun setMode(newMode: TerminalShellMode) {
        _mode.value = newMode
        val status = alpineManager.getStatus()
        _alpineStatus.value = status
        workingDir = if (newMode == TerminalShellMode.ALPINE) {
            File(alpineManager.rootfsDir, "root").apply { mkdirs() }
        } else {
            context.filesDir
        }
        updatePrompt()
        append(TerminalLine("Switched to ${newMode.label}", isCommand = true))
    }

    fun resetAlpine() {
        killActive()
        scope.launch {
            append(TerminalLine("Re-extracting Alpine Linux 3.21.3 (aarch64) minirootfs…"))
            val status = alpineManager.ensureInstalled(forceReinstall = true)
            _alpineStatus.value = status
            workingDir = File(alpineManager.rootfsDir, "root").apply { mkdirs() }
            updatePrompt()
            printBanner(status)
        }
    }

    fun refreshStatus() {
        _alpineStatus.value = alpineManager.getStatus()
    }

    fun clear() {
        _lines.value = emptyList()
    }

    fun killActive() {
        runCatching { activeProcess?.destroy() }
        activeProcess = null
        activeJob?.cancel()
        activeJob = null
        _isRunning.value = false
    }

    fun runCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return

        if (cmd == "clear") {
            clear()
            return
        }

        append(TerminalLine("${_cwdLabel.value} $cmd", isCommand = true))

        // Handle bare `cd` locally only when not chained with &&, ;, or |
        if ((cmd == "cd" || cmd.startsWith("cd ")) && !cmd.contains("&&") && !cmd.contains(";") && !cmd.contains("|")) {
            val arg = cmd.removePrefix("cd").trim()
            val rootHome = if (_mode.value == TerminalShellMode.ALPINE) {
                File(alpineManager.rootfsDir, "root")
            } else {
                context.filesDir
            }
            val target = when {
                arg.isEmpty() || arg == "~" -> rootHome
                arg.startsWith("/") && _mode.value == TerminalShellMode.ALPINE -> File(alpineManager.rootfsDir, arg.trimStart('/'))
                arg.startsWith("/") -> File(arg)
                else -> File(workingDir, arg)
            }.canonicalFile
            if (target.exists() && target.isDirectory) {
                workingDir = target
                updatePrompt()
            } else {
                append(TerminalLine("sh: cd: can't cd to $arg: No such file or directory", isError = true))
            }
            return
        }

        if (_isRunning.value) {
            append(TerminalLine("A command is already running — tap Stop first.", isError = true))
            return
        }

        val status = alpineManager.getStatus()
        _alpineStatus.value = status

        // Helpful message if PRoot native library is somehow absent on an unsupported ABI
        if (_mode.value == TerminalShellMode.ALPINE && !status.canExecProot && (cmd == "apk" || cmd.startsWith("apk "))) {
            append(
                TerminalLine(
                    "PRoot native loader is unavailable for this CPU ABI (${android.os.Build.SUPPORTED_ABIS.joinToString()}). Bundled PRoot targets arm64-v8a.",
                    isError = true,
                ),
            )
            append(TerminalLine("On non-arm64 devices, use the Termux app (not this shell) to install QEMU."))
            return
        }

        _isRunning.value = true
        activeJob = scope.launch {
            try {
                val pb = buildProcess(cmd, status)
                val proc = pb.start()
                activeProcess = proc

                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        line?.let { append(TerminalLine(it)) }
                    }
                }
                val code = proc.waitFor()
                if (code != 0) {
                    append(TerminalLine("[exit $code]", isError = true))
                }
            } catch (e: Exception) {
                append(TerminalLine("error: ${e.message}", isError = true))
            } finally {
                activeProcess = null
                _isRunning.value = false
                _alpineStatus.value = alpineManager.getStatus()
            }
        }
    }

    private fun buildProcess(cmd: String, status: AlpineStatus): ProcessBuilder {
        if (_mode.value == TerminalShellMode.ALPINE && status.canExecProot && status.prootPath != null) {
            val guestCwd = guestWorkingDir()
            val prootArgs = listOf(
                status.prootPath,
                "--link2symlink",
                "-0",
                "-r", alpineManager.rootfsDir.absolutePath,
                "-b", "/dev",
                "-b", "/proc",
                "-b", "/sys",
                "-b", "${alpineManager.isosDir.absolutePath}:/isos",
                "-b", "${alpineManager.disksDir.absolutePath}:/disks",
                "-b", "${alpineManager.firmwareDir.absolutePath}:/firmware",
                "-b", "${alpineManager.runDir.absolutePath}:/run",
                "-b", "${context.cacheDir.absolutePath}:/tmp",
                "-w", guestCwd,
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
                    env["ISOS"] = "/isos"
                    env["DISKS"] = "/disks"
                    env["FIRMWARE"] = "/firmware"
                    env["ALPINE_ROOT"] = "/"
                }
        }

        val pb = ProcessBuilder("/system/bin/sh", "-c", rewriteAlpinePathsIfNeeded(cmd))
            .directory(workingDir)
            .redirectErrorStream(true)
        val env = pb.environment()
        env["ALPINE_ROOT"] = alpineManager.rootfsDir.absolutePath
        env["ISOS"] = alpineManager.isosDir.absolutePath
        env["DISKS"] = alpineManager.disksDir.absolutePath
        env["FIRMWARE"] = alpineManager.firmwareDir.absolutePath
        env["HOME"] = if (_mode.value == TerminalShellMode.ALPINE) {
            File(alpineManager.rootfsDir, "root").absolutePath
        } else {
            context.filesDir.absolutePath
        }
        env["TMPDIR"] = context.cacheDir.absolutePath
        return pb
    }

    private fun guestWorkingDir(): String {
        val alpinePath = alpineManager.rootfsDir.canonicalPath
        val cur = workingDir.canonicalPath
        return if (cur.startsWith(alpinePath)) {
            cur.removePrefix(alpinePath).ifEmpty { "/" }
        } else {
            "/root"
        }
    }

    private fun rewriteAlpinePathsIfNeeded(cmd: String): String {
        if (_mode.value != TerminalShellMode.ALPINE) return cmd
        val root = alpineManager.rootfsDir.absolutePath
        return cmd
            .replace("/etc/os-release", "$root/etc/os-release")
            .replace("/etc/alpine-release", "$root/etc/alpine-release")
            .replace("/etc/apk/repositories", "$root/etc/apk/repositories")
            .replace("/etc/resolv.conf", "$root/etc/resolv.conf")
    }

    private fun printBanner(status: AlpineStatus) {
        append(TerminalLine("Welcome to Alpine Linux ${status.version} (${status.arch})"))
        append(
            TerminalLine(
                if (status.canExecProot) {
                    "Mode: Bundled PRoot chroot — apk & native Alpine packages enabled"
                } else {
                    "Mode: Rootfs env (arm64-v8a PRoot unavailable on this ABI)"
                },
            ),
        )
        append(TerminalLine("Mounts: /isos  /disks  /firmware  /run"))
        append(
            TerminalLine(
                if (status.qemuInstalledInAlpine) {
                    "QEMU: installed at /usr/bin/qemu-system-x86_64"
                } else {
                    "Install QEMU: apk update && apk add qemu-system-x86_64 qemu-img curl"
                },
            ),
        )
        updatePrompt()
    }

    private fun updatePrompt() {
        _cwdLabel.value = if (_mode.value == TerminalShellMode.ALPINE) {
            val rootPath = File(alpineManager.rootfsDir, "root").canonicalPath
            val alpinePath = alpineManager.rootfsDir.canonicalPath
            val cur = workingDir.canonicalPath
            when {
                cur == rootPath -> "localhost:~#"
                cur.startsWith("$rootPath/") -> "localhost:~${cur.removePrefix(rootPath)}#"
                cur.startsWith(alpinePath) -> "localhost:${cur.removePrefix(alpinePath).ifEmpty { "/" }}#"
                else -> "localhost:$cur#"
            }
        } else {
            "android:$"
        }
    }

    private fun append(line: TerminalLine) {
        _lines.value = (_lines.value + line).takeLast(500)
    }
}
