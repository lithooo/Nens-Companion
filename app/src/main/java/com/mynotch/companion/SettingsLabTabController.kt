package com.mynotch.companion

import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat

class SettingsLabTabController(private val host: MainActivity) {
    private val healthDots = arrayOfNulls<View>(4)
    private lateinit var clipSyncStatusTv: TextView
    private lateinit var clipSyncToggleBtn: Button
    private lateinit var clipAccessBtn: Button
    private lateinit var overlayStatusTv: TextView
    private lateinit var overlayBtn: Button
    private lateinit var adbLogsStatusTv: TextView
    private lateinit var notifStatusTv: TextView
    private lateinit var notifToggleBtn: Button
    private lateinit var notifPermBtn: Button
    private lateinit var notifAppsBtn: Button
    private lateinit var galleryStatusTv: TextView
    private lateinit var galleryPermBtn: Button
    private lateinit var batteryStatusTv: TextView
    private lateinit var batteryBtn: Button
    private lateinit var autoScreenshotStatusTv: TextView
    private lateinit var autoScreenshotToggleBtn: Button
    private lateinit var pcBatteryAlertsStatusTv: TextView
    private lateinit var pcBatteryAlertsToggleBtn: Button
    private lateinit var labResultTv: TextView

    fun build(d: Float, pad: Int): LinearLayout {
        val col = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }

        // 0. Unified Permissions Health Card (4 Live Green/Amber Dots)
        val healthCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        healthCard.addView(host.sectionTitle("Permissions Health"))
        healthCard.addView(host.bodyLabel("Tap any amber indicator below to open its exact Android setting."))

