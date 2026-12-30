package com.omnidesk.app.qemu.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.audiofx.Equalizer
import android.os.Process
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile

/**
 * High-stability PCM audio streamer inspired by Vectras VM's `StreamAudio` + Android low-latency audio tuning.
 *
 * Streams 48 kHz 16-bit stereo PCM (matching Android AudioFlinger's native mixer rate to avoid resampling)
 * from QEMU's `-audiodev wav` directly into [AudioTrack] with:
 * - `THREAD_PRIORITY_URGENT_AUDIO` to prevent crackling during heavy TCG emulation
 * - `4x minBuffer` ring buffer + buffer-aligned reads (underrun resistant)
 * - Drift catch-up if QEMU writes far ahead while paused/backgrounded
 * - Optional hardware Equalizer preset & live volume control
 *
 * Works inside PRoot Alpine without requiring PulseAudio or an ALSA daemon.
 */
class WavAudioPlayer(
    private val onLog: (String) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    @Volatile private var track: AudioTrack? = null
    @Volatile private var equalizer: Equalizer? = null
    @Volatile private var currentVolume: Float = 1.0f
    @Volatile private var eqEnabled: Boolean = false

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        currentVolume = clamped
        runCatching { track?.setVolume(clamped) }
    }

    fun getVolume(): Float = currentVolume

    fun setEqualizerEnabled(enabled: Boolean) {
        eqEnabled = enabled
        runCatching { equalizer?.enabled = enabled }
    }

    fun start(wavPath: String) {
        stop()
        job = scope.launch {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
            val wavFile = File(wavPath)
            var audioTrack: AudioTrack? = null
            var raf: RandomAccessFile? = null
            var eq: Equalizer? = null
            try {
                // Wait for QEMU to emit the WAV header once the guest sound card initializes
                while (isActive && (!wavFile.exists() || wavFile.length() <= WAV_HEADER_BYTES)) {
                    delay(120)
                }
                if (!isActive) return@launch

                val minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(8192)

                audioTrack = runCatching {
                    AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build(),
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(SAMPLE_RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                                .build(),
                        )
                        .setBufferSizeInBytes(minBuf * 4)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                        .build()
                }.getOrElse {
                    // Fallback on older OEM AudioFlingers rejecting LOW_LATENCY
                    AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build(),
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(SAMPLE_RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                                .build(),
                        )
                        .setBufferSizeInBytes(minBuf * 4)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()
                }

                audioTrack.setVolume(currentVolume)
                track = audioTrack

                // Optional subtle warmth/clarity EQ curve (5-band safe)
                eq = runCatching {
                    Equalizer(0, audioTrack.audioSessionId).apply {
                        if (numberOfBands >= 5) {
                            val boost = shortArrayOf(150, 100, 0, 150, 100) // mB (+1.5dB bass/presence)
                            for (i in 0 until 5) {
                                setBandLevel(i.toShort(), boost[i])
                            }
                        }
                        enabled = eqEnabled
                    }
                }.getOrNull()
                equalizer = eq

                audioTrack.play()
                onLog("Audio attached (48 kHz stereo PCM · ${minBuf * 4 / 1024} KB ring buffer)")

                raf = RandomAccessFile(wavFile, "r")
                var offset = WAV_HEADER_BYTES.toLong()
                val initialLen = raf.length()
                if (initialLen - offset > MAX_DRIFT_BYTES) {
                    offset = alignFrame(initialLen - minBuf.toLong())
                }
                val chunk = ByteArray(minBuf)
                while (isActive) {
                    val len = raf.length()
                    if (len - offset > MAX_DRIFT_BYTES) {
                        // Catch up smoothly if audio fell behind during backgrounding/pause
                        offset = alignFrame(len - minBuf.toLong())
                    }
                    if (len > offset) {
                        raf.seek(offset)
                        val available = len - offset
                        val alignedRead = alignFrame(minOf(chunk.size.toLong(), available)).toInt()
                        if (alignedRead > 0) {
                            val read = raf.read(chunk, 0, alignedRead)
                            if (read > 0) {
                                audioTrack.write(chunk, 0, read, AudioTrack.WRITE_BLOCKING)
                                offset += read
                            }
                        } else {
                            delay(POLL_INTERVAL_MS)
                        }
                    } else {
                        delay(POLL_INTERVAL_MS)
                    }
                }
            } catch (e: Exception) {
                onLog("Audio output stopped: ${e.message ?: e::class.java.simpleName}")
            } finally {
                runCatching { raf?.close() }
                runCatching {
                    eq?.enabled = false
                    eq?.release()
                }
                equalizer = null
                runCatching {
                    audioTrack?.stop()
                    audioTrack?.release()
                }
                track = null
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        runCatching {
            equalizer?.enabled = false
            equalizer?.release()
        }
        equalizer = null
        runCatching {
            track?.stop()
            track?.release()
        }
        track = null
    }

    private fun alignFrame(bytes: Long): Long = (bytes / FRAME_BYTES) * FRAME_BYTES

    companion object {
        const val SAMPLE_RATE = 48000
        const val FRAME_BYTES = 4L // 16-bit stereo = 2 bytes * 2 channels
        const val WAV_HEADER_BYTES = 44
        const val MAX_DRIFT_BYTES = 131072L // ~0.68s @ 48kHz stereo
        const val POLL_INTERVAL_MS = 8L
    }
}
