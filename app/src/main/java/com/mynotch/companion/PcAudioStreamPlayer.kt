package com.mynotch.companion

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.EOFException
import java.io.InputStream
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Low-latency jitter-buffered 48 kHz Stereo IMA-ADPCM (with 24 kHz PCM fallback)
 * audio player for PC System Audio -> Phone Headphones, with AudioManager Focus handling.
 */
object PcAudioStreamPlayer {
    private const val ADPCM_SILENCE_SAMPLES = 960

    private val IMA_INDEX_TABLE = intArrayOf(
        -1, -1, -1, -1, 2, 4, 6, 8,
        -1, -1, -1, -1, 2, 4, 6, 8,
    )

    private val IMA_STEP_TABLE = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60,
        66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371,
        408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878,
        2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845,
        8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086,
        29794, 32767,
    )

    private val running = AtomicBoolean(false)
    private val focusPaused = AtomicBoolean(false)
    private val socketRef = AtomicReference<Socket?>(null)
    private val audioTrackRef = AtomicReference<AudioTrack?>(null)
    private var readerThread: Thread? = null
    private var playerThread: Thread? = null
    private var audioManagerRef: AudioManager? = null
    private var focusRequestRef: AudioFocusRequest? = null

    @Volatile
    private var onStateCb: ((Boolean, String?) -> Unit)? = null

    @Volatile
    private var activePcName: String = "PC"

    @Volatile
    private var activeStreamLabel: String = "Streaming 48 kHz Stereo"

    private val legacyFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        handleAudioFocusChange(change)
    }

    fun isStreaming(): Boolean = running.get()

    fun start(
        ctx: Context,
        cfg: PairedPcConfig,
        onStateChanged: (streaming: Boolean, statusMsg: String?) -> Unit,
    ) {
        stop()
        val appCtx = ctx.applicationContext
        val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManagerRef = am
        activePcName = cfg.pcName
        onStateCb = onStateChanged
        focusPaused.set(false)
        running.set(true)
        onStateChanged(true, "Connecting PC audio...")

        val focusGranted = requestAudioFocus(am)
        if (!focusGranted) {
            focusPaused.set(true)
            onStateChanged(true, "Waiting for audio focus · ${cfg.pcName}")
        }

        val queue = ArrayBlockingQueue<ByteArray>(24)
        val eos = ByteArray(0)
        val sampleRateReady = AtomicReference<Int?>(null)
        val sampleRateLock = Object()

        readerThread = Thread({
            var sock: Socket? = null
            var inp: InputStream? = null
            try {
                val handle = HybridClient.openAudioStream(cfg)
                sock = handle.socket
                inp = handle.input
                socketRef.set(sock)
                val targetHz = if (handle.isAdpcm48) 48_000 else 24_000
                activeStreamLabel = if (handle.isAdpcm48) {
                    "Streaming 48 kHz ADPCM Stereo"
                } else {
                    "Streaming 24 kHz PCM Stereo"
                }
                synchronized(sampleRateLock) {
                    sampleRateReady.set(targetHz)
                    sampleRateLock.notifyAll()
                }
                if (!focusPaused.get()) {
                    onStateCb?.invoke(true, "$activeStreamLabel · ${cfg.pcName}")
                }

                if (handle.isAdpcm48) {
                    val hdr = ByteArray(10)
                    var bodyBuf = ByteArray(ADPCM_SILENCE_SAMPLES)
                    while (running.get() && !Thread.currentThread().isInterrupted) {
                        if (!readExact(inp, hdr, 10)) break
                        if (hdr[0] != 'N'.code.toByte() || hdr[1] != 'A'.code.toByte()) {
                            // Resync on "NA" frame magic if stream ever starts mid-frame
                            continue
                        }
                        val samplesPerCh = (hdr[2].toInt() and 0xFF) or ((hdr[3].toInt() and 0xFF) shl 8)
                        val pcmBytes = if (samplesPerCh == 0) {
                            ByteArray(ADPCM_SILENCE_SAMPLES * 4)
                        } else {
                            val bodyLen = (samplesPerCh - 1).coerceAtLeast(0)
                            if (bodyLen > bodyBuf.size) {
                                bodyBuf = ByteArray(bodyLen)
                            }
                            if (bodyLen > 0 && !readExact(inp, bodyBuf, bodyLen)) break
                            decodeAdpcm48Frame(hdr, bodyBuf, samplesPerCh)
                        }
                        if (focusPaused.get()) continue
                        while (!queue.offer(pcmBytes)) {
                            queue.poll()
                        }
                    }
                } else {
                    val frameChunkSize = 960 // 10ms @ 24kHz * 2ch * 2B
                    val buf = ByteArray(frameChunkSize * 2)
                    while (running.get() && !Thread.currentThread().isInterrupted) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        if (n == 0 || focusPaused.get()) continue
                        val slice = buf.copyOf(n)
                        while (!queue.offer(slice)) {
                            queue.poll()
                        }
                    }
                }
            } catch (t: Throwable) {
                if (running.get()) {
                    onStateCb?.invoke(false, "Audio stream ended: ${t.message}")
                }
            } finally {
                synchronized(sampleRateLock) {
                    if (sampleRateReady.get() == null) {
                        sampleRateReady.set(48_000)
                        sampleRateLock.notifyAll()
                    }
                }
                runCatching { sock?.close() }
                socketRef.compareAndSet(sock, null)
                queue.offer(eos)
                if (running.compareAndSet(true, false)) {
                    abandonAudioFocus()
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
                val sampleRate: Int = synchronized(sampleRateLock) {
                    while (running.get() && sampleRateReady.get() == null) {
                        sampleRateLock.wait(250)
                    }
                    sampleRateReady.get() ?: 48_000
                }
                if (!running.get()) return@Thread

                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(if (sampleRate >= 48_000) 7_680 else 3_840)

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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                }
                track = builder.build()
                audioTrackRef.set(track)

                // ~60ms pre-buffer so initial packets don't underrun on Wi-Fi/4G jitter
                val priming = ArrayList<ByteArray>(3)
                while (running.get() && priming.size < 3) {
                    val c = queue.poll(350, TimeUnit.MILLISECONDS) ?: continue
                    if (c === eos) break
                    priming.add(c)
                }
                if (!running.get()) return@Thread
                if (!focusPaused.get()) {
                    track.play()
                }
                for (c in priming) {
                    if (!running.get()) break
                    if (!focusPaused.get()) {
                        track.write(c, 0, c.size)
                    }
                }

                while (running.get() && !Thread.currentThread().isInterrupted) {
                    val chunk = queue.poll(250, TimeUnit.MILLISECONDS) ?: continue
                    if (chunk === eos || chunk.isEmpty()) break
                    if (!focusPaused.get()) {
                        track.write(chunk, 0, chunk.size)
                    }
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
        focusPaused.set(false)
        abandonAudioFocus()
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

    private fun requestAudioFocus(am: AudioManager?): Boolean {
        if (am == null) return true
        val res = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(true)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(legacyFocusListener, Handler(Looper.getMainLooper()))
                .build()
            focusRequestRef = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                legacyFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            )
        }
        return res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        val am = audioManagerRef ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequestRef?.let { req ->
                runCatching { am.abandonAudioFocusRequest(req) }
            }
            focusRequestRef = null
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.abandonAudioFocus(legacyFocusListener) }
        }
    }

    private fun handleAudioFocusChange(change: Int) {
        if (!running.get()) return
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                onStateCb?.invoke(false, "Paused (audio focus lost)")
                stop()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                focusPaused.set(true)
                runCatching {
                    audioTrackRef.get()?.apply {
                        pause()
                        flush()
                    }
                }
                onStateCb?.invoke(true, "Paused (call/focus) · $activePcName")
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                runCatching { audioTrackRef.get()?.setVolume(0.22f) }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                val wasPaused = focusPaused.getAndSet(false)
                runCatching {
                    audioTrackRef.get()?.let { tr ->
                        tr.setVolume(1.0f)
                        if (wasPaused || tr.playState != AudioTrack.PLAYSTATE_PLAYING) {
                            tr.play()
                        }
                    }
                }
                if (wasPaused) {
                    onStateCb?.invoke(true, "$activeStreamLabel · $activePcName")
                }
            }
        }
    }

    private fun readExact(inp: InputStream, dst: ByteArray, len: Int): Boolean {
        var off = 0
        while (off < len) {
            val n = try {
                inp.read(dst, off, len - off)
            } catch (_: EOFException) {
                return false
            }
            if (n < 0) return false
            off += n
        }
        return true
    }

    private fun decodeAdpcm48Frame(hdr: ByteArray, body: ByteArray, samplesPerCh: Int): ByteArray {
        val out = ByteArray(samplesPerCh * 4)
        var predL = ((hdr[4].toInt() and 0xFF) or (hdr[5].toInt() shl 8))
        var idxL = (hdr[6].toInt() and 0xFF).coerceIn(0, 88)
        var predR = ((hdr[7].toInt() and 0xFF) or (hdr[8].toInt() shl 8))
        var idxR = (hdr[9].toInt() and 0xFF).coerceIn(0, 88)

        out[0] = (predL and 0xFF).toByte()
        out[1] = ((predL shr 8) and 0xFF).toByte()
        out[2] = (predR and 0xFF).toByte()
        out[3] = ((predR shr 8) and 0xFF).toByte()

        var outPos = 4
        val bodyCount = (samplesPerCh - 1).coerceAtLeast(0)
        for (i in 0 until bodyCount) {
            val packed = body[i].toInt() and 0xFF

            val nibL = packed and 0x0F
            val stepL = IMA_STEP_TABLE[idxL]
            var diffL = stepL shr 3
            if ((nibL and 4) != 0) diffL += stepL
            if ((nibL and 2) != 0) diffL += stepL shr 1
            if ((nibL and 1) != 0) diffL += stepL shr 2
            predL = if ((nibL and 8) != 0) predL - diffL else predL + diffL
            if (predL > 32767) predL = 32767 else if (predL < -32768) predL = -32768
            idxL = (idxL + IMA_INDEX_TABLE[nibL]).coerceIn(0, 88)

            val nibR = (packed shr 4) and 0x0F
            val stepR = IMA_STEP_TABLE[idxR]
            var diffR = stepR shr 3
            if ((nibR and 4) != 0) diffR += stepR
            if ((nibR and 2) != 0) diffR += stepR shr 1
            if ((nibR and 1) != 0) diffR += stepR shr 2
            predR = if ((nibR and 8) != 0) predR - diffR else predR + diffR
            if (predR > 32767) predR = 32767 else if (predR < -32768) predR = -32768
            idxR = (idxR + IMA_INDEX_TABLE[nibR]).coerceIn(0, 88)

            out[outPos++] = (predL and 0xFF).toByte()
            out[outPos++] = ((predL shr 8) and 0xFF).toByte()
            out[outPos++] = (predR and 0xFF).toByte()
            out[outPos++] = ((predR shr 8) and 0xFF).toByte()
        }
        return out
    }
}
