package com.omnidesk.app.qemu.engine

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Downloading(
        val id: String,
        val fileName: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val bytesPerSec: Long = 0L,
        val streams: Int = 1,
    ) : DownloadState {
        val progress: Float?
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }
    data class Completed(val id: String, val file: File) : DownloadState
    data class Failed(val id: String, val message: String) : DownloadState
}

/**
 * High-speed resumable ISO downloader with automatic multi-connection HTTP Range
 * acceleration (4 parallel streams when supported by the server), 128 KB buffered I/O,
 * and live MB/s throughput reporting.
 */
class IsoDownloader(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    val isosDir: File = File(context.filesDir, "isos").apply { mkdirs() }

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    fun getLocalFile(fileName: String): File {
        return if (fileName.equals("virtio-win.iso", ignoreCase = true)) {
            File(context.filesDir, "qemu/firmware/virtio-win.iso").apply { parentFile?.mkdirs() }
        } else {
            File(isosDir, fileName)
        }
    }

    fun isDownloaded(fileName: String): Boolean {
        val f = getLocalFile(fileName)
        return f.exists() && f.length() > 1024L * 1024L
    }

    fun startDownload(id: String, url: String, fileName: String, onFinished: (File) -> Unit = {}) {
        val target = getLocalFile(fileName)
        val partFile = File(target.parentFile, "$fileName.part")

        updateState(id, DownloadState.Downloading(id, fileName, partFile.length(), -1L))

        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                val (finalUrl, totalLen, supportsRanges) = probeServer(url)
                if (supportsRanges && totalLen >= 16L * 1024L * 1024L && !partFile.exists()) {
                    downloadParallel(id, finalUrl, fileName, partFile, totalLen, streams = 4)
                } else {
                    downloadSingleStream(id, finalUrl, fileName, partFile)
                }
                if (!isActive) return@launch
                if (target.exists()) target.delete()
                partFile.renameTo(target)
                updateState(id, DownloadState.Completed(id, target))
                onFinished(target)
            } catch (e: Exception) {
                updateState(id, DownloadState.Failed(id, e.message ?: "Download failed"))
            }
        }
    }

    private suspend fun downloadParallel(
        id: String,
        url: String,
        fileName: String,
        partFile: File,
        totalLen: Long,
        streams: Int,
    ) {
        RandomAccessFile(partFile, "rw").use { it.setLength(totalLen) }
        val downloaded = AtomicLong(0L)
        val startMs = System.currentTimeMillis()
        val lastEmit = AtomicLong(0L)
        val chunkSize = (totalLen + streams - 1) / streams

        kotlinx.coroutines.coroutineScope {
            val jobs = (0 until streams).map { idx ->
                val startByte = idx * chunkSize
                val endByte = minOf(totalLen - 1, startByte + chunkSize - 1)
                async(Dispatchers.IO) {
                    val conn = openFollowingRedirects(url, startByte, endByte)
                    try {
                        val code = conn.responseCode
                        if (code !in listOf(HttpURLConnection.HTTP_PARTIAL, HttpURLConnection.HTTP_OK)) {
                            error("Segment $idx HTTP $code")
                        }
                        conn.inputStream.use { input ->
                            RandomAccessFile(partFile, "rw").use { raf ->
                                raf.seek(startByte)
                                val buf = ByteArray(128 * 1024)
                                var remaining = endByte - startByte + 1
                                while (remaining > 0 && isActive) {
                                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                                    val read = input.read(buf, 0, toRead)
                                    if (read <= 0) break
                                    raf.write(buf, 0, read)
                                    remaining -= read
                                    val totalNow = downloaded.addAndGet(read.toLong())
                                    val now = System.currentTimeMillis()
                                    val prev = lastEmit.get()
                                    if (now - prev >= 140L && lastEmit.compareAndSet(prev, now)) {
                                        val elapsed = (now - startMs).coerceAtLeast(1L)
                                        val bps = (totalNow * 1000L) / elapsed
                                        updateState(id, DownloadState.Downloading(id, fileName, totalNow, totalLen, bps, streams))
                                    }
                                }
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                }
            }
            jobs.awaitAll()
        }
    }

    private suspend fun downloadSingleStream(
        id: String,
        url: String,
        fileName: String,
        partFile: File,
    ) {
        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        val conn = openFollowingRedirects(url, existingBytes, null)
        try {
            val code = conn.responseCode
            if (code !in listOf(HttpURLConnection.HTTP_OK, HttpURLConnection.HTTP_PARTIAL)) {
                error("Server returned HTTP $code")
            }
            val isResume = code == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
            val contentLength = conn.contentLengthLong
            val totalBytes = when {
                contentLength > 0L && isResume -> existingBytes + contentLength
                contentLength > 0L -> contentLength
                else -> -1L
            }
            var downloaded = if (isResume) existingBytes else 0L
            val startDownloaded = downloaded
            val startMs = System.currentTimeMillis()

            conn.inputStream.use { input ->
                FileOutputStream(partFile, isResume).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    var lastUiEmit = 0L
                    while (scope.isActive) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastUiEmit >= 140L) {
                            lastUiEmit = now
                            val elapsed = (now - startMs).coerceAtLeast(1L)
                            val bps = ((downloaded - startDownloaded) * 1000L) / elapsed
                            updateState(id, DownloadState.Downloading(id, fileName, downloaded, totalBytes, bps, 1))
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    fun cancelDownload(id: String) {
        activeJob?.cancel()
        activeJob = null
        updateState(id, DownloadState.Idle)
    }

    private fun probeServer(startUrl: String): Triple<String, Long, Boolean> {
        var currentUrl = startUrl
        repeat(8) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = false
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("User-Agent", "OmniDesk-Android/2.0")
            }
            try {
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location") ?: error("Redirect missing Location")
                    currentUrl = URL(URL(currentUrl), loc).toString()
                } else {
                    val len = conn.contentLengthLong
                    val acceptRanges = conn.getHeaderField("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                    return Triple(currentUrl, len, code == HttpURLConnection.HTTP_OK && acceptRanges)
                }
            } finally {
                conn.disconnect()
            }
        }
        return Triple(currentUrl, -1L, false)
    }

    private fun openFollowingRedirects(startUrl: String, rangeStart: Long, rangeEnd: Long?): HttpURLConnection {
        var currentUrl = startUrl
        repeat(8) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("User-Agent", "OmniDesk-Android/2.0")
                if (rangeEnd != null) {
                    setRequestProperty("Range", "bytes=$rangeStart-$rangeEnd")
                } else if (rangeStart > 0L) {
                    setRequestProperty("Range", "bytes=$rangeStart-")
                }
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val location = conn.getHeaderField("Location") ?: error("Redirect missing Location")
                currentUrl = URL(URL(currentUrl), location).toString()
                conn.disconnect()
            } else {
                return conn
            }
        }
        error("Too many redirects")
    }

    private fun updateState(id: String, state: DownloadState) {
        val next = _states.value.toMutableMap()
        next[id] = state
        _states.value = next
    }
}
