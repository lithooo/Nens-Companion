package com.mynotch.companion

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.theme.MotionSpecs
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.NensTheme
import com.mynotch.companion.ui.theme.TabularStyle
import com.mynotch.companion.ui.theme.nensTactilePress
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

    private var screenImg: ImageView? = null
    private var screenTex: TextureView? = null
    private var videoSurface: Surface? = null
    private var hintTv: TextView? = null
    private var dragHalo: DragHaloOverlayView? = null
    private var surfaceContainer: FrameLayout? = null
    private var touchSlop = 12f

    private var liveScreenOn by mutableStateOf(false)
    private var sharpQuality by mutableStateOf(false)
    private var preferMjpeg by mutableStateOf(false)
    private var bitratePreset by mutableStateOf(StreamBitratePreset.BALANCED)
    private var directTouch by mutableStateOf(false)
    private var isFullscreen by mutableStateOf(false)
    private var kbBarExpanded by mutableStateOf(false)
    private var requestImeOnExpand by mutableStateOf(false)
    private var monitors by mutableStateOf(listOf(MonitorInfo(0, "Display 1", 1920, 1080, true)))
    private var selectedMonitorIdx by mutableIntStateOf(0)

    private var usingH264 by mutableStateOf(true)
    private var hudRouteTag by mutableStateOf("LAN")
    private var hudCodecLabel by mutableStateOf("H.264")
    private var hudFps by mutableIntStateOf(60)
    private var hudRateBps by mutableDoubleStateOf(0.0)
    private var hudTotalBytes by mutableLongStateOf(0L)
    private var videoW by mutableIntStateOf(0)
    private var videoH by mutableIntStateOf(0)
    private var isActivityResumed = false

    private var lastZoomBoundaryHit = 0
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
    private var threeFingerStartX = 0f
    private var threeFingerStartY = 0f
    private var threeFingerTriggered = false
    private var moved = false
    private var accDx = 0f
    private var accDy = 0f
    private var accScroll = 0f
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
            c.sendMove(dx, dy)
        }
        if (sc != 0) {
            c.sendScroll(sc)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
        )
        super.onCreate(savedInstanceState)
        registerNensActivityTransitions()
        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            Toast.makeText(this, "Pair your PC first", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        pcConfig = cfg
        HybridClient.stopActiveScreenStream()
        directTouch = Prefs.isDirectTouchMode(this)
        sharpQuality = Prefs.isStreamSharpMode(this)
        preferMjpeg = Prefs.isStreamPreferMjpeg(this)
        bitratePreset = Prefs.getStreamBitratePreset(this)
        usingH264 = !preferMjpeg
        hudCodecLabel = if (preferMjpeg) "MJPEG" else "H.264"
        hudRouteTag = HybridClient.shortRouteTag(HybridClient.lastConnectedRoute)
        liveScreenOn = intent.getBooleanExtra("start_screen", false)
        selectedMonitorIdx = intent.getIntExtra("monitor_index", 0).coerceAtLeast(0)
        sockClient = HybridClient.TrackpadSocketClient(cfg)
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop.toFloat().coerceAtLeast(10f)

        loadMonitors()

        setContent {
            NensTheme {
                TrackpadFullScreen(
                    pcName = pcConfig.pcName,
                    liveScreenOn = liveScreenOn,
                    sharpQuality = sharpQuality,
                    preferMjpeg = preferMjpeg,
                    bitratePreset = bitratePreset,
                    hudText = if (liveScreenOn) {
                        "$hudRouteTag · $hudCodecLabel · $hudFps FPS · ${StreamBandwidthMeter.formatHudSuffix(hudRateBps, hudTotalBytes)}"
                    } else {
                        "$hudRouteTag · Standby"
                    },
                    directTouch = directTouch,
                    isFullscreen = isFullscreen,
                    kbBarExpanded = kbBarExpanded,
                    requestImeOnExpand = requestImeOnExpand,
                    monitors = monitors,
                    selectedMonitorIdx = selectedMonitorIdx,
                    onConsumeImeRequest = { requestImeOnExpand = false },
                    onToggleKeyboardBar = { openIme ->
                        val next = !kbBarExpanded
                        requestImeOnExpand = next && openIme
                        kbBarExpanded = next
                    },
                    onToggleLiveScreen = { toggleLiveScreen(!liveScreenOn) },
                    onToggleQuality = {
                        sharpQuality = !sharpQuality
                        Prefs.setStreamSharpMode(this, sharpQuality)
                        if (liveScreenOn) {
                            startScreenStream()
                        }
                    },
                    onToggleCodec = {
                        preferMjpeg = !preferMjpeg
                        Prefs.setStreamPreferMjpeg(this, preferMjpeg)
                        usingH264 = !preferMjpeg
                        hudCodecLabel = if (preferMjpeg) "MJPEG" else "H.264"
                        if (liveScreenOn) {
                            startScreenStream()
                        }
                    },
                    onCycleBitratePreset = {
                        val all = StreamBitratePreset.entries
                        val next = all[(bitratePreset.ordinal + 1) % all.size]
                        bitratePreset = next
                        Prefs.setStreamBitratePreset(this, next)
                        if (liveScreenOn) {
                            startScreenStream()
                        }
                    },
                    onCycleMonitor = ::cycleMonitor,
                    onToggleDirectTouch = {
                        directTouch = !directTouch
                        Prefs.setDirectTouchMode(this, directTouch)
                    },
                    onToggleFullscreen = { setFullscreenMode(!isFullscreen) },
                    onResetZoom = {
                        zoomScale = 1f
                        panX = 0f
                        panY = 0f
                        updateImageMatrix()
                    },
                    onClickLeft = { sendClick("left") },
                    onClickRight = { sendClick("right") },
                    onSendKey = ::sendKey,
                    onSendText = { txt -> sockClient?.sendText(txt) },
                    onSendCombo = { combo -> sockClient?.sendCombo(combo) },
                    onClose = { finish() },
                    surfaceFactory = ::createTouchSurfaceView,
                    onSurfaceBound = { syncSurfaceVisibility() },
                )
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createTouchSurfaceView(): FrameLayout {
        surfaceContainer?.let { return it }
        val d = resources.displayMetrics.density
        val pad = (16 * d).toInt()
        val surface = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.trackpad_surface)
            clipToOutline = true
        }
        val tex = TextureView(this).apply {
            isOpaque = false
            visibility = if (liveScreenOn && usingH264) View.VISIBLE else View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    videoSurface?.release()
                    videoSurface = Surface(st)
                    updateImageMatrix()
                }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                    updateImageMatrix()
                }
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    videoSurface?.release()
                    videoSurface = null
                    return true
                }
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateImageMatrix() }
        }
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.MATRIX
            visibility = if (liveScreenOn && !usingH264) View.VISIBLE else View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateImageMatrix() }
        }
        val hint = TextView(this).apply {
            text = "Move 1 finger · Tap = Left Click\n2-Finger Tap = Right Click · 2-Finger Drag = Scroll\nDouble-Tap & Hold = Drag Items · Pinch = Zoom Screen"
            textSize = 13.5f
            gravity = Gravity.CENTER
            setTextColor(AndroidColor.parseColor("#64748B"))
            setPadding(pad, pad, pad, pad)
            visibility = if (liveScreenOn) View.GONE else View.VISIBLE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            )
        }
        val halo = DragHaloOverlayView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        surface.addView(tex)
        surface.addView(img)
        surface.addView(hint)
        surface.addView(halo)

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
                    threeFingerTriggered = false
                    moved = false
                    dragHoldActive = false

                    if (directTouch && liveScreenOn) {
                        val pt = mapViewPointToNormalized(ev.x, ev.y)
                        if (pt != null) {
                            HapticHelper.tap(view)
                            sockClient?.sendAbsTouch("abs_down", pt.first, pt.second, selectedMonitorIdx)
                        }
                    } else if ((now - lastTapUpMs) < 280L && hypot((ev.x - lastTapUpX).toDouble(), (ev.y - lastTapUpY).toDouble()) < 55f * d) {
                        dragHoldActive = true
                        moved = true
                        HapticHelper.dragLockEngage(view)
                        halo.setHalo(true, ev.x, ev.y)
                        sockClient?.sendMouseDown("left")
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    maxPointers = maxOf(maxPointers, ev.pointerCount)
                    if (dragHoldActive) {
                        dragHoldActive = false
                        halo.setHalo(false, ev.x, ev.y)
                        sockClient?.sendMouseUp("left")
                    } else if (directTouch && liveScreenOn && ev.pointerCount == 2) {
                        val pt = mapViewPointToNormalized(ev.getX(0), ev.getY(0))
                        if (pt != null) {
                            sockClient?.sendAbsTouch("abs_up", pt.first, pt.second, selectedMonitorIdx)
                        }
                    }
                    if (ev.pointerCount >= 2) {
                        lastMidX = (ev.getX(0) + ev.getX(1)) * 0.5f
                        lastMidY = (ev.getY(0) + ev.getY(1)) * 0.5f
                    }
                    if (ev.pointerCount == 3) {
                        threeFingerStartX = (ev.getX(0) + ev.getX(1) + ev.getX(2)) / 3f
                        threeFingerStartY = (ev.getY(0) + ev.getY(1) + ev.getY(2)) / 3f
                        threeFingerTriggered = false
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragHoldActive) {
                        halo.setHalo(true, ev.x, ev.y)
                    }
                    if (ev.pointerCount == 3) {
                        maxPointers = maxOf(maxPointers, 3)
                        if (!threeFingerTriggered) {
                            val cx = (ev.getX(0) + ev.getX(1) + ev.getX(2)) / 3f
                            val cy = (ev.getY(0) + ev.getY(1) + ev.getY(2)) / 3f
                            val dx = cx - threeFingerStartX
                            val dy = cy - threeFingerStartY
                            val threshold = 44f * d
                            if (abs(dy) > threshold && abs(dy) > abs(dx) && dy < 0f) {
                                threeFingerTriggered = true
                                moved = true
                                HapticHelper.tap(view)
                                sockClient?.sendCombo("win+tab")
                            } else if (abs(dx) > threshold && abs(dx) > abs(dy)) {
                                threeFingerTriggered = true
                                moved = true
                                HapticHelper.tap(view)
                                sockClient?.sendCombo(if (dx < 0f) "ctrl+win+right" else "ctrl+win+left")
                            }
                        }
                    } else if (ev.pointerCount >= 2) {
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
                                sockClient?.sendAbsTouch("abs_move", pt.first, pt.second, selectedMonitorIdx)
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
                    if (!moved && maxPointers == 3 && ev.pointerCount == 3 && !threeFingerTriggered && elapsed < 360L) {
                        HapticHelper.tap(view)
                        sendClick("middle")
                        moved = true
                    } else if (!moved && maxPointers == 2 && ev.pointerCount == 2 && elapsed < 360L) {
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
                            sockClient?.sendAbsTouch("abs_up", pt.first, pt.second, selectedMonitorIdx)
                        }
                    } else if (dragHoldActive) {
                        dragHoldActive = false
                        halo.setHalo(false, ev.x, ev.y)
                        HapticHelper.tap(view)
                        sockClient?.sendMouseUp("left")
                    } else if (!moved && elapsed < 280L) {
                        HapticHelper.tap(view)
                        if (maxPointers == 3) {
                            sendClick("middle")
                        } else if (maxPointers >= 2) {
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
                        halo.setHalo(false, ev.x, ev.y)
                        sockClient?.sendMouseUp("left")
                    } else if (directTouch && liveScreenOn) {
                        val pt = mapViewPointToNormalized(ev.x, ev.y)
                        if (pt != null) {
                            sockClient?.sendAbsTouch("abs_up", pt.first, pt.second, selectedMonitorIdx)
                        }
                    }
                    true
                }
                else -> false
            }
        }

        screenTex = tex
        screenImg = img
        hintTv = hint
        dragHalo = halo
        surfaceContainer = surface
        latestBitmap?.let { bmp ->
            img.setImageBitmap(bmp)
            updateImageMatrix()
        }
        return surface
    }

    private fun syncSurfaceVisibility() {
        screenTex?.visibility = if (liveScreenOn && usingH264) View.VISIBLE else View.GONE
        screenImg?.visibility = if (liveScreenOn && !usingH264) View.VISIBLE else View.GONE
        hintTv?.visibility = if (liveScreenOn) View.GONE else View.VISIBLE
        if (liveScreenOn) {
            (if (usingH264) screenTex else screenImg)?.post { updateImageMatrix() }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        (if (usingH264) screenTex else screenImg)?.post { updateImageMatrix() }
    }

    private fun cancelInputAndClearPending() {
        mainHandler.removeCallbacks(flushRunnable)
        flushScheduled = false
        accDx = 0f
        accDy = 0f
        accScroll = 0f
        if (dragHoldActive) {
            dragHoldActive = false
            dragHalo?.setHalo(false, 0f, 0f)
        }
        sockClient?.cancelPendingAndClose()
    }

    override fun onPause() {
        isActivityResumed = false
        cancelInputAndClearPending()
        stopScreenStream()
        super.onPause()
    }

    override fun onStop() {
        isActivityResumed = false
        cancelInputAndClearPending()
        stopScreenStream()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        if (liveScreenOn) {
            startScreenStream()
        }
    }

    override fun finish() {
        super.finish()
        applyNensCloseTransition()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(flushRunnable)
        stopScreenStream()
        sockClient?.close()
        sendExec.shutdownNow()
        videoSurface?.release()
        videoSurface = null
        super.onDestroy()
    }

    private fun setFullscreenMode(fs: Boolean) {
        isFullscreen = fs
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        if (fs) {
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            ctrl.show(WindowInsetsCompat.Type.systemBars())
        }
        screenImg?.post { updateImageMatrix() }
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
        syncSurfaceVisibility()
    }

    private fun startScreenStream() {
        if (!isActivityResumed) return
        stopScreenStream()
        val flag = AtomicBoolean(false)
        streamStop = flag
        val gen = streamGen.incrementAndGet()
        val mon = selectedMonitorIdx
        val sharp = sharpQuality
        val mjpegOnly = preferMjpeg
        val preset = bitratePreset
        usingH264 = !mjpegOnly
        hudCodecLabel = if (mjpegOnly) "MJPEG" else "H.264"
        hudRateBps = 0.0
        hudTotalBytes = 0L
        syncSurfaceVisibility()

        val t = Thread({
            HybridClient.streamScreenSmart(
                cfg = pcConfig,
                monitorIndex = mon,
                sharpQuality = sharp,
                preferMjpeg = mjpegOnly,
                stopFlag = flag,
                activeSocketRef = streamSocketRef,
                surfaceProvider = { videoSurface },
                onVideoSize = { vw, vh ->
                    runOnUiThread {
                        if (!flag.get() && streamGen.get() == gen) {
                            videoW = vw
                            videoH = vh
                            usingH264 = true
                            syncSurfaceVisibility()
                            updateImageMatrix()
                        }
                    }
                },
                onCodecMode = { isH264, routeShort, fps ->
                    runOnUiThread {
                        if (!flag.get() && streamGen.get() == gen) {
                            usingH264 = isH264
                            hudRouteTag = routeShort
                            hudCodecLabel = if (isH264) "H.264" else "MJPEG"
                            hudFps = fps
                            syncSurfaceVisibility()
                        }
                    }
                },
                onMjpegFrame = { bmp ->
                    if (!flag.get() && streamGen.get() == gen) {
                        runOnUiThread {
                            if (!flag.get() && streamGen.get() == gen) {
                                usingH264 = false
                                latestBitmap = bmp
                                screenImg?.setImageBitmap(bmp)
                                syncSurfaceVisibility()
                                updateImageMatrix()
                            }
                        }
                    }
                },
                onBandwidth = { bps, total ->
                    if (!flag.get() && streamGen.get() == gen) {
                        runOnUiThread {
                            if (!flag.get() && streamGen.get() == gen) {
                                hudRateBps = bps
                                hudTotalBytes = total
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
                bitratePreset = preset,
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
        HybridClient.stopActiveScreenStream()
        runCatching { streamSocketRef.getAndSet(null)?.close() }
        streamThread?.interrupt()
        streamThread = null
        hudRateBps = 0.0
        hudTotalBytes = 0L
    }

    private fun currentVideoSize(): Pair<Float, Float>? {
        return if (usingH264) {
            if (videoW > 0 && videoH > 0) videoW.toFloat() to videoH.toFloat() else null
        } else {
            val bmp = latestBitmap ?: return null
            if (bmp.width > 0 && bmp.height > 0) bmp.width.toFloat() to bmp.height.toFloat() else null
        }
    }

    private fun updateImageMatrix() {
        val activeView: View = (if (usingH264) screenTex else screenImg) ?: return
        val (bw, bh) = currentVideoSize() ?: return
        val vw = activeView.width.toFloat()
        val vh = activeView.height.toFloat()
        if (vw <= 1f || vh <= 1f) return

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
        if (usingH264) {
            // TextureView transforms its [0..vw]x[0..vh] buffer directly, so normalize to scaled box
            drawMatrix.postScale(scaledW / vw, scaledH / vh)
            drawMatrix.postTranslate(defaultTx + panX, defaultTy + panY)
            screenTex?.setTransform(drawMatrix)
        } else {
            drawMatrix.postScale(totalScale, totalScale)
            drawMatrix.postTranslate(defaultTx + panX, defaultTy + panY)
            drawMatrix.invert(invMatrix)
            screenImg?.imageMatrix = drawMatrix
        }
    }

    private fun mapViewPointToNormalized(vx: Float, vy: Float): Pair<Float, Float>? {
        val activeView: View = (if (usingH264) screenTex else screenImg) ?: return null
        val vw = activeView.width.toFloat().coerceAtLeast(1f)
        val vh = activeView.height.toFloat().coerceAtLeast(1f)
        val lx = vx - activeView.left.toFloat()
        val ly = vy - activeView.top.toFloat()
        val (bw, bh) = currentVideoSize() ?: return (lx / vw).coerceIn(0f, 1f) to (ly / vh).coerceIn(0f, 1f)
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
        sockClient?.sendClick(btn)
    }

    private fun sendKey(key: String) {
        sockClient?.sendKey(key)
    }
}

@Composable
private fun TrackpadFullScreen(
    pcName: String,
    liveScreenOn: Boolean,
    sharpQuality: Boolean,
    preferMjpeg: Boolean,
    bitratePreset: StreamBitratePreset,
    hudText: String,
    directTouch: Boolean,
    isFullscreen: Boolean,
    kbBarExpanded: Boolean,
    requestImeOnExpand: Boolean,
    monitors: List<MonitorInfo>,
    selectedMonitorIdx: Int,
    onConsumeImeRequest: () -> Unit,
    onToggleKeyboardBar: (openIme: Boolean) -> Unit,
    onToggleLiveScreen: () -> Unit,
    onToggleQuality: () -> Unit,
    onToggleCodec: () -> Unit,
    onCycleBitratePreset: () -> Unit,
    onCycleMonitor: () -> Unit,
    onToggleDirectTouch: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onResetZoom: () -> Unit,
    onClickLeft: () -> Unit,
    onClickRight: () -> Unit,
    onSendKey: (String) -> Unit,
    onSendText: (String) -> Unit,
    onSendCombo: (String) -> Unit,
    onClose: () -> Unit,
    surfaceFactory: () -> FrameLayout,
    onSurfaceBound: () -> Unit,
) {
    val view = LocalView.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val curMon = monitors.getOrNull(selectedMonitorIdx)
    val monLabel = if (monitors.size > 1 && curMon != null) {
        "Mon ${curMon.index + 1}/${monitors.size}"
    } else {
        "Display ${selectedMonitorIdx + 1}"
    }
    val subtitle = when {
        liveScreenOn && directTouch -> "Direct Touch · Tap/Drag PC Screen · Pinch to Zoom"
        liveScreenOn -> "Live Screen Trackpad · Double-Tap-Hold Drag · Pinch Zoom"
        else -> "Relative Trackpad · Double-Tap-Hold Drag (Screen Stream OFF)"
    }

    Surface(
        color = NensColors.OledBlack,
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isFullscreen) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
                ),
        ) {
            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (isFullscreen) 0.dp else 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        TrackpadSurfaceHost(
                            liveScreenOn = liveScreenOn,
                            kbBarExpanded = kbBarExpanded,
                            requestImeOnExpand = requestImeOnExpand,
                            onConsumeImeRequest = onConsumeImeRequest,
                            onToggleKeyboardBar = onToggleKeyboardBar,
                            onSendKey = onSendKey,
                            onSendText = onSendText,
                            onSendCombo = onSendCombo,
                            surfaceFactory = surfaceFactory,
                            onSurfaceBound = onSurfaceBound,
                        )
                    }

                    if (!isFullscreen) {
                        NensCard(
                            containerColor = NensColors.CardSurface,
                            cornerRadius = 18.dp,
                            contentPadding = PaddingValues(8.dp),
                            modifier = Modifier
                                .width(118.dp)
                                .fillMaxHeight(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                NensPillChip(
                                    label = if (liveScreenOn) "Screen ON" else "Screen OFF",
                                    selected = liveScreenOn,
                                    accent = NensColors.AccentEmerald,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { HapticHelper.tap(view); onToggleLiveScreen() },
                                )
                                NensPillChip(
                                    label = if (sharpQuality) "Sharp" else "Smooth",
                                    selected = sharpQuality,
                                    accent = if (sharpQuality) NensColors.AccentCyan else NensColors.AccentEmerald,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { HapticHelper.tap(view); onToggleQuality() },
                                )
                                NensPillChip(
                                    label = if (preferMjpeg) "MJPEG" else "Auto (H.264)",
                                    selected = !preferMjpeg,
                                    accent = NensColors.AccentCyan,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { HapticHelper.tap(view); onToggleCodec() },
                                )
                                NensPillChip(
                                    label = bitratePreset.estimateLabel,
                                    selected = bitratePreset != StreamBitratePreset.BALANCED,
                                    accent = NensColors.AccentAmber,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { HapticHelper.tap(view); onCycleBitratePreset() },
                                )
                                NensPillChip(
                                    label = "Mon ${selectedMonitorIdx + 1}/${monitors.size.coerceAtLeast(1)}",
                                    selected = false,
                                    accent = NensColors.AccentCyan,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { HapticHelper.tap(view); onCycleMonitor() },
                                )
                                NensPillChip(
                                    label = if (directTouch) "Direct" else "Pad",
                                    selected = directTouch,
                                    accent = NensColors.AccentCyan,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { HapticHelper.tap(view); onToggleDirectTouch() },
                                )
                                NensPillChip(
                                    label = "1x Zoom",
                                    selected = false,
                                    accent = NensColors.TextSecondary,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { HapticHelper.tap(view); onResetZoom() },
                                )
                                NensPillChip(
                                    label = "Fullscreen",
                                    selected = false,
                                    accent = NensColors.AccentCyan,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { HapticHelper.tap(view); onToggleFullscreen() },
                                )
                                NensPillChip(
                                    label = "Close",
                                    selected = true,
                                    accent = NensColors.AccentRose,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { HapticHelper.tap(view); onClose() },
                                )
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = if (isFullscreen) 0.dp else 14.dp,
                            vertical = if (isFullscreen) 0.dp else 10.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!isFullscreen) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$pcName · Control",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = NensColors.TextPrimary,
                                )
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NensColors.TextSecondary,
                                    maxLines = 1,
                                )
                            }
                            Surface(
                                color = NensColors.CardSurfaceHi,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.padding(end = 6.dp),
                            ) {
                                Text(
                                    text = hudText,
                                    style = TabularStyle,
                                    color = if (liveScreenOn) NensColors.AccentEmerald else NensColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                )
                            }
                            NensPillChip(
                                label = "Close",
                                selected = false,
                                accent = NensColors.TextSecondary,
                                onClick = onClose,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            NensPillChip(
                                label = if (liveScreenOn) "Screen: ON" else "Screen: OFF",
                                selected = liveScreenOn,
                                accent = NensColors.AccentEmerald,
                                onClick = { HapticHelper.tap(view); onToggleLiveScreen() },
                            )
                            NensPillChip(
                                label = if (sharpQuality) "Sharp" else "Smooth",
                                selected = true,
                                accent = if (sharpQuality) NensColors.AccentCyan else NensColors.AccentEmerald,
                                onClick = { HapticHelper.tap(view); onToggleQuality() },
                            )
                            NensPillChip(
                                label = if (preferMjpeg) "MJPEG" else "Auto (H.264)",
                                selected = !preferMjpeg,
                                accent = NensColors.AccentCyan,
                                onClick = { HapticHelper.tap(view); onToggleCodec() },
                            )
                            NensPillChip(
                                label = bitratePreset.estimateLabel,
                                selected = bitratePreset != StreamBitratePreset.BALANCED,
                                accent = NensColors.AccentAmber,
                                onClick = { HapticHelper.tap(view); onCycleBitratePreset() },
                            )
                            NensPillChip(
                                label = monLabel,
                                selected = false,
                                accent = NensColors.AccentCyan,
                                onClick = { HapticHelper.tap(view); onCycleMonitor() },
                            )
                            NensPillChip(
                                label = if (directTouch) "Direct Touch" else "Trackpad",
                                selected = directTouch,
                                accent = NensColors.AccentCyan,
                                onClick = { HapticHelper.tap(view); onToggleDirectTouch() },
                            )
                            NensPillChip(
                                label = "Full",
                                selected = false,
                                accent = NensColors.AccentCyan,
                                onClick = { HapticHelper.tap(view); onToggleFullscreen() },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        TrackpadSurfaceHost(
                            liveScreenOn = liveScreenOn,
                            kbBarExpanded = kbBarExpanded,
                            requestImeOnExpand = requestImeOnExpand,
                            onConsumeImeRequest = onConsumeImeRequest,
                            onToggleKeyboardBar = onToggleKeyboardBar,
                            onSendKey = onSendKey,
                            onSendText = onSendText,
                            onSendCombo = onSendCombo,
                            surfaceFactory = surfaceFactory,
                            onSurfaceBound = onSurfaceBound,
                        )
                    }

                    if (!isFullscreen) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val leftInt = remember { MutableInteractionSource() }
                            val rightInt = remember { MutableInteractionSource() }
                            val prevSlideInt = remember { MutableInteractionSource() }
                            val nextSlideInt = remember { MutableInteractionSource() }
                            val zoomInt = remember { MutableInteractionSource() }

                            OutlinedButton(
                                onClick = { HapticHelper.tap(view); onClickLeft() },
                                interactionSource = leftInt,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = NensColors.CardSurfaceHi,
                                    contentColor = NensColors.TextPrimary,
                                ),
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                modifier = Modifier
                                    .weight(0.9f)
                                    .height(44.dp)
                                    .nensTactilePress(leftInt, pressedScale = 0.93f),
                            ) { Text("Left", maxLines = 1) }

                            OutlinedButton(
                                onClick = { HapticHelper.tap(view); onClickRight() },
                                interactionSource = rightInt,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = NensColors.CardSurfaceHi,
                                    contentColor = NensColors.TextPrimary,
                                ),
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                modifier = Modifier
                                    .weight(0.9f)
                                    .height(44.dp)
                                    .nensTactilePress(rightInt, pressedScale = 0.93f),
                            ) { Text("Right", maxLines = 1) }

                            OutlinedButton(
                                onClick = { HapticHelper.tap(view); onSendKey("left") },
                                interactionSource = prevSlideInt,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = NensColors.CardSurfaceHi,
                                    contentColor = NensColors.AccentCyan,
                                ),
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .nensTactilePress(prevSlideInt, pressedScale = 0.93f),
                            ) { Text("◀ Slide", maxLines = 1) }

                            Button(
                                onClick = { HapticHelper.tap(view); onSendKey("right") },
                                interactionSource = nextSlideInt,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NensColors.AccentCyan,
                                    contentColor = Color.Black,
                                ),
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .nensTactilePress(nextSlideInt, pressedScale = 0.93f),
                            ) { Text("Slide ▶", fontWeight = FontWeight.Bold, maxLines = 1) }

                            OutlinedButton(
                                onClick = { HapticHelper.tap(view); onResetZoom() },
                                interactionSource = zoomInt,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = NensColors.CardSurfaceHi,
                                    contentColor = NensColors.TextPrimary,
                                ),
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                modifier = Modifier
                                    .width(46.dp)
                                    .height(44.dp)
                                    .nensTactilePress(zoomInt, pressedScale = 0.93f),
                            ) { Text("1x", maxLines = 1) }
                        }
                    }
                }
            }

            if (isFullscreen) {
                NensPillChip(
                    label = "Exit Fullscreen",
                    selected = true,
                    accent = NensColors.AccentCyan,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(14.dp),
                    onClick = {
                        HapticHelper.tap(view)
                        onToggleFullscreen()
                    },
                )
            }
        }
    }
}

