package com.mynotch.companion

import org.json.JSONArray
import org.json.JSONObject

enum class TransportRoute(
    val key: String,
    val pillLabel: String,
    val routeLabel: String,
    val priority: Int,
) {
    LAN("lan", "LAN", "Local Wi-Fi", 0),
    TAILSCALE("tailscale", "Tailscale", "Tailscale", 1),
    CLOUDFLARE("cloudflare", "Cloudflare Tunnel", "Cloudflare Tunnel", 2),
    ;

    companion object {
        fun fromRouteLabel(label: String): TransportRoute = when {
            label.contains("Cloudflare", ignoreCase = true) || label.equals("CF", ignoreCase = true) -> CLOUDFLARE
            label.contains("Tailscale", ignoreCase = true) || label.equals("TS", ignoreCase = true) -> TAILSCALE
            else -> LAN
        }
    }
}

data class HealthProbeResponse(
    val ok: Boolean,
    val server: String,
    val version: String,
    val capabilities: List<String>,
    val lanIp: String,
    val tailscaleIp: String,
    val port: Int,
    val tunnelUrl: String,
    val viaProxy: Boolean,
    val latencyMs: Long,
    val route: TransportRoute,
)

data class RemoteBatteryHealth(
    val percent: Int = 100,
    val isCharging: Boolean = false,
    val onAc: Boolean = false,
    val hasBattery: Boolean = false,
    val watts: Float? = null,
    val remainingMinutes: Int? = null,
    val alert80Enabled: Boolean = false,
    val alert20Enabled: Boolean = false,
    val activeAlert: String? = null,
)

data class RemoteFocusGuard(
    val enabled: Boolean = false,
    val muteNotifications: Boolean = false,
    val focusActive: Boolean = false,
    val snoozed: Boolean = false,
    val activeNudge: String? = null,
)

data class RemoteRecorderStatus(
    val active: Boolean = false,
    val paused: Boolean = false,
    val elapsedSecs: Long = 0L,
    val format: String = "mp4",
    val gifMode: Boolean = false,
    val includeNens: Boolean = true,
)

data class RemoteLiveTickerItem(
    val symbol: String = "",
    val primary: String = "",
    val secondary: String = "",
    val isLive: Boolean = false,
)

data class RemoteLiveTicker(
    val enabled: Boolean = false,
    val mode: String = "currencies",
    val modeLabel: String = "Currencies",
    val summary: String = "",
    val updatedAtEpoch: Long = 0L,
    val items: List<RemoteLiveTickerItem> = emptyList(),
)

data class RemoteClipboardLatest(
    val id: Long = 0L,
    val kind: String = "text",
    val preview: String = "",
    val text: String = "",
    val hasImage: Boolean = false,
    val imageWidth: Int = 0,
    val imageHeight: Int = 0,
    val canUndo: Boolean = false,
    val timestampSecs: Long = 0L,
)

object MultiTransportEngine {
    fun parseHealthOrPingJson(
        json: String,
        route: TransportRoute,
        latencyMs: Long,
    ): HealthProbeResponse? {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (!o.optBoolean("ok", false)) return null
        val capsArr = o.optJSONArray("capabilities") ?: JSONArray()
        val caps = ArrayList<String>(capsArr.length())
        for (i in 0 until capsArr.length()) {
            val c = capsArr.optString(i, "").trim()
            if (c.isNotEmpty()) caps.add(c)
        }
        return HealthProbeResponse(
            ok = true,
            server = o.optString("server", "Nens"),
            version = o.optString("version", ""),
            capabilities = caps,
            lanIp = o.optString("lan_ip", "").trim(),
            tailscaleIp = o.optString("tailscale_ip", "").trim(),
            port = o.optInt("port", 0),
            tunnelUrl = o.optString("tunnel_url", "").trim(),
            viaProxy = o.optBoolean("via_proxy", false),
            latencyMs = latencyMs.coerceAtLeast(1L),
            route = route,
        )
    }

    fun mergeDiscoveredEndpoints(cfg: PairedPcConfig, probe: HealthProbeResponse): PairedPcConfig {
        val nextLan = probe.lanIp.ifBlank { cfg.pcLanIp }
        val nextTs = probe.tailscaleIp.ifBlank { cfg.pcTailscaleIp }
        val nextTunnel = probe.tunnelUrl.ifBlank { cfg.pcTunnelUrl }
        val nextPort = if (probe.port in 1024..65535) probe.port else cfg.pcPort
        return cfg.copy(
            pcLanIp = nextLan,
            pcTailscaleIp = nextTs,
            pcTunnelUrl = nextTunnel,
            pcPort = nextPort,
        )
    }

