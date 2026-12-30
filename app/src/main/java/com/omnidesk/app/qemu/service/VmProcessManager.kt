package com.omnidesk.app.qemu.service

import android.content.Context
import android.content.Intent
import com.omnidesk.app.qemu.data.BootFirmware
import com.omnidesk.app.qemu.data.LogEntry
import com.omnidesk.app.qemu.data.LogLevel
import com.omnidesk.app.qemu.data.VmConfig
import com.omnidesk.app.qemu.data.VmExecutionMode
import com.omnidesk.app.qemu.data.VmStatus
import com.omnidesk.app.qemu.engine.DeviceProbe
import com.omnidesk.app.qemu.engine.QemuCommandBuilder
import com.omnidesk.app.qemu.engine.QmpClient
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

/**
 * Coordinates the active VM session: local QEMU process execution, Termux RUN_COMMAND
 * launching, Remote VNC/QMP connection, foreground service lifecycle, and log ring buffer.
 */
class VmProcessManager(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var localProcess: Process? = null
    private var processJob: Job? = null

    val vncClient = RfbClient { msg -> log(LogLevel.INFO, "VNC", msg) }
    private val wavAudioPlayer = com.omnidesk.app.qemu.engine.WavAudioPlayer { msg -> log(LogLevel.INFO, "Audio", msg) }
    private val modemServer = com.omnidesk.app.qemu.engine.VirtualModemServer { msg -> log(LogLevel.INFO, "Modem", msg) }

    private val _activeVm = MutableStateFlow<VmConfig?>(null)
    val activeVm: StateFlow<VmConfig?> = _activeVm.asStateFlow()

    private val _vmStatus = MutableStateFlow(VmStatus.STOPPED)
    val vmStatus: StateFlow<VmStatus> = _vmStatus.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    fun log(level: LogLevel, tag: String, message: String) {
        val current = _logs.value
        val next = (current + LogEntry(level = level, tag = tag, message = message)).takeLast(400)
        _logs.value = next
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun startVm(vm: VmConfig) {
        try {
            if (_vmStatus.value == VmStatus.RUNNING || _vmStatus.value == VmStatus.STARTING) {
                stopVm()
            }

            _activeVm.value = vm
            _vmStatus.value = VmStatus.STARTING
            log(LogLevel.INFO, "Engine", "Preparing VM '${vm.name}' (${vm.executionMode.label})")

            val env = DeviceProbe.inspectRuntimeEnvironment(appContext)
            val caps = DeviceProbe.probe(appContext)

            when (vm.executionMode) {
                VmExecutionMode.REMOTE_HOST -> {
                    startServiceNotification(vm)
                    _vmStatus.value = VmStatus.RUNNING
                    log(LogLevel.INFO, "Remote", "Connecting directly to ${vm.vncHost}:${vm.vncPort}")
                    vncClient.connect(vm.vncHost, vm.vncPort, vm.vncPassword)
                }

                VmExecutionMode.TERMUX_BRIDGE -> {
                    if (!caps.termuxInstalled) {
                        _vmStatus.value = VmStatus.ERROR
                        log(
                            LogLevel.WARN,
                            "Termux",
                            "Termux is not installed. Install Termux or switch to Built-in runtime.",
                        )
                        return
                    }
                    val script = QemuCommandBuilder.buildTermuxLaunchScript(vm, env, caps.hasKvmAccess)
                    val scriptFile = File(appContext.filesDir, "launch_${QemuCommandBuilder.safeSlug(vm.name)}.sh")
                    scriptFile.writeText(script)
                    log(LogLevel.INFO, "Termux", "Generated launch script: ${scriptFile.name}")
                    val launched = tryLaunchInTermux(script)
                    if (launched) {
                        startServiceNotification(vm)
                        _vmStatus.value = VmStatus.RUNNING
                        log(LogLevel.INFO, "Termux", "Dispatched RUN_COMMAND to Termux. Connecting display shortly...")
                        scope.launch {
                            delay(2500)
                            if (_activeVm.value?.id == vm.id && _vmStatus.value == VmStatus.RUNNING) {
                                vncClient.connect(vm.vncHost, vm.vncPort, vm.vncPassword)
                            }
                        }
                    } else {
                        _vmStatus.value = VmStatus.ERROR
                        log(
                            LogLevel.ERROR,
                            "Termux",
                            "Failed to invoke com.termux.RUN_COMMAND. Enable allow-external-apps=true in ~/.termux/termux.properties.",
                        )
                    }
                }

                VmExecutionMode.LOCAL_BINARY -> {
                    if (!env.qemuBinaryReady) {
                        _vmStatus.value = VmStatus.ERROR
                        log(
                            LogLevel.WARN,
                            "Local",
                            "qemu-system-x86_64 not installed yet. Run in Terminal: apk update && apk add --no-cache qemu-system-x86_64 qemu-img curl",
                        )
                        return
                    }
                    launchLocalQemu(vm, env, caps.hasKvmAccess)
                }
            }
        } catch (t: Throwable) {
            _vmStatus.value = VmStatus.ERROR
            log(LogLevel.ERROR, "Engine", "Start failed: ${t.message ?: t::class.java.simpleName}")
        }
    }

    private var activeDisplaySocketPath: String = ""
    private var activeAudioWavPath: String = ""
    private var activeModemSocketPath: String = ""

    private fun launchLocalQemu(
        vm: VmConfig,
        env: com.omnidesk.app.qemu.data.RuntimeEnvironmentStatus,
        hasKvm: Boolean,
    ) {
        processJob = scope.launch {
            var socketFilePath = ""
            var audioFilePath = ""
            var modemFilePath = ""
            try {
                val alpineManager = com.omnidesk.app.qemu.engine.AlpineRootfsManager(appContext)
                val alpineStatus = alpineManager.getStatus()
                val useAlpineProot = env.qemuBinaryPath.startsWith(alpineManager.rootfsDir.absolutePath) &&
                    alpineStatus.canExecProot && alpineStatus.prootPath != null

                val runtimeDir = File(appContext.filesDir, "qemu/run").apply { mkdirs() }
                val displaySocket = File(runtimeDir, "display_${vm.id}.sock")
                if (displaySocket.exists()) displaySocket.delete()
                socketFilePath = displaySocket.absolutePath
                activeDisplaySocketPath = socketFilePath

                val audioWavFile = File(runtimeDir, "audio_${vm.id}.wav")
                if (audioWavFile.exists()) audioWavFile.delete()
                if (vm.enableAudio && vm.audioAdapter != com.omnidesk.app.qemu.data.AudioAdapter.NONE) {
                    audioFilePath = audioWavFile.absolutePath
                    activeAudioWavPath = audioFilePath
                }

                val modemSocketFile = File(runtimeDir, "modem_${vm.id}.sock")
                if (modemSocketFile.exists()) modemSocketFile.delete()
                if (vm.enableModem) {
                    modemFilePath = modemSocketFile.absolutePath
                    activeModemSocketPath = modemFilePath
                }

                val perVmVarsPath = if (vm.firmware == BootFirmware.UEFI_OVMF && env.ovmfVarsReady) {
                    val dest = File(appContext.filesDir, "qemu/vars/${vm.id}_VARS.fd")
                    runCatching {
                        dest.parentFile?.mkdirs()
                        if (!dest.exists()) File(env.ovmfVarsTemplatePath).copyTo(dest, overwrite = true)
                    }
                    if (dest.exists()) dest.absolutePath else ""
                } else {
                    ""
                }

                val processBuilder = if (useAlpineProot) {
                    val guestSocket = "/run/display_${vm.id}.sock"
                    val guestVars = if (perVmVarsPath.isNotBlank()) "/vars/${vm.id}_VARS.fd" else ""
                    var needsSdcardBind = false

                    fun mapHostPathToGuest(path: String): String = when {
                        path.isBlank() -> ""
                        path.startsWith(alpineManager.isosDir.absolutePath) -> "/isos/${File(path).name}"
                        path.startsWith(alpineManager.disksDir.absolutePath) -> "/disks/${File(path).name}"
                        path.startsWith(alpineManager.sharedDir.absolutePath) -> "/shared/${File(path).name}"
                        path.startsWith(alpineManager.firmwareDir.absolutePath) -> "/firmware/${File(path).name}"
                        else -> path
                    }

                    fun resolveBootImage(): String {
                        val raw = vm.isoPathOverride.ifBlank {
                            if (vm.isoDisplayName.isNotBlank()) File(alpineManager.isosDir, vm.isoDisplayName).absolutePath else ""
                        }
                        if (raw.isBlank()) return ""
                        // 1. Check if already imported into app storage (isos/disks/shared/firmware)
                        val mapped = mapHostPathToGuest(raw)
                        if (mapped.startsWith("/isos/") || mapped.startsWith("/disks/") ||
                            mapped.startsWith("/shared/") || mapped.startsWith("/firmware/")
                        ) {
                            return mapped
                        }
                        // 2. Check if a file with the same name already exists in files/isos/
                        val fileName = File(raw).name.ifBlank { vm.isoDisplayName }
                        if (fileName.isNotBlank()) {
                            val localCopy = File(alpineManager.isosDir, fileName)
                            if (localCopy.exists() && localCopy.length() > 0L) {
                                return "/isos/${localCopy.name}"
                            }
                        }
                        // 3. If Android content:// URI is saved, auto-import into files/isos/ now
                        if (vm.isoUri.startsWith("content://") && fileName.isNotBlank()) {
                            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]+"), "_")
                            val dest = File(alpineManager.isosDir, safeName).apply { parentFile?.mkdirs() }
                            log(LogLevel.INFO, "Import", "Importing $safeName from picker URI into /isos/…")
                            val ok = runCatching {
                                appContext.contentResolver.openInputStream(android.net.Uri.parse(vm.isoUri))?.use { input ->
                                    dest.outputStream().use { output -> input.copyTo(output, bufferSize = 256 * 1024) }
                                }
                                dest.exists() && dest.length() > 0L
                            }.getOrDefault(false)
                            if (ok) {
                                log(LogLevel.INFO, "Import", "Imported $safeName (${dest.length()} bytes)")
                                return "/isos/${dest.name}"
                            }
                        }
                        // 4. Fallback: bind-mount /sdcard into PRoot if the host path is readable
                        if (raw.startsWith("/sdcard") || raw.startsWith("/storage")) {
                            if (File(raw).canRead()) {
                                needsSdcardBind = true
                                return raw
                            }
                            log(
                                LogLevel.ERROR,
                                "Import",
                                "Cannot read '$raw' directly due to Android scoped storage. Edit this VM and re-select the file so OmniDesk imports it into /isos/.",
                            )
                        }
                        return raw
                    }

                    val guestIso = resolveBootImage()
                    val guestDisk = mapHostPathToGuest(vm.diskPath)
                    val guestFloppyA = mapHostPathToGuest(vm.floppyAPath).also {
                        if (it.startsWith("/sdcard") || it.startsWith("/storage")) needsSdcardBind = true
                    }
                    val guestFloppyB = mapHostPathToGuest(vm.floppyBPath).also {
                        if (it.startsWith("/sdcard") || it.startsWith("/storage")) needsSdcardBind = true
                    }
                    val guestUsbRemovable = mapHostPathToGuest(vm.usbRemovablePath).also {
                        if (it.startsWith("/sdcard") || it.startsWith("/storage")) needsSdcardBind = true
                    }

                    // Detect optional Alpine QEMU display / 9p modules to prevent startup crashes
                    val qemuModulesDir = File(alpineManager.rootfsDir, "usr/lib/qemu")
                    val moduleFiles = qemuModulesDir.listFiles()?.map { it.name }.orEmpty()
                    val hasVirtioVga = moduleFiles.any { it.contains("virtio-vga") }
                    val hasVirtioGpuPci = moduleFiles.any { it.contains("virtio-gpu-pci") || it.contains("virtio-gpu") }
                    val hasDriRender = File("/dev/dri/renderD128").let { it.exists() && it.canRead() }
                    val hasVirtioGl = hasDriRender && moduleFiles.any { it.contains("virtio-gpu-gl") || it.contains("virgl") }
                    val hasQxl = moduleFiles.any { it.contains("qxl") }
                    val hasVmware = moduleFiles.any { it.contains("vmware") }
                    val hasAti = moduleFiles.any { it.contains("ati") }
                    val hasBochs = moduleFiles.any { it.contains("bochs") }
                    val has9pModule = moduleFiles.any { it.contains("9p") }

                    val isArmArch = vm.arch == com.omnidesk.app.qemu.data.TargetArch.ARM64 || vm.arch == com.omnidesk.app.qemu.data.TargetArch.ARM
                    var resolvedVga = vm.vgaAdapter
                    if (isArmArch) {
                        if (resolvedVga == com.omnidesk.app.qemu.data.VgaAdapter.VIRTIO_GL && !hasVirtioGl) {
                            resolvedVga = if (hasVirtioGpuPci) com.omnidesk.app.qemu.data.VgaAdapter.VIRTIO_VGA else com.omnidesk.app.qemu.data.VgaAdapter.RAMFB
                        } else if (!hasVirtioGpuPci && resolvedVga != com.omnidesk.app.qemu.data.VgaAdapter.NONE) {
                            resolvedVga = com.omnidesk.app.qemu.data.VgaAdapter.RAMFB
                        }
                    } else if (vm.arch == com.omnidesk.app.qemu.data.TargetArch.X86_64) {
                        if (resolvedVga == com.omnidesk.app.qemu.data.VgaAdapter.VIRTIO_GL && !hasVirtioGl) {
                            val fallback = if (hasVirtioVga) com.omnidesk.app.qemu.data.VgaAdapter.VIRTIO_VGA else com.omnidesk.app.qemu.data.VgaAdapter.STD_VGA
                            log(
                                LogLevel.WARN,
                                "Engine",
                                "VirGL 3D unavailable (host /dev/dri or virgl module blocked on non-root Android) — using ${fallback.label}",
                            )
                            resolvedVga = fallback
                        }
                        val vgaMissing = when (resolvedVga) {
                            com.omnidesk.app.qemu.data.VgaAdapter.VIRTIO_VGA -> !hasVirtioVga
                            com.omnidesk.app.qemu.data.VgaAdapter.QXL -> !hasQxl
                            com.omnidesk.app.qemu.data.VgaAdapter.VMWARE_SVGA -> !hasVmware
                            com.omnidesk.app.qemu.data.VgaAdapter.ATI_VGA -> !hasAti
                            com.omnidesk.app.qemu.data.VgaAdapter.BOCHS_DISPLAY -> !hasBochs
                            else -> false
                        }
                        if (vgaMissing) {
                            log(LogLevel.WARN, "Engine", "${resolvedVga.label} module not installed in Alpine — switched to Standard VGA automatically")
                            resolvedVga = com.omnidesk.app.qemu.data.VgaAdapter.STD_VGA
                        }
                    }

                    var resolvedShareMode = vm.sharedFolderMode
                    if ((resolvedShareMode == com.omnidesk.app.qemu.data.SharedFolderMode.VIRTIO_9P ||
                            resolvedShareMode == com.omnidesk.app.qemu.data.SharedFolderMode.BOTH) && !has9pModule
                    ) {
                        resolvedShareMode = com.omnidesk.app.qemu.data.SharedFolderMode.USB_FAT
                        log(LogLevel.WARN, "Engine", "9p module not installed — exposing shared folder as USB FAT drive")
                    }

                    val hostSecondary = vm.secondaryIsoPath
                    val resolvedSecondary = when {
                        hostSecondary.isBlank() -> ""
                        hostSecondary.endsWith("virtio-win.iso") && File(alpineManager.firmwareDir, "virtio-win.iso").exists() ->
                            "/firmware/virtio-win.iso"
                        hostSecondary.startsWith(alpineManager.isosDir.absolutePath) -> "/isos/${File(hostSecondary).name}"
                        File(hostSecondary).exists() -> hostSecondary
                        else -> ""
                    }

                    val hostSharedDir = vm.sharedFolderPath.takeIf { it.isNotBlank() && File(it).isDirectory }
                        ?: alpineManager.sharedDir.absolutePath
                    File(hostSharedDir).mkdirs()

                    val guestEnv = env.copy(
                        qemuBinaryPath = "/usr/bin/${vm.arch.qemuBinary}",
                        ovmfCodePath = "/firmware/OVMF_CODE.fd",
                        ovmfVarsTemplatePath = "/firmware/OVMF_VARS.fd",
                    )
                    val guestVm = vm.copy(
                        isoPathOverride = guestIso,
                        diskPath = guestDisk,
                        floppyAPath = guestFloppyA,
                        floppyBPath = guestFloppyB,
                        usbRemovablePath = guestUsbRemovable,
                        secondaryIsoPath = resolvedSecondary,
                        vgaAdapter = resolvedVga,
                        sharedFolderMode = resolvedShareMode,
                    )
                    val guestAudioWav = if (audioFilePath.isNotBlank()) "/run/audio_${vm.id}.wav" else ""
                    val guestModemSock = if (modemFilePath.isNotBlank()) "/run/modem_${vm.id}.sock" else ""
                    val qemuArgs = QemuCommandBuilder.buildArguments(
                        vm = guestVm,
                        env = guestEnv,
                        hasKvm = hasKvm,
                        perVmOvmfVarsPath = guestVars,
                        displaySocketPath = guestSocket,
                        sharedFolderGuestPath = if (vm.enableSharedFolder) "/shared" else "",
                        audioWavPath = guestAudioWav,
                        modemSocketPath = guestModemSock,
                    )
                    val varsDir = File(appContext.filesDir, "qemu/vars").apply { mkdirs() }
                    val extraBinds = if (needsSdcardBind && File("/sdcard").exists()) {
                        listOf("-b", "/sdcard")
                    } else {
                        emptyList()
                    }
                    val prootArgs = listOf(
                        alpineStatus.prootPath!!,
                        "--link2symlink",
                        "-0",
                        "-r", alpineManager.rootfsDir.absolutePath,
                        "-b", "/dev",
                        "-b", "/proc",
                        "-b", "/sys",
                        "-b", "${alpineManager.isosDir.absolutePath}:/isos",
                        "-b", "${alpineManager.disksDir.absolutePath}:/disks",
                        "-b", "$hostSharedDir:/shared",
                        "-b", "${alpineManager.firmwareDir.absolutePath}:/firmware",
                        "-b", "${runtimeDir.absolutePath}:/run",
                        "-b", "${varsDir.absolutePath}:/vars",
                        "-b", "${appContext.cacheDir.absolutePath}:/tmp",
                    ) + extraBinds + listOf("-w", "/root") + qemuArgs

                    ProcessBuilder(prootArgs).redirectErrorStream(true).apply {
                        appContext.cacheDir.mkdirs()
                        runCatching {
                            val resolv = File(alpineManager.rootfsDir, "etc/resolv.conf")
                            if (!resolv.exists() || resolv.readText().isBlank()) {
                                resolv.parentFile?.mkdirs()
                                resolv.writeText("nameserver 8.8.8.8\nnameserver 1.1.1.1\n")
                            }
                        }
                        val e = environment()
                        alpineStatus.nativeLibDir?.let { e["LD_LIBRARY_PATH"] = it }
                        alpineStatus.prootLoaderPath?.let { e["PROOT_LOADER"] = it }
                        alpineStatus.prootLoader32Path?.let { e["PROOT_LOADER_32"] = it }
                        e["PROOT_TMP_DIR"] = appContext.cacheDir.absolutePath
                        // Inside the PRoot guest, cacheDir is bind-mounted to /tmp.
                        // Inheriting Android's host TMPDIR causes QEMU snapshot=on to fail.
                        e["TMPDIR"] = "/tmp"
                        e["TMP"] = "/tmp"
                        e["TEMP"] = "/tmp"
                        e["PATH"] = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
                    }
                } else {
                    runCatching { File(env.qemuBinaryPath).setExecutable(true, true) }
                    val hostSharedDir = vm.sharedFolderPath.takeIf { it.isNotBlank() && File(it).isDirectory }
                        ?: File(appContext.filesDir, "shared").apply { mkdirs() }.absolutePath
                    val args = QemuCommandBuilder.buildArguments(
                        vm = vm,
                        env = env,
                        hasKvm = hasKvm,
                        perVmOvmfVarsPath = perVmVarsPath,
                        displaySocketPath = socketFilePath,
                        sharedFolderGuestPath = if (vm.enableSharedFolder) hostSharedDir else "",
                    )
                    ProcessBuilder(args).redirectErrorStream(true)
                }

                log(LogLevel.QEMU, "Exec", processBuilder.command().joinToString(" "))

                val process = processBuilder.start()
                localProcess = process
                _vmStatus.value = VmStatus.RUNNING

                if (audioFilePath.isNotBlank()) {
                    wavAudioPlayer.start(audioFilePath)
                }
                if (modemFilePath.isNotBlank()) {
                    modemServer.start(modemFilePath)
                }

                val watchedSocket = socketFilePath
                scope.launch {
                    delay(400)
                    if (localProcess?.isAlive == true && _vmStatus.value == VmStatus.RUNNING) {
                        startServiceNotification(vm)
                    }
                    repeat(20) {
                        delay(300)
                        if (localProcess?.isAlive != true) return@launch
                        if (watchedSocket.isNotBlank() && File(watchedSocket).exists()) {
                            vncClient.connectUnixSocket(watchedSocket, vm.vncPassword)
                            return@launch
                        }
                    }
                    if (localProcess?.isAlive == true) {
                        vncClient.connect(vm.vncHost, vm.vncPort, vm.vncPassword)
                    }
                }

                BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        line?.let { log(LogLevel.QEMU, "QEMU", it) }
                    }
                }

                val code = process.waitFor()
                log(
                    if (code == 0) LogLevel.INFO else LogLevel.ERROR,
                    "Engine",
                    "Runtime exited with code $code",
                )
                _vmStatus.value = if (code == 0) VmStatus.STOPPED else VmStatus.ERROR
            } catch (t: Throwable) {
                log(LogLevel.ERROR, "Engine", "Failed to start runtime: ${t.message ?: t::class.java.simpleName}")
                _vmStatus.value = VmStatus.ERROR
            } finally {
                vncClient.disconnect()
                wavAudioPlayer.stop()
                modemServer.stop()
                runCatching {
                    if (socketFilePath.isNotBlank()) File(socketFilePath).delete()
                    if (audioFilePath.isNotBlank()) File(audioFilePath).delete()
                    if (modemFilePath.isNotBlank()) File(modemFilePath).delete()
                }
                if (activeDisplaySocketPath == socketFilePath) {
                    activeDisplaySocketPath = ""
                }
                if (activeAudioWavPath == audioFilePath) {
                    activeAudioWavPath = ""
                }
                if (activeModemSocketPath == modemFilePath) {
                    activeModemSocketPath = ""
                }
                stopServiceNotification()
                localProcess = null
            }
        }
    }

    fun reconnectVnc() {
        val vm = _activeVm.value ?: return
        if (activeDisplaySocketPath.isNotBlank() && File(activeDisplaySocketPath).exists()) {
            vncClient.connectUnixSocket(activeDisplaySocketPath, vm.vncPassword)
        } else {
            vncClient.connect(vm.vncHost, vm.vncPort, vm.vncPassword)
        }
    }

    @Volatile
    private var foregroundServiceStarted = false

    fun stopVm(fromService: Boolean = false) {
        val vm = _activeVm.value
        log(LogLevel.INFO, "Engine", "Stopping VM '${vm?.name ?: "active"}'...")
        vncClient.disconnect()
        wavAudioPlayer.stop()
        modemServer.stop()
        if (vm != null) {
            scope.launch {
                QmpClient(vm.qmpHost, vm.qmpPort).quit()
            }
        }
        runCatching { localProcess?.destroy() }
        localProcess = null
        processJob?.cancel()
        processJob = null
        _vmStatus.value = VmStatus.STOPPED
        if (!fromService) {
            stopServiceNotification()
        } else {
            foregroundServiceStarted = false
        }
    }

    /**
     * Restarts the active VM with a 10s firmware splash window, waits for the
     * previous session to disconnect and the fresh console to connect, then sends
     * rapid Esc / F2 / F12 taps so both UEFI (OVMF) and SeaBIOS enter setup/menu.
     */
    fun rebootIntoBios() {
        val vm = _activeVm.value ?: return
        log(LogLevel.INFO, "BIOS", "Restarting '${vm.name}' into BIOS / Boot menu…")
        val hadActiveConnection = vncClient.state.value is com.omnidesk.app.qemu.vnc.VncState.Connected
        startVm(vm.copy(bootToBios = true))
        scope.launch {
            if (hadActiveConnection) {
                // Wait for old session to tear down so we don't fire hotkeys at the dying VM
                var waited = 0
                while (vncClient.state.value is com.omnidesk.app.qemu.vnc.VncState.Connected && waited < 2000) {
                    delay(100)
                    waited += 100
                }
            }
            // Wait for the fresh QEMU display socket to connect
            repeat(60) {
                delay(200)
                if (vncClient.state.value is com.omnidesk.app.qemu.vnc.VncState.Connected) {
                    sendBiosHotkeys(burstCount = 8)
                    return@launch
                }
            }
        }
    }

    /**
     * Sends Esc, F2, and F12 hotkey taps to catch UEFI (OVMF) Setup or SeaBIOS Boot Menu.
     */
    fun sendBiosHotkeys(burstCount: Int = 3) {
        scope.launch {
            repeat(burstCount) {
                vncClient.sendKeyTap(com.omnidesk.app.qemu.vnc.X11Keysyms.ESCAPE)
                delay(90)
                vncClient.sendKeyTap(com.omnidesk.app.qemu.vnc.X11Keysyms.F2)
                delay(90)
                vncClient.sendKeyTap(com.omnidesk.app.qemu.vnc.X11Keysyms.F12)
                delay(90)
            }
        }
    }

    fun sendQmpAction(label: String, block: suspend (QmpClient) -> Result<org.json.JSONObject>) {
        val vm = _activeVm.value ?: return
        val client = QmpClient(vm.qmpHost, vm.qmpPort)
        scope.launch {
            val result = block(client)
            result.onSuccess { resp ->
                log(LogLevel.QMP, "QMP", "$label -> $resp")
                when (label) {
                    "Pause" -> _vmStatus.value = VmStatus.PAUSED
                    "Resume" -> _vmStatus.value = VmStatus.RUNNING
                    "Quit" -> _vmStatus.value = VmStatus.STOPPED
                }
            }.onFailure { err ->
                log(LogLevel.WARN, "QMP", "$label failed: ${err.message}")
            }
        }
    }

    fun hotSwapCdrom(isoPath: String, deviceId: String = "installiso") =
        sendQmpAction("Swap CD") { it.swapCdromIso(isoPath, deviceId) }

    fun hotEjectCdrom(deviceId: String = "installiso") =
        sendQmpAction("Eject CD") { it.ejectCdrom(deviceId) }

    fun hotSwapFloppy(imgPath: String, deviceId: String = "floppy0") =
        sendQmpAction("Swap Floppy") { it.swapFloppy(imgPath, deviceId) }

    fun hotEjectFloppy(deviceId: String = "floppy0") =
        sendQmpAction("Eject Floppy") { it.ejectFloppy(deviceId) }

    fun hotSetNetworkLink(up: Boolean, netId: String = "net0") =
        sendQmpAction(if (up) "Net Link UP" else "Net Link DOWN") { it.setNetworkLink(up, netId) }

    fun hotSetBalloonRamMb(ramMb: Int) =
        sendQmpAction("RAM Balloon ${ramMb}M") { it.setBalloonRamMb(ramMb) }

    fun hotPlugUsbDrive(imagePath: String, driveId: String = "usbhot0", format: String = "raw") =
        sendQmpAction("Hot-Plug USB") { it.hotplugUsbDrive(imagePath, driveId, format) }

    fun hotUnplugDevice(deviceId: String) =
        sendQmpAction("Unplug $deviceId") { it.unplugDevice(deviceId) }

    fun reconnectModem() {
        val vm = _activeVm.value ?: return
        if (vm.enableModem && activeModemSocketPath.isNotBlank()) {
            modemServer.stop()
            modemServer.start(activeModemSocketPath)
            log(LogLevel.INFO, "Modem", "Reconnected virtual Hayes 56K modem")
        }
    }

    fun setAudioVolume(volume: Float) = wavAudioPlayer.setVolume(volume)
    fun getAudioVolume(): Float = wavAudioPlayer.getVolume()
    fun setAudioEqEnabled(enabled: Boolean) = wavAudioPlayer.setEqualizerEnabled(enabled)

    private fun tryLaunchInTermux(scriptContent: String): Boolean {
        return runCatching {
            val intent = Intent().apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                action = "com.termux.RUN_COMMAND"
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", scriptContent))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
                putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
            }
            appContext.startService(intent)
            true
        }.getOrDefault(false)
    }

    private fun startServiceNotification(vm: VmConfig) {
        if (foregroundServiceStarted) return
        runCatching {
            val intent = Intent(appContext, VmRuntimeService::class.java).apply {
                action = VmRuntimeService.ACTION_START
                putExtra(VmRuntimeService.EXTRA_VM_NAME, vm.name)
                putExtra(VmRuntimeService.EXTRA_VM_SPECS, "${vm.ramMb} MB RAM · ${vm.cpuCores} vCPU")
            }
            appContext.startForegroundService(intent)
            foregroundServiceStarted = true
        }.onFailure { err ->
            log(LogLevel.WARN, "Service", "Could not start notification: ${err.message}")
        }
    }

    private fun stopServiceNotification() {
        if (!foregroundServiceStarted) return
        foregroundServiceStarted = false
        runCatching {
            appContext.stopService(Intent(appContext, VmRuntimeService::class.java))
        }
    }
}
