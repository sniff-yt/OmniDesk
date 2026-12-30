package com.omnidesk.app

import com.omnidesk.app.qemu.engine.DownloadState
import com.omnidesk.app.qemu.engine.IsoDownloader
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.Closeable
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

class IsoDownloaderTest {

    @Test
    fun helperMathAndSegmentSplittingCoverEveryByteWithoutOverlap() {
        assertEquals(965738496L, IsoDownloader.parseContentRangeTotal("bytes 0-0/965738496"))
        assertEquals(-1L, IsoDownloader.parseContentRangeTotal("bytes 0-0/*"))
        assertEquals(-1L, IsoDownloader.parseContentRangeTotal(null))

        assertEquals(8, IsoDownloader.chooseStreamCount(965738496L))
        assertEquals(4, IsoDownloader.chooseStreamCount(10L * 1024L * 1024L))
        assertEquals(2, IsoDownloader.chooseStreamCount(4L * 1024L * 1024L))
        assertEquals(1, IsoDownloader.chooseStreamCount(512L * 1024L))

        assertEquals(10L, IsoDownloader.computeEtaSeconds(100L, 10L))
        assertNull(IsoDownloader.computeEtaSeconds(0L, 10L))
        assertEquals("2m 5s left", IsoDownloader.formatEta(125L))
        assertEquals("45s left", IsoDownloader.formatEta(45L))

        val total = 100L * 1024L * 1024L
        val segs = IsoDownloader.createInitialSegments(total, 4).toMutableList()
        assertEquals(4, segs.size)

        val claimed = (0 until 4).mapNotNull { IsoDownloader.claimOrSplitSegment(segs) }
        assertEquals(4, claimed.size)

        // Worker finishes early and steals half of the largest remaining active segment
        claimed[0].reserved = claimed[0].end - claimed[0].start + 1L
        claimed[0].downloaded = claimed[0].reserved
        claimed[0].active = false
        val stolen = IsoDownloader.claimOrSplitSegment(segs)
        assertTrue("Expected dynamic segment split", stolen != null)

        val sorted = segs.sortedBy { it.start }
        var expectedStart = 0L
        for (s in sorted) {
            assertEquals("Gap or overlap at ${s.start}", expectedStart, s.start)
            assertTrue(s.end >= s.start)
            expectedStart = s.end + 1L
        }
        assertEquals(total, expectedStart)
    }

