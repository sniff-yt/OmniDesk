package com.omnidesk.app.qemu.engine

import android.content.Context
import java.io.File

/**
 * Extracts pre-bundled EDK2/OVMF UEFI firmware from APK assets into app storage
 * on first launch so UEFI booting works out of the box without manual downloads.
 */
object FirmwareInstaller {

    private val bundledFirmwareFiles = listOf(
        "OVMF_CODE.fd",
        "OVMF_VARS.fd",
    )

    fun ensureBundledFirmwareInstalled(context: Context) {
        val fwDir = File(context.filesDir, "qemu/firmware").apply { mkdirs() }
        for (fileName in bundledFirmwareFiles) {
            val dest = File(fwDir, fileName)
            if (!dest.exists() || dest.length() == 0L) {
                runCatching {
                    context.assets.open("firmware/$fileName").use { input ->
                        dest.outputStream().use { output ->
                            input.copyTo(output, bufferSize = 32768)
                        }
                    }
                }
            }
        }
    }
}
