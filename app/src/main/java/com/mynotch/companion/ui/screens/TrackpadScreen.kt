package com.mynotch.companion.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.mynotch.companion.DragHaloOverlayView
import com.mynotch.companion.HapticHelper
import com.mynotch.companion.HybridClient
import com.mynotch.companion.NetworkHelper
import com.mynotch.companion.Prefs
import com.mynotch.companion.R
import com.mynotch.companion.StreamBandwidthMeter
import com.mynotch.companion.StreamBitratePreset
import com.mynotch.companion.ui.components.NensCapsuleSlider
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.components.OdometerText
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.TabularStyle
import com.mynotch.companion.ui.theme.nensTactilePress
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("ClickableViewAccessibility")
@Composable
fun TrackpadScreen(
    state: NensUiState,
    isActiveTab: Boolean,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    tpExec: ExecutorService,
    ensureSocket: () -> HybridClient.TrackpadSocketClient?,
    onRefreshMonitors: () -> Unit,
    onToggleSharp: (Boolean) -> Unit,
    onTogglePreferMjpeg: (Boolean) -> Unit,
    onSelectBitratePreset: (StreamBitratePreset) -> Unit = {},
    onToggleDirectTouch: (Boolean) -> Unit,
    onSensitivityChange: (Float) -> Unit,
) {
    val ctx = LocalContext.current
    val activity = ctx as? AppCompatActivity
    val handler = remember { Handler(Looper.getMainLooper()) }

    var screenOn by remember { mutableStateOf(false) }
    var monitorIdx by remember { mutableIntStateOf(0) }
    var directTouch by remember(state.settings.directTouch) { mutableStateOf(state.settings.directTouch) }
    var sharpQuality by remember(state.settings.streamSharp) { mutableStateOf(state.settings.streamSharp) }
    var preferMjpeg by remember(state.settings.streamPreferMjpeg) { mutableStateOf(state.settings.streamPreferMjpeg) }
    var bitratePreset by remember(state.settings.streamBitratePreset) { mutableStateOf(state.settings.streamBitratePreset) }
    var sensFloat by remember(state.settings.trackpadSensitivity) { mutableFloatStateOf(state.settings.trackpadSensitivity) }
    var kbController by remember { mutableStateOf<NetworkHelper.RemoteKeyboardController?>(null) }
    var showStreamSheet by remember { mutableStateOf(false) }

    var usingH264 by remember { mutableStateOf(!preferMjpeg) }
    var hudRouteTag by remember { mutableStateOf(HybridClient.shortRouteTag(HybridClient.lastConnectedRoute)) }
    var hudCodecLabel by remember { mutableStateOf(if (preferMjpeg) "MJPEG" else "H.264") }
    var hudFps by remember { mutableIntStateOf(if (sharpQuality) 30 else 60) }
    var hudRateBps by remember { mutableDoubleStateOf(0.0) }
    var hudTotalBytes by remember { mutableLongStateOf(0L) }
    var videoW by remember { mutableIntStateOf(0) }
    var videoH by remember { mutableIntStateOf(0) }

    val streamStop = remember { AtomicBoolean(true) }
    val streamGen = remember { AtomicLong(0L) }
    val streamSockRef = remember { AtomicReference<Socket?>(null) }
    val videoSurfaceRef = remember { AtomicReference<Surface?>(null) }
    val screenTexRef = remember { mutableStateOf<TextureView?>(null) }
    val screenImgRef = remember { mutableStateOf<ImageView?>(null) }
    val hintTvRef = remember { mutableStateOf<TextView?>(null) }

    fun updateTextureTransform() {
        val tex = screenTexRef.value ?: return
        val vw = tex.width.toFloat()
        val vh = tex.height.toFloat()
        val bw = videoW.toFloat()
        val bh = videoH.toFloat()
        if (vw <= 1f || vh <= 1f || bw <= 1f || bh <= 1f) return
        val sc = minOf(vw / bw, vh / bh)
        val scaledW = bw * sc
        val scaledH = bh * sc
        val m = Matrix()
        m.postScale(scaledW / vw, scaledH / vh)
        m.postTranslate((vw - scaledW) * 0.5f, (vh - scaledH) * 0.5f)
        tex.setTransform(m)
    }

    fun syncSurfaceViews(active: Boolean, h264: Boolean) {
        screenTexRef.value?.visibility = if (active && h264) View.VISIBLE else View.GONE
        screenImgRef.value?.visibility = if (active && !h264) View.VISIBLE else View.GONE
        if (!active) {
            hintTvRef.value?.let {
                it.text = "1-Finger Move / Tap\nDouble-Tap & Hold Drag · 2-Finger Scroll"
                it.visibility = View.VISIBLE
            }
        }
        if (active && h264) {
            updateTextureTransform()
        }
    }

    fun stopStream() {
        streamGen.incrementAndGet()
        streamStop.set(true)
        HybridClient.stopActiveScreenStream()
        runCatching { streamSockRef.getAndSet(null)?.close() }
        hudRateBps = 0.0
        hudTotalBytes = 0L
    }

    fun startStream() {
        val cfg = state.pairedPc ?: return
        stopStream()
        val myGen = streamGen.incrementAndGet()
        streamStop.set(false)
        usingH264 = !preferMjpeg
        hudCodecLabel = if (preferMjpeg) "MJPEG" else "H.264"
        hudRateBps = 0.0
        hudTotalBytes = 0L
        syncSurfaceViews(active = true, h264 = usingH264)
        hintTvRef.value?.let {
            it.text = "Connecting live PC screen..."
            it.visibility = View.VISIBLE
        }

        val sharp = sharpQuality
        val mjpegOnly = preferMjpeg
        val mon = monitorIdx
        val preset = bitratePreset
        thread(start = true, isDaemon = true, name = "NensComposeInlineStream") {
            HybridClient.streamScreenSmart(
                cfg = cfg,
                monitorIndex = mon,
                sharpQuality = sharp,
                preferMjpeg = mjpegOnly,
                stopFlag = streamStop,
                activeSocketRef = streamSockRef,
                surfaceProvider = { videoSurfaceRef.get() },
                onVideoSize = { vw, vh ->
                    handler.post {
                        if (streamGen.get() == myGen && !streamStop.get()) {
                            videoW = vw
                            videoH = vh
                            usingH264 = true
                            hintTvRef.value?.visibility = View.GONE
                            syncSurfaceViews(active = true, h264 = true)
                        }
                    }
                },
                onCodecMode = { isH264, routeShort, fps ->
                    handler.post {
                        if (streamGen.get() == myGen && !streamStop.get()) {
                            usingH264 = isH264
                            hudRouteTag = routeShort
                            hudCodecLabel = if (isH264) "H.264" else "MJPEG"
                            hudFps = fps
                            syncSurfaceViews(active = true, h264 = isH264)
                        }
                    }
                },
                onMjpegFrame = { bmp: Bitmap ->
                    handler.post {
                        if (streamGen.get() == myGen && !streamStop.get()) {
                            usingH264 = false
                            screenImgRef.value?.setImageBitmap(bmp)
                            hintTvRef.value?.visibility = View.GONE
                            syncSurfaceViews(active = true, h264 = false)
                        }
                    }
                },
                onBandwidth = { bps, total ->
                    handler.post {
                        if (streamGen.get() == myGen && !streamStop.get()) {
                            hudRateBps = bps
                            hudTotalBytes = total
                        }
                    }
                },
                onError = { err ->
                    handler.post {
                        if (streamGen.get() == myGen && !streamStop.get()) {
                            hintTvRef.value?.let {
                                it.text = "Screen stream error:\n$err"
                                it.visibility = View.VISIBLE
                            }
                        }
                    }
                },
                bitratePreset = preset,
            )
        }
    }

    DisposableEffect(isActiveTab, screenOn, monitorIdx, sharpQuality, preferMjpeg, bitratePreset) {
        if (!isActiveTab) {
            if (screenOn) screenOn = false
            stopStream()
            ensureSocket()?.cancelPendingAndClose()
            syncSurfaceViews(active = false, h264 = usingH264)
        } else if (screenOn) {
            startStream()
        } else {
            stopStream()
            syncSurfaceViews(active = false, h264 = usingH264)
        }
        onDispose {
            stopStream()
            ensureSocket()?.cancelPendingAndClose()
        }
    }

    val rootModifier = if (isExpanded) {
        Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
    } else {
        Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp)
    }

    Column(
        modifier = rootModifier,
        verticalArrangement = Arrangement.spacedBy(if (isExpanded) 10.dp else 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
            ) {
                Text(
                    text = stringResource(R.string.trackpad_title),
                    color = NensColors.TextPrimary,
                    fontSize = if (isExpanded) 22.sp else 28.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.7).sp,
                )
                if (screenOn) {
                    val bwSuffix = StreamBandwidthMeter.formatHudSuffix(hudRateBps, hudTotalBytes)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "$hudRouteTag · $hudCodecLabel · ",
                            color = NensColors.AccentEmerald,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                        OdometerText(
                            text = "$hudFps FPS",
                            color = NensColors.AccentEmerald,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = " · $bwSuffix",
                            style = TabularStyle,
                            color = NensColors.AccentCyan,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = "Double-tap hold drag · 2-finger scroll & right-click",
                        color = NensColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val fullInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = onToggleExpanded,
                interactionSource = fullInteraction,
                modifier = Modifier.nensTactilePress(fullInteraction, pressedScale = 0.94f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    0.5.dp,
                    if (isExpanded) NensColors.AccentEmerald.copy(alpha = 0.35f) else NensColors.AccentCyan.copy(alpha = 0.28f),
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isExpanded) NensColors.AccentEmerald.copy(alpha = 0.14f) else NensColors.AccentCyan.copy(alpha = 0.14f),
                    contentColor = if (isExpanded) NensColors.AccentEmerald else NensColors.AccentCyan,
                ),
            ) {
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isExpanded) "Exit" else "Expand",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Clean Decluttered Primary Control Row (fits comfortably without horizontal pill overflow)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NensPillChip(
                label = if (screenOn) "Screen ON" else "Screen OFF",
                selected = screenOn,
                accent = NensColors.AccentEmerald,
                onClick = {
                    if (screenOn) {
                        screenOn = false
                        screenImgRef.value?.setImageBitmap(null)
                    } else {
                        screenOn = true
                    }
                },
            )
            NensPillChip(
                label = if (directTouch) "Direct" else "Pad",
                selected = directTouch,
                accent = NensColors.AccentViolet,
                onClick = {
                    directTouch = !directTouch
                    onToggleDirectTouch(directTouch)
                },
            )
            val monCount = state.monitors.size
            val monSuffix = if (monCount > 1) " · Mon ${monitorIdx + 1}" else ""
            val settingsInt = remember { MutableInteractionSource() }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = NensColors.CardSurfaceHi,
                border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                modifier = Modifier
                    .weight(1f)
                    .nensTactilePress(settingsInt, pressedScale = 0.96f)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(
                        interactionSource = settingsInt,
                        indication = null,
                    ) { showStreamSheet = true },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Stream Settings",
                        tint = NensColors.AccentCyan,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "${bitratePreset.estimateLabel}$monSuffix",
                        color = NensColors.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val kbInteraction = remember { MutableInteractionSource() }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = NensColors.CardSurfaceHi,
                border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                modifier = Modifier
                    .nensTactilePress(kbInteraction, pressedScale = 0.92f)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(
                        interactionSource = kbInteraction,
                        indication = null,
                    ) {
                        kbController?.let { c -> c.setImeOpen(!c.isImeOpen()) }
                    },
            ) {
                Box(modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Keyboard,
                        contentDescription = "Toggle Keyboard",
                        tint = NensColors.TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // Battle-tested touch surface wrapped cleanly in AndroidView
        Surface(
            modifier = if (isExpanded) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            } else {
                Modifier
                    .fillMaxWidth()
                    .height(272.dp)
            },
            shape = RoundedCornerShape(24.dp),
            color = NensColors.CardSurface,
            border = BorderStroke(0.5.dp, NensColors.HairlineRim),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewCtx ->
                    val dp = viewCtx.resources.displayMetrics.density
                    val surface = FrameLayout(viewCtx)
                    val tex = TextureView(viewCtx).apply {
                        isOpaque = false
                        visibility = View.GONE
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                                videoSurfaceRef.getAndSet(Surface(st))?.release()
                                updateTextureTransform()
                            }
                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                                updateTextureTransform()
                            }
                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                videoSurfaceRef.getAndSet(null)?.release()
                                return true
                            }
                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                        }
                        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateTextureTransform() }
                    }
                    val img = ImageView(viewCtx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        visibility = View.GONE
                    }
                    val hint = TextView(viewCtx).apply {
                        text = "1-Finger Move / Tap\nDouble-Tap & Hold Drag · 2-Finger Scroll"
                        textSize = 13f
                        setTextColor(0xFF94A3B8.toInt())
                        gravity = Gravity.CENTER
                        setPadding((16 * dp).toInt(), (16 * dp).toInt(), (16 * dp).toInt(), (16 * dp).toInt())
                    }
                    val halo = DragHaloOverlayView(viewCtx).apply {
                        isClickable = false
                        isFocusable = false
                    }
                    surface.addView(tex, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                    surface.addView(img, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                    surface.addView(hint, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                    surface.addView(halo, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

                    screenTexRef.value = tex
                    screenImgRef.value = img
                    hintTvRef.value = hint

                    var downX = 0f
                    var downY = 0f
                    var lastX = 0f
                    var lastY = 0f
                    var lastMidY = 0f
                    var downTime = 0L
                    var maxPtrs = 0
                    var threeStartX = 0f
                    var threeStartY = 0f
                    var threeTriggered = false
                    var moved = false
                    var dragHold = false
                    var lastTapUpMs = 0L
                    var lastTapUpX = 0f
                    var lastTapUpY = 0f
                    var accDx = 0f
                    var accDy = 0f
                    var accScroll = 0f
                    var flushScheduled = false

                    val flushRunnable = Runnable {
                        flushScheduled = false
                        val dx = accDx.roundToInt()
                        val dy = accDy.roundToInt()
                        val sc = accScroll.roundToInt()
                        accDx -= dx
                        accDy -= dy
                        accScroll -= sc
                        if (dx != 0 || dy != 0) {
                            ensureSocket()?.sendMove(dx, dy)
                        }
                        if (sc != 0) {
                            ensureSocket()?.sendScroll(sc)
                        }
                    }

                    fun scheduleFlush() {
                        if (!flushScheduled) {
                            flushScheduled = true
                            handler.postDelayed(flushRunnable, 12L)
                        }
                    }

                    fun mapNorm(vx: Float, vy: Float): Pair<Float, Float>? {
                        val (dw, dh, vw, vh) = if (usingH264 && videoW > 0 && videoH > 0) {
                            listOf(videoW.toFloat(), videoH.toFloat(), tex.width.toFloat(), tex.height.toFloat())
                        } else {
                            val d = img.drawable ?: return null
                            listOf(d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat(), img.width.toFloat(), img.height.toFloat())
                        }
                        if (dw <= 0f || dh <= 0f || vw <= 0f || vh <= 0f) return null
                        val sc = minOf(vw / dw, vh / dh)
                        val left = (vw - dw * sc) * 0.5f
                        val top = (vh - dh * sc) * 0.5f
                        val nx = ((vx - left) / (dw * sc)).coerceIn(0f, 1f)
                        val ny = ((vy - top) / (dh * sc)).coerceIn(0f, 1f)
                        return nx to ny
                    }

                    surface.setOnTouchListener { v, ev ->
                        val hasVideoFrame = (usingH264 && videoW > 0 && videoH > 0) || img.drawable != null
                        val activeDirect = directTouch && screenOn && hasVideoFrame
                        if (activeDirect && ev.pointerCount == 1) {
                            when (ev.actionMasked) {
                                MotionEvent.ACTION_DOWN -> {
                                    v.parent?.requestDisallowInterceptTouchEvent(true)
                                    val (nx, ny) = mapNorm(ev.x, ev.y) ?: return@setOnTouchListener true
                                    HapticHelper.tap(v)
                                    ensureSocket()?.sendAbsTouch("abs_down", nx, ny, monitorIdx)
                                }
                                MotionEvent.ACTION_MOVE -> {
                                    val (nx, ny) = mapNorm(ev.x, ev.y) ?: return@setOnTouchListener true
                                    ensureSocket()?.sendAbsTouch("abs_move", nx, ny, monitorIdx)
                                }
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                    v.parent?.requestDisallowInterceptTouchEvent(false)
                                    val (nx, ny) = mapNorm(ev.x, ev.y) ?: (0.5f to 0.5f)
                                    ensureSocket()?.sendAbsTouch("abs_up", nx, ny, monitorIdx)
                                }
                            }
                            return@setOnTouchListener true
                        }

                        when (ev.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                                downX = ev.x; downY = ev.y
                                lastX = ev.x; lastY = ev.y
                                downTime = SystemClock.uptimeMillis()
                                maxPtrs = 1
                                threeTriggered = false
                                moved = false
                                val now = downTime
                                if (now - lastTapUpMs < 280L && hypot(ev.x - lastTapUpX, ev.y - lastTapUpY) < 55f * dp) {
                                    dragHold = true
                                    HapticHelper.dragLockEngage(v)
                                    halo.setHalo(true, ev.x, ev.y)
                                    ensureSocket()?.sendMouseDown("left")
                                } else {
                                    dragHold = false
                                    halo.setHalo(false, 0f, 0f)
                                }
                            }
                            MotionEvent.ACTION_POINTER_DOWN -> {
                                maxPtrs = maxOf(maxPtrs, ev.pointerCount)
                                if (dragHold) {
                                    dragHold = false
                                    halo.setHalo(false, 0f, 0f)
                                    ensureSocket()?.sendMouseUp("left")
                                }
                                if (ev.pointerCount >= 2) {
                                    lastMidY = (ev.getY(0) + ev.getY(1)) * 0.5f
                                }
                                if (ev.pointerCount == 3) {
                                    threeStartX = (ev.getX(0) + ev.getX(1) + ev.getX(2)) / 3f
                                    threeStartY = (ev.getY(0) + ev.getY(1) + ev.getY(2)) / 3f
                                    threeTriggered = false
                                }
                            }
                            MotionEvent.ACTION_MOVE -> {
                                maxPtrs = maxOf(maxPtrs, ev.pointerCount)
                                if (dragHold && ev.pointerCount == 1) {
                                    halo.setHalo(true, ev.x, ev.y)
                                }
                                if (ev.pointerCount == 3) {
                                    if (!threeTriggered) {
                                        val cx = (ev.getX(0) + ev.getX(1) + ev.getX(2)) / 3f
                                        val cy = (ev.getY(0) + ev.getY(1) + ev.getY(2)) / 3f
                                        val dx = cx - threeStartX
                                        val dy = cy - threeStartY
                                        val threshold = 44f * dp
                                        if (abs(dy) > threshold && abs(dy) > abs(dx) && dy < 0f) {
                                            threeTriggered = true
                                            moved = true
                                            HapticHelper.tap(v)
                                            ensureSocket()?.sendCombo("win+tab")
                                        } else if (abs(dx) > threshold && abs(dx) > abs(dy)) {
                                            threeTriggered = true
                                            moved = true
                                            HapticHelper.tap(v)
                                            ensureSocket()?.sendCombo(if (dx < 0f) "ctrl+win+right" else "ctrl+win+left")
                                        }
                                    }
                                } else if (ev.pointerCount >= 2) {
                                    val midY = (ev.getY(0) + ev.getY(1)) * 0.5f
                                    val dy = midY - lastMidY
                                    lastMidY = midY
                                    if (abs(dy) > 1.2f) {
                                        moved = true
                                        accScroll += dy * 1.4f
                                        scheduleFlush()
                                    }
                                } else if (maxPtrs == 1) {
                                    val dx = ev.x - lastX
                                    val dy = ev.y - lastY
                                    lastX = ev.x; lastY = ev.y
                                    if (hypot(ev.x - downX, ev.y - downY) > 7f * dp) moved = true
                                    val sens = Prefs.getTrackpadSensitivity(viewCtx)
                                    accDx += dx * sens
                                    accDy += dy * sens
                                    scheduleFlush()
                                }
                            }
                            MotionEvent.ACTION_POINTER_UP -> {
                                val elapsed = SystemClock.uptimeMillis() - downTime
                                if (!moved && maxPtrs == 3 && ev.pointerCount == 3 && !threeTriggered && elapsed < 360L) {
                                    moved = true
                                    HapticHelper.tap(v)
                                    ensureSocket()?.sendClick("middle")
                                } else if (!moved && maxPtrs == 2 && ev.pointerCount == 2 && elapsed < 360L) {
                                    moved = true
                                    HapticHelper.tap(v)
                                    ensureSocket()?.sendClick("right")
                                }
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                v.parent?.requestDisallowInterceptTouchEvent(false)
                                val elapsed = SystemClock.uptimeMillis() - downTime
                                if (dragHold) {
                                    dragHold = false
                                    halo.setHalo(false, 0f, 0f)
                                    ensureSocket()?.sendMouseUp("left")
                                } else if (ev.actionMasked == MotionEvent.ACTION_UP && !moved && elapsed < 280L) {
                                    val btn = when {
                                        maxPtrs == 3 -> "middle"
                                        maxPtrs >= 2 -> "right"
                                        else -> "left"
                                    }
                                    HapticHelper.tap(v)
                                    ensureSocket()?.sendClick(btn)
                                    if (btn == "left") {
                                        lastTapUpMs = SystemClock.uptimeMillis()
                                        lastTapUpX = ev.x
                                        lastTapUpY = ev.y
                                    }
                                }
                            }
                        }
                        true
                    }
                    surface
                },
            )
        }

        // Collapsible Keyboard & 12-chip Shortcut Bar attached via NetworkHelper
        if (activity != null) {
            AndroidView(
                modifier = Modifier.fillMaxWidth(),
                factory = { viewCtx ->
                    LinearLayout(viewCtx).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundColor(AndroidColor.TRANSPARENT)
                        val ctrl = NetworkHelper.attachRemoteKeyboardAndShortcutBarCtrl(
                            activity = activity,
                            parent = this,
                            toggleButton = null,
                            onText = { txt -> tpExec.execute { ensureSocket()?.sendText(txt) } },
                            onKey = { key -> tpExec.execute { ensureSocket()?.sendKey(key) } },
                            onCombo = { combo -> tpExec.execute { ensureSocket()?.sendCombo(combo) } },
                        )
                        kbController = ctrl
                    }
                },
            )
        }

        // Sensitivity Card (hidden when expanded so touch/screen takes full height)
        if (!isExpanded) {
            NensCard {
                val pct = (((sensFloat - 0.6f) / 2.6f) * 100f).roundToInt().coerceIn(0, 100)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.TouchApp,
                            contentDescription = null,
                            tint = NensColors.AccentCyan,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Pointer Sensitivity",
                            color = NensColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    OdometerText(
                        text = String.format(java.util.Locale.US, "%.2fx", sensFloat),
                        color = NensColors.AccentCyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(6.dp))
                NensCapsuleSlider(
                    value = pct,
                    onValueChangeLive = { p -> sensFloat = 0.6f + (p / 100f) * 2.6f },
                    onValueCommit = { p ->
                        val finalSens = (0.6f + (p / 100f) * 2.6f).coerceIn(0.6f, 3.2f)
                        sensFloat = finalSens
                        onSensitivityChange(finalSens)
                    },
                )
            }
        }
    }

    if (showStreamSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showStreamSheet = false },
            sheetState = sheetState,
            containerColor = NensColors.CardElevated,
            contentColor = NensColors.TextPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Stream & Trackpad Settings",
                    color = NensColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )

                Text(
                    text = "Bitrate & Bandwidth Target",
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StreamBitratePreset.entries.forEach { preset ->
                        val selected = bitratePreset == preset
                        val pInt = remember(preset) { MutableInteractionSource() }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .nensTactilePress(pInt, pressedScale = 0.98f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(interactionSource = pInt, indication = null) {
                                    bitratePreset = preset
                                    onSelectBitratePreset(preset)
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) NensColors.AccentAmber.copy(alpha = 0.15f) else NensColors.CardSurfaceHi,
                            border = BorderStroke(
                                0.5.dp,
                                if (selected) NensColors.AccentAmber.copy(alpha = 0.45f) else NensColors.HairlineRim,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = preset.estimateLabel,
                                    color = if (selected) NensColors.TextPrimary else NensColors.TextSecondary,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                )
                                Text(
                                    text = "${preset.maxWidth}p · ${preset.maxFps} FPS",
                                    style = TabularStyle,
                                    color = if (selected) NensColors.AccentAmber else NensColors.TextMuted,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Codec, Clarity & Display",
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NensPillChip(
                        label = if (sharpQuality) "Sharp" else "Smooth",
                        selected = sharpQuality,
                        accent = NensColors.AccentCyan,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            sharpQuality = !sharpQuality
                            onToggleSharp(sharpQuality)
                        },
                    )
                    NensPillChip(
                        label = if (preferMjpeg) "MJPEG" else "Auto H.264",
                        selected = !preferMjpeg,
                        accent = NensColors.AccentCyan,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            preferMjpeg = !preferMjpeg
                            onTogglePreferMjpeg(preferMjpeg)
                        },
                    )
                    val monCount = state.monitors.size
                    NensPillChip(
                        label = if (monCount > 1) "Mon ${monitorIdx + 1}/$monCount" else "Disp 1",
                        selected = monCount > 1,
                        accent = NensColors.AccentEmerald,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (monCount <= 1) {
                                onRefreshMonitors()
                            } else {
                                monitorIdx = (monitorIdx + 1) % monCount
                            }
                        },
                    )
                }

                val pct = (((sensFloat - 0.6f) / 2.6f) * 100f).roundToInt().coerceIn(0, 100)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Pointer Sensitivity",
                        color = NensColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OdometerText(
                        text = String.format(java.util.Locale.US, "%.2fx", sensFloat),
                        color = NensColors.AccentCyan,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                NensCapsuleSlider(
                    value = pct,
                    onValueChangeLive = { p -> sensFloat = 0.6f + (p / 100f) * 2.6f },
                    onValueCommit = { p ->
                        val finalSens = (0.6f + (p / 100f) * 2.6f).coerceIn(0.6f, 3.2f)
                        sensFloat = finalSens
                        onSensitivityChange(finalSens)
                    },
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
