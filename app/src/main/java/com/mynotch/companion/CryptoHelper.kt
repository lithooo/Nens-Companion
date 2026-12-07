package com.mynotch.companion

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

enum class EncProtocolVersion { V1, V2 }

data class ParsedEncHeaders(
    val version: EncProtocolVersion,
    val nonce: ByteArray,
    val tsSecs: Long?,
)

/**
 * Authenticated AES-256-GCM payload encryption helper matching Windows `phone_drop/crypto.rs`.
 * Key is derived as SHA-256(pair_token UTF-8 bytes), with 12-byte random IV/nonce and 128-bit GCM tag
 * appended to ciphertext (`ciphertext || tag16`).
 *
 * v2 binds `AAD = "<METHOD> <path_only>|<ts_secs>"` + `±30s` timestamp window + bounded nonce replay cache.
 */
object CryptoHelper {
    const val REPLAY_WINDOW_SECS = 30L
    const val STREAM_ENC_HEADER_VALUE = "aes256gcm-chunked"
    private const val CHUNKED_STREAM_MAX_FRAME_BYTES = 512 * 1024
    private const val REPLAY_TTL_MS = 60_000L
    private const val REPLAY_MAX_ENTRIES = 2048

    private val rng = SecureRandom()
    private val replayCache = object : LinkedHashMap<String, Long>(64, 0.75f, false) {}

    fun currentUnixSecs(): Long = System.currentTimeMillis() / 1000L

    fun buildV2Aad(method: String, pathOnly: String, tsSecs: Long): ByteArray =
        "${method.uppercase()} $pathOnly|$tsSecs".toByteArray(Charsets.UTF_8)

    fun deriveKey(token: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(token.trim().toByteArray(Charsets.UTF_8))
    }

    fun generateNonce12(): ByteArray {
        val b = ByteArray(12)
        rng.nextBytes(b)
        return b
    }

    fun encodeNonce(nonce12: ByteArray): String =
        Base64.encodeToString(nonce12, Base64.NO_WRAP)

    fun decodeNonce(b64: String): ByteArray? = runCatching {
        val raw = Base64.decode(b64.trim(), Base64.DEFAULT)
        if (raw.size == 12) raw else null
    }.getOrNull()

    fun encrypt(key32: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> =
        encryptWithAad(key32, plaintext, null)

    fun decrypt(key32: ByteArray, nonce12: ByteArray, ciphertextAndTag: ByteArray): ByteArray =
        decryptWithAad(key32, nonce12, ciphertextAndTag, null)

    fun encryptWithAad(key32: ByteArray, plaintext: ByteArray, aad: ByteArray?): Pair<ByteArray, ByteArray> {
        val nonce = generateNonce12()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(128, nonce))
        if (aad != null && aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        val out = cipher.doFinal(plaintext)
        return nonce to out
    }

    fun decryptWithAad(
        key32: ByteArray,
        nonce12: ByteArray,
        ciphertextAndTag: ByteArray,
        aad: ByteArray?,
    ): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(128, nonce12))
        if (aad != null && aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        return cipher.doFinal(ciphertextAndTag)
    }