@Composable
private fun TrackpadSurfaceHost(
    liveScreenOn: Boolean,
    kbBarExpanded: Boolean,
    requestImeOnExpand: Boolean,
    onConsumeImeRequest: () -> Unit,
    onToggleKeyboardBar: (openIme: Boolean) -> Unit,
    onSendKey: (String) -> Unit,
    onSendText: (String) -> Unit,
    onSendCombo: (String) -> Unit,
    surfaceFactory: () -> FrameLayout,
    onSurfaceBound: () -> Unit,
) {
    val view = LocalView.current
    var textBuf by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val imeCtrl = LocalSoftwareKeyboardController.current

    LaunchedEffect(kbBarExpanded, requestImeOnExpand) {
        if (kbBarExpanded && requestImeOnExpand) {
            runCatching { focusRequester.requestFocus() }
            imeCtrl?.show()
            onConsumeImeRequest()
        } else if (!kbBarExpanded) {
            imeCtrl?.hide()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { surfaceFactory() },
            update = {
                onSurfaceBound()
                it.isSelected = liveScreenOn
            },
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .imePadding()
                .padding(8.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val kbBtnInt = remember { MutableInteractionSource() }
            Surface(
                color = NensColors.CardElevated.copy(alpha = 0.94f),
                shape = CircleShape,
                border = BorderStroke(0.5.dp, NensColors.HairlineStrong),
                onClick = {
                    HapticHelper.tap(view)
                    onToggleKeyboardBar(false)
                },
                interactionSource = kbBtnInt,
                modifier = Modifier
                    .size(46.dp)
                    .nensTactilePress(kbBtnInt, pressedScale = 0.90f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (kbBarExpanded) Icons.Rounded.Close else Icons.Rounded.Keyboard,
                        contentDescription = "Toggle Keyboard Bar",
                        tint = NensColors.AccentCyan,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = kbBarExpanded,
                enter = MotionSpecs.collapseEnter(),
                exit = MotionSpecs.collapseExit(),
            ) {
                NensCard(
                    containerColor = NensColors.CardSurface.copy(alpha = 0.94f),
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedTextField(
                                value = textBuf,
                                onValueChange = { next ->
                                    if (next.length > textBuf.length && next.startsWith(textBuf)) {
                                        val delta = next.substring(textBuf.length)
                                        if (delta.isNotEmpty()) onSendText(delta)
                                    } else if (next.length < textBuf.length) {
                                        repeat(textBuf.length - next.length) { onSendKey("backspace") }
                                    } else if (next.isNotEmpty()) {
                                        onSendText(next)
                                    }
                                    textBuf = next
                                },
                                placeholder = { Text("Type to PC...", color = NensColors.TextMuted) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        onSendKey("enter")
                                        textBuf = ""
                                    }
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = NensColors.AccentCyan,
                                    unfocusedBorderColor = NensColors.HairlineStrong,
                                    focusedTextColor = NensColors.TextPrimary,
                                    unfocusedTextColor = NensColors.TextPrimary,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(focusRequester),
                            )
                            IconButton(onClick = { onSendKey("backspace") }) {
                                Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Backspace", tint = NensColors.TextPrimary)
                            }
                            IconButton(onClick = { onSendKey("enter"); textBuf = "" }) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardReturn, contentDescription = "Enter", tint = NensColors.AccentCyan)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val chips = listOf(
                                "Esc" to { onSendKey("esc") },
                                "Tab" to { onSendKey("tab") },
                                "Win" to { onSendKey("win") },
                                "Alt+Tab" to { onSendCombo("alt+tab") },
                                "Ctrl+C" to { onSendCombo("ctrl+c") },
                                "Ctrl+V" to { onSendCombo("ctrl+v") },
                                "Ctrl+Z" to { onSendCombo("ctrl+z") },
                                "Ctrl+A" to { onSendCombo("ctrl+a") },
                                "←" to { onSendKey("left") },
                                "↑" to { onSendKey("up") },
                                "↓" to { onSendKey("down") },
                                "→" to { onSendKey("right") },
                            )
                            chips.forEach { (label, act) ->
                                NensPillChip(
                                    label = label,
                                    selected = false,
                                    accent = NensColors.AccentCyan,
                                    onClick = {
                                        HapticHelper.tap(view)
                                        act()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
