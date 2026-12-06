package com.mynotch.companion

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

class TrackpadActivity : AppCompatActivity() {
    private val sendExec = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var sockClient: HybridClient.TrackpadSocketClient? = null
    private lateinit var pcConfig: PairedPcConfig

    private lateinit var mainCol: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var controlStrip: LinearLayout
    private lateinit var clickRow: LinearLayout
    private lateinit var canvasStack: FrameLayout
    private lateinit var landscapeRail: ScrollView
    private lateinit var landscapeRailCol: LinearLayout
    private lateinit var kbCtrl: NetworkHelper.RemoteKeyboardController
    private lateinit var floatingKbFab: Button
    private lateinit var statusTv: TextView
    private lateinit var screenBtn: Button
    private lateinit var qualityBtn: Button
    private lateinit var monitorBtn: Button
    private lateinit var modeBtn: Button
    private lateinit var fullscreenBtn: Button
    private lateinit var exitFsBtn: Button
    private lateinit var hintTv: TextView
    private lateinit var screenImg: ImageView
    private lateinit var dragHalo: DragHaloOverlayView

    private var liveScreenOn = false
    private var sharpQuality = false
    private var directTouch = false
    private var isFullscreen = false
    private var kbBarExpanded = false
    private var lastZoomBoundaryHit = 0
    private var monitors: List<MonitorInfo> = listOf(MonitorInfo(0, "Display 1", 1920, 1080, true))
    private var selectedMonitorIdx = 0

    private var streamStop = AtomicBoolean(true)
    private val streamGen = AtomicLong(0L)
    private val streamSocketRef = AtomicReference<Socket?>(null)
    private var streamThread: Thread? = null
    private var latestBitmap: Bitmap? = null

    // Pinch-Zoom & Pan state for Live Screen
    private var zoomScale = 1f
    private var panX = 0f
    private var panY = 0f
    private val drawMatrix = Matrix()
    private val invMatrix = Matrix()
    private lateinit var scaleDetector: ScaleGestureDetector

    // Relative Trackpad + Double-Tap-Hold-Drag state
    private var lastX = 0f
    private var lastY = 0f
    private var lastMidX = 0f
    private var lastMidY = 0f
    private var downTimeMs = 0L
    private var downX = 0f
    private var downY = 0f
    private var lastTapUpMs = 0L
    private var lastTapUpX = 0f
    private var lastTapUpY = 0f
    private var dragHoldActive = false
    private var maxPointers = 0
    private var moved = false
    private var accDx = 0f
    private var accDy = 0f
    private var accScroll = 0f
    private var touchSlop = 12f
    private var flushScheduled = false

