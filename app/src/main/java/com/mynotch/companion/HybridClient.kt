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
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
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
)

object HybridClient {
    @Volatile
    var strictEncryptionEnabled: Boolean = false

    @Volatile
    var lastResponseUsedV2: Boolean = false

    @Volatile
    var peerStreamEncSupported: Boolean = false

    @Volatile
    private var cachedAppCtx: Context? = null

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

    fun connectToPc(cfg: PairedPcConfig, ctx: Context? = null): Pair<Socket, HybridEndpoint> {
        if (ctx != null) cachedAppCtx = ctx.applicationContext
        val effectiveCtx = ctx ?: cachedAppCtx
        val cellularOnly = NetworkHelper.isCellularOnly(effectiveCtx)

        val candidates = mutableListOf<Triple<HybridEndpoint, Int, Boolean>>()
        val lanIp = cfg.pcLanIp.trim()
        if (lanIp.isNotEmpty() && !cellularOnly) {
            candidates.add(Triple(HybridEndpoint(lanIp, cfg.pcPort, "Local Wi-Fi", false), 450, false))
        }
        val tunnelHost = extractTunnelHost(cfg.pcTunnelUrl)
        if (tunnelHost != null) {
            candidates.add(Triple(HybridEndpoint(tunnelHost, 443, "Cloudflare 443", true), 3500, true))
        }
        if (cfg.pcTailscaleIp.isNotBlank()) {
            candidates.add(Triple(HybridEndpoint(cfg.pcTailscaleIp.trim(), cfg.pcPort, "Tailscale", false), 7000, false))
        }

        var lastErr: Throwable? = null
        var triedLanDiscovery = false

        // 1) Try Local Wi-Fi IP first (skip immediately on cellular-only connections)
        if (lanIp.isNotEmpty() && !cellularOnly) {
            val sock = Socket()
            try {
                sock.connect(InetSocketAddress(lanIp, cfg.pcPort), 450)
                sock.soTimeout = 45_000
                return sock to HybridEndpoint(lanIp, cfg.pcPort, "Local Wi-Fi", false)
            } catch (t: Throwable) {
                lastErr = t
                runCatching { sock.close() }
            }
        }

        // 2) Auto-discover updated PC LAN IP on Wi-Fi if saved LAN failed/missing
        val localIps = NetworkHelper.detectLocalIps()
        if (!cellularOnly && localIps.lanIp.isNotBlank()) {
            triedLanDiscovery = true
            val found = discoverPcOnLan(cfg.pcPort, 550)
            if (found != null && found.lanIp.isNotBlank() && found.lanIp != lanIp) {
                if (effectiveCtx != null) {
                    Prefs.updatePcNetworkMetadata(
                        effectiveCtx,
                        pcName = found.pcName,
                        lanIp = found.lanIp,
                        tailscaleIp = found.tailscaleIp,
                        tunnelUrl = found.tunnelUrl,
                        pcMac = found.pcMac,
                    )
                }
                val sock = Socket()
                try {
                    sock.connect(InetSocketAddress(found.lanIp, found.port), 600)
                    sock.soTimeout = 45_000
                    return sock to HybridEndpoint(found.lanIp, found.port, "Local Wi-Fi", false)
                } catch (t: Throwable) {
                    lastErr = t
                    runCatching { sock.close() }
                }
            }
        }

        // 3) Failover to Cloudflare 443 (HTTPS) and Tailscale (7000ms)
        for ((ep, timeoutMs, isTls) in candidates) {
            if (!isTls && ep.routeLabel == "Local Wi-Fi") continue
            var s: Socket? = null
            try {
                s = if (isTls) {
                    openTlsSocket(ep.host, ep.port, timeoutMs)
                } else {
                    Socket().apply {
                        connect(InetSocketAddress(ep.host, ep.port), timeoutMs)
                        soTimeout = 45_000
                    }
                }
                return s to ep
            } catch (t: Throwable) {
                lastErr = t
                runCatching { s?.close() }
            }
        }
        val hint = if (triedLanDiscovery) "Wi-Fi/Discovery, Cloudflare 443, and Tailscale" else "Wi-Fi, Cloudflare 443, and Tailscale"
        throw IllegalStateException("PC unreachable via $hint: ${lastErr?.message ?: "no route"}")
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
    ): TransferRecord {
        if (cancelFlag?.get() == true) {
            throw java.util.concurrent.CancellationException("Transfer cancelled")
        }
        val (rawName, probedSize) = resolveUriMeta(ctx, uri)
        val totalBytes = if (probedSize >= 0L) probedSize else run {
            ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }
        val input: InputStream = ctx.contentResolver.openInputStream(uri)
            ?: error("Cannot open selected item for reading")
        return input.use { inp ->
            sendStreamToPc(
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
            throw java.util.concurrent.CancellationException("Transfer cancelled")
        }
        if (!peerStreamEncSupported) {
            runCatching { sendHello(ctx, cfg, isPair = false) }
        }
        if (cancelFlag?.get() == true) {
            throw java.util.concurrent.CancellationException("Transfer cancelled")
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
                        throw java.util.concurrent.CancellationException("Transfer cancelled")
                    }
                    val n = input.read(buf)
                    if (n <= 0) break
                    if (cancelFlag?.get() == true) {
                        throw java.util.concurrent.CancellationException("Transfer cancelled")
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
                    throw java.util.concurrent.CancellationException("Transfer cancelled")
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
                return rec
            }
        } finally {
            activeSocketRef?.compareAndSet(sock, null)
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
        val (sock, ep) = connectToPc(cfg, ctx)
        sock.use { s ->
            s.soTimeout = timeoutMs
            val key = CryptoHelper.deriveKey(cfg.token)
            val pathOnly = pathAndQuery.substringBefore('?')
            val activeCtx = ctx ?: cachedAppCtx
            val strict = strictEncryptionEnabled || (activeCtx != null && Prefs.isStrictEncryptionEnabled(activeCtx))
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
            val initHdr = readHeaderBlock(inp) ?: error("Empty response from PC on $pathAndQuery")
            val status = parseHttpStatusCode(initHdr)
            val cl = parseContentLength(initHdr)
            val rawBytes = readBodyBytes(inp, cl)
            if (status == 426) {
                throw java.io.IOException("PC requires AES-256-GCM encryption (HTTP 426)")
            }
            val parsed = CryptoHelper.parseEncHeadersFromBlock(initHdr)
            val plainBytes = when (parsed?.version) {
                EncProtocolVersion.V2 -> {
                    val rTs = parsed.tsSecs
                        ?: throw java.io.IOException("Missing X-Nens-Ts in aes256gcm-v2 response")
                    if (kotlin.math.abs(CryptoHelper.currentUnixSecs() - rTs) > CryptoHelper.REPLAY_WINDOW_SECS) {
                        throw java.io.IOException("Response timestamp outside ±30s replay window")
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
                        throw java.io.IOException("Strict AES-256-GCM v2 required (PC replied v1)")
                    }
                    lastResponseUsedV2 = false
                    if (rawBytes.isNotEmpty()) {
                        CryptoHelper.decrypt(key, parsed.nonce, rawBytes)
                    } else {
                        rawBytes
                    }
                }
                null -> {
                    if (strict && encryptPayload && pathOnly != "/pair") {
                        throw java.io.IOException("Strict AES-256-GCM v2 required (unencrypted response)")
                    }
                    lastResponseUsedV2 = false
                    rawBytes
                }
            }
            if (plainBytes.size <= 32_768) {
                val previewTxt = runCatching { plainBytes.toString(Charsets.UTF_8) }.getOrNull()
                if (previewTxt != null && previewTxt.contains("\"stream_enc_supported\":true")) {
                    peerStreamEncSupported = true
                }
            }
            return Triple(status, plainBytes, ep.routeLabel)
        }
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
        if (status != 200) {
            error("PC HTTP $status on $pathAndQuery")
        }
        return bytes.toString(Charsets.UTF_8) to route
    }

    fun sendClipboardTextToPc(ctx: Context, cfg: PairedPcConfig, text: String): String {
        val body = JSONObject()
            .put("text", text)
            .put("phone_name", NetworkHelper.deviceName())
            .toString()
            .toByteArray(Charsets.UTF_8)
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
    ) {
        val body = JSONObject()
            .put("phone_name", NetworkHelper.deviceName())
            .put("app_name", appName)
            .put("title", title)
            .put("body", bodyText)
            .put("is_call", isCall)
            .put("can_reply", canReply)
            .put("reply_key", replyKey)
            .toString()
            .toByteArray(Charsets.UTF_8)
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
        private val lock = Any()
        private var sock: Socket? = null
        private var endpoint: HybridEndpoint? = null
        private var out: BufferedOutputStream? = null
        private var inp: InputStream? = null

        private fun ensureConnected(): Pair<BufferedOutputStream, HybridEndpoint> {
            val curOut = out
            val curEp = endpoint
            val curSock = sock
            if (curOut != null && curEp != null && curSock != null && !curSock.isClosed) {
                return curOut to curEp
            }
            val (s, ep) = connectToPc(cfg)
            s.tcpNoDelay = true
            s.soTimeout = 4_000
            val bos = BufferedOutputStream(s.getOutputStream(), 8_192)
            sock = s
            endpoint = ep
            out = bos
            inp = s.getInputStream()
            return bos to ep
        }

        private fun sendInputJson(json: JSONObject): Boolean {
            synchronized(lock) {
                val plainBody = json.toString().toByteArray(Charsets.UTF_8)
                val key = CryptoHelper.deriveKey(cfg.token)
                for (attempt in 0..1) {
                    try {
                        val (bos, ep) = ensureConnected()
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
                        if (attempt == 1) return false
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
            var cl = 0
            for (l in hdr.lines()) {
                val idx = l.indexOf(':')
                if (idx > 0 && l.substring(0, idx).trim().equals("content-length", ignoreCase = true)) {
                    cl = l.substring(idx + 1).trim().toIntOrNull() ?: 0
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

        fun sendMove(dx: Int, dy: Int): Boolean =
            sendInputJson(JSONObject().put("type", "move").put("dx", dx).put("dy", dy))

        fun sendClick(button: String): Boolean =
            sendInputJson(JSONObject().put("type", "click").put("button", button))

        fun sendMouseDown(button: String = "left"): Boolean =
            sendInputJson(JSONObject().put("type", "mouse_down").put("button", button))

        fun sendMouseUp(button: String = "left"): Boolean =
            sendInputJson(JSONObject().put("type", "mouse_up").put("button", button))

        fun sendAbsTouch(kind: String, nx: Float, ny: Float, monitor: Int = 0): Boolean {
            val u = nx.coerceIn(0f, 1f).toDouble()
            val v = ny.coerceIn(0f, 1f).toDouble()
            return sendInputJson(
                JSONObject()
                    .put("type", kind)
                    .put("nx", u)
                    .put("ny", v)
                    .put("x", u)
                    .put("y", v)
                    .put("monitor", monitor)
            )
        }

        fun sendScroll(dy: Int): Boolean =
            sendInputJson(JSONObject().put("type", "scroll").put("dy", dy))

        fun sendKey(key: String): Boolean =
            sendInputJson(JSONObject().put("type", "key").put("key", key))

        fun sendCombo(combo: String): Boolean =
            sendInputJson(JSONObject().put("type", "combo").put("combo", combo))

        fun sendText(text: String): Boolean =
            sendInputJson(JSONObject().put("type", "text").put("text", text))

        private fun closeLocked() {
            runCatching { sock?.close() }
            sock = null
            out = null
            inp = null
            endpoint = null
        }

        fun close() {
            synchronized(lock) { closeLocked() }
        }
    }

    fun measurePingMs(ctx: Context, cfg: PairedPcConfig): Pair<String, Long> {
        val t0 = SystemClock.elapsedRealtime()
        val route = sendHello(ctx, cfg, isPair = false)
        val dt = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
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
        val arr = o.optJSONArray("ambient_rgb")
        val rgb = if (arr != null && arr.length() >= 3) {
            intArrayOf(
                arr.optInt(0, 56).coerceIn(0, 255),
                arr.optInt(1, 189).coerceIn(0, 255),
                arr.optInt(2, 248).coerceIn(0, 255),
            )
        } else {
            intArrayOf(56, 189, 248)
        }
        val sessionsArr = o.optJSONArray("sessions")
        val sessionsList = mutableListOf<MediaSessionItem>()
        if (sessionsArr != null) {
            for (i in 0 until sessionsArr.length()) {
                val s = sessionsArr.optJSONObject(i) ?: continue
                sessionsList.add(
                    MediaSessionItem(
                        sessionId = s.optString("session_id", ""),
                        appLabel = s.optString("app_label", "Player"),
                        title = s.optString("title", ""),
                        artist = s.optString("artist", ""),
                        album = s.optString("album", ""),
                        isPlaying = s.optBoolean("is_playing", false),
                        isActive = s.optBoolean("is_active", false),
                    )
                )
            }
        }
        val focusDnd = o.optBoolean("focus_dnd", false)
        MyNotchReceiverService.pcFocusDndActive = focusDnd
        val brightnessPct = if (o.has("brightness_pct") && !o.isNull("brightness_pct")) {
            o.optInt("brightness_pct", -1).takeIf { it in 0..100 }
        } else null
        return RemotePcStatus(
            pcName = pcName,
            trackTitle = o.optString("track_title", ""),
            trackArtist = o.optString("track_artist", ""),
            isPlaying = o.optBoolean("is_playing", false),
            hasMedia = o.optBoolean("has_media", false),
            volumePct = o.optInt("volume_pct", 50).coerceIn(0, 100),
            muted = o.optBoolean("muted", false),
            routeLabel = route,
            ambientRgb = rgb,
            sessions = sessionsList,
            tunnelUrl = tunnelUrl,
            latencyMs = latencyMs,
            batteryPct = o.optInt("battery_pct", 100).coerceIn(0, 100),
            batteryCharging = o.optBoolean("battery_charging", false),
            hasBattery = o.optBoolean("has_battery", false),
            focusDnd = focusDnd,
            brightnessPct = brightnessPct,
            pcMac = pcMac,
        )
    }

    fun listPcFiles(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        relPath: String = "",
    ): Pair<List<PcFileEntry>, String> {
        val encRoot = URLEncoder.encode(root, "UTF-8")
        val encPath = URLEncoder.encode(relPath, "UTF-8").replace("+", "%20")
        val (respBody, route) = sendHttpRequest(
            cfg,
            "GET",
            "/remote/files?root=$encRoot&path=$encPath",
            "application/json",
            ByteArray(0),
            ctx = ctx,
        )
        val o = JSONObject(respBody)
        if (!o.optBoolean("ok", false)) {
            error(o.optString("error", "Failed listing PC folder"))
        }
        val arr = o.optJSONArray("entries") ?: JSONArray()
        val out = ArrayList<PcFileEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            out.add(
                PcFileEntry(
                    name = e.optString("name", ""),
                    relPath = e.optString("rel_path", ""),
                    size = e.optLong("size", 0L),
                    modifiedSec = e.optLong("modified", 0L),
                    isDir = e.optBoolean("is_dir", false),
                    ext = e.optString("ext", ""),
                )
            )
        }
        return out to route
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
            downloadPcFileOnce(ctx, cfg, root, entry, wantEnc, onProgress)
        } catch (err: Throwable) {
            if (!wantEnc && (err.message?.contains(" 426 ") == true)) {
                peerStreamEncSupported = true
                downloadPcFileOnce(ctx, cfg, root, entry, true, onProgress)
            } else {
                throw err
            }
        }
    }

    private fun downloadPcFileOnce(
        ctx: Context,
        cfg: PairedPcConfig,
        root: String,
        entry: PcFileEntry,
        useStreamEnc: Boolean,
        onProgress: (Long, Long) -> Unit,
    ): Pair<Uri?, String> {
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
                error("PC file download rejected: $statusLine")
            }
            val respChunked = CryptoHelper.headerHasChunkedStreamEnc(initHdr)
            if (respChunked) peerStreamEncSupported = true
            val strict = strictEncryptionEnabled || Prefs.isStrictEncryptionEnabled(ctx)
            if (strict && !respChunked) {
                throw java.io.IOException("Strict AES-256-GCM chunked stream required for downloads")
            }
            val inp: InputStream = if (respChunked) {
                CryptoHelper.ChunkedAesGcmInputStream(rawInp, encKey)
            } else {
                rawInp
            }
            var contentLen = entry.size
            for (line in initHdr.lines()) {
                val col = line.indexOf(':')
                if (col > 0) {
                    val hk = line.substring(0, col).trim()
                    if (hk.equals("content-length", ignoreCase = true) ||
                        hk.equals("x-nens-unencrypted-size", ignoreCase = true)
                    ) {
                        contentLen = line.substring(col + 1).trim().toLongOrNull() ?: entry.size
                    }
                }
            }

            val savedUri: Uri?
            val destStream = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cv = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, entry.name)
                    put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/Nens")
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
                val u = ctx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                    ?: error("Cannot create Download entry")
                savedUri = u
                ctx.contentResolver.openOutputStream(u) ?: error("Cannot open Download stream")
            } else {
                val dir = java.io.File(
                    android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                    "Nens",
                ).apply { mkdirs() }
                val f = java.io.File(dir, entry.name)
                savedUri = Uri.fromFile(f)
                f.outputStream()
            }

            var received = 0L
            destStream.use { out ->
                val buf = ByteArray(65_536)
                var lastUi = 0L
                while (true) {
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && savedUri != null) {
                val doneCv = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                }
                ctx.contentResolver.update(savedUri, doneCv, null, null)
            }
            onProgress(received, contentLen.coerceAtLeast(received))
            val rec = TransferRecord(
                direction = "PC -> Phone",
                fileName = entry.name,
                bytes = received,
                route = ep.routeLabel,
                timestampMs = System.currentTimeMillis(),
                uriString = savedUri?.toString(),
            )
            Prefs.appendHistory(ctx, rec)
            return savedUri to ep.routeLabel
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
        var sock: Socket? = null
        try {
            var wantStreamEnc = peerStreamEncSupported || strictEncryptionEnabled
            val encKey = CryptoHelper.deriveKey(cfg.token)
            val path = "/remote/screen?monitor=$monitorIndex&quality=${quality.coerceIn(25, 92)}&fps=${fps.coerceIn(3, 30)}&w=${widthPx.coerceIn(320, 1920)}"

            var initHdr = ""
            var rawInp: InputStream? = null
            for (attempt in 0..1) {
                val (s, ep) = connectToPc(cfg)
                sock = s
                activeSocketRef?.set(s)
                if (stopFlag.get()) {
                    runCatching { s.close() }
                    return
                }
                s.soTimeout = 10_000
                val hdr = buildString {
                    append("GET $path HTTP/1.1\r\n")
                    append("Host: ${ep.hostHeader()}\r\n")
                    append("Authorization: Bearer ${cfg.token}\r\n")
                    if (wantStreamEnc) {
                        val ts = CryptoHelper.currentUnixSecs()
                        val aad = CryptoHelper.buildV2Aad("GET", "/remote/screen", ts)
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

                val bufInp = s.getInputStream().buffered(65_536)
                val hdrBlock = readHeaderBlock(bufInp) ?: error("No stream response")
                val code = parseHttpStatusCode(hdrBlock)
                if (code == 426 && !wantStreamEnc && attempt == 0) {
                    peerStreamEncSupported = true
                    wantStreamEnc = true
                    runCatching { s.close() }
                    sock = null
                    continue
                }
                if (code != 200) {
                    error("Stream rejected: ${hdrBlock.lineSequence().firstOrNull().orEmpty()}")
                }
                initHdr = hdrBlock
                rawInp = bufInp
                break
            }
            val respStream = rawInp ?: error("No stream response")
            val respChunked = CryptoHelper.headerHasChunkedStreamEnc(initHdr)
            if (respChunked) peerStreamEncSupported = true
            if (strictEncryptionEnabled && !respChunked) {
                error("Strict AES-256-GCM chunked stream required for screen stream")
            }
            val inp: InputStream = if (respChunked) {
                CryptoHelper.ChunkedAesGcmInputStream(respStream, encKey)
            } else {
                respStream
            }
            val jpegBuf = ByteArrayOutputStream(131_072)
            while (!stopFlag.get()) {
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
                while (rem > 0 && !stopFlag.get()) {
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
            if (!stopFlag.get()) {
                onError(t.message ?: "Screen stream closed")
            }
        } finally {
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
        val encRoot = URLEncoder.encode(root, "UTF-8")
        val encPath = URLEncoder.encode(relPath, "UTF-8").replace("+", "%20")
        return runCatching {
            val (status, bytes, _) = sendHttpRawRequest(
                cfg = cfg,
                method = "GET",
                pathAndQuery = "/remote/file-thumb?root=$encRoot&path=$encPath&size=${size.coerceIn(64, 512)}",
                contentType = "application/octet-stream",
                body = ByteArray(0),
                ctx = ctx,
                encryptPayload = true,
                timeoutMs = 8_000,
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

    fun fetchFocusStatus(ctx: Context, cfg: PairedPcConfig): RemoteFocusStatus {
        val (respBody, _) = sendHttpRequest(cfg, "GET", "/remote/focus/status", "application/json", ByteArray(0), ctx = ctx)
        val root = JSONObject(respBody)
        val f = root.optJSONObject("focus") ?: JSONObject()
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
        return RemoteFocusStatus(
            playing = f.optBoolean("playing", false),
            masterVolumePct = f.optInt("master_volume_pct", 65).coerceIn(0, 100),
            deepFocus = f.optBoolean("deep_focus", false),
            timerRunning = f.optBoolean("timer_running", false),
            isBreak = f.optBoolean("is_break", false),
            remainingSecs = f.optInt("remaining_secs", 1500).coerceAtLeast(0),
            totalSecs = f.optInt("total_secs", 1500).coerceAtLeast(1),
            channels = channels,
            mixes = mixes,
        )
    }

    fun sendFocusAction(cfg: PairedPcConfig, payload: JSONObject) {
        sendHttpRequest(
            cfg,
            "POST",
            "/remote/focus/action",
            "application/json",
            payload.toString().toByteArray(Charsets.UTF_8),
        )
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
            if (respChunked) peerStreamEncSupported = true
            if (strictEncryptionEnabled && !respChunked) {
                runCatching { s.close() }
                error("Strict AES-256-GCM chunked stream required for audio stream")
            }
            val isAdpcm48 = initHdr.contains("adpcm48", ignoreCase = true) ||
                initHdr.contains("audio/nens-adpcm", ignoreCase = true)
            val outStream: InputStream = if (respChunked) {
                CryptoHelper.ChunkedAesGcmInputStream(rawInp, encKey)
            } else {
                rawInp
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
