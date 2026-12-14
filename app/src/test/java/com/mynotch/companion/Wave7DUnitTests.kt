package com.mynotch.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave7DUnitTests {
    @Test
    fun routePrefFromKeyHandlesValidInvalidAndCase() {
        assertEquals(ConnectionRoutePref.AUTO, ConnectionRoutePref.fromKey(null))
        assertEquals(ConnectionRoutePref.AUTO, ConnectionRoutePref.fromKey("unknown"))
        assertEquals(ConnectionRoutePref.LOCAL_WIFI, ConnectionRoutePref.fromKey("LAN"))
        assertEquals(ConnectionRoutePref.TAILSCALE, ConnectionRoutePref.fromKey("tailscale"))
        assertEquals(ConnectionRoutePref.CLOUDFLARE, ConnectionRoutePref.fromKey("Cloudflare"))
    }

    @Test
    fun availableRoutesFiltersUnconfiguredTargets() {
        val cfg = PairedPcConfig(
            pcName = "LITHO",
            pcLanIp = "192.168.1.50",
            pcTailscaleIp = "",
            pcPort = 47821,
            token = "tok",
            pcTunnelUrl = "https://pc.example.com",
        )
        val routes = RouteRecommendationEngine.availableRoutesForConfig(cfg)
        assertEquals(
            listOf(
                ConnectionRoutePref.AUTO,
                ConnectionRoutePref.LOCAL_WIFI,
                ConnectionRoutePref.CLOUDFLARE,
            ),
            routes,
        )
    }

    @Test
    fun buildRecommendationReturnsNullForAuto() {
        val rec = RouteRecommendationEngine.buildRecommendation(
            ConnectionRoutePref.AUTO,
            listOf(RouteProbeResult(ConnectionRoutePref.LOCAL_WIFI, true, 12L)),
        )
        assertNull(rec)
    }

    @Test
    fun buildRecommendationPrioritizesLanThenTailscaleThenCloudflare() {
        val rec1 = RouteRecommendationEngine.buildRecommendation(
            ConnectionRoutePref.LOCAL_WIFI,
            listOf(
                RouteProbeResult(ConnectionRoutePref.CLOUDFLARE, true, 88L),
                RouteProbeResult(ConnectionRoutePref.TAILSCALE, true, 34L),
            ),
        )
        assertNotNull(rec1)
        assertEquals(ConnectionRoutePref.TAILSCALE, rec1!!.recommendedRoute)
        assertEquals(34L, rec1.recommendedLatencyMs)
        assertTrue(rec1.bannerText.contains("Couldn't connect via Local Wi-Fi"))
        assertTrue(rec1.bannerText.contains("Recommended: Tailscale"))

        val rec2 = RouteRecommendationEngine.buildRecommendation(
            ConnectionRoutePref.TAILSCALE,
            listOf(
                RouteProbeResult(ConnectionRoutePref.CLOUDFLARE, true, 90L),
                RouteProbeResult(ConnectionRoutePref.LOCAL_WIFI, true, 9L),
            ),
        )
        assertNotNull(rec2)
        assertEquals(ConnectionRoutePref.LOCAL_WIFI, rec2!!.recommendedRoute)
        assertEquals(9L, rec2.recommendedLatencyMs)
    }

    @Test
    fun buildRecommendationReportsWhenNoAlternateReachable() {
        val rec = RouteRecommendationEngine.buildRecommendation(
            ConnectionRoutePref.CLOUDFLARE,
            listOf(
                RouteProbeResult(ConnectionRoutePref.LOCAL_WIFI, false, error = "timeout"),
                RouteProbeResult(ConnectionRoutePref.TAILSCALE, false, error = "refused"),
            ),
        )
        assertNotNull(rec)
        assertNull(rec!!.recommendedRoute)
        assertTrue(rec.bannerText.contains("Couldn't connect via Cloudflare Tunnel"))
    }

    @Test
    fun bandwidthMeterCalculatesEmaTotalAndResetsCleanly() {
        val meter = StreamBandwidthMeter(sampleIntervalMs = 500L, emaAlpha = 0.5)
        meter.reset(nowMs = 1_000L)

        // Sub-interval write updates total without emitting sample yet
        assertNull(meter.recordBytes(512_000, nowMs = 1_200L))
        assertEquals(512_000L, meter.currentSnapshot().totalBytes)

        // At 1_500ms (500ms elapsed): 1_024_000 bytes / 0.5s = 2_048_000 B/s
        val snap1 = meter.recordBytes(512_000, nowMs = 1_500L)
        assertNotNull(snap1)
        assertEquals(1_024_000L, snap1!!.totalBytes)
        assertEquals(2_048_000.0, snap1.bytesPerSec, 1.0)

        // Next 500ms: 512_000 bytes -> 1_024_000 B/s instant; EMA = 0.5*1_024_000 + 0.5*2_048_000 = 1_536_000
        val snap2 = meter.recordBytes(512_000, nowMs = 2_000L)
        assertNotNull(snap2)
        assertEquals(1_536_000L, snap2!!.totalBytes)
        assertEquals(1_536_000.0, snap2.bytesPerSec, 1.0)

        meter.reset(nowMs = 3_000L)
        val afterReset = meter.currentSnapshot()
        assertEquals(0L, afterReset.totalBytes)
        assertEquals(0.0, afterReset.bytesPerSec, 0.001)
    }

    @Test
    fun bandwidthFormattersRenderExpectedUnits() {
        assertEquals("0 KB/s", StreamBandwidthMeter.formatRate(0.0))
        assertEquals("420 KB/s", StreamBandwidthMeter.formatRate(420.0 * 1024.0))
        assertEquals("1.5 MB/s", StreamBandwidthMeter.formatRate(1.5 * 1024.0 * 1024.0))
        assertEquals("512 KB", StreamBandwidthMeter.formatTotal(512L * 1024L))
        assertEquals("8.4 MB", StreamBandwidthMeter.formatTotal((8.4 * 1024.0 * 1024.0).toLong()))
        assertEquals(
            "1.2 MB/s (8.4 MB)",
            StreamBandwidthMeter.formatHudSuffix(1.2 * 1024.0 * 1024.0, (8.4 * 1024.0 * 1024.0).toLong()),
        )
    }

    @Test
    fun benchmarkResultSupportsFourRoutesIncludingCloudflareAndDisconnectedUsb() {
        val res = RouteBenchmarkResult(
            usbMs = null,
            wifiMs = 12L,
            tailscaleMs = 38L,
            cloudflareMs = 84L,
            fastestRoute = ConnectionRoutePref.LOCAL_WIFI,
            fastestLabel = "Local Wi-Fi",
            timestampMs = 1234L,
        )
        assertNull(res.usbMs)
        assertEquals(12L, res.wifiMs)
        assertEquals(38L, res.tailscaleMs)
        assertEquals(84L, res.cloudflareMs)
        assertEquals("Local Wi-Fi", res.fastestLabel)
    }
}
