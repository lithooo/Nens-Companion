package com.mynotch.companion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import android.view.Surface
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class HybridEndpoint(
    val host: String,
    val port: Int,
    val routeLabel: String,
    val isHttps: Boolean = false,
) {
    fun hostHeader(): String = if (isHttps && port == 443) host else "$host:$port"
}

data class AudioStreamHandle(
    val socket: Socket,
    val input: InputStream,
    val isAdpcm48: Boolean,
)

data class MediaSessionItem(
    val sessionId: String,
    val appLabel: String,
    val title: String,
    val artist: String,
    val album: String,
    val isPlaying: Boolean,
    val isActive: Boolean,
)

data class DiscoveredPc(
    val pcName: String,
    val lanIp: String,
    val tailscaleIp: String,
    val port: Int,
    val tunnelUrl: String,
    val pcMac: String = "",
)

data class RemotePcStatus(
    val pcName: String,
    val trackTitle: String,
    val trackArtist: String,
    val isPlaying: Boolean,
    val hasMedia: Boolean,
    val volumePct: Int,
    val muted: Boolean,
    val routeLabel: String,
    val ambientRgb: IntArray = intArrayOf(56, 189, 248),
    val sessions: List<MediaSessionItem> = emptyList(),
    val tunnelUrl: String = "",
    val latencyMs: Long = 0L,
    val batteryPct: Int = 100,
    val batteryCharging: Boolean = false,
    val hasBattery: Boolean = false,
    val focusDnd: Boolean = false,
    val brightnessPct: Int? = null,
    val pcMac: String = "",
    val focus: RemoteFocusStatus? = null,
    val shutdownTargetEpochMs: Long? = null,
    val serverVersion: String = "",
    val batteryHealth: RemoteBatteryHealth? = null,
    val focusGuard: RemoteFocusGuard? = null,
    val recorder: RemoteRecorderStatus? = null,
    val liveTicker: RemoteLiveTicker? = null,
    val clipboardLatest: RemoteClipboardLatest? = null,
)

data class RemoteNoteItem(
    val id: String,
    val text: String,
    val checked: Boolean,
    val updatedAtMs: Long,
    val deleted: Boolean = false,
)

data class RemoteNotesSnapshot(
    val quickNote: String = "",
    val quickNoteUpdatedAtMs: Long = 0L,
    val items: List<RemoteNoteItem> = emptyList(),
    val deletedIds: List<String> = emptyList(),
    val updatedAtMs: Long = 0L,
)

data class SystemStatsSnapshot(
    val cpuPct: Float = 0f,
    val gpuPct: Float = 0f,
    val ramUsedGb: Float = 0f,
    val ramTotalGb: Float = 0f,
    val ramPct: Float = 0f,
    val cpuTempC: Float? = null,
    val gpuTempC: Float? = null,
    val sampledAtMs: Long = 0L,
)

data class PcFileEntry(
    val name: String,
    val relPath: String,
    val size: Long,
    val modifiedSec: Long,
    val isDir: Boolean,
    val ext: String,
)

data class RemoteActionResult(
    val route: String,
    val volumePct: Int? = null,
    val muted: Boolean? = null,
    val brightnessPct: Int? = null,
)

data class MonitorInfo(
    val index: Int,
    val name: String,
    val width: Int,
    val height: Int,
    val primary: Boolean,
)

data class ScreenHealthInfo(
    val ok: Boolean,
    val backend: String,
    val monitors: Int,
    val activeStreams: Int,
    val h264Supported: Boolean = false,
)

data class AppAudioSessionItem(
    val pid: Int,
    val processName: String,
    val displayName: String,
    val volumePct: Int,
    val muted: Boolean,
    val peakLevel: Float = 0f,
)

data class AudioOutputDeviceItem(
    val id: String,
    val name: String,
    val isDefault: Boolean,
)

data class RemoteClipboardItem(
    val id: Long,
    val kind: String,
    val preview: String,
    val text: String,
    val pinned: Boolean,
    val timestampSecs: Long,
)

data class FocusSoundChannel(
    val id: String,
    val label: String,
    val active: Boolean,
    val volumePct: Int,
)

data class FocusMixPreset(
    val name: String,
)

data class RemoteFocusStatus(
    val playing: Boolean,
    val masterVolumePct: Int,
    val deepFocus: Boolean,
    val timerRunning: Boolean,
    val isBreak: Boolean,
    val remainingSecs: Int,
    val totalSecs: Int,
    val channels: List<FocusSoundChannel>,
    val mixes: List<FocusMixPreset>,
    val paused: Boolean = false,
    val mode: String = "pomodoro",
    val preset: String = "",
    val presetLabel: String = "",
    val updatedAtMs: Long = 0L,
)

data class ChunkResumeState(
    val uploadId: String,
    val completedChunks: MutableSet<Int> = Collections.synchronizedSet(HashSet()),
    val confirmedChunkBytes: ConcurrentHashMap<Int, Long> = ConcurrentHashMap(),
    @Volatile var fullSha256: String? = null,
) {
    fun totalConfirmedBytes(): Long {
        var sum = 0L
        for (v in confirmedChunkBytes.values) sum += v
        return sum
    }
}

private class ChunkedUploadUnsupportedException(val firstChunkCopy: ByteArray?) :
    IOException("Server does not support /upload/chunk")

/**
 * Unwraps HTTP/1.1 `Transfer-Encoding: chunked` framing on the fly without buffering whole payloads,
 * so proxies like Cloudflare Tunnel never leak ASCII hex chunk lengths into binary or `aes256gcm-chunked` streams.
 */
