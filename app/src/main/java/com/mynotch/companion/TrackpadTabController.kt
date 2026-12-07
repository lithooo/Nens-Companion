package com.mynotch.companion

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.net.Socket
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

class TrackpadTabController(private val host: MainActivity) {
    lateinit var tpSurface: FrameLayout
        private set
    private lateinit var tpScreenToggleBtn: Button
    private lateinit var tpQualityBtn: Button
    private lateinit var tpMonitorBtn: Button
    private lateinit var tpScreenImg: ImageView
    private lateinit var tpHintTv: TextView
    private lateinit var tpDragHalo: DragHaloOverlayView
    private lateinit var tpSensLabelTv: TextView
    lateinit var tpSensSlider: AppleCapsuleSliderView
        private set

    private var tpSocket: HybridClient.TrackpadSocketClient? = null
    var tpScreenOn = false
        private set
    private var tpSharpQuality = false
    private var tpMonitors: List<MonitorInfo> = listOf(MonitorInfo(0, "Display 1", 1920, 1080, true))
    private var tpMonIdx = 0
    private var tpStreamStop = AtomicBoolean(true)
    private val tpStreamGen = AtomicLong(0L)
    private val tpStreamSocketRef = AtomicReference<Socket?>(null)
    private var tpStreamThread: Thread? = null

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

