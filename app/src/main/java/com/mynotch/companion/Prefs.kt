package com.mynotch.companion

import android.annotation.SuppressLint
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class PairedPcConfig(
    val pcName: String,
    val pcLanIp: String,
    val pcTailscaleIp: String,
    val pcPort: Int,
    val token: String,
    val localListenPort: Int = 47821,
    val pcTunnelUrl: String = "",
    val pcMac: String = "",
)

data class TransferRecord(
    val direction: String, // "PC -> Phone" or "Phone -> PC"
    val fileName: String,
    val bytes: Long,
    val route: String,
    val timestampMs: Long,
    val uriString: String? = null,
    val mimeType: String? = null,
)

data class PinnedSnippet(
    val id: String,
    val text: String,
    val source: String = "Phone",
    val createdMs: Long = System.currentTimeMillis(),
)

enum class StreamBitratePreset(
    val key: String,
    val label: String,
    val estimateLabel: String,
    val h264Bitrate: Int,
    val mjpegQuality: Int,
    val maxWidth: Int,
    val maxFps: Int,
) {
    LOW("low", "Low", "Low ~300 KB/s", 1_500_000, 42, 854, 30),
    BALANCED("balanced", "Balanced", "Balanced ~800 KB/s", 4_000_000, 62, 1080, 60),
    ULTRA("ultra", "Ultra", "Ultra ~2 MB/s", 8_000_000, 84, 1440, 60),
    ;

    companion object {
        fun fromKey(k: String?): StreamBitratePreset =
            entries.firstOrNull { it.key.equals(k?.trim(), ignoreCase = true) } ?: BALANCED
    }
}

object Prefs {
    private const val PREF_NAME = "mynotch_companion_prefs"
    private const val KEY_PC_JSON = "paired_pc_json"
    private const val KEY_PAIRED_PCS_JSON = "paired_pcs_list_json"
    private const val KEY_ACTIVE_PC_TOKEN = "active_paired_pc_token"
    private const val KEY_HISTORY = "transfer_history_json"
    private const val KEY_LAST_ROUTE = "last_route_status"
    private const val KEY_NOTIF_FORWARD = "notif_forward_enabled"
    private const val KEY_MUTED_PKGS = "muted_notif_packages"
    private const val KEY_AUTO_CLIP_SYNC = "auto_clipboard_sync_enabled"
    private const val KEY_LAST_CLIP_HASH = "last_synced_clip_hash"
    private const val KEY_LAST_PC_CLIP_HASH = "last_pc_clip_hash"
    private const val KEY_LAST_PC_CLIP_TS = "last_pc_clip_ts_ms"
    private const val KEY_LAST_PC_CLIP_IS_IMG = "last_pc_clip_is_img"
    private const val KEY_TRACKPAD_SENS = "trackpad_sensitivity"
    private const val KEY_DIRECT_TOUCH = "trackpad_direct_touch"
    private const val KEY_SCREEN_QUALITY = "live_screen_quality"
    private const val KEY_STREAM_SHARP = "live_stream_sharp"
    private const val KEY_STREAM_PREFER_MJPEG = "live_stream_prefer_mjpeg"
    private const val KEY_AUTO_SCREENSHOT_SYNC = "auto_screenshot_sync_enabled"
    private const val KEY_LAST_SCREENSHOT_ID = "last_synced_screenshot_id"
    private const val KEY_PC_BATTERY_ALERTS = "pc_battery_alerts_enabled"
    private const val KEY_LAST_SEEN_PC_MS = "last_seen_pc_epoch_ms"
    private const val KEY_STRICT_ENCRYPTION = "strict_encryption_enabled"
    private const val KEY_APP_LANGUAGE = "app_language"
    private const val KEY_LAST_GOOD_ROUTE = "last_good_route_key"
    private const val KEY_LAST_GOOD_ROUTE_TS = "last_good_route_ts_ms"
    private const val KEY_LAST_ROUTE_DIAG = "last_route_diagnostic"
    private const val KEY_NOTES_CACHE_PREFIX = "notes_cache_v1_"
    private const val KEY_NOTES_DIRTY_PREFIX = "notes_dirty_v1_"
    private const val KEY_PREFERRED_ROUTE = "preferred_connection_route"
    private const val KEY_MEDIA_NOTIF_ENABLED = "pc_media_notification_enabled"
    private const val KEY_STREAM_BITRATE_PRESET = "live_stream_bitrate_preset"
    private const val KEY_PINNED_SNIPPETS = "pinned_snippets_vault_json"

