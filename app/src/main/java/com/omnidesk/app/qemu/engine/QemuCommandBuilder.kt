package com.omnidesk.app.qemu.engine

import com.omnidesk.app.qemu.data.AudioAdapter
import com.omnidesk.app.qemu.data.BootFirmware
import com.omnidesk.app.qemu.data.BootOrderMode
import com.omnidesk.app.qemu.data.DiskFormat
import com.omnidesk.app.qemu.data.NetworkAdapter
import com.omnidesk.app.qemu.data.RuntimeEnvironmentStatus
import com.omnidesk.app.qemu.data.SharedFolderMode
import com.omnidesk.app.qemu.data.StorageBus
import com.omnidesk.app.qemu.data.TargetArch
import com.omnidesk.app.qemu.data.VgaAdapter
import com.omnidesk.app.qemu.data.VmConfig
import com.omnidesk.app.qemu.data.VmExecutionMode
import com.omnidesk.app.qemu.data.VmPreset

/**
 * Generates accurate, tuned `qemu-system-x86_64` argument arrays and ready-to-run
 * Termux/shell launch scripts specifically optimized for Windows 10/11 ISOs on Android.
 */
object QemuCommandBuilder {

    fun buildArguments(
        vm: VmConfig,
        env: RuntimeEnvironmentStatus,
        hasKvm: Boolean,
        perVmOvmfVarsPath: String = "",
        tpmSocketPath: String = "",
        displaySocketPath: String = "",
        sharedFolderGuestPath: String = "",
        audioWavPath: String = "",
        modemSocketPath: String = "",
    ): List<String> {
        val args = mutableListOf<String>()
        val binary = if (vm.executionMode == VmExecutionMode.TERMUX_BRIDGE) {
            vm.arch.qemuBinary
        } else {
            val baseBin = env.qemuBinaryPath.ifBlank { vm.arch.qemuBinary }
            if (vm.arch == TargetArch.X86_64) {
                baseBin
            } else {
                baseBin.substringBeforeLast('/') + "/" + vm.arch.qemuBinary
            }
        }
        args += binary

        // Machine & accelerator (modern QEMU forbids combining -machine accel= with -accel)
        val useKvm = vm.preferKvmIfAvailable && hasKvm && vm.arch == TargetArch.X86_64
        val resolvedMachine = when {
            vm.arch == TargetArch.X86_64 -> vm.machineType.ifBlank { vm.arch.defaultMachine }
            vm.machineType == "q35" || vm.machineType == "pc" || vm.machineType.isBlank() -> vm.arch.defaultMachine
            else -> vm.machineType
        }
        args += listOf("-machine", resolvedMachine)
        if (useKvm) {
            args += listOf("-accel", "kvm")
        } else {
            val ramBoost = if (vm.ramMb >= 2048) 1024 else if (vm.ramMb >= 1024) 512 else 256
            val resolvedTbCache = maxOf(vm.tbCacheMb, vm.performanceProfile.tbCacheMb, ramBoost).coerceIn(128, 1024)
            val tcgOpts = buildString {
                append("tcg")
                if (vm.useMultiThreadTcg) append(",thread=multi")
                append(",tb-size=$resolvedTbCache")
            }
            args += listOf("-accel", tcgOpts)
            // Prevent Android LMK / memlock rlimit failures on large TCG translation caches
            args += listOf("-overcommit", "mem-lock=off")
        }

        // CPU & SMP (honor TargetArch & "Use device specs")
        val cpuSpec = when {
            vm.arch == TargetArch.POWERPC -> if (vm.cpuModel in setOf("max", "Haswell", "qemu64")) "g4" else vm.cpuModel
            vm.arch == TargetArch.ARM64 -> if (vm.cpuModel in setOf("max", "Haswell", "qemu64")) "cortex-a72" else vm.cpuModel
            vm.arch == TargetArch.ARM -> if (vm.cpuModel in setOf("max", "Haswell", "qemu64")) "cortex-a15" else vm.cpuModel
            useKvm && (vm.cpuModel == "max" || vm.useDeviceSpecs) -> "host"
            (vm.cpuModel == "max" || vm.useDeviceSpecs) && !useKvm -> "max,migratable=off,+ssse3,+sse4.1,+sse4.2,+popcnt"
            else -> vm.cpuModel
        }
        args += listOf("-cpu", cpuSpec)
        val smpCores = vm.cpuCores.coerceIn(1, 16)
        args += listOf("-smp", "cores=$smpCores,threads=1,sockets=1")
        args += listOf("-m", "${vm.ramMb.coerceIn(1, 32768)}M")

        // Firmware (UEFI OVMF on x86_64; AAVMF on ARM64 when present; OpenBIOS is built-in on PowerPC)
        if (vm.arch == TargetArch.X86_64 && vm.firmware == BootFirmware.UEFI_OVMF) {
            val ovmfCode = if (vm.executionMode == VmExecutionMode.TERMUX_BRIDGE && !env.ovmfCodeReady) {
                "\$PREFIX/share/qemu/edk2-x86_64-code.fd"
            } else {
                env.ovmfCodePath
            }
            val ovmfVars = perVmOvmfVarsPath.ifBlank {
                if (vm.executionMode == VmExecutionMode.TERMUX_BRIDGE) {
                    "\$HOME/.omnidesk/${safeSlug(vm.name)}_VARS.fd"
                } else {
                    env.ovmfVarsTemplatePath
                }
            }
            args += listOf("-drive", "if=pflash,format=raw,readonly=on,file=$ovmfCode")
            args += listOf("-drive", "if=pflash,format=raw,file=$ovmfVars")
        } else if (vm.arch == TargetArch.ARM64 && vm.firmware == BootFirmware.UEFI_OVMF) {
            args += listOf("-bios", "/usr/share/qemu/edk2-aarch64-code.fd")
        }

        // TPM 2.0 (swtpm chardev) for Windows 11 x86_64
        if (vm.arch == TargetArch.X86_64 && vm.enableTpm2 && (tpmSocketPath.isNotBlank() || vm.executionMode == VmExecutionMode.TERMUX_BRIDGE)) {
            val sock = tpmSocketPath.ifBlank { "\$TMPDIR/isobox_tpm_${safeSlug(vm.name)}.sock" }
            args += listOf("-chardev", "socket,id=chrtpm,path=$sock")
            args += listOf("-tpmdev", "emulator,id=tpm0,chardev=chrtpm")
            args += listOf("-device", "tpm-tis,tpmdev=tpm0")
        }

        // Primary storage, bootable ISO/.img/disk image, and optional driver ISO
        val bootImagePath = vm.isoPathOverride.ifBlank {
            if (vm.isoDisplayName.isNotBlank()) "/sdcard/Download/${vm.isoDisplayName}" else ""
        }
        val bootImageIsOptical = isOpticalIso(bootImagePath)
        val diskFormatFlag = detectImageFormat(vm.diskPath, vm.diskFormat)
        val bootImageFormatFlag = detectImageFormat(bootImagePath, DiskFormat.RAW)
        val bootDiskIdx = if (vm.bootOrderMode == BootOrderMode.DISK_FIRST && vm.diskPath.isNotBlank()) ",bootindex=1" else ""
        val bootImgDiskIdx = if (vm.bootOrderMode == BootOrderMode.CD_FIRST && bootImagePath.isNotBlank() && !bootImageIsOptical) ",bootindex=1" else ""

        val isX86 = vm.arch == TargetArch.X86_64
        val isArm = vm.arch == TargetArch.ARM64 || vm.arch == TargetArch.ARM
        val isPpc = vm.arch == TargetArch.POWERPC
        val effectiveStorageBus = when {
            isArm -> StorageBus.VIRTIO_SCSI
            else -> vm.storageBus
        }

        when (effectiveStorageBus) {
            StorageBus.SATA_AHCI -> {
                if (vm.diskPath.isNotBlank()) {
                    args += listOf(
                        "-drive",
                        "file=${vm.diskPath},format=$diskFormatFlag,if=none,id=osdisk,cache=writeback,aio=threads,discard=unmap,detect-zeroes=on",
                    )
                    args += listOf("-device", "ide-hd,bus=ide.0,drive=osdisk$bootDiskIdx")
                }
                if (bootImagePath.isNotBlank()) {
                    if (bootImageIsOptical) {
                        args += listOf("-drive", "file=$bootImagePath,media=cdrom,readonly=on,if=none,id=installiso")
                        args += listOf("-device", "ide-cd,bus=ide.1,drive=installiso")
                    } else {
                        val snap = if (bootImageFormatFlag == "raw") ",cache=writeback,aio=threads" else ""
                        args += listOf("-drive", "file=$bootImagePath,format=$bootImageFormatFlag,if=none,id=bootimg$snap")
                        args += listOf("-device", "ide-hd,bus=ide.1,drive=bootimg$bootImgDiskIdx")
                    }
                }
                if (vm.secondaryIsoPath.isNotBlank()) {
                    args += listOf("-drive", "file=${vm.secondaryIsoPath},media=cdrom,readonly=on,if=none,id=driveriso")
                    args += listOf("-device", "ide-cd,bus=ide.2,drive=driveriso")
                }
            }

            StorageBus.VIRTIO_SCSI -> {
                args += listOf("-device", "virtio-scsi-pci,id=scsi0")
                if (vm.diskPath.isNotBlank()) {
                    args += listOf(
                        "-drive",
                        "file=${vm.diskPath},format=$diskFormatFlag,if=none,id=osdisk,cache=writeback,aio=threads,discard=unmap,detect-zeroes=on",
                    )
                    args += listOf("-device", "scsi-hd,bus=scsi0.0,drive=osdisk$bootDiskIdx")
                }
                if (bootImagePath.isNotBlank()) {
                    if (bootImageIsOptical) {
                        args += listOf("-drive", "file=$bootImagePath,media=cdrom,readonly=on,if=none,id=installiso")
                        args += listOf("-device", "scsi-cd,bus=scsi0.0,drive=installiso")
                    } else {
                        val snap = if (bootImageFormatFlag == "raw") ",cache=writeback,aio=threads" else ""
                        args += listOf("-drive", "file=$bootImagePath,format=$bootImageFormatFlag,if=none,id=bootimg$snap")
                        args += listOf("-device", "scsi-hd,bus=scsi0.0,drive=bootimg$bootImgDiskIdx")
                    }
                }
                if (vm.secondaryIsoPath.isNotBlank()) {
                    args += listOf("-drive", "file=${vm.secondaryIsoPath},media=cdrom,readonly=on,if=none,id=driveriso")
                    args += listOf("-device", "scsi-cd,bus=scsi0.0,drive=driveriso")
                }
            }

            StorageBus.IDE -> {
                if (vm.diskPath.isNotBlank()) {
                    args += listOf("-hda", vm.diskPath)
                }
                if (bootImagePath.isNotBlank()) {
                    if (bootImageIsOptical) {
                        args += listOf("-cdrom", bootImagePath)
                    } else {
                        args += listOf("-hdb", bootImagePath)
                    }
                }
                if (vm.secondaryIsoPath.isNotBlank()) {
                    args += listOf("-drive", "file=${vm.secondaryIsoPath},media=cdrom,readonly=on,index=3")
                }
            }
        }

        // Floppy drives A: / B: (.img, .flp, .ima, .vfd) — x86 PC FDC only
        if (isX86) {
            if (vm.floppyAPath.isNotBlank()) {
                args += listOf("-fda", vm.floppyAPath)
            }
            if (vm.floppyBPath.isNotBlank()) {
                args += listOf("-fdb", vm.floppyBPath)
            }
        }

        // Boot order (extended 10s splash window when booting into BIOS/UEFI setup)
        val effectiveOrder = when {
            vm.bootOrderMode != BootOrderMode.CD_FIRST -> vm.bootOrderMode.qemuOrder
            vm.bootFromIsoFirst -> "dc"
            else -> "cd"
        }
        val bootSpec = buildString {
            append("order=$effectiveOrder,menu=on")
            if (vm.bootToBios) append(",splash-time=10000")
        }
        args += listOf("-boot", bootSpec)

        // Network (SLIRP user-mode NAT)
        if (vm.networkAdapter != NetworkAdapter.NONE) {
            val resolvedNic = if (!isX86 && vm.networkAdapter == NetworkAdapter.NE2K_ISA) {
                NetworkAdapter.VIRTIO_NET.qemuDevice
            } else {
                vm.networkAdapter.qemuDevice
            }
            args += listOf("-netdev", "user,id=net0")
            args += listOf("-device", "$resolvedNic,netdev=net0")
        } else {
            args += listOf("-nic", "none")
        }

        // Graphics / GPU adapter (ARM virt requires virtio-gpu-pci or ramfb; PowerPC mac99 uses std VGA)
        when {
            isArm && vm.vgaAdapter == VgaAdapter.RAMFB -> args += listOf("-device", "ramfb")
            isArm && vm.vgaAdapter == VgaAdapter.NONE -> args += listOf("-vga", "none")
            isArm -> args += listOf("-device", "virtio-gpu-pci")
            isPpc && vm.vgaAdapter == VgaAdapter.NONE -> args += listOf("-vga", "none")
            isPpc && vm.vgaAdapter == VgaAdapter.RAMFB -> args += listOf("-vga", "none", "-device", "ramfb")
            isPpc -> args += listOf("-vga", "std")
            vm.vgaAdapter == VgaAdapter.VIRTIO_GL -> args += listOf("-vga", "none", "-device", "virtio-vga-gl", "-display", "egl-headless")
            vm.vgaAdapter == VgaAdapter.RAMFB -> args += listOf("-vga", "none", "-device", "ramfb")
            vm.vgaAdapter == VgaAdapter.BOCHS_DISPLAY -> args += listOf("-vga", "none", "-device", "bochs-display")
            vm.vgaAdapter == VgaAdapter.ATI_VGA -> args += listOf("-vga", "none", "-device", "ati-vga")
            vm.vgaAdapter == VgaAdapter.NONE -> args += listOf("-vga", "none")
            else -> args += listOf("-vga", vm.vgaAdapter.qemuFlag)
        }

        // Audio driver (auto-selected per OS era; 48 kHz fixed-settings matches Android AudioFlinger natively)
        if (vm.enableAudio && vm.audioAdapter != AudioAdapter.NONE) {
            val baseAudio = if (vm.audioAdapter == AudioAdapter.AUTO) {
                resolveDefaultAudio(vm.preset)
            } else {
                vm.audioAdapter
            }
            val resolvedAudio = if (!isX86 && (baseAudio == AudioAdapter.SB16 || baseAudio == AudioAdapter.ADLIB || baseAudio == AudioAdapter.CS4231A)) {
                AudioAdapter.INTEL_HDA
            } else {
                baseAudio
            }
            val audiodevSpec = if (audioWavPath.isNotBlank()) {
                "wav,id=snd0,path=$audioWavPath,out.frequency=48000,out.channels=2,out.format=s16,out.fixed-settings=on"
            } else {
                "none,id=snd0"
            }
            when (resolvedAudio) {
                AudioAdapter.INTEL_HDA -> args += listOf("-audiodev", audiodevSpec, "-device", "intel-hda", "-device", "hda-duplex,audiodev=snd0")
                AudioAdapter.AC97 -> args += listOf("-audiodev", audiodevSpec, "-device", "AC97,audiodev=snd0")
                AudioAdapter.ES1370 -> args += listOf("-audiodev", audiodevSpec, "-device", "ES1370,audiodev=snd0")
                AudioAdapter.SB16 -> args += listOf("-audiodev", audiodevSpec, "-device", "sb16,audiodev=snd0")
                AudioAdapter.CS4231A -> args += listOf("-audiodev", audiodevSpec, "-device", "cs4231a,audiodev=snd0")
                AudioAdapter.ADLIB -> args += listOf("-audiodev", audiodevSpec, "-device", "adlib,audiodev=snd0")
                else -> {}
            }
        }

        // Virtual Hayes 56K modem on COM1 / primary serial port (available across every OS & arch)
        if (vm.enableModem && modemSocketPath.isNotBlank()) {
            args += listOf("-chardev", "socket,path=$modemSocketPath,server=on,wait=off,id=modem0")
            args += listOf("-serial", "chardev:modem0")
        }

        // Full Driver & Paravirtualized Performance Stack
        if (vm.enableAllDrivers && !isPpc) {
            args += listOf("-device", "virtio-balloon-pci")
            args += listOf("-device", "virtio-rng-pci")
            args += listOf("-device", "virtio-serial-pci")
            args += listOf("-chardev", "socket,path=/tmp/qga_${safeSlug(vm.name)}.sock,server=on,wait=off,id=qga0")
            args += listOf("-device", "virtserialport,chardev=qga0,name=org.qemu.guest_agent.0")
        }

        // Detect legacy x86 OSes (DOS, Windows 95/98/ME) even if saved under a different preset name
        val legacyPs2Only = isX86 && isLegacyPs2Os(vm)
        val attachUsbTablet = (vm.enableUsbTablet && !legacyPs2Only) || !isX86
        val attachUsbKbd = !isX86

        // USB 3.0 xHCI controller (mac99 already provides built-in USB OHCI)
        val effectiveSharePath = sharedFolderGuestPath.ifBlank { vm.sharedFolderPath }
        val needsUsbShared = vm.enableSharedFolder && effectiveSharePath.isNotBlank() &&
            (vm.sharedFolderMode == SharedFolderMode.USB_FAT || vm.sharedFolderMode == SharedFolderMode.BOTH)
        val needsUsbController = (!isPpc) && (attachUsbTablet || attachUsbKbd || vm.usbRemovablePath.isNotBlank() || needsUsbShared)
        if (needsUsbController) {
            args += listOf("-usb", "-device", "qemu-xhci")
        }
        // Attach usb-kbd only on non-x86 arches (QEMU's built-in PS/2 i8042 keyboard handles all x86 OSes
        // including Windows 95, DOS, Alpine, Linux, and Windows 10/11).
        if (attachUsbKbd) {
            args += listOf("-device", "usb-kbd")
        }
        if (attachUsbTablet) {
            args += listOf("-device", "usb-tablet")
        }

        // Removable USB flash drive (.img / .raw / .iso / .qcow2 / etc.)
        if (vm.usbRemovablePath.isNotBlank()) {
            val usbFmt = detectImageFormat(vm.usbRemovablePath, DiskFormat.RAW)
            val usbSnap = if (isOpticalIso(vm.usbRemovablePath)) ",snapshot=on" else ""
            val usbBoot = if (vm.bootOrderMode == BootOrderMode.USB_FIRST) ",bootindex=1" else ""
            args += listOf("-drive", "file=${vm.usbRemovablePath},format=$usbFmt,if=none,id=usbrem0$usbSnap")
            args += listOf("-device", "usb-storage,drive=usbrem0,removable=on$usbBoot")
        }

        // Shared folder exposed to guest OS
        if (vm.enableSharedFolder && effectiveSharePath.isNotBlank()) {
            if (vm.sharedFolderMode == SharedFolderMode.USB_FAT || vm.sharedFolderMode == SharedFolderMode.BOTH) {
                args += listOf("-drive", "file=fat:ro:$effectiveSharePath,format=raw,if=none,id=shareddisk,snapshot=on")
                args += listOf("-device", "usb-storage,drive=shareddisk")
            }
            if (vm.sharedFolderMode == SharedFolderMode.VIRTIO_9P || vm.sharedFolderMode == SharedFolderMode.BOTH) {
                args += listOf("-fsdev", "local,id=fsdev0,path=$effectiveSharePath,security_model=none")
                args += listOf("-device", "virtio-9p-pci,fsdev=fsdev0,mount_tag=shared")
            }
        }

        // Clock & power tuning
        if (isArm) {
            args += listOf("-rtc", "base=utc")
        } else {
            args += listOf("-rtc", "base=localtime,clock=host")
        }
        args += listOf("-no-shutdown")

        // Explicit US QWERTY keymap ensures accurate X11 keysym -> scancode translation
        args += listOf("-k", "en-us")

        // Private in-app display pipe (Unix socket for embedded runtime, loopback for external)
        if (displaySocketPath.isNotBlank()) {
            args += listOf("-vnc", "unix:$displaySocketPath")
        } else {
            args += listOf("-vnc", "${vm.vncHost}:${vm.vncDisplay}")
        }
        args += listOf("-qmp", "tcp:${vm.qmpHost}:${vm.qmpPort},server,nowait")

        // Optional extra user arguments
        if (vm.extraArgs.isNotBlank()) {
            args += splitRespectingQuotes(vm.extraArgs)
        }

        return args
    }

