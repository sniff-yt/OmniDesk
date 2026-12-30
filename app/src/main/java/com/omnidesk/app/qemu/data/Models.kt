package com.omnidesk.app.qemu.data

import org.json.JSONObject
import java.util.UUID

enum class VmPreset(
    val displayName: String,
    val shortLabel: String,
    val defaultRamMb: Int,
    val defaultCores: Int,
    val defaultDiskGb: Int,
    val defaultFirmware: BootFirmware,
    val defaultMachine: String,
    val defaultCpu: String,
    val defaultTpm: Boolean,
    val defaultSecureBoot: Boolean,
    val defaultStorageBus: StorageBus,
    val defaultNetworkAdapter: NetworkAdapter,
    val defaultVga: VgaAdapter,
    val summary: String,
) {
    WINDOWS_11(
        displayName = "Windows 11 (x86_64)",
        shortLabel = "Win 11",
        defaultRamMb = 4096,
        defaultCores = 4,
        defaultDiskGb = 64,
        defaultFirmware = BootFirmware.UEFI_OVMF,
        defaultMachine = "q35",
        defaultCpu = "max",
        defaultTpm = true,
        defaultSecureBoot = true,
        defaultStorageBus = StorageBus.SATA_AHCI,
        defaultNetworkAdapter = NetworkAdapter.E1000E,
        defaultVga = VgaAdapter.RAMFB,
        summary = "UEFI + Q35 + TPM 2.0 + SATA AHCI (compatible with official & Tiny11 ISOs)",
    ),
    WINDOWS_10(
        displayName = "Windows 10 (x86_64)",
        shortLabel = "Win 10",
        defaultRamMb = 3072,
        defaultCores = 4,
        defaultDiskGb = 40,
        defaultFirmware = BootFirmware.UEFI_OVMF,
        defaultMachine = "q35",
        defaultCpu = "max",
        defaultTpm = false,
        defaultSecureBoot = false,
        defaultStorageBus = StorageBus.SATA_AHCI,
        defaultNetworkAdapter = NetworkAdapter.E1000E,
        defaultVga = VgaAdapter.STD_VGA,
        summary = "UEFI + Q35 + SATA AHCI + e1000e network (ideal for Win 10 & Tiny10)",
    ),
    WINDOWS_7(
        displayName = "Windows 7 / Vista",
        shortLabel = "Win 7",
        defaultRamMb = 2048,
        defaultCores = 2,
        defaultDiskGb = 32,
        defaultFirmware = BootFirmware.LEGACY_BIOS,
        defaultMachine = "pc",
        defaultCpu = "core2duo",
        defaultTpm = false,
        defaultSecureBoot = false,
        defaultStorageBus = StorageBus.IDE,
        defaultNetworkAdapter = NetworkAdapter.RTL8139,
        defaultVga = VgaAdapter.STD_VGA,
        summary = "SeaBIOS + i440fx + Core 2 Duo + 2 GB RAM for Windows 7 / Vista",
    ),
    WINDOWS_XP(
        displayName = "Windows XP / 2000",
        shortLabel = "Win XP",
        defaultRamMb = 512,
        defaultCores = 1,
        defaultDiskGb = 12,
        defaultFirmware = BootFirmware.LEGACY_BIOS,
        defaultMachine = "pc",
        defaultCpu = "pentium3",
        defaultTpm = false,
        defaultSecureBoot = false,
        defaultStorageBus = StorageBus.IDE,
        defaultNetworkAdapter = NetworkAdapter.RTL8139,
        defaultVga = VgaAdapter.CIRRUS,
        summary = "SeaBIOS + Pentium III + Cirrus VGA + 512 MB RAM for Windows XP / 2000",
    ),
    WINDOWS_98(
        displayName = "Windows 98 / ME",
        shortLabel = "Win 98",
        defaultRamMb = 128,
        defaultCores = 1,
        defaultDiskGb = 4,
        defaultFirmware = BootFirmware.LEGACY_BIOS,
        defaultMachine = "pc",
        defaultCpu = "pentium2",
        defaultTpm = false,
        defaultSecureBoot = false,
        defaultStorageBus = StorageBus.IDE,
        defaultNetworkAdapter = NetworkAdapter.RTL8139,
        defaultVga = VgaAdapter.CIRRUS,
        summary = "SeaBIOS + Pentium II + Cirrus VGA + 128 MB RAM for Windows 98 / ME",
    ),
    WINDOWS_95(
        displayName = "Windows 95",
        shortLabel = "Win 95",
        defaultRamMb = 64,
        defaultCores = 1,
        defaultDiskGb = 2,
        defaultFirmware = BootFirmware.LEGACY_BIOS,
        defaultMachine = "pc",
        defaultCpu = "pentium",
        defaultTpm = false,
        defaultSecureBoot = false,
        defaultStorageBus = StorageBus.IDE,
        defaultNetworkAdapter = NetworkAdapter.NE2K_ISA,
        defaultVga = VgaAdapter.CIRRUS,
        summary = "SeaBIOS + Pentium + Cirrus VGA + NE2000 ISA net + 64 MB RAM for Windows 95",
    ),
    FREE_DOS(
        displayName = "FreeDOS / MS-DOS / Win 3.1",
        shortLabel = "DOS",
        defaultRamMb = 16,
        defaultCores = 1,
        defaultDiskGb = 1,
        defaultFirmware = BootFirmware.LEGACY_BIOS,
        defaultMachine = "pc",
        defaultCpu = "486",
        defaultTpm = false,
        defaultSecureBoot = false,
        defaultStorageBus = StorageBus.IDE,
        defaultNetworkAdapter = NetworkAdapter.NONE,
        defaultVga = VgaAdapter.CIRRUS,
        summary = "SeaBIOS + Intel 486 + 16 MB RAM for MS-DOS, FreeDOS & Windows 3.1",
    ),
    WINDOWS_LEGACY(
        displayName = "Windows 7 / XP",
        shortLabel = "Win Legacy",
        defaultRamMb = 1536,
        defaultCores = 2,
        defaultDiskGb = 20,
        defaultFirmware = BootFirmware.LEGACY_BIOS,
        defaultMachine = "pc",
        defaultCpu = "qemu64",
        defaultTpm = false,
        defaultSecureBoot = false,
        defaultStorageBus = StorageBus.IDE,
        defaultNetworkAdapter = NetworkAdapter.RTL8139,
        defaultVga = VgaAdapter.STD_VGA,
        summary = "SeaBIOS + i440fx + IDE + RTL8139 for fast legacy Windows booting",
    ),
    ANDROID_17_PC(
        displayName = "Android 17 (x86_64 PC)",
        shortLabel = "Android 17",
        defaultRamMb = 4096,
        defaultCores = 4,
        defaultDiskGb = 32,
        defaultFirmware = BootFirmware.UEFI_OVMF,
        defaultMachine = "q35",
        defaultCpu = "max",
        defaultTpm = false,
        defaultSecureBoot = false,
        defaultStorageBus = StorageBus.VIRTIO_SCSI,
        defaultNetworkAdapter = NetworkAdapter.VIRTIO_NET,
        defaultVga = VgaAdapter.STD_VGA,
        summary = "Preloaded PC profile: VirtIO SCSI/Net + Standard VGA + USB 3.0 + HD Audio",
    ),
    LINUX_MODERN(
        displayName = "Linux (Ubuntu / Debian / Alpine)",
        shortLabel = "Linux",
        defaultRamMb = 2048,
        defaultCores = 2,
        defaultDiskGb = 20,
        defaultFirmware = BootFirmware.UEFI_OVMF,
        defaultMachine = "q35",
        defaultCpu = "max",
        defaultTpm = false,
        defaultSecureBoot = false,
        defaultStorageBus = StorageBus.VIRTIO_SCSI,
        defaultNetworkAdapter = NetworkAdapter.VIRTIO_NET,
        defaultVga = VgaAdapter.STD_VGA,
        summary = "VirtIO SCSI + VirtIO Net + Standard VGA for reliable modern Linux ISOs",
    ),
    CUSTOM(
        displayName = "Custom PC ISO",
        shortLabel = "Custom",
        defaultRamMb = 2048,
        defaultCores = 2,
        defaultDiskGb = 32,
        defaultFirmware = BootFirmware.UEFI_OVMF,
        defaultMachine = "q35",
        defaultCpu = "max",
        defaultTpm = false,
        defaultSecureBoot = false,
        defaultStorageBus = StorageBus.SATA_AHCI,
        defaultNetworkAdapter = NetworkAdapter.E1000E,
        defaultVga = VgaAdapter.STD_VGA,
        summary = "Full manual control over QEMU flags, disks, and boot order",
    ),
}