    fun selectBestRoute(
        preferred: ConnectionRoutePref,
        probes: List<HealthProbeResponse>,
    ): HealthProbeResponse? {
        val healthy = probes.filter { it.ok }
        if (healthy.isEmpty()) return null
        val wanted = when (preferred) {
            ConnectionRoutePref.LOCAL_WIFI -> TransportRoute.LAN
            ConnectionRoutePref.TAILSCALE -> TransportRoute.TAILSCALE
            ConnectionRoutePref.CLOUDFLARE -> TransportRoute.CLOUDFLARE
            ConnectionRoutePref.AUTO -> null
        }
        if (wanted != null) {
            return healthy
                .filter { it.route == wanted }
                .minByOrNull { it.latencyMs }
        }
        return healthy
            .sortedWith(compareBy<HealthProbeResponse> { it.route.priority }.thenBy { it.latencyMs })
            .firstOrNull()
    }

    fun selectFailoverRoute(
        failedRoute: TransportRoute,
        probes: List<HealthProbeResponse>,
    ): HealthProbeResponse? {
        return probes
            .filter { it.ok && it.route != failedRoute }
            .sortedWith(compareBy<HealthProbeResponse> { it.route.priority }.thenBy { it.latencyMs })
            .firstOrNull()
    }

    fun formatTransportPillLabel(
        isPaired: Boolean,
        isOnline: Boolean,
        reconnecting: Boolean,
        routeLabel: String,
        encV2Active: Boolean,
        strictEncryption: Boolean,
    ): String {
        return when {
            !isPaired -> "Unpaired"
            reconnecting -> "Reconnecting..."
            !isOnline || routeLabel.contains("Offline", ignoreCase = true) -> "Offline"
            routeLabel.contains("Cloudflare", ignoreCase = true) -> "Cloudflare Tunnel"
            routeLabel.contains("Tailscale", ignoreCase = true) -> {
                if (strictEncryption) "Tailscale · Strict" else if (encV2Active) "Tailscale · AES v2" else "Tailscale"
            }
            strictEncryption -> "LAN · Strict"
            encV2Active -> "LAN · AES v2"
            else -> "LAN"
        }
    }

