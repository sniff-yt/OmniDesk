package com.omnidesk.app.qemu.engine

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Downloading(
        val id: String,
        val fileName: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val bytesPerSec: Long = 0L,
        val streams: Int = 1,
        val etaSeconds: Long? = null,
        val statusNote: String = "",
    ) : DownloadState {
        val progress: Float?
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }
    data class Paused(
        val id: String,
        val fileName: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : DownloadState {
        val progress: Float?
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }
    data class Completed(val id: String, val file: File) : DownloadState
    data class Failed(val id: String, val message: String) : DownloadState
}

internal class RangeNotSupportedException(message: String) : IOException(message)

internal class SegmentState(
    val start: Long,
    var end: Long,
    var downloaded: Long = 0L,
    var reserved: Long = downloaded,
    var active: Boolean = false,
) {
    val nextOffset: Long get() = start + downloaded
    val nextReservedOffset: Long get() = start + reserved
    val remainingUnreserved: Long get() = (end - nextReservedOffset + 1L).coerceAtLeast(0L)
    val isComplete: Boolean get() = nextOffset > end
    val isReservedComplete: Boolean get() = nextReservedOffset > end
}

internal data class ProbeResult(
    val finalUrl: String,
    val totalLen: Long,
    val supportsRanges: Boolean,
    val etag: String = "",
    val lastModified: String = "",
)

/**
 * High-speed resumable ISO downloader:
 * - Up to 8 parallel HTTP Range streams with dynamic work-stealing segment splitting
 * - 256 KB buffered I/O with lock-free positional FileChannel writes
 * - Crash-safe `.omnipart.json` manifest (true pause/resume, automatic mirror refresh on expiry)
 * - Automatic cleanup of legacy v1.2.0 pre-allocated `.part` files and HTTP 416 self-healing
 * - Real-time sliding-window MB/s throughput and ETA reporting
 */
class IsoDownloader internal constructor(private val filesDir: File) {

    constructor(context: Context) : this(context.filesDir)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeFileNames = ConcurrentHashMap<String, String>()

    val isosDir: File = File(filesDir, "isos").apply { mkdirs() }

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    fun getLocalFile(fileName: String): File {
        return if (fileName.equals("virtio-win.iso", ignoreCase = true)) {
            File(filesDir, "qemu/firmware/virtio-win.iso").apply { parentFile?.mkdirs() }
        } else {
            File(isosDir, fileName)
        }
    }

    fun getPartFile(fileName: String): File {
        val target = getLocalFile(fileName)
        return File(target.parentFile, "$fileName.omnipart")
    }

    fun getManifestFile(fileName: String): File {
        val target = getLocalFile(fileName)
        return File(target.parentFile, "$fileName.omnipart.json")
    }

    private fun getLegacyPartFile(fileName: String): File {
        val target = getLocalFile(fileName)
        return File(target.parentFile, "$fileName.part")
    }

    fun isDownloaded(fileName: String): Boolean {
        val f = getLocalFile(fileName)
        return f.exists() && f.length() > 1024L * 1024L
    }

    fun stateFor(id: String, fileName: String): DownloadState? {
        val map = _states.value
        map[id]?.let { return it }
        return map.values.firstOrNull { st ->
            when (st) {
                is DownloadState.Downloading -> st.fileName == fileName
                is DownloadState.Paused -> st.fileName == fileName
                is DownloadState.Completed -> st.file.name == fileName
                is DownloadState.Failed -> activeFileNames[st.id] == fileName
                DownloadState.Idle -> false
            }
        }
    }

    fun getResumableBytes(fileName: String): Long {
        val manifest = readManifest(getManifestFile(fileName)) ?: return 0L
        if (!getPartFile(fileName).exists()) return 0L
        return manifest.segments.sumOf { it.downloaded }
    }

