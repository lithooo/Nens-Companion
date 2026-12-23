package com.mynotch.companion

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Lightweight RFC 6455 WebSocket client matching Nens PC server v1.7.0 (`GET /ws` / `/remote/ws`):
 * - Sends Ping keepalive every 20s if idle, replies instantly to PC 18s Ping frames with Pong.
 * - Drops dead silent sockets after 48s without RX (matching PC 50s timeout).
 * - Bounded exponential backoff (1s -> 2s -> 4s -> 8s -> 15s) with instant `forceReconnectNow()`.
 */
class NensWebSocketClient(
    private val openEndpoint: (PairedPcConfig) -> Pair<Socket, HybridEndpoint>,
    private val onEvent: (type: String, payload: JSONObject) -> Unit,
    private val onConnectionStateChanged: (connected: Boolean, routeLabel: String) -> Unit = { _, _ -> },
) {
    companion object {
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val CLIENT_PING_INTERVAL_MS = 20_000L
        private const val IDLE_DEAD_TIMEOUT_MS = 48_000L
        private const val READ_POLL_TIMEOUT_MS = 2_000
        private val BACKOFF_MS = longArrayOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L)

        fun computeExpectedAcceptKey(secKey: String): String {
            val md = MessageDigest.getInstance("SHA-1")
            val digest = md.digest((secKey.trim() + WS_GUID).toByteArray(Charsets.US_ASCII))
            return Base64.getEncoder().encodeToString(digest)
        }
    }

    private val running = AtomicBoolean(false)
    private val activeSocket = AtomicReference<Socket?>(null)
    private val sleepLock = Object()
    private val rng = SecureRandom()
    @Volatile
    private var workerThread: Thread? = null
    @Volatile
    private var forceResetBackoff = false

    fun start(cfgProvider: () -> PairedPcConfig?) {
        if (!running.compareAndSet(false, true)) return
        workerThread = Thread({
            runLoop(cfgProvider)
        }, "NensWebSocket").apply {
            isDaemon = true
            start()
        }
    }

    fun forceReconnectNow() {
        forceResetBackoff = true
        runCatching { activeSocket.getAndSet(null)?.close() }
        synchronized(sleepLock) {
            sleepLock.notifyAll()
        }
    }

    fun stop() {
        running.set(false)
        runCatching { activeSocket.getAndSet(null)?.close() }
        synchronized(sleepLock) {
            sleepLock.notifyAll()
        }
        workerThread?.interrupt()
        workerThread = null
    }

    private fun runLoop(cfgProvider: () -> PairedPcConfig?) {
        var backoffIdx = 0
        while (running.get()) {
            val cfg = cfgProvider()
            if (cfg == null) {
                onConnectionStateChanged(false, "Unpaired")
                sleepInterruptibly(3_000L)
                continue
            }
            if (forceResetBackoff) {
                forceResetBackoff = false
                backoffIdx = 0
            }
            var sock: Socket? = null
            var connectedHere = false
            try {
                val (s, ep) = openEndpoint(cfg)
                sock = s
                activeSocket.set(s)
                s.soTimeout = 6_000
                val os = s.getOutputStream()
                val inp = s.getInputStream()

                val keyBytes = ByteArray(16)
                rng.nextBytes(keyBytes)
                val secKey = Base64.getEncoder().encodeToString(keyBytes)
                val encTok = URLEncoder.encode(cfg.token, "UTF-8")

                val req = buildString {
                    append("GET /ws?token=$encTok HTTP/1.1\r\n")
                    append("Host: ${ep.hostHeader()}\r\n")
                    append("Authorization: Bearer ${cfg.token}\r\n")
                    append("Upgrade: websocket\r\n")
                    append("Connection: Upgrade\r\n")
                    append("Sec-WebSocket-Key: $secKey\r\n")
                    append("Sec-WebSocket-Version: 13\r\n\r\n")
                }.toByteArray(Charsets.US_ASCII)
                os.write(req)
                os.flush()

                val hdr = readHttpHeaders(inp) ?: throw IOException("Empty WebSocket handshake response")
                val statusLine = hdr.lineSequence().firstOrNull().orEmpty()
                if (!statusLine.contains(" 101 ")) {
                    throw IOException("WebSocket upgrade rejected: $statusLine")
                }
                val acceptHeader = hdr.lineSequence()
                    .firstOrNull { it.startsWith("sec-websocket-accept:", ignoreCase = true) }
                    ?.substringAfter(':')
                    ?.trim()
                    .orEmpty()
                val expected = computeExpectedAcceptKey(secKey)
                if (!acceptHeader.equals(expected, ignoreCase = false)) {
                    throw IOException("Invalid Sec-WebSocket-Accept header")
                }

                connectedHere = true
                backoffIdx = 0
                onConnectionStateChanged(true, ep.routeLabel)
                s.soTimeout = READ_POLL_TIMEOUT_MS

                pumpFrames(inp, os)
            } catch (_: Throwable) {
                // Reconnect via bounded exponential backoff below
            } finally {
                activeSocket.compareAndSet(sock, null)
                runCatching { sock?.close() }
                if (connectedHere) {
                    onConnectionStateChanged(false, "Reconnecting...")
                }
            }
            if (!running.get()) break
            if (forceResetBackoff) {
                forceResetBackoff = false
                backoffIdx = 0
                continue
            }
            val delay = BACKOFF_MS[backoffIdx.coerceAtMost(BACKOFF_MS.lastIndex)]
            backoffIdx = (backoffIdx + 1).coerceAtMost(BACKOFF_MS.lastIndex)
            sleepInterruptibly(delay)
        }
    }

    private fun pumpFrames(inp: InputStream, os: OutputStream) {
        var lastRxMs = System.currentTimeMillis()
        var lastPingSentMs = System.currentTimeMillis()
        val writeLock = Any()

        fun sendMasked(opcode: Int, payload: ByteArray) {
            synchronized(writeLock) {
                writeMaskedFrame(os, opcode, payload, rng)
            }
        }

        while (running.get()) {
            val now = System.currentTimeMillis()
            if (now - lastRxMs >= IDLE_DEAD_TIMEOUT_MS) {
                throw IOException("WebSocket idle timeout (no ping/pong in ${IDLE_DEAD_TIMEOUT_MS}ms)")
            }
            if (now - lastPingSentMs >= CLIENT_PING_INTERVAL_MS) {
                sendMasked(0x9, "nens".toByteArray(Charsets.US_ASCII))
                lastPingSentMs = now
            }

            val firstByte = try {
                inp.read()
            } catch (_: SocketTimeoutException) {
                continue
            }
            if (firstByte < 0) throw EOFException("WebSocket peer closed")
            lastRxMs = System.currentTimeMillis()

            val opcode = firstByte and 0x0F
            val b2 = inp.read()
            if (b2 < 0) throw EOFException("Truncated WebSocket frame header")
            val masked = (b2 and 0x80) != 0
            var payloadLen = (b2 and 0x7F).toLong()
            if (payloadLen == 126L) {
                val ext = readExact(inp, 2)
                payloadLen = (((ext[0].toInt() and 0xFF) shl 8) or (ext[1].toInt() and 0xFF)).toLong()
            } else if (payloadLen == 127L) {
                val ext = readExact(inp, 8)
                payloadLen = 0L
                for (i in 0 until 8) {
                    payloadLen = (payloadLen shl 8) or (ext[i].toLong() and 0xFFL)
                }
            }
            if (payloadLen < 0L || payloadLen > 1_048_576L) {
                throw IOException("WebSocket payload too large: $payloadLen")
            }
            val mask = if (masked) readExact(inp, 4) else null
            val payload = if (payloadLen > 0L) readExact(inp, payloadLen.toInt()) else ByteArray(0)
            if (mask != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
                }
            }

            when (opcode) {
                0x1 -> {
                    val txt = String(payload, Charsets.UTF_8).trim()
                    if (txt == "ping") {
                        sendMasked(0x1, """{"type":"pong"}""".toByteArray(Charsets.UTF_8))
                    } else if (txt.startsWith("{")) {
                        val obj = runCatching { JSONObject(txt) }.getOrNull() ?: continue
                        val type = obj.optString("type", "")
                        if (type == "ping") {
                            sendMasked(0x1, """{"type":"pong"}""".toByteArray(Charsets.UTF_8))
                        } else if (type.isNotEmpty() && type != "pong") {
                            val eventPayload = obj.optJSONObject("payload") ?: JSONObject()
                            onEvent(type, eventPayload)
                        }
                    }
                }
                0x8 -> {
                    runCatching { sendMasked(0x8, ByteArray(0)) }
                    return
                }
                0x9 -> {
                    sendMasked(0xA, payload)
                }
                0xA -> {
                    // Pong received; lastRxMs already updated
                }
                else -> {}
            }
        }
    }

    private fun writeMaskedFrame(os: OutputStream, opcode: Int, payload: ByteArray, rng: SecureRandom) {
        val header = ByteArrayOutputStream(14)
        header.write(0x80 or (opcode and 0x0F))
        val len = payload.size
        when {
            len <= 125 -> header.write(0x80 or len)
            len <= 65_535 -> {
                header.write(0x80 or 126)
                header.write((len ushr 8) and 0xFF)
                header.write(len and 0xFF)
            }
            else -> {
                header.write(0x80 or 127)
                val l = len.toLong()
                for (shift in 56 downTo 0 step 8) {
                    header.write(((l ushr shift) and 0xFFL).toInt())
                }
            }
        }
        val mask = ByteArray(4)
        rng.nextBytes(mask)
        header.write(mask)
        val maskedPayload = ByteArray(len)
        for (i in 0 until len) {
            maskedPayload[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
        }
        os.write(header.toByteArray())
        if (maskedPayload.isNotEmpty()) os.write(maskedPayload)
        os.flush()
    }

    private fun readHttpHeaders(inp: InputStream): String? {
        val buf = ByteArrayOutputStream(256)
        var state = 0
        while (buf.size() < 16_384) {
            val b = inp.read()
            if (b < 0) return null
            buf.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) return buf.toString(Charsets.UTF_8.name()) else 0
                else -> 0
            }
        }
        return null
    }

    private fun readExact(inp: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var off = 0
        while (off < count) {
            val n = inp.read(out, off, count - off)
            if (n < 0) throw EOFException("Unexpected EOF in WebSocket frame ($off/$count)")
            off += n
        }
        return out
    }

    private fun sleepInterruptibly(ms: Long) {
        if (!running.get()) return
        synchronized(sleepLock) {
            runCatching { sleepLock.wait(ms) }
        }
    }
}