enum class PerformanceProfile(val label: String, val tbCacheMb: Int, val note: String) {
    TURBO_MAX("Performance", 512, "Multi-thread emulation, 512 MB translation cache, fast disk I/O"),
    BALANCED("Balanced", 256, "Good speed with lower memory usage"),
    LOW_RAM("Low memory", 128, "Minimal cache for phones with less free RAM"),
}

enum class BootFirmware(val label: String) {
    UEFI_OVMF("UEFI (OVMF)"),
    LEGACY_BIOS("Legacy BIOS"),
}

enum class StorageBus(val label: String, val note: String) {
    SATA_AHCI("SATA (AHCI)", "Recommended for Windows Setup — works without extra drivers"),
    VIRTIO_SCSI("VirtIO SCSI", "Faster disk I/O — best for Linux, Android x86, or with virtio-win.iso"),
    IDE("IDE", "Legacy compatibility for Windows 7 / XP"),
}

enum class NetworkAdapter(val label: String, val qemuDevice: String) {
    E1000E("Intel e1000e", "e1000e"),
    E1000("Intel e1000", "e1000"),
    VIRTIO_NET("VirtIO", "virtio-net-pci"),
    RTL8139("Realtek RTL8139", "rtl8139"),
    NE2K_PCI("NE2000 PCI", "ne2k_pci"),
    NE2K_ISA("NE2000 ISA (Win 95)", "ne2k_isa"),
    PCNET("AMD PCnet (Win 95/XP)", "pcnet"),
    NONE("Disabled", ""),
}

