package com.omnidesk.app.qemu.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.io.File

/**
 * Persists VM configurations in app-private JSON storage.
 * Replaces Debian with Rooted Android-x86 PC OS (built-in su + Magisk ready)
 * and Bliss OS 16 (Android 13 PC), alongside fast-boot GUI Linux ISOs.
 */
class VmRepository(private val context: Context) {

    private val storeFile = File(context.filesDir, "vms.json")
    private val _vms = MutableStateFlow<List<VmConfig>>(emptyList())
    val vms: StateFlow<List<VmConfig>> = _vms.asStateFlow()

    init {
        val loaded = loadFromDisk()
        if (loaded.isEmpty() && !storeFile.exists()) {
            val preloaded = listOf(
                createRootedAndroidPcVm(),
                createBlissOs16Vm(),
                createTinyCoreGuiVm(),
                createCorePlusGuiVm(),
                createAlpineVirtVm(),
            )
            _vms.value = preloaded
            saveToDisk(preloaded)
        } else {
            // Upgrade path: drop legacy Debian preload and ensure Rooted Android PC + GUI VMs exist
            val cleaned = loaded.filterNot { it.id == "preloaded-debian-13" || it.id == "preloaded-android-x86" }
            val missing = buildList {
                if (cleaned.none { it.id == "preloaded-android-pc-rooted" }) add(createRootedAndroidPcVm())
                if (cleaned.none { it.id == "preloaded-bliss-os-16" }) add(createBlissOs16Vm())
                if (cleaned.none { it.id == "preloaded-tinycore-gui" }) add(createTinyCoreGuiVm())
                if (cleaned.none { it.id == "preloaded-coreplus-gui" }) add(createCorePlusGuiVm())
            }
            val merged = missing + cleaned
            _vms.value = merged
            if (merged.size != loaded.size || missing.isNotEmpty()) saveToDisk(merged)
        }
    }

    private fun createRootedAndroidPcVm(): VmConfig = VmConfig(
        id = "preloaded-android-pc-rooted",
        name = "Android PC OS (Rooted · su + Magisk)",
        preset = VmPreset.ANDROID_17_PC,
        executionMode = VmExecutionMode.LOCAL_BINARY,
        isoDisplayName = "android-x86_64-9.0-r2.iso",
        isoPathOverride = File(context.filesDir, "isos/android-x86_64-9.0-r2.iso").absolutePath,
        cloudIsoUrl = "https://sourceforge.net/projects/android-x86/files/Release%209.0/android-x86_64-9.0-r2.iso/download",
        diskFormat = DiskFormat.QCOW2,
        diskSizeGb = 16,
        ramMb = 2048,
        cpuCores = 4,
        machineType = "pc",
        cpuModel = "qemu64",
        performanceProfile = PerformanceProfile.TURBO_MAX,
        useMultiThreadTcg = true,
        tbCacheMb = PerformanceProfile.TURBO_MAX.tbCacheMb,
        preferKvmIfAvailable = true,
        firmware = BootFirmware.LEGACY_BIOS,
        bootFromIsoFirst = true,
        storageBus = StorageBus.IDE,
        networkAdapter = NetworkAdapter.VIRTIO_NET,
        vgaAdapter = VgaAdapter.STD_VGA,
        enableUsbTablet = true,
        enableAudio = true,
        enableAllDrivers = true,
        enableSharedFolder = true,
    )

    private fun createBlissOs16Vm(): VmConfig = VmConfig(
        id = "preloaded-bliss-os-16",
        name = "Bliss OS 16 (Android 13 PC · Root-ready)",
        preset = VmPreset.ANDROID_17_PC,
        executionMode = VmExecutionMode.LOCAL_BINARY,
        isoDisplayName = "Bliss-v16.9.7-x86_64-OFFICIAL-foss-20241011.iso",
        isoPathOverride = File(context.filesDir, "isos/Bliss-v16.9.7-x86_64-OFFICIAL-foss-20241011.iso").absolutePath,
        cloudIsoUrl = "https://sourceforge.net/projects/blissos-x86/files/Official/BlissOS16/FOSS/Generic/Bliss-v16.9.7-x86_64-OFFICIAL-foss-20241011.iso/download",
        diskFormat = DiskFormat.QCOW2,
        diskSizeGb = 24,
        ramMb = 3072,
        cpuCores = 4,
        machineType = "q35",
        cpuModel = "max",
        performanceProfile = PerformanceProfile.TURBO_MAX,
        useMultiThreadTcg = true,
        tbCacheMb = PerformanceProfile.TURBO_MAX.tbCacheMb,
        preferKvmIfAvailable = true,
        firmware = BootFirmware.UEFI_OVMF,
        bootFromIsoFirst = true,
        storageBus = StorageBus.VIRTIO_SCSI,
        networkAdapter = NetworkAdapter.VIRTIO_NET,
        vgaAdapter = VgaAdapter.STD_VGA,
        enableUsbTablet = true,
        enableAudio = true,
        enableAllDrivers = true,
        enableSharedFolder = true,
    )

