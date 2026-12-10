package com.mynotch.companion.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import com.mynotch.companion.ui.components.NensCapsuleSlider
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.TabularStyle
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@SuppressLint("ClickableViewAccessibility")
@Composable
fun TrackpadScreen(
    state: NensUiState,
    isActiveTab: Boolean,
    tpExec: ExecutorService,
    ensureSocket: () -> HybridClient.TrackpadSocketClient?,
    onRefreshMonitors: () -> Unit,
    onToggleSharp: (Boolean) -> Unit,
    onToggleDirectTouch: (Boolean) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onOpenFullscreen: (startScreen: Boolean, monitorIdx: Int) -> Unit,
) {
    val ctx = LocalContext.current
    val activity = ctx as? AppCompatActivity
    val handler = remember { Handler(Looper.getMainLooper()) }

    var screenOn by remember { mutableStateOf(false) }
    var monitorIdx by remember { mutableIntStateOf(0) }
    var directTouch by remember(state.settings.directTouch) { mutableStateOf(state.settings.directTouch) }
    var sharpQuality by remember(state.settings.streamSharp) { mutableStateOf(state.settings.streamSharp) }
    var sensFloat by remember(state.settings.trackpadSensitivity) { mutableFloatStateOf(state.settings.trackpadSensitivity) }
    var kbController by remember { mutableStateOf<NetworkHelper.RemoteKeyboardController?>(null) }

    val streamStop = remember { AtomicBoolean(true) }
    val streamGen = remember { AtomicLong(0L) }
    val streamSockRef = remember { AtomicReference<Socket?>(null) }
    val screenImgRef = remember { mutableStateOf<ImageView?>(null) }
    val hintTvRef = remember { mutableStateOf<TextView?>(null) }

    fun stopStream() {
        streamGen.incrementAndGet()
        streamStop.set(true)
        runCatching { streamSockRef.getAndSet(null)?.close() }
    }

    fun startStream() {
        val cfg = state.pairedPc ?: return
        stopStream()
        val myGen = streamGen.incrementAndGet()
        streamStop.set(false)
        hintTvRef.value?.let {
            it.text = "Connecting live PC screen..."
            it.visibility = View.VISIBLE
        }
        screenImgRef.value?.visibility = View.VISIBLE

        val q = if (sharpQuality) 82 else 45
        val fps = if (sharpQuality) 15 else 22
        val widthPx = if (sharpQuality) 1440 else 854

        thread(start = true, isDaemon = true, name = "NensComposeInlineStream") {
            HybridClient.streamMjpegScreen(
                cfg = cfg,
                monitorIndex = monitorIdx,
                quality = q,
                fps = fps,
                stopFlag = streamStop,
                activeSocketRef = streamSockRef,
                widthPx = widthPx,
                onFrame = { bmp: Bitmap ->
                    handler.post {
                        if (streamGen.get() == myGen && !streamStop.get()) {
                            screenImgRef.value?.setImageBitmap(bmp)
                            hintTvRef.value?.visibility = View.GONE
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
            )
        }
    }

    DisposableEffect(isActiveTab, screenOn, monitorIdx, sharpQuality) {
        if (!isActiveTab && screenOn) {
            screenOn = false
            stopStream()
        } else if (isActiveTab && screenOn) {
            startStream()
        }
        onDispose {
            stopStream()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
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
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                )
                Text(
                    text = "Double-tap hold drag · 2-finger scroll & right-click",
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = {
                    val wasOn = screenOn
                    if (wasOn) {
                        screenOn = false
                        stopStream()
                    }
                    onOpenFullscreen(wasOn, monitorIdx)
                },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NensColors.AccentCyan.copy(alpha = 0.16f),
                    contentColor = NensColors.AccentCyan,
                ),
            ) {
                Icon(Icons.Rounded.Fullscreen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.trackpad_fullscreen),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Control pills row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NensPillChip(
                label = if (screenOn) "Screen: ON" else "Screen: OFF",
                selected = screenOn,
                accent = NensColors.AccentEmerald,
                onClick = {
                    if (screenOn) {
                        screenOn = false
                        stopStream()
                        screenImgRef.value?.setImageBitmap(null)
                        screenImgRef.value?.visibility = View.GONE
                        hintTvRef.value?.let {
                            it.text = "1-Finger Move / Tap\nDouble-Tap & Hold Drag · 2-Finger Scroll"
                            it.visibility = View.VISIBLE
                        }
                    } else {
                        screenOn = true
                        startStream()
                    }
                },
            )
            NensPillChip(
                label = if (sharpQuality) "Sharp" else "Smooth",
                selected = sharpQuality,
                accent = NensColors.AccentCyan,
                onClick = {
                    sharpQuality = !sharpQuality
                    onToggleSharp(sharpQuality)
                    if (screenOn) startStream()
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
            NensPillChip(
                label = if (monCount > 1) "Mon ${monitorIdx + 1}/$monCount" else "Disp 1",
                selected = monCount > 1,
                onClick = {
                    if (monCount <= 1) {
                        onRefreshMonitors()
                    } else {
                        monitorIdx = (monitorIdx + 1) % monCount
                        if (screenOn) startStream()
                    }
                },
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = NensColors.CardSurfaceHi,
                border = BorderStroke(0.75.dp, NensColors.HairlineRim),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable {
                        kbController?.let { c -> c.setImeOpen(!c.isImeOpen()) }
                    },
            ) {
                Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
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
            modifier = Modifier
                .fillMaxWidth()
                .height(272.dp),
            shape = RoundedCornerShape(24.dp),
            color = NensColors.CardSurface,
            border = BorderStroke(0.75.dp, NensColors.HairlineRim),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewCtx ->
                    val dp = viewCtx.resources.displayMetrics.density
                    val surface = FrameLayout(viewCtx)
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
                    surface.addView(img, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                    surface.addView(hint, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                    surface.addView(halo, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

                    screenImgRef.value = img
                    hintTvRef.value = hint

                    var downX = 0f
                    var downY = 0f
                    var lastX = 0f
                    var lastY = 0f
                    var lastMidY = 0f
                    var downTime = 0L
                    var maxPtrs = 0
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
                            tpExec.execute { ensureSocket()?.sendMove(dx, dy) }
                        }
                        if (sc != 0) {
                            tpExec.execute { ensureSocket()?.sendScroll(sc) }
                        }
                    }

                    fun scheduleFlush() {
                        if (!flushScheduled) {
                            flushScheduled = true
                            handler.postDelayed(flushRunnable, 12L)
                        }
                    }

                    fun mapNorm(vx: Float, vy: Float): Pair<Float, Float>? {
                        val d = img.drawable ?: return null
                        val dw = d.intrinsicWidth.toFloat()
                        val dh = d.intrinsicHeight.toFloat()
                        val vw = img.width.toFloat()
                        val vh = img.height.toFloat()
                        if (dw <= 0f || dh <= 0f || vw <= 0f || vh <= 0f) return null
                        val sc = minOf(vw / dw, vh / dh)
                        val left = (vw - dw * sc) * 0.5f
                        val top = (vh - dh * sc) * 0.5f
                        val nx = ((vx - left) / (dw * sc)).coerceIn(0f, 1f)
                        val ny = ((vy - top) / (dh * sc)).coerceIn(0f, 1f)
                        return nx to ny
                    }

                    surface.setOnTouchListener { v, ev ->
                        val activeDirect = directTouch && screenOn && img.drawable != null
                        if (activeDirect && ev.pointerCount == 1) {
                            when (ev.actionMasked) {
                                MotionEvent.ACTION_DOWN -> {
                                    v.parent?.requestDisallowInterceptTouchEvent(true)
                                    val (nx, ny) = mapNorm(ev.x, ev.y) ?: return@setOnTouchListener true
                                    HapticHelper.tap(v)
                                    val mon = monitorIdx
                                    tpExec.execute { ensureSocket()?.sendAbsTouch("abs_down", nx, ny, mon) }
                                }
                                MotionEvent.ACTION_MOVE -> {
                                    val (nx, ny) = mapNorm(ev.x, ev.y) ?: return@setOnTouchListener true
                                    val mon = monitorIdx
                                    tpExec.execute { ensureSocket()?.sendAbsTouch("abs_move", nx, ny, mon) }
                                }
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                    v.parent?.requestDisallowInterceptTouchEvent(false)
                                    val (nx, ny) = mapNorm(ev.x, ev.y) ?: (0.5f to 0.5f)
                                    val mon = monitorIdx
                                    tpExec.execute { ensureSocket()?.sendAbsTouch("abs_up", nx, ny, mon) }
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
                                moved = false
                                val now = downTime
                                if (now - lastTapUpMs < 280L && hypot(ev.x - lastTapUpX, ev.y - lastTapUpY) < 55f * dp) {
                                    dragHold = true
                                    HapticHelper.dragLockEngage(v)
                                    halo.setHalo(true, ev.x, ev.y)
                                    tpExec.execute { ensureSocket()?.sendMouseDown("left") }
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
                                    tpExec.execute { ensureSocket()?.sendMouseUp("left") }
                                }
                                if (ev.pointerCount >= 2) {
                                    lastMidY = (ev.getY(0) + ev.getY(1)) * 0.5f
                                }
                            }
                            MotionEvent.ACTION_MOVE -> {
                                maxPtrs = maxOf(maxPtrs, ev.pointerCount)
                                if (dragHold && ev.pointerCount == 1) {
                                    halo.setHalo(true, ev.x, ev.y)
                                }
                                if (ev.pointerCount >= 2) {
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
                                if (!moved && maxPtrs >= 2 && ev.pointerCount == 2 && elapsed < 360L) {
                                    moved = true
                                    HapticHelper.tap(v)
                                    tpExec.execute { ensureSocket()?.sendClick("right") }
                                }
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                v.parent?.requestDisallowInterceptTouchEvent(false)
                                val elapsed = SystemClock.uptimeMillis() - downTime
                                if (dragHold) {
                                    dragHold = false
                                    halo.setHalo(false, 0f, 0f)
                                    tpExec.execute { ensureSocket()?.sendMouseUp("left") }
                                } else if (ev.actionMasked == MotionEvent.ACTION_UP && !moved && elapsed < 280L) {
                                    val btn = if (maxPtrs >= 2) "right" else "left"
                                    HapticHelper.tap(v)
                                    tpExec.execute { ensureSocket()?.sendClick(btn) }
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

        // Sensitivity Card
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
                Text(
                    text = String.format(java.util.Locale.US, "%.2fx", sensFloat),
                    style = TabularStyle,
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
