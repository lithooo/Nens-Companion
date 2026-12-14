package com.mynotch.companion

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.os.Bundle
import android.os.SystemClock
import android.util.Size
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.theme.NensColors
import androidx.compose.ui.res.stringResource
import com.mynotch.companion.R
import com.mynotch.companion.ui.theme.NensTheme
import com.mynotch.companion.ui.theme.TabularStyle
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class WirelessWebcamActivity : AppCompatActivity() {
    private var previewView: PreviewView? = null

    private val camExec = Executors.newSingleThreadExecutor()
    private val netExec = Executors.newSingleThreadExecutor()
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var highRes by mutableStateOf(false) // false = 480p low-latency, true = 720p crisp
    private var target60Fps by mutableStateOf(false)
    private var hasFlash by mutableStateOf(false)
    private var torchEnabled by mutableStateOf(false)
    private var boundCamera: Camera? = null
    private var isPausedUi by mutableStateOf(false)
    private var statusText by mutableStateOf("Starting stream in PC Mirror tab...")
    private val paused = AtomicBoolean(false)
    private val inFlight = AtomicBoolean(false)
    private var lastFramePushMs = 0L
    private val fpsCounter = AtomicInteger(0)
    private var fpsWindowStartMs = 0L

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else {
            Toast.makeText(this, "Camera permission required", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
        )
        super.onCreate(savedInstanceState)
        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            Toast.makeText(this, "Pair your PC first", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setContent {
            NensTheme {
                WirelessWebcamScreen(
                    pcName = cfg.pcName,
                    statusText = statusText,
                    highRes = highRes,
                    target60Fps = target60Fps,
                    hasFlash = hasFlash,
                    torchEnabled = torchEnabled,
                    isPaused = isPausedUi,
                    onBindPreview = { pv ->
                        previewView = pv
                        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            startCamera()
                        }
                    },
                    onFlipCamera = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                        torchEnabled = false
                        startCamera()
                    },
                    onToggleResolution = {
                        highRes = !highRes
                        startCamera()
                    },
                    onToggleFps = {
                        target60Fps = !target60Fps
                    },
                    onToggleTorch = {
                        val cam = boundCamera
                        if (cam != null && cam.cameraInfo.hasFlashUnit()) {
                            val next = !torchEnabled
                            torchEnabled = next
                            cam.cameraControl.enableTorch(next)
                        }
                    },
                    onTogglePause = {
                        val next = !paused.get()
                        paused.set(next)
                        isPausedUi = next
                        statusText = if (next) "Paused" else "Streaming to PC Mirror tab..."
                    },
                    onStopAndFinish = { finish() },
                )
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val pv = previewView ?: return
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val targetSize = if (highRes) Size(1280, 720) else Size(640, 480)
            val resSel = ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(targetSize, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                .build()

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = pv.surfaceProvider
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setResolutionSelector(resSel)
                .build()

            analysis.setAnalyzer(camExec) { proxy ->
                handleFrame(proxy)
            }

            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            runCatching {
                provider.unbindAll()
                val cam = provider.bindToLifecycle(this, selector, preview, analysis)
                boundCamera = cam
                hasFlash = cam.cameraInfo.hasFlashUnit()
                if (!hasFlash) torchEnabled = false else if (torchEnabled) cam.cameraControl.enableTorch(true)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun handleFrame(proxy: ImageProxy) {
        try {
            if (paused.get() || !inFlight.compareAndSet(false, true)) return
            val now = SystemClock.elapsedRealtime()
            val minIntervalMs = if (target60Fps) 16L else 33L
            if (now - lastFramePushMs < minIntervalMs) {
                inFlight.set(false)
                return
            }
            lastFramePushMs = now

            val cfg = Prefs.getPairedPc(this) ?: run {
                inFlight.set(false)
                return
            }
            val rawBmp = proxy.toBitmap()
            val rot = proxy.imageInfo.rotationDegrees
            val finalBmp = if (rot != 0 || lensFacing == CameraSelector.LENS_FACING_FRONT) {
                val m = Matrix()
                if (rot != 0) m.postRotate(rot.toFloat())
                if (lensFacing == CameraSelector.LENS_FACING_FRONT) m.postScale(-1f, 1f)
                Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, m, true).also {
                    if (it !== rawBmp) rawBmp.recycle()
                }
            } else rawBmp

            val baos = ByteArrayOutputStream(32_768)
            finalBmp.compress(Bitmap.CompressFormat.JPEG, if (highRes) 76 else 68, baos)
            val outW = finalBmp.width
            val outH = finalBmp.height
            finalBmp.recycle()
            val jpeg = baos.toByteArray()

            netExec.execute {
                try {
                    HybridClient.sendWebcamFrame(cfg, jpeg)
                    val cnt = fpsCounter.incrementAndGet()
                    val t = SystemClock.elapsedRealtime()
                    if (fpsWindowStartMs == 0L) fpsWindowStartMs = t
                    if (t - fpsWindowStartMs >= 1_000L) {
                        val fps = (cnt * 1000L / (t - fpsWindowStartMs).coerceAtLeast(1L)).toInt()
                        fpsCounter.set(0)
                        fpsWindowStartMs = t
                        runOnUiThread {
                            if (!paused.get()) {
                                statusText = "LIVE · ${fps} fps · ${outW}x${outH}"
                            }
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    inFlight.set(false)
                }
            }
        } catch (_: Throwable) {
            inFlight.set(false)
        } finally {
            proxy.close()
        }
    }

    override fun onDestroy() {
        paused.set(true)
        camExec.shutdownNow()
        netExec.shutdownNow()
        super.onDestroy()
    }
}

@Composable
private fun WirelessWebcamScreen(
    pcName: String,
    statusText: String,
    highRes: Boolean,
    target60Fps: Boolean,
    hasFlash: Boolean,
    torchEnabled: Boolean,
    isPaused: Boolean,
    onBindPreview: (PreviewView) -> Unit,
    onFlipCamera: () -> Unit,
    onToggleResolution: () -> Unit,
    onToggleFps: () -> Unit,
    onToggleTorch: () -> Unit,
    onTogglePause: () -> Unit,
    onStopAndFinish: () -> Unit,
) {
    val view = LocalView.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack),
    ) {
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).also { pv -> onBindPreview(pv) }
            },
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            NensCard(
                containerColor = NensColors.CardSurface.copy(alpha = 0.88f),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isPaused) NensColors.AccentAmber.copy(alpha = 0.16f)
                                    else NensColors.AccentEmerald.copy(alpha = 0.16f)
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = if (isPaused) NensColors.AccentAmber else NensColors.AccentEmerald,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column {
                            Text(
                                text = "${stringResource(R.string.activity_webcam)} → $pcName",
                                style = MaterialTheme.typography.titleMedium,
                                color = NensColors.TextPrimary,
                            )
                            Text(
                                text = statusText,
                                style = TabularStyle.copy(
                                    fontSize = MaterialTheme.typography.bodySmall.fontSize,
                                    color = if (isPaused) NensColors.AccentAmber else NensColors.AccentEmerald,
                                ),
                            )
                        }
                    }
                    NensPillChip(
                        label = "Stop",
                        selected = true,
                        accent = NensColors.AccentRose,
                        onClick = {
                            HapticHelper.tap(view)
                            onStopAndFinish()
                        },
                    )
                }
            }

            NensCard(
                containerColor = NensColors.CardSurface.copy(alpha = 0.9f),
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NensPillChip(
                            label = if (target60Fps) "60 FPS" else "30 FPS",
                            selected = target60Fps,
                            accent = NensColors.AccentCyan,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                HapticHelper.tap(view)
                                onToggleFps()
                            },
                        )
                        NensPillChip(
                            label = if (highRes) "720p HD" else "480p Fast",
                            selected = highRes,
                            accent = NensColors.AccentCyan,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                HapticHelper.tap(view)
                                onToggleResolution()
                            },
                        )
                        if (hasFlash) {
                            NensPillChip(
                                label = if (torchEnabled) "Torch ON" else "Torch",
                                selected = torchEnabled,
                                accent = NensColors.AccentAmber,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    HapticHelper.tap(view)
                                    onToggleTorch()
                                },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                HapticHelper.tap(view)
                                onFlipCamera()
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = NensColors.CardSurfaceHi,
                                contentColor = NensColors.TextPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Icon(Icons.Rounded.Cameraswitch, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Flip")
                        }

                        if (hasFlash) {
                            OutlinedButton(
                                onClick = {
                                    HapticHelper.tap(view)
                                    onToggleTorch()
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (torchEnabled) NensColors.AccentAmber.copy(alpha = 0.16f) else NensColors.CardSurfaceHi,
                                    contentColor = if (torchEnabled) NensColors.AccentAmber else NensColors.TextPrimary,
                                ),
                                modifier = Modifier
                                    .weight(0.8f)
                                    .height(48.dp),
                            ) {
                                Icon(
                                    imageVector = if (torchEnabled) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                                    contentDescription = "Torch",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Button(
                            onClick = {
                                HapticHelper.tap(view)
                                onTogglePause()
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isPaused) NensColors.AccentEmerald else NensColors.AccentCyan,
                                contentColor = Color.Black,
                            ),
                            modifier = Modifier
                                .weight(1.2f)
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isPaused) "Resume" else "Pause",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}
