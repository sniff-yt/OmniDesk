package com.omnidesk.app.qemu.engine

import android.content.Context
import com.omnidesk.app.qemu.data.DiskFormat
import com.omnidesk.app.qemu.data.VirtualDiskInfo
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Creates real virtual disk images purely on-device without requiring `qemu-img`:
 * - Sparse RAW images (`ftruncate` / `setLength`)
 * - Valid QCOW2 v3 images with aligned L1 table, refcount table, and refcount block
 */
class DiskManager(context: Context) {

    val disksDir: File = File(context.filesDir, "disks").apply { mkdirs() }

    fun listDisks(): List<VirtualDiskInfo> {
        val files = disksDir.listFiles() ?: return emptyList()
        return files
            .filter { it.isFile && (it.extension.equals("qcow2", true) || it.extension.equals("img", true) || it.extension.equals("raw", true)) }
            .sortedByDescending { it.lastModified() }
            .map { file ->
                val format = if (isValidQcow2(file)) DiskFormat.QCOW2 else DiskFormat.RAW
                val virtualSizeBytes = if (format == DiskFormat.QCOW2) readQcow2VirtualSize(file) else file.length()
                VirtualDiskInfo(
                    id = file.name,
                    name = file.name,
                    filePath = file.absolutePath,
                    format = format,
                    virtualSizeGb = (virtualSizeBytes / GIB).coerceAtLeast(1L).toInt(),
                    actualSizeBytes = file.length(),
                    createdAtMs = file.lastModified(),
                )
            }
    }

    fun createDisk(nameInput: String, sizeGb: Int, format: DiskFormat): VirtualDiskInfo {
        val safeName = nameInput
            .trim()
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifEmpty { "disk_${System.currentTimeMillis()}" }
            .removeSuffix(".qcow2")
            .removeSuffix(".img")
            .removeSuffix(".raw")

        val target = uniqueDiskFile(safeName, format.extension)
        val clampedGb = sizeGb.coerceIn(1, 512)
        val virtualBytes = clampedGb.toLong() * GIB

        when (format) {
            DiskFormat.QCOW2 -> createQcow2V3Image(target, virtualBytes)
            DiskFormat.RAW -> createSparseRawImage(target, virtualBytes)
        }

        return VirtualDiskInfo(
            id = target.name,
            name = target.name,
            filePath = target.absolutePath,
            format = format,
            virtualSizeGb = clampedGb,
            actualSizeBytes = target.length(),
            createdAtMs = target.lastModified(),
        )
    }

    fun deleteDisk(filePath: String): Boolean {
        val target = File(filePath)
        return if (target.exists()) target.delete() else false
    }

    private fun uniqueDiskFile(baseName: String, ext: String): File {
        var candidate = File(disksDir, "$baseName.$ext")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(disksDir, "${baseName}_$counter.$ext")
            counter++
        }
        return candidate
    }

    companion object {
        const val GIB = 1024L * 1024L * 1024L
        const val QCOW2_MAGIC = 0x514649FB // "QFI\xfb"
        const val QCOW2_CLUSTER_BITS = 16 // 64 KiB clusters
        const val QCOW2_CLUSTER_SIZE = 1 shl QCOW2_CLUSTER_BITS
        const val QCOW2_HEADER_V3_LENGTH = 104

        /**
         * Builds a standards-compliant QCOW2 v3 image file:
         * - Cluster 0: QCOW2 v3 header (104 bytes, big-endian)
         * - Cluster 1: Refcount table (entry 0 -> Cluster 2)
         * - Cluster 2: Refcount block (clusters 0, 1, 2, and L1 clusters marked refcount=1)
         * - Cluster 3..: L1 table (zero-filled = unallocated sparse clusters)
         */
        fun createQcow2V3Image(target: File, virtualSizeBytes: Long) {
            require(virtualSizeBytes >= QCOW2_CLUSTER_SIZE) { "Virtual size must be at least 64 KiB" }

            val clusterSize = QCOW2_CLUSTER_SIZE.toLong()
            val l2EntriesPerCluster = clusterSize / 8L // 8192 entries * 64 KiB = 512 MiB per L1 entry
            val l2CoverageBytes = l2EntriesPerCluster * clusterSize
            val l1Size = ((virtualSizeBytes + l2CoverageBytes - 1L) / l2CoverageBytes).toInt()
            val l1ByteLength = l1Size.toLong() * 8L
            val l1Clusters = ((l1ByteLength + clusterSize - 1L) / clusterSize).toInt().coerceAtLeast(1)

            val refcountTableOffset = 1L * clusterSize
            val refcountBlockOffset = 2L * clusterSize
            val l1TableOffset = 3L * clusterSize
            val totalInitialClusters = 3 + l1Clusters
            val totalFileSize = totalInitialClusters.toLong() * clusterSize

            RandomAccessFile(target, "rw").use { raf ->
                raf.setLength(totalFileSize)

                // Cluster 0: Header (v3, big-endian)
                val header = ByteBuffer.allocate(QCOW2_HEADER_V3_LENGTH).order(ByteOrder.BIG_ENDIAN).apply {
                    putInt(QCOW2_MAGIC)              // 0: magic
                    putInt(3)                        // 4: version
                    putLong(0L)                      // 8: backing_file_offset
                    putInt(0)                        // 16: backing_file_size
                    putInt(QCOW2_CLUSTER_BITS)       // 20: cluster_bits (16 => 64 KiB)
                    putLong(virtualSizeBytes)        // 24: size
                    putInt(0)                        // 32: crypt_method (none)
                    putInt(l1Size)                   // 36: l1_size
                    putLong(l1TableOffset)           // 40: l1_table_offset
                    putLong(refcountTableOffset)     // 48: refcount_table_offset
                    putInt(1)                        // 56: refcount_table_clusters
                    putInt(0)                        // 60: nb_snapshots
                    putLong(0L)                      // 64: snapshots_offset
                    putLong(0L)                      // 72: incompatible_features
                    putLong(0L)                      // 80: compatible_features
                    putLong(0L)                      // 88: autoclear_features
                    putInt(4)                        // 96: refcount_order (4 => 16-bit refcounts)
                    putInt(QCOW2_HEADER_V3_LENGTH)   // 100: header_length
                }
                raf.seek(0L)
                raf.write(header.array())

                // Cluster 1: Refcount Table (entry 0 points to Cluster 2)
                val refTableEntry = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
                    .putLong(refcountBlockOffset)
                raf.seek(refcountTableOffset)
                raf.write(refTableEntry.array())

                // Cluster 2: Refcount Block (16-bit refcount=1 for each metadata cluster)
                val refBlock = ByteBuffer.allocate(totalInitialClusters * 2).order(ByteOrder.BIG_ENDIAN)
                repeat(totalInitialClusters) {
                    refBlock.putShort(1)
                }
                raf.seek(refcountBlockOffset)
                raf.write(refBlock.array())
            }
        }

        fun createSparseRawImage(target: File, virtualSizeBytes: Long) {
            RandomAccessFile(target, "rw").use { raf ->
                raf.setLength(virtualSizeBytes)
            }
        }

        fun isValidQcow2(file: File): Boolean {
            if (!file.exists() || file.length() < QCOW2_HEADER_V3_LENGTH) return false
            return runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    raf.readInt() == QCOW2_MAGIC
                }
            }.getOrDefault(false)
        }

        fun readQcow2VirtualSize(file: File): Long {
            return runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    if (raf.readInt() != QCOW2_MAGIC) return file.length()
                    raf.seek(24L)
                    raf.readLong()
                }
            }.getOrElse { file.length() }
        }
    }
}
