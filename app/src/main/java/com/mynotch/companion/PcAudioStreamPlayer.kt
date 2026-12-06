package com.mynotch.companion

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.io.InputStream
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Low-latency jitter-buffered 24 kHz stereo PCM audio player for PC System Audio -> Phone Headphones.
 */
object PcAudioStreamPlayer {
    private val running = AtomicBoolean(false)
    private val socketRef = AtomicReference<Socket?>(null)
    private val audioTrackRef = AtomicReference<AudioTrack?>(null)
    private var readerThread: Thread? = null
    private var playerThread: Thread? = null
    @Volatile
    private var onStateCb: ((Boolean, String?) -> Unit)? = null

    fun isStreaming(): Boolean = running.get()

    fun start(cfg: PairedPcConfig, onStateChanged: (streaming: Boolean, statusMsg: String?) -> Unit) {
        stop()
        onStateCb = onStateChanged
        running.set(true)
        onStateChanged(true, "Connecting PC audio...")

        val queue = ArrayBlockingQueue<ByteArray>(28)
        val eos = ByteArray(0)

        readerThread = Thread({
            var sock: Socket? = null
            var inp: InputStream? = null
            try {
                val pair = HybridClient.openAudioStream(cfg)
                sock = pair.first
                inp = pair.second
                socketRef.set(sock)
                onStateCb?.invoke(true, "Streaming 24 kHz Stereo · ${cfg.pcName}")

                val frameChunkSize = 960 // 10ms @ 24kHz * 2ch * 2B
                val buf = ByteArray(frameChunkSize * 2)
                while (running.get() && !Thread.currentThread().isInterrupted) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    if (n == 0) continue
                    val slice = buf.copyOf(n)
                    while (!queue.offer(slice)) {
                        // Drop oldest packet if jitter buffer fills to stay low-latency
                        queue.poll()
                    }
                }
            } catch (t: Throwable) {
                if (running.get()) {
                    onStateCb?.invoke(false, "Audio stream ended: ${t.message}")
                }
            } finally {
                runCatching { sock?.close() }
                socketRef.compareAndSet(sock, null)
                queue.offer(eos)
                if (running.compareAndSet(true, false)) {
                    onStateCb?.invoke(false, null)
                }
            }
        }, "NensAudioReader").apply {
            isDaemon = true
            start()
        }

        playerThread = Thread({
            var track: AudioTrack? = null
            try {
                val sampleRate = 24_000
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(3_840)

                val builder = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(minBuf * 2)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                }
                track = builder.build()
                audioTrackRef.set(track)

                // Small ~40ms pre-buffer so initial packets don't underrun
                val priming = ArrayList<ByteArray>(4)
                while (running.get() && priming.size < 4) {
                    val c = queue.poll(350, TimeUnit.MILLISECONDS) ?: continue
                    if (c === eos) break
                    priming.add(c)
                }
                if (!running.get()) return@Thread
                track.play()
                for (c in priming) {
                    if (!running.get()) break
                    track.write(c, 0, c.size)
                }

                while (running.get() && !Thread.currentThread().isInterrupted) {
                    val chunk = queue.poll(250, TimeUnit.MILLISECONDS) ?: continue
                    if (chunk === eos || chunk.isEmpty()) break
                    track.write(chunk, 0, chunk.size)
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { track?.pause() }
                runCatching { track?.flush() }
                runCatching { track?.stop() }
                runCatching { track?.release() }
                audioTrackRef.compareAndSet(track, null)
            }
        }, "NensAudioPlayer").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        val wasRunning = running.getAndSet(false)
        runCatching { socketRef.getAndSet(null)?.close() }
        readerThread?.interrupt()
        playerThread?.interrupt()
        readerThread = null
        playerThread = null
        audioTrackRef.getAndSet(null)?.let { tr ->
            runCatching { tr.pause() }
            runCatching { tr.flush() }
            runCatching { tr.stop() }
            runCatching { tr.release() }
        }
        if (wasRunning) {
            onStateCb?.invoke(false, null)
        }
    }
}