        val dotsRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (10 * d).toInt(), 0, 0)
        }
        val pkgName = host.packageName
        val healthSpecs = listOf(
            "Access" to {
                host.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            "Overlay" to {
                val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkgName"))
                runCatching { host.startActivity(i) }.onFailure {
                    host.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                }
            },
            "Notifs" to {
                host.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
            "Battery" to {
                host.requestBatteryExemption()
            },
        )
        healthSpecs.forEachIndexed { idx, (lbl, action) ->
            val pill = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1A1A1D"))
                    cornerRadius = 14 * d
                }
                setPadding((6 * d).toInt(), (9 * d).toInt(), (6 * d).toInt(), (9 * d).toInt())
                setOnClickListener {
                    HapticHelper.tap(it)
                    action()
                }
            }
            val dot = View(host).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#FBBF24"))
                }
            }
            healthDots[idx] = dot
            val tv = TextView(host).apply {
                text = lbl
                textSize = 11f
                setTextColor(Color.WHITE)
                setTypeface(null, Typeface.BOLD)
            }
            pill.addView(dot, LinearLayout.LayoutParams((8 * d).toInt(), (8 * d).toInt()).apply { marginEnd = (5 * d).toInt() })
            pill.addView(tv)
            dotsRow.addView(pill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx < healthSpecs.lastIndex) marginEnd = (6 * d).toInt()
            })
        }
        healthCard.addView(dotsRow)
        col.addView(healthCard, host.marginBottom((12 * d).toInt()))

        // 1. Background Clipboard & Overlay Card
        val clipCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        clipCard.addView(host.sectionTitle("Automatic Background Clipboard Sync"))
        clipSyncStatusTv = host.bodyLabel("")
        clipCard.addView(clipSyncStatusTv, host.marginBottom((10 * d).toInt()))
        val csRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        clipSyncToggleBtn = Button(host).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                Prefs.setAutoClipSyncEnabled(host, !Prefs.isAutoClipSyncEnabled(host))
                host.refreshUi()
            }
        }
        clipAccessBtn = Button(host).apply {
            text = "Accessibility"
            textSize = 12f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                Toast.makeText(host, "Enable 'Nens Auto-Sync Clipboard' under Downloaded Apps", Toast.LENGTH_LONG).show()
                host.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        csRow.addView(clipSyncToggleBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (8 * d).toInt() })
        csRow.addView(clipAccessBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f))
        clipCard.addView(csRow, host.marginBottom((10 * d).toInt()))

        overlayStatusTv = host.bodyLabel("")
        overlayBtn = Button(host).apply {
            text = "Grant Display Over Apps"
            textSize = 12f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$pkgName"))
                runCatching { host.startActivity(i) }.onFailure {
                    host.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                }
            }
        }
        clipCard.addView(overlayStatusTv, host.marginBottom((6 * d).toInt()))
        clipCard.addView(overlayBtn, host.marginBottom((10 * d).toInt()))

        adbLogsStatusTv = host.bodyLabel("")
        val copyAdbBtn = Button(host).apply {
            text = "Copy Optional ADB READ_LOGS Command"
            textSize = 11.5f
            setTextColor(Color.parseColor("#94A3B8"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                val cmd = "adb shell pm grant $pkgName android.permission.READ_LOGS"
                val cm = host.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("ADB Command", cmd))
                Toast.makeText(host, "Copied ADB command to clipboard", Toast.LENGTH_SHORT).show()
            }
        }
        clipCard.addView(adbLogsStatusTv, host.marginBottom((6 * d).toInt()))
        clipCard.addView(copyAdbBtn)
        col.addView(clipCard, host.marginBottom((12 * d).toInt()))

        // 2. Notification, Gallery & Battery Card
        val permCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        permCard.addView(host.sectionTitle("Notifications, Gallery & Battery"))
        notifStatusTv = host.bodyLabel("")
        permCard.addView(notifStatusTv, host.marginBottom((8 * d).toInt()))
        val notifRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        notifToggleBtn = Button(host).apply {
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                Prefs.setNotifForwardEnabled(host, !Prefs.isNotifForwardEnabled(host))
                host.refreshUi()
            }
        }
        notifPermBtn = Button(host).apply {
            text = "Access"
            textSize = 11.5f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { host.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        notifAppsBtn = Button(host).apply {
            text = "Muted (0)"
            textSize = 11.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { showMutedAppsDialog() }
        }
        notifRow.addView(notifToggleBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (6 * d).toInt() })
        notifRow.addView(notifPermBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f).apply { marginEnd = (6 * d).toInt() })
        notifRow.addView(notifAppsBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        permCard.addView(notifRow, host.marginBottom((12 * d).toInt()))

        galleryStatusTv = host.bodyLabel("")
        galleryPermBtn = Button(host).apply {
            text = "Allow Gallery Sync"
            textSize = 12f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.READ_MEDIA_IMAGES
                } else {
                    Manifest.permission.READ_EXTERNAL_STORAGE
                }
                host.launchGalleryPermission(perm)
            }
        }
        permCard.addView(galleryStatusTv, host.marginBottom((6 * d).toInt()))
        permCard.addView(galleryPermBtn, host.marginBottom((12 * d).toInt()))

        batteryStatusTv = host.bodyLabel("")
        batteryBtn = Button(host).apply {
            text = "One-Tap Battery Unrestricted (Recommended)"
            textSize = 12f
            setTextColor(Color.parseColor("#FBBF24"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { host.requestBatteryExemption() }
        }
        permCard.addView(batteryStatusTv, host.marginBottom((6 * d).toInt()))
        permCard.addView(batteryBtn, host.marginBottom((12 * d).toInt()))

        autoScreenshotStatusTv = host.bodyLabel("")
        autoScreenshotToggleBtn = Button(host).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                val next = !Prefs.isAutoScreenshotSyncEnabled(host)
                if (next && !PhoneGalleryHelper.hasGalleryPermission(host)) {
                    host.launchGalleryPermission(PhoneGalleryHelper.requiredPermission())
                }
                Prefs.setAutoScreenshotSyncEnabled(host, next)
                host.refreshUi()
            }
        }
        permCard.addView(autoScreenshotStatusTv, host.marginBottom((6 * d).toInt()))
        permCard.addView(autoScreenshotToggleBtn, host.marginBottom((12 * d).toInt()))

        pcBatteryAlertsStatusTv = host.bodyLabel("")
        pcBatteryAlertsToggleBtn = Button(host).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                Prefs.setPcBatteryAlertsEnabled(host, !Prefs.isPcBatteryAlertsEnabled(host))
                host.refreshUi()
            }
        }
        permCard.addView(pcBatteryAlertsStatusTv, host.marginBottom((6 * d).toInt()))
        permCard.addView(pcBatteryAlertsToggleBtn)
        col.addView(permCard, host.marginBottom((12 * d).toInt()))

        // 3. Companion Test Lab (6 Interactive Tools + AES-GCM live indicator)
        val labCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        labCard.addView(host.sectionTitle("Companion Test Lab (AES-256-GCM)"))
        labResultTv = TextView(host).apply {
            text = "Tap any diagnostic tool below to test encrypted LAN continuity with Nens PC."
            textSize = 12f
            setTextColor(Color.parseColor("#BAE6FD"))
            setPadding(0, (4 * d).toInt(), 0, (12 * d).toInt())
        }
        labCard.addView(labResultTv)

        val labActions = listOf(
            "1. Ping & AES-GCM" to 1,
            "2. Push Test Clip" to 2,
            "3. Vol/AppMixer" to 3,
            "4. Focus/Clipboard" to 4,
            "5. Screen Health" to 5,
            "6. Test Notif Sync" to 6,
        )
        for (i in labActions.indices step 2) {
            val row = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
            val (l1, c1) = labActions[i]
            val b1 = Button(host).apply {
                text = l1
                textSize = 12f
                setTextColor(Color.WHITE)
                setBackgroundResource(R.drawable.btn_secondary)
                setOnClickListener { runTestLabTool(c1) }
            }
            row.addView(b1, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
            if (i + 1 < labActions.size) {
                val (l2, c2) = labActions[i + 1]
                val b2 = Button(host).apply {
                    text = l2
                    textSize = 12f
                    setTextColor(Color.WHITE)
                    setBackgroundResource(R.drawable.btn_secondary)
                    setOnClickListener { runTestLabTool(c2) }
                }
                row.addView(b2, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f))
            }
            labCard.addView(row, host.marginBottom((8 * d).toInt()))
        }
        col.addView(labCard)
        return col
    }

    fun refresh() {
        val clipAccessOk = ClipboardSyncAccessibilityService.isServiceEnabled(host)
        val autoClipOn = Prefs.isAutoClipSyncEnabled(host)
        clipSyncStatusTv.text = if (clipAccessOk) {
            "Accessibility Service: Active ✓ · Background Sync: ${if (autoClipOn) "ON" else "OFF"}"
        } else {
            "Enable Accessibility once so copies auto-sync to your PC clipboard."
        }
        clipSyncToggleBtn.text = if (autoClipOn) "Auto-Sync: ON" else "Auto-Sync: OFF"
        clipAccessBtn.text = if (clipAccessOk) "Accessibility ✓" else "Enable"

        val canOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(host)
        overlayStatusTv.text = if (canOverlay) {
            "Display Over Other Apps: Granted ✓ (Background clipboard read active)"
        } else {
            "Grant 'Display over other apps' for seamless Android 10+ background clipboard capture."
        }
        overlayBtn.visibility = if (canOverlay) View.GONE else View.VISIBLE

        val hasLogs = ContextCompat.checkSelfPermission(host, "android.permission.READ_LOGS") == PackageManager.PERMISSION_GRANTED
        adbLogsStatusTv.text = if (hasLogs) {
            "Optional ADB READ_LOGS: Granted ✓"
        } else {
            "Optional ADB READ_LOGS: Not granted (Overlay + Accessibility works without ADB)"
        }

        val galOk = PhoneGalleryHelper.hasGalleryPermission(host)
        if (galOk) {
            galleryStatusTv.text = "Gallery Access: Granted ✓"
            galleryPermBtn.visibility = View.GONE
        } else {
            galleryStatusTv.text = "Allow Photos permission to browse recent phone photos from Nens Shelf."
            galleryPermBtn.visibility = View.VISIBLE
        }

        val listenerOk = PhoneNotifListenerService.isGranted(host)
        val fwdOn = Prefs.isNotifForwardEnabled(host)
        val mutedCnt = Prefs.getMutedNotifPackages(host).size
        notifStatusTv.text = if (listenerOk) {
            "Notification Access: Active ✓ · Sync: ${if (fwdOn) "ON" else "OFF"}"
        } else {
            "Tap 'Access' once to forward phone notifications & inline-reply from Nens."
        }
        notifToggleBtn.text = if (fwdOn) "Sync: ON" else "Sync: OFF"
        notifAppsBtn.text = "Muted ($mutedCnt)"

        val pm = host.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoring = pm?.isIgnoringBatteryOptimizations(host.packageName) == true
        if (ignoring) {
            batteryStatusTv.text = "Background Battery: Unrestricted ✓"
        } else {
            batteryStatusTv.text = "Battery Restricted — tap below for unrestricted background reliability."
        }

        val dotStates = booleanArrayOf(clipAccessOk, canOverlay, listenerOk, ignoring)
        dotStates.forEachIndexed { idx, ok ->
            (healthDots.getOrNull(idx)?.background as? GradientDrawable)?.setColor(
                Color.parseColor(if (ok) "#34D399" else "#FBBF24")
            )
        }

        val ssOn = Prefs.isAutoScreenshotSyncEnabled(host)
        autoScreenshotStatusTv.text = if (ssOn) {
            "Auto-Sync Screenshots to PC Shelf: ON ✓"
        } else {
            "Automatically push new phone screenshots straight to PC Shelf."
        }
        autoScreenshotToggleBtn.text = if (ssOn) "Auto-Sync Screenshots: ON" else "Auto-Sync Screenshots: OFF"

        val pcBatOn = Prefs.isPcBatteryAlertsEnabled(host)
        pcBatteryAlertsStatusTv.text = if (pcBatOn) {
            "PC Battery Alerts (<15% / 100%): ON ✓"
        } else {
            "PC Battery Alerts: OFF"
        }
        pcBatteryAlertsToggleBtn.text = if (pcBatOn) "PC Battery Alerts: ON" else "PC Battery Alerts: OFF"
    }

    private fun runTestLabTool(code: Int) {
        val cfg = Prefs.getPairedPc(host)
        if (cfg == null) {
            labResultTv.text = "Pair with a Nens PC first."
            return
        }
        labResultTv.text = "Running test #$code..."
        host.ioExec.execute {
            val outText = runCatching {
                when (code) {
                    1 -> {
                        val (route, ms) = HybridClient.measurePingMs(host, cfg)
                        "AES-GCM Ping OK: ${cfg.pcName} via $route in ${ms}ms ✓"
                    }
                    2 -> {
                        val marker = "Nens Test Lab Clipboard ✓"
                        val r = HybridClient.sendClipboardTextToPc(host, cfg, marker)
                        "Pushed encrypted clipboard via $r ✓"
                    }
                    3 -> {
                        val st0 = HybridClient.fetchPcRemoteStatus(host, cfg)
                        val apps = HybridClient.fetchAppVolumes(host, cfg)
                        val testVol = if (st0.volumePct > 80) st0.volumePct - 5 else st0.volumePct + 5
                        val res1 = HybridClient.sendPcRemoteAction(cfg, "volume", testVol)
                        Thread.sleep(160L)
                        val res2 = HybridClient.sendPcRemoteAction(cfg, "volume", st0.volumePct)
                        "Vol Roundtrip (${res1.route}): ${st0.volumePct}%→${res1.volumePct}→${res2.volumePct}% · ${apps.size} App Mixer session(s)"
                    }
                    4 -> {
                        val focus = HybridClient.fetchFocusStatus(host, cfg)
                        val clips = HybridClient.fetchPcClipboardHistory(host, cfg)
                        "Focus Sync OK (${focus.channels.size} sounds, ${focus.remainingSecs}s) · ${clips.size} clipboard item(s)"
                    }
                    5 -> {
                        val h = HybridClient.checkScreenHealth(cfg)
                        val mons = HybridClient.fetchMonitors(cfg)
                        "Screen Health: ok=${h.ok} · backend=${h.backend} · ${mons.size} monitor(s), ${h.activeStreams} stream(s)"
                    }
                    else -> {
                        HybridClient.sendPhoneNotificationToPc(
                            cfg,
                            appName = "Nens Companion",
                            title = "Test Lab Notification",
                            bodyText = "Encrypted link from ${NetworkHelper.deviceName(host)}",
                            isCall = false,
                        )
                        "Test notification sent to ${cfg.pcName} Notch ✓"
                    }
                }
            }.getOrElse { err -> "Test #$code failed: ${err.message}" }
            host.runOnUiThread {
                labResultTv.text = outText
                host.refreshRemoteStatus()
            }
        }
    }

    private fun showMutedAppsDialog() {
        val pm = host.packageManager
        val installed = pm.getInstalledApplications(0)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != host.packageName }
            .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }
        val labels = installed.map { pm.getApplicationLabel(it).toString() }.toTypedArray()
        val pkgs = installed.map { it.packageName }
        val muted = Prefs.getMutedNotifPackages(host).toMutableSet()
        val checked = BooleanArray(pkgs.size) { pkgs[it] in muted }

        AlertDialog.Builder(host)
            .setTitle("Mute Notification Forwarding For:")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                if (isChecked) muted.add(pkgs[which]) else muted.remove(pkgs[which])
            }
            .setPositiveButton("Save") { _, _ ->
                Prefs.setMutedNotifPackages(host, muted)
                host.refreshUi()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