enum class AudioAdapter(val label: String, val qemuDevice: String) {
    AUTO("Auto (Best for OS)", ""),
    INTEL_HDA("Intel HD Audio", "intel-hda"),
    AC97("Intel AC97 (Win XP/7)", "AC97"),
    ES1370("Ensoniq ES1370 (Win 98)", "ES1370"),
    SB16("Sound Blaster 16 (DOS/95)", "sb16"),
    CS4231A("Crystal CS4231A (Win 95/WSS)", "cs4231a"),
    ADLIB("AdLib FM (Retro)", "adlib"),
    NONE("Disabled", ""),
}

enum class VgaAdapter(val label: String, val qemuFlag: String) {
    STD_VGA("Standard VGA", "std"),
    VIRTIO_VGA("VirtIO GPU", "virtio"),
    VIRTIO_GL("VirtIO 3D (VirGL GL)", "virtio-gl"),
    QXL("QXL", "qxl"),
    VMWARE_SVGA("VMware SVGA", "vmware"),
    CIRRUS("Cirrus Logic", "cirrus"),
    RAMFB("UEFI GOP (ramfb)", "ramfb"),
    BOCHS_DISPLAY("Bochs Display", "bochs-display"),
    ATI_VGA("ATI Radeon VGA", "ati-vga"),
    NONE("Headless (None)", "none"),
}

