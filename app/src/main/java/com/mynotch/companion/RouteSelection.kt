package com.mynotch.companion

enum class ConnectionRoutePref(
    val key: String,
    val displayLabel: String,
) {
    AUTO("auto", "Auto"),
    LOCAL_WIFI("lan", "Local Wi-Fi"),
    TAILSCALE("tailscale", "Tailscale"),
    CLOUDFLARE("cloudflare", "Cloudflare Tunnel"),
    ;

    companion object {
        fun fromKey(key: String?): ConnectionRoutePref {
            val norm = key?.trim()?.lowercase() ?: return AUTO
            return entries.firstOrNull { it.key == norm } ?: AUTO
        }
    }
}

data class RouteProbeResult(
    val route: ConnectionRoutePref,
    val reachable: Boolean,
    val latencyMs: Long = -1L,
    val error: String? = null,
)

data class RouteBenchmarkResult(
    val usbMs: Long? = null,
    val wifiMs: Long? = null,
    val tailscaleMs: Long? = null,
    val cloudflareMs: Long? = null,
    val fastestRoute: ConnectionRoutePref? = null,
    val fastestLabel: String? = null,
    val timestampMs: Long = 0L,
)

data class RouteRecommendation(
    val failedRoute: ConnectionRoutePref,
    val recommendedRoute: ConnectionRoutePref?,
    val recommendedLatencyMs: Long?,
    val bannerText: String,
)

object RouteRecommendationEngine {
    private val priorityOrder = listOf(
        ConnectionRoutePref.LOCAL_WIFI,
        ConnectionRoutePref.TAILSCALE,
        ConnectionRoutePref.CLOUDFLARE,
    )

    fun availableRoutesForConfig(cfg: PairedPcConfig): List<ConnectionRoutePref> {
        val out = mutableListOf(ConnectionRoutePref.AUTO)
        if (cfg.pcLanIp.isNotBlank()) out.add(ConnectionRoutePref.LOCAL_WIFI)
        if (cfg.pcTailscaleIp.isNotBlank()) out.add(ConnectionRoutePref.TAILSCALE)
        if (cfg.pcTunnelUrl.isNotBlank()) out.add(ConnectionRoutePref.CLOUDFLARE)
        return out
    }

    fun buildRecommendation(
        selected: ConnectionRoutePref,
        probes: List<RouteProbeResult>,
    ): RouteRecommendation? {
        if (selected == ConnectionRoutePref.AUTO) return null
        val reachableByRoute = probes
            .filter { it.route != selected && it.reachable }
            .associateBy { it.route }

        val best = priorityOrder.firstNotNullOfOrNull { reachableByRoute[it] }
        return if (best != null) {
            RouteRecommendation(
                failedRoute = selected,
                recommendedRoute = best.route,
                recommendedLatencyMs = best.latencyMs.takeIf { it >= 0L },
                bannerText = "Couldn't connect via ${selected.displayLabel}. Recommended: ${best.route.displayLabel}",
            )
        } else {
            RouteRecommendation(
                failedRoute = selected,
                recommendedRoute = null,
                recommendedLatencyMs = null,
                bannerText = "Couldn't connect via ${selected.displayLabel}. No alternate route is currently reachable.",
            )
        }
    }
}