    fun formatReadableCommand(args: List<String>): String {
        if (args.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append(args.first())
        var i = 1
        while (i < args.size) {
            val token = args[i]
            if (token.startsWith("-") && i + 1 < args.size && !args[i + 1].startsWith("-")) {
                sb.append(" \\\n  ").append(token).append(' ').append(shellQuote(args[i + 1]))
                i += 2
            } else {
                sb.append(" \\\n  ").append(shellQuote(token))
                i++
            }
        }
        return sb.toString()
    }

    fun buildTermuxLaunchScript(
        vm: VmConfig,
        env: RuntimeEnvironmentStatus,
        hasKvm: Boolean,
    ): String {
        val slug = safeSlug(vm.name)
        val args = buildArguments(vm, env, hasKvm)
        val formattedCmd = formatReadableCommand(args)

        return buildString {
            appendLine("#!/data/data/com.termux/files/usr/bin/bash")
            appendLine("# Generated by OmniDesk — ${vm.name}")
            appendLine("set -e")
            appendLine("mkdir -p \"\$HOME/.omnidesk\"")
            val targetIsoPath = vm.isoPathOverride.ifBlank {
                if (vm.isoDisplayName.isNotBlank()) "/sdcard/Download/${vm.isoDisplayName}" else ""
            }
            val cleanCloudUrl = vm.cloudIsoUrl.trim()
            if (cleanCloudUrl.startsWith("http://") || cleanCloudUrl.startsWith("https://")) {
                if (!cleanCloudUrl.contains("paste direct ISO", ignoreCase = true) && targetIsoPath.isNotBlank()) {
                    appendLine("ISO_FILE=\"$targetIsoPath\"")
                    appendLine("if [ ! -f \"\$ISO_FILE\" ]; then")
                    appendLine("  echo '[OmniDesk] Downloading ISO from cloud storage...'")
                    appendLine("  curl -L -C - -o \"\$ISO_FILE\" \"$cleanCloudUrl\"")
                    appendLine("fi")
                }
            }
            if (vm.firmware == BootFirmware.UEFI_OVMF) {
                appendLine("VARS_FILE=\"\$HOME/.omnidesk/${slug}_VARS.fd\"")
                appendLine("if [ ! -f \"\$VARS_FILE\" ]; then")
                appendLine("  cp \"\$PREFIX/share/qemu/edk2-i386-vars.fd\" \"\$VARS_FILE\" 2>/dev/null || \\")
                appendLine("  cp \"\$PREFIX/share/qemu/edk2-x86_64-vars.fd\" \"\$VARS_FILE\" 2>/dev/null || \\")
                appendLine("  dd if=/dev/zero of=\"\$VARS_FILE\" bs=1M count=2 status=none")
                appendLine("fi")
            }
            if (vm.enableTpm2) {
                appendLine("TPM_DIR=\"\$HOME/.omnidesk/tpm_${slug}\"")
                appendLine("TPM_SOCK=\"\$TMPDIR/isobox_tpm_${slug}.sock\"")
                appendLine("mkdir -p \"\$TPM_DIR\"")
                appendLine("rm -f \"\$TPM_SOCK\"")
                appendLine("if command -v swtpm >/dev/null 2>&1; then")
                appendLine("  swtpm socket --tpmstate dir=\"\$TPM_DIR\" --ctrl type=unixio,path=\"\$TPM_SOCK\" --tpm2 --daemon")
                appendLine("else")
                appendLine("  echo '[WARN] swtpm not installed — run: pkg install swtpm'")
                appendLine("fi")
            }
            appendLine()
            appendLine("echo '[OmniDesk] Starting ${vm.name} on VNC ${vm.vncHost}:${vm.vncPort} (QMP ${vm.qmpPort})...'")
            appendLine(formattedCmd)
        }
    }

    fun buildTermuxSetupCommand(): String =
        "pkg update -y && pkg install -y qemu-system-x86-64-headless qemu-utils edk2-ovmf swtpm termux-tools && termux-setup-storage"

    fun safeSlug(name: String): String =
        name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "vm" }