enum class TargetArch(
    val label: String,
    val qemuBinary: String,
    val defaultMachine: String,
    val defaultCpu: String,
    val defaultVga: VgaAdapter,
    val defaultNetwork: NetworkAdapter,
    val note: String,
) {
    X86_64(
        label = "x86_64 (PC)",
        qemuBinary = "qemu-system-x86_64",
        defaultMachine = "q35",
        defaultCpu = "max",
        defaultVga = VgaAdapter.STD_VGA,
        defaultNetwork = NetworkAdapter.E1000E,
        note = "Windows, Linux, DOS, BSD, and Android x86_64",
    ),
    POWERPC(
        label = "PowerPC (PPC)",
        qemuBinary = "qemu-system-ppc",
        defaultMachine = "mac99,via=pmu",
        defaultCpu = "g4",
        defaultVga = VgaAdapter.STD_VGA,
        defaultNetwork = NetworkAdapter.RTL8139,
        note = "Classic Mac OS 9 / OS X PPC, Debian/Adélie/Void PowerPC",
    ),
    ARM64(
        label = "ARM64 (aarch64)",
        qemuBinary = "qemu-system-aarch64",
        defaultMachine = "virt",
        defaultCpu = "cortex-a72",
        defaultVga = VgaAdapter.VIRTIO_VGA,
        defaultNetwork = NetworkAdapter.VIRTIO_NET,
        note = "Alpine, Debian, Ubuntu Server, Fedora & Windows on ARM",
    ),
    ARM(
        label = "ARM (32-bit)",
        qemuBinary = "qemu-system-arm",
        defaultMachine = "virt",
        defaultCpu = "cortex-a15",
        defaultVga = VgaAdapter.VIRTIO_VGA,
        defaultNetwork = NetworkAdapter.VIRTIO_NET,
        note = "Lightweight 32-bit ARM Linux & embedded boards",
    ),
}

enum class BootOrderMode(val label: String, val qemuOrder: String) {
    CD_FIRST("CD / ISO first", "dc"),
    DISK_FIRST("Disk / .img first", "cd"),
    FLOPPY_FIRST("Floppy A: first", "acd"),
    USB_FIRST("USB / Removable", "dc"),
}

data class CpuModelOption(
    val qemuId: String,
    val label: String,
    val note: String,
)

