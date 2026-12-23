package com.mynotch.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave15_3UnitTests {

    @Test
    fun multiTransportPriorityFailoverAndPillLabels() {
        val lan = HealthProbeResponse(
            ok = true,
            server = "Nens",
            version = "1.7.0",
            capabilities = listOf("this-pc-files", "websocket-keepalive"),
            lanIp = "192.0.2.10",
            tailscaleIp = "198.51.100.20",
            port = 47821,
            tunnelUrl = "https://demo.example.com",
            viaProxy = false,
            latencyMs = 18L,
            route = TransportRoute.LAN,
        )
        val ts = lan.copy(route = TransportRoute.TAILSCALE, latencyMs = 11L)
        val cf = lan.copy(route = TransportRoute.CLOUDFLARE, viaProxy = true, latencyMs = 9L)

        // Priority order strictly LAN -> Tailscale -> Cloudflare even if Cloudflare is lower ms
        val bestAuto = MultiTransportEngine.selectBestRoute(ConnectionRoutePref.AUTO, listOf(cf, ts, lan))
        assertEquals(TransportRoute.LAN, bestAuto?.route)

        // Failover excludes failed route and picks next highest priority
        val failoverFromLan = MultiTransportEngine.selectFailoverRoute(TransportRoute.LAN, listOf(cf, ts, lan))
        assertEquals(TransportRoute.TAILSCALE, failoverFromLan?.route)
        val failoverFromTs = MultiTransportEngine.selectFailoverRoute(TransportRoute.TAILSCALE, listOf(cf, ts))
        assertEquals(TransportRoute.CLOUDFLARE, failoverFromTs?.route)

        // Pinned selection honors explicit route
        val pinnedCf = MultiTransportEngine.selectBestRoute(ConnectionRoutePref.CLOUDFLARE, listOf(cf, ts, lan))
        assertEquals(TransportRoute.CLOUDFLARE, pinnedCf?.route)
        assertNull(MultiTransportEngine.selectBestRoute(ConnectionRoutePref.LOCAL_WIFI, listOf(cf, ts)))

        // Transport pill labels
        assertEquals("Unpaired", MultiTransportEngine.formatTransportPillLabel(false, false, false, "", false, false))
        assertEquals("Reconnecting...", MultiTransportEngine.formatTransportPillLabel(true, true, true, "Local Wi-Fi", true, false))
        assertEquals("Offline", MultiTransportEngine.formatTransportPillLabel(true, false, false, "Offline", false, false))
        assertEquals("LAN", MultiTransportEngine.formatTransportPillLabel(true, true, false, "Local Wi-Fi", false, false))
        assertEquals("LAN · AES v2", MultiTransportEngine.formatTransportPillLabel(true, true, false, "Local Wi-Fi", true, false))
        assertEquals("Tailscale", MultiTransportEngine.formatTransportPillLabel(true, true, false, "Tailscale", false, false))
        assertEquals("Cloudflare Tunnel", MultiTransportEngine.formatTransportPillLabel(true, true, false, "Cloudflare Tunnel", true, false))
    }

    @Test
    fun healthJsonParsingAndEndpointMergePreservesExistingValidValues() {
        val raw = """
            {
              "ok": true,
              "server": "Nens",
              "version": "1.7.0",
              "capabilities": ["aes256gcm-v2", "this-pc-files", "websocket-keepalive"],
              "lan_ip": "192.0.2.55",
              "tailscale_ip": "",
              "port": 47821,
              "tunnel_url": "https://pc.example.com",
              "via_proxy": true
            }
        """.trimIndent()
        val parsed = MultiTransportEngine.parseHealthOrPingJson(raw, TransportRoute.CLOUDFLARE, 64L)
        assertNotNull(parsed)
        assertEquals("1.7.0", parsed!!.version)
        assertTrue(parsed.viaProxy)
        assertTrue(parsed.capabilities.contains("this-pc-files"))

        val existing = PairedPcConfig(
            pcName = "TEST-PC",
            pcLanIp = "192.0.2.1",
            pcTailscaleIp = "198.51.100.7",
            pcPort = 47821,
            token = "tok",
            pcTunnelUrl = "",
        )
        val merged = MultiTransportEngine.mergeDiscoveredEndpoints(existing, parsed)
        assertEquals("192.0.2.55", merged.pcLanIp)
        assertEquals("198.51.100.7", merged.pcTailscaleIp)
        assertEquals("https://pc.example.com", merged.pcTunnelUrl)
        assertEquals(47821, merged.pcPort)
    }

    @Test
    fun thisPcRootsBreadcrumbsAndProtected403Handling() {
        val raw = """
            {
              "ok": true,
              "drives": [
                {
                  "letter": "C:",
                  "root_id": "drive:C",
                  "root_path": "C:\\",
                  "label": "System",
                  "drive_type": "fixed",
                  "free_bytes": 107374182400,
                  "total_bytes": 429496729600
                },
                {
                  "letter": "D:",
                  "root_id": "drive:D",
                  "root_path": "D:\\",
                  "label": "Data",
                  "drive_type": "fixed",
                  "free_bytes": 536870912000,
                  "total_bytes": 1073741824000
                }
              ],
              "quick_access": [
                { "id": "desktop", "label": "Desktop", "path": "C:\\Users\\Demo\\Desktop", "exists": true },
                { "id": "downloads", "label": "Downloads", "path": "C:\\Users\\Demo\\Downloads", "exists": true }
              ]
            }
        """.trimIndent()
        val snap = ThisPcParser.parseRootsJson(raw, "Local Wi-Fi")
        assertEquals(2, snap.drives.size)
        assertEquals("drive:C", snap.drives[0].rootId)
        assertEquals(0.75f, snap.drives[0].usedFraction(), 0.001f)
        assertTrue(snap.drives[0].storageSummary().contains("100.0 GB free of 400.0 GB"))

        val crumbs = ThisPcParser.buildBreadcrumbs("drive:D", "Projects/Nens/Docs", snap.drives, snap.quickAccess)
        assertEquals(5, crumbs.size)
        assertEquals("This PC", crumbs[0].label)
        assertEquals("this_pc", crumbs[0].root)
        assertEquals("D:", crumbs[1].label)
        assertEquals("drive:D", crumbs[1].root)
        assertEquals("Projects", crumbs[2].label)
        assertEquals("Projects/Nens", crumbs[3].relPath)
        assertEquals("Projects/Nens/Docs", crumbs[4].relPath)

        val err403 = ThisPcParser.classifyHttpError(
            403,
            """{"ok":false,"error":"Access denied to restricted system folder"}""",
            "/remote/files?root=drive:C&path=System+Volume+Information",
        )
        assertTrue(err403 is ProtectedFolderException)
        assertTrue(err403.message!!.contains("Access denied"))

        val err500 = ThisPcParser.classifyHttpError(500, """{"ok":false,"error":"boom"}""", "/remote/files")
        assertFalse(err500 is ProtectedFolderException)
        assertEquals("boom", err500.message)
    }

    @Test
    fun parseRemoteStatusV170IncludesAllNewSnapshots() {
        val raw = JSONObject(
            """
            {
              "ok": true,
              "version": "1.7.0",
              "pc_name": "DEMO-PC",
              "track_title": "Song",
              "track_artist": "Artist",
              "is_playing": true,
              "has_media": true,
              "volume_pct": 65,
              "muted": false,
              "battery_health": {
                "percent": 79,
                "is_charging": true,
                "on_ac": true,
                "has_battery": true,
                "watts": 42.5,
                "remaining_minutes": 38,
                "alert_80_enabled": true,
                "alert_20_enabled": true,
                "active_alert": "Battery at 80%"
              },
              "focus_guard": {
                "enabled": true,
                "mute_notifications": true,
                "focus_active": true,
                "snoozed": false,
                "active_nudge": "YouTube"
              },
              "recorder": {
                "active": true,
                "paused": false,
                "elapsed_secs": 95,
                "format": "gif",
                "gif_mode": true,
                "include_nens": false
              },
              "live_ticker": {
                "enabled": true,
                "mode": "sports",
                "mode_label": "Live Sports",
                "summary": "AHL 2-1",
                "updated_at_epoch": 1700000000,
                "items": [
                  { "symbol": "AHL vs ZAM", "primary": "2-1", "secondary": "67'", "is_live": true }
                ]
              },
              "clipboard_latest": {
                "id": 12,
                "kind": "image",
                "preview": "Image (1920x1080)",
                "text": "",
                "has_image": true,
                "image_width": 1920,
                "image_height": 1080,
                "can_undo": true,
                "timestamp_secs": 1700000100
              }
            }
            """.trimIndent(),
        )
        val st = MultiTransportEngine.parseRemoteStatusV17Json(
            o = raw,
            fallbackPcName = "FALLBACK",
            route = "Local Wi-Fi",
            latencyMs = 14L,
            focusParser = {
                RemoteFocusStatus(
                    playing = false,
                    masterVolumePct = 50,
                    deepFocus = false,
                    timerRunning = false,
                    isBreak = false,
                    remainingSecs = 0,
                    totalSecs = 0,
                    channels = emptyList(),
                    mixes = emptyList(),
                )
            },
        )
        assertEquals("1.7.0", st.serverVersion)
        assertEquals(79, st.batteryHealth?.percent)
        assertEquals(42.5f, st.batteryHealth?.watts)
        assertEquals(38, st.batteryHealth?.remainingMinutes)
        assertEquals("Battery at 80%", st.batteryHealth?.activeAlert)
        assertEquals(true, st.focusGuard?.enabled)
        assertEquals("YouTube", st.focusGuard?.activeNudge)
        assertEquals(true, st.recorder?.active)
        assertEquals(true, st.recorder?.gifMode)
        assertEquals(false, st.recorder?.includeNens)
        assertEquals(95L, st.recorder?.elapsedSecs)
        assertEquals("AHL 2-1", st.liveTicker?.summary)
        assertEquals(true, st.liveTicker?.items?.firstOrNull()?.isLive)
        assertEquals(12L, st.clipboardLatest?.id)
        assertEquals(true, st.clipboardLatest?.hasImage)
        assertEquals(true, st.clipboardLatest?.canUndo)
        assertEquals(1920, st.clipboardLatest?.imageWidth)
    }

    @Test
    fun webSocketAcceptKeyMatchesRfc6455Vector() {
        assertEquals(
            "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=",
            NensWebSocketClient.computeExpectedAcceptKey("dGhlIHNhbXBsZSBub25jZQ=="),
        )
    }
}