    fun startDownload(id: String, url: String, fileName: String, onFinished: (File) -> Unit = {}) {
        // Avoid duplicate concurrent writers to the same destination file
        activeFileNames.entries
            .filter { it.value == fileName && it.key != id }
            .forEach { (otherId, _) ->
                activeJobs.remove(otherId)?.cancel()
                activeFileNames.remove(otherId)
            }
        activeJobs.remove(id)?.cancel()

        activeFileNames[id] = fileName
        val job = scope.launch {
            runDownload(id, url, fileName, onFinished)
        }
        activeJobs[id] = job
        job.invokeOnCompletion {
            activeJobs.remove(id, job)
        }
    }

    /**
     * Suspends directly until download completes or throws (useful for unit tests and internal callers).
     */
    internal suspend fun runDownload(
        id: String,
        url: String,
        fileName: String,
        onFinished: (File) -> Unit = {},
    ) {
        val target = getLocalFile(fileName)
        val dataFile = getPartFile(fileName)
        val manifestFile = getManifestFile(fileName)
        val legacyPartFile = getLegacyPartFile(fileName)

        // Legacy v1.2.0 `.part` files were pre-allocated to full `totalLen` without a manifest,
        // which caused retries to send `Range: bytes=totalLen-` and fail with HTTP 416.
        if (legacyPartFile.exists()) {
            legacyPartFile.delete()
        }

        val initialResumeBytes = getResumableBytes(fileName)
        updateState(
            id,
            DownloadState.Downloading(
                id = id,
                fileName = fileName,
                downloadedBytes = initialResumeBytes,
                totalBytes = readManifest(manifestFile)?.totalLen ?: -1L,
                statusNote = "Connecting…",
            ),
        )

        var lastProgressBytes = initialResumeBytes
        var lastTotalBytes = -1L

        try {
            var restartedForChange = false
            while (true) {
                val probe = probeServer(url)
                lastTotalBytes = probe.totalLen

                if (probe.supportsRanges && probe.totalLen >= PARALLEL_MIN_BYTES) {
                    val existingManifest = readManifest(manifestFile)
                    val compatible = existingManifest != null &&
                        dataFile.exists() &&
                        dataFile.length() == probe.totalLen &&
                        existingManifest.totalLen == probe.totalLen &&
                        identifiersCompatible(existingManifest.etag, existingManifest.lastModified, probe.etag, probe.lastModified)

                    if (!compatible) {
                        manifestFile.delete()
                        dataFile.delete()
                        ensureStorageSpace(dataFile, probe.totalLen)
                    }

                    val streamCount = chooseStreamCount(probe.totalLen)
                    val segments = if (compatible) {
                        existingManifest!!.segments.map {
                            SegmentState(it.start, it.end, it.downloaded, it.downloaded, active = false)
                        }.toMutableList()
                    } else {
                        createInitialSegments(probe.totalLen, streamCount).toMutableList()
                    }

                    if (!compatible) {
                        RandomAccessFile(dataFile, "rw").use { it.setLength(probe.totalLen) }
                        saveManifest(manifestFile, probe, url, segments)
                    }

                    lastProgressBytes = segments.sumOf { it.downloaded }

                    try {
                        downloadParallel(
                            id = id,
                            sourceUrl = url,
                            initialProbe = probe,
                            fileName = fileName,
                            dataFile = dataFile,
                            manifestFile = manifestFile,
                            segments = segments,
                            maxStreams = streamCount,
                            onBytesProgress = { lastProgressBytes = it },
                        )
                    } catch (e: RangeNotSupportedException) {
                        manifestFile.delete()
                        dataFile.delete()
                        downloadSingleStream(
                            id = id,
                            url = probe.finalUrl,
                            fileName = fileName,
                            dataFile = dataFile,
                            expectedTotal = probe.totalLen,
                            onBytesProgress = { lastProgressBytes = it },
                        )
                    } catch (e: FileChangedException) {
                        manifestFile.delete()
                        dataFile.delete()
                        if (!restartedForChange) {
                            restartedForChange = true
                            continue
                        }
                        throw e
                    }
                } else {
                    manifestFile.delete()
                    // For single-stream downloads, wipe any pre-allocated file that came from a parallel attempt
                    if (dataFile.exists() && probe.totalLen > 0L && dataFile.length() >= probe.totalLen) {
                        dataFile.delete()
                    }
                    downloadSingleStream(
                        id = id,
                        url = probe.finalUrl,
                        fileName = fileName,
                        dataFile = dataFile,
                        expectedTotal = probe.totalLen,
                        onBytesProgress = { lastProgressBytes = it },
                    )
                }

                if (!currentCoroutineContext().isActive) {
                    throw CancellationException("Download paused")
                }

                if (probe.totalLen > 0L && dataFile.length() != probe.totalLen) {
                    throw IOException("Incomplete download (${dataFile.length()} / ${probe.totalLen} bytes)")
                }

                moveIntoPlace(dataFile, target)
                manifestFile.delete()
                legacyPartFile.delete()
                updateState(id, DownloadState.Completed(id, target))
                onFinished(target)
                return
            }
        } catch (ce: CancellationException) {
            if (getManifestFile(fileName).exists()) {
                val saved = getResumableBytes(fileName).coerceAtLeast(lastProgressBytes)
                val total = readManifest(manifestFile)?.totalLen ?: lastTotalBytes
                updateState(id, DownloadState.Paused(id, fileName, saved, total))
            } else {
                updateState(id, DownloadState.Idle)
            }
            throw ce
        } catch (e: Exception) {
            updateState(id, DownloadState.Failed(id, e.message ?: "Download failed"))
        }
    }