    private fun serializePc(cfg: PairedPcConfig): JSONObject {
        val normMac = WakeOnLanHelper.normalizeMac(cfg.pcMac) ?: cfg.pcMac.trim()
        return JSONObject()
            .put("pc_name", cfg.pcName)
            .put("lan_ip", cfg.pcLanIp)
            .put("tailscale_ip", cfg.pcTailscaleIp)
            .put("port", cfg.pcPort)
            .put("token", cfg.token)
            .put("local_listen_port", cfg.localListenPort)
            .put("tunnel_url", cfg.pcTunnelUrl)
            .put("pc_mac", normMac)
    }

    private fun parsePc(o: JSONObject): PairedPcConfig? {
        val tok = o.optString("token", "")
        if (tok.isBlank()) return null
        return PairedPcConfig(
            pcName = o.optString("pc_name", "PC").ifBlank { "PC" },
            pcLanIp = o.optString("lan_ip", ""),
            pcTailscaleIp = o.optString("tailscale_ip", ""),
            pcPort = o.optInt("port", 47821).coerceIn(1024, 65535),
            token = tok,
            localListenPort = o.optInt("local_listen_port", 47821).coerceIn(1024, 65535),
            pcTunnelUrl = o.optString("tunnel_url", ""),
            pcMac = WakeOnLanHelper.normalizeMac(o.optString("pc_mac", "")) ?: "",
        )
    }

    @SuppressLint("ApplySharedPref")
    private fun persistPcListAndActive(ctx: Context, list: List<PairedPcConfig>, activeToken: String?) {
        val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray()
        list.forEach { arr.put(serializePc(it)) }
        val active = list.firstOrNull { it.token == activeToken } ?: list.firstOrNull()
        val ed = sp.edit().putString(KEY_PAIRED_PCS_JSON, arr.toString())
        if (active != null) {
            ed.putString(KEY_ACTIVE_PC_TOKEN, active.token)
            ed.putString(KEY_PC_JSON, serializePc(active).toString())
        } else {
            ed.remove(KEY_ACTIVE_PC_TOKEN)
            ed.remove(KEY_PC_JSON)
        }
        ed.commit()
    }

