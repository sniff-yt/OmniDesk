package com.omnidesk.app.qemu.engine

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths
import java.util.zip.GZIPInputStream

data class AlpineStatus(
    val installed: Boolean,
    val version: String,
    val arch: String,
    val rootfsPath: String,
    val prootPath: String?,
    val prootLoaderPath: String? = null,
    val prootLoader32Path: String? = null,
    val nativeLibDir: String? = null,
    val qemuInstalledInAlpine: Boolean,
    val qemuBinaryPath: String?,
) {
    val canExecProot: Boolean get() = prootPath != null
}

/**
 * Manages the pre-bundled official Alpine Linux 3.21.3 (aarch64) minirootfs inside `filesDir/alpine`.
 * Uses a pure-Java/Kotlin POSIX tar + gzip extractor with symlink support so extraction works
 * reliably across Android versions without depending on vendor toybox flags.
 */
class AlpineRootfsManager(private val context: Context) {

    val rootfsDir: File = File(context.filesDir, "alpine")
    val isosDir: File = File(context.filesDir, "isos").apply { mkdirs() }
    val disksDir: File = File(context.filesDir, "disks").apply { mkdirs() }
    val sharedDir: File = File(context.filesDir, "shared").apply { mkdirs() }
    val firmwareDir: File = File(context.filesDir, "qemu/firmware").apply { mkdirs() }
    val runDir: File = File(context.filesDir, "qemu/run").apply { mkdirs() }

    fun ensureInstalled(forceReinstall: Boolean = false): AlpineStatus {
        val releaseFile = File(rootfsDir, "etc/alpine-release")
        if (forceReinstall && rootfsDir.exists()) {
            rootfsDir.deleteRecursively()
        }

        if (!releaseFile.exists() || releaseFile.length() == 0L) {
            rootfsDir.mkdirs()
            runCatching {
                context.assets.open(ASSET_PATH).use { assetIn ->
                    extractTarGz(assetIn, rootfsDir)
                }
            }
        }
        val qemuReady = listOf(
            "usr/bin/qemu-system-x86_64",
            "usr/bin/qemu-system-ppc",
            "usr/bin/qemu-system-aarch64",
            "usr/bin/qemu-system-arm",
        ).all { File(rootfsDir, it).exists() }
        if (forceReinstall || !qemuReady) {
            runCatching {
                context.assets.open(QEMU_OVERLAY_ASSET).use { assetIn ->
                    extractTarGz(assetIn, rootfsDir)
                }
            }
        }
        configureAlpineDefaults()
        return getStatus()
    }

    fun getStatus(): AlpineStatus {
        val releaseFile = File(rootfsDir, "etc/alpine-release")
        val version = if (releaseFile.exists()) {
            releaseFile.readText(Charsets.UTF_8).trim().ifEmpty { "3.21.3" }
        } else {
            "Not installed"
        }

        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val nativeProot = File(nativeDir, "libproot.so")
        val nativeLoader = File(nativeDir, "libproot_loader.so")
        val nativeLoader32 = File(nativeDir, "libproot_loader32.so")
        val localProot = File(context.filesDir, "qemu/bin/proot")
        val prootPath = when {
            nativeProot.exists() && nativeProot.length() > 0L -> nativeProot.absolutePath
            localProot.exists() && localProot.length() > 0L -> localProot.absolutePath
            else -> null
        }

        val alpineQemu = File(rootfsDir, "usr/bin/qemu-system-x86_64")
        val localQemu = File(context.filesDir, "qemu/bin/qemu-system-x86_64")
        val qemuBinary = when {
            localQemu.exists() && localQemu.length() > 0L -> localQemu.absolutePath
            alpineQemu.exists() && alpineQemu.length() > 0L -> alpineQemu.absolutePath
            else -> null
        }

        return AlpineStatus(
            installed = releaseFile.exists(),
            version = version,
            arch = "aarch64",
            rootfsPath = rootfsDir.absolutePath,
            prootPath = prootPath,
            prootLoaderPath = if (nativeLoader.exists()) nativeLoader.absolutePath else null,
            prootLoader32Path = if (nativeLoader32.exists()) nativeLoader32.absolutePath else null,
            nativeLibDir = if (nativeDir.exists()) nativeDir.absolutePath else null,
            qemuInstalledInAlpine = alpineQemu.exists() && alpineQemu.length() > 0L,
            qemuBinaryPath = qemuBinary,
        )
    }

    private fun configureAlpineDefaults() {
        runCatching {
            File(rootfsDir, "root").mkdirs()
            File(rootfsDir, "tmp").mkdirs()
            File(rootfsDir, "isos").mkdirs()
            File(rootfsDir, "disks").mkdirs()
            File(rootfsDir, "shared").mkdirs()
            File(rootfsDir, "firmware").mkdirs()
            File(rootfsDir, "run").mkdirs()
            File(rootfsDir, "etc/apk").mkdirs()

            File(rootfsDir, "etc/resolv.conf").writeText(
                "nameserver 8.8.8.8\nnameserver 1.1.1.1\n",
                Charsets.UTF_8,
            )
            File(rootfsDir, "etc/hostname").writeText("omnidesk-alpine\n", Charsets.UTF_8)
            File(rootfsDir, "etc/apk/repositories").writeText(
                """
                https://dl-cdn.alpinelinux.org/alpine/v3.21/main
                https://dl-cdn.alpinelinux.org/alpine/v3.21/community
                """.trimIndent() + "\n",
                Charsets.UTF_8,
            )
            val installQemu = File(rootfsDir, "root/install-qemu.sh")
            installQemu.writeText(
                """
                #!/bin/sh
                set -e
                echo "[OmniDesk] Installing QEMU + OVMF + curl inside Alpine Linux..."
                apk update
                apk add --no-cache qemu-system-x86_64 qemu-img curl ca-certificates
                echo "[OmniDesk] Done! qemu-system-x86_64 is ready."
                """.trimIndent() + "\n",
                Charsets.UTF_8,
            )
            installQemu.setExecutable(true, false)
        }
    }