class HttpChunkedInputStream(
    private val inp: InputStream,
) : InputStream() {
    private var chunkRem: Long = 0L
    private var eof: Boolean = false
    private var needCrlfAfterChunk: Boolean = false

    private fun readAsciiLine(): String? {
        val sb = StringBuilder(32)
        while (sb.length < 4096) {
            val b = inp.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun advanceChunk(): Boolean {
        if (eof) return false
        if (chunkRem > 0L) return true
        if (needCrlfAfterChunk) {
            val first = inp.read()
            if (first == '\r'.code) {
                val second = inp.read()
                if (second >= 0 && second != '\n'.code) {
                    throw IOException("Malformed HTTP chunk terminator ($second)")
                }
            } else if (first >= 0 && first != '\n'.code) {
                throw IOException("Expected CRLF after HTTP chunk, got $first")
            }
            needCrlfAfterChunk = false
        }
        val line = readAsciiLine() ?: run {
            eof = true
            return false
        }
        val hexPart = line.substringBefore(';').trim()
        val sz = hexPart.toLongOrNull(16)
            ?: throw IOException("Invalid HTTP chunk size header: '$hexPart'")
        if (sz == 0L) {
            while (true) {
                val trailer = readAsciiLine() ?: break
                if (trailer.isEmpty()) break
            }
            eof = true
            return false
        }
        chunkRem = sz
        needCrlfAfterChunk = true
        return true
    }

    override fun read(): Int {
        if (!advanceChunk()) return -1
        val b = inp.read()
        if (b < 0) throw EOFException("Unexpected EOF inside HTTP chunk")
        chunkRem--
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len <= 0) return 0
        if (!advanceChunk()) return -1
        val want = minOf(len.toLong(), chunkRem).toInt()
        val n = inp.read(b, off, want)
        if (n <= 0) throw EOFException("Unexpected EOF inside HTTP chunk")
        chunkRem -= n.toLong()
        return n
    }

    override fun close() {
        runCatching { inp.close() }
    }
}

object HybridClient {
    const val CHUNKED_UPLOAD_SIZE_BYTES = 4 * 1024 * 1024
    const val CHUNKED_UPLOAD_THRESHOLD_BYTES = 4L * 1024L * 1024L

    private const val LAN_CONNECT_TIMEOUT_MS = 900
    private const val LAN_DISCOVER_CONNECT_TIMEOUT_MS = 900
    private const val TAILSCALE_PROBE_TIMEOUT_MS = 1_500
    private const val CLOUDFLARE_PROBE_TIMEOUT_MS = 2_500

    private val activeStreamLock = Any()
    private val activeStreamGen = AtomicLong(0L)
    private val activeStreamSocket = AtomicReference<Socket?>(null)

    fun stopActiveScreenStream() {
        activeStreamGen.incrementAndGet()
        runCatching { activeStreamSocket.getAndSet(null)?.close() }
    }

    fun shortRouteTag(routeLabel: String): String = when {
        routeLabel.contains("Wi-Fi", ignoreCase = true) || routeLabel.equals("LAN", ignoreCase = true) -> "LAN"
        routeLabel.contains("Tailscale", ignoreCase = true) || routeLabel.equals("TS", ignoreCase = true) -> "TS"
        routeLabel.contains("Cloudflare", ignoreCase = true) || routeLabel.equals("CF", ignoreCase = true) -> "CF"
        else -> routeLabel.ifBlank { "NET" }
    }

    @Volatile
    var strictEncryptionEnabled: Boolean = false

    @Volatile
    var lastResponseUsedV2: Boolean = false

    @Volatile
    var peerStreamEncSupported: Boolean = false

    @Volatile
    var lastRouteDiagnostic: String = ""

    @Volatile
    var lastConnectedRoute: String = ""

    @Volatile
    var preferredRoute: ConnectionRoutePref = ConnectionRoutePref.AUTO

    @Volatile
    private var cachedAppCtx: Context? = null

    private val lastGoodRoute = AtomicReference<Pair<String, Long>?>(null)

    fun warmContext(ctx: Context) {
        cachedAppCtx = ctx.applicationContext
    }

    fun clearRouteCache() {
        lastGoodRoute.set(null)
        lastConnectedRoute = ""
    }

    /** Opens a TCP/TLS socket to the best healthy PC endpoint for RFC 6455 WebSocket upgrade. */
    fun openWebSocketEndpoint(ctx: Context?, cfg: PairedPcConfig): Pair<Socket, HybridEndpoint> {
        val (sock, ep) = connectToPc(cfg, ctx)
        sock.soTimeout = 5_000
        return sock to ep
    }

    /** Lightweight unauthenticated `GET /health` probe (exempt from strict encryption 426). */
    fun probeEndpointHealth(
        host: String,
        port: Int,
        isHttps: Boolean,
        route: TransportRoute,
        timeoutMs: Int,
    ): HealthProbeResponse? {
        if (host.isBlank()) return null
        val t0 = SystemClock.elapsedRealtime()
        var s: Socket? = null
        return try {
            s = if (isHttps) {
                openTlsSocket(host, port, timeoutMs).apply { soTimeout = timeoutMs }
            } else {
                Socket().apply {
                    connect(InetSocketAddress(host, port), timeoutMs)
                    tcpNoDelay = true
                    soTimeout = timeoutMs
                }
            }
            val hostHdr = if (isHttps && port == 443) host else "$host:$port"
            val req = buildString {
                append("GET /health HTTP/1.1\r\n")
                append("Host: $hostHdr\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.US_ASCII)
            val os = s.getOutputStream()
            os.write(req)
            os.flush()
            val inp = s.getInputStream().buffered(4_096)
            val hdr = readHeaderBlock(inp) ?: return null
            val status = parseHttpStatusCode(hdr)
            if (status != 200) return null
            val bodyBytes = readHttpResponseBodyBytes(inp, hdr)
            val bodyStr = bodyBytes.toString(Charsets.UTF_8)
            val dt = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
            MultiTransportEngine.parseHealthOrPingJson(bodyStr, route, dt)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { s?.close() }
        }
    }

    /**
     * Fast parallel `/health` probe across Local LAN, Tailscale, and Cloudflare Tunnel.
     * Merges any refreshed PC endpoint metadata (`lan_ip`, `tailscale_ip`, `tunnel_url`, `port`)
     * into `Prefs` and selects the highest-priority healthy route (`LAN -> Tailscale -> Cloudflare`).
     */
    fun fastParallelHealthProbe(
        ctx: Context?,
        cfg: PairedPcConfig,
    ): Pair<HealthProbeResponse?, List<HealthProbeResponse>> {
        if (ctx != null) cachedAppCtx = ctx.applicationContext
        val effectiveCtx = ctx ?: cachedAppCtx
        val cellularOnly = NetworkHelper.isCellularOnly(effectiveCtx)
        val localIps = NetworkHelper.detectLocalIps()
        val routePref = effectiveCtx?.let { Prefs.getPreferredRoute(it) } ?: preferredRoute
        val tunnelHost = extractTunnelHost(cfg.pcTunnelUrl)

        val results = Collections.synchronizedList(mutableListOf<HealthProbeResponse>())
        val latch = java.util.concurrent.CountDownLatch(3)

        Thread({
            try {
                if (!cellularOnly) {
                    var lanCandidate = cfg.pcLanIp.trim()
                    if (lanCandidate.isNotEmpty()) {
                        val hit = probeEndpointHealth(lanCandidate, cfg.pcPort, false, TransportRoute.LAN, 1_500)
                        if (hit != null) {
                            results.add(hit)
                            return@Thread
                        }
                    }
                    if (localIps.lanIp.isNotBlank()) {
                        val found = discoverPcOnLan(cfg.pcPort, 450)
                        if (found != null && found.lanIp.isNotBlank() && found.lanIp != lanCandidate) {
                            lanCandidate = found.lanIp
                            val hit = probeEndpointHealth(lanCandidate, found.port, false, TransportRoute.LAN, 1_500)
                            if (hit != null) {
                                results.add(hit)
                            }
                        }
                    }
                }
            } finally {
                latch.countDown()
            }
        }, "NensHealthLan").start()

        Thread({
            try {
                val tsIp = cfg.pcTailscaleIp.trim()
                if (tsIp.isNotEmpty()) {
                    probeEndpointHealth(tsIp, cfg.pcPort, false, TransportRoute.TAILSCALE, 1_800)?.let {
                        results.add(it)
                    }
                }
            } finally {
                latch.countDown()
            }
        }, "NensHealthTs").start()

        Thread({
            try {
                if (tunnelHost != null) {
                    probeEndpointHealth(tunnelHost, 443, true, TransportRoute.CLOUDFLARE, 2_200)?.let {
                        results.add(it)
                    }
                }
            } finally {
                latch.countDown()
            }
        }, "NensHealthCf").start()

        runCatching { latch.await(2_300L, java.util.concurrent.TimeUnit.MILLISECONDS) }
        val snapshot = synchronized(results) { results.toList() }

        if (effectiveCtx != null) {
            for (p in snapshot) {
                Prefs.updatePcNetworkMetadata(
                    effectiveCtx,
                    pcName = "",
                    lanIp = p.lanIp,
                    tailscaleIp = p.tailscaleIp,
                    tunnelUrl = p.tunnelUrl,
                    port = p.port,
                    pcMac = "",
                )
            }
        }
        val winner = MultiTransportEngine.selectBestRoute(routePref, snapshot)
        if (winner != null) {
            recordRouteSuccess(effectiveCtx, winner.route.routeLabel, winner.latencyMs)
        }
        return winner to snapshot
    }

    private fun extractTunnelHost(tunnelUrl: String): String? {
        val raw = tunnelUrl.trim().removePrefix("https://").removePrefix("http://")
        val host = raw.substringBefore('/').substringBefore(':').trim()
        return host.takeIf { it.isNotEmpty() && it.contains('.') }
    }

    fun discoverPcOnLan(port: Int = 47821, timeoutMs: Int = 550): DiscoveredPc? {
        var sock: DatagramSocket? = null
        return try {
            sock = DatagramSocket().apply {
                broadcast = true
                soTimeout = timeoutMs.coerceIn(200, 2500)
            }
            val probe = "MYNOTCH_DISCOVER".toByteArray(Charsets.US_ASCII)
            for (bcast in NetworkHelper.lanBroadcastAddresses()) {
                runCatching { sock.send(DatagramPacket(probe, probe.size, bcast, port)) }
            }

            val rx = ByteArray(2048)
            val pkt = DatagramPacket(rx, rx.size)
            sock.receive(pkt)
            val json = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8).trim()
            val o = JSONObject(json)
            DiscoveredPc(
                pcName = o.optString("pc_name", "PC"),
                lanIp = o.optString("lan_ip", pkt.address.hostAddress ?: ""),
                tailscaleIp = o.optString("tailscale_ip", ""),
                port = o.optInt("port", port).coerceIn(1024, 65535),
                tunnelUrl = o.optString("tunnel_url", "").trim(),
                pcMac = WakeOnLanHelper.normalizeMac(o.optString("pc_mac", "")) ?: "",
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { sock?.close() }
        }
    }

    private fun openTlsSocket(host: String, port: Int, timeoutMs: Int): Socket {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val rawSock = Socket()
        rawSock.connect(InetSocketAddress(host, port), timeoutMs)
        rawSock.tcpNoDelay = true
        rawSock.soTimeout = 45_000
        val sslSock = factory.createSocket(rawSock, host, port, true) as SSLSocket
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val params = sslSock.sslParameters
            params.serverNames = listOf(SNIHostName(host))
            params.endpointIdentificationAlgorithm = "HTTPS"
            sslSock.sslParameters = params
        }
        sslSock.startHandshake()
        if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, sslSock.session)) {
            runCatching { sslSock.close() }
            throw SSLPeerUnverifiedException("TLS hostname mismatch for $host")
        }
        return sslSock
    }

    private fun shortErr(t: Throwable): String {
        val msg = t.message?.trim().orEmpty()
        return if (msg.isNotEmpty()) "${t.javaClass.simpleName}($msg)" else t.javaClass.simpleName
    }

    private fun recordRouteSuccess(
        ctx: Context?,
        routeLabel: String,
        connectMs: Long,
        priorFailures: List<String> = emptyList(),
    ) {
        val prev = lastConnectedRoute
        lastGoodRoute.set(routeLabel to SystemClock.elapsedRealtime())
        lastConnectedRoute = routeLabel
        val diag = if (priorFailures.isEmpty()) {
            "Connected via $routeLabel (${connectMs}ms)"
        } else {
            "Connected via $routeLabel (${connectMs}ms) after [${priorFailures.joinToString("; ")}]"
        }
        lastRouteDiagnostic = diag
        if (ctx != null) {
            Prefs.setLastGoodRoute(ctx, routeLabel)
            Prefs.setLastRouteDiagnostic(ctx, diag)
        }
        if (prev != routeLabel || priorFailures.isNotEmpty()) {
            NensLog.i("Route", diag)
        }
    }

    fun connectToPc(
        cfg: PairedPcConfig,
        ctx: Context? = null,
        preferLanRetry: Boolean = false,
    ): Pair<Socket, HybridEndpoint> {
        if (ctx != null) cachedAppCtx = ctx.applicationContext
        val effectiveCtx = ctx ?: cachedAppCtx
        var effCfg = cfg
        val cellularOnly = NetworkHelper.isCellularOnly(effectiveCtx)
        val localIps = NetworkHelper.detectLocalIps()
        val tailscaleVpnActive = NetworkHelper.isTailscaleVpnActive(effectiveCtx)
        val nowElapsed = SystemClock.elapsedRealtime()
        val memRoute = lastGoodRoute.get()?.takeIf { nowElapsed - it.second < 90_000L }?.first
        val persistedRoute = effectiveCtx?.let { Prefs.getLastGoodRoute(it) }
        val recentRoute = memRoute ?: persistedRoute
        val streamActive = activeStreamSocket.get() != null
        val routePref = effectiveCtx?.let { Prefs.getPreferredRoute(it) } ?: preferredRoute

        val diagNotes = mutableListOf<String>()
        var lastErr: Throwable? = null
        var triedLanDiscovery = false
        val lanIp = effCfg.pcLanIp.trim()
        val tunnelHost = extractTunnelHost(effCfg.pcTunnelUrl)
        val tsIp = effCfg.pcTailscaleIp.trim()

        fun tryLanAndDiscover(): Pair<Socket, HybridEndpoint>? {
            if (lanIp.isNotEmpty() && !cellularOnly) {
                val maxLanAttempts = if (recentRoute == "Local Wi-Fi" || streamActive || preferLanRetry) 2 else 1
                for (lanAttempt in 0 until maxLanAttempts) {
                    val t0 = SystemClock.elapsedRealtime()
                    val sock = Socket()
                    try {
                        sock.connect(InetSocketAddress(lanIp, effCfg.pcPort), LAN_CONNECT_TIMEOUT_MS)
                        sock.tcpNoDelay = true
                        sock.soTimeout = 45_000
                        val ep = HybridEndpoint(lanIp, effCfg.pcPort, "Local Wi-Fi", false)
                        recordRouteSuccess(effectiveCtx, ep.routeLabel, SystemClock.elapsedRealtime() - t0)
                        return sock to ep
                    } catch (t: Throwable) {
                        lastErr = t
                        diagNotes.add("LAN($lanIp:${effCfg.pcPort}#${lanAttempt + 1}): ${shortErr(t)}")
                        runCatching { sock.close() }
                        if (t !is SocketTimeoutException) {
                            break
                        }
                    }
                }
            } else {
                diagNotes.add(if (cellularOnly) "LAN: skipped(cellular)" else "LAN: none")
            }

            if (!cellularOnly && localIps.lanIp.isNotBlank()) {
                triedLanDiscovery = true
                val found = discoverPcOnLan(effCfg.pcPort, 450)
                if (found != null) {
                    if (effectiveCtx != null) {
                        effCfg = Prefs.updatePcNetworkMetadata(
                            effectiveCtx,
                            pcName = found.pcName,
                            lanIp = found.lanIp,
                            tailscaleIp = found.tailscaleIp,
                            tunnelUrl = found.tunnelUrl,
                            pcMac = found.pcMac,
                        ) ?: effCfg
                    } else {
                        effCfg = effCfg.copy(
                            pcLanIp = found.lanIp.ifBlank { effCfg.pcLanIp },
                            pcTailscaleIp = found.tailscaleIp.ifBlank { effCfg.pcTailscaleIp },
                            pcTunnelUrl = found.tunnelUrl.ifBlank { effCfg.pcTunnelUrl },
                        )
                    }
                    if (found.lanIp.isNotBlank() && found.lanIp != lanIp) {
                        val t0 = SystemClock.elapsedRealtime()
                        val sock = Socket()
                        try {
                            sock.connect(InetSocketAddress(found.lanIp, found.port), LAN_DISCOVER_CONNECT_TIMEOUT_MS)
                            sock.tcpNoDelay = true
                            sock.soTimeout = 45_000
                            val ep = HybridEndpoint(found.lanIp, found.port, "Local Wi-Fi", false)
                            recordRouteSuccess(effectiveCtx, ep.routeLabel, SystemClock.elapsedRealtime() - t0, diagNotes)
                            return sock to ep
                        } catch (t: Throwable) {
                            lastErr = t
                            diagNotes.add("LAN-discover(${found.lanIp}:${found.port}): ${shortErr(t)}")
                            runCatching { sock.close() }
                        }
                    }
                } else {
                    diagNotes.add("UDP-discover: no reply")
                }
            }
            return null
        }

        when (routePref) {
            ConnectionRoutePref.LOCAL_WIFI -> {
                tryLanAndDiscover()?.let { return it }
                val summary = diagNotes.joinToString("; ").ifBlank { lastErr?.message ?: "LAN unreachable" }
                lastRouteDiagnostic = summary
                if (effectiveCtx != null) Prefs.setLastRouteDiagnostic(effectiveCtx, summary)
                throw IllegalStateException("Couldn't connect via Local Wi-Fi [$summary]")
            }
            ConnectionRoutePref.TAILSCALE -> {
                if (tsIp.isEmpty()) {
                    throw IllegalStateException("Couldn't connect via Tailscale [No Tailscale IP configured]")
                }
                val t0 = SystemClock.elapsedRealtime()
                var s: Socket? = null
                try {
                    s = Socket().apply {
                        connect(InetSocketAddress(tsIp, effCfg.pcPort), TAILSCALE_PROBE_TIMEOUT_MS)
                        tcpNoDelay = true
                        soTimeout = 45_000
                    }
                    val ep = HybridEndpoint(tsIp, effCfg.pcPort, "Tailscale", false)
                    recordRouteSuccess(effectiveCtx, ep.routeLabel, SystemClock.elapsedRealtime() - t0)
                    return s to ep
                } catch (t: Throwable) {
                    runCatching { s?.close() }
                    val msg = "Tailscale($tsIp:${effCfg.pcPort}): ${shortErr(t)}"
                    lastRouteDiagnostic = msg
                    if (effectiveCtx != null) Prefs.setLastRouteDiagnostic(effectiveCtx, msg)
                    throw IllegalStateException("Couldn't connect via Tailscale [$msg]")
                }
            }
            ConnectionRoutePref.CLOUDFLARE -> {
                if (tunnelHost == null) {
                    throw IllegalStateException("Couldn't connect via Cloudflare Tunnel [No tunnel URL configured]")
                }
                val t0 = SystemClock.elapsedRealtime()
                var s: Socket? = null
                try {
                    s = openTlsSocket(tunnelHost, 443, CLOUDFLARE_PROBE_TIMEOUT_MS)
                    val ep = HybridEndpoint(tunnelHost, 443, "Cloudflare 443", true)
                    recordRouteSuccess(effectiveCtx, ep.routeLabel, SystemClock.elapsedRealtime() - t0)
                    return s to ep
                } catch (t: Throwable) {
                    runCatching { s?.close() }
                    val msg = "Cloudflare 443($tunnelHost:443): ${shortErr(t)}"
                    lastRouteDiagnostic = msg
                    if (effectiveCtx != null) Prefs.setLastRouteDiagnostic(effectiveCtx, msg)
                    throw IllegalStateException("Couldn't connect via Cloudflare Tunnel [$msg]")
                }
            }
            ConnectionRoutePref.AUTO -> {
                // 1 & 2) Local Wi-Fi IP first (900ms timeout, sticky retry, plus UDP auto-discovery)
                tryLanAndDiscover()?.let { return it }

                // 3) Smart remote priority: Tailscale (100.x.x.x:port, fast 1.5s probe) -> Cloudflare 443.
                // Whenever Tailscale VPN is active, direct Tailscale ALWAYS takes priority over Cloudflare 443.
                val remoteCandidates = mutableListOf<Triple<HybridEndpoint, Int, Boolean>>()
                val preferCloudflareFirst = !tailscaleVpnActive && recentRoute == "Cloudflare 443" && tunnelHost != null

                if (preferCloudflareFirst) {
                    remoteCandidates.add(Triple(HybridEndpoint(tunnelHost!!, 443, "Cloudflare 443", true), CLOUDFLARE_PROBE_TIMEOUT_MS, true))
                    if (tsIp.isNotEmpty()) {
                        remoteCandidates.add(Triple(HybridEndpoint(tsIp, effCfg.pcPort, "Tailscale", false), TAILSCALE_PROBE_TIMEOUT_MS, false))
                    }
                } else {
                    if (tsIp.isNotEmpty()) {
                        remoteCandidates.add(Triple(HybridEndpoint(tsIp, effCfg.pcPort, "Tailscale", false), TAILSCALE_PROBE_TIMEOUT_MS, false))
                    } else if (tailscaleVpnActive) {
                        diagNotes.add("Tailscale: VPN active (${localIps.tailscaleIp}) but PC tailscale_ip missing")
                    }
                    if (tunnelHost != null) {
                        remoteCandidates.add(Triple(HybridEndpoint(tunnelHost, 443, "Cloudflare 443", true), CLOUDFLARE_PROBE_TIMEOUT_MS, true))
                    }
                }

                for ((ep, timeoutMs, isTls) in remoteCandidates) {
                    val t0 = SystemClock.elapsedRealtime()
                    var s: Socket? = null
                    try {
                        s = if (isTls) {
                            openTlsSocket(ep.host, ep.port, timeoutMs)
                        } else {
                            Socket().apply {
                                connect(InetSocketAddress(ep.host, ep.port), timeoutMs)
                                tcpNoDelay = true
                                soTimeout = 45_000
                            }
                        }
                        val dt = SystemClock.elapsedRealtime() - t0
                        recordRouteSuccess(effectiveCtx, ep.routeLabel, dt, diagNotes)
                        return s to ep
                    } catch (t: Throwable) {
                        lastErr = t
                        diagNotes.add("${ep.routeLabel}(${ep.host}:${ep.port}): ${shortErr(t)}")
                        runCatching { s?.close() }
                    }
                }
                if (NetworkHelper.isCaptivePortalOrUnvalidatedWifi(effectiveCtx)) {
                    val summary = diagNotes.joinToString("; ")
                    lastRouteDiagnostic = summary
                    if (effectiveCtx != null) {
                        Prefs.setLastRouteStatus(effectiveCtx, "Wi-Fi login required")
                        Prefs.setLastRouteDiagnostic(effectiveCtx, summary)
                    }
                    NensLog.w("Route", "Captive portal Wi-Fi detected: $summary")
                    throw IllegalStateException("Wi-Fi requires browser login (captive portal)")
                }
                val summary = diagNotes.joinToString("; ").ifBlank { lastErr?.message ?: "no route" }
                lastRouteDiagnostic = summary
                if (effectiveCtx != null) {
                    Prefs.setLastRouteDiagnostic(effectiveCtx, summary)
                }
                NensLog.e("Route", "PC unreachable (tsVpn=$tailscaleVpnActive, cellular=$cellularOnly): $summary")
                val hint = if (triedLanDiscovery) "Wi-Fi/Discovery, Tailscale, and Cloudflare 443" else "Wi-Fi, Tailscale, and Cloudflare 443"
                throw IllegalStateException("PC unreachable via $hint [$summary]")
            }
        }
    }

    fun probeConfiguredRoutes(
        cfg: PairedPcConfig,
        ctx: Context?,
        exclude: ConnectionRoutePref? = null,
    ): List<RouteProbeResult> {
        val cellularOnly = NetworkHelper.isCellularOnly(ctx)
        val out = mutableListOf<RouteProbeResult>()
        val lanIp = cfg.pcLanIp.trim()
        if (exclude != ConnectionRoutePref.LOCAL_WIFI && lanIp.isNotEmpty()) {
            if (cellularOnly) {
                out.add(RouteProbeResult(ConnectionRoutePref.LOCAL_WIFI, false, error = "Cellular only"))
            } else {
                val t0 = SystemClock.elapsedRealtime()
                var s: Socket? = null
                try {
                    s = Socket().apply { connect(InetSocketAddress(lanIp, cfg.pcPort), LAN_CONNECT_TIMEOUT_MS) }
                    out.add(RouteProbeResult(ConnectionRoutePref.LOCAL_WIFI, true, SystemClock.elapsedRealtime() - t0))
                } catch (t: Throwable) {
                    out.add(RouteProbeResult(ConnectionRoutePref.LOCAL_WIFI, false, error = shortErr(t)))
                } finally {
                    runCatching { s?.close() }
                }
            }
        }
        val tsIp = cfg.pcTailscaleIp.trim()
        if (exclude != ConnectionRoutePref.TAILSCALE && tsIp.isNotEmpty()) {
            val t0 = SystemClock.elapsedRealtime()
            var s: Socket? = null
            try {
                s = Socket().apply { connect(InetSocketAddress(tsIp, cfg.pcPort), TAILSCALE_PROBE_TIMEOUT_MS) }
                out.add(RouteProbeResult(ConnectionRoutePref.TAILSCALE, true, SystemClock.elapsedRealtime() - t0))
            } catch (t: Throwable) {
                out.add(RouteProbeResult(ConnectionRoutePref.TAILSCALE, false, error = shortErr(t)))
            } finally {
                runCatching { s?.close() }
            }
        }
        val tunnelHost = extractTunnelHost(cfg.pcTunnelUrl)
        if (exclude != ConnectionRoutePref.CLOUDFLARE && tunnelHost != null) {
            val t0 = SystemClock.elapsedRealtime()
            var s: Socket? = null
            try {
                s = openTlsSocket(tunnelHost, 443, CLOUDFLARE_PROBE_TIMEOUT_MS)
                out.add(RouteProbeResult(ConnectionRoutePref.CLOUDFLARE, true, SystemClock.elapsedRealtime() - t0))
            } catch (t: Throwable) {
                out.add(RouteProbeResult(ConnectionRoutePref.CLOUDFLARE, false, error = shortErr(t)))
            } finally {
                runCatching { s?.close() }
            }
        }
        return out
    }

    fun sendHello(ctx: Context, cfg: PairedPcConfig, isPair: Boolean): String {
        val ips = NetworkHelper.detectLocalIps()
        val payload = JSONObject()
            .put("token", cfg.token)
            .put("phone_name", NetworkHelper.deviceName(ctx))
            .put("lan_ip", ips.lanIp)
            .put("tailscale_ip", ips.tailscaleIp)
            .put("port", cfg.localListenPort)
            .put("charging", NetworkHelper.isCharging(ctx))
            .put("plugged_usb", NetworkHelper.isUsbPlugged(ctx))
        NetworkHelper.batteryPercent(ctx)?.let { payload.put("battery_pct", it) }

        val path = if (isPair) "/pair" else "/ping"
        val body = payload.toString().toByteArray(Charsets.UTF_8)
        val (status, respBytes, epRoute) = sendHttpRawRequest(
            cfg = cfg,
            method = "POST",
            pathAndQuery = path,
            contentType = "application/json",
            body = body,
            ctx = ctx,
            encryptPayload = true,
        )
        if (status != 200) {
            error("PC rejected $path: HTTP $status")
        }
        val respBody = respBytes.toString(Charsets.UTF_8)
        Prefs.recordPcSeenNow(ctx)
        runCatching {
            val o = JSONObject(respBody)
            Prefs.updatePcNetworkMetadata(
                ctx,
                pcName = o.optString("pc_name", ""),
                lanIp = o.optString("lan_ip", ""),
                tailscaleIp = o.optString("tailscale_ip", ""),
                tunnelUrl = o.optString("tunnel_url", ""),
                pcMac = o.optString("pc_mac", ""),
            )
        }
        val label = "Connected · $epRoute"
        Prefs.setLastRouteStatus(ctx, label)
        return epRoute
    }

    fun resolveUriMeta(ctx: Context, uri: Uri): Pair<String, Long> {
        var name = "shared_file"
        var size = -1L
        runCatching {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val nameCol = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeCol = c.getColumnIndex(OpenableColumns.SIZE)
                if (c.moveToFirst()) {
                    if (nameCol >= 0) name = c.getString(nameCol) ?: name
                    if (sizeCol >= 0 && !c.isNull(sizeCol)) size = c.getLong(sizeCol)
                }
            }
        }
        return name to size
    }

    fun sendUriToPc(
        ctx: Context,
        cfg: PairedPcConfig,
        uri: Uri,
        continuityTarget: String? = null,
        onProgress: (Long, Long, String) -> Unit,
    ): TransferRecord = sendUriToPc(
        ctx = ctx,
        cfg = cfg,
        uri = uri,
        continuityTarget = continuityTarget,
        cancelFlag = null,
        activeSocketRef = null,
        resumeState = null,
        onProgress = onProgress,
    )

    fun sendUriToPc(
        ctx: Context,
        cfg: PairedPcConfig,
        uri: Uri,
        continuityTarget: String? = null,
        cancelFlag: AtomicBoolean?,
        activeSocketRef: AtomicReference<Socket?>?,
        onProgress: (Long, Long, String) -> Unit,
    ): TransferRecord = sendUriToPc(
        ctx = ctx,
        cfg = cfg,
        uri = uri,
        continuityTarget = continuityTarget,
        cancelFlag = cancelFlag,
        activeSocketRef = activeSocketRef,
        resumeState = null,
        onProgress = onProgress,
    )

    fun sendUriToPc(
        ctx: Context,
        cfg: PairedPcConfig,
        uri: Uri,
        continuityTarget: String? = null,
        cancelFlag: AtomicBoolean?,
        activeSocketRef: AtomicReference<Socket?>?,
        resumeState: ChunkResumeState?,
        onProgress: (Long, Long, String) -> Unit,
    ): TransferRecord {
        if (cancelFlag?.get() == true) {
            throw CancellationException("Transfer cancelled")
        }
        val (rawName, probedSize) = resolveUriMeta(ctx, uri)
        val totalBytes = if (probedSize >= 0L) probedSize else run {
            ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }
        if (totalBytes > CHUNKED_UPLOAD_THRESHOLD_BYTES) {
            val state = resumeState ?: ChunkResumeState(
                uploadId = UUID.randomUUID().toString().replace("-", "").take(32),
            )
            for (completePass in 0..1) {
                val input: InputStream = ctx.contentResolver.openInputStream(uri)
                    ?: error("Cannot open selected item for reading")
                try {
                    return input.use { inp ->
                        sendStreamChunkedToPc(
                            ctx = ctx,
                            cfg = cfg,
                            fileName = rawName,
                            knownSize = totalBytes,
                            input = inp,
                            continuityTarget = continuityTarget,
                            cancelFlag = cancelFlag,
                            activeSocketRef = activeSocketRef,
                            resumeState = state,
                            onProgress = onProgress,
                        )
                    }
                } catch (_: ChunkedUploadUnsupportedException) {
                    NensLog.w("Upload", "PC returned 404 on /upload/chunk; falling back to /upload for $rawName")
                    break
                } catch (mc: MissingChunksException) {
                    NensLog.w("Upload", "PC reported missing chunks ${mc.missing} on /upload/complete; repairing")
                    if (completePass == 1) throw mc
                }
            }
        }
        val input: InputStream = ctx.contentResolver.openInputStream(uri)
            ?: error("Cannot open selected item for reading")
        return input.use { inp ->
            sendStreamSingleToPc(
                ctx = ctx,
                cfg = cfg,
                fileName = rawName,
                knownSize = totalBytes,
                input = inp,
                continuityTarget = continuityTarget,
                cancelFlag = cancelFlag,
                activeSocketRef = activeSocketRef,
                onProgress = onProgress,
            )
        }
    }

    fun sendStreamToPc(
        ctx: Context,
        cfg: PairedPcConfig,
        fileName: String,
        knownSize: Long,
        input: InputStream,
        continuityTarget: String? = null,
        onProgress: (Long, Long, String) -> Unit,
    ): TransferRecord = sendStreamToPc(
        ctx = ctx,
        cfg = cfg,
        fileName = fileName,
        knownSize = knownSize,
        input = input,
        continuityTarget = continuityTarget,
        cancelFlag = null,
        activeSocketRef = null,
        onProgress = onProgress,
    )

    fun sendStreamToPc(
        ctx: Context,
        cfg: PairedPcConfig,
        fileName: String,
        knownSize: Long,
        input: InputStream,
        continuityTarget: String? = null,
        cancelFlag: AtomicBoolean?,
        activeSocketRef: AtomicReference<Socket?>?,
        onProgress: (Long, Long, String) -> Unit,
    ): TransferRecord {
        if (cancelFlag?.get() == true) {
            throw CancellationException("Transfer cancelled")
        }
        if (knownSize > CHUNKED_UPLOAD_THRESHOLD_BYTES) {
            try {
                return sendStreamChunkedToPc(
                    ctx = ctx,
                    cfg = cfg,
                    fileName = fileName,
                    knownSize = knownSize,
                    input = input,
                    continuityTarget = continuityTarget,
                    cancelFlag = cancelFlag,
                    activeSocketRef = activeSocketRef,
                    resumeState = null,
                    onProgress = onProgress,
                )
            } catch (unsupported: ChunkedUploadUnsupportedException) {
                NensLog.w("Upload", "PC returned 404 on /upload/chunk; falling back to /upload for $fileName")
                val combined = if (unsupported.firstChunkCopy != null) {
                    SequenceInputStream(ByteArrayInputStream(unsupported.firstChunkCopy), input)
                } else {
                    input
                }
                return sendStreamSingleToPc(
                    ctx = ctx,
                    cfg = cfg,
                    fileName = fileName,
                    knownSize = knownSize,
                    input = combined,
                    continuityTarget = continuityTarget,
                    cancelFlag = cancelFlag,
                    activeSocketRef = activeSocketRef,
                    onProgress = onProgress,
                )
            }
        }
        return sendStreamSingleToPc(
            ctx = ctx,
            cfg = cfg,
            fileName = fileName,
            knownSize = knownSize,
            input = input,
            continuityTarget = continuityTarget,
            cancelFlag = cancelFlag,
            activeSocketRef = activeSocketRef,
            onProgress = onProgress,
        )
    }

    private class MissingChunksException(val missing: List<Int>) :
        IOException("Missing chunks on server: $missing")

    private fun bytesToHex(bytes: ByteArray): String {
        val hex = CharArray(bytes.size * 2)
        val digits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        bytesToHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun skipFully(inp: InputStream, bytesToSkip: Long) {
        var rem = bytesToSkip
        var scratch: ByteArray? = null
        while (rem > 0L) {
            val skipped = inp.skip(rem)
            if (skipped > 0L) {
                rem -= skipped
            } else {
                val buf = scratch ?: ByteArray(65_536).also { scratch = it }
                val n = inp.read(buf, 0, minOf(buf.size.toLong(), rem).toInt())
                if (n < 0) throw EOFException("Unexpected EOF while skipping $bytesToSkip bytes")
                rem -= n.toLong()
            }
        }
    }

    private fun readUpToExact(inp: InputStream, buf: ByteArray, maxLen: Int): Int {
        var off = 0
        while (off < maxLen) {
            val n = inp.read(buf, off, maxLen - off)
            if (n < 0) break
            off += n
        }
        return off
    }

    private fun sendStreamChunkedToPc(
        ctx: Context,
        cfg: PairedPcConfig,
        fileName: String,
        knownSize: Long,
        input: InputStream,
        continuityTarget: String?,
        cancelFlag: AtomicBoolean?,
        activeSocketRef: AtomicReference<Socket?>?,
        resumeState: ChunkResumeState?,
        onProgress: (Long, Long, String) -> Unit,
    ): TransferRecord {
        val state = resumeState ?: ChunkResumeState(
            uploadId = UUID.randomUUID().toString().replace("-", "").take(32),
        )
        val totalChunks = ((knownSize + CHUNKED_UPLOAD_SIZE_BYTES - 1L) / CHUNKED_UPLOAD_SIZE_BYTES)
            .toInt()
            .coerceAtLeast(1)
        val encKey = CryptoHelper.deriveKey(cfg.token)
        val encName = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
        val phoneName = NetworkHelper.deviceName(ctx)
        val encPhone = URLEncoder.encode(phoneName, "UTF-8").replace("+", "%20")

        var lastRoute = lastConnectedRoute.ifBlank { "Connecting..." }
        val confirmedAtStart = state.totalConfirmedBytes()
        if (confirmedAtStart > 0L) {
            NensLog.i(
                "UploadChunk",
                "Resuming uploadId=${state.uploadId} file=$fileName chunksDone=${state.completedChunks.size}/$totalChunks ($confirmedAtStart/$knownSize B)",
            )
        } else {
            NensLog.i(
                "UploadChunk",
                "Starting 4MB chunked uploadId=${state.uploadId} file=$fileName size=$knownSize totalChunks=$totalChunks",
            )
        }
        onProgress(confirmedAtStart, knownSize, lastRoute)

        val chunkBuf = ByteArray(CHUNKED_UPLOAD_SIZE_BYTES)
        val fullDigest = MessageDigest.getInstance("SHA-256")
        var skippedAnyChunk = false
        var actualTotalBytes = 0L

        for (chunkIndex in 0 until totalChunks) {
            if (cancelFlag?.get() == true) {
                throw CancellationException("Transfer cancelled")
            }
            val expectedLen = minOf(
                CHUNKED_UPLOAD_SIZE_BYTES.toLong(),
                knownSize - chunkIndex.toLong() * CHUNKED_UPLOAD_SIZE_BYTES,
            ).toInt().coerceAtLeast(0)

            if (chunkIndex in state.completedChunks) {
                skippedAnyChunk = true
                skipFully(input, expectedLen.toLong())
                val confirmedSize = state.confirmedChunkBytes[chunkIndex] ?: expectedLen.toLong()
                actualTotalBytes += confirmedSize
                continue
            }

            val readLen = readUpToExact(input, chunkBuf, expectedLen)
            if (readLen <= 0) {
                if (chunkIndex == 0) error("Selected file is empty")
                break
            }
            actualTotalBytes += readLen.toLong()
            val plainChunk = if (readLen == chunkBuf.size) chunkBuf else chunkBuf.copyOf(readLen)
            if (!skippedAnyChunk) {
                fullDigest.update(plainChunk)
            }
            val chunkSha = sha256Hex(plainChunk)
            val baseConfirmed = state.totalConfirmedBytes()

            var chunkSuccess = false
            var lastChunkErr: Throwable? = null
            for (chunkAttempt in 0..2) {
                if (cancelFlag?.get() == true) {
                    throw CancellationException("Transfer cancelled")
                }
                try {
                    val epRoute = uploadSingleChunk(
                        ctx = ctx,
                        cfg = cfg,
                        encKey = encKey,
                        uploadId = state.uploadId,
                        chunkIndex = chunkIndex,
                        totalChunks = totalChunks,
                        encName = encName,
                        encPhone = encPhone,
                        knownSize = knownSize,
                        continuityTarget = continuityTarget,
                        plainChunk = plainChunk,
                        chunkSha256 = chunkSha,
                        baseConfirmedBytes = baseConfirmed,
                        cancelFlag = cancelFlag,
                        activeSocketRef = activeSocketRef,
                        onProgress = onProgress,
                    )
                    lastRoute = epRoute
                    state.completedChunks.add(chunkIndex)
                    state.confirmedChunkBytes[chunkIndex] = readLen.toLong()
                    onProgress(state.totalConfirmedBytes(), knownSize, lastRoute)
                    chunkSuccess = true
                    break
                } catch (ce: CancellationException) {
                    throw ce
                } catch (unsupported: ChunkedUploadUnsupportedException) {
                    throw unsupported
                } catch (t: Throwable) {
                    lastChunkErr = t
                    NensLog.w(
                        "UploadChunk",
                        "Chunk $chunkIndex/$totalChunks attempt ${chunkAttempt + 1}/3 failed for $fileName",
                        t,
                    )
                    if (t.message?.contains("HTTP 401") == true) throw t
                    if (chunkAttempt < 2) {
                        Thread.sleep(450L * (chunkAttempt + 1))
                    }
                }
            }
            if (!chunkSuccess) {
                throw lastChunkErr ?: IOException("Chunk $chunkIndex upload failed")
            }
        }

        if (!skippedAnyChunk && state.fullSha256 == null) {
            state.fullSha256 = bytesToHex(fullDigest.digest())
        }

        val finalSize = maxOf(knownSize, actualTotalBytes)
        return completeChunkedUpload(
            ctx = ctx,
            cfg = cfg,
            uploadId = state.uploadId,
            totalChunks = totalChunks,
            fileName = fileName,
            totalSize = finalSize,
            phoneName = phoneName,
            continuityTarget = continuityTarget,
            resumeState = state,
        )
    }

    private fun uploadSingleChunk(
        ctx: Context,
        cfg: PairedPcConfig,
        encKey: ByteArray,
        uploadId: String,
        chunkIndex: Int,
        totalChunks: Int,
        encName: String,
        encPhone: String,
        knownSize: Long,
        continuityTarget: String?,
        plainChunk: ByteArray,
        chunkSha256: String,
        baseConfirmedBytes: Long,
        cancelFlag: AtomicBoolean?,
        activeSocketRef: AtomicReference<Socket?>?,
        onProgress: (Long, Long, String) -> Unit,
    ): String {
        val ts = CryptoHelper.currentUnixSecs()
        val aad = CryptoHelper.buildV2Aad("POST", "/upload/chunk", ts)
        val (nonce, cipherBytes) = CryptoHelper.encryptWithAad(encKey, plainChunk, aad)
        val nonceB64 = CryptoHelper.encodeNonce(nonce)

        val query = buildString {
            append("/upload/chunk?upload_id=").append(URLEncoder.encode(uploadId, "UTF-8"))
            append("&chunk_index=").append(chunkIndex)
            append("&total_chunks=").append(totalChunks)
            append("&filename=").append(encName)
        }

        val (sock, ep) = connectToPc(cfg, ctx)
        activeSocketRef?.set(sock)
        try {
            sock.use { s ->
                s.soTimeout = 60_000
                val os = BufferedOutputStream(s.getOutputStream(), 65_536)
                val hdr = buildString {
                    append("POST $query HTTP/1.1\r\n")
                    append("Host: ${ep.hostHeader()}\r\n")
                    append("Authorization: Bearer ${cfg.token}\r\n")
                    append("X-Upload-Id: $uploadId\r\n")
                    append("X-Chunk-Index: $chunkIndex\r\n")
                    append("X-Total-Chunks: $totalChunks\r\n")
                    append("X-File-Name: $encName\r\n")
                    append("X-File-Size: $knownSize\r\n")
                    append("X-Chunk-Sha256: $chunkSha256\r\n")
                    append("X-Phone-Name: $encPhone\r\n")
                    if (!continuityTarget.isNullOrBlank()) {
                        append("X-Continuity-Target: $continuityTarget\r\n")
                    }
                    append("Content-Type: application/octet-stream\r\n")
                    append("Content-Length: ${cipherBytes.size}\r\n")
                    append("X-Nens-Enc: aes256gcm-v2\r\n")
                    append("X-Nens-Nonce: $nonceB64\r\n")
                    append("X-Nens-Ts: $ts\r\n")
                    append("Connection: close\r\n\r\n")
                }.toByteArray(Charsets.UTF_8)
                os.write(hdr)

                var off = 0
                val sliceSize = 65_536
                var lastUi = 0L
                val plainTotal = plainChunk.size.toLong()
                while (off < cipherBytes.size) {
                    if (cancelFlag?.get() == true) {
                        throw CancellationException("Transfer cancelled")
                    }
                    val n = minOf(sliceSize, cipherBytes.size - off)
                    os.write(cipherBytes, off, n)
                    off += n
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastUi >= 90L) {
                        lastUi = now
                        val fracPlain = (plainTotal * off) / cipherBytes.size.coerceAtLeast(1)
                        onProgress((baseConfirmedBytes + fracPlain).coerceAtMost(knownSize), knownSize, ep.routeLabel)
                    }
                }
                os.flush()

                val inp = s.getInputStream().buffered(16_384)
                val respHdr = readHeaderBlock(inp) ?: error("Empty response from PC on /upload/chunk")
                val status = parseHttpStatusCode(respHdr)
                val rawResp = readHttpResponseBodyBytes(inp, respHdr)
                if (status == 404 && chunkIndex == 0) {
                    throw ChunkedUploadUnsupportedException(plainChunk.copyOf())
                }
                val plainResp = runCatching {
                    decryptResponseBody(
                        ctx = ctx,
                        key = encKey,
                        method = "POST",
                        pathOnly = "/upload/chunk",
                        initHdr = respHdr,
                        rawBytes = rawResp,
                        requireEnc = false,
                    )
                }.getOrElse { rawResp }
                if (status !in 200..299) {
                    val bodyMsg = runCatching { plainResp.toString(Charsets.UTF_8) }.getOrDefault("")
                    error("PC rejected chunk $chunkIndex: HTTP $status $bodyMsg")
                }
                return ep.routeLabel
            }
        } finally {
            activeSocketRef?.compareAndSet(sock, null)
        }
    }

    private fun completeChunkedUpload(
        ctx: Context,
        cfg: PairedPcConfig,
        uploadId: String,
        totalChunks: Int,
        fileName: String,
        totalSize: Long,
        phoneName: String,
        continuityTarget: String?,
        resumeState: ChunkResumeState,
    ): TransferRecord {
        val payload = JSONObject()
            .put("upload_id", uploadId)
            .put("total_chunks", totalChunks)
            .put("filename", fileName)
            .put("total_size", totalSize)
            .put("phone_name", phoneName)
            .put("continuity_target", continuityTarget.orEmpty())
        resumeState.fullSha256?.let { payload.put("sha256", it) }

        val (status, respBytes, route) = sendHttpRawRequest(
            cfg = cfg,
            method = "POST",
            pathAndQuery = "/upload/complete",
            contentType = "application/json",
            body = payload.toString().toByteArray(Charsets.UTF_8),
            ctx = ctx,
            encryptPayload = true,
            timeoutMs = 120_000,
        )
        val respText = respBytes.toString(Charsets.UTF_8)
        val json = runCatching { JSONObject(respText) }.getOrNull()
        if (status !in 200..299) {
            val errCode = json?.optString("error", "").orEmpty()
            if (errCode == "missing_chunks") {
                val arr = json?.optJSONArray("missing")
                val missingList = mutableListOf<Int>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val idx = arr.optInt(i, -1)
                        if (idx >= 0) {
                            missingList.add(idx)
                            resumeState.completedChunks.remove(idx)
                            resumeState.confirmedChunkBytes.remove(idx)
                        }
                    }
                }
                if (missingList.isNotEmpty()) {
                    throw MissingChunksException(missingList)
                }
            } else if (errCode == "file_sha256_mismatch") {
                resumeState.completedChunks.clear()
                resumeState.confirmedChunkBytes.clear()
                resumeState.fullSha256 = null
            }
            error("PC rejected /upload/complete: HTTP $status $respText")
        }

        val savedName = json?.optString("saved_as", fileName)?.ifBlank { fileName } ?: fileName
        val savedBytes = json?.optLong("bytes", totalSize)?.takeIf { it > 0L } ?: totalSize
        val rec = TransferRecord(
            direction = "Phone -> PC",
            fileName = savedName,
            bytes = savedBytes,
            route = route,
            timestampMs = System.currentTimeMillis(),
        )
        Prefs.appendHistory(ctx, rec)
        Prefs.setLastRouteStatus(ctx, "Connected · $route")
        NensLog.i("UploadChunk", "Completed $savedName ($savedBytes B, $totalChunks chunks) via $route")
        return rec
    }

    private fun sendStreamSingleToPc(
        ctx: Context,
        cfg: PairedPcConfig,
        fileName: String,
        knownSize: Long,
        input: InputStream,
        continuityTarget: String? = null,
        cancelFlag: AtomicBoolean?,
        activeSocketRef: AtomicReference<Socket?>?,
        onProgress: (Long, Long, String) -> Unit,
    ): TransferRecord {
        if (cancelFlag?.get() == true) {
            throw CancellationException("Transfer cancelled")
        }
        if (!peerStreamEncSupported) {
            runCatching { sendHello(ctx, cfg, isPair = false) }
        }
        if (cancelFlag?.get() == true) {
            throw CancellationException("Transfer cancelled")
        }
        val useStreamEnc = peerStreamEncSupported || strictEncryptionEnabled || Prefs.isStrictEncryptionEnabled(ctx)
        val encKey = if (useStreamEnc) CryptoHelper.deriveKey(cfg.token) else null

        val encName = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
        val encPhone = URLEncoder.encode(NetworkHelper.deviceName(ctx), "UTF-8").replace("+", "%20")
        val bat = NetworkHelper.batteryPercent(ctx)
        val chg = NetworkHelper.isCharging(ctx)
        val targetQ = if (!continuityTarget.isNullOrBlank()) "&continuity_target=$continuityTarget" else ""

        val (sock, ep) = connectToPc(cfg, ctx)
        activeSocketRef?.set(sock)
        try {
            sock.use { s ->
                val os = BufferedOutputStream(s.getOutputStream(), 65_536)
                val useChunked = !useStreamEnc && knownSize < 0L
                val hdr = buildString {
                    append("POST /upload?name=$encName$targetQ HTTP/1.1\r\n")
                    append("Host: ${ep.hostHeader()}\r\n")
                    append("Authorization: Bearer ${cfg.token}\r\n")
                    append("X-File-Name: $encName\r\n")
                    if (knownSize >= 0L) append("X-File-Size: $knownSize\r\n")
                    append("X-Phone-Name: $encPhone\r\n")
                    if (bat != null) append("X-Battery-Pct: $bat\r\n")
                    append("X-Battery-Charging: $chg\r\n")
                    if (!continuityTarget.isNullOrBlank()) append("X-Continuity-Target: $continuityTarget\r\n")
                    append("Content-Type: application/octet-stream\r\n")
                    if (useStreamEnc && encKey != null) {
                        val ts = CryptoHelper.currentUnixSecs()
                        val aad = CryptoHelper.buildV2Aad("POST", "/upload", ts)
                        val (nonce, _) = CryptoHelper.encryptWithAad(encKey, ByteArray(0), aad)
                        append("X-Nens-Stream-Enc: ${CryptoHelper.STREAM_ENC_HEADER_VALUE}\r\n")
                        append("X-Nens-Enc: aes256gcm-v2\r\n")
                        append("X-Nens-Nonce: ${CryptoHelper.encodeNonce(nonce)}\r\n")
                        append("X-Nens-Ts: $ts\r\n")
                    } else if (useChunked) {
                        append("Transfer-Encoding: chunked\r\n")
                    } else {
                        append("Content-Length: $knownSize\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }
                os.write(hdr.toByteArray(Charsets.UTF_8))

                val buf = ByteArray(65_536)
                var sent = 0L
                var lastUi = 0L
                onProgress(0L, knownSize.coerceAtLeast(0L), ep.routeLabel)
                while (true) {
                    if (cancelFlag?.get() == true) {
                        throw CancellationException("Transfer cancelled")
                    }
                    val n = input.read(buf)
                    if (n <= 0) break
                    if (cancelFlag?.get() == true) {
                        throw CancellationException("Transfer cancelled")
                    }
                    if (useStreamEnc && encKey != null) {
                        CryptoHelper.writeChunkedFrame(os, encKey, buf, 0, n)
                    } else if (useChunked) {
                        os.write("${n.toString(16)}\r\n".toByteArray(Charsets.US_ASCII))
                        os.write(buf, 0, n)
                        os.write("\r\n".toByteArray(Charsets.US_ASCII))
                    } else {
                        os.write(buf, 0, n)
                    }
                    sent += n
                    val now = System.currentTimeMillis()
                    if (now - lastUi >= 90L) {
                        lastUi = now
                        onProgress(sent, knownSize.coerceAtLeast(sent), ep.routeLabel)
                    }
                }
                if (cancelFlag?.get() == true) {
                    throw CancellationException("Transfer cancelled")
                }
                if (useStreamEnc) {
                    CryptoHelper.writeChunkedEof(os)
                } else if (useChunked) {
                    os.write("0\r\n\r\n".toByteArray(Charsets.US_ASCII))
                }
                os.flush()
                onProgress(sent, knownSize.coerceAtLeast(sent), ep.routeLabel)

                val respHdr = readHeaderBlock(s.getInputStream()) ?: ""
                val status = parseHttpStatusCode(respHdr)
                if (status !in 200..299) {
                    val statusLine = respHdr.lineSequence().firstOrNull().orEmpty()
                    NensLog.e("Upload", "PC rejected /upload for $fileName: $statusLine")
                    error("PC rejected upload: $statusLine")
                }
                val rec = TransferRecord(
                    direction = "Phone -> PC",
                    fileName = fileName,
                    bytes = sent,
                    route = ep.routeLabel,
                    timestampMs = System.currentTimeMillis(),
                )
                Prefs.appendHistory(ctx, rec)
                Prefs.setLastRouteStatus(ctx, "Connected · ${ep.routeLabel}")
                NensLog.i("Upload", "Uploaded $fileName ($sent B) via ${ep.routeLabel}")
                return rec
            }
        } finally {
            activeSocketRef?.compareAndSet(sock, null)
        }
    }

    private fun headerHasHttpChunkedTransferEncoding(headerBlock: String): Boolean {
        for (line in headerBlock.lines()) {
            val col = line.indexOf(':')
            if (col > 0 && line.substring(0, col).trim().equals("transfer-encoding", ignoreCase = true)) {
                if (line.substring(col + 1).contains("chunked", ignoreCase = true)) {
                    return true
                }
            }
        }
        return false
    }

    private fun unwrapHttpStream(headerBlock: String, rawInp: InputStream): InputStream {
        return if (headerHasHttpChunkedTransferEncoding(headerBlock)) {
            HttpChunkedInputStream(rawInp)
        } else {
            rawInp
        }
    }

    private fun readHttpResponseBodyBytes(inp: InputStream, headerBlock: String): ByteArray {
        return if (headerHasHttpChunkedTransferEncoding(headerBlock)) {
            readBodyBytes(HttpChunkedInputStream(inp), -1)
        } else {
            readBodyBytes(inp, parseContentLength(headerBlock))
        }
    }

    private fun decryptResponseBody(
        ctx: Context?,
        key: ByteArray,
        method: String,
        pathOnly: String,
        initHdr: String,
        rawBytes: ByteArray,
        requireEnc: Boolean,
    ): ByteArray {
        val activeCtx = ctx ?: cachedAppCtx
        val strict = strictEncryptionEnabled || (activeCtx != null && Prefs.isStrictEncryptionEnabled(activeCtx))
        val parsed = CryptoHelper.parseEncHeadersFromBlock(initHdr)
        return when (parsed?.version) {
            EncProtocolVersion.V2 -> {
                val rTs = parsed.tsSecs
                    ?: throw IOException("Missing X-Nens-Ts in aes256gcm-v2 response")
                if (kotlin.math.abs(CryptoHelper.currentUnixSecs() - rTs) > CryptoHelper.REPLAY_WINDOW_SECS) {
                    throw IOException("Response timestamp outside ±30s replay window")
                }
                lastResponseUsedV2 = true
                if (rawBytes.isNotEmpty()) {
                    val respAad = CryptoHelper.buildV2Aad(method, pathOnly, rTs)
                    CryptoHelper.decryptWithAad(key, parsed.nonce, rawBytes, respAad)
                } else {
                    rawBytes
                }
            }
            EncProtocolVersion.V1 -> {
                if (strict && pathOnly != "/pair") {
                    throw IOException("Strict AES-256-GCM v2 required (PC replied v1)")
                }
                lastResponseUsedV2 = false
                if (rawBytes.isNotEmpty()) {
                    CryptoHelper.decrypt(key, parsed.nonce, rawBytes)
                } else {
                    rawBytes
                }
            }
            null -> {
                if (strict && requireEnc && pathOnly != "/pair") {
                    throw IOException("Strict AES-256-GCM v2 required (unencrypted response)")
                }
                lastResponseUsedV2 = false
                rawBytes
            }
        }
    }

    private fun parseHttpStatusCode(headerBlock: String): Int {
        val statusLine = headerBlock.lineSequence().firstOrNull().orEmpty().trim()
        val parts = statusLine.split(' ')
        return parts.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun parseContentLength(headerBlock: String): Int {
        for (line in headerBlock.lines()) {
            val col = line.indexOf(':')
            if (col > 0 && line.substring(0, col).trim().equals("content-length", ignoreCase = true)) {
                return line.substring(col + 1).trim().toIntOrNull() ?: -1
            }
        }
        return -1
    }

    private fun readBodyBytes(inp: InputStream, contentLen: Int): ByteArray {
        val out = ByteArrayOutputStream(if (contentLen in 1..4_194_304) contentLen else 16_384)
        val buf = ByteArray(16_384)
        if (contentLen >= 0) {
            var rem = contentLen
            while (rem > 0) {
                val n = inp.read(buf, 0, minOf(buf.size, rem))
                if (n <= 0) break
                out.write(buf, 0, n)
                rem -= n
            }
        } else {
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray()
    }

    private fun sendHttpRawRequest(
        cfg: PairedPcConfig,
        method: String,
        pathAndQuery: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: String = "",
        ctx: Context? = null,
        encryptPayload: Boolean = true,
        timeoutMs: Int = 45_000,
    ): Triple<Int, ByteArray, String> {
        var lastIo: IOException? = null
        for (attempt in 0..1) {
            val hadCachedRoute = lastGoodRoute.get() != null
            val (sock, ep) = connectToPc(cfg, ctx)
            try {
                sock.use { s ->
                    s.soTimeout = timeoutMs
                    val key = CryptoHelper.deriveKey(cfg.token)
                    val pathOnly = pathAndQuery.substringBefore('?')
                    val activeCtx = ctx ?: cachedAppCtx
                    val wireBody: ByteArray
                    val nonceB64: String?
                    val tsSecs: Long?
                    if (encryptPayload) {
                        val ts = CryptoHelper.currentUnixSecs()
                        tsSecs = ts
                        if (body.isNotEmpty()) {
                            val aad = CryptoHelper.buildV2Aad(method, pathOnly, ts)
                            val (nonce, cipher) = CryptoHelper.encryptWithAad(key, body, aad)
                            wireBody = cipher
                            nonceB64 = CryptoHelper.encodeNonce(nonce)
                        } else {
                            wireBody = body
                            nonceB64 = CryptoHelper.encodeNonce(CryptoHelper.generateNonce12())
                        }
                    } else {
                        wireBody = body
                        nonceB64 = null
                        tsSecs = null
                    }

                    val hdr = buildString {
                        append("$method $pathAndQuery HTTP/1.1\r\n")
                        append("Host: ${ep.hostHeader()}\r\n")
                        append("Authorization: Bearer ${cfg.token}\r\n")
                        append("Content-Type: $contentType\r\n")
                        append("Content-Length: ${wireBody.size}\r\n")
                        if (nonceB64 != null && tsSecs != null) {
                            append("X-Nens-Enc: aes256gcm-v2\r\n")
                            append("X-Nens-Nonce: $nonceB64\r\n")
                            append("X-Nens-Ts: $tsSecs\r\n")
                        }
                        if (extraHeaders.isNotEmpty()) append(extraHeaders)
                        append("Connection: close\r\n\r\n")
                    }.toByteArray(Charsets.UTF_8)

                    val os = BufferedOutputStream(s.getOutputStream(), 16_384)
                    os.write(hdr)
                    if (wireBody.isNotEmpty()) os.write(wireBody)
                    os.flush()

                    val inp = s.getInputStream().buffered(32_768)
                    val initHdr = readHeaderBlock(inp) ?: throw IOException("Empty response from PC on $pathAndQuery")
                    val status = parseHttpStatusCode(initHdr)
                    val rawBytes = readHttpResponseBodyBytes(inp, initHdr)
                    if (status == 426) {
                        NensLog.w("HTTP", "HTTP 426 Encryption Required on $method $pathOnly via ${ep.routeLabel}")
                        throw IOException("PC requires AES-256-GCM encryption (HTTP 426)")
                    }
                    val plainBytes = try {
                        decryptResponseBody(
                            ctx = activeCtx,
                            key = key,
                            method = method,
                            pathOnly = pathOnly,
                            initHdr = initHdr,
                            rawBytes = rawBytes,
                            requireEnc = encryptPayload,
                        )
                    } catch (t: Throwable) {
                        NensLog.e("Crypto", "Decrypt failed on $method $pathOnly (${ep.routeLabel})", t)
                        throw t
                    }
                    if (plainBytes.size <= 32_768) {
                        val previewTxt = runCatching { plainBytes.toString(Charsets.UTF_8) }.getOrNull()
                        if (previewTxt != null && previewTxt.contains("\"stream_enc_supported\":true")) {
                            peerStreamEncSupported = true
                        }
                    }
                    return Triple(status, plainBytes, ep.routeLabel)
                }
            } catch (io: IOException) {
                lastIo = io
                if (attempt == 0 && hadCachedRoute && !io.message.orEmpty().contains("HTTP 426")) {
                    NensLog.w("HTTP", "Stale route IO failure on ${ep.routeLabel} ($pathAndQuery); clearing cache & retrying", io)
                    clearRouteCache()
                    continue
                }
                throw io
            }
        }
        throw lastIo ?: IOException("Request failed on $pathAndQuery")
    }

    private fun sendHttpRequest(
        cfg: PairedPcConfig,
        method: String,
        pathAndQuery: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: String = "",
        ctx: Context? = null,
    ): Pair<String, String> {
        val (status, bytes, route) = sendHttpRawRequest(
            cfg = cfg,
            method = method,
            pathAndQuery = pathAndQuery,
            contentType = contentType,
            body = body,
            extraHeaders = extraHeaders,
            ctx = ctx,
            encryptPayload = true,
        )
        if (status !in 200..299) {
            val txt = runCatching { bytes.toString(Charsets.UTF_8) }.getOrDefault("")
            val msg = runCatching { JSONObject(txt).optString("error", "") }.getOrDefault("").trim()
            if (msg.isNotEmpty()) {
                error(msg)
            }
            error("PC HTTP $status on $pathAndQuery")
        }
        return bytes.toString(Charsets.UTF_8) to route
    }

    fun sendClipboardTextToPc(
        ctx: Context,
        cfg: PairedPcConfig,
        text: String,
        pin: Boolean = false,
    ): String {
        val obj = JSONObject()
            .put("text", text)
            .put("phone_name", NetworkHelper.deviceName())
        if (pin) obj.put("pin", true)
        val body = obj.toString().toByteArray(Charsets.UTF_8)
        val (_, route) = sendHttpRequest(cfg, "POST", "/clipboard", "application/json", body)
        Prefs.setLastRouteStatus(ctx, "Connected · $route")
        return route
    }

    fun sendClipboardImageToPc(ctx: Context, cfg: PairedPcConfig, uri: Uri): String {
        val (name, _) = resolveUriMeta(ctx, uri)
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Cannot read clipboard image")
        if (bytes.isEmpty()) error("Empty clipboard image")
        val mime = when {
            bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "image/jpeg"
            bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
            else -> "image/png"
        }
        val encName = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        val encPhone = URLEncoder.encode(NetworkHelper.deviceName(ctx), "UTF-8").replace("+", "%20")
        val (_, route) = sendHttpRequest(
            cfg,
            "POST",
            "/clipboard?type=image&name=$encName",
            mime,
            bytes,
            "X-Phone-Name: $encPhone\r\nX-Clipboard-Type: image\r\n",
        )
        Prefs.setLastRouteStatus(ctx, "Connected · $route")
        return route
    }

    fun sendOpenUrlToPc(ctx: Context, cfg: PairedPcConfig, url: String): String {
        val body = JSONObject()
            .put("url", url)
            .put("phone_name", NetworkHelper.deviceName(ctx))
            .toString()
            .toByteArray(Charsets.UTF_8)
        val (_, route) = sendHttpRequest(cfg, "POST", "/open-url", "application/json", body)
        Prefs.setLastRouteStatus(ctx, "Connected · $route")
        return route
    }

    fun sendPhoneNotificationToPc(
        cfg: PairedPcConfig,
        appName: String,
        title: String,
        bodyText: String,
        isCall: Boolean,
        canReply: Boolean = false,
        replyKey: String = "",
        sbnKey: String = "",
        groupKey: String = "",
        messagesJson: JSONArray? = null,
        imageB64: String? = null,
        audioB64: String? = null,
        audioMime: String? = null,
        isVoiceNote: Boolean = false,
        voiceNoteSecs: Int? = null,
    ) {
        val obj = JSONObject()
            .put("phone_name", NetworkHelper.deviceName())
            .put("app_name", appName)
            .put("title", title)
            .put("body", bodyText)
            .put("is_call", isCall)
            .put("can_reply", canReply)
            .put("reply_key", replyKey)
            .put("sbn_key", sbnKey)
            .put("group_key", groupKey)
            .put("is_voice_note", isVoiceNote)
        if (messagesJson != null && messagesJson.length() > 0) {
            obj.put("messages", messagesJson)
        }
        if (!imageB64.isNullOrBlank()) {
            obj.put("image_b64", imageB64)
        }
        if (!audioB64.isNullOrBlank()) {
            obj.put("audio_b64", audioB64)
            if (!audioMime.isNullOrBlank()) {
                obj.put("audio_mime", audioMime)
            }
        }
        if (voiceNoteSecs != null && voiceNoteSecs > 0) {
            obj.put("voice_note_secs", voiceNoteSecs)
        }
        val body = obj.toString().toByteArray(Charsets.UTF_8)
        sendHttpRequest(cfg, "POST", "/phone-notification", "application/json", body)
    }

    fun uploadVoiceMemo(
        ctx: Context,
        cfg: PairedPcConfig,
        file: java.io.File,
        onProgress: (Long, Long, String) -> Unit = { _, _, _ -> },
    ): TransferRecord {
        return file.inputStream().use { inp ->
            sendStreamToPc(ctx, cfg, file.name, file.length(), inp, "voice_shelf", onProgress)
        }
    }

    class TrackpadSocketClient(private val cfg: PairedPcConfig) {
        private val sockLock = Any()
        private val queueLock = Object()
        private val inputGen = AtomicLong(0L)
        private val workerClosed = AtomicBoolean(false)

        @Volatile
        private var sock: Socket? = null
        @Volatile
        private var endpoint: HybridEndpoint? = null
        private var out: BufferedOutputStream? = null
        private var inp: InputStream? = null

        private var pendingMoveDx = 0
        private var pendingMoveDy = 0
        private var pendingMoveAtMs = 0L
        private var pendingScroll = 0
        private var pendingScrollAtMs = 0L
        private var pendingAbsKind: String? = null
        private var pendingAbsNx = 0f
        private var pendingAbsNy = 0f
        private var pendingAbsMonitor = 0
        private var pendingAbsAtMs = 0L
        private val discreteQueue = ArrayDeque<Triple<Long, Long, JSONObject>>()

        private val workerThread = Thread({
            var lastMoveFlushMs = 0L
            while (!workerClosed.get()) {
                var jobGen = 0L
                var jobJson: JSONObject? = null
                var waitForPacingMs = 0L

                synchronized(queueLock) {
                    while (!workerClosed.get()) {
                        val now = SystemClock.elapsedRealtime()
                        if (discreteQueue.isNotEmpty()) {
                            val item = discreteQueue.removeFirst()
                            if (item.first == inputGen.get()) {
                                jobGen = item.first
                                jobJson = item.third
                                break
                            }
                            continue
                        }

                        val hasMove = pendingMoveDx != 0 || pendingMoveDy != 0
                        val hasScroll = pendingScroll != 0
                        val hasAbs = pendingAbsKind != null
                        if (!hasMove && !hasScroll && !hasAbs) {
                            runCatching { queueLock.wait() }
                            continue
                        }

                        // Drop any queued move/scroll/abs_move older than 250ms so lagged inputs never replay
                        if (hasMove && (now - pendingMoveAtMs) > 250L) {
                            pendingMoveDx = 0
                            pendingMoveDy = 0
                            pendingMoveAtMs = 0L
                        }
                        if (hasScroll && (now - pendingScrollAtMs) > 250L) {
                            pendingScroll = 0
                            pendingScrollAtMs = 0L
                        }
                        if (hasAbs && (now - pendingAbsAtMs) > 250L) {
                            pendingAbsKind = null
                            pendingAbsAtMs = 0L
                        }

                        val activeMove = pendingMoveDx != 0 || pendingMoveDy != 0
                        val activeScroll = pendingScroll != 0
                        val activeAbs = pendingAbsKind != null
                        if (!activeMove && !activeScroll && !activeAbs) {
                            continue
                        }

                        val sinceLastFlush = now - lastMoveFlushMs
                        if (sinceLastFlush < 14L) {
                            waitForPacingMs = 14L - sinceLastFlush
                            runCatching { queueLock.wait(waitForPacingMs) }
                            continue
                        }

                        jobGen = inputGen.get()
                        if (activeAbs) {
                            val kind = pendingAbsKind!!
                            val u = pendingAbsNx.coerceIn(0f, 1f).toDouble()
                            val v = pendingAbsNy.coerceIn(0f, 1f).toDouble()
                            val mon = pendingAbsMonitor
                            pendingAbsKind = null
                            jobJson = JSONObject()
                                .put("type", kind)
                                .put("nx", u)
                                .put("ny", v)
                                .put("x", u)
                                .put("y", v)
                                .put("monitor", mon)
                        } else if (activeMove) {
                            val dx = pendingMoveDx
                            val dy = pendingMoveDy
                            pendingMoveDx = 0
                            pendingMoveDy = 0
                            jobJson = JSONObject().put("type", "move").put("dx", dx).put("dy", dy)
                        } else {
                            val sc = pendingScroll
                            pendingScroll = 0
                            jobJson = JSONObject().put("type", "scroll").put("dy", sc)
                        }
                        lastMoveFlushMs = SystemClock.elapsedRealtime()
                        break
                    }
                }

                val payload = jobJson ?: continue
                if (workerClosed.get() || inputGen.get() != jobGen) continue
                sendInputJson(payload, jobGen)
            }
        }, "NensTrackpadTx").apply {
            isDaemon = true
            start()
        }

        fun currentRouteTag(): String =
            shortRouteTag(endpoint?.routeLabel ?: lastConnectedRoute)

        private fun ensureConnected(): Pair<BufferedOutputStream, HybridEndpoint> {
            val curOut = out
            val curEp = endpoint
            val curSock = sock
            if (curOut != null && curEp != null && curSock != null && !curSock.isClosed) {
                return curOut to curEp
            }
            val (s, ep) = connectToPc(cfg, preferLanRetry = true)
            s.tcpNoDelay = true
            s.soTimeout = 2_500
            val bos = BufferedOutputStream(s.getOutputStream(), 8_192)
            sock = s
            endpoint = ep
            out = bos
            inp = s.getInputStream()
            return bos to ep
        }

        private fun sendInputJson(json: JSONObject, expectedGen: Long): Boolean {
            synchronized(sockLock) {
                if (inputGen.get() != expectedGen || workerClosed.get()) return false
                val plainBody = json.toString().toByteArray(Charsets.UTF_8)
                val key = CryptoHelper.deriveKey(cfg.token)
                for (attempt in 0..1) {
                    if (inputGen.get() != expectedGen || workerClosed.get()) return false
                    try {
                        val (bos, ep) = ensureConnected()
                        if (inputGen.get() != expectedGen || workerClosed.get()) {
                            closeLocked()
                            return false
                        }
                        val tsSecs = CryptoHelper.currentUnixSecs()
                        val aad = CryptoHelper.buildV2Aad("POST", "/remote/input", tsSecs)
                        val (nonce, wireBody) = CryptoHelper.encryptWithAad(key, plainBody, aad)
                        val nonceB64 = CryptoHelper.encodeNonce(nonce)
                        val hdr = buildString {
                            append("POST /remote/input HTTP/1.1\r\n")
                            append("Host: ${ep.hostHeader()}\r\n")
                            append("Authorization: Bearer ${cfg.token}\r\n")
                            append("Content-Type: application/json\r\n")
                            append("Content-Length: ${wireBody.size}\r\n")
                            append("X-Nens-Enc: aes256gcm-v2\r\n")
                            append("X-Nens-Nonce: $nonceB64\r\n")
                            append("X-Nens-Ts: $tsSecs\r\n")
                            append("Connection: keep-alive\r\n\r\n")
                        }.toByteArray(Charsets.UTF_8)
                        bos.write(hdr)
                        bos.write(wireBody)
                        bos.flush()
                        drainHttpResponse(inp!!)
                        return true
                    } catch (_: Throwable) {
                        closeLocked()
                        if (attempt == 1 || inputGen.get() != expectedGen) return false
                    }
                }
                return false
            }
        }

        private fun drainHttpResponse(stream: InputStream) {
            val hdrBuf = java.io.ByteArrayOutputStream(256)
            var state = 0
            while (hdrBuf.size() < 8_192) {
                val b = stream.read()
                if (b < 0) error("EOF")
                hdrBuf.write(b)
                state = when (state) {
                    0 -> if (b == '\r'.code) 1 else 0
                    1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                    2 -> if (b == '\r'.code) 3 else 0
                    3 -> if (b == '\n'.code) break else 0
                    else -> 0
                }
            }
            val hdr = String(hdrBuf.toByteArray(), Charsets.UTF_8)
            if (headerHasHttpChunkedTransferEncoding(hdr)) {
                val dechunked = HttpChunkedInputStream(stream)
                val discard = ByteArray(256)
                while (dechunked.read(discard) > 0) {
                    // drain chunked keep-alive response without closing underlying socket
                }
                return
            }
            var cl = 0
            for (l in hdr.lines()) {
                val idx = l.indexOf(':')
                if (idx > 0 && l.substring(0, idx).trim().equals("content-length", ignoreCase = true)) {
                    cl = l.substring(colIndex(l)).trim().toIntOrNull() ?: 0
                }
            }
            var rem = cl
            val discard = ByteArray(256)
            while (rem > 0) {
                val n = stream.read(discard, 0, minOf(rem, discard.size))
                if (n <= 0) error("EOF body")
                rem -= n
            }
        }

        private fun colIndex(line: String): Int = line.indexOf(':') + 1

        private fun enqueueDiscrete(json: JSONObject): Boolean {
            if (workerClosed.get()) return false
            synchronized(queueLock) {
                if (discreteQueue.size >= 24) {
                    discreteQueue.removeFirst()
                }
                discreteQueue.addLast(Triple(inputGen.get(), SystemClock.elapsedRealtime(), json))
                queueLock.notifyAll()
            }
            return true
        }

        fun sendMove(dx: Int, dy: Int): Boolean {
            if (workerClosed.get() || (dx == 0 && dy == 0)) return false
            synchronized(queueLock) {
                pendingMoveDx = (pendingMoveDx + dx).coerceIn(-1200, 1200)
                pendingMoveDy = (pendingMoveDy + dy).coerceIn(-1200, 1200)
                pendingMoveAtMs = SystemClock.elapsedRealtime()
                queueLock.notifyAll()
            }
            return true
        }

        fun sendClick(button: String): Boolean =
            enqueueDiscrete(JSONObject().put("type", "click").put("button", button))

        fun sendMouseDown(button: String = "left"): Boolean =
            enqueueDiscrete(JSONObject().put("type", "mouse_down").put("button", button))

        fun sendMouseUp(button: String = "left"): Boolean =
            enqueueDiscrete(JSONObject().put("type", "mouse_up").put("button", button))

        fun sendAbsTouch(kind: String, nx: Float, ny: Float, monitor: Int = 0): Boolean {
            if (workerClosed.get()) return false
            if (kind == "abs_move") {
                synchronized(queueLock) {
                    pendingAbsKind = kind
                    pendingAbsNx = nx.coerceIn(0f, 1f)
                    pendingAbsNy = ny.coerceIn(0f, 1f)
                    pendingAbsMonitor = monitor
                    pendingAbsAtMs = SystemClock.elapsedRealtime()
                    queueLock.notifyAll()
                }
                return true
            }
            val u = nx.coerceIn(0f, 1f).toDouble()
            val v = ny.coerceIn(0f, 1f).toDouble()
            return enqueueDiscrete(
                JSONObject()
                    .put("type", kind)
                    .put("nx", u)
                    .put("ny", v)
                    .put("x", u)
                    .put("y", v)
                    .put("monitor", monitor)
            )
        }

        fun sendScroll(dy: Int): Boolean {
            if (workerClosed.get() || dy == 0) return false
            synchronized(queueLock) {
                pendingScroll = (pendingScroll + dy).coerceIn(-2400, 2400)
                pendingScrollAtMs = SystemClock.elapsedRealtime()
                queueLock.notifyAll()
            }
            return true
        }

        fun sendKey(key: String): Boolean =
            enqueueDiscrete(JSONObject().put("type", "key").put("key", key))

        fun sendCombo(combo: String): Boolean =
            enqueueDiscrete(JSONObject().put("type", "combo").put("combo", combo))

        fun sendText(text: String): Boolean =
            enqueueDiscrete(JSONObject().put("type", "text").put("text", text))

        fun cancelPendingAndClose() {
            inputGen.incrementAndGet()
            synchronized(queueLock) {
                pendingMoveDx = 0
                pendingMoveDy = 0
                pendingMoveAtMs = 0L
                pendingScroll = 0
                pendingScrollAtMs = 0L
                pendingAbsKind = null
                pendingAbsAtMs = 0L
                discreteQueue.clear()
                queueLock.notifyAll()
            }
            runCatching { sock?.close() }
            synchronized(sockLock) { closeLocked() }
        }

        private fun closeLocked() {
            runCatching { sock?.close() }
            sock = null
            out = null
            inp = null
            endpoint = null
        }

        fun close() {
            workerClosed.set(true)
            cancelPendingAndClose()
            workerThread.interrupt()
        }
    }

    private fun pingSingleHostMs(cfg: PairedPcConfig, host: String, port: Int, routeLabel: String): Long? {
        if (host.isBlank()) return null
        val t0 = SystemClock.elapsedRealtime()
        var s: Socket? = null
        return try {
            s = Socket().apply {
                soTimeout = 1_200
                connect(InetSocketAddress(host, port), 1_200)
            }
            val key = CryptoHelper.deriveKey(cfg.token)
            val ts = CryptoHelper.currentUnixSecs()
            val nonce = CryptoHelper.generateNonce12()
            val hdr = buildString {
                append("GET /ping HTTP/1.1\r\n")
                append("Host: $host:$port\r\n")
                append("Authorization: Bearer ${cfg.token}\r\n")
                append("Content-Length: 0\r\n")
                append("X-Nens-Enc: aes256gcm-v2\r\n")
                append("X-Nens-Nonce: ${CryptoHelper.encodeNonce(nonce)}\r\n")
                append("X-Nens-Ts: $ts\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.UTF_8)
            val os = s.getOutputStream()
            os.write(hdr)
            os.flush()
            val inp = s.getInputStream().buffered(4096)
            val respHdr = readHeaderBlock(inp) ?: return null
            val status = parseHttpStatusCode(respHdr)
            if (status in 200..299) {
                (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
            } else {
                NensLog.w("Benchmark", "$routeLabel returned HTTP $status")
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { s?.close() }
        }
    }

    private fun pingSingleTunnelMs(cfg: PairedPcConfig, tunnelHost: String): Long? {
        if (tunnelHost.isBlank()) return null
        val t0 = SystemClock.elapsedRealtime()
        var s: Socket? = null
        return try {
            s = openTlsSocket(tunnelHost, 443, 1_500).apply {
                soTimeout = 1_500
            }
            val ts = CryptoHelper.currentUnixSecs()
            val nonce = CryptoHelper.generateNonce12()
            val hdr = buildString {
                append("GET /ping HTTP/1.1\r\n")
                append("Host: $tunnelHost\r\n")
                append("Authorization: Bearer ${cfg.token}\r\n")
                append("Content-Length: 0\r\n")
                append("X-Nens-Enc: aes256gcm-v2\r\n")
                append("X-Nens-Nonce: ${CryptoHelper.encodeNonce(nonce)}\r\n")
                append("X-Nens-Ts: $ts\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.UTF_8)
            val os = s.getOutputStream()
            os.write(hdr)
            os.flush()
            val inp = s.getInputStream().buffered(4096)
            val respHdr = readHeaderBlock(inp) ?: return null
            val status = parseHttpStatusCode(respHdr)
            if (status in 200..299) {
                (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
            } else {
                NensLog.w("Benchmark", "Cloudflare returned HTTP $status")
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { s?.close() }
        }
    }

    fun benchmarkAllRoutes(ctx: Context, cfg: PairedPcConfig): RouteBenchmarkResult {
        val usbRef = AtomicReference<Long?>(null)
        val wifiRef = AtomicReference<Long?>(null)
        val tsRef = AtomicReference<Long?>(null)
        val cfRef = AtomicReference<Long?>(null)
        val cellularOnly = NetworkHelper.isCellularOnly(ctx)
        val usbPlugged = NetworkHelper.isUsbPlugged(ctx)
        val tunnelHost = extractTunnelHost(cfg.pcTunnelUrl)

        val latch = java.util.concurrent.CountDownLatch(4)
        Thread({
            if (usbPlugged) {
                usbRef.set(pingSingleHostMs(cfg, "127.0.0.1", cfg.pcPort, "USB ADB"))
            }
            latch.countDown()
        }, "NensBenchUsb").start()
        Thread({
            if (!cellularOnly && cfg.pcLanIp.isNotBlank()) {
                wifiRef.set(pingSingleHostMs(cfg, cfg.pcLanIp.trim(), cfg.pcPort, "Local Wi-Fi"))
            }
            latch.countDown()
        }, "NensBenchWifi").start()
        Thread({
            if (cfg.pcTailscaleIp.isNotBlank()) {
                tsRef.set(pingSingleHostMs(cfg, cfg.pcTailscaleIp.trim(), cfg.pcPort, "Tailscale"))
            }
            latch.countDown()
        }, "NensBenchTs").start()
        Thread({
            if (tunnelHost != null) {
                cfRef.set(pingSingleTunnelMs(cfg, tunnelHost))
            }
            latch.countDown()
        }, "NensBenchCf").start()

        runCatching { latch.await(2_200L, java.util.concurrent.TimeUnit.MILLISECONDS) }
        val usbMs = if (usbPlugged) usbRef.get() else null
        val wifiMs = wifiRef.get()
        val tsMs = tsRef.get()
        val cfMs = cfRef.get()

        val candidates = listOfNotNull(
            usbMs?.let { Triple("USB ADB", ConnectionRoutePref.LOCAL_WIFI, it) },
            wifiMs?.let { Triple("Local Wi-Fi", ConnectionRoutePref.LOCAL_WIFI, it) },
            tsMs?.let { Triple("Tailscale", ConnectionRoutePref.TAILSCALE, it) },
            cfMs?.let { Triple("Cloudflare", ConnectionRoutePref.CLOUDFLARE, it) },
        )
        val fastest = candidates.minByOrNull { it.third }
        return RouteBenchmarkResult(
            usbMs = usbMs,
            wifiMs = wifiMs,
            tailscaleMs = tsMs,
            cloudflareMs = cfMs,
            fastestRoute = fastest?.second,
            fastestLabel = fastest?.first,
            timestampMs = System.currentTimeMillis(),
        )
    }

    fun measurePingMs(ctx: Context, cfg: PairedPcConfig): Pair<String, Long> {
        val t0 = SystemClock.elapsedRealtime()
        val route = try {
            sendHello(ctx, cfg, isPair = false)
        } catch (t: Throwable) {
            NensLog.w("Ping", "Ping failed", t)
            throw t
        }
        val dt = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
        NensLog.i("Ping", "Ping OK route=$route latency=${dt}ms")
        return route to dt
    }

    fun fetchPcRemoteStatus(ctx: Context, cfg: PairedPcConfig): RemotePcStatus {
        val t0 = SystemClock.elapsedRealtime()
        val (respBody, route) = sendHttpRequest(cfg, "GET", "/remote/status", "application/json", ByteArray(0), ctx = ctx)
        val latencyMs = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
        Prefs.setLastRouteStatus(ctx, "Connected · $route (${latencyMs}ms)")
        val o = JSONObject(respBody)
        val pcName = o.optString("pc_name", cfg.pcName).ifBlank { cfg.pcName }
        val tunnelUrl = o.optString("tunnel_url", "").trim()
        val lanIp = o.optString("lan_ip", "").trim()
        val tailscaleIp = o.optString("tailscale_ip", "").trim()
        val port = o.optInt("port", 0)
        val pcMac = WakeOnLanHelper.normalizeMac(o.optString("pc_mac", "")) ?: ""
        Prefs.recordPcSeenNow(ctx)
        Prefs.updatePcNetworkMetadata(
            ctx,
            pcName = pcName,
            lanIp = lanIp,
            tailscaleIp = tailscaleIp,
            tunnelUrl = tunnelUrl,
            port = port,
            pcMac = pcMac,
        )
        val statusResult = MultiTransportEngine.parseRemoteStatusV17Json(
            o = o,
            fallbackPcName = cfg.pcName,
            route = route,
            latencyMs = latencyMs,
            focusParser = ::parseFocusSnapshot,
        ).copy(pcMac = pcMac)
        MyNotchReceiverService.pcFocusDndActive = statusResult.focusDnd
        statusResult.focus?.let { MyNotchReceiverService.updateLatestFocusStatus(it) }
        return statusResult
    }

    fun fetchThisPcRoots(ctx: Context, cfg: PairedPcConfig): ThisPcRootsSnapshot {
        val (status, bytes, route) = sendHttpRawRequest(
            cfg = cfg,
            method = "GET",
            pathAndQuery = "/remote/files/roots",
            contentType = "application/json",
            body = ByteArray(0),
            ctx = ctx,
            encryptPayload = true,
        )
        if (status in 200..299) {
            return ThisPcParser.parseRootsJson(bytes.toString(Charsets.UTF_8), route)
        }
        if (status == 404) {
            val (fbStatus, fbBytes, fbRoute) = sendHttpRawRequest(
                cfg = cfg,
                method = "GET",
                pathAndQuery = "/remote/files?root=this_pc",
                contentType = "application/json",
                body = ByteArray(0),
                ctx = ctx,
                encryptPayload = true,
            )
            if (fbStatus in 200..299) {
                return ThisPcParser.parseRootsJson(fbBytes.toString(Charsets.UTF_8), fbRoute)
            }
            // Legacy PC (< v1.7.0): fall back gracefully to Downloads + Desktop shortcuts
            return ThisPcRootsSnapshot(
                drives = emptyList(),
                quickAccess = listOf(
                    QuickAccessShortcut("downloads", "Downloads", "", true),
                    QuickAccessShortcut("desktop", "Desktop", "", true),
                ),
                route = fbRoute,
            )
        }
        throw ThisPcParser.classifyHttpError(status, bytes.toString(Charsets.UTF_8), "/remote/files/roots")
    }

    fun listPcFiles(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        relPath: String = "",
    ): Pair<List<PcFileEntry>, String> {
        val encRoot = URLEncoder.encode(root, "UTF-8")
        val encPath = URLEncoder.encode(relPath, "UTF-8").replace("+", "%20")
        val pathAndQuery = "/remote/files?root=$encRoot&path=$encPath"
        val (status, respBytes, route) = sendHttpRawRequest(
            cfg = cfg,
            method = "GET",
            pathAndQuery = pathAndQuery,
            contentType = "application/json",
            body = ByteArray(0),
            ctx = ctx,
            encryptPayload = true,
        )
        val respBody = respBytes.toString(Charsets.UTF_8)
        if (status !in 200..299) {
            throw ThisPcParser.classifyHttpError(status, respBody, pathAndQuery)
        }
        return ThisPcParser.parseEntriesJson(respBody) to route
    }

    fun uploadUriToPcFolder(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        relPath: String,
        uri: Uri,
        onProgress: (Long, Long, String) -> Unit,
    ): Pair<String, String> {
        val (rawName, probedSize) = resolveUriMeta(ctx, uri)
        val totalBytes = if (probedSize >= 0L) probedSize else run {
            ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }
        val encRoot = URLEncoder.encode(root, "UTF-8")
        val encPath = URLEncoder.encode(relPath, "UTF-8").replace("+", "%20")
        val encName = URLEncoder.encode(rawName, "UTF-8").replace("+", "%20")
        val pathAndQuery = "/remote/files/upload?root=$encRoot&path=$encPath&name=$encName"

        val useStreamEnc = peerStreamEncSupported ||
            strictEncryptionEnabled ||
            Prefs.isStrictEncryptionEnabled(ctx) ||
            totalBytes > 16L * 1024L * 1024L ||
            totalBytes < 0L

        if (!useStreamEnc && totalBytes in 0L..(16L * 1024L * 1024L)) {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Cannot read selected file")
            onProgress(0L, bytes.size.toLong(), lastConnectedRoute.ifBlank { "Uploading..." })
            val (status, respBytes, route) = sendHttpRawRequest(
                cfg = cfg,
                method = "POST",
                pathAndQuery = pathAndQuery,
                contentType = "application/octet-stream",
                body = bytes,
                extraHeaders = "X-File-Name: $encName\r\n",
                ctx = ctx,
                encryptPayload = true,
                timeoutMs = 60_000,
            )
            val bodyStr = respBytes.toString(Charsets.UTF_8)
            if (status !in 200..299) {
                throw ThisPcParser.classifyHttpError(status, bodyStr, pathAndQuery)
            }
            onProgress(bytes.size.toLong(), bytes.size.toLong(), route)
            val savedAs = runCatching { JSONObject(bodyStr).optString("saved_as", rawName) }
                .getOrDefault(rawName)
                .ifBlank { rawName }
            return savedAs to route
        }

        val encKey = CryptoHelper.deriveKey(cfg.token)
        val input = ctx.contentResolver.openInputStream(uri)
            ?: error("Cannot open selected file for reading")
        input.use { inp ->
            val (sock, ep) = connectToPc(cfg, ctx)
            sock.use { s ->
                s.soTimeout = 90_000
                val os = BufferedOutputStream(s.getOutputStream(), 65_536)
                val ts = CryptoHelper.currentUnixSecs()
                val aad = CryptoHelper.buildV2Aad("POST", "/remote/files/upload", ts)
                val (nonce, _) = CryptoHelper.encryptWithAad(encKey, ByteArray(0), aad)
                val hdr = buildString {
                    append("POST $pathAndQuery HTTP/1.1\r\n")
                    append("Host: ${ep.hostHeader()}\r\n")
                    append("Authorization: Bearer ${cfg.token}\r\n")
                    append("X-File-Name: $encName\r\n")
                    if (totalBytes >= 0L) append("X-File-Size: $totalBytes\r\n")
                    append("Content-Type: application/octet-stream\r\n")
                    append("X-Nens-Stream-Enc: ${CryptoHelper.STREAM_ENC_HEADER_VALUE}\r\n")
                    append("X-Nens-Enc: aes256gcm-v2\r\n")
                    append("X-Nens-Nonce: ${CryptoHelper.encodeNonce(nonce)}\r\n")
                    append("X-Nens-Ts: $ts\r\n")
                    append("Connection: close\r\n\r\n")
                }.toByteArray(Charsets.UTF_8)
                os.write(hdr)

                val buf = ByteArray(65_536)
                var sent = 0L
                var lastUi = 0L
                onProgress(0L, totalBytes.coerceAtLeast(0L), ep.routeLabel)
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    CryptoHelper.writeChunkedFrame(os, encKey, buf, 0, n)
                    sent += n
                    val now = System.currentTimeMillis()
                    if (now - lastUi >= 90L) {
                        lastUi = now
                        onProgress(sent, totalBytes.coerceAtLeast(sent), ep.routeLabel)
                    }
                }
                CryptoHelper.writeChunkedEof(os)
                os.flush()
                onProgress(sent, totalBytes.coerceAtLeast(sent), ep.routeLabel)

                val respInp = s.getInputStream().buffered(8_192)
                val respHdr = readHeaderBlock(respInp) ?: throw IOException("Empty upload response")
                val status = parseHttpStatusCode(respHdr)
                val rawResp = readHttpResponseBodyBytes(respInp, respHdr)
                val plainResp = runCatching {
                    decryptResponseBody(ctx, encKey, "POST", "/remote/files/upload", respHdr, rawResp, false)
                }.getOrDefault(rawResp)
                val bodyStr = plainResp.toString(Charsets.UTF_8)
                if (status !in 200..299) {
                    throw ThisPcParser.classifyHttpError(status, bodyStr, pathAndQuery)
                }
                val savedAs = runCatching { JSONObject(bodyStr).optString("saved_as", rawName) }
                    .getOrDefault(rawName)
                    .ifBlank { rawName }
                return savedAs to ep.routeLabel
            }
        }
    }

    fun createPcFolder(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        relPath: String,
        name: String,
    ): String {
        val body = JSONObject()
            .put("root", root)
            .put("path", relPath)
            .put("name", name)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val (respBody, route) = sendHttpRequest(cfg, "POST", "/remote/files/mkdir", "application/json", body, ctx = ctx)
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "Failed creating folder"))
        }
        return route
    }

    fun renamePcFile(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        relPath: String,
        newName: String,
    ): String {
        val body = JSONObject()
            .put("root", root)
            .put("path", relPath)
            .put("new_name", newName)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val (respBody, route) = sendHttpRequest(cfg, "POST", "/remote/files/rename", "application/json", body, ctx = ctx)
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "Failed renaming item"))
        }
        return route
    }

    fun deletePcFile(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        relPath: String,
    ): String {
        val body = JSONObject()
            .put("root", root)
            .put("path", relPath)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val (respBody, route) = sendHttpRequest(cfg, "POST", "/remote/files/delete", "application/json", body, ctx = ctx)
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "Failed moving item to Recycle Bin"))
        }
        return route
    }

    fun deletePcFilesBatch(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        relPaths: List<String>,
    ): String {
        val arr = JSONArray()
        relPaths.forEach { arr.put(it) }
        val body = JSONObject()
            .put("root", root)
            .put("paths", arr)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val (respBody, route) = sendHttpRequest(cfg, "POST", "/remote/files/delete", "application/json", body, ctx = ctx)
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "Failed batch deleting items"))
        }
        return route
    }

    fun zipPcFilesBatch(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        relPaths: List<String>,
    ): Pair<String, String> {
        val arr = JSONArray()
        relPaths.forEach { arr.put(it) }
        val body = JSONObject()
            .put("root", root)
            .put("paths", arr)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val (respBody, route) = sendHttpRequest(cfg, "POST", "/remote/files/zip", "application/json", body, ctx = ctx)
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "Failed zipping files on PC"))
        }
        return o.optString("path", "Nens_Batch.zip") to route
    }

    fun openPcFileOnPc(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        relPath: String,
    ): String {
        val body = JSONObject()
            .put("root", root)
            .put("path", relPath)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val (respBody, route) = sendHttpRequest(cfg, "POST", "/remote/files/open", "application/json", body, ctx = ctx)
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "Failed opening item on PC"))
        }
        return route
    }

    fun downloadPcFileToDownloads(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        entry: PcFileEntry,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): Pair<Uri?, String> {
        val wantEnc = peerStreamEncSupported || strictEncryptionEnabled || Prefs.isStrictEncryptionEnabled(ctx)
        return try {
            downloadPcFileToDownloadsOnce(ctx, cfg, root, entry, wantEnc, onProgress)
        } catch (err: Throwable) {
            if (!wantEnc && (err.message?.contains(" 426 ") == true)) {
                peerStreamEncSupported = true
                downloadPcFileToDownloadsOnce(ctx, cfg, root, entry, true, onProgress)
            } else {
                throw err
            }
        }
    }

    fun downloadPcFileToCache(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        entry: PcFileEntry,
        cancelFlag: AtomicBoolean? = null,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): Pair<java.io.File, String> {
        val wantEnc = peerStreamEncSupported || strictEncryptionEnabled || Prefs.isStrictEncryptionEnabled(ctx)
        return try {
            downloadPcFileToCacheOnce(ctx, cfg, root, entry, wantEnc, cancelFlag, onProgress)
        } catch (err: Throwable) {
            if (!wantEnc && (err.message?.contains(" 426 ") == true)) {
                peerStreamEncSupported = true
                downloadPcFileToCacheOnce(ctx, cfg, root, entry, true, cancelFlag, onProgress)
            } else {
                throw err
            }
        }
    }

    fun saveCachedFileToDownloads(
        ctx: Context,
        sourceFile: java.io.File,
        entry: PcFileEntry,
        routeLabel: String,
    ): Uri? {
        val (savedUri, destStream) = openDownloadsOutputStream(ctx, entry.name)
        var written = 0L
        try {
            destStream.use { out ->
                sourceFile.inputStream().use { inp ->
                    val buf = ByteArray(65_536)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        written += n
                    }
                    out.flush()
                }
            }
        } catch (t: Throwable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && savedUri != null) {
                runCatching { ctx.contentResolver.delete(savedUri, null, null) }
            }
            throw t
        }
        finalizeDownloadsEntry(ctx, savedUri)
        val rec = TransferRecord(
            direction = "PC -> Phone",
            fileName = entry.name,
            bytes = written,
            route = routeLabel,
            timestampMs = System.currentTimeMillis(),
            uriString = savedUri?.toString(),
        )
        Prefs.appendHistory(ctx, rec)
        return savedUri
    }

    private fun openDownloadsOutputStream(
        ctx: Context,
        fileName: String,
    ): Pair<Uri?, java.io.OutputStream> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cv = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/Nens")
                put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
            }
            val u = ctx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                ?: error("Cannot create Download entry")
            val os = ctx.contentResolver.openOutputStream(u) ?: error("Cannot open Download stream")
            u to os
        } else {
            val dir = java.io.File(
                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                "Nens",
            ).apply { mkdirs() }
            val f = java.io.File(dir, fileName)
            Uri.fromFile(f) to f.outputStream()
        }
    }

    private fun finalizeDownloadsEntry(ctx: Context, savedUri: Uri?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && savedUri != null) {
            val doneCv = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
            }
            ctx.contentResolver.update(savedUri, doneCv, null, null)
        }
    }

    private fun downloadPcFileToDownloadsOnce(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        entry: PcFileEntry,
        useStreamEnc: Boolean,
        onProgress: (Long, Long) -> Unit,
    ): Pair<Uri?, String> {
        val (savedUri, destStream) = openDownloadsOutputStream(ctx, entry.name)
        val (received, routeLabel) = try {
            streamPcFileOnce(
                ctx = ctx,
                cfg = cfg,
                root = root,
                entry = entry,
                useStreamEnc = useStreamEnc,
                cancelFlag = null,
                destStream = destStream,
                onProgress = onProgress,
            )
        } catch (t: Throwable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && savedUri != null) {
                runCatching { ctx.contentResolver.delete(savedUri, null, null) }
            }
            throw t
        }
        finalizeDownloadsEntry(ctx, savedUri)
        val rec = TransferRecord(
            direction = "PC -> Phone",
            fileName = entry.name,
            bytes = received,
            route = routeLabel,
            timestampMs = System.currentTimeMillis(),
            uriString = savedUri?.toString(),
        )
        Prefs.appendHistory(ctx, rec)
        NensLog.i("Download", "Completed ${entry.name} ($received B) via $routeLabel")
        return savedUri to routeLabel
    }

    private fun downloadPcFileToCacheOnce(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        entry: PcFileEntry,
        useStreamEnc: Boolean,
        cancelFlag: AtomicBoolean?,
        onProgress: (Long, Long) -> Unit,
    ): Pair<java.io.File, String> {
        val cacheDir = java.io.File(ctx.cacheDir, "pc_preview_cache").apply { mkdirs() }
        val safeName = entry.name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "preview.bin" }
        val tempFile = java.io.File(cacheDir, "${UUID.randomUUID()}_$safeName")
        val (_, routeLabel) = try {
            streamPcFileOnce(
                ctx = ctx,
                cfg = cfg,
                root = root,
                entry = entry,
                useStreamEnc = useStreamEnc,
                cancelFlag = cancelFlag,
                destStream = tempFile.outputStream(),
                onProgress = onProgress,
            )
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            throw t
        }
        return tempFile to routeLabel
    }

    private fun streamPcFileOnce(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        entry: PcFileEntry,
        useStreamEnc: Boolean,
        cancelFlag: AtomicBoolean?,
        destStream: java.io.OutputStream,
        onProgress: (Long, Long) -> Unit,
    ): Pair<Long, String> {
        if (cancelFlag?.get() == true) {
            runCatching { destStream.close() }
            throw CancellationException("Preview cancelled")
        }
        val encRoot = URLEncoder.encode(root, "UTF-8")
        val encPath = URLEncoder.encode(entry.relPath, "UTF-8").replace("+", "%20")
        val encKey = CryptoHelper.deriveKey(cfg.token)
        val (sock, ep) = connectToPc(cfg, ctx)
        sock.use { s ->
            s.soTimeout = 60_000
            val hdr = buildString {
                append("GET /remote/file?root=$encRoot&path=$encPath HTTP/1.1\r\n")
                append("Host: ${ep.hostHeader()}\r\n")
                append("Authorization: Bearer ${cfg.token}\r\n")
                if (useStreamEnc) {
                    val ts = CryptoHelper.currentUnixSecs()
                    val aad = CryptoHelper.buildV2Aad("GET", "/remote/file", ts)
                    val (nonce, _) = CryptoHelper.encryptWithAad(encKey, ByteArray(0), aad)
                    append("X-Nens-Stream-Enc: ${CryptoHelper.STREAM_ENC_HEADER_VALUE}\r\n")
                    append("X-Nens-Enc: aes256gcm-v2\r\n")
                    append("X-Nens-Nonce: ${CryptoHelper.encodeNonce(nonce)}\r\n")
                    append("X-Nens-Ts: $ts\r\n")
                }
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.UTF_8)
            val os = BufferedOutputStream(s.getOutputStream(), 8_192)
            os.write(hdr)
            os.flush()

            val rawInp = s.getInputStream().buffered(65_536)
            val initHdr = readHeaderBlock(rawInp) ?: error("No file response headers")
            val status = parseHttpStatusCode(initHdr)
            if (status != 200) {
                val statusLine = initHdr.lineSequence().firstOrNull().orEmpty()
                NensLog.e("Download", "Rejected ${entry.relPath} via ${ep.routeLabel}: $statusLine")
                error("PC file download rejected: $statusLine")
            }
            val respChunked = CryptoHelper.headerHasChunkedStreamEnc(initHdr)
            val httpChunked = headerHasHttpChunkedTransferEncoding(initHdr)
            if (respChunked) peerStreamEncSupported = true
            val strict = strictEncryptionEnabled || Prefs.isStrictEncryptionEnabled(ctx)
            if (strict && !respChunked) {
                NensLog.e("Download", "Strict AES-256-GCM chunked stream missing on ${entry.relPath}")
                throw IOException("Strict AES-256-GCM chunked stream required for downloads")
            }
            val httpUnwrapped = unwrapHttpStream(initHdr, rawInp)
            val inp: InputStream = if (respChunked) {
                CryptoHelper.ChunkedAesGcmInputStream(httpUnwrapped, encKey)
            } else {
                httpUnwrapped
            }
            var parsedContentLen: Long? = null
            var parsedUnencSize: Long? = null
            for (line in initHdr.lines()) {
                val col = line.indexOf(':')
                if (col > 0) {
                    val hk = line.substring(0, col).trim()
                    val hv = line.substring(col + 1).trim().toLongOrNull()
                    if (hk.equals("x-nens-unencrypted-size", ignoreCase = true) && hv != null) {
                        parsedUnencSize = hv
                    } else if (hk.equals("content-length", ignoreCase = true) && hv != null) {
                        parsedContentLen = hv
                    }
                }
            }
            val contentLen = parsedUnencSize ?: parsedContentLen ?: entry.size
            NensLog.i("Download", "Streaming ${entry.name} via ${ep.routeLabel} (aesChunked=$respChunked, httpChunked=$httpChunked, expectedPlain=$contentLen)")

            var received = 0L
            try {
                destStream.use { out ->
                    val buf = ByteArray(65_536)
                    var lastUi = 0L
                    while (true) {
                        if (cancelFlag?.get() == true) {
                            throw CancellationException("Preview cancelled")
                        }
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        received += n
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastUi >= 90L) {
                            lastUi = now
                            onProgress(received, contentLen.coerceAtLeast(received))
                        }
                    }
                    out.flush()
                }
            } catch (t: Throwable) {
                NensLog.e("Download", "Stream failed for ${entry.name} via ${ep.routeLabel} after $received B", t)
                throw t
            }
            onProgress(received, contentLen.coerceAtLeast(received))
            return received to ep.routeLabel
        }
    }

    fun sendPcRemoteAction(
        cfg: PairedPcConfig,
        action: String,
        volumePct: Int? = null,
        sessionId: String = "",
        seekMs: Long = 0L,
    ): RemoteActionResult {
        val o = JSONObject().put("action", action)
        if (volumePct != null) o.put("volume", volumePct.coerceIn(0, 100))
        if (sessionId.isNotBlank()) o.put("session_id", sessionId.trim())
        if (seekMs > 0L) o.put("seek_ms", seekMs)
        val (respBody, route) = sendHttpRequest(
            cfg,
            "POST",
            "/remote/action",
            "application/json",
            o.toString().toByteArray(Charsets.UTF_8),
        )
        val r = runCatching { JSONObject(respBody) }.getOrNull()
        val vPct = if (r != null && r.has("volume_pct") && !r.isNull("volume_pct")) {
            r.optInt("volume_pct", -1).takeIf { it in 0..100 }
        } else null
        val mutedVal = if (r != null && r.has("muted") && !r.isNull("muted")) {
            r.optBoolean("muted")
        } else null
        val brVal = if (r != null && r.has("brightness_pct") && !r.isNull("brightness_pct")) {
            r.optInt("brightness_pct", -1).takeIf { it in 0..100 }
        } else null
        return RemoteActionResult(route = route, volumePct = vPct, muted = mutedVal, brightnessPct = brVal)
    }

    fun setBrightness(cfg: PairedPcConfig, pct: Int, ctx: Context? = null): RemoteActionResult {
        val clamped = pct.coerceIn(0, 100)
        val payload = JSONObject()
            .put("action", "brightness")
            .put("brightness", clamped)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val (respBody, route) = sendHttpRequest(
            cfg = cfg,
            method = "POST",
            pathAndQuery = "/remote/brightness",
            contentType = "application/json",
            body = payload,
            ctx = ctx,
        )
        val r = runCatching { JSONObject(respBody) }.getOrNull()
        val brVal = if (r != null && r.has("brightness_pct") && !r.isNull("brightness_pct")) {
            r.optInt("brightness_pct", clamped).coerceIn(0, 100)
        } else clamped
        return RemoteActionResult(route = route, brightnessPct = brVal)
    }

    fun fetchPcScreenshot(
        ctx: Context,
        cfg: PairedPcConfig,
        monitorIndex: Int = 0,
    ): Pair<ByteArray, String> {
        val (status, bytes, route) = sendHttpRawRequest(
            cfg = cfg,
            method = "GET",
            pathAndQuery = "/remote/screenshot?monitor=$monitorIndex&q=88&w=1920",
            contentType = "application/octet-stream",
            body = ByteArray(0),
            ctx = ctx,
            encryptPayload = true,
            timeoutMs = 15_000,
        )
        if (status != 200 || bytes.isEmpty()) error("PC screenshot failed: HTTP $status")
        return bytes to route
    }

    fun fetchMonitors(cfg: PairedPcConfig): List<MonitorInfo> {
        val (respBody, _) = sendHttpRequest(cfg, "GET", "/remote/monitors", "application/json", ByteArray(0))
        val o = JSONObject(respBody)
        val arr: JSONArray = o.optJSONArray("monitors") ?: return emptyList()
        val out = ArrayList<MonitorInfo>(arr.length())
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            out.add(
                MonitorInfo(
                    index = m.optInt("index", i),
                    name = m.optString("name", "Display ${i + 1}"),
                    width = m.optInt("width", 1920),
                    height = m.optInt("height", 1080),
                    primary = m.optBoolean("primary", i == 0),
                )
            )
        }
        return out
    }

    fun checkScreenHealth(cfg: PairedPcConfig): ScreenHealthInfo {
        val (respBody, _) = sendHttpRequest(cfg, "GET", "/remote/screen/health", "application/json", ByteArray(0))
        val o = JSONObject(respBody)
        return ScreenHealthInfo(
            ok = o.optBoolean("ok", false),
            backend = o.optString("backend", "Unknown"),
            monitors = o.optInt("monitors", 1),
            activeStreams = o.optInt("active_streams", 0),
            h264Supported = o.optBoolean("h264_supported", false),
        )
    }

    private class CountingInputStream(
        private val delegate: InputStream,
        private val meter: StreamBandwidthMeter,
        private val onSample: (bytesPerSec: Double, totalBytes: Long) -> Unit,
    ) : InputStream() {
        override fun read(): Int {
            val b = delegate.read()
            if (b >= 0) {
                meter.recordBytes(1)?.let { snap ->
                    onSample(snap.bytesPerSec, snap.totalBytes)
                }
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = delegate.read(b, off, len)
            if (n > 0) {
                meter.recordBytes(n)?.let { snap ->
                    onSample(snap.bytesPerSec, snap.totalBytes)
                }
            }
            return n
        }

        override fun available(): Int = delegate.available()

        override fun close() {
            delegate.close()
        }
    }

    private fun openScreenStreamHttp(
        cfg: PairedPcConfig,
        pathOnly: String,
        queryBuilder: (HybridEndpoint) -> String,
        stopFlag: AtomicBoolean,
        myGlobalGen: Long,
        activeSocketRef: AtomicReference<Socket?>?,
        bandwidthMeter: StreamBandwidthMeter? = null,
        onBandwidth: ((bytesPerSec: Double, totalBytes: Long) -> Unit)? = null,
    ): Triple<Socket, String, Pair<String, InputStream>>? {
        var sock: Socket? = null
        try {
            var wantStreamEnc = peerStreamEncSupported || strictEncryptionEnabled
            val encKey = CryptoHelper.deriveKey(cfg.token)

            for (attempt in 0..1) {
                if (stopFlag.get() || activeStreamGen.get() != myGlobalGen) return null
                val (s, ep) = connectToPc(cfg, preferLanRetry = true)
                sock = s
                s.tcpNoDelay = true
                if (stopFlag.get() || activeStreamGen.get() != myGlobalGen) {
                    runCatching { s.close() }
                    return null
                }
                activeStreamSocket.set(s)
                activeSocketRef?.set(s)
                s.soTimeout = 15_000

                val fullPath = queryBuilder(ep)
                val hdr = buildString {
                    append("GET $fullPath HTTP/1.1\r\n")
                    append("Host: ${ep.hostHeader()}\r\n")
                    append("Authorization: Bearer ${cfg.token}\r\n")
                    if (wantStreamEnc) {
                        val ts = CryptoHelper.currentUnixSecs()
                        val aad = CryptoHelper.buildV2Aad("GET", pathOnly, ts)
                        val (nonce, _) = CryptoHelper.encryptWithAad(encKey, ByteArray(0), aad)
                        append("X-Nens-Stream-Enc: ${CryptoHelper.STREAM_ENC_HEADER_VALUE}\r\n")
                        append("X-Nens-Enc: aes256gcm-v2\r\n")
                        append("X-Nens-Nonce: ${CryptoHelper.encodeNonce(nonce)}\r\n")
                        append("X-Nens-Ts: $ts\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }.toByteArray(Charsets.UTF_8)
                val os = s.getOutputStream()
                os.write(hdr)
                os.flush()

                val rawSockInp = if (bandwidthMeter != null && onBandwidth != null) {
                    CountingInputStream(s.getInputStream(), bandwidthMeter, onBandwidth)
                } else {
                    s.getInputStream()
                }
                val bufInp = rawSockInp.buffered(65_536)
                val hdrBlock = readHeaderBlock(bufInp) ?: error("No stream response")
                val code = parseHttpStatusCode(hdrBlock)
                if (code == 426 && !wantStreamEnc && attempt == 0) {
                    peerStreamEncSupported = true
                    wantStreamEnc = true
                    activeStreamSocket.compareAndSet(s, null)
                    activeSocketRef?.compareAndSet(s, null)
                    runCatching { s.close() }
                    sock = null
                    continue
                }
                if (code == 404) {
                    runCatching { s.close() }
                    throw ScreenEndpointNotFoundException("HTTP 404 on $pathOnly")
                }
                if (code != 200) {
                    error("Stream rejected: ${hdrBlock.lineSequence().firstOrNull().orEmpty()}")
                }
                val respChunked = CryptoHelper.headerHasChunkedStreamEnc(hdrBlock)
                if (respChunked) peerStreamEncSupported = true
                if (strictEncryptionEnabled && !respChunked) {
                    error("Strict AES-256-GCM chunked stream required for screen stream")
                }
                val httpUnwrapped = unwrapHttpStream(hdrBlock, bufInp)
                val inp: InputStream = if (respChunked) {
                    CryptoHelper.ChunkedAesGcmInputStream(httpUnwrapped, encKey)
                } else {
                    httpUnwrapped
                }
                NensLog.i(
                    "ScreenStream",
                    "Started $pathOnly via ${ep.routeLabel} (gen=$myGlobalGen, aesChunked=$respChunked)",
                )
                return Triple(s, ep.routeLabel, hdrBlock to inp)
            }
            return null
        } catch (t: Throwable) {
            activeStreamSocket.compareAndSet(sock, null)
            activeSocketRef?.compareAndSet(sock, null)
            runCatching { sock?.close() }
            throw t
        }
    }

    private class ScreenEndpointNotFoundException(msg: String) : IOException(msg)

    fun streamScreenSmart(
        cfg: PairedPcConfig,
        monitorIndex: Int,
        sharpQuality: Boolean,
        preferMjpeg: Boolean,
        stopFlag: AtomicBoolean,
        activeSocketRef: AtomicReference<Socket?>? = null,
        surfaceProvider: () -> Surface?,
        onVideoSize: (width: Int, height: Int) -> Unit,
        onCodecMode: (isH264: Boolean, routeShort: String, fps: Int) -> Unit,
        onMjpegFrame: (Bitmap) -> Unit,
        onBandwidth: ((bytesPerSec: Double, totalBytes: Long) -> Unit)? = null,
        onError: (String) -> Unit,
        bitratePreset: StreamBitratePreset = StreamBitratePreset.BALANCED,
    ) {
        val myGlobalGen: Long
        synchronized(activeStreamLock) {
            myGlobalGen = activeStreamGen.incrementAndGet()
            runCatching { activeStreamSocket.getAndSet(null)?.close() }
        }
        val bwMeter = if (onBandwidth != null) StreamBandwidthMeter(sampleIntervalMs = 500L) else null
        bwMeter?.reset()

        if (!preferMjpeg) {
            var firstH264Rendered = false
            var sock: Socket? = null
            try {
                val opened = openScreenStreamHttp(
                    cfg = cfg,
                    pathOnly = "/remote/screen/h264",
                    queryBuilder = { ep ->
                        val isCf = ep.routeLabel.contains("Cloudflare", ignoreCase = true)
                        val isTs = ep.routeLabel.contains("Tailscale", ignoreCase = true)
                        val maxFps = when {
                            isCf -> 15
                            isTs -> minOf(30, bitratePreset.maxFps)
                            sharpQuality -> minOf(30, bitratePreset.maxFps)
                            else -> bitratePreset.maxFps
                        }
                        val widthPx = when {
                            isCf -> 854
                            isTs -> minOf(if (sharpQuality) 1280 else 960, bitratePreset.maxWidth)
                            sharpQuality -> maxOf(1440, bitratePreset.maxWidth)
                            else -> bitratePreset.maxWidth
                        }
                        val bitrate = when {
                            isCf -> minOf(800_000, bitratePreset.h264Bitrate)
                            isTs -> minOf(2_500_000, bitratePreset.h264Bitrate)
                            sharpQuality -> maxOf(6_000_000, bitratePreset.h264Bitrate)
                            else -> bitratePreset.h264Bitrate
                        }
                        "/remote/screen/h264?monitor=$monitorIndex&w=$widthPx&max_fps=$maxFps&bitrate=$bitrate"
                    },
                    stopFlag = stopFlag,
                    myGlobalGen = myGlobalGen,
                    activeSocketRef = activeSocketRef,
                    bandwidthMeter = bwMeter,
                    onBandwidth = onBandwidth,
                ) ?: return
                sock = opened.first
                val routeShort = shortRouteTag(opened.second)
                val inp = opened.third.second
                val initialFps = if (routeShort == "CF") 15 else if (sharpQuality || routeShort == "TS") 30 else 60
                onCodecMode(true, routeShort, initialFps)

                H264StreamDecoder.decodeStream(
                    inp = inp,
                    surfaceProvider = surfaceProvider,
                    stopFlag = stopFlag,
                    isStillActive = { activeStreamGen.get() == myGlobalGen },
                    onVideoSize = onVideoSize,
                    onStats = { curFps -> onCodecMode(true, routeShort, curFps) },
                    onFirstFrame = { firstH264Rendered = true },
                )
                return
            } catch (t: Throwable) {
                activeStreamSocket.compareAndSet(sock, null)
                activeSocketRef?.compareAndSet(sock, null)
                runCatching { sock?.close() }
                if (stopFlag.get() || activeStreamGen.get() != myGlobalGen) return
                if (firstH264Rendered) {
                    NensLog.e("ScreenStream", "H.264 stream error", t)
                    onError(t.message ?: "H.264 stream closed")
                    return
                }
                NensLog.w("ScreenStream", "H.264 unavailable/failed before first frame; falling back to MJPEG: ${t.message}")
            } finally {
                activeStreamSocket.compareAndSet(sock, null)
                activeSocketRef?.compareAndSet(sock, null)
                runCatching { sock?.close() }
            }
        }

        if (stopFlag.get() || activeStreamGen.get() != myGlobalGen) return
        val mjpegQ = if (sharpQuality) maxOf(82, bitratePreset.mjpegQuality) else bitratePreset.mjpegQuality
        val mjpegFps = if (sharpQuality) 15 else minOf(22, bitratePreset.maxFps)
        val mjpegW = if (sharpQuality) maxOf(1440, bitratePreset.maxWidth) else bitratePreset.maxWidth
        bwMeter?.reset()
        streamMjpegScreenInternal(
            cfg = cfg,
            monitorIndex = monitorIndex,
            quality = mjpegQ,
            fps = mjpegFps,
            widthPx = mjpegW,
            stopFlag = stopFlag,
            myGlobalGen = myGlobalGen,
            activeSocketRef = activeSocketRef,
            bandwidthMeter = bwMeter,
            onBandwidth = onBandwidth,
            onRouteConnected = { routeShort, effFps -> onCodecMode(false, routeShort, effFps) },
            onFrame = onMjpegFrame,
            onError = onError,
        )
    }

    fun streamMjpegScreen(
        cfg: PairedPcConfig,
        monitorIndex: Int,
        quality: Int,
        fps: Int,
        stopFlag: AtomicBoolean,
        activeSocketRef: AtomicReference<Socket?>? = null,
        widthPx: Int = 960,
        onFrame: (Bitmap) -> Unit,
        onError: (String) -> Unit,
    ) {
        val myGlobalGen: Long
        synchronized(activeStreamLock) {
            myGlobalGen = activeStreamGen.incrementAndGet()
            runCatching { activeStreamSocket.getAndSet(null)?.close() }
        }
        streamMjpegScreenInternal(
            cfg = cfg,
            monitorIndex = monitorIndex,
            quality = quality,
            fps = fps,
            widthPx = widthPx,
            stopFlag = stopFlag,
            myGlobalGen = myGlobalGen,
            activeSocketRef = activeSocketRef,
            onRouteConnected = null,
            onFrame = onFrame,
            onError = onError,
        )
    }

    private fun streamMjpegScreenInternal(
        cfg: PairedPcConfig,
        monitorIndex: Int,
        quality: Int,
        fps: Int,
        widthPx: Int,
        stopFlag: AtomicBoolean,
        myGlobalGen: Long,
        activeSocketRef: AtomicReference<Socket?>?,
        bandwidthMeter: StreamBandwidthMeter? = null,
        onBandwidth: ((bytesPerSec: Double, totalBytes: Long) -> Unit)? = null,
        onRouteConnected: ((routeShort: String, effFps: Int) -> Unit)?,
        onFrame: (Bitmap) -> Unit,
        onError: (String) -> Unit,
    ) {
        var sock: Socket? = null
        try {
            var effFpsFinal = fps.coerceIn(3, 24)
            val opened = openScreenStreamHttp(
                cfg = cfg,
                pathOnly = "/remote/screen",
                queryBuilder = { ep ->
                    val isCf = ep.routeLabel.contains("Cloudflare", ignoreCase = true)
                    val effFps = if (isCf) minOf(fps, 12).coerceIn(3, 15) else fps.coerceIn(3, 24)
                    val effQ = if (isCf) minOf(quality, 55).coerceIn(25, 92) else quality.coerceIn(25, 92)
                    val effW = if (isCf) minOf(widthPx, 854).coerceIn(320, 1920) else widthPx.coerceIn(320, 1920)
                    effFpsFinal = effFps
                    "/remote/screen?monitor=$monitorIndex&quality=$effQ&fps=$effFps&w=$effW"
                },
                stopFlag = stopFlag,
                myGlobalGen = myGlobalGen,
                activeSocketRef = activeSocketRef,
                bandwidthMeter = bandwidthMeter,
                onBandwidth = onBandwidth,
            ) ?: return
            sock = opened.first
            val routeShort = shortRouteTag(opened.second)
            onRouteConnected?.invoke(routeShort, effFpsFinal)
            val inp = opened.third.second

            val jpegBuf = ByteArrayOutputStream(131_072)
            while (!stopFlag.get() && activeStreamGen.get() == myGlobalGen) {
                val partHdr = readHeaderBlock(inp) ?: break
                var len = 0
                for (line in partHdr.lines()) {
                    val col = line.indexOf(':')
                    if (col > 0 && line.substring(0, col).trim().equals("content-length", ignoreCase = true)) {
                        len = line.substring(col + 1).trim().toIntOrNull() ?: 0
                    }
                }
                if (len <= 0 || len > 8_000_000) continue
                jpegBuf.reset()
                val tmp = ByteArray(16_384)
                var rem = len
                while (rem > 0 && !stopFlag.get() && activeStreamGen.get() == myGlobalGen) {
                    val n = inp.read(tmp, 0, minOf(tmp.size, rem))
                    if (n <= 0) {
                        rem = -1
                        break
                    }
                    jpegBuf.write(tmp, 0, n)
                    rem -= n
                }
                if (rem != 0) break
                val raw = jpegBuf.toByteArray()
                val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
                if (bmp != null) {
                    onFrame(bmp)
                }
            }
        } catch (t: Throwable) {
            if (!stopFlag.get() && activeStreamGen.get() == myGlobalGen) {
                NensLog.e("ScreenStream", "Stream error", t)
                onError(t.message ?: "Screen stream closed")
            }
        } finally {
            activeStreamSocket.compareAndSet(sock, null)
            activeSocketRef?.compareAndSet(sock, null)
            runCatching { sock?.close() }
        }
    }

    fun fetchAlbumArt(ctx: Context, cfg: PairedPcConfig, sessionId: String = ""): Bitmap? {
        val q = if (sessionId.isNotBlank()) "?session_id=${URLEncoder.encode(sessionId, "UTF-8")}" else ""
        return runCatching {
            val (status, bytes, _) = sendHttpRawRequest(
                cfg = cfg,
                method = "GET",
                pathAndQuery = "/remote/album-art$q",
                contentType = "application/octet-stream",
                body = ByteArray(0),
                ctx = ctx,
                encryptPayload = true,
                timeoutMs = 5_000,
            )
            if (status == 200 && bytes.isNotEmpty()) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else null
        }.getOrNull()
    }

    fun fetchPcFileThumb(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        relPath: String,
        size: Int = 160,
    ): Bitmap? {
        val clampedSize = size.coerceIn(64, 1280)
        val encRoot = URLEncoder.encode(root, "UTF-8")
        val encPath = URLEncoder.encode(relPath, "UTF-8").replace("+", "%20")
        return runCatching {
            val (status, bytes, _) = sendHttpRawRequest(
                cfg = cfg,
                method = "GET",
                pathAndQuery = "/remote/file-thumb?root=$encRoot&path=$encPath&size=$clampedSize",
                contentType = "application/octet-stream",
                body = ByteArray(0),
                ctx = ctx,
                encryptPayload = true,
                timeoutMs = if (clampedSize > 512) 15_000 else 8_000,
            )
            if (status == 200 && bytes.isNotEmpty()) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else null
        }.getOrNull()
    }

    fun fetchAppVolumes(ctx: Context, cfg: PairedPcConfig): List<AppAudioSessionItem> {
        val (respBody, _) = sendHttpRequest(cfg, "GET", "/remote/app-volumes", "application/json", ByteArray(0), ctx = ctx)
        val o = JSONObject(respBody)
        val arr = o.optJSONArray("apps") ?: return emptyList()
        val out = ArrayList<AppAudioSessionItem>(arr.length())
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            val pid = a.optInt("pid", 0)
            if (pid <= 0) continue
            out.add(
                AppAudioSessionItem(
                    pid = pid,
                    processName = a.optString("process_name", ""),
                    displayName = a.optString("display_name", "App"),
                    volumePct = a.optInt("volume_pct", 100).coerceIn(0, 100),
                    muted = a.optBoolean("muted", false),
                    peakLevel = a.optDouble("peak_level", 0.0).toFloat().coerceIn(0f, 1f),
                )
            )
        }
        return out
    }

    fun setAppVolume(
        cfg: PairedPcConfig,
        pid: Int,
        volumePct: Int? = null,
        muted: Boolean? = null,
    ): Pair<Int, Boolean> {
        val body = JSONObject().put("pid", pid)
        if (volumePct != null) body.put("volume_pct", volumePct.coerceIn(0, 100))
        if (muted != null) body.put("muted", muted)
        val (respBody, _) = sendHttpRequest(
            cfg,
            "POST",
            "/remote/app-volume",
            "application/json",
            body.toString().toByteArray(Charsets.UTF_8),
        )
        val r = JSONObject(respBody)
        return r.optInt("volume_pct", volumePct ?: 100).coerceIn(0, 100) to r.optBoolean("muted", muted ?: false)
    }

    fun fetchAudioOutputs(ctx: Context, cfg: PairedPcConfig): List<AudioOutputDeviceItem> {
        val (respBody, _) = sendHttpRequest(cfg, "GET", "/remote/audio-outputs", "application/json", ByteArray(0), ctx = ctx)
        val o = JSONObject(respBody)
        val arr = o.optJSONArray("outputs") ?: return emptyList()
        val out = ArrayList<AudioOutputDeviceItem>(arr.length())
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            val id = a.optString("id", "").trim()
            if (id.isEmpty()) continue
            out.add(
                AudioOutputDeviceItem(
                    id = id,
                    name = a.optString("name", "Audio Output"),
                    isDefault = a.optBoolean("is_default", false),
                )
            )
        }
        return out
    }

    fun setAudioOutput(cfg: PairedPcConfig, id: String): String {
        val body = JSONObject().put("id", id).toString().toByteArray(Charsets.UTF_8)
        val (respBody, _) = sendHttpRequest(cfg, "POST", "/remote/audio-output", "application/json", body)
        val r = JSONObject(respBody)
        if (!r.optBoolean("ok", false)) {
            error(r.optString("error", "Failed to switch audio output"))
        }
        return r.optString("active_id", id)
    }

    fun parseFocusSnapshot(f: JSONObject): RemoteFocusStatus {
        val chArr = f.optJSONArray("channels") ?: JSONArray()
        val channels = ArrayList<FocusSoundChannel>(chArr.length())
        for (i in 0 until chArr.length()) {
            val c = chArr.optJSONObject(i) ?: continue
            channels.add(
                FocusSoundChannel(
                    id = c.optString("id", ""),
                    label = c.optString("label", c.optString("id", "Sound")),
                    active = c.optBoolean("active", false),
                    volumePct = c.optInt("volume_pct", 70).coerceIn(0, 100),
                )
            )
        }
        val mArr = f.optJSONArray("mixes") ?: JSONArray()
        val mixes = ArrayList<FocusMixPreset>(mArr.length())
        for (i in 0 until mArr.length()) {
            val m = mArr.optJSONObject(i) ?: continue
            val name = m.optString("name", "").trim()
            if (name.isNotEmpty()) mixes.add(FocusMixPreset(name))
        }
        val timerRunning = f.optBoolean("timer_running", false)
        val paused = if (f.has("paused")) f.optBoolean("paused", !timerRunning) else !timerRunning
        return RemoteFocusStatus(
            playing = f.optBoolean("playing", false),
            masterVolumePct = f.optInt("master_volume_pct", 65).coerceIn(0, 100),
            deepFocus = f.optBoolean("deep_focus", false),
            timerRunning = timerRunning,
            isBreak = f.optBoolean("is_break", false),
            remainingSecs = f.optInt("remaining_secs", 1500).coerceAtLeast(0),
            totalSecs = f.optInt("total_secs", 1500).coerceAtLeast(1),
            channels = channels,
            mixes = mixes,
            paused = paused,
            mode = f.optString("mode", "pomodoro").ifBlank { "pomodoro" },
            preset = f.optString("preset", ""),
            presetLabel = f.optString("preset_label", ""),
            updatedAtMs = f.optLong("updated_at_ms", 0L),
        )
    }

    fun fetchFocusStatus(ctx: Context, cfg: PairedPcConfig): RemoteFocusStatus {
        val (respBody, _) = sendHttpRequest(cfg, "GET", "/remote/focus/status", "application/json", ByteArray(0), ctx = ctx)
        val root = JSONObject(respBody)
        val f = root.optJSONObject("focus") ?: JSONObject()
        val parsed = parseFocusSnapshot(f)
        MyNotchReceiverService.pcFocusDndActive = parsed.deepFocus
        MyNotchReceiverService.updateLatestFocusStatus(parsed)
        return parsed
    }

    fun sendFocusAction(cfg: PairedPcConfig, payload: JSONObject): RemoteFocusStatus? {
        val (respBody, _) = sendHttpRequest(
            cfg,
            "POST",
            "/remote/focus/action",
            "application/json",
            payload.toString().toByteArray(Charsets.UTF_8),
        )
        val root = runCatching { JSONObject(respBody) }.getOrNull() ?: return null
        val focus = root.optJSONObject("focus")?.let(::parseFocusSnapshot) ?: return null
        MyNotchReceiverService.pcFocusDndActive = focus.deepFocus
        MyNotchReceiverService.updateLatestFocusStatus(focus)
        return focus
    }

    private fun parseNotesSnapshot(o: JSONObject): RemoteNotesSnapshot {
        val arr = o.optJSONArray("items") ?: JSONArray()
        val items = ArrayList<RemoteNoteItem>(arr.length())
        for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            val id = it.optString("id", "").trim()
            if (id.isEmpty()) continue
            items.add(
                RemoteNoteItem(
                    id = id,
                    text = it.optString("text", ""),
                    checked = it.optBoolean("checked", false),
                    updatedAtMs = it.optLong("updated_at", 0L),
                    deleted = it.optBoolean("deleted", false),
                )
            )
        }
        val delArr = o.optJSONArray("deleted_ids") ?: JSONArray()
        val deletedIds = ArrayList<String>(delArr.length())
        for (i in 0 until delArr.length()) {
            val id = delArr.optString(i, "").trim()
            if (id.isNotEmpty()) deletedIds.add(id)
        }
        return RemoteNotesSnapshot(
            quickNote = o.optString("quick_note", ""),
            quickNoteUpdatedAtMs = o.optLong("quick_note_updated_at", 0L),
            items = items,
            deletedIds = deletedIds,
            updatedAtMs = o.optLong("updated_at", 0L),
        )
    }

    fun fetchNotes(ctx: Context, cfg: PairedPcConfig): Pair<RemoteNotesSnapshot, String> {
        val (respBody, route) = sendHttpRequest(cfg, "GET", "/remote/notes", "application/json", ByteArray(0), ctx = ctx)
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "Failed loading notes"))
        }
        return parseNotesSnapshot(o) to route
    }

    fun syncNotes(ctx: Context, cfg: PairedPcConfig, local: RemoteNotesSnapshot): Pair<RemoteNotesSnapshot, String> {
        val itemsArr = JSONArray()
        local.items.forEach { item ->
            itemsArr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("text", item.text)
                    .put("checked", item.checked)
                    .put("updated_at", item.updatedAtMs)
                    .put("deleted", item.deleted)
            )
        }
        val delArr = JSONArray()
        local.deletedIds.forEach { delArr.put(it) }
        val payload = JSONObject()
            .put("quick_note", local.quickNote)
            .put("quick_note_updated_at", local.quickNoteUpdatedAtMs)
            .put("items", itemsArr)
            .put("deleted_ids", delArr)
            .put("updated_at", local.updatedAtMs)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val (respBody, route) = sendHttpRequest(cfg, "POST", "/remote/notes", "application/json", payload, ctx = ctx)
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "Failed syncing notes"))
        }
        return parseNotesSnapshot(o) to route
    }

    fun fetchSystemStats(ctx: Context, cfg: PairedPcConfig): SystemStatsSnapshot {
        val (respBody, _) = sendHttpRequest(cfg, "GET", "/remote/system-stats", "application/json", ByteArray(0), ctx = ctx)
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "System stats unavailable"))
        }
        val cpuTemp = if (o.has("cpu_temp_c") && !o.isNull("cpu_temp_c")) {
            o.optDouble("cpu_temp_c", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
        } else null
        val gpuTemp = if (o.has("gpu_temp_c") && !o.isNull("gpu_temp_c")) {
            o.optDouble("gpu_temp_c", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
        } else null
        return SystemStatsSnapshot(
            cpuPct = o.optDouble("cpu_pct", 0.0).toFloat().coerceIn(0f, 100f),
            gpuPct = o.optDouble("gpu_pct", 0.0).toFloat().coerceIn(0f, 100f),
            ramUsedGb = o.optDouble("ram_used_gb", 0.0).toFloat().coerceAtLeast(0f),
            ramTotalGb = o.optDouble("ram_total_gb", 0.0).toFloat().coerceAtLeast(0f),
            ramPct = o.optDouble("ram_pct", 0.0).toFloat().coerceIn(0f, 100f),
            cpuTempC = cpuTemp,
            gpuTempC = gpuTemp,
            sampledAtMs = o.optLong("sampled_at_ms", System.currentTimeMillis()),
        )
    }

    fun scheduleShutdownTimer(ctx: Context, cfg: PairedPcConfig, minutes: Int): Pair<Long?, String> {
        val clamped = minutes.coerceIn(1, 480)
        val body = JSONObject()
            .put("minutes", clamped)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val (respBody, route) = sendHttpRequest(cfg, "POST", "/remote/power/shutdown-timer", "application/json", body, ctx = ctx)
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "Failed scheduling shutdown timer"))
        }
        val targetMs = if (o.has("shutdown_target_epoch_ms") && !o.isNull("shutdown_target_epoch_ms")) {
            o.optLong("shutdown_target_epoch_ms", 0L).takeIf { it > 0L }
        } else null
        return targetMs to route
    }

    fun cancelShutdownTimer(ctx: Context, cfg: PairedPcConfig): String {
        val body = JSONObject()
            .put("cancel", true)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val (respBody, route) = sendHttpRequest(cfg, "POST", "/remote/power/shutdown-timer", "application/json", body, ctx = ctx)
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "Failed cancelling shutdown timer"))
        }
        return route
    }

    fun fetchPcClipboardHistory(ctx: Context, cfg: PairedPcConfig): List<RemoteClipboardItem> {
        val (respBody, _) = sendHttpRequest(cfg, "GET", "/remote/clipboard-history", "application/json", ByteArray(0), ctx = ctx)
        val o = JSONObject(respBody)
        val arr = o.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<RemoteClipboardItem>(minOf(arr.length(), 15))
        for (i in 0 until minOf(arr.length(), 15)) {
            val c = arr.optJSONObject(i) ?: continue
            out.add(
                RemoteClipboardItem(
                    id = c.optLong("id", i.toLong()),
                    kind = c.optString("kind", "text"),
                    preview = c.optString("preview", ""),
                    text = c.optString("text", ""),
                    pinned = c.optBoolean("pinned", false),
                    timestampSecs = c.optLong("timestamp_secs", 0L),
                )
            )
        }
        return out
    }

    fun sendFocusGuardAction(ctx: Context, cfg: PairedPcConfig, action: String): String {
        val body = JSONObject().put("action", action).toString().toByteArray(Charsets.UTF_8)
        val (_, route) = sendHttpRequest(cfg, "POST", "/remote/focus-guard/action", "application/json", body, ctx = ctx)
        return route
    }

    fun sendRecorderAction(ctx: Context, cfg: PairedPcConfig, action: String): String {
        val body = JSONObject().put("action", action).toString().toByteArray(Charsets.UTF_8)
        val (_, route) = sendHttpRequest(cfg, "POST", "/remote/recorder/action", "application/json", body, ctx = ctx)
        return route
    }

    fun sendTickerAction(ctx: Context, cfg: PairedPcConfig, action: String, mode: String? = null): String {
        val obj = JSONObject().put("action", action)
        if (!mode.isNullOrBlank()) obj.put("mode", mode)
        val (_, route) = sendHttpRequest(
            cfg,
            "POST",
            "/remote/ticker/action",
            "application/json",
            obj.toString().toByteArray(Charsets.UTF_8),
            ctx = ctx,
        )
        return route
    }

    fun fetchLatestClipboard(ctx: Context, cfg: PairedPcConfig): RemoteClipboardLatest? {
        val (status, respBytes, _) = sendHttpRawRequest(
            cfg = cfg,
            method = "GET",
            pathAndQuery = "/remote/clipboard/latest",
            contentType = "application/json",
            body = ByteArray(0),
            ctx = ctx,
            encryptPayload = true,
        )
        if (status !in 200..299) return null
        val o = JSONObject(respBytes.toString(Charsets.UTF_8))
        return MultiTransportEngine.parseClipboardLatest(o.optJSONObject("clipboard"))
    }

    fun fetchLatestClipboardImage(ctx: Context, cfg: PairedPcConfig, id: Long? = null): ByteArray? {
        val pq = if (id != null && id > 0L) "/remote/clipboard/image?id=$id" else "/remote/clipboard/image"
        val (status, respBytes, _) = sendHttpRawRequest(
            cfg = cfg,
            method = "GET",
            pathAndQuery = pq,
            contentType = "application/json",
            body = ByteArray(0),
            ctx = ctx,
            encryptPayload = true,
            timeoutMs = 20_000,
        )
        return if (status in 200..299 && respBytes.isNotEmpty()) respBytes else null
    }

    fun sendClipboardUndo(ctx: Context, cfg: PairedPcConfig): String {
        val (_, route) = sendHttpRequest(cfg, "POST", "/remote/clipboard/undo", "application/json", ByteArray(0), ctx = ctx)
        return route
    }

    fun sendWebcamFrame(cfg: PairedPcConfig, jpeg: ByteArray) {
        val (status, _, _) = sendHttpRawRequest(
            cfg = cfg,
            method = "POST",
            pathAndQuery = "/remote/webcam-frame",
            contentType = "image/jpeg",
            body = jpeg,
            encryptPayload = true,
            timeoutMs = 3_500,
        )
        if (status != 200) error("Webcam frame rejected: HTTP $status")
    }

    fun openAudioStream(cfg: PairedPcConfig): AudioStreamHandle {
        var wantStreamEnc = peerStreamEncSupported || strictEncryptionEnabled
        val encKey = CryptoHelper.deriveKey(cfg.token)
        for (attempt in 0..1) {
            val (s, ep) = connectToPc(cfg)
            s.soTimeout = 5_000
            val hdr = buildString {
                append("GET /remote/audio/stream?codec=adpcm48 HTTP/1.1\r\n")
                append("Host: ${ep.hostHeader()}\r\n")
                append("Authorization: Bearer ${cfg.token}\r\n")
                if (wantStreamEnc) {
                    val ts = CryptoHelper.currentUnixSecs()
                    val aad = CryptoHelper.buildV2Aad("GET", "/remote/audio/stream", ts)
                    val (nonce, _) = CryptoHelper.encryptWithAad(encKey, ByteArray(0), aad)
                    append("X-Nens-Stream-Enc: ${CryptoHelper.STREAM_ENC_HEADER_VALUE}\r\n")
                    append("X-Nens-Enc: aes256gcm-v2\r\n")
                    append("X-Nens-Nonce: ${CryptoHelper.encodeNonce(nonce)}\r\n")
                    append("X-Nens-Ts: $ts\r\n")
                }
                append("Connection: close\r\n\r\n")
            }.toByteArray(Charsets.UTF_8)
            val os = s.getOutputStream()
            os.write(hdr)
            os.flush()
            val rawInp = s.getInputStream().buffered(8_192)
            val initHdr = readHeaderBlock(rawInp) ?: run {
                runCatching { s.close() }
                error("No audio stream headers")
            }
            val code = parseHttpStatusCode(initHdr)
            if (code == 426 && !wantStreamEnc && attempt == 0) {
                peerStreamEncSupported = true
                wantStreamEnc = true
                runCatching { s.close() }
                continue
            }
            if (code != 200) {
                runCatching { s.close() }
                error("Audio stream rejected: ${initHdr.lineSequence().firstOrNull().orEmpty()}")
            }
            val respChunked = CryptoHelper.headerHasChunkedStreamEnc(initHdr)
            val httpChunked = headerHasHttpChunkedTransferEncoding(initHdr)
            if (respChunked) peerStreamEncSupported = true
            if (strictEncryptionEnabled && !respChunked) {
                runCatching { s.close() }
                error("Strict AES-256-GCM chunked stream required for audio stream")
            }
            val isAdpcm48 = initHdr.contains("adpcm48", ignoreCase = true) ||
                initHdr.contains("audio/nens-adpcm", ignoreCase = true)
            NensLog.i("AudioStream", "Opened via ${ep.routeLabel} (adpcm48=$isAdpcm48, aesChunked=$respChunked, httpChunked=$httpChunked)")
            val httpUnwrapped = unwrapHttpStream(initHdr, rawInp)
            val outStream: InputStream = if (respChunked) {
                CryptoHelper.ChunkedAesGcmInputStream(httpUnwrapped, encKey)
            } else {
                httpUnwrapped
            }
            return AudioStreamHandle(socket = s, input = outStream, isAdpcm48 = isAdpcm48)
        }
        error("Audio stream failed")
    }

    private fun readHeaderBlock(inp: InputStream): String? {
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
}