    private val tpFlushRunnable = Runnable {
        tpFlushPending = false
        val dx = tpAccDx.roundToInt()
        val dy = tpAccDy.roundToInt()
        val sc = tpAccScroll.roundToInt()
        tpAccDx -= dx
        tpAccDy -= dy
        tpAccScroll -= sc
        val sock = ensureSocket() ?: return@Runnable
        if (dx != 0 || dy != 0) host.tpExec.execute { sock.sendMove(dx, dy) }
        if (sc != 0) host.tpExec.execute { sock.sendScroll(sc) }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun build(d: Float, pad: Int): LinearLayout {
        tpSlop = ViewConfiguration.get(host).scaledTouchSlop.toFloat().coerceAtLeast(10f)
        tpSharpQuality = Prefs.isStreamSharpMode(host)

        val col = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }

        // Top Toggle Bar
        val topBar = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        tpScreenToggleBtn = Button(host).apply {
            text = "Screen: OFF"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                HapticHelper.tap(it)
                toggleEmbeddedScreen(!tpScreenOn)
            }
        }
        tpQualityBtn = Button(host).apply {
            text = if (tpSharpQuality) "Sharp" else "Smooth"
            textSize = 11.5f
            setTextColor(Color.parseColor(if (tpSharpQuality) "#38BDF8" else "#34D399"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                HapticHelper.tap(it)
                tpSharpQuality = !tpSharpQuality
                Prefs.setStreamSharpMode(host, tpSharpQuality)
                text = if (tpSharpQuality) "Sharp" else "Smooth"
                setTextColor(Color.parseColor(if (tpSharpQuality) "#38BDF8" else "#34D399"))
                if (tpScreenOn) {
                    stopEmbeddedScreenStream()
                    startEmbeddedScreenStream()
                }
            }
        }
        tpMonitorBtn = Button(host).apply {
            text = "Disp 1"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { cycleEmbeddedMonitor() }
        }
        val kbBtn = Button(host).apply {
            text = "⌨"
            textSize = 12f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.btn_secondary)
        }
        val fsLaunchBtn = Button(host).apply {
            text = "Full"
            textSize = 11.5f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener {
                val wasScreenOn = tpScreenOn
                toggleEmbeddedScreen(false)
                host.startActivity(
                    Intent(host, TrackpadActivity::class.java)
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
        col.addView(topBar, host.marginBottom((10 * d).toInt()))

        // Embedded Trackpad + Screen Surface + Cyan Drag-Lock Halo
        tpSurface = FrameLayout(host).apply {
            setBackgroundResource(R.drawable.trackpad_surface)
            clipToOutline = true
        }
        tpScreenImg = ImageView(host).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        tpHintTv = TextView(host).apply {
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
        tpDragHalo = DragHaloOverlayView(host).apply {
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
            val sens = Prefs.getTrackpadSensitivity(host)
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
                        ensureSocket()?.let { s -> host.tpExec.execute { s.sendMouseDown("left") } }
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    tpMaxPointers = maxOf(tpMaxPointers, ev.pointerCount)
                    if (tpDragHold) {
                        tpDragHold = false
                        tpDragHalo.setHalo(false, ev.x, ev.y)
                        ensureSocket()?.let { s -> host.tpExec.execute { s.sendMouseUp("left") } }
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
                        ensureSocket()?.let { s -> host.tpExec.execute { s.sendClick("right") } }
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
                        ensureSocket()?.let { s -> host.tpExec.execute { s.sendMouseUp("left") } }
                    } else if (!tpMoved && elapsed < 280L) {
                        HapticHelper.tap(view)
                        val btn = if (tpMaxPointers >= 2) "right" else "left"
                        ensureSocket()?.let { s -> host.tpExec.execute { s.sendClick(btn) } }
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
                        ensureSocket()?.let { s -> host.tpExec.execute { s.sendMouseUp("left") } }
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
            activity = host,
            parent = col,
            toggleButton = kbBtn,
            onText = { txt -> ensureSocket()?.let { s -> host.tpExec.execute { s.sendText(txt) } } },
            onKey = { k -> ensureSocket()?.let { s -> host.tpExec.execute { s.sendKey(k) } } },
            onCombo = { c -> ensureSocket()?.let { s -> host.tpExec.execute { s.sendCombo(c) } } },
        )

        // Trackpad Sensitivity Card
        val sensCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (12 * d).toInt(), pad, (12 * d).toInt())
        }
        val curSens = Prefs.getTrackpadSensitivity(host)
        tpSensLabelTv = TextView(host).apply {
            text = "Cursor Sensitivity · ${String.format(Locale.US, "%.2fx", curSens)}"
            textSize = 13f
            setTextColor(Color.parseColor("#CBD5E1"))
        }
        tpSensSlider = AppleCapsuleSliderView(host).apply {
            progress = (((curSens - 0.6f) / 2.6f) * 100f).roundToInt().coerceIn(0, 100)
            onProgressLive = { p ->
                val s = 0.6f + (p / 100f) * 2.6f
                tpSensLabelTv.text = "Cursor Sensitivity · ${String.format(Locale.US, "%.2fx", s)}"
            }
            onProgressCommit = { p ->
                val s = 0.6f + (p / 100f) * 2.6f
                Prefs.setTrackpadSensitivity(host, s)
            }
        }
        sensCard.addView(tpSensLabelTv, host.marginBottom((6 * d).toInt()))
        sensCard.addView(tpSensSlider)
        col.addView(sensCard)

        return col
    }

    private fun ensureSocket(): HybridClient.TrackpadSocketClient? {
        val cfg = Prefs.getPairedPc(host) ?: return null
        if (tpSocket == null) {
            tpSocket = HybridClient.TrackpadSocketClient(cfg)
        }
        return tpSocket
    }

    private fun scheduleTpFlush() {
        if (tpFlushPending) return
        tpFlushPending = true
        host.mainHandler.postDelayed(tpFlushRunnable, 12L)
    }

    fun loadEmbeddedMonitors() {
        val cfg = Prefs.getPairedPc(host) ?: return
        host.ioExec.execute {
            val mons = runCatching { HybridClient.fetchMonitors(cfg) }.getOrNull()
            if (!mons.isNullOrEmpty()) {
                host.runOnUiThread {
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

    fun toggleEmbeddedScreen(enable: Boolean) {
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

    fun startEmbeddedScreenStream() {
        val cfg = Prefs.getPairedPc(host) ?: return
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
                        host.runOnUiThread {
                            if (!flag.get() && tpStreamGen.get() == gen && tpScreenOn) {
                                tpScreenImg.setImageBitmap(bmp)
                            }
                        }
                    }
                },
                onError = { err ->
                    host.runOnUiThread {
                        if (tpScreenOn && !flag.get() && tpStreamGen.get() == gen) {
                            Toast.makeText(host, "Stream: $err", Toast.LENGTH_SHORT).show()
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

    fun stopEmbeddedScreenStream() {
        tpStreamGen.incrementAndGet()
        tpStreamStop.set(true)
        runCatching { tpStreamSocketRef.getAndSet(null)?.close() }
        tpStreamThread?.interrupt()
        tpStreamThread = null
    }

    fun destroy() {
        host.mainHandler.removeCallbacks(tpFlushRunnable)
        stopEmbeddedScreenStream()
        host.tpExec.execute { tpSocket?.close() }
    }
}