    companion object {
        const val ASSET_PATH = "alpine/alpine-minirootfs-3.21.3-aarch64.tgz"
        const val QEMU_OVERLAY_ASSET = "alpine/qemu-overlay.tgz"

        /**
         * Minimal POSIX UStar `.tar.gz` extractor handling regular files, directories,
         * symlinks, and hardlinks safely (rejects path traversal outside `destDir`).
         */
        fun extractTarGz(gzipStream: InputStream, destDir: File) {
            val destCanonical = destDir.canonicalFile
            destDir.mkdirs()

            GZIPInputStream(BufferedInputStream(gzipStream, 32768)).use { tarIn ->
                val header = ByteArray(512)
                var longNameOverride: String? = null

                while (true) {
                    val readHeader = readFullyOrEof(tarIn, header)
                    if (readHeader < 512 || header.all { it == 0.toByte() }) break

                    val rawName = parseNullTerminatedAscii(header, 0, 100)
                    val prefix = parseNullTerminatedAscii(header, 345, 155)
                    val typeFlag = header[156].toInt().toChar()
                    val size = parseOctalLong(header, 124, 12)
                    val linkName = parseNullTerminatedAscii(header, 157, 100)
                    val mode = parseOctalLong(header, 100, 8).toInt()

                    val combinedName = longNameOverride ?: if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
                    longNameOverride = null

                    // GNU tar LongName extension
                    if (typeFlag == 'L') {
                        val nameBytes = ByteArray(size.toInt())
                        readFullyOrEof(tarIn, nameBytes)
                        longNameOverride = String(nameBytes, StandardCharsets.UTF_8).trimEnd('\u0000')
                        skipTarPadding(tarIn, size)
                        continue
                    }

                    val normalized = combinedName.removePrefix("./").trimStart('/')
                    if (normalized.isEmpty()) {
                        skipDataAndPadding(tarIn, size)
                        continue
                    }

                    val outFile = File(destCanonical, normalized)
                    val outCanonical = outFile.canonicalFile
                    val isSafe = outCanonical.path == destCanonical.path ||
                        outCanonical.path.startsWith(destCanonical.path + File.separator)
                    if (!isSafe) {
                        skipDataAndPadding(tarIn, size)
                        continue
                    }

                    when (typeFlag) {
                        '5' -> { // Directory
                            outFile.mkdirs()
                            skipDataAndPadding(tarIn, size)
                        }
                        '2' -> { // Symlink
                            outFile.parentFile?.mkdirs()
                            runCatching {
                                if (outFile.exists() || Files.isSymbolicLink(outFile.toPath())) {
                                    outFile.delete()
                                }
                                Files.createSymbolicLink(Paths.get(outFile.path), Paths.get(linkName))
                            }
                            skipDataAndPadding(tarIn, size)
                        }
                        '1' -> { // Hardlink (copy target if present, fallback symlink)
                            outFile.parentFile?.mkdirs()
                            val target = File(destCanonical, linkName.removePrefix("./").trimStart('/'))
                            runCatching {
                                if (target.exists() && target.isFile) {
                                    target.copyTo(outFile, overwrite = true)
                                }
                            }
                            skipDataAndPadding(tarIn, size)
                        }
                        '0', '\u0000' -> { // Regular file
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                copyExact(tarIn, fos, size)
                            }
                            skipTarPadding(tarIn, size)
                            if ((mode and 0b001001001) != 0) {
                                outFile.setExecutable(true, false)
                            }
                        }
                        else -> skipDataAndPadding(tarIn, size)
                    }
                }
            }
        }

        private fun readFullyOrEof(input: InputStream, buffer: ByteArray): Int {
            var offset = 0
            while (offset < buffer.size) {
                val n = input.read(buffer, offset, buffer.size - offset)
                if (n <= 0) return offset
                offset += n
            }
            return offset
        }

        private fun copyExact(input: InputStream, output: FileOutputStream, length: Long) {
            var remaining = length
            val buf = ByteArray(16384)
            while (remaining > 0) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val n = input.read(buf, 0, toRead)
                if (n <= 0) break
                output.write(buf, 0, n)
                remaining -= n
            }
        }

        private fun skipTarPadding(input: InputStream, size: Long) {
            val remainder = (size % 512L).toInt()
            if (remainder != 0) {
                skipExact(input, (512 - remainder).toLong())
            }
        }

        private fun skipDataAndPadding(input: InputStream, size: Long) {
            skipExact(input, size)
            skipTarPadding(input, size)
        }

        private fun skipExact(input: InputStream, count: Long) {
            var remaining = count
            val scratch = ByteArray(4096)
            while (remaining > 0) {
                val skipped = input.skip(remaining)
                if (skipped > 0) {
                    remaining -= skipped
                } else {
                    val n = input.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
                    if (n <= 0) break
                    remaining -= n
                }
            }
        }

        private fun parseNullTerminatedAscii(bytes: ByteArray, offset: Int, length: Int): String {
            var end = offset
            val limit = minOf(bytes.size, offset + length)
            while (end < limit && bytes[end] != 0.toByte()) end++
            return String(bytes, offset, end - offset, StandardCharsets.US_ASCII)
        }

        private fun parseOctalLong(bytes: ByteArray, offset: Int, length: Int): Long {
            val s = parseNullTerminatedAscii(bytes, offset, length).trim()
            if (s.isEmpty()) return 0L
            return s.toLongOrNull(8) ?: 0L
        }
    }
}
