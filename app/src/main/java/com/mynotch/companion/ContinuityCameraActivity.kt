package com.mynotch.companion

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class ContinuityCameraActivity : AppCompatActivity() {
    private enum class DocOutputMode(val label: String) {
        COLOR("Color"),
        BW_DOC("B&W Doc"),
        COMPACT_PDF("Compact PDF"),
    }

    private lateinit var previewView: PreviewView
    private lateinit var titleTv: TextView
    private lateinit var statusTv: TextView
    private lateinit var photoModeBtn: Button
    private lateinit var docModeBtn: Button
    private lateinit var docFormatRow: LinearLayout
    private val docFormatBtns = mutableMapOf<DocOutputMode, Button>()
    private lateinit var docToolsRow: LinearLayout
    private lateinit var enhanceBtn: Button
    private lateinit var undoPageBtn: Button
    private lateinit var sendPdfBtn: Button
    private lateinit var shutterBtn: Button

    private var imageCapture: ImageCapture? = null
    private var lensFacing: Int = CameraSelector.LENS_FACING_BACK
    private var targetAi: Boolean = false
    private var scanDocMode: Boolean = false
    private var enhanceDoc: Boolean = true
    private var docOutputMode: DocOutputMode = DocOutputMode.COLOR
    private val scannedPages = mutableListOf<File>()
    private val ioExec = Executors.newSingleThreadExecutor()

    private val camPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else {
            Toast.makeText(this, "Camera permission required", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        targetAi = intent.getBooleanExtra("target_ai", false)
        scanDocMode = intent.getBooleanExtra("scan_doc", false)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        previewView = PreviewView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        root.addView(previewView)

        val d = resources.displayMetrics.density
        val pad = (18 * d).toInt()

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            )
            setBackgroundColor(Color.parseColor("#99000000"))
            setPadding(pad, (16 * d).toInt(), pad, (14 * d).toInt())
        }
        titleTv = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        statusTv = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, (3 * d).toInt(), 0, (10 * d).toInt())
        }
        val modeSwitch = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        photoModeBtn = Button(this).apply {
            text = "Photo"
            textSize = 12f
            setOnClickListener {
                HapticHelper.tap(it)
                scanDocMode = false
                refreshModeUi()
            }
        }
        docModeBtn = Button(this).apply {
            text = "Scan Doc → PDF"
            textSize = 12f
            setOnClickListener {
                HapticHelper.tap(it)
                scanDocMode = true
                targetAi = false
                refreshModeUi()
            }
        }
        modeSwitch.addView(photoModeBtn, LinearLayout.LayoutParams(0, (38 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        modeSwitch.addView(docModeBtn, LinearLayout.LayoutParams(0, (38 * d).toInt(), 1.2f))

        topBar.addView(titleTv)
        topBar.addView(statusTv)
        topBar.addView(modeSwitch)
        root.addView(topBar)

        val bottomWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            )
            setBackgroundColor(Color.parseColor("#AA000000"))
            setPadding(pad, (12 * d).toInt(), pad, (16 * d).toInt())
        }

        docFormatRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        DocOutputMode.entries.forEachIndexed { idx, mode ->
            val b = Button(this).apply {
                text = mode.label
                textSize = 11.5f
                setPadding((8 * d).toInt(), (2 * d).toInt(), (8 * d).toInt(), (2 * d).toInt())
                setOnClickListener {
                    HapticHelper.tap(it)
                    docOutputMode = mode
                    refreshModeUi()
                }
            }
            docFormatBtns[mode] = b
            docFormatRow.addView(b, LinearLayout.LayoutParams(0, (34 * d).toInt(), 1f).apply {
                if (idx < DocOutputMode.entries.lastIndex) marginEnd = (6 * d).toInt()
            })
        }
        bottomWrap.addView(docFormatRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = (8 * d).toInt() })

        docToolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        enhanceBtn = Button(this).apply {
            text = "Enhance: ON"
            textSize = 11.5f
            setTextColor(Color.parseColor("#34D399"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                HapticHelper.tap(it)
                enhanceDoc = !enhanceDoc
                text = if (enhanceDoc) "Enhance: ON" else "Enhance: OFF"
                setTextColor(Color.parseColor(if (enhanceDoc) "#34D399" else "#CBD5E1"))
            }
        }
        undoPageBtn = Button(this).apply {
            text = "Undo Page"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                if (scannedPages.isNotEmpty()) {
                    scannedPages.removeAt(scannedPages.lastIndex).delete()
                    refreshModeUi()
                }
            }
        }
        sendPdfBtn = Button(this).apply {
            text = "Send PDF (0)"
            textSize = 12f
            setTextColor(Color.parseColor("#A7F3D0"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_emerald)
            setOnClickListener { buildAndSendPdf() }
        }
        docToolsRow.addView(enhanceBtn, LinearLayout.LayoutParams(0, (40 * d).toInt(), 1f).apply { marginEnd = (6 * d).toInt() })
        docToolsRow.addView(undoPageBtn, LinearLayout.LayoutParams(0, (40 * d).toInt(), 1f).apply { marginEnd = (6 * d).toInt() })
        docToolsRow.addView(sendPdfBtn, LinearLayout.LayoutParams(0, (40 * d).toInt(), 1.2f))
        bottomWrap.addView(docToolsRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = (10 * d).toInt() })

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val cancelBtn = Button(this).apply {
            text = "Cancel"
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { finish() }
        }
        shutterBtn = Button(this).apply {
            text = "Snap Photo"
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener {
                HapticHelper.tap(it)
                captureFrame()
            }
        }
        val flipBtn = Button(this).apply {
            text = "Flip"
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                    CameraSelector.LENS_FACING_FRONT
                } else {
                    CameraSelector.LENS_FACING_BACK
                }
                startCamera()
            }
        }
        bottomBar.addView(cancelBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (8 * d).toInt() })
        bottomBar.addView(shutterBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f).apply { marginEnd = (8 * d).toInt() })
        bottomBar.addView(flipBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f))
        bottomWrap.addView(bottomBar)
        root.addView(bottomWrap)

        setContentView(root)
        NetworkHelper.applySafeInsets(this, topBar, applyBottomPadding = false, floatingBottomView = bottomWrap, floatingBottomBaseMargin = 0)
        refreshModeUi()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            camPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun refreshModeUi() {
        if (scanDocMode) {
            titleTv.text = "Document Scanner → PC PDF"
            statusTv.text = "Captured ${scannedPages.size} page(s) · ${docOutputMode.label} · Auto-crop"
            docFormatRow.visibility = View.VISIBLE
            docToolsRow.visibility = View.VISIBLE
            shutterBtn.text = "+ Add Page"
            sendPdfBtn.text = "Send PDF (${scannedPages.size})"
            sendPdfBtn.isEnabled = scannedPages.isNotEmpty()
            undoPageBtn.isEnabled = scannedPages.isNotEmpty()

            docFormatBtns.forEach { (m, btn) ->
                val sel = m == docOutputMode
                btn.setTextColor(Color.parseColor(if (sel) "#000000" else "#CBD5E1"))
                btn.setTypeface(null, if (sel) Typeface.BOLD else Typeface.NORMAL)
                btn.setBackgroundResource(if (sel) R.drawable.btn_primary else R.drawable.pill_chip)
            }

            docModeBtn.setTextColor(Color.BLACK)
            docModeBtn.setTypeface(null, Typeface.BOLD)
            docModeBtn.setBackgroundResource(R.drawable.btn_primary)
            photoModeBtn.setTextColor(Color.WHITE)
            photoModeBtn.setTypeface(null, Typeface.NORMAL)
            photoModeBtn.setBackgroundResource(R.drawable.btn_secondary)
        } else {
            titleTv.text = if (targetAi) "Continuity Camera → Ask AI" else "Continuity Camera → PC Shelf"
            statusTv.text = "Snap a photo to send straight to Nens on PC"
            docFormatRow.visibility = View.GONE
            docToolsRow.visibility = View.GONE
            shutterBtn.text = "Snap Photo"

            photoModeBtn.setTextColor(Color.BLACK)
            photoModeBtn.setTypeface(null, Typeface.BOLD)
            photoModeBtn.setBackgroundResource(R.drawable.btn_primary)
            docModeBtn.setTextColor(Color.WHITE)
            docModeBtn.setTypeface(null, Typeface.NORMAL)
            docModeBtn.setBackgroundResource(R.drawable.btn_secondary)
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val cap = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            imageCapture = cap
            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(this, selector, preview, cap)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun captureFrame() {
        val cap = imageCapture ?: return
        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            Toast.makeText(this, "Pair PC first", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        shutterBtn.isEnabled = false
        statusTv.text = if (scanDocMode) "Capturing page ${scannedPages.size + 1}..." else "Capturing photo..."
        val tmpFile = File(cacheDir, "continuity_${System.currentTimeMillis()}.jpg")
        val opts = ImageCapture.OutputFileOptions.Builder(tmpFile).build()
        cap.takePicture(
            opts,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    if (scanDocMode) {
                        scannedPages.add(tmpFile)
                        shutterBtn.isEnabled = true
                        refreshModeUi()
                        Toast.makeText(
                            this@ContinuityCameraActivity,
                            "Page ${scannedPages.size} added",
                            Toast.LENGTH_SHORT,
                        ).show()
                        return
                    }
                    statusTv.text = "Streaming photo to ${cfg.pcName}..."
                    ioExec.execute {
                        try {
                            val target = if (targetAi) "ai" else "shelf"
                            val rec = tmpFile.inputStream().use { inp ->
                                HybridClient.sendStreamToPc(
                                    this@ContinuityCameraActivity,
                                    cfg,
                                    tmpFile.name,
                                    tmpFile.length(),
                                    inp,
                                    target,
                                ) { _, _, _ -> }
                            }
                            tmpFile.delete()
                            runOnUiThread {
                                val dest = if (targetAi) "Ask AI" else "Shelf"
                                Toast.makeText(
                                    this@ContinuityCameraActivity,
                                    "Photo sent to PC $dest (${rec.route}) ✓",
                                    Toast.LENGTH_SHORT,
                                ).show()
                                finish()
                            }
                        } catch (t: Throwable) {
                            tmpFile.delete()
                            runOnUiThread {
                                shutterBtn.isEnabled = true
                                statusTv.text = "Failed: ${t.message}"
                            }
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    shutterBtn.isEnabled = true
                    statusTv.text = "Camera error: ${exception.message}"
                }
            },
        )
    }

    private fun decodeOrientedBitmap(file: File, maxDim: Int = 1650): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        var sample = 1
        while (maxOf(boundsOpts.outWidth, boundsOpts.outHeight) / sample > maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val exifRot = runCatching {
            when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (exifRot == 0f) return raw
        val m = Matrix().apply { postRotate(exifRot) }
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also {
            if (it !== raw) raw.recycle()
        }
    }

    /**
     * Lightweight bright-paper bounding-box trim on a downsampled luminance grid (~160px),
     * falling back safely to full frame when background vs document contrast is subtle.
     */
    private fun autoCropDocument(src: Bitmap): Bitmap {
        val sw = 160
        val sh = ((src.height.toFloat() / src.width.coerceAtLeast(1)) * sw).toInt().coerceIn(40, 240)
        val small = Bitmap.createScaledBitmap(src, sw, sh, true)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        if (small !== src) small.recycle()

        val luma = FloatArray(sw * sh)
        var minL = 255f
        var maxL = 0f
        for (i in px.indices) {
            val c = px[i]
            val lum = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
            luma[i] = lum
            if (lum < minL) minL = lum
            if (lum > maxL) maxL = lum
        }
        val span = maxL - minL
        if (span < 35f) return src
        val thresh = minL + span * 0.48f

        var top = 0
        var bottom = sh - 1
        var left = 0
        var right = sw - 1
        fun rowBrightRatio(y: Int): Float {
            var cnt = 0
            val off = y * sw
            for (x in 0 until sw) if (luma[off + x] >= thresh) cnt++
            return cnt.toFloat() / sw
        }
        fun colBrightRatio(x: Int): Float {
            var cnt = 0
            for (y in 0 until sh) if (luma[y * sw + x] >= thresh) cnt++
            return cnt.toFloat() / sh
        }
        while (top < sh / 3 && rowBrightRatio(top) < 0.22f) top++
        while (bottom > sh * 2 / 3 && rowBrightRatio(bottom) < 0.22f) bottom--
        while (left < sw / 3 && colBrightRatio(left) < 0.22f) left++
        while (right > sw * 2 / 3 && colBrightRatio(right) < 0.22f) right--

        val pad = 3
        left = (left - pad).coerceAtLeast(0)
        top = (top - pad).coerceAtLeast(0)
        right = (right + pad).coerceAtMost(sw - 1)
        bottom = (bottom + pad).coerceAtMost(sh - 1)
        val cropWf = (right - left + 1).toFloat() / sw
        val cropHf = (bottom - top + 1).toFloat() / sh
        if (cropWf < 0.42f || cropHf < 0.42f || (cropWf > 0.96f && cropHf > 0.96f)) {
            return src
        }
        val x0 = ((left.toFloat() / sw) * src.width).toInt().coerceIn(0, src.width - 2)
        val y0 = ((top.toFloat() / sh) * src.height).toInt().coerceIn(0, src.height - 2)
        val cw = (((right - left + 1).toFloat() / sw) * src.width).toInt().coerceIn(2, src.width - x0)
        val ch = (((bottom - top + 1).toFloat() / sh) * src.height).toInt().coerceIn(2, src.height - y0)
        return Bitmap.createBitmap(src, x0, y0, cw, ch)
    }

    private fun enhanceDocumentBitmap(src: Bitmap, mode: DocOutputMode, applyContrast: Boolean): Bitmap {
        val cropped = autoCropDocument(src)
        val out = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val (sat, contrast, brightness) = when {
            mode == DocOutputMode.BW_DOC -> Triple(0.0f, if (applyContrast) 1.72f else 1.38f, -52f)
            mode == DocOutputMode.COMPACT_PDF -> Triple(if (applyContrast) 0.55f else 0.9f, 1.24f, -14f)
            applyContrast -> Triple(0.95f, 1.28f, -16f)
            else -> Triple(1.0f, 1.0f, 0f)
        }
        val satMatrix = ColorMatrix().apply { setSaturation(sat) }
        if (contrast != 1.0f || brightness != 0f) {
            val contrastMatrix = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, brightness,
                    0f, contrast, 0f, 0f, brightness,
                    0f, 0f, contrast, 0f, brightness,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
            satMatrix.postConcat(contrastMatrix)
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(satMatrix)
        }
        canvas.drawBitmap(cropped, 0f, 0f, paint)
        if (cropped !== src) cropped.recycle()
        if (mode == DocOutputMode.COMPACT_PDF) {
            val baos = ByteArrayOutputStream()
            out.compress(Bitmap.CompressFormat.JPEG, 56, baos)
            out.recycle()
            val jpg = baos.toByteArray()
            return BitmapFactory.decodeByteArray(jpg, 0, jpg.size) ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
        return out
    }

    private fun buildAndSendPdf() {
        if (scannedPages.isEmpty()) return
        val cfg = Prefs.getPairedPc(this) ?: return
        shutterBtn.isEnabled = false
        sendPdfBtn.isEnabled = false
        statusTv.text = "Generating ${scannedPages.size}-page ${docOutputMode.label} PDF..."
        val pagesCopy = scannedPages.toList()
        val applyEnhance = enhanceDoc
        val mode = docOutputMode

        ioExec.execute {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val pdfFile = File(cacheDir, "Nens_Scan_$stamp.pdf")
            val doc = PdfDocument()
            try {
                val isCompact = mode == DocOutputMode.COMPACT_PDF
                val a4W = if (isCompact) 794 else 1240
                val a4H = if (isCompact) 1123 else 1754
                val maxSrcDim = if (isCompact) 1100 else 1650
                pagesCopy.forEachIndexed { idx, file ->
                    val rawBmp = decodeOrientedBitmap(file, maxSrcDim) ?: return@forEachIndexed
                    val procBmp = enhanceDocumentBitmap(rawBmp, mode, applyEnhance).also {
                        rawBmp.recycle()
                    }

                    val pageInfo = PdfDocument.PageInfo.Builder(a4W, a4H, idx + 1).create()
                    val page = doc.startPage(pageInfo)
                    page.canvas.drawColor(Color.WHITE)

                    val margin = 36f
                    val availW = a4W - margin * 2f
                    val availH = a4H - margin * 2f
                    val scale = minOf(availW / procBmp.width.toFloat(), availH / procBmp.height.toFloat())
                    val dstW = procBmp.width * scale
                    val dstH = procBmp.height * scale
                    val left = (a4W - dstW) * 0.5f
                    val top = (a4H - dstH) * 0.5f
                    val dstRect = android.graphics.RectF(left, top, left + dstW, top + dstH)
                    page.canvas.drawBitmap(procBmp, null, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
                    doc.finishPage(page)
                    procBmp.recycle()
                }
                FileOutputStream(pdfFile).use { fos -> doc.writeTo(fos) }
                doc.close()

                runOnUiThread { statusTv.text = "Streaming PDF to ${cfg.pcName} Shelf..." }
                val rec = pdfFile.inputStream().use { inp ->
                    HybridClient.sendStreamToPc(
                        this,
                        cfg,
                        pdfFile.name,
                        pdfFile.length(),
                        inp,
                        "shelf",
                    ) { _, _, _ -> }
                }
                pagesCopy.forEach { it.delete() }
                pdfFile.delete()
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Scanned ${pagesCopy.size}-page PDF sent to Shelf (${rec.route}) ✓",
                        Toast.LENGTH_LONG,
                    ).show()
                    finish()
                }
            } catch (t: Throwable) {
                runCatching { doc.close() }
                pdfFile.delete()
                runOnUiThread {
                    shutterBtn.isEnabled = true
                    sendPdfBtn.isEnabled = true
                    statusTv.text = "PDF failed: ${t.message}"
                }
            }
        }
    }

    override fun onDestroy() {
        scannedPages.forEach { runCatching { it.delete() } }
        ioExec.shutdownNow()
        super.onDestroy()
    }
}