    private suspend fun downloadParallel(
        id: String,
        sourceUrl: String,
        initialProbe: ProbeResult,
        fileName: String,
        dataFile: File,
        manifestFile: File,
        segments: MutableList<SegmentState>,
        maxStreams: Int,
        onBytesProgress: (Long) -> Unit,
    ) {
        val totalLen = initialProbe.totalLen
        val lock = Any()
        val speedTracker = SpeedTracker()
        var currentUrl = initialProbe.finalUrl
        val urlLock = Any()
        val lastManifestSave = AtomicLong(System.currentTimeMillis())
        val lastEmit = AtomicLong(0L)
        val activeWorkers = AtomicLong(0L)

        fun totalDownloadedLocked(): Long = segments.sumOf { it.downloaded }

        fun maybeEmitAndPersist(forcePersist: Boolean = false, statusNote: String = "") {
            val now = System.currentTimeMillis()
            val prevEmit = lastEmit.get()
            if (forcePersist || (now - prevEmit >= UI_EMIT_INTERVAL_MS && lastEmit.compareAndSet(prevEmit, now))) {
                val totalDone: Long
                val snapshot: List<SegmentState>?
                synchronized(lock) {
                    totalDone = totalDownloadedLocked()
                    snapshot = if (forcePersist || now - lastManifestSave.get() >= MANIFEST_SAVE_INTERVAL_MS) {
                        lastManifestSave.set(now)
                        segments.map { SegmentState(it.start, it.end, it.downloaded, it.downloaded, false) }
                    } else {
                        null
                    }
                }
                if (snapshot != null) {
                    saveManifest(manifestFile, initialProbe, sourceUrl, snapshot)
                }
                onBytesProgress(totalDone)
                val bps = speedTracker.recordAndCompute(now, totalDone)
                val eta = computeEtaSeconds((totalLen - totalDone).coerceAtLeast(0L), bps)
                val streams = activeWorkers.get().toInt().coerceAtLeast(1)
                updateState(
                    id,
                    DownloadState.Downloading(
                        id = id,
                        fileName = fileName,
                        downloadedBytes = totalDone,
                        totalBytes = totalLen,
                        bytesPerSec = bps,
                        streams = streams,
                        etaSeconds = eta,
                        statusNote = statusNote,
                    ),
                )
            }
        }

        // Seed speed tracker with already-downloaded bytes so resume speed starts cleanly
        val startingBytes = synchronized(lock) { totalDownloadedLocked() }
        speedTracker.reset(System.currentTimeMillis(), startingBytes)
        maybeEmitAndPersist(forcePersist = false)

        if (startingBytes >= totalLen) {
            return
        }

        try {
            coroutineScope {
                val jobs = (0 until maxStreams).map {
                    async(Dispatchers.IO) {
                        val buf = ByteArray(IO_BUFFER_SIZE)
                        RandomAccessFile(dataFile, "rw").use { raf ->
                            val channel = raf.channel
                            while (coroutineContext.isActive) {
                                val seg = synchronized(lock) {
                                    claimOrSplitSegment(segments, MIN_SPLIT_REMAINING_BYTES)
                                } ?: break

                                activeWorkers.incrementAndGet()
                                try {
                                    var attempt = 0
                                    while (coroutineContext.isActive) {
                                        val reqRange = synchronized(lock) {
                                            if (seg.isReservedComplete) null
                                            else Pair(seg.nextReservedOffset, seg.end)
                                        } ?: break

                                        val urlToUse = synchronized(urlLock) { currentUrl }
                                        var conn: HttpURLConnection? = null
                                        try {
                                            conn = openFollowingRedirects(urlToUse, reqRange.first, reqRange.second)
                                            val code = conn.responseCode
                                            when {
                                                code == HttpURLConnection.HTTP_PARTIAL -> {
                                                    val input = conn.inputStream
                                                    input.use { stream ->
                                                        while (coroutineContext.isActive) {
                                                            val maxToRead = synchronized(lock) {
                                                                val rem = seg.remainingUnreserved
                                                                if (rem <= 0L) 0
                                                                else minOf(buf.size.toLong(), rem).toInt()
                                                            }
                                                            if (maxToRead <= 0) break

                                                            val read = stream.read(buf, 0, maxToRead)
                                                            if (read <= 0) break

                                                            var writePos = -1L
                                                            val accepted = synchronized(lock) {
                                                                val rem = seg.remainingUnreserved
                                                                val allow = minOf(read.toLong(), rem).toInt()
                                                                if (allow > 0) {
                                                                    writePos = seg.nextReservedOffset
                                                                    seg.reserved += allow
                                                                }
                                                                allow
                                                            }
                                                            if (accepted <= 0) break

                                                            writeFully(channel, buf, accepted, writePos)

                                                            synchronized(lock) {
                                                                seg.downloaded += accepted
                                                            }
                                                            attempt = 0
                                                            maybeEmitAndPersist()
                                                        }
                                                    }

                                                    val finishedSeg = synchronized(lock) {
                                                        // Keep `reserved` aligned with actually committed bytes before re-check
                                                        seg.reserved = seg.downloaded
                                                        seg.isComplete
                                                    }
                                                    if (finishedSeg) {
                                                        break
                                                    } else if (coroutineContext.isActive) {
                                                        throw IOException("Connection closed early at offset ${seg.nextOffset}")
                                                    }
                                                }
                                                code == HttpURLConnection.HTTP_OK -> {
                                                    if (reqRange.first == 0L && totalLen == reqRange.second + 1L) {
                                                        throw RangeNotSupportedException("Server ignored Range header")
                                                    }
                                                    throw RangeNotSupportedException("Server returned HTTP 200 for partial Range")
                                                }
                                                code == HTTP_RANGE_NOT_SATISFIABLE -> {
                                                    // Refresh mirror URL and verify file hasn't changed on the server
                                                    val refreshed = probeServer(sourceUrl)
                                                    if (refreshed.totalLen != totalLen ||
                                                        !identifiersCompatible(initialProbe.etag, initialProbe.lastModified, refreshed.etag, refreshed.lastModified)
                                                    ) {
                                                        throw FileChangedException("Remote file changed on server")
                                                    }
                                                    if (!refreshed.supportsRanges) {
                                                        throw RangeNotSupportedException("Server stopped supporting byte ranges")
                                                    }
                                                    synchronized(urlLock) { currentUrl = refreshed.finalUrl }
                                                    val alreadyDone = synchronized(lock) { seg.isComplete }
                                                    if (alreadyDone) break
                                                    throw IOException("Server returned HTTP 416 on byte ${reqRange.first}")
                                                }
                                                code in listOf(403, 410, 429, 500, 502, 503, 504) -> {
                                                    // Signed CDN links (e.g. SourceForge) expire or rate-limit individual mirrors
                                                    val refreshed = runCatching { probeServer(sourceUrl) }.getOrNull()
                                                    if (refreshed != null && refreshed.totalLen == totalLen) {
                                                        synchronized(urlLock) { currentUrl = refreshed.finalUrl }
                                                    }
                                                    throw IOException("HTTP $code")
                                                }
                                                else -> {
                                                    throw IOException("Segment HTTP $code")
                                                }
                                            }
                                        } catch (ce: CancellationException) {
                                            throw ce
                                        } catch (fatal: RangeNotSupportedException) {
                                            throw fatal
                                        } catch (fatal: FileChangedException) {
                                            throw fatal
                                        } catch (e: IOException) {
                                            synchronized(lock) {
                                                seg.reserved = seg.downloaded
                                            }
                                            attempt++
                                            if (attempt >= MAX_SEGMENT_RETRIES || !coroutineContext.isActive) {
                                                throw IOException("Download failed after $attempt retries: ${e.message}", e)
                                            }
                                            maybeEmitAndPersist(forcePersist = true, statusNote = "Reconnecting…")
                                            delay(retryBackoffMs(attempt))
                                        } finally {
                                            conn?.disconnect()
                                        }
                                    }
                                } finally {
                                    synchronized(lock) {
                                        seg.reserved = seg.downloaded
                                        seg.active = false
                                    }
                                    activeWorkers.decrementAndGet()
                                }
                            }
                        }
                    }
                }
                jobs.awaitAll()
            }
        } finally {
            // Always persist exact committed offsets on pause/cancel/error
            val snapshot = synchronized(lock) {
                segments.map { SegmentState(it.start, it.end, it.downloaded, it.downloaded, false) }
            }
            if (snapshot.sumOf { it.downloaded } < totalLen) {
                saveManifest(manifestFile, initialProbe, sourceUrl, snapshot)
            }
        }

        val finalDone = synchronized(lock) { totalDownloadedLocked() }
        if (finalDone != totalLen) {
            throw IOException("Download incomplete ($finalDone / $totalLen bytes)")
        }
        onBytesProgress(finalDone)
    }