object CpuModels {
    val options: List<CpuModelOption> = listOf(
        CpuModelOption("max", "Auto (Max)", "Best features available (host on KVM, max on TCG)"),
        CpuModelOption("qemu64", "QEMU 64-bit", "Broad x86_64 compatibility for Linux and Windows"),
        CpuModelOption("qemu32", "QEMU 32-bit", "Classic 32-bit x86 compatibility"),
        CpuModelOption("kvm64", "KVM 64-bit", "Stable virtualized x86_64 CPU profile"),
        CpuModelOption("Haswell", "Core (Haswell)", "4th-gen Intel Core — recommended for modern OSes"),
        CpuModelOption("Broadwell", "Core (Broadwell)", "5th-gen Intel Core desktop/laptop"),
        CpuModelOption("Skylake-Client", "Core (Skylake)", "6th-gen Intel Core desktop profile"),
        CpuModelOption("Skylake-Server", "Xeon (Skylake)", "Intel Xeon Scalable server CPU"),
        CpuModelOption("Cascadelake-Server", "Xeon (Cascade Lake)", "Intel Xeon 2nd-gen Scalable"),
        CpuModelOption("Cooperlake", "Xeon (Cooper Lake)", "High-throughput Intel Xeon with BF16"),
        CpuModelOption("Icelake-Server", "Xeon (Ice Lake)", "Modern Intel Xeon with AVX-512"),
        CpuModelOption("SapphireRapids", "Xeon (Sapphire Rapids)", "4th-gen Intel Xeon workstation/gaming profile"),
        CpuModelOption("Snowridge", "Atom (Snowridge)", "Modern low-power x86_64 SoC"),
        CpuModelOption("IvyBridge", "Core (Ivy Bridge)", "3rd-gen Intel Core with SSE4/AVX"),
        CpuModelOption("SandyBridge", "Core (Sandy Bridge)", "2nd-gen Intel Core with AVX support"),
        CpuModelOption("Westmere", "Core (Westmere)", "Intel Westmere architecture with AES-NI"),
        CpuModelOption("Nehalem", "Core i7 (Nehalem)", "1st-gen Intel Core i7 — good Windows 7/10 balance"),
        CpuModelOption("Penryn", "Core 2 (Penryn)", "Intel Core 2 45nm SSE4.1 profile"),
        CpuModelOption("core2duo", "Core 2 Duo", "Classic Intel Core 2 Duo for older Windows"),
        CpuModelOption("coreduo", "Core Duo", "32-bit Intel Core Duo (Yonah)"),
        CpuModelOption("EPYC", "AMD EPYC", "AMD Zen 1 EPYC server x86_64 processor"),
        CpuModelOption("EPYC-Rome", "AMD EPYC Rome (Zen 2)", "AMD Zen 2 gaming/workstation x86_64 profile"),
        CpuModelOption("EPYC-Milan", "AMD EPYC Milan (Zen 3)", "AMD Zen 3 gaming/server x86_64 processor"),
        CpuModelOption("EPYC-Genoa", "AMD EPYC Genoa (Zen 4)", "AMD Zen 4 modern AVX-512 x86_64 processor"),
        CpuModelOption("Dhyana", "Hygon Dhyana (Zen)", "AMD Zen-derived x86_64 processor"),
        CpuModelOption("Opteron_G3", "AMD Opteron G3", "Legacy AMD 64-bit server CPU"),
        CpuModelOption("phenom", "AMD Phenom", "AMD Phenom quad-core profile"),
        CpuModelOption("athlon", "AMD Athlon", "Classic 32-bit AMD Athlon"),
        CpuModelOption("pentium3", "Pentium III", "32-bit x86 for Windows XP / 2000"),
        CpuModelOption("pentium2", "Pentium II", "Retro x86 for Windows 98 / NT"),
        CpuModelOption("pentium", "Pentium", "Classic Pentium for Windows 95 / DOS"),
        CpuModelOption("486", "Intel 486", "Legacy x86 for DOS / Windows 3.1"),
    )
}

enum class DiskFormat(val label: String, val extension: String) {
    QCOW2("QCOW2", "qcow2"),
    RAW("RAW sparse", "img"),
}

enum class VmExecutionMode(val label: String, val subtitle: String) {
    LOCAL_BINARY("Built-in runtime", "Runs directly inside this app with an embedded display surface"),
    TERMUX_BRIDGE("External Termux", "Optional fallback using a Termux-installed QEMU binary"),
    REMOTE_HOST("Remote host", "Connects to a QEMU instance running on another machine"),
}

enum class VmStatus(val label: String) {
    STOPPED("Stopped"),
    STARTING("Starting"),
    RUNNING("Running"),
    PAUSED("Paused"),
    ERROR("Error"),
}

enum class DetectedOsFamily(val label: String) {
    WINDOWS_11("Windows 11"),
    WINDOWS_10("Windows 10"),
    WINDOWS_8("Windows 8 / 8.1"),
    WINDOWS_7("Windows 7 / Vista"),
    WINDOWS_XP("Windows XP / 2000"),
    WINDOWS_98("Windows 98 / ME"),
    WINDOWS_95("Windows 95"),
    MS_DOS("FreeDOS / MS-DOS"),
    WINDOWS_LEGACY("Windows (Legacy)"),
    ANDROID_X86("Android x86"),
    LINUX("Linux"),
    VIRTIO_DRIVERS("VirtIO Drivers"),
    UNKNOWN("PC Bootable Image"),
}