    fun resolveDefaultAudio(preset: VmPreset): AudioAdapter = when (preset) {
        VmPreset.FREE_DOS, VmPreset.WINDOWS_95 -> AudioAdapter.SB16
        VmPreset.WINDOWS_98 -> AudioAdapter.ES1370
        VmPreset.WINDOWS_XP, VmPreset.WINDOWS_LEGACY -> AudioAdapter.AC97
        else -> AudioAdapter.INTEL_HDA
    }

    /**
     * Detects OSes without native USB HID drivers (DOS, Win 95/98/ME) even if the user
     * originally saved the VM under a Windows 10/11 or Custom preset.
     */
    fun isLegacyPs2Os(vm: VmConfig): Boolean {
        if (vm.preset == VmPreset.FREE_DOS ||
            vm.preset == VmPreset.WINDOWS_95 ||
            vm.preset == VmPreset.WINDOWS_98
        ) return true
        val hint = "${vm.name} ${vm.isoDisplayName} ${vm.isoPathOverride}".lowercase()
            .replace(Regex("[_.-]+"), " ")
        if (hint.contains("win95") || hint.contains("windows95") || hint.contains("windows 95") ||
            hint.contains("win98") || hint.contains("windows98") || hint.contains("windows 98") ||
            hint.contains("winme") || hint.contains("windows me") ||
            hint.contains("freedos") || hint.contains("ms dos") || hint.contains("msdos") ||
            hint.contains("win31") || hint.contains("windows 3")
        ) return true
        if (vm.cpuModel in setOf("486", "pentium", "pentium2")) return true
        return false
    }