    fun headerDeclaresEncV2(headerBlock: String): Boolean {
        for (line in headerBlock.lines()) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val k = line.substring(0, idx).trim()
            val v = line.substring(idx + 1).trim()
            if (k.equals("x-nens-enc", ignoreCase = true) && v.equals("aes256gcm-v2", ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    fun parseEncHeadersFromBlock(headerBlock: String): ParsedEncHeaders? {
        var version: EncProtocolVersion? = null
        var nonce: ByteArray? = null
        var tsSecs: Long? = null
        for (line in headerBlock.lines()) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val k = line.substring(0, idx).trim().lowercase()
            val v = line.substring(idx + 1).trim()
            when (k) {
                "x-nens-enc" -> when {
                    v.equals("aes256gcm-v2", ignoreCase = true) -> version = EncProtocolVersion.V2
                    v.equals("aes256gcm", ignoreCase = true) -> version = EncProtocolVersion.V1
                }
                "x-nens-nonce" -> nonce = decodeNonce(v)
                "x-nens-ts" -> tsSecs = v.toLongOrNull()
            }
        }
        val ver = version ?: return null
        val n = nonce ?: return null
        return when (ver) {
            EncProtocolVersion.V2 -> {
                val ts = tsSecs ?: return null
                ParsedEncHeaders(EncProtocolVersion.V2, n, ts)
            }
            EncProtocolVersion.V1 -> ParsedEncHeaders(EncProtocolVersion.V1, n, tsSecs)
        }
    }

    fun parseNonceFromHeaders(headerBlock: String): ByteArray? =
        parseEncHeadersFromBlock(headerBlock)?.nonce

    fun validateAndRecordV2Replay(
        nonceB64: String,
        tsSecs: Long,
        nowSecs: Long = currentUnixSecs(),
    ): String? {
        if (abs(nowSecs - tsSecs) > REPLAY_WINDOW_SECS) {
            return "timestamp_out_of_window"
        }
        val nowMs = System.currentTimeMillis()
        synchronized(replayCache) {
            val it = replayCache.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (nowMs - entry.value > REPLAY_TTL_MS) {
                    it.remove()
                }
            }
            if (replayCache.containsKey(nonceB64)) {
                return "nonce_replayed"
            }
            while (replayCache.size >= REPLAY_MAX_ENTRIES) {
                val eldestKey = replayCache.keys.firstOrNull() ?: break
                replayCache.remove(eldestKey)
            }
            replayCache[nonceB64] = nowMs
        }
        return null
    }

    fun clearReplayCache() {
        synchronized(replayCache) {
            replayCache.clear()
        }
    }

    fun headerHasChunkedStreamEnc(headerBlock: String): Boolean {
        for (line in headerBlock.lines()) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val k = line.substring(0, idx).trim()
            val v = line.substring(idx + 1).trim()
            if (k.equals("x-nens-stream-enc", ignoreCase = true) &&
                v.equals(STREAM_ENC_HEADER_VALUE, ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    fun writeChunkedFrame(
        os: java.io.OutputStream,
        key32: ByteArray,
        data: ByteArray,
        offset: Int = 0,
        len: Int = data.size,
    ) {
        if (len <= 0) return
        val plain = if (offset == 0 && len == data.size) data else data.copyOfRange(offset, offset + len)
        val (nonce, ct) = encrypt(key32, plain)
        val frameLen = 12 + ct.size
        val hdr = byteArrayOf(
            ((frameLen ushr 24) and 0xFF).toByte(),
            ((frameLen ushr 16) and 0xFF).toByte(),
            ((frameLen ushr 8) and 0xFF).toByte(),
            (frameLen and 0xFF).toByte(),
        )
        os.write(hdr)
        os.write(nonce)
        os.write(ct)
    }

    fun writeChunkedEof(os: java.io.OutputStream) {
        os.write(byteArrayOf(0, 0, 0, 0))
        os.flush()
    }

    fun readChunkedFrame(inp: java.io.InputStream, key32: ByteArray): ByteArray? {
        val lenBuf = ByteArray(4)
        val first = inp.read()
        if (first < 0) return null
        lenBuf[0] = first.toByte()
        var off = 1
        while (off < 4) {
            val n = inp.read(lenBuf, off, 4 - off)
            if (n <= 0) throw java.io.EOFException("Truncated chunked frame length")
            off += n
        }
        val frameLen = ((lenBuf[0].toInt() and 0xFF) shl 24) or
            ((lenBuf[1].toInt() and 0xFF) shl 16) or
            ((lenBuf[2].toInt() and 0xFF) shl 8) or
            (lenBuf[3].toInt() and 0xFF)
        if (frameLen == 0) return null
        if (frameLen < 28 || frameLen > CHUNKED_STREAM_MAX_FRAME_BYTES) {
            throw java.io.IOException("Invalid chunked stream frame length: $frameLen")
        }
        val frame = ByteArray(frameLen)
        off = 0
        while (off < frameLen) {
            val n = inp.read(frame, off, frameLen - off)
            if (n <= 0) throw java.io.EOFException("Truncated chunked stream frame")
            off += n
        }
        val nonce = frame.copyOfRange(0, 12)
        val ctTag = frame.copyOfRange(12, frameLen)
        return decrypt(key32, nonce, ctTag)
    }

    class ChunkedAesGcmInputStream(
        private val inp: java.io.InputStream,
        private val key32: ByteArray,
    ) : java.io.InputStream() {
        private var cur: ByteArray? = null
        private var pos: Int = 0
        private var eof: Boolean = false

        private fun ensureChunk(): Boolean {
            if (eof) return false
            while (cur == null || pos >= cur!!.size) {
                val next = readChunkedFrame(inp, key32)
                if (next == null) {
                    eof = true
                    cur = null
                    return false
                }
                if (next.isNotEmpty()) {
                    cur = next
                    pos = 0
                    return true
                }
            }
            return true
        }

        override fun read(): Int {
            if (!ensureChunk()) return -1
            return cur!![pos++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len <= 0) return 0
            if (!ensureChunk()) return -1
            val buf = cur!!
            val n = minOf(len, buf.size - pos)
            System.arraycopy(buf, pos, b, off, n)
            pos += n
            return n
        }

        override fun close() {
            runCatching { inp.close() }
        }
    }
}
