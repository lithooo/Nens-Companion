package com.mynotch.companion

import android.Manifest
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    internal val ioExec = Executors.newSingleThreadExecutor()
    internal val tpExec = Executors.newSingleThreadExecutor()
    internal val mediaExec = Executors.newFixedThreadPool(2)
    internal val mainHandler = Handler(Looper.getMainLooper())

    internal val homeCtrl = HomeTabController(this)
    internal val remoteCtrl = RemoteTabController(this)
    internal val trackpadCtrl = TrackpadTabController(this)
    internal val settingsCtrl = SettingsLabTabController(this)

    private var activeTab = 0
    private val navTabs = arrayOfNulls<TextView>(4)
    private lateinit var navIndicator: View
    private lateinit var navShell: FrameLayout
    internal lateinit var swipeRefresh: SwipeRefreshLayout
    private val pageContainers = arrayOfNulls<LinearLayout>(4)

    private var tabSwipeDownX = 0f
    private var tabSwipeDownY = 0f
    private var tabSwipeTracking = false

    private lateinit var titleSubTv: TextView
    private lateinit var pairBtn: Button

    private var mainNetCallback: ConnectivityManager.NetworkCallback? = null
    private val mainNetGen = AtomicLong(0L)
    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            pingNow(silent = true)
            refreshRemoteStatus()
            mainHandler.postDelayed(this, 30_000L)
        }
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshUi()
        }
    }

    private val pickFilesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) sendUris(uris)
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    private val galleryPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshUi()
        val msg = if (granted) "Gallery sync enabled ✓" else "Gallery permission denied"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MyNotchReceiverService.ensureChannels(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val d = resources.displayMetrics.density
        val pad = (18 * d).toInt()
        val btnH = (48 * d).toInt()

        val rootFrame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        val mainScroll = ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            isFillViewport = true
        }
        val scrollBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (16 * d).toInt(), pad, (108 * d).toInt())
        }

        // Top Header
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val brandTv = TextView(this).apply {
            text = "Nens Companion"
            textSize = 25f
            setTextColor(Color.parseColor("#F8FAFC"))
            setTypeface(null, Typeface.BOLD)
        }
        titleSubTv = TextView(this).apply {
            text = "Connect to PC"
            textSize = 12.5f
            setTextColor(Color.parseColor("#94A3B8"))
        }
        titleCol.addView(brandTv)
        titleCol.addView(titleSubTv)

        pairBtn = Button(this).apply {
            text = "Scan QR"
            textSize = 12f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
            setOnClickListener { startActivity(Intent(this@MainActivity, QrScanActivity::class.java)) }
        }
        headerRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(pairBtn)
        scrollBody.addView(headerRow, marginBottom((14 * d).toInt()))

        // Build 4 Tab Containers
        val homeTab = homeCtrl.build(d, pad, btnH)
        val remoteTab = remoteCtrl.build(d, pad)
        val trackpadTab = trackpadCtrl.build(d, pad)
        val settingsTab = settingsCtrl.build(d, pad)

        pageContainers[0] = homeTab
        pageContainers[1] = remoteTab
        pageContainers[2] = trackpadTab
        pageContainers[3] = settingsTab

        scrollBody.addView(homeTab)
        scrollBody.addView(remoteTab)
        scrollBody.addView(trackpadTab)
        scrollBody.addView(settingsTab)

        mainScroll.addView(scrollBody)
        swipeRefresh = SwipeRefreshLayout(this).apply {
            setProgressBackgroundColorSchemeColor(Color.parseColor("#121214"))
            setColorSchemeColors(Color.parseColor("#38BDF8"), Color.parseColor("#34D399"))
            addView(mainScroll)
            setOnRefreshListener {
                HapticHelper.tap(this)
                refreshAllDashboardData()
            }
        }
        rootFrame.addView(swipeRefresh, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))

        // Spring-Animated Floating Bottom Navigation Capsule
        val navPad = (6 * d).toInt()
        navShell = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6121214"))
                cornerRadius = 28 * d
            }
            setPadding(navPad, navPad, navPad, navPad)
        }
        navIndicator = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#27272E"))
                cornerRadius = 22 * d
            }
        }
        navShell.addView(navIndicator, FrameLayout.LayoutParams(100, (38 * d).toInt(), Gravity.START or Gravity.CENTER_VERTICAL))

        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val tabLabels = arrayOf("Home", "Remote", "Trackpad", "Settings")
        for (i in tabLabels.indices) {
            val tv = TextView(this).apply {
                text = tabLabels[i]
                textSize = 12.5f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setPadding((8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt())
                setOnClickListener {
                    HapticHelper.tap(it)
                    selectTab(i, animate = true)
                }
            }
            navTabs[i] = tv
            navRow.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        navShell.addView(navRow, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        navShell.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            positionNavIndicator(activeTab, animate = false)
        }

        rootFrame.addView(navShell, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM,
        ).apply {
            marginStart = (16 * d).toInt()
            marginEnd = (16 * d).toInt()
            bottomMargin = (14 * d).toInt()
        })

        setContentView(rootFrame)
        NetworkHelper.applySafeInsets(
            this,
            scrollBody,
            applyBottomPadding = true,
            floatingBottomView = navShell,
            floatingBottomBaseMargin = (14 * d).toInt(),
        )
        selectTab(0, animate = false)

        if (Prefs.getPairedPc(this) != null) {
            MyNotchReceiverService.start(this)
        }
    }

    internal fun sectionTitle(txt: String): TextView = TextView(this).apply {
        text = txt
        textSize = 15f
        setTextColor(Color.WHITE)
        setTypeface(null, Typeface.BOLD)
        setPadding(0, 0, 0, (4 * resources.displayMetrics.density).toInt())
    }

    internal fun bodyLabel(txt: String): TextView = TextView(this).apply {
        text = txt
        textSize = 12.5f
        setTextColor(Color.parseColor("#94A3B8"))
    }

    internal fun marginBottom(px: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { bottomMargin = px }

    internal fun launchFilePicker() {
        pickFilesLauncher.launch(arrayOf("*/*"))
    }

    internal fun launchGalleryPermission(perm: String) {
        galleryPermLauncher.launch(perm)
    }

    private fun positionNavIndicator(idx: Int, animate: Boolean) {
        if (!::navShell.isInitialized || !::navIndicator.isInitialized) return
        val pad = navShell.paddingLeft
        val innerW = (navShell.width - pad * 2).coerceAtLeast(40)
        val tabW = innerW / 4f
        val lp = navIndicator.layoutParams
        if (lp.width != tabW.roundToInt()) {
            lp.width = tabW.roundToInt()
            navIndicator.layoutParams = lp
        }
        val targetX = idx * tabW
        if (animate) {
            ObjectAnimator.ofFloat(navIndicator, View.TRANSLATION_X, targetX).apply {
                duration = 260L
                interpolator = OvershootInterpolator(0.85f)
                start()
            }
        } else {
            navIndicator.translationX = targetX
        }
    }

    internal fun selectTab(idx: Int, animate: Boolean = true) {
        activeTab = idx
        if (idx != 2 && trackpadCtrl.tpScreenOn) {
            trackpadCtrl.toggleEmbeddedScreen(false)
        }
        for (i in pageContainers.indices) {
            val page = pageContainers[i]
            if (page != null) {
                if (i == idx) {
                    if (page.visibility != View.VISIBLE) {
                        page.visibility = View.VISIBLE
                        if (animate) {
                            page.alpha = 0f
                            page.translationY = 10f
                            page.animate().alpha(1f).translationY(0f).setDuration(170L).start()
                        } else {
                            page.alpha = 1f
                            page.translationY = 0f
                        }
                    }
                } else {
                    page.visibility = View.GONE
                }
            }
            navTabs[i]?.setTextColor(Color.parseColor(if (i == idx) "#FFFFFF" else "#64748B"))
        }
        if (::swipeRefresh.isInitialized) {
            swipeRefresh.isEnabled = (idx == 0 || idx == 1)
        }
        positionNavIndicator(idx, animate)
        if (idx == 1) {
            refreshRemoteStatus()
            remoteCtrl.refreshAppVolumes()
            remoteCtrl.refreshAudioOutputs()
        }
        if (idx == 2) trackpadCtrl.loadEmbeddedMonitors()
    }

    private fun hitTestView(view: View?, rawX: Float, rawY: Float): Boolean {
        if (view == null || !view.isShown) return false
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        return rawX >= loc[0] && rawX <= loc[0] + view.width && rawY >= loc[1] && rawY <= loc[1] + view.height
    }

    private fun isTouchInsideSwipeExcludedControl(v: View, rawX: Float, rawY: Float): Boolean {
        if (!v.isShown) return false
        if (v is AppleCapsuleSliderView || v is HorizontalScrollView) {
            return hitTestView(v, rawX, rawY)
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                if (isTouchInsideSwipeExcludedControl(v.getChildAt(i), rawX, rawY)) {
                    return true
                }
            }
        }
        return false
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val d = resources.displayMetrics.density
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val blocked = (activeTab == 2 && hitTestView(trackpadCtrl.tpSurface, ev.rawX, ev.rawY)) ||
                    (activeTab == 1 && hitTestView(remoteCtrl.remoteMediaContent, ev.rawX, ev.rawY) && remoteCtrl.lastSessions.size > 1) ||
                    isTouchInsideSwipeExcludedControl(window.decorView, ev.rawX, ev.rawY)
                tabSwipeTracking = !blocked
                tabSwipeDownX = ev.rawX
                tabSwipeDownY = ev.rawY
            }
            MotionEvent.ACTION_UP -> {
                if (tabSwipeTracking) {
                    tabSwipeTracking = false
                    val dx = ev.rawX - tabSwipeDownX
                    val dy = ev.rawY - tabSwipeDownY
                    if (abs(dx) > 72f * d && abs(dx) > abs(dy) * 1.55f) {
                        val nextTab = (activeTab + if (dx < 0f) 1 else -1).coerceIn(0, 3)
                        if (nextTab != activeTab) {
                            HapticHelper.tap(navShell)
                            selectTab(nextTab, animate = true)
                            return true
                        }
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                tabSwipeTracking = false
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun refreshAllDashboardData() {
        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            swipeRefresh.isRefreshing = false
            return
        }
        pingNow(silent = true)
        refreshRemoteStatus()
        if (activeTab == 1) {
            remoteCtrl.refreshAppVolumes()
            remoteCtrl.refreshAudioOutputs()
        }
        mainHandler.postDelayed({
            if (::swipeRefresh.isInitialized) swipeRefresh.isRefreshing = false
        }, 1200L)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(MyNotchReceiverService.ACTION_BROADCAST_STATE)
        ContextCompat.registerReceiver(
            this,
            stateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        refreshUi()
        pingNow(silent = true)
        refreshRemoteStatus()
        if (activeTab == 1) remoteCtrl.refreshAppVolumes()
        registerMainNetworkWatcher()
        mainHandler.removeCallbacks(heartbeatRunnable)
        mainHandler.postDelayed(heartbeatRunnable, 30_000L)
    }

    private fun registerMainNetworkWatcher() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        if (mainNetCallback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = scheduleMainReconnect()
            override fun onLost(network: Network) = scheduleMainReconnect()
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = scheduleMainReconnect()
        }
        mainNetCallback = cb
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.registerNetworkCallback(req, cb) }
    }

    private fun unregisterMainNetworkWatcher() {
        val cb = mainNetCallback ?: return
        mainNetCallback = null
        runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(cb)
        }
    }

    private fun scheduleMainReconnect() {
        val gen = mainNetGen.incrementAndGet()
        val delays = longArrayOf(450L, 2_000L, 5_000L)
        fun attempt(idx: Int) {
            if (idx >= delays.size || mainNetGen.get() != gen) return
            mainHandler.postDelayed({
                if (mainNetGen.get() != gen) return@postDelayed
                val cfg = Prefs.getPairedPc(this) ?: return@postDelayed
                ioExec.execute {
                    val ok = runCatching {
                        HybridClient.sendHello(this, cfg, isPair = false)
                        HybridClient.fetchPcRemoteStatus(this, cfg)
                    }.isSuccess
                    if (ok) {
                        runOnUiThread {
                            refreshUi()
                            refreshRemoteStatus()
                        }
                    } else {
                        attempt(idx + 1)
                    }
                }
            }, delays[idx])
        }
        attempt(0)
    }

    override fun onPause() {
        super.onPause()
        trackpadCtrl.stopEmbeddedScreenStream()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
        remoteCtrl.updatePcAudioButtonUi()
        if (activeTab == 2 && trackpadCtrl.tpScreenOn) {
            trackpadCtrl.startEmbeddedScreenStream()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && Prefs.isAutoClipSyncEnabled(this)) {
            ClipboardSyncHelper.captureAndPush(
                ctx = this,
                force = false,
                allowOverlay = false,
                allowActivityFallback = false,
            )
        }
    }

    override fun onStop() {
        mainHandler.removeCallbacks(heartbeatRunnable)
        unregisterMainNetworkWatcher()
        runCatching { unregisterReceiver(stateReceiver) }
        super.onStop()
    }

    override fun onDestroy() {
        trackpadCtrl.destroy()
        PcAudioStreamPlayer.stop()
        tpExec.shutdown()
        mediaExec.shutdownNow()
        ioExec.shutdownNow()
        homeCtrl.evictCache()
        super.onDestroy()
    }

    internal fun confirmPowerAction(
        title: String,
        message: String,
        confirmLabel: String,
        action: String,
        destructive: Boolean = false,
    ) {
        val dlg = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(confirmLabel) { _, _ ->
                HapticHelper.tap(window.decorView)
                sendRemote(action)
            }
            .setNegativeButton("Cancel", null)
            .show()
        if (destructive) {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(Color.parseColor("#F43F5E"))
        }
    }

    internal fun pingNow(silent: Boolean = false) {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            try {
                val (route, ms) = HybridClient.measurePingMs(this, cfg)
                runOnUiThread {
                    refreshUi()
                    if (!silent) Toast.makeText(this, "${cfg.pcName} · $route (${ms}ms) ✓", Toast.LENGTH_SHORT).show()
                }
            } catch (t: Throwable) {
                Prefs.setLastRouteStatus(this, "Offline")
                runOnUiThread {
                    refreshUi()
                    if (!silent) Toast.makeText(this, "PC offline: ${t.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun sendUris(uris: List<Uri>) {
        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            Toast.makeText(this, "Pair your PC first", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "Sending ${uris.size} file(s) to ${cfg.pcName}...", Toast.LENGTH_SHORT).show()
        ioExec.execute {
            try {
                var lastRoute = "Wi-Fi"
                for (u in uris) {
                    val rec = HybridClient.sendUriToPc(this, cfg, u) { _, _, _ -> }
                    lastRoute = rec.route
                }
                runOnUiThread {
                    refreshUi()
                    Toast.makeText(this, "Sent via $lastRoute ✓", Toast.LENGTH_SHORT).show()
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    Toast.makeText(this, "Send error: ${t.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    internal fun requestBatteryExemption() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }.onFailure {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    internal fun refreshUi() {
        val cfg = Prefs.getPairedPc(this)
        val ips = NetworkHelper.detectLocalIps()
        if (cfg == null) {
            titleSubTv.text = "Connect to PC"
            pairBtn.text = "Scan QR"
        } else {
            val st = Prefs.getLastRouteStatus(this)
            titleSubTv.text = "${cfg.pcName} · $st"
            pairBtn.text = "Re-Pair"
        }
        homeCtrl.refresh(cfg, ips)
        remoteCtrl.refreshHeaderForConfig(cfg)
        settingsCtrl.refresh()
        NensAppWidgetProvider.requestUpdate(this)
    }

    internal fun pushClipboardNow() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ClipboardPushActivity.pushCurrentClipboard(this, cfg) { msg ->
            runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
        }
    }

    internal fun refreshRemoteStatus() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.fetchPcRemoteStatus(this, cfg) }
                .onSuccess { st ->
                    MyNotchReceiverService.syncMediaStatusFromUi(st)
                    runOnUiThread {
                        titleSubTv.text = "${st.pcName} · ${st.routeLabel} (${st.latencyMs}ms)"
                        homeCtrl.updatePcBattery(st)
                        remoteCtrl.showOnlineState()
                        remoteCtrl.onRemoteStatusSuccess(st)
                        refreshUi()
                        if (::swipeRefresh.isInitialized) swipeRefresh.isRefreshing = false
                    }
                }
                .onFailure {
                    Prefs.setLastRouteStatus(this, "Offline")
                    runOnUiThread {
                        remoteCtrl.showOfflineState()
                        refreshUi()
                        if (::swipeRefresh.isInitialized) swipeRefresh.isRefreshing = false
                    }
                }
        }
    }

    internal fun captureAndPreviewPcScreenshot() {
        val cfg = Prefs.getPairedPc(this) ?: return
        Toast.makeText(this, "Capturing ${cfg.pcName} screen...", Toast.LENGTH_SHORT).show()
        ioExec.execute {
            runCatching { HybridClient.fetchPcScreenshot(this, cfg, 0) }
                .onSuccess { (jpgBytes, route) ->
                    val bmp = BitmapFactory.decodeByteArray(jpgBytes, 0, jpgBytes.size)
                    if (bmp == null) {
                        runOnUiThread { Toast.makeText(this, "Invalid screenshot image", Toast.LENGTH_SHORT).show() }
                        return@onSuccess
                    }
                    runOnUiThread {
                        showScreenshotPreviewDialog(bmp, jpgBytes, cfg.pcName, route)
                    }
                }
                .onFailure { err ->
                    runOnUiThread { Toast.makeText(this, "Screenshot failed: ${err.message}", Toast.LENGTH_LONG).show() }
                }
        }
    }

    private fun showScreenshotPreviewDialog(bmp: Bitmap, jpgBytes: ByteArray, pcName: String, route: String) {
        val d = resources.displayMetrics.density
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            val p = (14 * d).toInt()
            setPadding(p, p, p, p)
        }
        val imgView = ImageView(this).apply {
            setImageBitmap(bmp)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val sub = TextView(this).apply {
            text = "$pcName · ${bmp.width}x${bmp.height} · via $route"
            textSize = 11.5f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, (8 * d).toInt(), 0, 0)
        }
        wrap.addView(imgView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (260 * d).toInt(),
        ))
        wrap.addView(sub)

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("PC Screenshot")
            .setView(wrap)
            .setPositiveButton("Save to Gallery") { _, _ ->
                saveScreenshotToGallery(jpgBytes, pcName)
            }
            .setNeutralButton("Share") { _, _ ->
                shareScreenshot(jpgBytes)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun saveScreenshotToGallery(jpgBytes: ByteArray, pcName: String) {
        ioExec.execute {
            runCatching {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fname = "Nens_${pcName}_$stamp.jpg"
                val cv = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fname)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Nens")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                    ?: error("MediaStore insert failed")
                contentResolver.openOutputStream(uri)?.use { it.write(jpgBytes) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cv.clear()
                    cv.put(MediaStore.Images.Media.IS_PENDING, 0)
                    contentResolver.update(uri, cv, null, null)
                }
            }.onSuccess {
                runOnUiThread { Toast.makeText(this, "Saved screenshot to Pictures/Nens ✓", Toast.LENGTH_SHORT).show() }
            }.onFailure { err ->
                runOnUiThread { Toast.makeText(this, "Save failed: ${err.message}", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun shareScreenshot(jpgBytes: ByteArray) {
        runCatching {
            val dir = File(cacheDir, "screenshots").apply { mkdirs() }
            val out = File(dir, "nens_pc_screenshot.jpg")
            out.writeBytes(jpgBytes)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", out)
            val si = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(si, "Share PC Screenshot"))
        }.onFailure {
            Toast.makeText(this, "Share failed: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    internal fun sendRemote(action: String, volumePct: Int? = null) {
        val cfg = Prefs.getPairedPc(this) ?: return
        val targetSid = if (action in setOf("play", "pause", "play_pause", "next", "prev")) remoteCtrl.selectedMediaSessionId else ""
        ioExec.execute {
            runCatching { HybridClient.sendPcRemoteAction(cfg, action, volumePct, sessionId = targetSid) }
                .onSuccess { res ->
                    runOnUiThread {
                        if (res.volumePct != null && res.muted != null) {
                            remoteCtrl.lastVolCommitMs = SystemClock.elapsedRealtime()
                            remoteCtrl.applyVolumeUi(res.volumePct, res.muted, fromCommit = true)
                        }
                    }
                    when (action) {
                        "lock" -> runOnUiThread { Toast.makeText(this, "PC Locked ✓", Toast.LENGTH_SHORT).show() }
                        "sleep" -> runOnUiThread { Toast.makeText(this, "Sleep sent ✓", Toast.LENGTH_SHORT).show() }
                        "monitor_off" -> runOnUiThread { Toast.makeText(this, "Display off ✓", Toast.LENGTH_SHORT).show() }
                        "restart" -> runOnUiThread { Toast.makeText(this, "Restarting PC...", Toast.LENGTH_SHORT).show() }
                        "shutdown" -> runOnUiThread { Toast.makeText(this, "Shutting down PC...", Toast.LENGTH_SHORT).show() }
                        "volume", "mute" -> {}
                        else -> {
                            Thread.sleep(90L)
                            refreshRemoteStatus()
                        }
                    }
                }
                .onFailure { t ->
                    runOnUiThread { Toast.makeText(this, "Remote failed: ${t.message}", Toast.LENGTH_SHORT).show() }
                }
        }
    }
}
