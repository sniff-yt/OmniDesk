package com.omnidesk.app.qemu.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.omnidesk.app.qemu.data.DetectedOsFamily
import com.omnidesk.app.qemu.data.IsoMetadata
import java.io.InputStream
import java.nio.charset.StandardCharsets

/**
 * Lightweight streaming ISO 9660 / El Torito inspector.
 * Reads only the volume descriptor sectors starting at 32 KB (sector 16) so
 * multi-gigabyte Windows 10/11 ISOs can be inspected safely without high memory usage.
 */
object IsoInspector {

    private const val SECTOR_SIZE = 2048
    private const val VOLUME_DESCRIPTOR_OFFSET = 16L * SECTOR_SIZE
    private const val MAX_DESCRIPTORS_TO_SCAN = 8

    fun inspectUri(context: Context, uri: Uri): IsoMetadata {
        val (displayName, sizeBytes) = queryDisplayNameAndSize(context, uri)
        val headerBytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                readDescriptorsRegion(stream)
            }
        }.getOrNull()

        return if (headerBytes != null && headerBytes.size >= SECTOR_SIZE) {
            parseIsoDescriptors(
                uriString = uri.toString(),
                displayName = displayName,
                sizeBytes = sizeBytes,
                descriptorRegion = headerBytes,
            )
        } else {
            val guess = classifyOs(displayName, "", "", "")
            IsoMetadata(
                uriString = uri.toString(),
                displayName = displayName,
                sizeBytes = sizeBytes,
                detectedOs = guess,
                likelyUefiCapable = guess == DetectedOsFamily.WINDOWS_11 || guess == DetectedOsFamily.WINDOWS_10,
                rawPathHint = guessShellPathHint(uri, displayName),
            )
        }
    }

    /**
     * Pure parser function (also directly unit-testable with synthetic ISO headers).
     */
    fun parseIsoDescriptors(
        uriString: String,
        displayName: String,
        sizeBytes: Long,
        descriptorRegion: ByteArray,
    ): IsoMetadata {
        var isIso9660 = false
        var isElTorito = false
        var volumeId = ""
        var systemId = ""
        var publisherId = ""

        val sectorCount = descriptorRegion.size / SECTOR_SIZE
        for (i in 0 until minOf(sectorCount, MAX_DESCRIPTORS_TO_SCAN)) {
            val base = i * SECTOR_SIZE
            val type = descriptorRegion[base].toInt() and 0xFF
            val standardId = String(descriptorRegion, base + 1, 5, StandardCharsets.US_ASCII)

            if (standardId == "CD001") {
                isIso9660 = true
            } else {
                continue
            }

            when (type) {
                0 -> { // Boot Record
                    val bootSystemId = String(descriptorRegion, base + 7, 32, StandardCharsets.US_ASCII)
                        .trim('\u0000', ' ')
                    if (bootSystemId.contains("EL TORITO", ignoreCase = true)) {
                        isElTorito = true
                    }
                }
                1 -> { // Primary Volume Descriptor
                    systemId = extractCleanAscii(descriptorRegion, base + 8, 32)
                    volumeId = extractCleanAscii(descriptorRegion, base + 40, 32)
                    publisherId = extractCleanAscii(descriptorRegion, base + 318, 128)
                }
                255 -> break // Volume Descriptor Set Terminator
            }
        }

        val detected = classifyOs(displayName, volumeId, systemId, publisherId)
        val uefiLikely = detected == DetectedOsFamily.WINDOWS_11 ||
            detected == DetectedOsFamily.WINDOWS_10 ||
            detected == DetectedOsFamily.LINUX ||
            volumeId.contains("EFI", ignoreCase = true) ||
            volumeId.contains("CCCOMA", ignoreCase = true) ||
            volumeId.contains("CPBA", ignoreCase = true)

        return IsoMetadata(
            uriString = uriString,
            displayName = displayName,
            sizeBytes = sizeBytes,
            volumeId = volumeId,
            systemId = systemId,
            publisherId = publisherId,
            isIso9660Valid = isIso9660,
            isElToritoBootable = isElTorito,
            likelyUefiCapable = uefiLikely,
            detectedOs = detected,
            rawPathHint = "/sdcard/Download/$displayName",
        )
    }

    fun classifyOs(
        displayName: String,
        volumeId: String,
        systemId: String,
        publisherId: String,
    ): DetectedOsFamily {
        val combined = "$displayName $volumeId $systemId $publisherId"
            .lowercase()
            .replace(Regex("[_.-]+"), " ")
        return when {
            combined.contains("virtio-win") || combined.contains("virtio") -> DetectedOsFamily.VIRTIO_DRIVERS
            combined.contains("win95") || combined.contains("windows95") ||
                combined.contains("windows 95") || combined.contains("chicago") -> DetectedOsFamily.WINDOWS_95
            combined.contains("win98") || combined.contains("windows98") ||
                combined.contains("windows 98") || combined.contains("winme") ||
                combined.contains("windows me") -> DetectedOsFamily.WINDOWS_98
            combined.contains("freedos") || combined.contains("ms-dos") ||
                combined.contains("msdos") || combined.contains("win31") ||
                combined.contains("windows 3") || Regex("\\bdos\\b").containsMatchIn(combined) -> DetectedOsFamily.MS_DOS
            combined.contains("winxp") || combined.contains("windowsxp") ||
                combined.contains("windows xp") || combined.contains("win2000") ||
                combined.contains("win2k") || combined.contains("windows 2000") ||
                combined.contains("wxpf") -> DetectedOsFamily.WINDOWS_XP
            combined.contains("win7") || combined.contains("windows 7") ||
                combined.contains("windows7") || combined.contains("vista") -> DetectedOsFamily.WINDOWS_7
            combined.contains("win8") || combined.contains("windows 8") ||
                combined.contains("windows8") -> DetectedOsFamily.WINDOWS_8
            combined.contains("win11") || combined.contains("windows 11") ||
                combined.contains("tiny11") || combined.contains("22621") ||
                combined.contains("22631") || combined.contains("26100") ||
                combined.contains("26200") -> DetectedOsFamily.WINDOWS_11
            combined.contains("win10") || combined.contains("windows 10") ||
                combined.contains("tiny10") || combined.contains("19045") ||
                combined.contains("19044") || combined.contains("cccoma_x64") -> DetectedOsFamily.WINDOWS_10
            combined.contains("android") || combined.contains("bliss") ||
                combined.contains("primeos") -> DetectedOsFamily.ANDROID_X86
            combined.contains("en_windows") -> DetectedOsFamily.WINDOWS_LEGACY
            combined.contains("ubuntu") || combined.contains("debian") ||
                combined.contains("fedora") || combined.contains("arch") ||
                combined.contains("alpine") || combined.contains("linux") ||
                combined.contains("mint") || combined.contains("kali") ||
                combined.contains("manjaro") || combined.contains("tinycore") ||
                combined.contains("zorin") || combined.contains("pop_os") -> DetectedOsFamily.LINUX
            combined.contains("microsoft") || combined.contains("cpba") ||
                combined.contains("cena") || combined.contains("win") -> DetectedOsFamily.WINDOWS_10
            else -> DetectedOsFamily.UNKNOWN
        }
    }

    private fun readDescriptorsRegion(stream: InputStream): ByteArray {
        var remainingToSkip = VOLUME_DESCRIPTOR_OFFSET
        val skipScratch = ByteArray(8192)
        while (remainingToSkip > 0) {
            val skipped = stream.skip(remainingToSkip)
            if (skipped > 0) {
                remainingToSkip -= skipped
            } else {
                val read = stream.read(skipScratch, 0, minOf(skipScratch.size.toLong(), remainingToSkip).toInt())
                if (read <= 0) return ByteArray(0)
                remainingToSkip -= read
            }
        }
        val target = ByteArray(SECTOR_SIZE * MAX_DESCRIPTORS_TO_SCAN)
        var offset = 0
        while (offset < target.size) {
            val read = stream.read(target, offset, target.size - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == target.size) target else target.copyOf(offset)
    }

    private fun extractCleanAscii(bytes: ByteArray, offset: Int, length: Int): String {
        if (offset + length > bytes.size) return ""
        return String(bytes, offset, length, StandardCharsets.US_ASCII)
            .replace('\u0000', ' ')
            .trim()
    }

    private fun queryDisplayNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "image.iso"
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.let { name = it }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        return name to size
    }

    private fun guessShellPathHint(uri: Uri, displayName: String): String {
        if (uri.scheme == "file") return uri.path ?: "/sdcard/Download/$displayName"
        return "/sdcard/Download/$displayName"
    }
}
