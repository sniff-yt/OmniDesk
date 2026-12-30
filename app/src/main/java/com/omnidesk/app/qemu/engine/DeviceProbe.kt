package com.omnidesk.app.qemu.engine

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.omnidesk.app.qemu.data.DeviceCapabilities
import com.omnidesk.app.qemu.data.RuntimeEnvironmentStatus
import java.io.File

/**
 * Probes Android host capabilities (RAM, cores, ABI, free storage, KVM access, Termux)
 * and manages paths for imported local QEMU binaries, OVMF firmware, swtpm, and VirtIO ISO.
 */
object DeviceProbe {

    fun probe(context: Context): DeviceCapabilities {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val abis = Build.SUPPORTED_ABIS?.toList() ?: listOf("unknown")
        val stat = StatFs(context.filesDir.absolutePath.ifBlank { Environment.getDataDirectory().path })
        val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)

        val kvmFile = File("/dev/kvm")
        val hasKvm = kvmFile.exists() && kvmFile.canRead() && kvmFile.canWrite()

        val driNode = File("/dev/dri/renderD128")
        val hasDri = driNode.exists() && driNode.canRead()
        val qemuModulesDir = File(context.filesDir, "alpine/usr/lib/qemu")
        val hasVirgl = hasDri && (qemuModulesDir.listFiles()?.any {
            it.name.contains("virtio-gpu-gl") || it.name.contains("virgl")
        } == true)

        val termuxInstalled = isPackageInstalled(context, "com.termux")

        // Leave generous headroom for Android system + OmniDesk framebuffer to avoid LMK kills
        val safeRam = ((totalRamMb * 0.45).toInt() / 512) * 512
        val recommendedRam = safeRam.coerceIn(1024, 8192)
        val recommendedCores = when {
            cores >= 8 -> 4
            cores >= 4 -> (cores - 1).coerceAtLeast(2)
            else -> cores
        }

        return DeviceCapabilities(
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            cpuCores = cores,
            primaryAbi = abis.firstOrNull() ?: "unknown",
            supportedAbis = abis,
            freeStorageGb = freeGb,
            hasKvmAccess = hasKvm,
            hasDriRenderNode = hasDri,
            hasVirglSupport = hasVirgl,
            termuxInstalled = termuxInstalled,
            androidVersionLabel = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            recommendedMaxRamMb = recommendedRam,
            recommendedCores = recommendedCores,
        )
    }

    fun inspectRuntimeEnvironment(context: Context): RuntimeEnvironmentStatus {
        val qemuDir = File(context.filesDir, "qemu").apply { mkdirs() }
        val binDir = File(qemuDir, "bin").apply { mkdirs() }
        val fwDir = File(qemuDir, "firmware").apply { mkdirs() }

        val qemuBin = File(binDir, "qemu-system-x86_64")
        val alpineQemuBin = File(context.filesDir, "alpine/usr/bin/qemu-system-x86_64")
        val resolvedQemu = if (qemuBin.exists() && qemuBin.length() > 0L) qemuBin else alpineQemuBin
        val ovmfCode = File(fwDir, "OVMF_CODE.fd")
        val ovmfVars = File(fwDir, "OVMF_VARS.fd")
        val swtpmBin = File(binDir, "swtpm")
        val virtioIso = File(fwDir, "virtio-win.iso")

        return RuntimeEnvironmentStatus(
            qemuBinaryPath = resolvedQemu.absolutePath,
            qemuBinaryReady = resolvedQemu.exists() && resolvedQemu.length() > 0L,
            ovmfCodePath = ovmfCode.absolutePath,
            ovmfCodeReady = ovmfCode.exists() && ovmfCode.length() > 0L,
            ovmfVarsTemplatePath = ovmfVars.absolutePath,
            ovmfVarsReady = ovmfVars.exists() && ovmfVars.length() > 0L,
            swtpmPath = swtpmBin.absolutePath,
            swtpmReady = swtpmBin.exists() && swtpmBin.length() > 0L,
            virtioIsoPath = virtioIso.absolutePath,
            virtioIsoReady = virtioIso.exists() && virtioIso.length() > 0L,
        )
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }
}
