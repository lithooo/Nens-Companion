package com.mynotch.companion

import android.Manifest
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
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
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.text.TextUtils
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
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
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    private val ioExec = Executors.newSingleThreadExecutor()
    private val tpExec = Executors.newSingleThreadExecutor()
    private val mediaExec = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var activeTab = 0
    private val navTabs = arrayOfNulls<TextView>(4)
    private lateinit var navIndicator: View
    private lateinit var navShell: FrameLayout
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private val pageContainers = arrayOfNulls<LinearLayout>(4)

    // Swipe navigation state across main tabs
    private var tabSwipeDownX = 0f
    private var tabSwipeDownY = 0f
    private var tabSwipeTracking = false

    // Thumbnail & Album Art caches
    private val transferThumbCache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private var lastAlbumArtKey = ""
    private var cachedAlbumBitmap: Bitmap? = null

    // Home Bento Tab Views
    private lateinit var titleSubTv: TextView
    private lateinit var pairBtn: Button
    private lateinit var routeBadge: TextView
    private lateinit var homePcBatTv: TextView
    private lateinit var pingBtn: Button
    private lateinit var pcDetailTv: TextView
    private lateinit var ipsDetailTv: TextView
    private lateinit var homeMiniMediaCard: LinearLayout
    private lateinit var homeMiniArtImg: ImageView
    private lateinit var homeMiniTrackTv: TextView
    private lateinit var homeMiniSubTv: TextView
    private lateinit var homeMiniPlayBtn: Button
    private lateinit var homeMiniNextBtn: Button
    private lateinit var camShelfBtn: Button
    private lateinit var docScanBtn: Button
    private lateinit var camAiBtn: Button
    private lateinit var webcamBtn: Button
    private lateinit var focusBtn: Button
    private lateinit var clipHistBtn: Button
    private lateinit var sendBtn: Button
    private lateinit var clipPcBtn: Button
    private lateinit var voiceMemoBtn: Button
    private lateinit var openTrackpadBtn: Button
    private lateinit var pcFilesBtn: Button
    private lateinit var historyContainer: LinearLayout

    // Remote Tab Views
    private data class AppMixerRowHolder(
        val pid: Int,
        val displayName: String,
        val nameTv: TextView,
        val muteBtn: Button,
        val slider: AppleCapsuleSliderView,
        var muted: Boolean,
        var lastCommitMs: Long = 0L,
    )

    private lateinit var remoteGlowBanner: View
    private lateinit var remoteHeaderSub: TextView
    private lateinit var remoteSessionsScroll: HorizontalScrollView
    private lateinit var remoteSessionsRow: LinearLayout
    private lateinit var remoteMediaContent: LinearLayout
    private lateinit var remoteAlbumArtImg: ImageView
    private lateinit var remoteTrackTv: TextView
    private lateinit var remoteArtistTv: TextView
    private lateinit var remotePlayBtn: Button
    private lateinit var remotePcAudioBtn: Button
    private lateinit var remoteVolLabelTv: TextView
    private lateinit var remoteVolSlider: AppleCapsuleSliderView
    private lateinit var remoteMuteBtn: Button
    private lateinit var audioOutputScroll: HorizontalScrollView
    private lateinit var audioOutputRow: LinearLayout
    private lateinit var appVolContainer: LinearLayout
    private val appMixerRows = linkedMapOf<Int, AppMixerRowHolder>()
    private var lastVolCommitMs = 0L
    private var lastVolumePct = 50
    private var lastMuted = false
    private var lastDynamicAccentColor = Color.parseColor("#38BDF8")
    private var selectedMediaSessionId: String = ""
    private var lastSessions: List<MediaSessionItem> = emptyList()
    private var lastAppVolumes: List<AppAudioSessionItem> = emptyList()
    private var lastAudioOutputs: List<AudioOutputDeviceItem> = emptyList()

    // Trackpad Tab Views
    private lateinit var tpSurface: FrameLayout
    private lateinit var tpScreenToggleBtn: Button
    private lateinit var tpQualityBtn: Button
    private lateinit var tpMonitorBtn: Button
    private lateinit var tpScreenImg: ImageView
    private lateinit var tpHintTv: TextView
    private lateinit var tpDragHalo: DragHaloOverlayView
    private lateinit var tpSensLabelTv: TextView
    private lateinit var tpSensSlider: AppleCapsuleSliderView
    private var tpSocket: HybridClient.TrackpadSocketClient? = null
    private var tpScreenOn = false
    private var tpSharpQuality = false
    private var tpMonitors: List<MonitorInfo> = listOf(MonitorInfo(0, "Display 1", 1920, 1080, true))
    private var tpMonIdx = 0
    private var tpStreamStop = AtomicBoolean(true)
    private val tpStreamGen = AtomicLong(0L)
    private val tpStreamSocketRef = AtomicReference<Socket?>(null)
    private var tpStreamThread: Thread? = null
    private var mainNetCallback: ConnectivityManager.NetworkCallback? = null
    private val mainNetGen = AtomicLong(0L)
    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            pingNow(silent = true)
            refreshRemoteStatus()
            mainHandler.postDelayed(this, 30_000L)
        }
    }

    // Embedded Trackpad gesture state
    private var tpLastX = 0f
    private var tpLastY = 0f
    private var tpLastMidY = 0f
    private var tpDownX = 0f
    private var tpDownY = 0f
    private var tpDownMs = 0L
    private var tpLastTapUpMs = 0L
    private var tpLastTapUpX = 0f
    private var tpLastTapUpY = 0f
    private var tpDragHold = false
    private var tpMaxPointers = 0
    private var tpMoved = false
    private var tpAccDx = 0f
    private var tpAccDy = 0f
    private var tpAccScroll = 0f
    private var tpFlushPending = false
    private var tpSlop = 12f

    // Settings & Permissions Health Views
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

    private var lastAmbientRgb = intArrayOf(56, 189, 248)

    private val tpFlushRunnable = Runnable {
        tpFlushPending = false
        val dx = tpAccDx.roundToInt()
        val dy = tpAccDy.roundToInt()
        val sc = tpAccScroll.roundToInt()
        tpAccDx -= dx
        tpAccDy -= dy
        tpAccScroll -= sc
        val sock = ensureTrackpadSocket() ?: return@Runnable
        if (dx != 0 || dy != 0) tpExec.execute { sock.sendMove(dx, dy) }
        if (sc != 0) tpExec.execute { sock.sendScroll(sc) }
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
        tpSlop = ViewConfiguration.get(this).scaledTouchSlop.toFloat().coerceAtLeast(10f)
        tpSharpQuality = Prefs.isStreamSharpMode(this)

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
        val homeTab = buildHomeTab(d, pad, btnH)
        val remoteTab = buildRemoteTab(d, pad)
        val trackpadTab = buildTrackpadTab(d, pad)
        val settingsTab = buildSettingsAndLabTab(d, pad)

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

    private fun buildHomeTab(d: Float, pad: Int, btnH: Int): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Hero Bento Card: Connection + PC Battery
        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (15 * d).toInt(), pad, (15 * d).toInt())
        }
        val statusTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        routeBadge = TextView(this).apply {
            text = "● Connect to PC"
            textSize = 14.5f
            setTextColor(Color.parseColor("#FBBF24"))
            setTypeface(null, Typeface.BOLD)
        }
        homePcBatTv = TextView(this).apply {
            text = ""
            textSize = 11.5f
            setTextColor(Color.parseColor("#34D399"))
            setTypeface(null, Typeface.BOLD)
            visibility = View.GONE
            setPadding(0, 0, (8 * d).toInt(), 0)
        }
        pingBtn = Button(this).apply {
            text = "Ping"
            textSize = 11.5f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
            setOnClickListener { pingNow() }
        }
        statusTop.addView(routeBadge, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        statusTop.addView(homePcBatTv)
        statusTop.addView(pingBtn)

        pcDetailTv = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, (8 * d).toInt(), 0, (3 * d).toInt())
        }
        ipsDetailTv = TextView(this).apply {
            textSize = 11.5f
            setTextColor(Color.parseColor("#64748B"))
        }
        statusCard.addView(statusTop)
        statusCard.addView(pcDetailTv)
        statusCard.addView(ipsDetailTv)
        col.addView(statusCard, marginBottom((10 * d).toInt()))

        // Live Mini Media Bento Card (tap opens Remote)
        homeMiniMediaCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
            setOnClickListener {
                HapticHelper.tap(it)
                selectTab(1, animate = true)
            }
        }
        val artWrap = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A1A1D"))
                cornerRadius = 12 * d
            }
            clipToOutline = true
        }
        homeMiniArtImg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(android.R.drawable.ic_media_play)
            setColorFilter(Color.parseColor("#38BDF8"))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        artWrap.addView(homeMiniArtImg)

        val miniInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        homeMiniTrackTv = TextView(this).apply {
            text = "No Active PC Media"
            textSize = 13.5f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        homeMiniSubTv = TextView(this).apply {
            text = "Tap to open Remote & Per-App Mixer"
            textSize = 11.5f
            setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        miniInfo.addView(homeMiniTrackTv)
        miniInfo.addView(homeMiniSubTv)

        homeMiniPlayBtn = Button(this).apply {
            text = "⏯"
            textSize = 13f
            setTextColor(Color.BLACK)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener {
                HapticHelper.tap(it)
                sendRemote("play_pause")
            }
        }
        homeMiniNextBtn = Button(this).apply {
            text = "⏭"
            textSize = 12.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_chip)
            setOnClickListener {
                HapticHelper.tap(it)
                sendRemote("next")
            }
        }
        homeMiniMediaCard.addView(artWrap, LinearLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt()).apply { marginEnd = (10 * d).toInt() })
        homeMiniMediaCard.addView(miniInfo, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        homeMiniMediaCard.addView(homeMiniPlayBtn, LinearLayout.LayoutParams((40 * d).toInt(), (36 * d).toInt()).apply { marginEnd = (6 * d).toInt() })
        homeMiniMediaCard.addView(homeMiniNextBtn, LinearLayout.LayoutParams((40 * d).toInt(), (36 * d).toInt()))
        col.addView(homeMiniMediaCard, marginBottom((12 * d).toInt()))

        // Bento Row 1: Camera -> Shelf | Scan Doc -> PDF
        val camRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        camShelfBtn = Button(this).apply {
            text = "Camera → Shelf"
            textSize = 13f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, ContinuityCameraActivity::class.java).putExtra("target_ai", false))
            }
        }
        docScanBtn = Button(this).apply {
            text = "Scan Doc → PDF"
            textSize = 13f
            setTextColor(Color.parseColor("#A7F3D0"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_emerald)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, ContinuityCameraActivity::class.java).putExtra("scan_doc", true))
            }
        }
        camRow.addView(camShelfBtn, LinearLayout.LayoutParams(0, btnH, 1f).apply { marginEnd = (10 * d).toInt() })
        camRow.addView(docScanBtn, LinearLayout.LayoutParams(0, btnH, 1f))
        col.addView(camRow, marginBottom((10 * d).toInt()))

        // Bento Row 2: Camera -> Ask AI | Wireless Webcam
        val aiCamRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        camAiBtn = Button(this).apply {
            text = "Camera → Ask AI"
            textSize = 13f
            setTextColor(Color.parseColor("#E0F2FE"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, ContinuityCameraActivity::class.java).putExtra("target_ai", true))
            }
        }
        webcamBtn = Button(this).apply {
            text = "Wireless Webcam"
            textSize = 13f
            setTextColor(Color.parseColor("#38BDF8"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, WirelessWebcamActivity::class.java))
            }
        }
        aiCamRow.addView(camAiBtn, LinearLayout.LayoutParams(0, btnH, 1f).apply { marginEnd = (10 * d).toInt() })
        aiCamRow.addView(webcamBtn, LinearLayout.LayoutParams(0, btnH, 1f))
        col.addView(aiCamRow, marginBottom((10 * d).toInt()))

        // Bento Row 3: PC Focus Mixer | PC Clipboard History
        val toolsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        focusBtn = Button(this).apply {
            text = "PC Focus Mixer"
            textSize = 13f
            setTextColor(Color.parseColor("#A7F3D0"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, FocusMixerActivity::class.java))
            }
        }
        clipHistBtn = Button(this).apply {
            text = "PC Clipboard"
            textSize = 13f
            setTextColor(Color.parseColor("#BAE6FD"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, ClipboardHistoryActivity::class.java))
            }
        }
        toolsRow.addView(focusBtn, LinearLayout.LayoutParams(0, btnH, 1f).apply { marginEnd = (10 * d).toInt() })
        toolsRow.addView(clipHistBtn, LinearLayout.LayoutParams(0, btnH, 1f))
        col.addView(toolsRow, marginBottom((10 * d).toInt()))

        // Bento Row 4: Send Files | Push Clipboard
        val fileRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sendBtn = Button(this).apply {
            text = "Send Files"
            textSize = 13f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { pickFilesLauncher.launch(arrayOf("*/*")) }
        }
        clipPcBtn = Button(this).apply {
            text = "Push Clipboard"
            textSize = 13f
            setTextColor(Color.parseColor("#E0F2FE"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { pushClipboardNow() }
        }
        fileRow.addView(sendBtn, LinearLayout.LayoutParams(0, btnH, 1f).apply { marginEnd = (10 * d).toInt() })
        fileRow.addView(clipPcBtn, LinearLayout.LayoutParams(0, btnH, 1f))
        col.addView(fileRow, marginBottom((10 * d).toInt()))

        // Bento Row 5: Voice Memo (Audio only) | Live Screen & Pad
        val studioRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        voiceMemoBtn = Button(this).apply {
            text = "Voice Memo"
            textSize = 13f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { startActivity(Intent(this@MainActivity, VoiceMemoActivity::class.java)) }
        }
        openTrackpadBtn = Button(this).apply {
            text = "Live Screen & Pad"
            textSize = 13f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, TrackpadActivity::class.java))
            }
        }
        studioRow.addView(voiceMemoBtn, LinearLayout.LayoutParams(0, btnH, 1f).apply { marginEnd = (10 * d).toInt() })
        studioRow.addView(openTrackpadBtn, LinearLayout.LayoutParams(0, btnH, 1f))
        col.addView(studioRow, marginBottom((10 * d).toInt()))

        pcFilesBtn = Button(this).apply {
            text = "Browse PC Files (Thumbnails & Search)"
            textSize = 13f
            setTextColor(Color.parseColor("#E0F2FE"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, PcFilesActivity::class.java))
            }
        }
        col.addView(pcFilesBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, btnH).apply {
            bottomMargin = (16 * d).toInt()
        })

        val histTitle = TextView(this).apply {
            text = "Recent Transfers"
            textSize = 15.5f
            setTextColor(Color.parseColor("#F8FAFC"))
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        col.addView(histTitle)

        historyContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(historyContainer)
        return col
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildRemoteTab(d: Float, pad: Int): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val mediaCard = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#121214"))
                cornerRadius = 20 * d
            }
            clipToOutline = true
        }
        remoteGlowBanner = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (165 * d).toInt(),
            )
        }
        mediaCard.addView(remoteGlowBanner)

        val mediaInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (16 * d).toInt(), pad, (16 * d).toInt())
        }
        val hdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        remoteHeaderSub = TextView(this).apply {
            text = "Now Playing · PC"
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
        }
        val refBtn = Button(this).apply {
            text = "Refresh"
            textSize = 11.5f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt())
            setOnClickListener {
                refreshRemoteStatus()
                refreshAppVolumes()
            }
        }
        hdr.addView(remoteHeaderSub, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        hdr.addView(refBtn)
        mediaInner.addView(hdr)

        remoteSessionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        remoteSessionsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            setPadding(0, (10 * d).toInt(), 0, (4 * d).toInt())
            addView(remoteSessionsRow)
        }
        mediaInner.addView(remoteSessionsScroll)

        // Swipeable Media Cover + Title Block
        remoteMediaContent = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (10 * d).toInt(), 0, (14 * d).toInt())
        }
        val coverFrame = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A1A1D"))
                cornerRadius = 16 * d
            }
            clipToOutline = true
        }
        remoteAlbumArtImg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(android.R.drawable.ic_media_play)
            setColorFilter(Color.parseColor("#38BDF8"))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        coverFrame.addView(remoteAlbumArtImg)

        val textStack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        remoteTrackTv = TextView(this).apply {
            text = "No Active Media"
            textSize = 17.5f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        remoteArtistTv = TextView(this).apply {
            text = "Play music or video on your PC (swipe to switch)"
            textSize = 12.5f
            setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, (4 * d).toInt(), 0, 0)
        }
        textStack.addView(remoteTrackTv)
        textStack.addView(remoteArtistTv)

        remoteMediaContent.addView(coverFrame, LinearLayout.LayoutParams((68 * d).toInt(), (68 * d).toInt()).apply {
            marginEnd = (14 * d).toInt()
        })
        remoteMediaContent.addView(textStack, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        var swipeDownX = 0f
        var swipeDownY = 0f
        remoteMediaContent.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    swipeDownX = ev.x
                    swipeDownY = ev.y
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = ev.x - swipeDownX
                    val dy = ev.y - swipeDownY
                    if (abs(dx) > 48f * d && abs(dx) > abs(dy) && lastSessions.size > 1) {
                        cycleMediaSession(dir = if (dx < 0) 1 else -1)
                        HapticHelper.tap(v)
                    }
                    true
                }
                else -> false
            }
        }
        mediaInner.addView(remoteMediaContent)

        val ctrlRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val prevBtn = Button(this).apply {
            text = "⏮ Prev"
            textSize = 13.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { sendRemote("prev") }
        }
        remotePlayBtn = Button(this).apply {
            text = "Play / Pause"
            textSize = 14f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener { sendRemote("play_pause") }
        }
        val nextBtn = Button(this).apply {
            text = "Next ⏭"
            textSize = 13.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { sendRemote("next") }
        }
        ctrlRow.addView(prevBtn, LinearLayout.LayoutParams(0, (48 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        ctrlRow.addView(remotePlayBtn, LinearLayout.LayoutParams(0, (48 * d).toInt(), 1.4f).apply { marginEnd = (8 * d).toInt() })
        ctrlRow.addView(nextBtn, LinearLayout.LayoutParams(0, (48 * d).toInt(), 1f))
        mediaInner.addView(ctrlRow)
        mediaCard.addView(mediaInner)
        col.addView(mediaCard, marginBottom((12 * d).toInt()))

        // PC Audio -> Phone Headphones + Focus & Clipboard Quick Sheets
        val streamCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        remotePcAudioBtn = Button(this).apply {
            text = "Listen to PC Audio on Phone: OFF"
            textSize = 13f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { togglePcAudioStream() }
        }
        streamCard.addView(remotePcAudioBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (46 * d).toInt()).apply {
            bottomMargin = (8 * d).toInt()
        })
        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val openFocusBtn = Button(this).apply {
            text = "Focus & Sound Mixer"
            textSize = 12.5f
            setTextColor(Color.parseColor("#A7F3D0"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { startActivity(Intent(this@MainActivity, FocusMixerActivity::class.java)) }
        }
        val openClipBtn = Button(this).apply {
            text = "PC Clipboard (15)"
            textSize = 12.5f
            setTextColor(Color.parseColor("#BAE6FD"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { startActivity(Intent(this@MainActivity, ClipboardHistoryActivity::class.java)) }
        }
        quickRow.addView(openFocusBtn, LinearLayout.LayoutParams(0, (42 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        quickRow.addView(openClipBtn, LinearLayout.LayoutParams(0, (42 * d).toInt(), 1f))
        streamCard.addView(quickRow)
        col.addView(streamCard, marginBottom((12 * d).toInt()))

        // System Volume Capsule Card
        val volCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        val volTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        remoteVolLabelTv = TextView(this).apply {
            text = "System Volume · --%"
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        remoteMuteBtn = Button(this).apply {
            text = "Mute"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_chip)
            setOnClickListener { sendRemote("mute") }
        }
        volTop.addView(remoteVolLabelTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        volTop.addView(remoteMuteBtn)
        volCard.addView(volTop, marginBottom((8 * d).toInt()))

        remoteVolSlider = AppleCapsuleSliderView(this).apply {
            onProgressLive = { pct ->
                remoteVolLabelTv.text = "System Volume · $pct%"
            }
            onProgressCommit = { pct ->
                lastVolCommitMs = SystemClock.elapsedRealtime()
                lastVolumePct = pct
                lastMuted = false
                remoteVolLabelTv.text = "System Volume · $pct%"
                sendRemote("volume", pct)
            }
        }
        volCard.addView(remoteVolSlider, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        col.addView(volCard, marginBottom((12 * d).toInt()))

        // PC Audio Output Switcher Card
        val outCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        val outHdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val outTitle = TextView(this).apply {
            text = "PC Audio Output"
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        val outRefBtn = Button(this).apply {
            text = "Scan"
            textSize = 11.5f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt())
            setOnClickListener {
                HapticHelper.tap(it)
                refreshAudioOutputs()
            }
        }
        outHdr.addView(outTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        outHdr.addView(outRefBtn)
        outCard.addView(outHdr, marginBottom((8 * d).toInt()))

        audioOutputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        audioOutputScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(audioOutputRow)
        }
        outCard.addView(audioOutputScroll)
        col.addView(outCard, marginBottom((12 * d).toInt()))

        // Per-App Volume Mixer Card (WASAPI)
        val appMixerCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        val appMixerHdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appMixerTitle = TextView(this).apply {
            text = "Per-App Volume Mixer"
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        val refreshAppsBtn = Button(this).apply {
            text = "Sync"
            textSize = 11.5f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt())
            setOnClickListener { refreshAppVolumes() }
        }
        appMixerHdr.addView(appMixerTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        appMixerHdr.addView(refreshAppsBtn)
        appMixerCard.addView(appMixerHdr, marginBottom((8 * d).toInt()))

        appVolContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        appVolContainer.addView(bodyLabel("No active Windows audio apps yet."))
        appMixerCard.addView(appVolContainer)
        col.addView(appMixerCard, marginBottom((12 * d).toInt()))

        // Power Actions Row
        val pwrCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        val pwrTitle = TextView(this).apply {
            text = "PC Power"
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B8"))
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        pwrCard.addView(pwrTitle)

        val pwrRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val lockBtn = Button(this).apply {
            text = "Lock PC"
            textSize = 12.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                confirmPowerAction("Lock Windows PC?", "Your PC screen will lock immediately.", "Lock", "lock")
            }
        }
        val dispBtn = Button(this).apply {
            text = "Display Off"
            textSize = 12.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                confirmPowerAction("Turn Off PC Display?", "Moves monitor(s) into power-saving standby.", "Turn Off", "monitor_off")
            }
        }
        val sleepBtn = Button(this).apply {
            text = "Sleep"
            textSize = 12.5f
            setTextColor(Color.parseColor("#FCA5A5"))
            setBackgroundResource(R.drawable.btn_rose)
            setOnClickListener {
                confirmPowerAction("Put PC to Sleep?", "Active remote streams will disconnect.", "Sleep", "sleep")
            }
        }
        pwrRow.addView(lockBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        pwrRow.addView(dispBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        pwrRow.addView(sleepBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 0.9f))
        pwrCard.addView(pwrRow)

        val shotBtn = Button(this).apply {
            text = "Screenshot PC (Full Resolution)"
            textSize = 13f
            setTextColor(Color.parseColor("#E0F2FE"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { captureAndPreviewPcScreenshot() }
        }
        pwrCard.addView(shotBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (46 * d).toInt(),
        ).apply {
            topMargin = (10 * d).toInt()
        })
        col.addView(pwrCard)

        updateAmbientGlowBackground(lastAmbientRgb)
        return col
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildTrackpadTab(d: Float, pad: Int): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Top Toggle Bar
        val topBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tpScreenToggleBtn = Button(this).apply {
            text = "Screen: OFF"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                HapticHelper.tap(it)
                toggleEmbeddedScreen(!tpScreenOn)
            }
        }
        tpQualityBtn = Button(this).apply {
            text = if (tpSharpQuality) "Sharp" else "Smooth"
            textSize = 11.5f
            setTextColor(Color.parseColor(if (tpSharpQuality) "#38BDF8" else "#34D399"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                HapticHelper.tap(it)
                tpSharpQuality = !tpSharpQuality
                Prefs.setStreamSharpMode(this@MainActivity, tpSharpQuality)
                text = if (tpSharpQuality) "Sharp" else "Smooth"
                setTextColor(Color.parseColor(if (tpSharpQuality) "#38BDF8" else "#34D399"))
                if (tpScreenOn) {
                    stopEmbeddedScreenStream()
                    startEmbeddedScreenStream()
                }
            }
        }
        tpMonitorBtn = Button(this).apply {
            text = "Disp 1"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { cycleEmbeddedMonitor() }
        }
        val kbBtn = Button(this).apply {
            text = "⌨"
            textSize = 12f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.btn_secondary)
        }
        val fsLaunchBtn = Button(this).apply {
            text = "Full"
            textSize = 11.5f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener {
                val wasScreenOn = tpScreenOn
                toggleEmbeddedScreen(false)
                startActivity(
                    Intent(this@MainActivity, TrackpadActivity::class.java)
                        .putExtra("start_screen", wasScreenOn)
                        .putExtra("monitor_index", tpMonIdx)
                )
            }
        }
        topBar.addView(tpScreenToggleBtn, LinearLayout.LayoutParams(0, (42 * d).toInt(), 1.15f).apply { marginEnd = (5 * d).toInt() })
        topBar.addView(tpQualityBtn, LinearLayout.LayoutParams(0, (42 * d).toInt(), 0.85f).apply { marginEnd = (5 * d).toInt() })
        topBar.addView(tpMonitorBtn, LinearLayout.LayoutParams(0, (42 * d).toInt(), 0.85f).apply { marginEnd = (5 * d).toInt() })
        topBar.addView(kbBtn, LinearLayout.LayoutParams(0, (42 * d).toInt(), 0.58f).apply { marginEnd = (5 * d).toInt() })
        topBar.addView(fsLaunchBtn, LinearLayout.LayoutParams(0, (42 * d).toInt(), 0.65f))
        col.addView(topBar, marginBottom((10 * d).toInt()))

        // Embedded Trackpad + Screen Surface + Cyan Drag-Lock Halo
        tpSurface = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.trackpad_surface)
            clipToOutline = true
        }
        tpScreenImg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        tpHintTv = TextView(this).apply {
            text = "Relative Trackpad\n1-Finger Move / Tap = Left Click\n2-Finger Drag = Scroll · 2-Finger Tap = Right Click\nDouble-Tap & Hold = Drag Items (Cyan Halo)"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#64748B"))
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            )
        }
        tpDragHalo = DragHaloOverlayView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        tpSurface.addView(tpScreenImg)
        tpSurface.addView(tpHintTv)
        tpSurface.addView(tpDragHalo)

        tpSurface.setOnTouchListener { view, ev ->
            val now = System.currentTimeMillis()
            val sens = Prefs.getTrackpadSensitivity(this)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                    tpLastX = ev.x
                    tpLastY = ev.y
                    tpDownX = ev.x
                    tpDownY = ev.y
                    tpDownMs = now
                    tpMaxPointers = 1
                    tpMoved = false
                    tpDragHold = false
                    if ((now - tpLastTapUpMs) < 280L && hypot((ev.x - tpLastTapUpX).toDouble(), (ev.y - tpLastTapUpY).toDouble()) < 55f * d) {
                        tpDragHold = true
                        tpMoved = true
                        HapticHelper.dragLockEngage(view)
                        tpDragHalo.setHalo(true, ev.x, ev.y)
                        ensureTrackpadSocket()?.let { s -> tpExec.execute { s.sendMouseDown("left") } }
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    tpMaxPointers = maxOf(tpMaxPointers, ev.pointerCount)
                    if (tpDragHold) {
                        tpDragHold = false
                        tpDragHalo.setHalo(false, ev.x, ev.y)
                        ensureTrackpadSocket()?.let { s -> tpExec.execute { s.sendMouseUp("left") } }
                    }
                    if (ev.pointerCount >= 2) {
                        tpLastMidY = (ev.getY(0) + ev.getY(1)) * 0.5f
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (tpDragHold) {
                        tpDragHalo.setHalo(true, ev.x, ev.y)
                    }
                    if (ev.pointerCount >= 2) {
                        tpMaxPointers = maxOf(tpMaxPointers, ev.pointerCount)
                        val midY = (ev.getY(0) + ev.getY(1)) * 0.5f
                        val dy = midY - tpLastMidY
                        tpLastMidY = midY
                        if (abs(dy) > 1.2f) {
                            tpMoved = true
                            tpAccScroll += dy * 1.4f
                            scheduleTpFlush()
                        }
                    } else if (ev.pointerCount == 1 && tpMaxPointers == 1) {
                        val dx = (ev.x - tpLastX) * sens
                        val dy = (ev.y - tpLastY) * sens
                        tpLastX = ev.x
                        tpLastY = ev.y
                        if (!tpMoved && hypot((ev.x - tpDownX).toDouble(), (ev.y - tpDownY).toDouble()) > tpSlop) {
                            tpMoved = true
                        }
                        tpAccDx += dx
                        tpAccDy += dy
                        scheduleTpFlush()
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val elapsed = now - tpDownMs
                    if (!tpMoved && tpMaxPointers >= 2 && ev.pointerCount == 2 && elapsed < 360L) {
                        HapticHelper.tap(view)
                        ensureTrackpadSocket()?.let { s -> tpExec.execute { s.sendClick("right") } }
                        tpMoved = true
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                    val elapsed = now - tpDownMs
                    if (tpDragHold) {
                        tpDragHold = false
                        tpDragHalo.setHalo(false, ev.x, ev.y)
                        HapticHelper.tap(view)
                        ensureTrackpadSocket()?.let { s -> tpExec.execute { s.sendMouseUp("left") } }
                    } else if (!tpMoved && elapsed < 280L) {
                        HapticHelper.tap(view)
                        val btn = if (tpMaxPointers >= 2) "right" else "left"
                        ensureTrackpadSocket()?.let { s -> tpExec.execute { s.sendClick(btn) } }
                        if (tpMaxPointers == 1) {
                            tpLastTapUpMs = now
                            tpLastTapUpX = ev.x
                            tpLastTapUpY = ev.y
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                    if (tpDragHold) {
                        tpDragHold = false
                        tpDragHalo.setHalo(false, ev.x, ev.y)
                        ensureTrackpadSocket()?.let { s -> tpExec.execute { s.sendMouseUp("left") } }
                    }
                    true
                }
                else -> false
            }
        }
        col.addView(tpSurface, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (264 * d).toInt(),
        ).apply { bottomMargin = (8 * d).toInt() })

        // Mobile Unicode Keyboard Sentinel + Scrollable OLED PC Shortcut Bar
        NetworkHelper.attachRemoteKeyboardAndShortcutBar(
            activity = this,
            parent = col,
            toggleButton = kbBtn,
            onText = { txt -> ensureTrackpadSocket()?.let { s -> tpExec.execute { s.sendText(txt) } } },
            onKey = { k -> ensureTrackpadSocket()?.let { s -> tpExec.execute { s.sendKey(k) } } },
            onCombo = { c -> ensureTrackpadSocket()?.let { s -> tpExec.execute { s.sendCombo(c) } } },
        )

        // Trackpad Sensitivity Card
        val sensCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (12 * d).toInt(), pad, (12 * d).toInt())
        }
        val curSens = Prefs.getTrackpadSensitivity(this)
        tpSensLabelTv = TextView(this).apply {
            text = "Cursor Sensitivity · ${String.format(Locale.US, "%.2fx", curSens)}"
            textSize = 13f
            setTextColor(Color.parseColor("#CBD5E1"))
        }
        tpSensSlider = AppleCapsuleSliderView(this).apply {
            progress = (((curSens - 0.6f) / 2.6f) * 100f).roundToInt().coerceIn(0, 100)
            onProgressLive = { p ->
                val s = 0.6f + (p / 100f) * 2.6f
                tpSensLabelTv.text = "Cursor Sensitivity · ${String.format(Locale.US, "%.2fx", s)}"
            }
            onProgressCommit = { p ->
                val s = 0.6f + (p / 100f) * 2.6f
                Prefs.setTrackpadSensitivity(this@MainActivity, s)
            }
        }
        sensCard.addView(tpSensLabelTv, marginBottom((6 * d).toInt()))
        sensCard.addView(tpSensSlider)
        col.addView(sensCard)

        return col
    }

    private fun buildSettingsAndLabTab(d: Float, pad: Int): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // 0. Unified Permissions Health Card (4 Live Green/Amber Dots)
        val healthCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        healthCard.addView(sectionTitle("Permissions Health"))
        healthCard.addView(bodyLabel("Tap any amber indicator below to open its exact Android setting."))

        val dotsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (10 * d).toInt(), 0, 0)
        }
        val healthSpecs = listOf(
            "Access" to {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            "Overlay" to {
                val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                runCatching { startActivity(i) }.onFailure {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                }
            },
            "Notifs" to {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
            "Battery" to {
                requestBatteryExemption()
            },
        )
        healthSpecs.forEachIndexed { idx, (lbl, action) ->
            val pill = LinearLayout(this).apply {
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
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#FBBF24"))
                }
            }
            healthDots[idx] = dot
            val tv = TextView(this).apply {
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
        col.addView(healthCard, marginBottom((12 * d).toInt()))

        // 1. Background Clipboard & Overlay Card
        val clipCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        clipCard.addView(sectionTitle("Automatic Background Clipboard Sync"))
        clipSyncStatusTv = bodyLabel("")
        clipCard.addView(clipSyncStatusTv, marginBottom((10 * d).toInt()))
        val csRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        clipSyncToggleBtn = Button(this).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                Prefs.setAutoClipSyncEnabled(this@MainActivity, !Prefs.isAutoClipSyncEnabled(this@MainActivity))
                refreshUi()
            }
        }
        clipAccessBtn = Button(this).apply {
            text = "Accessibility"
            textSize = 12f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                Toast.makeText(this@MainActivity, "Enable 'Nens Auto-Sync Clipboard' under Downloaded Apps", Toast.LENGTH_LONG).show()
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        csRow.addView(clipSyncToggleBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (8 * d).toInt() })
        csRow.addView(clipAccessBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f))
        clipCard.addView(csRow, marginBottom((10 * d).toInt()))

        overlayStatusTv = bodyLabel("")
        overlayBtn = Button(this).apply {
            text = "Grant Display Over Apps"
            textSize = 12f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                runCatching { startActivity(i) }.onFailure {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                }
            }
        }
        clipCard.addView(overlayStatusTv, marginBottom((6 * d).toInt()))
        clipCard.addView(overlayBtn, marginBottom((10 * d).toInt()))

        adbLogsStatusTv = bodyLabel("")
        val copyAdbBtn = Button(this).apply {
            text = "Copy Optional ADB READ_LOGS Command"
            textSize = 11.5f
            setTextColor(Color.parseColor("#94A3B8"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                val cmd = "adb shell pm grant $packageName android.permission.READ_LOGS"
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("ADB Command", cmd))
                Toast.makeText(this@MainActivity, "Copied ADB command to clipboard", Toast.LENGTH_SHORT).show()
            }
        }
        clipCard.addView(adbLogsStatusTv, marginBottom((6 * d).toInt()))
        clipCard.addView(copyAdbBtn)
        col.addView(clipCard, marginBottom((12 * d).toInt()))

        // 2. Notification, Gallery & Battery Card
        val permCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        permCard.addView(sectionTitle("Notifications, Gallery & Battery"))
        notifStatusTv = bodyLabel("")
        permCard.addView(notifStatusTv, marginBottom((8 * d).toInt()))
        val notifRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        notifToggleBtn = Button(this).apply {
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                Prefs.setNotifForwardEnabled(this@MainActivity, !Prefs.isNotifForwardEnabled(this@MainActivity))
                refreshUi()
            }
        }
        notifPermBtn = Button(this).apply {
            text = "Access"
            textSize = 11.5f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        notifAppsBtn = Button(this).apply {
            text = "Muted (0)"
            textSize = 11.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { showMutedAppsDialog() }
        }
        notifRow.addView(notifToggleBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (6 * d).toInt() })
        notifRow.addView(notifPermBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f).apply { marginEnd = (6 * d).toInt() })
        notifRow.addView(notifAppsBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        permCard.addView(notifRow, marginBottom((12 * d).toInt()))

        galleryStatusTv = bodyLabel("")
        galleryPermBtn = Button(this).apply {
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
                galleryPermLauncher.launch(perm)
            }
        }
        permCard.addView(galleryStatusTv, marginBottom((6 * d).toInt()))
        permCard.addView(galleryPermBtn, marginBottom((12 * d).toInt()))

        batteryStatusTv = bodyLabel("")
        batteryBtn = Button(this).apply {
            text = "One-Tap Battery Unrestricted (Recommended)"
            textSize = 12f
            setTextColor(Color.parseColor("#FBBF24"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { requestBatteryExemption() }
        }
        permCard.addView(batteryStatusTv, marginBottom((6 * d).toInt()))
        permCard.addView(batteryBtn, marginBottom((12 * d).toInt()))

        autoScreenshotStatusTv = bodyLabel("")
        autoScreenshotToggleBtn = Button(this).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                val next = !Prefs.isAutoScreenshotSyncEnabled(this@MainActivity)
                if (next && !PhoneGalleryHelper.hasGalleryPermission(this@MainActivity)) {
                    galleryPermLauncher.launch(PhoneGalleryHelper.requiredPermission())
                }
                Prefs.setAutoScreenshotSyncEnabled(this@MainActivity, next)
                refreshUi()
            }
        }
        permCard.addView(autoScreenshotStatusTv, marginBottom((6 * d).toInt()))
        permCard.addView(autoScreenshotToggleBtn, marginBottom((12 * d).toInt()))

        pcBatteryAlertsStatusTv = bodyLabel("")
        pcBatteryAlertsToggleBtn = Button(this).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                Prefs.setPcBatteryAlertsEnabled(this@MainActivity, !Prefs.isPcBatteryAlertsEnabled(this@MainActivity))
                refreshUi()
            }
        }
        permCard.addView(pcBatteryAlertsStatusTv, marginBottom((6 * d).toInt()))
        permCard.addView(pcBatteryAlertsToggleBtn)
        col.addView(permCard, marginBottom((12 * d).toInt()))

        // 3. Companion Test Lab (6 Interactive Tools + AES-GCM live indicator)
        val labCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        labCard.addView(sectionTitle("Companion Test Lab (AES-256-GCM)"))
        labResultTv = TextView(this).apply {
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
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val (l1, c1) = labActions[i]
            val b1 = Button(this).apply {
                text = l1
                textSize = 12f
                setTextColor(Color.WHITE)
                setBackgroundResource(R.drawable.btn_secondary)
                setOnClickListener { runTestLabTool(c1) }
            }
            row.addView(b1, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
            if (i + 1 < labActions.size) {
                val (l2, c2) = labActions[i + 1]
                val b2 = Button(this).apply {
                    text = l2
                    textSize = 12f
                    setTextColor(Color.WHITE)
                    setBackgroundResource(R.drawable.btn_secondary)
                    setOnClickListener { runTestLabTool(c2) }
                }
                row.addView(b2, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f))
            }
            labCard.addView(row, marginBottom((8 * d).toInt()))
        }
        col.addView(labCard)
        return col
    }

    private fun sectionTitle(txt: String): TextView = TextView(this).apply {
        text = txt
        textSize = 15f
        setTextColor(Color.WHITE)
        setTypeface(null, Typeface.BOLD)
        setPadding(0, 0, 0, (4 * resources.displayMetrics.density).toInt())
    }

    private fun bodyLabel(txt: String): TextView = TextView(this).apply {
        text = txt
        textSize = 12f
        setTextColor(Color.parseColor("#94A3B8"))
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

    private fun selectTab(idx: Int, animate: Boolean = true) {
        activeTab = idx
        if (idx != 2 && tpScreenOn) {
            toggleEmbeddedScreen(false)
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
            refreshAppVolumes()
            refreshAudioOutputs()
        }
        if (idx == 2) loadEmbeddedMonitors()
    }

    private fun hitTestView(view: View?, rawX: Float, rawY: Float): Boolean {
        if (view == null || !view.isShown) return false
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        return rawX >= loc[0] && rawX <= loc[0] + view.width && rawY >= loc[1] && rawY <= loc[1] + view.height
    }

    private fun isTouchInsideSwipeExcludedControl(v: View, rawX: Float, rawY: Float): Boolean {
        if (!v.isShown) return false
        if (v === remoteVolSlider || v === tpSensSlider || v is AppleCapsuleSliderView || v is HorizontalScrollView) {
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
                val blocked = (activeTab == 2 && ::tpSurface.isInitialized && hitTestView(tpSurface, ev.rawX, ev.rawY)) ||
                    (activeTab == 1 && ::remoteMediaContent.isInitialized && hitTestView(remoteMediaContent, ev.rawX, ev.rawY) && lastSessions.size > 1) ||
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
            refreshAppVolumes()
            refreshAudioOutputs()
        }
        mainHandler.postDelayed({
            if (::swipeRefresh.isInitialized) swipeRefresh.isRefreshing = false
        }, 1200L)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(MyNotchReceiverService.ACTION_BROADCAST_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(stateReceiver, filter)
        }
        refreshUi()
        pingNow(silent = true)
        refreshRemoteStatus()
        if (activeTab == 1) refreshAppVolumes()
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
        stopEmbeddedScreenStream()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
        updatePcAudioButtonUi()
        if (activeTab == 2 && tpScreenOn) {
            startEmbeddedScreenStream()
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
        mainHandler.removeCallbacks(tpFlushRunnable)
        stopEmbeddedScreenStream()
        PcAudioStreamPlayer.stop()
        tpExec.execute { tpSocket?.close() }
        tpExec.shutdown()
        mediaExec.shutdownNow()
        ioExec.shutdownNow()
        transferThumbCache.evictAll()
        super.onDestroy()
    }

    private fun marginBottom(px: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { bottomMargin = px }

    private fun ensureTrackpadSocket(): HybridClient.TrackpadSocketClient? {
        val cfg = Prefs.getPairedPc(this) ?: return null
        if (tpSocket == null) {
            tpSocket = HybridClient.TrackpadSocketClient(cfg)
        }
        return tpSocket
    }

    private fun scheduleTpFlush() {
        if (tpFlushPending) return
        tpFlushPending = true
        mainHandler.postDelayed(tpFlushRunnable, 12L)
    }

    private fun loadEmbeddedMonitors() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            val mons = runCatching { HybridClient.fetchMonitors(cfg) }.getOrNull()
            if (!mons.isNullOrEmpty()) {
                runOnUiThread {
                    tpMonitors = mons
                    tpMonIdx = mons.indexOfFirst { it.primary }.takeIf { it >= 0 } ?: 0
                    val cur = tpMonitors.getOrNull(tpMonIdx)
                    tpMonitorBtn.text = if (tpMonitors.size > 1 && cur != null) "Mon ${cur.index + 1}/${tpMonitors.size}" else "Disp ${tpMonIdx + 1}"
                }
            }
        }
    }

    private fun cycleEmbeddedMonitor() {
        if (tpMonitors.size <= 1) {
            loadEmbeddedMonitors()
            return
        }
        tpMonIdx = (tpMonIdx + 1) % tpMonitors.size
        val cur = tpMonitors.getOrNull(tpMonIdx)
        tpMonitorBtn.text = if (cur != null) "Mon ${cur.index + 1}/${tpMonitors.size}" else "Disp ${tpMonIdx + 1}"
        if (tpScreenOn) {
            stopEmbeddedScreenStream()
            startEmbeddedScreenStream()
        }
    }

    private fun toggleEmbeddedScreen(enable: Boolean) {
        tpScreenOn = enable
        if (enable) {
            tpScreenToggleBtn.text = "Screen: ON"
            tpScreenToggleBtn.setTextColor(Color.parseColor("#A7F3D0"))
            tpScreenToggleBtn.setBackgroundResource(R.drawable.btn_emerald)
            tpScreenImg.visibility = View.VISIBLE
            tpHintTv.visibility = View.GONE
            startEmbeddedScreenStream()
        } else {
            tpScreenToggleBtn.text = "Screen: OFF"
            tpScreenToggleBtn.setTextColor(Color.WHITE)
            tpScreenToggleBtn.setBackgroundResource(R.drawable.btn_secondary)
            tpScreenImg.visibility = View.GONE
            tpHintTv.visibility = View.VISIBLE
            stopEmbeddedScreenStream()
        }
    }

    private fun startEmbeddedScreenStream() {
        val cfg = Prefs.getPairedPc(this) ?: return
        stopEmbeddedScreenStream()
        val flag = AtomicBoolean(false)
        tpStreamStop = flag
        val gen = tpStreamGen.incrementAndGet()
        val mon = tpMonIdx
        val q = if (tpSharpQuality) 82 else 45
        val fps = if (tpSharpQuality) 15 else 22
        val widthPx = if (tpSharpQuality) 1440 else 854
        val t = Thread({
            HybridClient.streamMjpegScreen(
                cfg = cfg,
                monitorIndex = mon,
                quality = q,
                fps = fps,
                stopFlag = flag,
                activeSocketRef = tpStreamSocketRef,
                widthPx = widthPx,
                onFrame = { bmp: Bitmap ->
                    if (!flag.get() && tpStreamGen.get() == gen) {
                        runOnUiThread {
                            if (!flag.get() && tpStreamGen.get() == gen && tpScreenOn) {
                                tpScreenImg.setImageBitmap(bmp)
                            }
                        }
                    }
                },
                onError = { err ->
                    runOnUiThread {
                        if (tpScreenOn && !flag.get() && tpStreamGen.get() == gen) {
                            Toast.makeText(this, "Stream: $err", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            )
        }, "NensInlineStream").apply {
            isDaemon = true
            start()
        }
        tpStreamThread = t
    }

    private fun stopEmbeddedScreenStream() {
        tpStreamGen.incrementAndGet()
        tpStreamStop.set(true)
        runCatching { tpStreamSocketRef.getAndSet(null)?.close() }
        tpStreamThread?.interrupt()
        tpStreamThread = null
    }

    private fun togglePcAudioStream() {
        val cfg = Prefs.getPairedPc(this) ?: return
        if (PcAudioStreamPlayer.isStreaming()) {
            PcAudioStreamPlayer.stop()
            updatePcAudioButtonUi()
        } else {
            PcAudioStreamPlayer.start(cfg) { streaming, msg ->
                runOnUiThread {
                    updatePcAudioButtonUi(msg)
                    if (!streaming && msg != null) {
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun updatePcAudioButtonUi(customMsg: String? = null) {
        if (!::remotePcAudioBtn.isInitialized) return
        val on = PcAudioStreamPlayer.isStreaming()
        if (on) {
            remotePcAudioBtn.text = customMsg ?: "Listening to PC Audio · Live (Tap to Stop)"
            remotePcAudioBtn.setTextColor(Color.parseColor("#A7F3D0"))
            remotePcAudioBtn.setBackgroundResource(R.drawable.btn_emerald)
        } else {
            remotePcAudioBtn.text = "Listen to PC Audio on Phone: OFF"
            remotePcAudioBtn.setTextColor(Color.WHITE)
            remotePcAudioBtn.setBackgroundResource(R.drawable.btn_secondary)
        }
    }

    private fun cycleMediaSession(dir: Int) {
        if (lastSessions.size <= 1) return
        val curIdx = lastSessions.indexOfFirst { it.sessionId.equals(selectedMediaSessionId, ignoreCase = true) }
            .takeIf { it >= 0 } ?: 0
        val nextIdx = (curIdx + dir + lastSessions.size) % lastSessions.size
        val next = lastSessions[nextIdx]
        selectedMediaSessionId = next.sessionId

        // Smooth horizontal slide animation on media content
        remoteMediaContent.translationX = dir * 24f * resources.displayMetrics.density
        remoteMediaContent.alpha = 0.35f
        remoteMediaContent.animate().translationX(0f).alpha(1f).setDuration(170L).start()

        renderMediaSessions(lastSessions)
        applyActiveTrackUi(
            title = next.title.ifBlank { next.appLabel },
            artist = listOf(next.artist, next.appLabel).filter { it.isNotBlank() }.joinToString(" · "),
            playing = next.isPlaying,
            sessionId = next.sessionId,
            pcName = Prefs.getPairedPc(this)?.pcName ?: "PC",
            routeLabel = "",
            hasMedia = true,
        )
    }

    private fun updateAmbientGlowBackground(rgb: IntArray) {
        lastAmbientRgb = rgb
        val r = rgb.getOrElse(0) { 56 }.coerceIn(0, 255)
        val g = rgb.getOrElse(1) { 189 }.coerceIn(0, 255)
        val b = rgb.getOrElse(2) { 248 }.coerceIn(0, 255)
        // Minimum luminance clamp so OLED foreground accents stay luminous on #000000
        val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val boost = if (luma < 115f) (135f / luma.coerceAtLeast(24f)).coerceAtMost(2.8f) else 1f
        val ar = (r * boost + 24).roundToInt().coerceIn(85, 255)
        val ag = (g * boost + 24).roundToInt().coerceIn(85, 255)
        val ab = (b * boost + 24).roundToInt().coerceIn(85, 255)
        lastDynamicAccentColor = Color.rgb(ar, ag, ab)

        if (::remoteGlowBanner.isInitialized) {
            remoteGlowBanner.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(122, ar, ag, ab), Color.TRANSPARENT),
            )
        }
        if (::remoteVolSlider.isInitialized) {
            remoteVolSlider.accentColor = lastDynamicAccentColor
        }
        if (::remoteHeaderSub.isInitialized) {
            remoteHeaderSub.setTextColor(Color.rgb((ar + 40).coerceAtMost(255), (ag + 40).coerceAtMost(255), (ab + 40).coerceAtMost(255)))
        }
        for (row in appMixerRows.values) {
            row.slider.accentColor = lastDynamicAccentColor
        }
    }

    private fun confirmPowerAction(title: String, message: String, confirmLabel: String, action: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(confirmLabel) { _, _ ->
                HapticHelper.tap(window.decorView)
                sendRemote(action)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pingNow(silent: Boolean = false) {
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

    private fun runTestLabTool(code: Int) {
        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            labResultTv.text = "Pair with a Nens PC first."
            return
        }
        labResultTv.text = "Running test #$code..."
        ioExec.execute {
            val outText = runCatching {
                when (code) {
                    1 -> {
                        val (route, ms) = HybridClient.measurePingMs(this, cfg)
                        "AES-GCM Ping OK: ${cfg.pcName} via $route in ${ms}ms ✓"
                    }
                    2 -> {
                        val marker = "Nens Test Lab Clipboard ✓"
                        val r = HybridClient.sendClipboardTextToPc(this, cfg, marker)
                        "Pushed encrypted clipboard via $r ✓"
                    }
                    3 -> {
                        val st0 = HybridClient.fetchPcRemoteStatus(this, cfg)
                        val apps = HybridClient.fetchAppVolumes(this, cfg)
                        val testVol = if (st0.volumePct > 80) st0.volumePct - 5 else st0.volumePct + 5
                        val res1 = HybridClient.sendPcRemoteAction(cfg, "volume", testVol)
                        Thread.sleep(160L)
                        val res2 = HybridClient.sendPcRemoteAction(cfg, "volume", st0.volumePct)
                        "Vol Roundtrip (${res1.route}): ${st0.volumePct}%→${res1.volumePct}→${res2.volumePct}% · ${apps.size} App Mixer session(s)"
                    }
                    4 -> {
                        val focus = HybridClient.fetchFocusStatus(this, cfg)
                        val clips = HybridClient.fetchPcClipboardHistory(this, cfg)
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
                            bodyText = "Encrypted link from ${NetworkHelper.deviceName(this)}",
                            isCall = false,
                        )
                        "Test notification sent to ${cfg.pcName} Notch ✓"
                    }
                }
            }.getOrElse { err -> "Test #$code failed: ${err.message}" }
            runOnUiThread {
                labResultTv.text = outText
                refreshRemoteStatus()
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

    private fun requestBatteryExemption() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }.onFailure {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun refreshUi() {
        val cfg = Prefs.getPairedPc(this)
        val ips = NetworkHelper.detectLocalIps()
        val usbTag = if (NetworkHelper.isUsbPlugged(this)) " · USB ⚡" else ""
        val pBat = NetworkHelper.batteryPercent(this)
        val phoneBatTag = if (pBat != null) " · Bat ${pBat}%" else ""
        ipsDetailTv.text = "${NetworkHelper.deviceName(this)}$phoneBatTag · Wi-Fi: ${ips.lanIp.ifBlank { "—" }} · TS: ${ips.tailscaleIp.ifBlank { "Off" }}$usbTag"

        if (cfg == null) {
            titleSubTv.text = "Connect to PC"
            routeBadge.text = "● Ready to Pair"
            routeBadge.setTextColor(Color.parseColor("#FBBF24"))
            pcDetailTv.text = "Tap 'Scan QR' above and point at Nens Settings → Phone Drop."
            sendBtn.isEnabled = false
            camShelfBtn.isEnabled = false
            docScanBtn.isEnabled = false
            camAiBtn.isEnabled = false
            webcamBtn.isEnabled = false
            focusBtn.isEnabled = false
            clipHistBtn.isEnabled = false
            voiceMemoBtn.isEnabled = false
            openTrackpadBtn.isEnabled = false
            pcFilesBtn.isEnabled = false
            clipPcBtn.isEnabled = false
            pingBtn.isEnabled = false
            pairBtn.text = "Scan QR"
            remoteHeaderSub.text = "Remote · Not Paired"
        } else {
            val st = Prefs.getLastRouteStatus(this)
            titleSubTv.text = "${cfg.pcName} · $st"
            routeBadge.text = "● ${cfg.pcName} · $st"
            routeBadge.setTextColor(
                when {
                    st.contains("Wi-Fi") -> Color.parseColor("#34D399")
                    st.contains("Cloudflare") -> Color.parseColor("#A78BFA")
                    st.contains("Tailscale") -> Color.parseColor("#38BDF8")
                    else -> Color.parseColor("#F87171")
                }
            )
            val cfTag = if (cfg.pcTunnelUrl.isNotBlank()) " · 443 ✓" else ""
            pcDetailTv.text = "LAN: ${cfg.pcLanIp.ifBlank { "—" }}:${cfg.pcPort} · TS: ${cfg.pcTailscaleIp.ifBlank { "—" }}$cfTag"
            sendBtn.isEnabled = true
            camShelfBtn.isEnabled = true
            docScanBtn.isEnabled = true
            camAiBtn.isEnabled = true
            webcamBtn.isEnabled = true
            focusBtn.isEnabled = true
            clipHistBtn.isEnabled = true
            voiceMemoBtn.isEnabled = true
            openTrackpadBtn.isEnabled = true
            pcFilesBtn.isEnabled = true
            clipPcBtn.isEnabled = true
            pingBtn.isEnabled = true
            pairBtn.text = "Re-Pair"
            remoteHeaderSub.text = "Now Playing · ${cfg.pcName}"
        }

        // Health statuses & dots
        val clipAccessOk = ClipboardSyncAccessibilityService.isServiceEnabled(this)
        val autoClipOn = Prefs.isAutoClipSyncEnabled(this)
        clipSyncStatusTv.text = if (clipAccessOk) {
            "Accessibility Service: Active ✓ · Background Sync: ${if (autoClipOn) "ON" else "OFF"}"
        } else {
            "Enable Accessibility once so copies auto-sync to your PC clipboard."
        }
        clipSyncToggleBtn.text = if (autoClipOn) "Auto-Sync: ON" else "Auto-Sync: OFF"
        clipAccessBtn.text = if (clipAccessOk) "Accessibility ✓" else "Enable"

        val canOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
        overlayStatusTv.text = if (canOverlay) {
            "Display Over Other Apps: Granted ✓ (Background clipboard read active)"
        } else {
            "Grant 'Display over other apps' for seamless Android 10+ background clipboard capture."
        }
        overlayBtn.visibility = if (canOverlay) View.GONE else View.VISIBLE

        val hasLogs = ContextCompat.checkSelfPermission(this, "android.permission.READ_LOGS") == PackageManager.PERMISSION_GRANTED
        adbLogsStatusTv.text = if (hasLogs) {
            "Optional ADB READ_LOGS: Granted ✓"
        } else {
            "Optional ADB READ_LOGS: Not granted (Overlay + Accessibility works without ADB)"
        }

        val galOk = PhoneGalleryHelper.hasGalleryPermission(this)
        if (galOk) {
            galleryStatusTv.text = "Gallery Access: Granted ✓"
            galleryPermBtn.visibility = View.GONE
        } else {
            galleryStatusTv.text = "Allow Photos permission to browse recent phone photos from Nens Shelf."
            galleryPermBtn.visibility = View.VISIBLE
        }

        val listenerOk = PhoneNotifListenerService.isGranted(this)
        val fwdOn = Prefs.isNotifForwardEnabled(this)
        val mutedCnt = Prefs.getMutedNotifPackages(this).size
        notifStatusTv.text = if (listenerOk) {
            "Notification Access: Active ✓ · Sync: ${if (fwdOn) "ON" else "OFF"}"
        } else {
            "Tap 'Access' once to forward phone notifications & inline-reply from Nens."
        }
        notifToggleBtn.text = if (fwdOn) "Sync: ON" else "Sync: OFF"
        notifAppsBtn.text = "Muted ($mutedCnt)"

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoring = pm?.isIgnoringBatteryOptimizations(packageName) == true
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

        val ssOn = Prefs.isAutoScreenshotSyncEnabled(this)
        autoScreenshotStatusTv.text = if (ssOn) {
            "Auto-Sync Screenshots to PC Shelf: ON ✓"
        } else {
            "Automatically push new phone screenshots straight to PC Shelf."
        }
        autoScreenshotToggleBtn.text = if (ssOn) "Auto-Sync Screenshots: ON" else "Auto-Sync Screenshots: OFF"

        val pcBatOn = Prefs.isPcBatteryAlertsEnabled(this)
        pcBatteryAlertsStatusTv.text = if (pcBatOn) {
            "PC Battery Alerts (<15% / 100%): ON ✓"
        } else {
            "PC Battery Alerts: OFF"
        }
        pcBatteryAlertsToggleBtn.text = if (pcBatOn) "PC Battery Alerts: ON" else "PC Battery Alerts: OFF"

        renderRecentTransfers()
        NensAppWidgetProvider.requestUpdate(this)
    }

    private fun renderRecentTransfers() {
        historyContainer.removeAllViews()
        val items = Prefs.getHistory(this)
        val d = resources.displayMetrics.density
        if (items.isEmpty()) {
            historyContainer.addView(
                TextView(this).apply {
                    text = "No transfers yet."
                    textSize = 12.5f
                    setTextColor(Color.parseColor("#64748B"))
                }
            )
            return
        }
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val thumbPx = (44 * d).toInt()
        for (rec in items) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.card_bg)
                setPadding((12 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
                setOnClickListener {
                    if (!rec.uriString.isNullOrBlank()) {
                        runCatching {
                            val vi = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse(rec.uriString), rec.mimeType ?: "*/*")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(Intent.createChooser(vi, "Open ${rec.fileName}"))
                        }
                    }
                }
            }

            val thumbFrame = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1A1A1D"))
                    cornerRadius = 12 * d
                }
                clipToOutline = true
            }
            val dirBadge = TextView(this).apply {
                text = if (rec.direction.startsWith("PC")) "↓" else "↑"
                textSize = 15f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (rec.direction.startsWith("PC")) "#34D399" else "#38BDF8"))
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            val thumbIv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            thumbFrame.addView(dirBadge)
            thumbFrame.addView(thumbIv)

            if (!rec.uriString.isNullOrBlank()) {
                val uStr = rec.uriString
                val cached = transferThumbCache.get(uStr)
                if (cached != null) {
                    thumbIv.setImageBitmap(cached)
                    thumbIv.visibility = View.VISIBLE
                    dirBadge.visibility = View.GONE
                } else {
                    thumbIv.tag = uStr
                    mediaExec.execute {
                        val bmp = loadLocalTransferThumbnail(Uri.parse(uStr))
                        if (bmp != null) {
                            transferThumbCache.put(uStr, bmp)
                            runOnUiThread {
                                if (thumbIv.tag == uStr) {
                                    thumbIv.setImageBitmap(bmp)
                                    thumbIv.visibility = View.VISIBLE
                                    dirBadge.visibility = View.GONE
                                }
                            }
                        }
                    }
                }
            }

            val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val top = TextView(this).apply {
                text = rec.fileName
                textSize = 14f
                setTextColor(Color.WHITE)
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val meta = TextView(this).apply {
                text = "${rec.direction} · ${NetworkHelper.formatBytes(rec.bytes)} · ${rec.route} · ${fmt.format(Date(rec.timestampMs))}"
                textSize = 11.5f
                setTextColor(Color.parseColor("#94A3B8"))
                setPadding(0, (3 * d).toInt(), 0, 0)
            }
            textCol.addView(top)
            textCol.addView(meta)

            card.addView(thumbFrame, LinearLayout.LayoutParams(thumbPx, thumbPx).apply { marginEnd = (12 * d).toInt() })
            card.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            historyContainer.addView(card, marginBottom((8 * d).toInt()))
        }
    }

    private fun loadLocalTransferThumbnail(uri: Uri): Bitmap? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentResolver.loadThumbnail(uri, Size(128, 128), null)
            } else {
                contentResolver.openInputStream(uri)?.use { inp ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                    BitmapFactory.decodeStream(inp, null, opts)
                }
            }
        }.getOrNull()
    }

    private fun pushClipboardNow() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ClipboardPushActivity.pushCurrentClipboard(this, cfg) { msg ->
            runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
        }
    }

    private fun refreshRemoteStatus() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.fetchPcRemoteStatus(this, cfg) }
                .onSuccess { st ->
                    MyNotchReceiverService.syncMediaStatusFromUi(st)
                    runOnUiThread {
                        titleSubTv.text = "${st.pcName} · ${st.routeLabel} (${st.latencyMs}ms)"
                        remoteHeaderSub.text = "${st.pcName} · ${st.routeLabel} · ${st.latencyMs}ms"
                        if (st.hasBattery) {
                            val chgStr = if (st.batteryCharging) "⚡" else ""
                            homePcBatTv.text = "PC ${st.batteryPct}%$chgStr"
                            homePcBatTv.setTextColor(
                                Color.parseColor(
                                    if (!st.batteryCharging && st.batteryPct < 20) "#F87171" else "#34D399"
                                )
                            )
                            homePcBatTv.visibility = View.VISIBLE
                        } else {
                            homePcBatTv.visibility = View.GONE
                        }

                        updateAmbientGlowBackground(st.ambientRgb)
                        renderMediaSessions(st.sessions)
                        val activeSel = st.sessions.firstOrNull { it.sessionId.equals(selectedMediaSessionId, ignoreCase = true) }
                        if (activeSel != null) {
                            applyActiveTrackUi(
                                title = activeSel.title.ifBlank { activeSel.appLabel },
                                artist = listOf(activeSel.artist, activeSel.appLabel).filter { it.isNotBlank() }.joinToString(" · "),
                                playing = activeSel.isPlaying,
                                sessionId = activeSel.sessionId,
                                pcName = st.pcName,
                                routeLabel = st.routeLabel,
                                hasMedia = true,
                            )
                        } else {
                            applyActiveTrackUi(
                                title = st.trackTitle,
                                artist = st.trackArtist,
                                playing = st.isPlaying,
                                sessionId = "",
                                pcName = st.pcName,
                                routeLabel = st.routeLabel,
                                hasMedia = st.hasMedia,
                            )
                        }
                        applyVolumeUi(st.volumePct, st.muted)
                        refreshUi()
                        if (::swipeRefresh.isInitialized) swipeRefresh.isRefreshing = false
                    }
                }
                .onFailure {
                    runOnUiThread {
                        if (::swipeRefresh.isInitialized) swipeRefresh.isRefreshing = false
                    }
                }
        }
    }

    private fun applyActiveTrackUi(
        title: String,
        artist: String,
        playing: Boolean,
        sessionId: String,
        pcName: String,
        routeLabel: String,
        hasMedia: Boolean,
    ) {
        if (hasMedia || title.isNotBlank()) {
            val dispTitle = title.ifBlank { "Playing Media" }
            val dispArtist = artist.ifBlank { pcName }
            remoteTrackTv.text = dispTitle
            remoteArtistTv.text = dispArtist
            remotePlayBtn.text = if (playing) "Pause" else "Play"
            homeMiniTrackTv.text = dispTitle
            homeMiniSubTv.text = "$dispArtist · ${if (playing) "Playing" else "Paused"}"
            homeMiniPlayBtn.text = if (playing) "⏸" else "▶"

            val artKey = "$dispTitle|$dispArtist|$sessionId"
            if (artKey != lastAlbumArtKey) {
                lastAlbumArtKey = artKey
                val cfg = Prefs.getPairedPc(this)
                if (cfg != null) {
                    mediaExec.execute {
                        val bmp = HybridClient.fetchAlbumArt(this, cfg, sessionId)
                        runOnUiThread {
                            if (lastAlbumArtKey == artKey) {
                                cachedAlbumBitmap = bmp
                                if (bmp != null) {
                                    remoteAlbumArtImg.clearColorFilter()
                                    remoteAlbumArtImg.setImageBitmap(bmp)
                                    homeMiniArtImg.clearColorFilter()
                                    homeMiniArtImg.setImageBitmap(bmp)
                                } else {
                                    remoteAlbumArtImg.setColorFilter(Color.parseColor("#38BDF8"))
                                    remoteAlbumArtImg.setImageResource(android.R.drawable.ic_media_play)
                                    homeMiniArtImg.setColorFilter(Color.parseColor("#38BDF8"))
                                    homeMiniArtImg.setImageResource(android.R.drawable.ic_media_play)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            lastAlbumArtKey = ""
            cachedAlbumBitmap = null
            remoteTrackTv.text = "No Active Media"
            remoteArtistTv.text = if (routeLabel.isNotBlank()) "Connected via $routeLabel" else "Play music or video on PC"
            remotePlayBtn.text = "Play / Pause"
            remoteAlbumArtImg.setColorFilter(Color.parseColor("#38BDF8"))
            remoteAlbumArtImg.setImageResource(android.R.drawable.ic_media_play)
            homeMiniTrackTv.text = "No Active PC Media"
            homeMiniSubTv.text = "Tap to open Remote & Per-App Mixer"
            homeMiniPlayBtn.text = "⏯"
            homeMiniArtImg.setColorFilter(Color.parseColor("#38BDF8"))
            homeMiniArtImg.setImageResource(android.R.drawable.ic_media_play)
        }
    }

    private fun refreshAudioOutputs() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.fetchAudioOutputs(this, cfg) }
                .onSuccess { list ->
                    runOnUiThread { renderAudioOutputs(list) }
                }
        }
    }

    private fun renderAudioOutputs(outputs: List<AudioOutputDeviceItem>) {
        if (!::audioOutputRow.isInitialized) return
        lastAudioOutputs = outputs
        audioOutputRow.removeAllViews()
        if (outputs.isEmpty()) {
            audioOutputRow.addView(bodyLabel("No audio playback endpoints found."))
            return
        }
        val d = resources.displayMetrics.density
        val cfg = Prefs.getPairedPc(this) ?: return
        for (dev in outputs) {
            val btn = Button(this).apply {
                text = if (dev.isDefault) "● ${dev.name}" else dev.name
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(if (dev.isDefault) Color.BLACK else Color.parseColor("#E2E8F0"))
                setTypeface(null, if (dev.isDefault) Typeface.BOLD else Typeface.NORMAL)
                background = GradientDrawable().apply {
                    setColor(if (dev.isDefault) lastDynamicAccentColor else Color.parseColor("#1A1A1D"))
                    cornerRadius = 14 * d
                }
                setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
                setOnClickListener {
                    HapticHelper.tap(it)
                    val prev = lastAudioOutputs
                    renderAudioOutputs(prev.map { x -> x.copy(isDefault = x.id == dev.id) })
                    ioExec.execute {
                        runCatching { HybridClient.setAudioOutput(cfg, dev.id) }
                            .onSuccess {
                                runOnUiThread {
                                    Toast.makeText(this@MainActivity, "Output: ${dev.name} ✓", Toast.LENGTH_SHORT).show()
                                }
                                refreshAudioOutputs()
                            }
                            .onFailure { err ->
                                runOnUiThread {
                                    renderAudioOutputs(prev)
                                    Toast.makeText(this@MainActivity, "Switch failed: ${err.message}", Toast.LENGTH_SHORT).show()
                                }
                            }
                    }
                }
            }
            audioOutputRow.addView(btn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                (38 * d).toInt(),
            ).apply { marginEnd = (8 * d).toInt() })
        }
    }

    private fun refreshAppVolumes() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.fetchAppVolumes(this, cfg) }
                .onSuccess { list ->
                    runOnUiThread { renderAppVolumes(list) }
                }
        }
    }

    private fun renderAppVolumes(apps: List<AppAudioSessionItem>) {
        if (!::appVolContainer.isInitialized) return
        lastAppVolumes = apps
        // Never tear down or snap sliders while user is actively dragging any slider
        if (appMixerRows.values.any { it.slider.isDragging }) {
            return
        }
        val nowMs = SystemClock.elapsedRealtime()
        val samePids = apps.isNotEmpty() && apps.map { it.pid } == appMixerRows.keys.toList()
        if (samePids) {
            for (appItem in apps) {
                val h = appMixerRows[appItem.pid] ?: continue
                h.slider.accentColor = lastDynamicAccentColor
                if (!h.slider.isDragging && (nowMs - h.lastCommitMs) >= 1000L) {
                    h.slider.progress = appItem.volumePct
                    h.muted = appItem.muted
                    h.nameTv.text = if (appItem.muted) "${appItem.displayName} · Muted" else "${appItem.displayName} · ${appItem.volumePct}%"
                    h.muteBtn.text = if (appItem.muted) "Unmute" else "Mute"
                    h.muteBtn.setTextColor(Color.parseColor(if (appItem.muted) "#FCA5A5" else "#CBD5E1"))
                    h.muteBtn.setBackgroundResource(if (appItem.muted) R.drawable.btn_rose else R.drawable.pill_chip)
                }
            }
            return
        }

        appMixerRows.clear()
        appVolContainer.removeAllViews()
        if (apps.isEmpty()) {
            appVolContainer.addView(bodyLabel("No active Windows playback apps right now."))
            return
        }
        val d = resources.displayMetrics.density
        val cfg = Prefs.getPairedPc(this) ?: return
        for (appItem in apps) {
            val rowWrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1A1A1D"))
                    cornerRadius = 14 * d
                }
                setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
            }
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val nameTv = TextView(this).apply {
                text = if (appItem.muted) "${appItem.displayName} · Muted" else "${appItem.displayName} · ${appItem.volumePct}%"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            lateinit var holder: AppMixerRowHolder
            val muteBtn = Button(this).apply {
                text = if (appItem.muted) "Unmute" else "Mute"
                textSize = 11f
                setTextColor(Color.parseColor(if (appItem.muted) "#FCA5A5" else "#CBD5E1"))
                setBackgroundResource(if (appItem.muted) R.drawable.btn_rose else R.drawable.pill_chip)
                setPadding((10 * d).toInt(), (3 * d).toInt(), (10 * d).toInt(), (3 * d).toInt())
            }
            val slider = AppleCapsuleSliderView(this).apply {
                progress = appItem.volumePct
                accentColor = lastDynamicAccentColor
            }
            holder = AppMixerRowHolder(
                pid = appItem.pid,
                displayName = appItem.displayName,
                nameTv = nameTv,
                muteBtn = muteBtn,
                slider = slider,
                muted = appItem.muted,
            )
            appMixerRows[appItem.pid] = holder

            muteBtn.setOnClickListener {
                HapticHelper.tap(it)
                val targetMute = !holder.muted
                holder.muted = targetMute
                holder.lastCommitMs = SystemClock.elapsedRealtime()
                muteBtn.text = if (targetMute) "Unmute" else "Mute"
                muteBtn.setTextColor(Color.parseColor(if (targetMute) "#FCA5A5" else "#CBD5E1"))
                muteBtn.setBackgroundResource(if (targetMute) R.drawable.btn_rose else R.drawable.pill_chip)
                nameTv.text = if (targetMute) "${appItem.displayName} · Muted" else "${appItem.displayName} · ${slider.progress}%"
                ioExec.execute {
                    runCatching { HybridClient.setAppVolume(cfg, appItem.pid, null, targetMute) }
                        .onSuccess { (v, m) ->
                            runOnUiThread {
                                holder.muted = m
                                holder.lastCommitMs = SystemClock.elapsedRealtime()
                                if (!slider.isDragging) slider.progress = v
                                nameTv.text = if (m) "${appItem.displayName} · Muted" else "${appItem.displayName} · $v%"
                            }
                        }
                }
            }
            slider.onProgressLive = { pct ->
                nameTv.text = "${appItem.displayName} · $pct%"
            }
            slider.onProgressCommit = { pct ->
                holder.lastCommitMs = SystemClock.elapsedRealtime()
                holder.muted = false
                nameTv.text = "${appItem.displayName} · $pct%"
                ioExec.execute {
                    runCatching { HybridClient.setAppVolume(cfg, appItem.pid, pct, false) }
                        .onSuccess { (v, m) ->
                            runOnUiThread {
                                holder.muted = m
                                holder.lastCommitMs = SystemClock.elapsedRealtime()
                                if (!slider.isDragging) slider.progress = v
                                nameTv.text = if (m) "${appItem.displayName} · Muted" else "${appItem.displayName} · $v%"
                                muteBtn.text = if (m) "Unmute" else "Mute"
                                muteBtn.setTextColor(Color.parseColor(if (m) "#FCA5A5" else "#CBD5E1"))
                                muteBtn.setBackgroundResource(if (m) R.drawable.btn_rose else R.drawable.pill_chip)
                            }
                        }
                }
            }

            top.addView(nameTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            top.addView(muteBtn)
            rowWrap.addView(top, marginBottom((4 * d).toInt()))
            rowWrap.addView(slider)
            appVolContainer.addView(rowWrap, marginBottom((8 * d).toInt()))
        }
    }

    private fun renderMediaSessions(sessions: List<MediaSessionItem>) {
        lastSessions = sessions
        if (!::remoteSessionsRow.isInitialized) return
        remoteSessionsRow.removeAllViews()
        if (sessions.isEmpty()) {
            remoteSessionsScroll.visibility = View.GONE
            selectedMediaSessionId = ""
            return
        }
        if (selectedMediaSessionId.isNotBlank() && sessions.none { it.sessionId.equals(selectedMediaSessionId, ignoreCase = true) }) {
            selectedMediaSessionId = ""
        }
        if (selectedMediaSessionId.isBlank()) {
            selectedMediaSessionId = sessions.firstOrNull { it.isActive }?.sessionId
                ?: sessions.first().sessionId
        }
        remoteSessionsScroll.visibility = View.VISIBLE
        val d = resources.displayMetrics.density
        for (item in sessions) {
            val selected = item.sessionId.equals(selectedMediaSessionId, ignoreCase = true)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (selected) "#1E293B" else "#16161A"))
                    cornerRadius = 14 * d
                    setStroke(
                        (1.2f * d).toInt().coerceAtLeast(1),
                        if (selected) lastDynamicAccentColor else Color.parseColor("#27272A"),
                    )
                }
                setOnClickListener {
                    HapticHelper.tap(it)
                    selectedMediaSessionId = item.sessionId
                    renderMediaSessions(lastSessions)
                    applyActiveTrackUi(
                        title = item.title.ifBlank { item.appLabel },
                        artist = listOf(item.artist, item.appLabel).filter { s -> s.isNotBlank() }.joinToString(" · "),
                        playing = item.isPlaying,
                        sessionId = item.sessionId,
                        pcName = Prefs.getPairedPc(this@MainActivity)?.pcName ?: "PC",
                        routeLabel = "",
                        hasMedia = true,
                    )
                }
            }
            val appLine = TextView(this).apply {
                text = (if (item.isPlaying) "▶ " else "⏸ ") + item.appLabel
                textSize = 11.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (selected) "#7DD3FC" else "#E2E8F0"))
                maxLines = 1
            }
            val titleLine = TextView(this).apply {
                text = item.title.ifBlank { "Idle Session" }
                textSize = 11f
                setTextColor(Color.parseColor("#94A3B8"))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            card.addView(appLine)
            card.addView(titleLine)
            remoteSessionsRow.addView(card, LinearLayout.LayoutParams((142 * d).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = (8 * d).toInt()
            })
        }
    }

    private fun captureAndPreviewPcScreenshot() {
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

    private fun applyVolumeUi(volPct: Int, muted: Boolean, fromCommit: Boolean = false) {
        val nowMs = SystemClock.elapsedRealtime()
        if (::remoteVolSlider.isInitialized) {
            if (remoteVolSlider.isDragging) return
            if (!fromCommit && (nowMs - lastVolCommitMs) < 1000L) return
            remoteVolSlider.progress = volPct.coerceIn(0, 100)
        }
        lastVolumePct = volPct.coerceIn(0, 100)
        lastMuted = muted
        remoteVolLabelTv.text = if (muted) "System Volume · Muted" else "System Volume · ${lastVolumePct}%"
        if (muted) {
            remoteMuteBtn.text = "Muted"
            remoteMuteBtn.setTextColor(Color.parseColor("#FCA5A5"))
            remoteMuteBtn.setBackgroundResource(R.drawable.btn_rose)
        } else {
            remoteMuteBtn.text = "Mute"
            remoteMuteBtn.setTextColor(Color.WHITE)
            remoteMuteBtn.setBackgroundResource(R.drawable.pill_chip)
        }
    }

    private fun sendRemote(action: String, volumePct: Int? = null) {
        val cfg = Prefs.getPairedPc(this) ?: return
        val targetSid = if (action in setOf("play", "pause", "play_pause", "next", "prev")) selectedMediaSessionId else ""
        ioExec.execute {
            runCatching { HybridClient.sendPcRemoteAction(cfg, action, volumePct, sessionId = targetSid) }
                .onSuccess { res ->
                    runOnUiThread {
                        if (res.volumePct != null && res.muted != null) {
                            lastVolCommitMs = SystemClock.elapsedRealtime()
                            applyVolumeUi(res.volumePct, res.muted, fromCommit = true)
                        }
                    }
                    when (action) {
                        "lock" -> runOnUiThread { Toast.makeText(this, "PC Locked ✓", Toast.LENGTH_SHORT).show() }
                        "sleep" -> runOnUiThread { Toast.makeText(this, "Sleep sent ✓", Toast.LENGTH_SHORT).show() }
                        "monitor_off" -> runOnUiThread { Toast.makeText(this, "Display off ✓", Toast.LENGTH_SHORT).show() }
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

    private fun showMutedAppsDialog() {
        val pm = packageManager
        val installed = pm.getInstalledApplications(0)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != packageName }
            .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }
        val labels = installed.map { pm.getApplicationLabel(it).toString() }.toTypedArray()
        val pkgs = installed.map { it.packageName }
        val muted = Prefs.getMutedNotifPackages(this).toMutableSet()
        val checked = BooleanArray(pkgs.size) { pkgs[it] in muted }

        AlertDialog.Builder(this)
            .setTitle("Mute Notification Forwarding For:")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                if (isChecked) muted.add(pkgs[which]) else muted.remove(pkgs[which])
            }
            .setPositiveButton("Save") { _, _ ->
                Prefs.setMutedNotifPackages(this, muted)
                refreshUi()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
