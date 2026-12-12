package com.mynotch.companion

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.os.SystemClock
import android.view.Surface
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hardware-accelerated zero-copy MediaCodec H.264 decoder rendering Annex-B frames
 * directly to an Android Surface (TextureView) with KEY_LOW_LATENCY enabled on API 30+.
 */
object H264StreamDecoder {
    const val HEADER_LEN = 10
    const val FLAG_KEYFRAME = 0x01
    const val FLAG_CONFIG = 0x02

    private const val MAX_PAYLOAD_BYTES = 4 * 1024 * 1024

    fun decodeStream(
        inp: InputStream,
        surfaceProvider: () -> Surface?,
        stopFlag: AtomicBoolean,
        isStillActive: () -> Boolean,
        onVideoSize: (width: Int, height: Int) -> Unit,
        onStats: (fps: Int) -> Unit,
        onFirstFrame: () -> Unit,
    ) {
        var codec: MediaCodec? = null
        var curW = 0
        var curH = 0
        var cachedConfig: ByteArray? = null
        var firstFrameRendered = false
        var ptsUs = 0L
        val hdr = ByteArray(HEADER_LEN)
        var payloadBuf = ByteArray(131_072)
        val bufInfo = MediaCodec.BufferInfo()

        fun releaseCodec() {
            val c = codec ?: return
            codec = null
            runCatching { c.stop() }
            runCatching { c.release() }
        }

        fun drainOutputs(c: MediaCodec, initialWaitUs: Long) {
            var waitUs = initialWaitUs
            while (!stopFlag.get() && isStillActive()) {
                val outIdx = c.dequeueOutputBuffer(bufInfo, waitUs)
                waitUs = 0L
                when {
                    outIdx >= 0 -> {
                        val render = bufInfo.size > 0 && (bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                        c.releaseOutputBuffer(outIdx, render)
                        if (render && !firstFrameRendered) {
                            firstFrameRendered = true
                            onFirstFrame()
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val fmt = c.outputFormat
                        val ow = fmt.getInteger(MediaFormat.KEY_WIDTH)
                        val oh = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                        if (ow > 0 && oh > 0) {
                            onVideoSize(ow, oh)
                        }
                    }
                    else -> break
                }
            }
        }

        try {
            while (!stopFlag.get() && isStillActive()) {
                if (!readExactOrEof(inp, hdr, HEADER_LEN)) break
                val payloadLen = ((hdr[0].toInt() and 0xFF) shl 24) or
                    ((hdr[1].toInt() and 0xFF) shl 16) or
                    ((hdr[2].toInt() and 0xFF) shl 8) or
                    (hdr[3].toInt() and 0xFF)
                val flags = hdr[4].toInt() and 0xFF
                val w = ((hdr[5].toInt() and 0xFF) shl 8) or (hdr[6].toInt() and 0xFF)
                val h = ((hdr[7].toInt() and 0xFF) shl 8) or (hdr[8].toInt() and 0xFF)
                val fps = hdr[9].toInt() and 0xFF

                if (payloadLen <= 0 || payloadLen > MAX_PAYLOAD_BYTES) {
                    throw IOException("Invalid H.264 packet size: $payloadLen")
                }
                if (w !in 64..3840 || h !in 64..2160) {
                    throw IOException("Invalid H.264 frame dimensions: ${w}x$h")
                }

                if (payloadBuf.size < payloadLen) {
                    payloadBuf = ByteArray(payloadLen)
                }
                if (!readExactOrEof(inp, payloadBuf, payloadLen)) break

                onStats(fps.coerceAtLeast(1))

                val extractedCfg = extractAnnexBConfig(payloadBuf, payloadLen)
                if (extractedCfg != null) {
                    cachedConfig = extractedCfg
                }

                val needConfigure = codec == null || w != curW || h != curH
                if (needConfigure) {
                    val isKey = (flags and FLAG_KEYFRAME) != 0 || containsIdrNal(payloadBuf, payloadLen)
                    if (!isKey && cachedConfig == null) {
                        continue
                    }

                    var surf = surfaceProvider()
                    val waitDeadline = SystemClock.elapsedRealtime() + 2_000L
                    while (surf == null && !stopFlag.get() && isStillActive() && SystemClock.elapsedRealtime() < waitDeadline) {
                        Thread.sleep(20L)
                        surf = surfaceProvider()
                    }
                    val targetSurface = surf ?: throw IOException("Video Surface unavailable")

                    releaseCodec()
                    val dec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                    val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                        }
                        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxOf(w * h, 512 * 1024))
                        cachedConfig?.let { cfgBytes ->
                            setByteBuffer("csd-0", ByteBuffer.wrap(cfgBytes))
                        }
                    }
                    dec.configure(fmt, targetSurface, null, 0)
                    dec.start()
                    codec = dec
                    curW = w
                    curH = h
                    onVideoSize(w, h)
                }

                val activeCodec = codec ?: continue
                var queued = false
                for (attempt in 0..8) {
                    if (stopFlag.get() || !isStillActive()) break
                    val inIdx = activeCodec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val ib = activeCodec.getInputBuffer(inIdx)
                        if (ib != null) {
                            ib.clear()
                            ib.put(payloadBuf, 0, payloadLen)
                            val mcFlags = if ((flags and FLAG_KEYFRAME) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                            activeCodec.queueInputBuffer(inIdx, 0, payloadLen, ptsUs, mcFlags)
                            ptsUs += (1_000_000L / fps.coerceIn(1, 60))
                            queued = true
                        }
                        break
                    } else {
                        drainOutputs(activeCodec, 2_000L)
                    }
                }
                if (queued) {
                    drainOutputs(activeCodec, 2_000L)
                }
            }
        } finally {
            releaseCodec()
        }
    }

    private fun readExactOrEof(inp: InputStream, dst: ByteArray, len: Int): Boolean {
        var off = 0
        while (off < len) {
            val n = inp.read(dst, off, len - off)
            if (n < 0) {
                if (off == 0) return false
                throw EOFException("Truncated H.264 stream packet ($off/$len)")
            }
            if (n == 0) continue
            off += n
        }
        return true
    }

    internal fun extractAnnexBConfig(data: ByteArray, len: Int): ByteArray? {
        val nals = splitAnnexBNals(data, len)
        var total = 0
        val cfgNals = ArrayList<Pair<Int, Int>>(2)
        for ((start, end) in nals) {
            if (start >= end) continue
            val nalType = data[start].toInt() and 0x1F
            if (nalType == 7 || nalType == 8) {
                cfgNals.add(start to end)
                total += 4 + (end - start)
            }
        }
        if (cfgNals.isEmpty()) return null
        val out = ByteArray(total)
        var pos = 0
        for ((start, end) in cfgNals) {
            out[pos++] = 0
            out[pos++] = 0
            out[pos++] = 0
            out[pos++] = 1
            val sz = end - start
            System.arraycopy(data, start, out, pos, sz)
            pos += sz
        }
        return out
    }

    internal fun containsIdrNal(data: ByteArray, len: Int): Boolean {
        for ((start, end) in splitAnnexBNals(data, len)) {
            if (start < end && (data[start].toInt() and 0x1F) == 5) return true
        }
        return false
    }

    private fun splitAnnexBNals(data: ByteArray, len: Int): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>(4)
        var i = 0
        var nalStart = -1
        while (i + 2 < len) {
            val scLen = when {
                i + 3 < len && data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte() -> 4
                data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 1.toByte() -> 3
                else -> 0
            }
            if (scLen > 0) {
                if (nalStart >= 0 && nalStart < i) {
                    out.add(nalStart to i)
                }
                nalStart = i + scLen
                i = nalStart
            } else {
                i++
            }
        }
        if (nalStart >= 0 && nalStart < len) {
            out.add(nalStart to len)
        }
        return out
    }
}