    private fun createTinyCoreGuiVm(): VmConfig = VmConfig(
        id = "preloaded-tinycore-gui",
        name = "TinyCore Linux (Full GUI · 26 MB)",
        preset = VmPreset.WINDOWS_LEGACY,
        executionMode = VmExecutionMode.LOCAL_BINARY,
        isoDisplayName = "TinyCore-17.1.iso",
        isoPathOverride = File(context.filesDir, "isos/TinyCore-17.1.iso").absolutePath,
        cloudIsoUrl = "http://www.tinycorelinux.net/17.x/x86/release/TinyCore-17.1.iso",
        diskFormat = DiskFormat.QCOW2,
        diskSizeGb = 4,
        ramMb = 512,
        cpuCores = 1,
        machineType = "pc",
        cpuModel = "qemu64",
        performanceProfile = PerformanceProfile.BALANCED,
        useMultiThreadTcg = true,
        tbCacheMb = PerformanceProfile.BALANCED.tbCacheMb,
        preferKvmIfAvailable = true,
        firmware = BootFirmware.LEGACY_BIOS,
        bootFromIsoFirst = true,
        storageBus = StorageBus.IDE,
        networkAdapter = NetworkAdapter.RTL8139,
        vgaAdapter = VgaAdapter.STD_VGA,
        enableUsbTablet = true,
        enableAudio = false,
        enableAllDrivers = true,
        enableSharedFolder = true,
    )

    private fun createCorePlusGuiVm(): VmConfig = VmConfig(
        id = "preloaded-coreplus-gui",
        name = "CorePlus Linux (Multi-WM GUI · 276 MB)",
        preset = VmPreset.WINDOWS_LEGACY,
        executionMode = VmExecutionMode.LOCAL_BINARY,
        isoDisplayName = "CorePlus-current.iso",
        isoPathOverride = File(context.filesDir, "isos/CorePlus-current.iso").absolutePath,
        cloudIsoUrl = "http://www.tinycorelinux.net/17.x/x86/release/CorePlus-current.iso",
        diskFormat = DiskFormat.QCOW2,
        diskSizeGb = 8,
        ramMb = 1024,
        cpuCores = 2,
        machineType = "pc",
        cpuModel = "qemu64",
        performanceProfile = PerformanceProfile.BALANCED,
        useMultiThreadTcg = true,
        tbCacheMb = PerformanceProfile.BALANCED.tbCacheMb,
        preferKvmIfAvailable = true,
        firmware = BootFirmware.LEGACY_BIOS,
        bootFromIsoFirst = true,
        storageBus = StorageBus.IDE,
        networkAdapter = NetworkAdapter.RTL8139,
        vgaAdapter = VgaAdapter.STD_VGA,
        enableUsbTablet = true,
        enableAudio = false,
        enableAllDrivers = true,
        enableSharedFolder = true,
    )

    private fun createAlpineVirtVm(): VmConfig = VmConfig(
        id = "preloaded-alpine-virt",
        name = "Alpine Linux (Console · 66 MB)",
        preset = VmPreset.LINUX_MODERN,
        executionMode = VmExecutionMode.LOCAL_BINARY,
        isoDisplayName = "alpine-virt-3.21.3-x86_64.iso",
        isoPathOverride = File(context.filesDir, "isos/alpine-virt-3.21.3-x86_64.iso").absolutePath,
        cloudIsoUrl = "https://dl-cdn.alpinelinux.org/alpine/v3.21/releases/x86_64/alpine-virt-3.21.3-x86_64.iso",
        diskFormat = DiskFormat.QCOW2,
        diskSizeGb = 8,
        ramMb = 1024,
        cpuCores = 2,
        machineType = "q35",
        cpuModel = "max",
        performanceProfile = PerformanceProfile.BALANCED,
        useMultiThreadTcg = true,
        tbCacheMb = PerformanceProfile.BALANCED.tbCacheMb,
        preferKvmIfAvailable = true,
        firmware = BootFirmware.UEFI_OVMF,
        bootFromIsoFirst = true,
        storageBus = StorageBus.VIRTIO_SCSI,
        networkAdapter = NetworkAdapter.VIRTIO_NET,
        vgaAdapter = VgaAdapter.STD_VGA,
        enableUsbTablet = true,
        enableAudio = false,
        enableAllDrivers = true,
        enableSharedFolder = true,
    )

    fun getVm(id: String): VmConfig? = _vms.value.firstOrNull { it.id == id }

    fun upsertVm(vm: VmConfig) {
        val current = _vms.value.toMutableList()
        val index = current.indexOfFirst { it.id == vm.id }
        if (index >= 0) current[index] = vm else current.add(0, vm)
        _vms.value = current
        saveToDisk(current)
    }

    fun deleteVm(id: String) {
        val updated = _vms.value.filterNot { it.id == id }
        _vms.value = updated
        saveToDisk(updated)
    }

    fun markStarted(id: String) {
        val existing = getVm(id) ?: return
        upsertVm(existing.copy(lastStartedAtMs = System.currentTimeMillis()))
    }

    private fun loadFromDisk(): List<VmConfig> {
        if (!storeFile.exists()) return emptyList()
        return runCatching {
            val raw = storeFile.readText(Charsets.UTF_8)
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) add(VmConfig.fromJson(arr.getJSONObject(i)))
            }
        }.getOrElse { emptyList() }
    }

    private fun saveToDisk(list: List<VmConfig>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            val temp = File(context.filesDir, "vms.json.tmp")
            temp.writeText(arr.toString(2), Charsets.UTF_8)
            if (storeFile.exists()) storeFile.delete()
            temp.renameTo(storeFile)
        }
    }
}