    fun getPairedPcs(ctx: Context): List<PairedPcConfig> {
        val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val rawArr = sp.getString(KEY_PAIRED_PCS_JSON, null)
        if (!rawArr.isNullOrBlank()) {
            val parsed = runCatching {
                val arr = JSONArray(rawArr)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let(::parsePc)?.let(::add)
                    }
                }
            }.getOrDefault(emptyList())
            if (parsed.isNotEmpty()) return parsed
        }
        // Migrate legacy single paired_pc_json automatically
        val legacyRaw = sp.getString(KEY_PC_JSON, null) ?: return emptyList()
        val legacy = runCatching { parsePc(JSONObject(legacyRaw)) }.getOrNull() ?: return emptyList()
        persistPcListAndActive(ctx, listOf(legacy), legacy.token)
        return listOf(legacy)
    }

    @SuppressLint("ApplySharedPref")
    fun savePairedPc(ctx: Context, cfg: PairedPcConfig) {
        val normMac = WakeOnLanHelper.normalizeMac(cfg.pcMac) ?: cfg.pcMac.trim()
        val normalized = cfg.copy(pcMac = normMac)
        val list = getPairedPcs(ctx).toMutableList()
        val idx = list.indexOfFirst { existing ->
            existing.token == normalized.token ||
                (normMac.isNotEmpty() && existing.pcMac.equals(normMac, ignoreCase = true))
        }
        if (idx >= 0) {
            list[idx] = normalized
        } else {
            list.add(normalized)
        }
        persistPcListAndActive(ctx, list, normalized.token)
    }

    fun getPairedPc(ctx: Context): PairedPcConfig? {
        val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val list = getPairedPcs(ctx)
        if (list.isEmpty()) return null
        val activeTok = sp.getString(KEY_ACTIVE_PC_TOKEN, null)
        return list.firstOrNull { it.token == activeTok } ?: list.first()
    }

    fun setActivePc(ctx: Context, token: String): PairedPcConfig? {
        val list = getPairedPcs(ctx)
        val match = list.firstOrNull { it.token == token } ?: return null
        persistPcListAndActive(ctx, list, match.token)
        return match
    }

    fun removePairedPc(ctx: Context, token: String): PairedPcConfig? {
        val list = getPairedPcs(ctx).filterNot { it.token == token }
        val next = list.firstOrNull()
        persistPcListAndActive(ctx, list, next?.token)
        if (next == null) {
            ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LAST_ROUTE)
                .remove(KEY_LAST_SEEN_PC_MS)
                .commit()
        }
        return next
    }

    @SuppressLint("ApplySharedPref")
    fun clearPairedPc(ctx: Context) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PC_JSON)
            .remove(KEY_PAIRED_PCS_JSON)
            .remove(KEY_ACTIVE_PC_TOKEN)
            .remove(KEY_LAST_ROUTE)
            .remove(KEY_LAST_SEEN_PC_MS)
            .commit()
    }

    fun setLastRouteStatus(ctx: Context, label: String) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_ROUTE, label)
            .apply()
    }

    fun getLastRouteStatus(ctx: Context): String {
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_ROUTE, "Checking...") ?: "Checking..."
    }

    fun setLastGoodRoute(ctx: Context, routeLabel: String) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_GOOD_ROUTE, routeLabel)
            .putLong(KEY_LAST_GOOD_ROUTE_TS, System.currentTimeMillis())
            .apply()
    }

    fun getLastGoodRoute(ctx: Context, maxAgeMs: Long = 300_000L): String? {
        val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val route = sp.getString(KEY_LAST_GOOD_ROUTE, null)?.takeIf { it.isNotBlank() } ?: return null
        val ts = sp.getLong(KEY_LAST_GOOD_ROUTE_TS, 0L)
        if (ts <= 0L || (System.currentTimeMillis() - ts) > maxAgeMs) return null
        return route
    }

    fun setLastRouteDiagnostic(ctx: Context, diag: String) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_ROUTE_DIAG, diag)
            .apply()
    }

    fun getLastRouteDiagnostic(ctx: Context): String {
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_ROUTE_DIAG, "") ?: ""
    }

    fun appendHistory(ctx: Context, rec: TransferRecord) {
        val list = getHistory(ctx).toMutableList()
        list.add(0, rec)
        while (list.size > 40) list.removeAt(list.lastIndex)
        val arr = JSONArray()
        for (it in list) {
            arr.put(
                JSONObject()
                    .put("dir", it.direction)
                    .put("name", it.fileName)
                    .put("bytes", it.bytes)
                    .put("route", it.route)
                    .put("ts", it.timestampMs)
                    .put("uri", it.uriString ?: "")
                    .put("mime", it.mimeType ?: "")
            )
        }
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HISTORY, arr.toString())
            .apply()
    }

    fun getHistory(ctx: Context): List<TransferRecord> {
        val raw = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<TransferRecord>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    TransferRecord(
                        direction = o.optString("dir", ""),
                        fileName = o.optString("name", "file"),
                        bytes = o.optLong("bytes", 0L),
                        route = o.optString("route", ""),
                        timestampMs = o.optLong("ts", 0L),
                        uriString = o.optString("uri", "").ifBlank { null },
                        mimeType = o.optString("mime", "").ifBlank { null },
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun removeHistoryItem(ctx: Context, timestampMs: Long) {
        val list = getHistory(ctx).filterNot { it.timestampMs == timestampMs }
        val arr = JSONArray()
        for (it in list) {
            arr.put(
                JSONObject()
                    .put("dir", it.direction)
                    .put("name", it.fileName)
                    .put("bytes", it.bytes)
                    .put("route", it.route)
                    .put("ts", it.timestampMs)
                    .put("uri", it.uriString ?: "")
                    .put("mime", it.mimeType ?: "")
            )
        }
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HISTORY, arr.toString())
            .apply()
    }

    fun isNotifForwardEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NOTIF_FORWARD, true)

    fun setNotifForwardEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NOTIF_FORWARD, enabled)
            .apply()
    }

    fun getMutedNotifPackages(ctx: Context): Set<String> =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_MUTED_PKGS, emptySet())
            ?.toSet() ?: emptySet()

    fun setMutedNotifPackages(ctx: Context, pkgs: Set<String>) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_MUTED_PKGS, pkgs.toSet())
            .apply()
    }

    fun isAutoClipSyncEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_CLIP_SYNC, true)

    fun setAutoClipSyncEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_CLIP_SYNC, enabled)
            .apply()
    }

    fun isAutoScreenshotSyncEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_SCREENSHOT_SYNC, false)

    fun setAutoScreenshotSyncEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_SCREENSHOT_SYNC, enabled)
            .apply()
    }

    fun getLastSyncedScreenshotId(ctx: Context): Long =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_SCREENSHOT_ID, -1L)

    fun setLastSyncedScreenshotId(ctx: Context, id: Long) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_SCREENSHOT_ID, id)
            .apply()
    }

    fun isPcBatteryAlertsEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PC_BATTERY_ALERTS, true)

    fun setPcBatteryAlertsEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PC_BATTERY_ALERTS, enabled)
            .apply()
    }

    fun getLastSyncedClipHash(ctx: Context): String =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CLIP_HASH, "") ?: ""

    fun setLastSyncedClipHash(ctx: Context, h: String) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_CLIP_HASH, h)
            .apply()
    }

    fun getLastPcClipHash(ctx: Context): String =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_PC_CLIP_HASH, "") ?: ""

    fun setLastPcClipHash(ctx: Context, h: String) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_PC_CLIP_HASH, h)
            .apply()
    }

    fun recordPcClipReceived(ctx: Context, hash: String, isImage: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_PC_CLIP_HASH, hash)
            .putLong(KEY_LAST_PC_CLIP_TS, System.currentTimeMillis())
            .putBoolean(KEY_LAST_PC_CLIP_IS_IMG, isImage)
            .apply()
    }

    fun isWithinPcClipCooldown(
        ctx: Context,
        hash: String,
        isImage: Boolean,
        windowMs: Long = 5_000L,
    ): Boolean {
        val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val lastHash = sp.getString(KEY_LAST_PC_CLIP_HASH, "").orEmpty()
        val ts = sp.getLong(KEY_LAST_PC_CLIP_TS, 0L)
        val lastImg = sp.getBoolean(KEY_LAST_PC_CLIP_IS_IMG, false)
        if (hash.isNotEmpty() && hash == lastHash) return true
        val elapsed = System.currentTimeMillis() - ts
        if (elapsed in 0..windowMs && isImage && lastImg) return true
        return false
    }

    fun updatePcName(ctx: Context, newName: String) {
        updatePcNetworkMetadata(ctx, pcName = newName)
    }

    fun updatePcNetworkMetadata(
        ctx: Context,
        pcName: String? = null,
        lanIp: String? = null,
        tailscaleIp: String? = null,
        tunnelUrl: String? = null,
        port: Int? = null,
        pcMac: String? = null,
    ): PairedPcConfig? {
        val cur = getPairedPc(ctx) ?: return null
        val nextName = pcName?.trim()?.takeIf { it.isNotEmpty() } ?: cur.pcName
        val nextLan = lanIp?.trim()?.takeIf { it.isNotEmpty() } ?: cur.pcLanIp
        val nextTs = tailscaleIp?.trim()?.takeIf { it.isNotEmpty() } ?: cur.pcTailscaleIp
        val nextTun = tunnelUrl?.trim()?.takeIf { it.startsWith("https://") } ?: cur.pcTunnelUrl
        val nextPort = port?.takeIf { it in 1024..65535 } ?: cur.pcPort
        val nextMac = WakeOnLanHelper.normalizeMac(pcMac) ?: cur.pcMac
        val updated = cur.copy(
            pcName = nextName,
            pcLanIp = nextLan,
            pcTailscaleIp = nextTs,
            pcTunnelUrl = nextTun,
            pcPort = nextPort,
            pcMac = nextMac,
        )
        if (updated != cur) {
            savePairedPc(ctx, updated)
        }
        return updated
    }

    fun recordPcSeenNow(ctx: Context) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_SEEN_PC_MS, System.currentTimeMillis())
            .apply()
    }

    fun getLastSeenPcMs(ctx: Context): Long =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_SEEN_PC_MS, 0L)

    fun formatRelativeLastSeen(ctx: Context): String {
        val lastMs = getLastSeenPcMs(ctx)
        if (lastMs <= 0L) return "Never connected"
        val elapsedSec = ((System.currentTimeMillis() - lastMs) / 1000L).coerceAtLeast(0L)
        return when {
            elapsedSec < 45L -> "Just now"
            elapsedSec < 3600L -> "${(elapsedSec / 60L).coerceAtLeast(1L)}m ago"
            elapsedSec < 86_400L -> "${elapsedSec / 3600L}h ago"
            else -> "${elapsedSec / 86_400L}d ago"
        }
    }

    fun getTrackpadSensitivity(ctx: Context): Float =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_TRACKPAD_SENS, 1.65f)
            .coerceIn(0.6f, 3.2f)

    fun setTrackpadSensitivity(ctx: Context, sens: Float) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_TRACKPAD_SENS, sens.coerceIn(0.6f, 3.2f))
            .apply()
    }

    fun isDirectTouchMode(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DIRECT_TOUCH, false)

    fun setDirectTouchMode(ctx: Context, direct: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DIRECT_TOUCH, direct)
            .apply()
    }

    fun getLiveScreenQuality(ctx: Context): Int =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_SCREEN_QUALITY, 60)
            .coerceIn(25, 90)

    fun setLiveScreenQuality(ctx: Context, q: Int) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_SCREEN_QUALITY, q.coerceIn(25, 90))
            .apply()
    }

    fun isStreamSharpMode(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_STREAM_SHARP, false)

    fun setStreamSharpMode(ctx: Context, sharp: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_STREAM_SHARP, sharp)
            .apply()
    }

    fun isStreamPreferMjpeg(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_STREAM_PREFER_MJPEG, false)

    fun setStreamPreferMjpeg(ctx: Context, preferMjpeg: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_STREAM_PREFER_MJPEG, preferMjpeg)
            .apply()
    }

    fun isStrictEncryptionEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_STRICT_ENCRYPTION, false)

    fun setStrictEncryptionEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_STRICT_ENCRYPTION, enabled)
            .apply()
    }

    fun getAppLanguage(ctx: Context): String {
        val raw = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_APP_LANGUAGE, "en")
            ?.trim()
            ?.lowercase()
        return if (raw == "ar") "ar" else "en"
    }

    fun setAppLanguage(ctx: Context, lang: String) {
        val norm = if (lang.trim().lowercase() == "ar") "ar" else "en"
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_LANGUAGE, norm)
            .apply()
    }

    fun getPreferredRoute(ctx: Context): ConnectionRoutePref =
        ConnectionRoutePref.fromKey(
            ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_PREFERRED_ROUTE, ConnectionRoutePref.AUTO.key)
        )

    fun setPreferredRoute(ctx: Context, pref: ConnectionRoutePref) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PREFERRED_ROUTE, pref.key)
            .apply()
    }

    fun isMediaNotificationEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_MEDIA_NOTIF_ENABLED, true)

    fun setMediaNotificationEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MEDIA_NOTIF_ENABLED, enabled)
            .apply()
    }

    fun getStreamBitratePreset(ctx: Context): StreamBitratePreset =
        StreamBitratePreset.fromKey(
            ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_STREAM_BITRATE_PRESET, StreamBitratePreset.BALANCED.key)
        )

    fun setStreamBitratePreset(ctx: Context, preset: StreamBitratePreset) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STREAM_BITRATE_PRESET, preset.key)
            .apply()
    }

    fun getPinnedSnippets(ctx: Context): List<PinnedSnippet> {
        val raw = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PINNED_SNIPPETS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val txt = o.optString("text", "")
                    if (txt.isBlank()) continue
                    add(
                        PinnedSnippet(
                            id = o.optString("id", "").ifBlank { "s_$i" },
                            text = txt,
                            source = o.optString("source", "Phone"),
                            createdMs = o.optLong("created_ms", 0L),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePinnedSnippets(ctx: Context, list: List<PinnedSnippet>) {
        val arr = JSONArray()
        list.take(32).forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("text", s.text)
                    .put("source", s.source)
                    .put("created_ms", s.createdMs)
            )
        }
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PINNED_SNIPPETS, arr.toString())
            .apply()
    }

    fun addPinnedSnippet(ctx: Context, text: String, source: String = "Phone"): List<PinnedSnippet> {
        val clean = text.trim()
        if (clean.isEmpty()) return getPinnedSnippets(ctx)
        val cur = getPinnedSnippets(ctx).filterNot { it.text == clean }.toMutableList()
        cur.add(0, PinnedSnippet(id = "snip_${System.currentTimeMillis()}", text = clean, source = source, createdMs = System.currentTimeMillis()))
        val trimmed = cur.take(32)
        savePinnedSnippets(ctx, trimmed)
        return trimmed
    }

    fun removePinnedSnippet(ctx: Context, id: String): List<PinnedSnippet> {
        val next = getPinnedSnippets(ctx).filterNot { it.id == id }
        savePinnedSnippets(ctx, next)
        return next
    }

    fun mergeRemotePinnedSnippets(ctx: Context, remoteItems: List<RemoteClipboardItem>): List<PinnedSnippet> {
        val cur = getPinnedSnippets(ctx).toMutableList()
        var changed = false
        for (item in remoteItems) {
            if (!item.pinned) continue
            val txt = item.text.ifBlank { item.preview }.trim()
            if (txt.isEmpty()) continue
            if (cur.none { it.text == txt }) {
                cur.add(
                    PinnedSnippet(
                        id = "pc_${item.id}",
                        text = txt,
                        source = "PC",
                        createdMs = if (item.timestampSecs > 0L) item.timestampSecs * 1000L else System.currentTimeMillis(),
                    )
                )
                changed = true
            }
        }
        if (changed) {
            savePinnedSnippets(ctx, cur.take(32))
        }
        return cur.take(32)
    }

    private fun notesScopeSuffix(pcToken: String): String =
        pcToken.trim().take(16).ifBlank { "default" }

    fun getCachedNotes(ctx: Context, pcToken: String): RemoteNotesSnapshot {
        val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = sp.getString(KEY_NOTES_CACHE_PREFIX + notesScopeSuffix(pcToken), null)
            ?: return RemoteNotesSnapshot()
        return runCatching {
            val o = JSONObject(raw)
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
            val delIds = ArrayList<String>(delArr.length())
            for (i in 0 until delArr.length()) {
                val id = delArr.optString(i, "").trim()
                if (id.isNotEmpty()) delIds.add(id)
            }
            RemoteNotesSnapshot(
                quickNote = o.optString("quick_note", ""),
                quickNoteUpdatedAtMs = o.optLong("quick_note_updated_at", 0L),
                items = items,
                deletedIds = delIds,
                updatedAtMs = o.optLong("updated_at", 0L),
            )
        }.getOrDefault(RemoteNotesSnapshot())
    }

    fun isNotesDirty(ctx: Context, pcToken: String): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NOTES_DIRTY_PREFIX + notesScopeSuffix(pcToken), false)

    fun saveCachedNotes(
        ctx: Context,
        pcToken: String,
        snapshot: RemoteNotesSnapshot,
        dirty: Boolean,
    ) {
        val suffix = notesScopeSuffix(pcToken)
        val itemsArr = JSONArray()
        // Cap tombstones at 100 most recent while keeping all active items
        val active = snapshot.items.filter { !it.deleted }
        val tombstones = snapshot.items.filter { it.deleted }
            .sortedByDescending { it.updatedAtMs }
            .take(100)
        (active + tombstones).forEach { it ->
            itemsArr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("text", it.text)
                    .put("checked", it.checked)
                    .put("updated_at", it.updatedAtMs)
                    .put("deleted", it.deleted)
            )
        }
        val allDeletedIds = LinkedHashSet<String>(snapshot.deletedIds)
        tombstones.forEach { allDeletedIds.add(it.id) }
        val delArr = JSONArray()
        allDeletedIds.take(120).forEach { delArr.put(it) }

        val obj = JSONObject()
            .put("quick_note", snapshot.quickNote)
            .put("quick_note_updated_at", snapshot.quickNoteUpdatedAtMs)
            .put("items", itemsArr)
            .put("deleted_ids", delArr)
            .put("updated_at", snapshot.updatedAtMs)

        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NOTES_CACHE_PREFIX + suffix, obj.toString())
            .putBoolean(KEY_NOTES_DIRTY_PREFIX + suffix, dirty)
            .apply()
    }

    fun mergeNotesLww(
        local: RemoteNotesSnapshot,
        remote: RemoteNotesSnapshot,
    ): RemoteNotesSnapshot {
        val useRemoteNote = remote.quickNoteUpdatedAtMs > local.quickNoteUpdatedAtMs ||
            (remote.quickNoteUpdatedAtMs == local.quickNoteUpdatedAtMs && remote.quickNote.isNotEmpty() && local.quickNote.isEmpty())
        val mergedNote = if (useRemoteNote) remote.quickNote else local.quickNote
        val mergedNoteTs = maxOf(local.quickNoteUpdatedAtMs, remote.quickNoteUpdatedAtMs)

        val map = LinkedHashMap<String, RemoteNoteItem>()
        for (it in local.items) {
            map[it.id] = it
        }
        for (delId in local.deletedIds) {
            val cur = map[delId]
            if (cur == null) {
                map[delId] = RemoteNoteItem(delId, "", false, local.updatedAtMs, deleted = true)
            } else if (!cur.deleted && cur.updatedAtMs <= local.updatedAtMs) {
                map[delId] = cur.copy(deleted = true, updatedAtMs = local.updatedAtMs)
            }
        }
        for (it in remote.items) {
            val existing = map[it.id]
            if (existing == null || it.updatedAtMs > existing.updatedAtMs) {
                map[it.id] = it
            } else if (it.updatedAtMs == existing.updatedAtMs && it.deleted && !existing.deleted) {
                map[it.id] = it
            }
        }
        for (delId in remote.deletedIds) {
            val existing = map[delId]
            if (existing == null) {
                map[delId] = RemoteNoteItem(delId, "", false, remote.updatedAtMs, deleted = true)
            } else if (!existing.deleted && remote.updatedAtMs >= existing.updatedAtMs) {
                map[delId] = existing.copy(deleted = true, updatedAtMs = remote.updatedAtMs)
            }
        }

        val mergedItems = map.values.toList()
        val mergedDeletedIds = mergedItems.filter { it.deleted }.map { it.id }.distinct()
        val maxTs = maxOf(
            local.updatedAtMs,
            remote.updatedAtMs,
            mergedNoteTs,
            mergedItems.maxOfOrNull { it.updatedAtMs } ?: 0L,
        )
        return RemoteNotesSnapshot(
            quickNote = mergedNote,
            quickNoteUpdatedAtMs = mergedNoteTs,
            items = mergedItems,
            deletedIds = mergedDeletedIds,
            updatedAtMs = maxTs,
        )
    }
}