    fun isOpticalIso(path: String): Boolean {
        val lower = path.lowercase()
        return lower.isBlank() || lower.endsWith(".iso")
    }

    fun detectImageFormat(path: String, fallback: DiskFormat = DiskFormat.RAW): String {
        val lower = path.lowercase()
        return when {
            lower.endsWith(".qcow2") || lower.endsWith(".qcow") -> "qcow2"
            lower.endsWith(".vmdk") -> "vmdk"
            lower.endsWith(".vdi") -> "vdi"
            lower.endsWith(".vhdx") -> "vhdx"
            lower.endsWith(".vhd") || lower.endsWith(".vpc") -> "vpc"
            lower.endsWith(".img") || lower.endsWith(".raw") || lower.endsWith(".bin") ||
                lower.endsWith(".dd") || lower.endsWith(".ima") || lower.endsWith(".flp") ||
                lower.endsWith(".vfd") || lower.endsWith(".iso") -> "raw"
            fallback == DiskFormat.QCOW2 -> "qcow2"
            else -> "raw"
        }
    }

    private fun shellQuote(s: String): String {
        if (s.startsWith("\$")) return "\"$s\""
        if (s.none { it.isWhitespace() || it in "'\"\\;&|<>$()`" }) return s
        return "'" + s.replace("'", "'\\''") + "'"
    }

    private fun splitRespectingQuotes(input: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inSingle = false
        var inDouble = false
        for (ch in input) {
            when {
                ch == '\'' && !inDouble -> inSingle = !inSingle
                ch == '"' && !inSingle -> inDouble = !inDouble
                ch.isWhitespace() && !inSingle && !inDouble -> {
                    if (current.isNotEmpty()) {
                        result += current.toString()
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) result += current.toString()
        return result
    }
}