    fun parseBatteryHealth(o: JSONObject?): RemoteBatteryHealth? {
        if (o == null) return null
        val watts = if (o.has("watts") && !o.isNull("watts")) {
            o.optDouble("watts", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
        } else null
        val remMins = if (o.has("remaining_minutes") && !o.isNull("remaining_minutes")) {
            o.optInt("remaining_minutes", -1).takeIf { it >= 0 }
        } else null
        val activeAlert = if (o.has("active_alert") && !o.isNull("active_alert")) {
            o.optString("active_alert", "").trim().takeIf { it.isNotEmpty() }
        } else null
        return RemoteBatteryHealth(
            percent = o.optInt("percent", 100).coerceIn(0, 100),
            isCharging = o.optBoolean("is_charging", false),
            onAc = o.optBoolean("on_ac", false),
            hasBattery = o.optBoolean("has_battery", false),
            watts = watts,
            remainingMinutes = remMins,
            alert80Enabled = o.optBoolean("alert_80_enabled", false),
            alert20Enabled = o.optBoolean("alert_20_enabled", false),
            activeAlert = activeAlert,
        )
    }

    fun parseFocusGuard(o: JSONObject?): RemoteFocusGuard? {
        if (o == null) return null
        val nudge = if (o.has("active_nudge") && !o.isNull("active_nudge")) {
            o.optString("active_nudge", "").trim().takeIf { it.isNotEmpty() }
        } else null
        return RemoteFocusGuard(
            enabled = o.optBoolean("enabled", false),
            muteNotifications = o.optBoolean("mute_notifications", false),
            focusActive = o.optBoolean("focus_active", false),
            snoozed = o.optBoolean("snoozed", false),
            activeNudge = nudge,
        )
    }

    fun parseRecorderStatus(o: JSONObject?): RemoteRecorderStatus? {
        if (o == null) return null
        return RemoteRecorderStatus(
            active = o.optBoolean("active", false),
            paused = o.optBoolean("paused", false),
            elapsedSecs = o.optLong("elapsed_secs", 0L).coerceAtLeast(0L),
            format = o.optString("format", "mp4").ifBlank { "mp4" },
            gifMode = o.optBoolean("gif_mode", false),
            includeNens = o.optBoolean("include_nens", true),
        )
    }

    fun parseLiveTicker(o: JSONObject?): RemoteLiveTicker? {
        if (o == null) return null
        val itemsArr = o.optJSONArray("items") ?: JSONArray()
        val items = ArrayList<RemoteLiveTickerItem>(itemsArr.length())
        for (i in 0 until itemsArr.length()) {
            val it = itemsArr.optJSONObject(i) ?: continue
            items.add(
                RemoteLiveTickerItem(
                    symbol = it.optString("symbol", ""),
                    primary = it.optString("primary", ""),
                    secondary = it.optString("secondary", ""),
                    isLive = it.optBoolean("is_live", false),
                ),
            )
        }
        return RemoteLiveTicker(
            enabled = o.optBoolean("enabled", false),
            mode = o.optString("mode", "currencies"),
            modeLabel = o.optString("mode_label", "Currencies").ifBlank { "Currencies" },
            summary = o.optString("summary", ""),
            updatedAtEpoch = o.optLong("updated_at_epoch", 0L),
            items = items,
        )
    }

    fun parseClipboardLatest(o: JSONObject?): RemoteClipboardLatest? {
        if (o == null) return null
        return RemoteClipboardLatest(
            id = o.optLong("id", 0L),
            kind = o.optString("kind", "text"),
            preview = o.optString("preview", ""),
            text = o.optString("text", ""),
            hasImage = o.optBoolean("has_image", false),
            imageWidth = o.optInt("image_width", 0).coerceAtLeast(0),
            imageHeight = o.optInt("image_height", 0).coerceAtLeast(0),
            canUndo = o.optBoolean("can_undo", false),
            timestampSecs = o.optLong("timestamp_secs", 0L),
        )
    }

    fun parseRemoteStatusV17Json(
        o: JSONObject,
        fallbackPcName: String,
        route: String,
        latencyMs: Long,
        focusParser: (JSONObject) -> RemoteFocusStatus,
    ): RemotePcStatus {
        val pcName = o.optString("pc_name", fallbackPcName).ifBlank { fallbackPcName }
        val tunnelUrl = o.optString("tunnel_url", "").trim()
        val pcMac = o.optString("pc_mac", "").trim()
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
                    ),
                )
            }
        }
        val focusObj = o.optJSONObject("focus")?.let(focusParser)
        val focusDnd = focusObj?.deepFocus ?: o.optBoolean("focus_dnd", false)
        val brightnessPct = if (o.has("brightness_pct") && !o.isNull("brightness_pct")) {
            o.optInt("brightness_pct", -1).takeIf { it in 0..100 }
        } else null
        val shutdownTargetEpochMs = if (o.has("shutdown_target_epoch_ms") && !o.isNull("shutdown_target_epoch_ms")) {
            o.optLong("shutdown_target_epoch_ms", 0L).takeIf { it > 0L }
        } else null

        val batHealth = parseBatteryHealth(o.optJSONObject("battery_health"))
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
            batteryPct = batHealth?.percent ?: o.optInt("battery_pct", 100).coerceIn(0, 100),
            batteryCharging = batHealth?.isCharging ?: o.optBoolean("battery_charging", false),
            hasBattery = batHealth?.hasBattery ?: o.optBoolean("has_battery", false),
            focusDnd = focusDnd,
            brightnessPct = brightnessPct,
            pcMac = pcMac,
            focus = focusObj,
            shutdownTargetEpochMs = shutdownTargetEpochMs,
            serverVersion = o.optString("version", ""),
            batteryHealth = batHealth,
            focusGuard = parseFocusGuard(o.optJSONObject("focus_guard")),
            recorder = parseRecorderStatus(o.optJSONObject("recorder")),
            liveTicker = parseLiveTicker(o.optJSONObject("live_ticker")),
            clipboardLatest = parseClipboardLatest(o.optJSONObject("clipboard_latest")),
        )
    }
}