data class IsoMetadata(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val volumeId: String = "",
    val systemId: String = "",
    val publisherId: String = "",
    val isIso9660Valid: Boolean = false,
    val isElToritoBootable: Boolean = false,
    val likelyUefiCapable: Boolean = false,
    val detectedOs: DetectedOsFamily = DetectedOsFamily.UNKNOWN,
    val rawPathHint: String = "",
)

data class VirtualDiskInfo(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val filePath: String,
    val format: DiskFormat,
    val virtualSizeGb: Int,
    val actualSizeBytes: Long,
    val createdAtMs: Long = System.currentTimeMillis(),
)

enum class SharedFolderMode(val label: String, val note: String) {
    USB_FAT("USB drive (All OS)", "Shows up automatically as a read-only USB drive in Windows, Linux, and Android"),
    VIRTIO_9P("9p VirtIO (Linux R/W)", "Full read/write share: mount -t 9p -o trans=virtio,version=9p2000.L shared /mnt/shared"),
    BOTH("USB + 9p (Both)", "Exposes the folder as both a USB drive and a 9p VirtIO share"),
}

data class VmConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val preset: VmPreset = VmPreset.WINDOWS_11,
    val arch: TargetArch = TargetArch.X86_64,
    val useDeviceSpecs: Boolean = false,
    val executionMode: VmExecutionMode = VmExecutionMode.LOCAL_BINARY,
    val isoUri: String = "",
    val isoDisplayName: String = "",
    val isoPathOverride: String = "",
    val isoSizeBytes: Long = 0L,
    val secondaryIsoPath: String = "",
    val cloudIsoUrl: String = "",
    val diskPath: String = "",
    val diskFormat: DiskFormat = DiskFormat.QCOW2,
    val diskSizeGb: Int = 64,
    val ramMb: Int = 4096,
    val cpuCores: Int = 4,
    val machineType: String = "q35",
    val cpuModel: String = "max",
    val performanceProfile: PerformanceProfile = PerformanceProfile.TURBO_MAX,
    val useMultiThreadTcg: Boolean = true,
    val tbCacheMb: Int = 512,
    val preferKvmIfAvailable: Boolean = true,
    val firmware: BootFirmware = BootFirmware.UEFI_OVMF,
    val enableTpm2: Boolean = true,
    val enableSecureBoot: Boolean = false,
    val bootFromIsoFirst: Boolean = true,
    val bootOrderMode: BootOrderMode = BootOrderMode.CD_FIRST,
    val bootToBios: Boolean = false,
    val floppyAPath: String = "",
    val floppyBPath: String = "",
    val usbRemovablePath: String = "",
    val storageBus: StorageBus = StorageBus.SATA_AHCI,
    val networkAdapter: NetworkAdapter = NetworkAdapter.E1000E,
    val vgaAdapter: VgaAdapter = VgaAdapter.STD_VGA,
    val enableUsbTablet: Boolean = true,
    val enableAudio: Boolean = true,
    val audioAdapter: AudioAdapter = AudioAdapter.AUTO,
    val enableModem: Boolean = true,
    val enableAllDrivers: Boolean = true,
    val enableSharedFolder: Boolean = true,
    val sharedFolderPath: String = "",
    val sharedFolderMode: SharedFolderMode = SharedFolderMode.USB_FAT,
    val vncHost: String = "127.0.0.1",
    val vncDisplay: Int = 0,
    val vncPort: Int = 5900,
    val vncPassword: String = "",
    val qmpHost: String = "127.0.0.1",
    val qmpPort: Int = 4444,
    val extraArgs: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastStartedAtMs: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("preset", preset.name)
        put("arch", arch.name)
        put("useDeviceSpecs", useDeviceSpecs)
        put("executionMode", executionMode.name)
        put("isoUri", isoUri)
        put("isoDisplayName", isoDisplayName)
        put("isoPathOverride", isoPathOverride)
        put("isoSizeBytes", isoSizeBytes)
        put("secondaryIsoPath", secondaryIsoPath)
        put("cloudIsoUrl", cloudIsoUrl)
        put("diskPath", diskPath)
        put("diskFormat", diskFormat.name)
        put("diskSizeGb", diskSizeGb)
        put("ramMb", ramMb)
        put("cpuCores", cpuCores)
        put("machineType", machineType)
        put("cpuModel", cpuModel)
        put("performanceProfile", performanceProfile.name)
        put("useMultiThreadTcg", useMultiThreadTcg)
        put("tbCacheMb", tbCacheMb)
        put("preferKvmIfAvailable", preferKvmIfAvailable)
        put("firmware", firmware.name)
        put("enableTpm2", enableTpm2)
        put("enableSecureBoot", enableSecureBoot)
        put("bootFromIsoFirst", bootFromIsoFirst)
        put("bootOrderMode", bootOrderMode.name)
        put("bootToBios", bootToBios)
        put("floppyAPath", floppyAPath)
        put("floppyBPath", floppyBPath)
        put("usbRemovablePath", usbRemovablePath)
        put("storageBus", storageBus.name)
        put("networkAdapter", networkAdapter.name)
        put("vgaAdapter", vgaAdapter.name)
        put("enableUsbTablet", enableUsbTablet)
        put("enableAudio", enableAudio)
        put("audioAdapter", audioAdapter.name)
        put("enableModem", enableModem)
        put("enableAllDrivers", enableAllDrivers)
        put("enableSharedFolder", enableSharedFolder)
        put("sharedFolderPath", sharedFolderPath)
        put("sharedFolderMode", sharedFolderMode.name)
        put("vncHost", vncHost)
        put("vncDisplay", vncDisplay)
        put("vncPort", vncPort)
        put("vncPassword", vncPassword)
        put("qmpHost", qmpHost)
        put("qmpPort", qmpPort)
        put("extraArgs", extraArgs)
        put("createdAtMs", createdAtMs)
        put("lastStartedAtMs", lastStartedAtMs)
    }

    companion object {
        private inline fun <reified T : Enum<T>> enumOrDefault(name: String, fallback: T): T =
            enumValues<T>().firstOrNull { it.name == name } ?: fallback

        fun fromJson(obj: JSONObject): VmConfig = VmConfig(
            id = obj.optString("id", UUID.randomUUID().toString()),
            name = obj.optString("name", "Windows VM"),
            preset = enumOrDefault(obj.optString("preset"), VmPreset.WINDOWS_11),
            arch = enumOrDefault(obj.optString("arch"), TargetArch.X86_64),
            useDeviceSpecs = obj.optBoolean("useDeviceSpecs", false),
            executionMode = enumOrDefault(obj.optString("executionMode"), VmExecutionMode.LOCAL_BINARY),
            isoUri = obj.optString("isoUri"),
            isoDisplayName = obj.optString("isoDisplayName"),
            isoPathOverride = obj.optString("isoPathOverride"),
            isoSizeBytes = obj.optLong("isoSizeBytes", 0L),
            secondaryIsoPath = obj.optString("secondaryIsoPath"),
            cloudIsoUrl = obj.optString("cloudIsoUrl"),
            diskPath = obj.optString("diskPath"),
            diskFormat = enumOrDefault(obj.optString("diskFormat"), DiskFormat.QCOW2),
            diskSizeGb = obj.optInt("diskSizeGb", 64),
            ramMb = obj.optInt("ramMb", 4096),
            cpuCores = obj.optInt("cpuCores", 4),
            machineType = obj.optString("machineType", "q35"),
            cpuModel = obj.optString("cpuModel", "max"),
            performanceProfile = enumOrDefault(obj.optString("performanceProfile"), PerformanceProfile.TURBO_MAX),
            useMultiThreadTcg = obj.optBoolean("useMultiThreadTcg", true),
            tbCacheMb = obj.optInt("tbCacheMb", 512),
            preferKvmIfAvailable = obj.optBoolean("preferKvmIfAvailable", true),
            firmware = enumOrDefault(obj.optString("firmware"), BootFirmware.UEFI_OVMF),
            enableTpm2 = obj.optBoolean("enableTpm2", true),
            enableSecureBoot = obj.optBoolean("enableSecureBoot", false),
            bootFromIsoFirst = obj.optBoolean("bootFromIsoFirst", true),
            bootOrderMode = enumOrDefault(
                obj.optString("bootOrderMode"),
                if (obj.optBoolean("bootFromIsoFirst", true)) BootOrderMode.CD_FIRST else BootOrderMode.DISK_FIRST,
            ),
            bootToBios = obj.optBoolean("bootToBios", false),
            floppyAPath = obj.optString("floppyAPath"),
            floppyBPath = obj.optString("floppyBPath"),
            usbRemovablePath = obj.optString("usbRemovablePath"),
            storageBus = enumOrDefault(obj.optString("storageBus"), StorageBus.SATA_AHCI),
            networkAdapter = enumOrDefault(obj.optString("networkAdapter"), NetworkAdapter.E1000E),
            vgaAdapter = enumOrDefault(obj.optString("vgaAdapter"), VgaAdapter.STD_VGA),
            enableUsbTablet = obj.optBoolean("enableUsbTablet", true),
            enableAudio = obj.optBoolean("enableAudio", true),
            audioAdapter = enumOrDefault(obj.optString("audioAdapter"), AudioAdapter.AUTO),
            enableModem = obj.optBoolean("enableModem", true),
            enableAllDrivers = obj.optBoolean("enableAllDrivers", true),
            enableSharedFolder = obj.optBoolean("enableSharedFolder", true),
            sharedFolderPath = obj.optString("sharedFolderPath"),
            sharedFolderMode = enumOrDefault(obj.optString("sharedFolderMode"), SharedFolderMode.USB_FAT),
            vncHost = obj.optString("vncHost", "127.0.0.1"),
            vncDisplay = obj.optInt("vncDisplay", 0),
            vncPort = obj.optInt("vncPort", 5900),
            vncPassword = obj.optString("vncPassword"),
            qmpHost = obj.optString("qmpHost", "127.0.0.1"),
            qmpPort = obj.optInt("qmpPort", 4444),
            extraArgs = obj.optString("extraArgs"),
            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
            lastStartedAtMs = obj.optLong("lastStartedAtMs", 0L),
        )
    }
}

data class LogEntry(
    val timestampMs: Long = System.currentTimeMillis(),
    val level: LogLevel,
    val tag: String,
    val message: String,
)

enum class LogLevel { INFO, WARN, ERROR, QEMU, QMP }

data class DeviceCapabilities(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val cpuCores: Int,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val freeStorageGb: Double,
    val hasKvmAccess: Boolean,
    val hasDriRenderNode: Boolean = false,
    val hasVirglSupport: Boolean = false,
    val termuxInstalled: Boolean,
    val androidVersionLabel: String,
    val deviceModel: String,
    val recommendedMaxRamMb: Int,
    val recommendedCores: Int,
)

data class RuntimeEnvironmentStatus(
    val qemuBinaryPath: String,
    val qemuBinaryReady: Boolean,
    val ovmfCodePath: String,
    val ovmfCodeReady: Boolean,
    val ovmfVarsTemplatePath: String,
    val ovmfVarsReady: Boolean,
    val swtpmPath: String,
    val swtpmReady: Boolean,
    val virtioIsoPath: String,
    val virtioIsoReady: Boolean,
)

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format("%.2f GB", bytes / gb)
        bytes >= mb -> String.format("%.1f MB", bytes / mb)
        bytes >= kb -> String.format("%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}