    private val flushRunnable = Runnable {
        flushScheduled = false
        val dx = accDx.roundToInt()
        val dy = accDy.roundToInt()
        val sc = accScroll.roundToInt()
        accDx -= dx
        accDy -= dy
        accScroll -= sc
        val c = sockClient ?: return@Runnable
        if (dx != 0 || dy != 0) {
            sendExec.execute { c.sendMove(dx, dy) }
        }
        if (sc != 0) {
            sendExec.execute { c.sendScroll(sc) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            Toast.makeText(this, "Pair your PC first", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        pcConfig = cfg
        directTouch = Prefs.isDirectTouchMode(this)
        sharpQuality = Prefs.isStreamSharpMode(this)
        liveScreenOn = intent.getBooleanExtra("start_screen", false)
        selectedMonitorIdx = intent.getIntExtra("monitor_index", 0).coerceAtLeast(0)
        sockClient = HybridClient.TrackpadSocketClient(cfg)
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop.toFloat().coerceAtLeast(10f)

        val d = resources.displayMetrics.density
        val pad = (16 * d).toInt()
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (12 * d).toInt(), pad, (12 * d).toInt())
        }

        // Top Bar
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleTv = TextView(this).apply {
            text = "${cfg.pcName} · Control"
            textSize = 18f
            setTextColor(Color.parseColor("#F8FAFC"))
            setTypeface(null, Typeface.BOLD)
        }
        statusTv = TextView(this).apply {
            text = "Relative Trackpad · Double-Tap-Hold to Drag"
            textSize = 11.5f
            setTextColor(Color.parseColor("#94A3B8"))
        }
        titleCol.addView(titleTv)
        titleCol.addView(statusTv)

        val kbBtn = Button(this).apply {
            text = "⌨ Bar"
            textSize = 12f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.pill_chip)
            setOnClickListener { toggleFloatingKeyboardBar(showImeWhenOpening = true) }
        }
        val closeBtn = Button(this).apply {
            text = "Close"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_chip)
            setOnClickListener { finish() }
        }
        topBar.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(kbBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = (6 * d).toInt()
        })
        topBar.addView(closeBtn)
        mainCol.addView(topBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (8 * d).toInt()
        })

        // Control Strip: Live Screen | Quality | Monitor | Touch Mode | Fullscreen
        controlStrip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        screenBtn = Button(this).apply {
            textSize = 11f
            setOnClickListener {
                HapticHelper.tap(it)
                toggleLiveScreen(!liveScreenOn)
            }
        }
        qualityBtn = Button(this).apply {
            textSize = 11f
            setOnClickListener {
                HapticHelper.tap(it)
                sharpQuality = !sharpQuality
                Prefs.setStreamSharpMode(this@TrackpadActivity, sharpQuality)
                refreshModeButtons()
                if (liveScreenOn) {
                    stopScreenStream()
                    startScreenStream()
                }
            }
        }
        monitorBtn = Button(this).apply {
            text = "Display 1"
            textSize = 11f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { cycleMonitor() }
        }
        modeBtn = Button(this).apply {
            textSize = 11f
            setOnClickListener {
                HapticHelper.tap(it)
                directTouch = !directTouch
                Prefs.setDirectTouchMode(this@TrackpadActivity, directTouch)
                refreshModeButtons()
            }
        }
        fullscreenBtn = Button(this).apply {
            text = "Full"
            textSize = 11f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { setFullscreenMode(!isFullscreen) }
        }
        controlStrip.addView(screenBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.05f).apply { marginEnd = (5 * d).toInt() })
        controlStrip.addView(qualityBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f).apply { marginEnd = (5 * d).toInt() })
        controlStrip.addView(monitorBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f).apply { marginEnd = (5 * d).toInt() })
        controlStrip.addView(modeBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f).apply { marginEnd = (5 * d).toInt() })
        controlStrip.addView(fullscreenBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.68f))
        mainCol.addView(controlStrip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (10 * d).toInt()
        })

        // Surface container: Live Screen MJPEG + Gesture Trackpad
        val surface = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.trackpad_surface)
            clipToOutline = true
        }
        screenImg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.MATRIX
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateImageMatrix() }
        }
        hintTv = TextView(this).apply {
            text = "Move 1 finger · Tap = Left Click\n2-Finger Tap = Right Click · 2-Finger Drag = Scroll\nDouble-Tap & Hold = Drag Items · Pinch = Zoom Screen"
            textSize = 13.5f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#64748B"))
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            )
        }
        dragHalo = DragHaloOverlayView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        surface.addView(screenImg)
        surface.addView(hintTv)
        surface.addView(dragHalo)

        scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (!liveScreenOn) return false
                val prev = zoomScale
                val raw = prev * detector.scaleFactor
                zoomScale = raw.coerceIn(1f, 4f)
                if (raw <= 1f && lastZoomBoundaryHit != 1 && prev > 1.02f) {
                    lastZoomBoundaryHit = 1
                    HapticHelper.zoomBoundary(surface)
                } else if (raw >= 4f && lastZoomBoundaryHit != 2 && prev < 3.98f) {
                    lastZoomBoundaryHit = 2
                    HapticHelper.zoomBoundary(surface)
                } else if (zoomScale in 1.08f..3.92f) {
                    lastZoomBoundaryHit = 0
                }
                if (zoomScale <= 1.02f) {
                    zoomScale = 1f
                    panX = 0f
                    panY = 0f
                } else {
                    val factor = zoomScale / prev
                    panX = (panX - detector.focusX) * factor + detector.focusX
                    panY = (panY - detector.focusY) * factor + detector.focusY
                }
                updateImageMatrix()
                return true
            }
        })

        surface.setOnTouchListener { view, ev ->
            if (liveScreenOn) {
                scaleDetector.onTouchEvent(ev)
            }
            val now = System.currentTimeMillis()
            val sens = Prefs.getTrackpadSensitivity(this)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = ev.x
                    lastY = ev.y
                    downX = ev.x
                    downY = ev.y
                    downTimeMs = now
                    maxPointers = 1
                    moved = false
                    dragHoldActive = false

                    if (directTouch && liveScreenOn) {
                        val pt = mapViewPointToNormalized(ev.x, ev.y)
                        if (pt != null) {
                            HapticHelper.tap(view)
                            sendExec.execute { sockClient?.sendAbsTouch("abs_down", pt.first, pt.second, selectedMonitorIdx) }
                        }
                    } else if ((now - lastTapUpMs) < 280L && hypot((ev.x - lastTapUpX).toDouble(), (ev.y - lastTapUpY).toDouble()) < 55f * d) {
                        dragHoldActive = true
                        moved = true
                        HapticHelper.dragLockEngage(view)
                        dragHalo.setHalo(true, ev.x, ev.y)
                        sendExec.execute { sockClient?.sendMouseDown("left") }
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    maxPointers = maxOf(maxPointers, ev.pointerCount)
                    if (dragHoldActive) {
                        dragHoldActive = false
                        dragHalo.setHalo(false, ev.x, ev.y)
                        sendExec.execute { sockClient?.sendMouseUp("left") }
                    } else if (directTouch && liveScreenOn && ev.pointerCount == 2) {
                        val pt = mapViewPointToNormalized(ev.getX(0), ev.getY(0))
                        if (pt != null) {
                            sendExec.execute { sockClient?.sendAbsTouch("abs_up", pt.first, pt.second, selectedMonitorIdx) }
                        }
                    }
                    if (ev.pointerCount >= 2) {
                        lastMidX = (ev.getX(0) + ev.getX(1)) * 0.5f
                        lastMidY = (ev.getY(0) + ev.getY(1)) * 0.5f
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragHoldActive) {
                        dragHalo.setHalo(true, ev.x, ev.y)
                    }
                    if (ev.pointerCount >= 2) {
                        maxPointers = maxOf(maxPointers, ev.pointerCount)
                        val midX = (ev.getX(0) + ev.getX(1)) * 0.5f
                        val midY = (ev.getY(0) + ev.getY(1)) * 0.5f
                        val mdx = midX - lastMidX
                        val mdy = midY - lastMidY
                        lastMidX = midX
                        lastMidY = midY
                        if (liveScreenOn && zoomScale > 1.03f) {
                            panX += mdx
                            panY += mdy
                            updateImageMatrix()
                            moved = true
                        } else if (abs(mdy) > 1.2f) {
                            moved = true
                            accScroll += (mdy * 1.4f)
                            scheduleFlush()
                        }
                    } else if (ev.pointerCount == 1 && maxPointers == 1) {
                        if (directTouch && liveScreenOn) {
                            if (!moved && hypot((ev.x - downX).toDouble(), (ev.y - downY).toDouble()) > touchSlop * 0.5f) {
                                moved = true
                            }
                            val pt = mapViewPointToNormalized(ev.x, ev.y)
                            if (pt != null) {
                                sendExec.execute { sockClient?.sendAbsTouch("abs_move", pt.first, pt.second, selectedMonitorIdx) }
                            }
                        } else {
                            val dx = (ev.x - lastX) * sens
                            val dy = (ev.y - lastY) * sens
                            lastX = ev.x
                            lastY = ev.y
                            if (!moved && hypot((ev.x - downX).toDouble(), (ev.y - downY).toDouble()) > touchSlop) {
                                moved = true
                            }
                            accDx += dx
                            accDy += dy
                            scheduleFlush()
                        }
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val elapsed = now - downTimeMs
                    if (!moved && maxPointers >= 2 && ev.pointerCount == 2 && elapsed < 360L) {
                        HapticHelper.tap(view)
                        sendClick("right")
                        moved = true
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val elapsed = now - downTimeMs
                    if (directTouch && liveScreenOn) {
                        val pt = mapViewPointToNormalized(ev.x, ev.y)
                        if (pt != null) {
                            sendExec.execute { sockClient?.sendAbsTouch("abs_up", pt.first, pt.second, selectedMonitorIdx) }
                        }
                    } else if (dragHoldActive) {
                        dragHoldActive = false
                        dragHalo.setHalo(false, ev.x, ev.y)
                        HapticHelper.tap(view)
                        sendExec.execute { sockClient?.sendMouseUp("left") }
                    } else if (!moved && elapsed < 280L) {
                        HapticHelper.tap(view)
                        if (maxPointers >= 2) {
                            sendClick("right")
                        } else {
                            if (liveScreenOn && zoomScale > 1.05f && (now - lastTapUpMs) < 280L) {
                                zoomScale = 1f
                                panX = 0f
                                panY = 0f
                                updateImageMatrix()
                            } else {
                                sendClick("left")
                                lastTapUpMs = now
                                lastTapUpX = ev.x
                                lastTapUpY = ev.y
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (dragHoldActive) {
                        dragHoldActive = false
                        dragHalo.setHalo(false, ev.x, ev.y)
                        sendExec.execute { sockClient?.sendMouseUp("left") }
                    } else if (directTouch && liveScreenOn) {
                        val pt = mapViewPointToNormalized(ev.x, ev.y)
                        if (pt != null) {
                            sendExec.execute { sockClient?.sendAbsTouch("abs_up", pt.first, pt.second, selectedMonitorIdx) }
                        }
                    }
                    true
                }
                else -> false
            }
        }
        // Collapsible Floating Keyboard + 12-Chip Shortcut Bar stacked cleanly on top of canvas
        canvasStack = FrameLayout(this)
        canvasStack.addView(surface, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))

        val kbHostCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60B0B0E"))
                cornerRadius = 16 * d
            }
            setPadding((6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), (2 * d).toInt())
        }
        kbCtrl = NetworkHelper.attachRemoteKeyboardAndShortcutBarCtrl(
            activity = this,
            parent = kbHostCol,
            toggleButton = null,
            onText = { txt -> sendExec.execute { sockClient?.sendText(txt) } },
            onKey = { k -> sendKey(k) },
            onCombo = { c -> sendExec.execute { sockClient?.sendCombo(c) } },
        )
        kbHostCol.visibility = View.GONE
        kbHostCol.alpha = 0f

        floatingKbFab = Button(this).apply {
            text = "⌨"
            textSize = 15f
            setTextColor(Color.parseColor("#E0F2FE"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC141418"))
                cornerRadius = 20 * d
            }
            setPadding(0, 0, 0, 0)
            setOnClickListener {
                HapticHelper.tap(it)
                toggleFloatingKeyboardBar(showImeWhenOpening = false)
            }
        }
        // Long-press floating toggle directly opens the phone soft keyboard too
        floatingKbFab.setOnLongClickListener {
            HapticHelper.tap(it)
            toggleFloatingKeyboardBar(showImeWhenOpening = true)
            true
        }

        val kbTrayWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        kbTrayWrap.addView(floatingKbFab, LinearLayout.LayoutParams((42 * d).toInt(), (40 * d).toInt()).apply {
            bottomMargin = (6 * d).toInt()
        })
        kbTrayWrap.addView(kbHostCol, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        canvasStack.addView(kbTrayWrap, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.END,
        ).apply {
            marginStart = (8 * d).toInt()
            marginEnd = (8 * d).toInt()
            bottomMargin = (8 * d).toInt()
        })

        // Click + Slides Row (Portrait)
        clickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val lBtn = Button(this).apply {
            text = "Left"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { sendClick("left") }
        }
        val rBtn = Button(this).apply {
            text = "Right"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { sendClick("right") }
        }
        val prevBtn = Button(this).apply {
            text = "◀ Slide"
            textSize = 12f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { sendKey("left") }
        }
        val nextBtn = Button(this).apply {
            text = "Slide ▶"
            textSize = 12f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener { sendKey("right") }
        }
        val resetZoomBtn = Button(this).apply {
            text = "1x"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                zoomScale = 1f
                panX = 0f
                panY = 0f
                updateImageMatrix()
            }
        }
        clickRow.addView(lBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 0.9f).apply { marginEnd = (6 * d).toInt() })
        clickRow.addView(rBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 0.9f).apply { marginEnd = (6 * d).toInt() })
        clickRow.addView(prevBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply { marginEnd = (6 * d).toInt() })
        clickRow.addView(nextBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply { marginEnd = (6 * d).toInt() })
        clickRow.addView(resetZoomBtn, LinearLayout.LayoutParams((46 * d).toInt(), (44 * d).toInt()))

        // Translucent Right Control Rail (Landscape mode)
        landscapeRailCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC121216"))
                cornerRadius = 16 * d
            }
            setPadding((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt())
        }
        landscapeRail = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
            addView(landscapeRailCol)
        }

        mainCol.addView(canvasStack, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            bottomMargin = (8 * d).toInt()
        })
        mainCol.addView(clickRow)
        mainCol.addView(landscapeRail, LinearLayout.LayoutParams((108 * d).toInt(), ViewGroup.LayoutParams.MATCH_PARENT))

        root.addView(mainCol, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ))

        exitFsBtn = Button(this).apply {
            text = "Exit Fullscreen"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_chip)
            visibility = View.GONE
            setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
            setOnClickListener { setFullscreenMode(false) }
        }
        root.addView(exitFsBtn, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END,
        ).apply {
            topMargin = (14 * d).toInt()
            marginEnd = (14 * d).toInt()
        })

        setContentView(root)
        NetworkHelper.applySafeInsets(this, mainCol)
        applyOrientationLayout(resources.configuration.orientation)
        refreshModeButtons()
        loadMonitors()
        if (liveScreenOn) {
            toggleLiveScreen(true)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyOrientationLayout(newConfig.orientation)
        screenImg.post { updateImageMatrix() }
    }

    private fun toggleFloatingKeyboardBar(showImeWhenOpening: Boolean) {
        kbBarExpanded = !kbBarExpanded
        val barHost = kbCtrl.container.parent as? View ?: kbCtrl.container
        if (kbBarExpanded) {
            barHost.visibility = View.VISIBLE
            barHost.translationY = 18f * resources.displayMetrics.density
            barHost.alpha = 0f
            barHost.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(220L)
                .setInterpolator(OvershootInterpolator(0.9f))
                .start()
            floatingKbFab.text = "✕"
            if (showImeWhenOpening) {
                kbCtrl.setImeOpen(true)
            }
        } else {
            kbCtrl.setImeOpen(false)
            barHost.animate()
                .translationY(16f * resources.displayMetrics.density)
                .alpha(0f)
                .setDuration(150L)
                .withEndAction {
                    if (!kbBarExpanded) barHost.visibility = View.GONE
                }
                .start()
            floatingKbFab.text = "⌨"
        }
    }

    private fun populateLandscapeRail() {
        landscapeRailCol.removeAllViews()
        val d = resources.displayMetrics.density
        val specs = listOf<Pair<String, () -> Unit>>(
            (if (liveScreenOn) "Screen ON" else "Screen OFF") to { toggleLiveScreen(!liveScreenOn) },
            (if (sharpQuality) "Sharp" else "Smooth") to {
                sharpQuality = !sharpQuality
                Prefs.setStreamSharpMode(this, sharpQuality)
                refreshModeButtons()
                if (liveScreenOn) {
                    stopScreenStream()
                    startScreenStream()
                }
            },
            ("Mon ${selectedMonitorIdx + 1}/${monitors.size.coerceAtLeast(1)}") to { cycleMonitor() },
            (if (directTouch) "Direct" else "Pad") to {
                directTouch = !directTouch
                Prefs.setDirectTouchMode(this, directTouch)
                refreshModeButtons()
            },
            "⌨ IME" to {
                if (!kbBarExpanded) toggleFloatingKeyboardBar(showImeWhenOpening = true)
                else kbCtrl.setImeOpen(!kbCtrl.isImeOpen())
            },
            "1x" to {
                zoomScale = 1f
                panX = 0f
                panY = 0f
                updateImageMatrix()
            },
            (if (isFullscreen) "Exit FS" else "Full") to { setFullscreenMode(!isFullscreen) },
            "Close" to { finish() },
        )
        for ((lbl, act) in specs) {
            val b = Button(this).apply {
                text = lbl
                textSize = 11f
                setTextColor(
                    when {
                        lbl == "Screen ON" -> Color.parseColor("#A7F3D0")
                        lbl == "Sharp" -> Color.parseColor("#38BDF8")
                        lbl == "Smooth" -> Color.parseColor("#34D399")
                        lbl == "Close" -> Color.parseColor("#FCA5A5")
                        else -> Color.WHITE
                    }
                )
                setBackgroundResource(if (lbl == "Screen ON") R.drawable.btn_emerald else R.drawable.pill_chip)
                setPadding((6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt())
                setOnClickListener {
                    HapticHelper.tap(it)
                    act()
                }
            }
            landscapeRailCol.addView(b, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (36 * d).toInt(),
            ).apply { bottomMargin = (5 * d).toInt() })
        }
    }

    private fun applyOrientationLayout(orientation: Int) {
        val isLand = orientation == Configuration.ORIENTATION_LANDSCAPE
        val d = resources.displayMetrics.density
        if (isLand) {
            mainCol.orientation = LinearLayout.HORIZONTAL
            mainCol.setPadding((8 * d).toInt(), (6 * d).toInt(), (8 * d).toInt(), (6 * d).toInt())
            topBar.visibility = View.GONE
            controlStrip.visibility = View.GONE
            clickRow.visibility = View.GONE
            landscapeRail.visibility = if (isFullscreen) View.GONE else View.VISIBLE
            canvasStack.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = if (isFullscreen) 0 else (8 * d).toInt()
            }
            populateLandscapeRail()
        } else {
            mainCol.orientation = LinearLayout.VERTICAL
            val pad = (16 * d).toInt()
            mainCol.setPadding(pad, (12 * d).toInt(), pad, (12 * d).toInt())
            landscapeRail.visibility = View.GONE
            if (!isFullscreen) {
                topBar.visibility = View.VISIBLE
                controlStrip.visibility = View.VISIBLE
                clickRow.visibility = View.VISIBLE
            }
            canvasStack.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                bottomMargin = (8 * d).toInt()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        stopScreenStream()
    }

    override fun onResume() {
        super.onResume()
        if (liveScreenOn) {
            startScreenStream()
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(flushRunnable)
        stopScreenStream()
        sendExec.execute { sockClient?.close() }
        sendExec.shutdown()
        super.onDestroy()
    }

    private fun refreshModeButtons() {
        if (liveScreenOn) {
            screenBtn.text = "Screen: ON"
            screenBtn.setTextColor(Color.parseColor("#A7F3D0"))
            screenBtn.setBackgroundResource(R.drawable.btn_emerald)
            screenImg.visibility = View.VISIBLE
            hintTv.visibility = View.GONE
        } else {
            screenBtn.text = "Screen: OFF"
            screenBtn.setTextColor(Color.WHITE)
            screenBtn.setBackgroundResource(R.drawable.btn_secondary)
            screenImg.visibility = View.GONE
            hintTv.visibility = View.VISIBLE
        }
        if (directTouch) {
            modeBtn.text = "Direct Touch"
            modeBtn.setTextColor(Color.parseColor("#BAE6FD"))
            modeBtn.setBackgroundResource(R.drawable.btn_secondary)
        } else {
            modeBtn.text = "Trackpad"
            modeBtn.setTextColor(Color.WHITE)
            modeBtn.setBackgroundResource(R.drawable.btn_secondary)
        }
        val m = monitors.getOrNull(selectedMonitorIdx)
        monitorBtn.text = if (monitors.size > 1 && m != null) "Mon ${m.index + 1}/${monitors.size}" else "Display ${selectedMonitorIdx + 1}"
        if (sharpQuality) {
            qualityBtn.text = "Sharp"
            qualityBtn.setTextColor(Color.parseColor("#38BDF8"))
            qualityBtn.setBackgroundResource(R.drawable.btn_secondary)
        } else {
            qualityBtn.text = "Smooth"
            qualityBtn.setTextColor(Color.parseColor("#34D399"))
            qualityBtn.setBackgroundResource(R.drawable.btn_secondary)
        }
        statusTv.text = when {
            liveScreenOn && directTouch -> "Direct Touch · Tap/Drag PC Screen · Pinch to Zoom"
            liveScreenOn -> "Live Screen Trackpad · Double-Tap-Hold Drag · Pinch Zoom"
            else -> "Relative Trackpad · Double-Tap-Hold Drag (Screen Stream OFF)"
        }
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            populateLandscapeRail()
        }
    }

    private fun setFullscreenMode(fs: Boolean) {
        isFullscreen = fs
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (fs) {
            topBar.visibility = View.GONE
            controlStrip.visibility = View.GONE
            clickRow.visibility = View.GONE
            landscapeRail.visibility = View.GONE
            exitFsBtn.visibility = View.VISIBLE
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            if (!isLand) {
                topBar.visibility = View.VISIBLE
                controlStrip.visibility = View.VISIBLE
                clickRow.visibility = View.VISIBLE
                landscapeRail.visibility = View.GONE
            } else {
                topBar.visibility = View.GONE
                controlStrip.visibility = View.GONE
                clickRow.visibility = View.GONE
                landscapeRail.visibility = View.VISIBLE
            }
            exitFsBtn.visibility = View.GONE
            ctrl.show(WindowInsetsCompat.Type.systemBars())
        }
        screenImg.post { updateImageMatrix() }
    }

    private fun loadMonitors() {
        sendExec.execute {
            val fetched = runCatching { HybridClient.fetchMonitors(pcConfig) }.getOrNull()
            if (!fetched.isNullOrEmpty()) {
                runOnUiThread {
                    monitors = fetched
                    selectedMonitorIdx = if (intent.hasExtra("monitor_index")) {
                        selectedMonitorIdx.coerceIn(0, fetched.lastIndex)
                    } else {
                        fetched.indexOfFirst { it.primary }.takeIf { it >= 0 } ?: 0
                    }
                    refreshModeButtons()
                }
            }
        }
    }

    private fun cycleMonitor() {
        if (monitors.size <= 1) {
            loadMonitors()
            return
        }
        selectedMonitorIdx = (selectedMonitorIdx + 1) % monitors.size
        zoomScale = 1f
        panX = 0f
        panY = 0f
        refreshModeButtons()
        if (liveScreenOn) {
            stopScreenStream()
            startScreenStream()
        }
    }

    private fun toggleLiveScreen(enable: Boolean) {
        liveScreenOn = enable
        if (enable) {
            startScreenStream()
        } else {
            stopScreenStream()
        }
        refreshModeButtons()
    }

    private fun startScreenStream() {
        stopScreenStream()
        val flag = AtomicBoolean(false)
        streamStop = flag
        val gen = streamGen.incrementAndGet()
        val mon = selectedMonitorIdx
        val q = if (sharpQuality) 82 else 45
        val fps = if (sharpQuality) 15 else 22
        val widthPx = if (sharpQuality) 1440 else 854
        val t = Thread({
            HybridClient.streamMjpegScreen(
                cfg = pcConfig,
                monitorIndex = mon,
                quality = q,
                fps = fps,
                stopFlag = flag,
                activeSocketRef = streamSocketRef,
                widthPx = widthPx,
                onFrame = { bmp ->
                    if (!flag.get() && streamGen.get() == gen) {
                        runOnUiThread {
                            if (!flag.get() && streamGen.get() == gen) {
                                latestBitmap = bmp
                                screenImg.setImageBitmap(bmp)
                                updateImageMatrix()
                            }
                        }
                    }
                },
                onError = { err ->
                    runOnUiThread {
                        if (liveScreenOn && !flag.get() && streamGen.get() == gen) {
                            Toast.makeText(this, "Screen stream: $err", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            )
        }, "NensScreenStream").apply {
            isDaemon = true
            start()
        }
        streamThread = t
    }

    private fun stopScreenStream() {
        streamGen.incrementAndGet()
        streamStop.set(true)
        runCatching { streamSocketRef.getAndSet(null)?.close() }
        streamThread?.interrupt()
        streamThread = null
    }

    private fun updateImageMatrix() {
        val bmp = latestBitmap ?: return
        val vw = screenImg.width.toFloat()
        val vh = screenImg.height.toFloat()
        if (vw <= 1f || vh <= 1f || bmp.width <= 0 || bmp.height <= 0) return

        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        val baseScale = minOf(vw / bw, vh / bh)
        val totalScale = baseScale * zoomScale
        val scaledW = bw * totalScale
        val scaledH = bh * totalScale

        val defaultTx = (vw - scaledW) * 0.5f
        val defaultTy = (vh - scaledH) * 0.5f
        if (zoomScale <= 1.02f) {
            panX = 0f
            panY = 0f
        } else {
            val maxPanX = ((scaledW - vw) * 0.5f).coerceAtLeast(0f)
            val maxPanY = ((scaledH - vh) * 0.5f).coerceAtLeast(0f)
            panX = panX.coerceIn(-maxPanX, maxPanX)
            panY = panY.coerceIn(-maxPanY, maxPanY)
        }
        drawMatrix.reset()
        drawMatrix.postScale(totalScale, totalScale)
        drawMatrix.postTranslate(defaultTx + panX, defaultTy + panY)
        drawMatrix.invert(invMatrix)
        screenImg.imageMatrix = drawMatrix
    }

    private fun mapViewPointToNormalized(vx: Float, vy: Float): Pair<Float, Float>? {
        val vw = screenImg.width.toFloat().coerceAtLeast(1f)
        val vh = screenImg.height.toFloat().coerceAtLeast(1f)
        val lx = vx - screenImg.left.toFloat()
        val ly = vy - screenImg.top.toFloat()
        val bmp = latestBitmap ?: return (lx / vw).coerceIn(0f, 1f) to (ly / vh).coerceIn(0f, 1f)
        val bw = bmp.width.toFloat().coerceAtLeast(1f)
        val bh = bmp.height.toFloat().coerceAtLeast(1f)
        val baseScale = minOf(vw / bw, vh / bh)
        val totalScale = (baseScale * zoomScale).coerceAtLeast(0.0001f)
        val scaledW = bw * totalScale
        val scaledH = bh * totalScale
        val defaultTx = (vw - scaledW) * 0.5f
        val defaultTy = (vh - scaledH) * 0.5f
        val effPanX = if (zoomScale <= 1.02f) 0f else panX
        val effPanY = if (zoomScale <= 1.02f) 0f else panY
        val bx = (lx - (defaultTx + effPanX)) / totalScale
        val by = (ly - (defaultTy + effPanY)) / totalScale
        val nx = (bx / bw).coerceIn(0f, 1f)
        val ny = (by / bh).coerceIn(0f, 1f)
        return nx to ny
    }

    private fun scheduleFlush() {
        if (flushScheduled) return
        flushScheduled = true
        mainHandler.postDelayed(flushRunnable, 12L)
    }

    private fun sendClick(btn: String) {
        sendExec.execute { sockClient?.sendClick(btn) }
    }

    private fun sendKey(key: String) {
        sendExec.execute { sockClient?.sendKey(key) }
    }
}
