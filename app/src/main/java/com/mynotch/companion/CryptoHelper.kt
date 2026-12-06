package com.mynotch.companion

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated AES-256-GCM payload encryption helper matching Windows `phone_drop/crypto.rs`.
 * Key is derived as SHA-256(pair_token UTF-8 bytes), with 12-byte random IV/nonce and 128-bit GCM tag
 * appended to ciphertext (`ciphertext || tag16`).
 */
object CryptoHelper {
    private val rng = SecureRandom()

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

    fun encrypt(key32: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        val nonce = generateNonce12()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(128, nonce))
        val out = cipher.doFinal(plaintext)
        return nonce to out
    }

    fun decrypt(key32: ByteArray, nonce12: ByteArray, ciphertextAndTag: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(128, nonce12))
        return cipher.doFinal(ciphertextAndTag)
    }

    fun parseNonceFromHeaders(headerBlock: String): ByteArray? {
        var isGcm = false
        var nonce: ByteArray? = null
        for (line in headerBlock.lines()) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val k = line.substring(0, idx).trim().lowercase()
            val v = line.substring(idx + 1).trim()
            if (k == "x-nens-enc" && v.equals("aes256gcm", ignoreCase = true)) {
                isGcm = true
            } else if (k == "x-nens-nonce") {
                nonce = decodeNonce(v)
            }
        }
        return if (isGcm) nonce else null
    }
}
