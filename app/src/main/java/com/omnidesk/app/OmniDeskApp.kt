package com.omnidesk.app

import android.app.Application
import com.omnidesk.app.desktop.DesktopPreferences
import com.omnidesk.app.desktop.DesktopWindowController
import com.omnidesk.app.display.DisplayController
import com.omnidesk.app.display.VirtualDisplayLab
import com.omnidesk.app.lan.LanDesktopServer
import com.omnidesk.app.oem.DetectedDevice
import com.omnidesk.app.oem.OemCompatibility
import com.omnidesk.app.qemu.data.VmRepository
import com.omnidesk.app.qemu.engine.AlpineRootfsManager
import com.omnidesk.app.qemu.engine.EmbeddedTerminal
import com.omnidesk.app.qemu.engine.FirmwareInstaller
import com.omnidesk.app.qemu.engine.IsoDownloader
import com.omnidesk.app.qemu.service.VmProcessManager
import com.omnidesk.app.shizuku.ShizukuBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OmniDeskApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var preferences: DesktopPreferences
        private set
    lateinit var desktopController: DesktopWindowController
        private set
    lateinit var detectedDevice: DetectedDevice
        private set
    lateinit var shizukuBridge: ShizukuBridge
        private set
    lateinit var alpineManager: AlpineRootfsManager
        private set
    lateinit var vmRepository: VmRepository
        private set
    lateinit var processManager: VmProcessManager
        private set
    lateinit var terminal: EmbeddedTerminal
        private set
    lateinit var isoDownloader: IsoDownloader
        private set
    lateinit var virtualDisplayLab: VirtualDisplayLab
        private set
    lateinit var displayController: DisplayController
        private set
    lateinit var lanServer: LanDesktopServer
        private set
    lateinit var tvDiscovery: com.omnidesk.app.tv.TvDiscoveryManager
        private set
    lateinit var nativeLinux: com.omnidesk.app.linux.NativeLinuxManager
        private set

    fun activeRfbClient(): com.omnidesk.app.qemu.vnc.RfbClient? = when {
        nativeLinux.vncClient.state.value is com.omnidesk.app.qemu.vnc.VncState.Connected -> nativeLinux.vncClient
        processManager.vncClient.state.value is com.omnidesk.app.qemu.vnc.VncState.Connected -> processManager.vncClient
        else -> null
    }

    override fun onCreate() {
        super.onCreate()
        preferences = DesktopPreferences(this)
        desktopController = DesktopWindowController()
        detectedDevice = OemCompatibility.detectCurrentDevice()
        shizukuBridge = ShizukuBridge(this)

        alpineManager = AlpineRootfsManager(this)
        vmRepository = VmRepository(this)
        processManager = VmProcessManager(this)
        terminal = EmbeddedTerminal(this, alpineManager)
        isoDownloader = IsoDownloader(this)
        nativeLinux = com.omnidesk.app.linux.NativeLinuxManager(this, alpineManager)

        virtualDisplayLab = VirtualDisplayLab(
            context = this,
            preferences = preferences,
            controller = desktopController,
            terminal = terminal,
            shizuku = shizukuBridge,
            processManager = processManager,
        )
        displayController = DisplayController(
            context = this,
            preferences = preferences,
            desktopController = desktopController,
            terminal = terminal,
            shizuku = shizukuBridge,
            processManager = processManager,
        )
        lanServer = LanDesktopServer(
            preferences = preferences,
            desktopController = desktopController,
            virtualDisplayLab = virtualDisplayLab,
            displayController = displayController,
            rfbClientProvider = { activeRfbClient() },
        )
        tvDiscovery = com.omnidesk.app.tv.TvDiscoveryManager(this)

        appScope.launch {
            runCatching { FirmwareInstaller.ensureBundledFirmwareInstalled(this@OmniDeskApp) }
        }
    }
}
