package com.omnidesk.app

import android.app.Application
import com.omnidesk.app.display.DisplayController
import com.omnidesk.app.lan.LanDesktopServer
import com.omnidesk.app.linux.NativeLinuxManager
import com.omnidesk.app.oem.DetectedDevice
import com.omnidesk.app.oem.OemCompatibility
import com.omnidesk.app.qemu.data.VmRepository
import com.omnidesk.app.qemu.engine.AlpineRootfsManager
import com.omnidesk.app.qemu.engine.EmbeddedTerminal
import com.omnidesk.app.qemu.engine.FirmwareInstaller
import com.omnidesk.app.qemu.engine.IsoDownloader
import com.omnidesk.app.qemu.service.VmProcessManager
import com.omnidesk.app.qemu.vnc.RfbClient
import com.omnidesk.app.qemu.vnc.VncState
import com.omnidesk.app.shizuku.ShizukuBridge
import com.omnidesk.app.tv.TvDiscoveryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OmniDeskApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var preferences: AppPreferences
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
    lateinit var nativeLinux: NativeLinuxManager
        private set
    lateinit var displayController: DisplayController
        private set
    lateinit var lanServer: LanDesktopServer
        private set
    lateinit var tvDiscovery: TvDiscoveryManager
        private set

    fun activeRfbClient(): RfbClient? = when {
        nativeLinux.vncClient.state.value is VncState.Connected -> nativeLinux.vncClient
        processManager.vncClient.state.value is VncState.Connected -> processManager.vncClient
        else -> null
    }

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        detectedDevice = OemCompatibility.detectCurrentDevice()
        shizukuBridge = ShizukuBridge(this)

        alpineManager = AlpineRootfsManager(this)
        vmRepository = VmRepository(this)
        processManager = VmProcessManager(this)
        terminal = EmbeddedTerminal(this, alpineManager)
        isoDownloader = IsoDownloader(this)
        nativeLinux = NativeLinuxManager(this, alpineManager)

        displayController = DisplayController(
            context = this,
            rfbClientProvider = { activeRfbClient() },
        )
        lanServer = LanDesktopServer(
            displayController = displayController,
            rfbClientProvider = { activeRfbClient() },
        )
        tvDiscovery = TvDiscoveryManager(this)

        appScope.launch {
            runCatching { FirmwareInstaller.ensureBundledFirmwareInstalled(this@OmniDeskApp) }
        }
    }
}