    private suspend fun downloadSingleStream(
        id: String,
        url: String,
        fileName: String,
        dataFile: File,
        expectedTotal: Long,
        onBytesProgress: (Long) -> Unit,
    ) {
        var retriedAfter416 = false
        while (true) {
            val existingBytes = if (dataFile.exists()) dataFile.length() else 0L
            // Never request `Range: bytes=totalLen-` — that guarantees HTTP 416
            if (expectedTotal > 0L && existingBytes >= expectedTotal) {
                if (existingBytes == expectedTotal) {
                    onBytesProgress(existingBytes)
                    return
                }
                dataFile.delete()
                continue
            }

            val conn = openFollowingRedirects(url, existingBytes, null)
            try {
                val code = conn.responseCode
                if (code == HTTP_RANGE_NOT_SATISFIABLE) {
                    dataFile.delete()
                    if (!retriedAfter416) {
                        retriedAfter416 = true
                        continue
                    }
                    throw IOException("Server returned HTTP 416")
                }
                if (code !in listOf(HttpURLConnection.HTTP_OK, HttpURLConnection.HTTP_PARTIAL)) {
                    throw IOException("Server returned HTTP $code")
                }

                val isResume = code == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
                val contentLength = conn.contentLengthLong
                val totalBytes = when {
                    expectedTotal > 0L -> expectedTotal
                    contentLength > 0L && isResume -> existingBytes + contentLength
                    contentLength > 0L -> contentLength
                    else -> -1L
                }
                var downloaded = if (isResume) existingBytes else 0L
                val speedTracker = SpeedTracker()
                speedTracker.reset(System.currentTimeMillis(), downloaded)
                onBytesProgress(downloaded)

                conn.inputStream.use { input ->
                    FileOutputStream(dataFile, isResume).use { output ->
                        val buffer = ByteArray(IO_BUFFER_SIZE)
                        var lastUiEmit = 0L
                        while (currentCoroutineContext().isActive) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastUiEmit >= UI_EMIT_INTERVAL_MS) {
                                lastUiEmit = now
                                onBytesProgress(downloaded)
                                val bps = speedTracker.recordAndCompute(now, downloaded)
                                val eta = if (totalBytes > 0L) computeEtaSeconds((totalBytes - downloaded).coerceAtLeast(0L), bps) else null
                                updateState(
                                    id,
                                    DownloadState.Downloading(
                                        id = id,
                                        fileName = fileName,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                        bytesPerSec = bps,
                                        streams = 1,
                                        etaSeconds = eta,
                                    ),
                                )
                            }
                        }
                    }
                }
                if (!currentCoroutineContext().isActive) {
                    throw CancellationException("Download paused")
                }
                if (totalBytes > 0L && downloaded != totalBytes) {
                    throw IOException("Connection closed early ($downloaded / $totalBytes bytes)")
                }
                onBytesProgress(downloaded)
                return
            } finally {
                conn.disconnect()
            }
        }
    }

    fun pauseDownload(id: String) {
        activeJobs.remove(id)?.cancel()
    }

    fun cancelDownload(id: String, deletePartial: Boolean = false) {
        activeJobs.remove(id)?.cancel()
        val fileName = activeFileNames.remove(id)
        if (deletePartial && fileName != null) {
            getPartFile(fileName).delete()
            getManifestFile(fileName).delete()
            getLegacyPartFile(fileName).delete()
        }
        updateState(id, DownloadState.Idle)
    }

    private fun probeServer(startUrl: String): ProbeResult {
        // Prefer GET Range: bytes=0-0 because it proves real Range support and works even when HEAD is blocked/missing Content-Length
        runCatching {
            val probeGet = probeWithGetByteZero(startUrl)
            if (probeGet != null) return probeGet
        }
        return probeWithHead(startUrl)
    }

    private fun probeWithGetByteZero(startUrl: String): ProbeResult? {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = PROBE_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Range", "bytes=0-0")
            }
            try {
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location") ?: return null
                    currentUrl = URL(URL(currentUrl), loc).toString()
                } else if (code == HttpURLConnection.HTTP_PARTIAL) {
                    val total = parseContentRangeTotal(conn.getHeaderField("Content-Range"))
                    val etag = conn.getHeaderField("ETag").orEmpty()
                    val lastMod = conn.getHeaderField("Last-Modified").orEmpty()
                    runCatching { conn.inputStream.use { it.read() } }
                    if (total > 0L) {
                        return ProbeResult(currentUrl, total, supportsRanges = true, etag = etag, lastModified = lastMod)
                    }
                    return null
                } else if (code == HttpURLConnection.HTTP_OK) {
                    val len = conn.contentLengthLong
                    val etag = conn.getHeaderField("ETag").orEmpty()
                    val lastMod = conn.getHeaderField("Last-Modified").orEmpty()
                    return ProbeResult(currentUrl, len, supportsRanges = false, etag = etag, lastModified = lastMod)
                } else {
                    return null
                }
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    private fun probeWithHead(startUrl: String): ProbeResult {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = PROBE_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept-Encoding", "identity")
            }
            try {
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location") ?: error("Redirect missing Location")
                    currentUrl = URL(URL(currentUrl), loc).toString()
                } else {
                    val len = conn.contentLengthLong
                    val acceptRanges = conn.getHeaderField("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                    val etag = conn.getHeaderField("ETag").orEmpty()
                    val lastMod = conn.getHeaderField("Last-Modified").orEmpty()
                    return ProbeResult(
                        finalUrl = currentUrl,
                        totalLen = len,
                        supportsRanges = code == HttpURLConnection.HTTP_OK && acceptRanges && len > 0L,
                        etag = etag,
                        lastModified = lastMod,
                    )
                }
            } finally {
                conn.disconnect()
            }
        }
        return ProbeResult(currentUrl, -1L, false)
    }

    private fun openFollowingRedirects(startUrl: String, rangeStart: Long, rangeEnd: Long?): HttpURLConnection {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Encoding", "identity")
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

    private fun writeFully(channel: java.nio.channels.FileChannel, buf: ByteArray, length: Int, startPos: Long) {
        val bb = ByteBuffer.wrap(buf, 0, length)
        var pos = startPos
        while (bb.hasRemaining()) {
            pos += channel.write(bb, pos)
        }
    }

    private fun ensureStorageSpace(dataFile: File, requiredBytes: Long) {
        val usable = dataFile.parentFile?.usableSpace ?: return
        if (usable > 0L && usable < requiredBytes + 16L * 1024L * 1024L) {
            val needMb = requiredBytes / (1024L * 1024L)
            val freeMb = usable / (1024L * 1024L)
            throw IOException("Not enough storage space (need ~${needMb} MB, have ${freeMb} MB free)")
        }
    }

    private fun moveIntoPlace(source: File, target: File) {
        if (target.exists()) target.delete()
        if (source.renameTo(target)) return
        // Fallback copy if rename fails across mounts
        source.inputStream().use { input ->
            FileOutputStream(target).use { output ->
                input.copyTo(output, IO_BUFFER_SIZE)
            }
        }
        if (target.length() != source.length()) {
            target.delete()
            throw IOException("Failed to finalize downloaded file")
        }
        source.delete()
    }

    private fun saveManifest(manifestFile: File, probe: ProbeResult, sourceUrl: String, segments: List<SegmentState>) {
        val arr = JSONArray()
        segments.forEach { s ->
            arr.put(
                JSONObject()
                    .put("start", s.start)
                    .put("end", s.end)
                    .put("downloaded", s.downloaded),
            )
        }
        val obj = JSONObject()
            .put("sourceUrl", sourceUrl)
            .put("totalLen", probe.totalLen)
            .put("etag", probe.etag)
            .put("lastModified", probe.lastModified)
            .put("segments", arr)
        val tmp = File(manifestFile.parentFile, "${manifestFile.name}.tmp")
        runCatching {
            tmp.writeText(obj.toString())
            if (!tmp.renameTo(manifestFile)) {
                manifestFile.writeText(obj.toString())
                tmp.delete()
            }
        }
    }

    internal data class DownloadManifest(
        val sourceUrl: String,
        val totalLen: Long,
        val etag: String,
        val lastModified: String,
        val segments: List<SegmentState>,
    )

    internal fun readManifest(manifestFile: File): DownloadManifest? {
        if (!manifestFile.exists()) return null
        return runCatching {
            val obj = JSONObject(manifestFile.readText())
            val totalLen = obj.getLong("totalLen")
            val arr = obj.getJSONArray("segments")
            if (totalLen <= 0L || arr.length() == 0) return null
            val segs = ArrayList<SegmentState>(arr.length())
            for (i in 0 until arr.length()) {
                val s = arr.getJSONObject(i)
                val start = s.getLong("start")
                val end = s.getLong("end")
                val done = s.getLong("downloaded").coerceIn(0L, (end - start + 1L).coerceAtLeast(0L))
                segs.add(SegmentState(start, end, done, done, false))
            }
            DownloadManifest(
                sourceUrl = obj.optString("sourceUrl"),
                totalLen = totalLen,
                etag = obj.optString("etag"),
                lastModified = obj.optString("lastModified"),
                segments = segs,
            )
        }.getOrNull()
    }

    private fun updateState(id: String, state: DownloadState) {
        val next = _states.value.toMutableMap()
        next[id] = state
        _states.value = next
    }

    private class FileChangedException(message: String) : IOException(message)

    private class SpeedTracker {
        private val samples = ArrayDeque<Pair<Long, Long>>()
        private var lastBytes = 0L

        fun reset(nowMs: Long, bytes: Long) {
            synchronized(samples) {
                samples.clear()
                samples.addLast(nowMs to bytes)
                lastBytes = bytes
            }
        }

        fun recordAndCompute(nowMs: Long, bytes: Long): Long {
            synchronized(samples) {
                if (bytes < lastBytes) {
                    samples.clear()
                }
                lastBytes = bytes
                samples.addLast(nowMs to bytes)
                val cutoff = nowMs - SPEED_WINDOW_MS
                while (samples.size > 2 && samples.first().first < cutoff) {
                    samples.removeFirst()
                }
                val first = samples.first()
                val dt = (nowMs - first.first).coerceAtLeast(1L)
                val db = (bytes - first.second).coerceAtLeast(0L)
                return (db * 1000L) / dt
            }
        }
    }

    companion object {
        private const val USER_AGENT = "OmniDesk-Android/2.1"
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
        private const val MAX_REDIRECTS = 10
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val PROBE_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val IO_BUFFER_SIZE = 256 * 1024
        private const val PARALLEL_MIN_BYTES = 2L * 1024L * 1024L
        private const val MIN_SPLIT_REMAINING_BYTES = 8L * 1024L * 1024L
        private const val MAX_SEGMENT_RETRIES = 5
        private const val UI_EMIT_INTERVAL_MS = 140L
        private const val MANIFEST_SAVE_INTERVAL_MS = 1_500L
        private const val SPEED_WINDOW_MS = 2_500L

        internal fun parseContentRangeTotal(header: String?): Long {
            if (header.isNullOrBlank()) return -1L
            val slash = header.lastIndexOf('/')
            if (slash < 0 || slash + 1 >= header.length) return -1L
            val totalPart = header.substring(slash + 1).trim()
            if (totalPart == "*") return -1L
            return totalPart.toLongOrNull() ?: -1L
        }

        internal fun chooseStreamCount(totalLen: Long): Int = when {
            totalLen >= 32L * 1024L * 1024L -> 8
            totalLen >= 8L * 1024L * 1024L -> 4
            totalLen >= 2L * 1024L * 1024L -> 2
            else -> 1
        }

        internal fun createInitialSegments(totalLen: Long, streamCount: Int): List<SegmentState> {
            val count = streamCount.coerceIn(1, 16)
            val chunkSize = (totalLen + count - 1L) / count
            return buildList {
                var start = 0L
                while (start < totalLen) {
                    val end = minOf(totalLen - 1L, start + chunkSize - 1L)
                    add(SegmentState(start, end))
                    start = end + 1L
                }
            }
        }

        internal fun claimOrSplitSegment(
            segments: MutableList<SegmentState>,
            minSplitRemainingBytes: Long = MIN_SPLIT_REMAINING_BYTES,
        ): SegmentState? {
            val free = segments.firstOrNull { !it.active && !it.isReservedComplete }
            if (free != null) {
                free.active = true
                return free
            }
            val donor = segments
                .filter { it.active && it.remainingUnreserved >= minSplitRemainingBytes }
                .maxByOrNull { it.remainingUnreserved }
                ?: return null
            val splitPoint = donor.nextReservedOffset + donor.remainingUnreserved / 2L
            val oldEnd = donor.end
            donor.end = splitPoint - 1L
            val stolen = SegmentState(start = splitPoint, end = oldEnd, downloaded = 0L, reserved = 0L, active = true)
            segments.add(stolen)
            return stolen
        }

        internal fun identifiersCompatible(
            oldEtag: String,
            oldLastMod: String,
            newEtag: String,
            newLastMod: String,
        ): Boolean {
            if (oldEtag.isNotBlank() && newEtag.isNotBlank()) return oldEtag == newEtag
            if (oldLastMod.isNotBlank() && newLastMod.isNotBlank()) return oldLastMod == newLastMod
            return true
        }

        internal fun computeEtaSeconds(remainingBytes: Long, bytesPerSec: Long): Long? {
            if (remainingBytes <= 0L || bytesPerSec <= 0L) return null
            return (remainingBytes + bytesPerSec - 1L) / bytesPerSec
        }

        internal fun retryBackoffMs(attempt: Int): Long = when (attempt) {
            1 -> 500L
            2 -> 1_200L
            3 -> 2_500L
            4 -> 4_000L
            else -> 6_000L
        }

        fun formatEta(etaSeconds: Long?): String {
            if (etaSeconds == null || etaSeconds <= 0L) return ""
            val mins = etaSeconds / 60L
            val secs = etaSeconds % 60L
            return when {
                mins >= 60L -> "${mins / 60L}h ${mins % 60L}m left"
                mins > 0L -> "${mins}m ${secs}s left"
                else -> "${secs}s left"
            }
        }
    }
}
