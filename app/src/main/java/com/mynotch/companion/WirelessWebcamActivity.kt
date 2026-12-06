package com.mynotch.companion

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.util.Size
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class WirelessWebcamActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var statusTv: TextView
    private lateinit var pauseBtn: Button
    private lateinit var resBtn: Button
    private lateinit var flipBtn: Button

    private val camExec = Executors.newSingleThreadExecutor()
    private val netExec = Executors.newSingleThreadExecutor()
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var highRes = false // false = 480p low-latency, true = 720p crisp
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
        super.onCreate(savedInstanceState)
        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            Toast.makeText(this, "Pair your PC first", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val d = resources.displayMetrics.density
        val pad = (16 * d).toInt()
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        previewView = PreviewView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        root.addView(previewView)

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#A6000000"))
            setPadding(pad, (14 * d).toInt(), pad, (12 * d).toInt())
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleTv = TextView(this).apply {
            text = "Wireless Webcam → ${cfg.pcName}"
            textSize = 17f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        statusTv = TextView(this).apply {
            text = "Starting stream in PC Mirror tab..."
            textSize = 12f
            setTextColor(Color.parseColor("#34D399"))
        }
        titleCol.addView(titleTv)
        titleCol.addView(statusTv)

        val closeBtn = Button(this).apply {
            text = "Stop"
            textSize = 12f
            setTextColor(Color.parseColor("#FCA5A5"))
            setBackgroundResource(R.drawable.btn_rose)
            setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
            setOnClickListener { finish() }
        }
        topBar.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(closeBtn)
        root.addView(topBar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP,
        ))

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#B3000000"))
            setPadding(pad, (14 * d).toInt(), pad, (16 * d).toInt())
        }
        flipBtn = Button(this).apply {
            text = "Front/Rear"
            textSize = 12.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                HapticHelper.tap(it)
                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                    CameraSelector.LENS_FACING_FRONT
                } else {
                    CameraSelector.LENS_FACING_BACK
                }
                startCamera()
            }
        }
        resBtn = Button(this).apply {
            text = "480p Fast"
            textSize = 12.5f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                HapticHelper.tap(it)
                highRes = !highRes
                resBtn.text = if (highRes) "720p HD" else "480p Fast"
                startCamera()
            }
        }
        pauseBtn = Button(this).apply {
            text = "Pause"
            textSize = 12.5f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener {
                HapticHelper.tap(it)
                val next = !paused.get()
                paused.set(next)
                pauseBtn.text = if (next) "Resume" else "Pause"
                statusTv.text = if (next) "Paused" else "Streaming to PC Mirror tab..."
            }
        }
        bottomBar.addView(flipBtn, LinearLayout.LayoutParams(0, (46 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        bottomBar.addView(resBtn, LinearLayout.LayoutParams(0, (46 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        bottomBar.addView(pauseBtn, LinearLayout.LayoutParams(0, (46 * d).toInt(), 1f))
        root.addView(bottomBar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM,
        ))

        setContentView(root)
        NetworkHelper.applySafeInsets(
            this,
            topBar,
            applyBottomPadding = false,
            floatingBottomView = bottomBar,
            floatingBottomBaseMargin = 0,
        )

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val targetSize = if (highRes) Size(1280, 720) else Size(640, 480)
            val resSel = ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(targetSize, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                .build()

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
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
                provider.bindToLifecycle(this, selector, preview, analysis)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun handleFrame(proxy: ImageProxy) {
        try {
            if (paused.get() || !inFlight.compareAndSet(false, true)) return
            val now = SystemClock.elapsedRealtime()
            val minIntervalMs = if (highRes) 75L else 55L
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
                                statusTv.text = "LIVE · ${fps} fps · ${outW}x${outH}"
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