    @Test
    fun legacyFullLengthPartFileDoesNotTriggerHttp416AndDownloadsParallel() = runTest {
        val tempDir = Files.createTempDirectory("omnidesk-dl-legacy").toFile()
        val payload = Random(42).nextBytes(5 * 1024 * 1024 + 137) // > 2 MB triggers parallel mode
        MiniRangeServer(payload, supportRanges = true, etag = "\"test-v1\"").use { server ->
            try {
                val downloader = IsoDownloader(tempDir)
                val fileName = "android-x86_64-9.0-r2.iso"

                // Reproduce the exact v1.2.0 bug: full-length all-zero `.part` file left on disk
                val legacyPart = File(downloader.isosDir, "$fileName.part")
                legacyPart.writeBytes(ByteArray(payload.size))
                assertEquals(payload.size.toLong(), legacyPart.length())

                var completedFile: File? = null
                downloader.runDownload(
                    id = "preloaded-android-pc-rooted",
                    url = "http://127.0.0.1:${server.port}/$fileName",
                    fileName = fileName,
                    onFinished = { completedFile = it },
                )

                assertFalse("Legacy .part file must be deleted", legacyPart.exists())
                assertTrue("Download should complete", downloader.states.value["preloaded-android-pc-rooted"] is DownloadState.Completed)
                assertTrue(completedFile != null && completedFile!!.exists())
                assertArrayEquals(payload, completedFile!!.readBytes())
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun singleStreamFallbackHealsHttp416Automatically() = runTest {
        val tempDir = Files.createTempDirectory("omnidesk-dl-416").toFile()
        val payload = Random(7).nextBytes(700 * 1024)
        MiniRangeServer(payload, supportRanges = false, force416OnRange = true, etag = "\"single-v1\"").use { server ->
            try {
                val downloader = IsoDownloader(tempDir)
                val fileName = "single.iso"

                // Seed a corrupt oversized partial file that would trigger HTTP 416 without self-healing
                val partFile = downloader.getPartFile(fileName)
                partFile.writeBytes(ByteArray(payload.size + 4096))

                var completedFile: File? = null
                downloader.runDownload(
                    id = "single-test",
                    url = "http://127.0.0.1:${server.port}/$fileName",
                    fileName = fileName,
                    onFinished = { completedFile = it },
                )

                assertTrue(downloader.states.value["single-test"] is DownloadState.Completed)
                assertArrayEquals(payload, completedFile!!.readBytes())
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun parallelDownloadRetriesTransient503AndEarlyEof() = runTest {
        val tempDir = Files.createTempDirectory("omnidesk-dl-retry").toFile()
        val payload = Random(99).nextBytes(4 * 1024 * 1024 + 55)
        val failedOnce503 = AtomicInteger(0)
        val truncatedOnce = AtomicInteger(0)
        MiniRangeServer(
            payload = payload,
            supportRanges = true,
            etag = "\"retry-v1\"",
            inject503 = failedOnce503,
            injectShortRead = truncatedOnce,
        ).use { server ->
            try {
                val downloader = IsoDownloader(tempDir)
                var completedFile: File? = null
                downloader.runDownload(
                    id = "retry-test",
                    url = "http://127.0.0.1:${server.port}/retry.iso",
                    fileName = "retry.iso",
                    onFinished = { completedFile = it },
                )

                assertTrue("Should have recovered from injected 503", failedOnce503.get() > 0)
                assertTrue("Should have recovered from injected short read", truncatedOnce.get() > 0)
                assertArrayEquals(payload, completedFile!!.readBytes())
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun manifestResumeDownloadsOnlyMissingBytes() = runTest {
        val tempDir = Files.createTempDirectory("omnidesk-dl-resume").toFile()
        val payload = Random(123).nextBytes(3 * 1024 * 1024)
        val servedBytes = AtomicLong(0L)
        MiniRangeServer(
            payload = payload,
            supportRanges = true,
            etag = "\"resume-v1\"",
            servedBytesCounter = servedBytes,
        ).use { server ->
            try {
                val url = "http://127.0.0.1:${server.port}/resume.iso"
                val downloader = IsoDownloader(tempDir)
                val fileName = "resume.iso"
                val partFile = downloader.getPartFile(fileName)
                val manifestFile = downloader.getManifestFile(fileName)

                val half = payload.size / 2
                val seeded = ByteArray(payload.size)
                System.arraycopy(payload, 0, seeded, 0, half)
                partFile.writeBytes(seeded)

                manifestFile.writeText(
                    """
                    {
                      "sourceUrl": "$url",
                      "totalLen": ${payload.size},
                      "etag": "\"resume-v1\"",
                      "lastModified": "",
                      "segments": [
                        {"start": 0, "end": ${half - 1}, "downloaded": $half},
                        {"start": $half, "end": ${payload.size - 1}, "downloaded": 0}
                      ]
                    }
                    """.trimIndent(),
                )

                var completedFile: File? = null
                downloader.runDownload(
                    id = "resume-test",
                    url = url,
                    fileName = fileName,
                    onFinished = { completedFile = it },
                )

                assertArrayEquals(payload, completedFile!!.readBytes())
                assertFalse("Manifest should be removed after completion", manifestFile.exists())
                // Probe byte (1 byte) + second half only — never re-download the first half
                assertTrue("Expected resume to fetch only missing half, got ${servedBytes.get()} bytes", servedBytes.get() <= half + 1024L)
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    private class MiniRangeServer(
        private val payload: ByteArray,
        private val supportRanges: Boolean,
        private val etag: String,
        private val force416OnRange: Boolean = false,
        private val inject503: AtomicInteger? = null,
        private val injectShortRead: AtomicInteger? = null,
        private val servedBytesCounter: AtomicLong? = null,
    ) : Closeable {
        private val socket = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        private val executor = Executors.newCachedThreadPool()
        val port: Int get() = socket.localPort

        init {
            executor.submit {
                while (running.get()) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    executor.submit { handleClient(client) }
                }
            }
        }

        private fun handleClient(client: java.net.Socket) {
            client.use { s ->
                runCatching {
                    val reader = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII))
                    val requestLine = reader.readLine() ?: return
                    val method = requestLine.substringBefore(' ')
                    val headers = mutableMapOf<String, String>()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        val colon = line.indexOf(':')
                        if (colon > 0) {
                            headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                        }
                    }

                    val out = s.getOutputStream()
                    fun writeHeaders(status: String, extra: List<String>) {
                        val sb = StringBuilder("HTTP/1.1 $status\r\nConnection: close\r\n")
                        extra.forEach { sb.append(it).append("\r\n") }
                        sb.append("\r\n")
                        out.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
                    }

                    if (method.equals("HEAD", ignoreCase = true)) {
                        val hdrs = mutableListOf("ETag: $etag", "Content-Length: ${payload.size}")
                        if (supportRanges) hdrs.add("Accept-Ranges: bytes")
                        writeHeaders("200 OK", hdrs)
                        out.flush()
                        return
                    }

                    val rangeHeader = headers["range"]
                    if (rangeHeader != null && supportRanges && rangeHeader.startsWith("bytes=")) {
                        val spec = rangeHeader.removePrefix("bytes=").split("-")
                        val start = spec[0].toIntOrNull() ?: 0
                        val end = spec.getOrNull(1)?.takeIf { it.isNotBlank() }?.toIntOrNull() ?: (payload.size - 1)
                        if (start >= payload.size || end < start) {
                            writeHeaders("416 Range Not Satisfiable", listOf("Content-Length: 0"))
                            out.flush()
                            return
                        }
                        val actualEnd = minOf(end, payload.size - 1)
                        if (start > 0 && inject503 != null && inject503.compareAndSet(0, 1)) {
                            writeHeaders("503 Service Unavailable", listOf("Content-Length: 0"))
                            out.flush()
                            return
                        }
                        val sliceLen = actualEnd - start + 1
                        writeHeaders(
                            "206 Partial Content",
                            listOf(
                                "ETag: $etag",
                                "Accept-Ranges: bytes",
                                "Content-Range: bytes $start-$actualEnd/${payload.size}",
                                "Content-Length: $sliceLen",
                            ),
                        )
                        if (start > 0 && sliceLen > 65536 && injectShortRead != null && injectShortRead.compareAndSet(0, 1)) {
                            val partial = sliceLen / 3
                            out.write(payload, start, partial)
                            out.flush()
                            servedBytesCounter?.addAndGet(partial.toLong())
                            return
                        }
                        out.write(payload, start, sliceLen)
                        out.flush()
                        servedBytesCounter?.addAndGet(sliceLen.toLong())
                    } else if (rangeHeader != null && force416OnRange && !rangeHeader.startsWith("bytes=0-0")) {
                        writeHeaders("416 Range Not Satisfiable", listOf("Content-Length: 0"))
                        out.flush()
                    } else {
                        writeHeaders(
                            "200 OK",
                            listOf(
                                "ETag: $etag",
                                "Content-Length: ${payload.size}",
                            ),
                        )
                        out.write(payload)
                        out.flush()
                        servedBytesCounter?.addAndGet(payload.size.toLong())
                    }
                }
            }
        }

        override fun close() {
            running.set(false)
            runCatching { socket.close() }
            executor.shutdownNow()
        }
    }
}
