package com.mynotch.companion

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Thread-safe, redacted in-memory ring-buffer diagnostic logger.
 * Never persists or exports bearer tokens, pairing secrets, or raw cryptographic keys.
 */
object NensLog {
    private const val TAG = "NensDiag"
    private const val MAX_ENTRIES = 800

    private val lock = Any()
    private val ring = ArrayDeque<String>(MAX_ENTRIES)
    private val timeFmt = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }
    private val fileStampFmt = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    }

    private val bearerRegex = Regex("""(?i)(Bearer\s+)[A-Za-z0-9._~+/=-]+""")
    private val headerSecretRegex = Regex("""(?im)^((?:authorization|x-notch-token|x-nens-nonce)\s*:\s*).*$""")
    private val jsonSecretRegex = Regex("""(?i)("?(?:token|pair_token|api_key|secret)"?\s*:\s*")[^"]*(")""")
    private val querySecretRegex = Regex("""(?i)([?&](?:token|key|secret)=)[^&\s]+""")
    private val longHexRegex = Regex("""\b[0-9a-fA-F]{32,}\b""")
    private val googleKeyRegex = Regex("""\bAIza[0-9A-Za-z_-]{20,}\b""")

    fun redact(raw: String): String {
        var s = raw
        s = bearerRegex.replace(s, "$1[REDACTED]")
        s = headerSecretRegex.replace(s, "$1[REDACTED]")
        s = jsonSecretRegex.replace(s, "$1[REDACTED]$2")
        s = querySecretRegex.replace(s, "$1[REDACTED]")
        s = googleKeyRegex.replace(s, "[REDACTED_KEY]")
        s = longHexRegex.replace(s) { m ->
            if (m.value.length == 64) "[REDACTED_64HEX]" else "[REDACTED_HEX]"
        }
        return s
    }

    private fun append(level: String, category: String, msg: String) {
        val ts = timeFmt.get()!!.format(Date())
        val clean = redact(msg).replace('\r', ' ').replace('\n', ' ')
        val line = "$ts [$level/$category] $clean"
        synchronized(lock) {
            if (ring.size >= MAX_ENTRIES) {
                ring.removeFirst()
            }
            ring.addLast(line)
        }
    }

    fun i(category: String, msg: String) {
        append("I", category, msg)
        Log.i(TAG, "[$category] ${redact(msg)}")
    }

    fun w(category: String, msg: String, err: Throwable? = null) {
        val full = if (err != null) "$msg (${err.javaClass.simpleName}: ${err.message})" else msg
        append("W", category, full)
        Log.w(TAG, "[$category] ${redact(full)}")
    }

    fun e(category: String, msg: String, err: Throwable? = null) {
        val full = if (err != null) "$msg (${err.javaClass.simpleName}: ${err.message})" else msg
        append("E", category, full)
        Log.e(TAG, "[$category] ${redact(full)}")
    }

    fun entryCount(): Int = synchronized(lock) { ring.size }

    fun snapshotLines(): List<String> = synchronized(lock) { ring.toList() }

    fun buildReport(ctx: Context): String {
        val appCtx = ctx.applicationContext
        val verName = UpdateChecker.currentVersionName(appCtx)
        val verCode = runCatching {
            val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.packageManager.getPackageInfo(
                    appCtx.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                appCtx.packageManager.getPackageInfo(appCtx.packageName, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
        }.getOrDefault(0L)

        val cfg = Prefs.getPairedPc(appCtx)
        val ips = NetworkHelper.detectLocalIps()
        val tailscaleVpn = NetworkHelper.isTailscaleVpnActive(appCtx)
        val cellularOnly = NetworkHelper.isCellularOnly(appCtx)
        val captive = NetworkHelper.isCaptivePortalOrUnvalidatedWifi(appCtx)
        val strict = Prefs.isStrictEncryptionEnabled(appCtx)
        val history = Prefs.getHistory(appCtx).take(15)
        val queue = TransferQueueManager.items.value
        val lines = snapshotLines()

        return buildString(8192) {
            appendLine("=== Nens Companion Diagnostic Report ===")
            appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())}")
            appendLine("App: $verName (code=$verCode)")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
            appendLine()
            appendLine("--- Network & Route State ---")
            appendLine("local_lan_present=${ips.lanIp.isNotBlank()} local_tailscale_vpn_active=$tailscaleVpn")
            appendLine("cellular_only=$cellularOnly captive_portal=$captive")
            appendLine("last_route_status=${redact(Prefs.getLastRouteStatus(appCtx))}")
            appendLine("last_good_route=${Prefs.getLastGoodRoute(appCtx) ?: "none"}")
            appendLine("last_route_diag=${redact(HybridClient.lastRouteDiagnostic.ifBlank { Prefs.getLastRouteDiagnostic(appCtx) })}")
            appendLine()
            appendLine("--- Paired PC Config (Redacted) ---")
            if (cfg == null) {
                appendLine("paired=false")
            } else {
                appendLine("paired=true pc_name=${redact(cfg.pcName)} port=${cfg.pcPort}")
                appendLine("has_lan_ip=${cfg.pcLanIp.isNotBlank()} has_tailscale_ip=${cfg.pcTailscaleIp.isNotBlank()} has_tunnel_url=${cfg.pcTunnelUrl.isNotBlank()}")
                appendLine("strict_encryption=$strict last_response_v2=${HybridClient.lastResponseUsedV2} peer_stream_enc=${HybridClient.peerStreamEncSupported}")
            }
            appendLine()
            appendLine("--- Active Transfer Queue (${queue.size}) ---")
            for (q in queue) {
                appendLine("• [${q.status}] ${redact(q.fileName)} ${q.bytesSent}/${q.totalBytes}B attempts=${q.attempts} route=${q.routeLabel} err=${redact(q.errorMsg.orEmpty())}")
            }
            appendLine()
            appendLine("--- Recent Transfers (${history.size}) ---")
            for (h in history) {
                appendLine("• ${h.direction} | ${redact(h.fileName)} | ${h.bytes}B | ${h.route}")
            }
            appendLine()
            appendLine("--- Diagnostic Ring Buffer (${lines.size} entries) ---")
            if (lines.isEmpty()) {
                appendLine("(no diagnostic events recorded yet)")
            } else {
                for (l in lines) {
                    appendLine(l)
                }
            }
        }
    }

    fun exportLogFile(ctx: Context): Pair<File, Uri> {
        val appCtx = ctx.applicationContext
        val dir = File(appCtx.cacheDir, "logs").apply { mkdirs() }
        // Keep only the 3 most recent exported log files
        dir.listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?.drop(2)
            ?.forEach { runCatching { it.delete() } }

        val stamp = fileStampFmt.get()!!.format(Date())
        val file = File(dir, "nens_companion_$stamp.log")
        val content = buildReport(appCtx)
        file.writeText(content, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", file)
        return file to uri
    }
}
