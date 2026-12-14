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
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.os.Bundle
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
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

    private var previewView: PreviewView? = null
    private var imageCapture: ImageCapture? = null
    private var lensFacing: Int = CameraSelector.LENS_FACING_BACK

    private var targetAi by mutableStateOf(false)
    private var scanDocMode by mutableStateOf(false)
    private var enhanceDoc by mutableStateOf(true)
    private var docOutputMode by mutableStateOf(DocOutputMode.COLOR)
    private var pageCount by mutableIntStateOf(0)
    private var busy by mutableStateOf(false)
    private var statusOverride by mutableStateOf<String?>(null)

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
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK),
        )
        super.onCreate(savedInstanceState)
        targetAi = intent.getBooleanExtra("target_ai", false)
        scanDocMode = intent.getBooleanExtra("scan_doc", false)

        setContent {
            NensTheme {
                ContinuityCameraScreen(
                    targetAi = targetAi,
                    scanDocMode = scanDocMode,
                    enhanceDoc = enhanceDoc,
                    docOutputMode = docOutputMode,
                    pageCount = pageCount,
                    busy = busy,
                    statusOverride = statusOverride,
                    onBindPreview = { pv ->
                        previewView = pv
                        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            startCamera()
                        }
                    },
                    onSelectPhotoMode = {
                        scanDocMode = false
                        statusOverride = null
                    },
                    onSelectDocMode = {
                        scanDocMode = true
                        targetAi = false
                        statusOverride = null
                    },
                    onSelectDocOutputMode = { docOutputMode = it },
                    onToggleEnhance = { enhanceDoc = !enhanceDoc },
                    onUndoPage = {
                        if (scannedPages.isNotEmpty()) {
                            scannedPages.removeAt(scannedPages.lastIndex).delete()
                            pageCount = scannedPages.size
                            statusOverride = null
                        }
                    },
                    onSendPdf = ::buildAndSendPdf,
                    onShutter = ::captureFrame,
                    onFlipCamera = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                        startCamera()
                    },
                    onCancel = { finish() },
                )
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            camPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val pv = previewView ?: return
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = pv.surfaceProvider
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
        busy = true
        statusOverride = if (scanDocMode) "Capturing page ${scannedPages.size + 1}..." else "Capturing photo..."
        val tmpFile = File(cacheDir, "continuity_${System.currentTimeMillis()}.jpg")
        val opts = ImageCapture.OutputFileOptions.Builder(tmpFile).build()
        cap.takePicture(
            opts,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    if (scanDocMode) {
                        scannedPages.add(tmpFile)
                        pageCount = scannedPages.size
                        busy = false
                        statusOverride = null
                        Toast.makeText(
                            this@ContinuityCameraActivity,
                            "Page ${scannedPages.size} added",
                            Toast.LENGTH_SHORT,
                        ).show()
                        return
                    }
                    statusOverride = "Streaming photo to ${cfg.pcName}..."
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
                                busy = false
                                statusOverride = "Failed: ${t.message}"
                            }
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    busy = false
                    statusOverride = "Camera error: ${exception.message}"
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
        val sw = 240
        val sh = ((src.height.toFloat() / src.width.coerceAtLeast(1)) * sw).toInt().coerceIn(60, 360)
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
        if (span < 30f) return src
        val thresh = minL + span * 0.42f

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
        while (top < sh / 3 && rowBrightRatio(top) < 0.20f) top++
        while (bottom > sh * 2 / 3 && rowBrightRatio(bottom) < 0.20f) bottom--
        while (left < sw / 3 && colBrightRatio(left) < 0.20f) left++
        while (right > sw * 2 / 3 && colBrightRatio(right) < 0.20f) right--

        val pad = 4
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
        busy = true
        statusOverride = "Generating ${scannedPages.size}-page ${docOutputMode.label} PDF..."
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
                    val dstRect = RectF(left, top, left + dstW, top + dstH)
                    page.canvas.drawBitmap(procBmp, null, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
                    doc.finishPage(page)
                    procBmp.recycle()
                }
                FileOutputStream(pdfFile).use { fos -> doc.writeTo(fos) }
                doc.close()

                runOnUiThread { statusOverride = "Streaming PDF to ${cfg.pcName} Shelf..." }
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
                    busy = false
                    statusOverride = "PDF failed: ${t.message}"
                }
            }
        }
    }

    override fun onDestroy() {
        scannedPages.forEach { runCatching { it.delete() } }
        ioExec.shutdownNow()
        super.onDestroy()
    }

    @Composable
    private fun ContinuityCameraScreen(
        targetAi: Boolean,
        scanDocMode: Boolean,
        enhanceDoc: Boolean,
        docOutputMode: DocOutputMode,
        pageCount: Int,
        busy: Boolean,
        statusOverride: String?,
        onBindPreview: (PreviewView) -> Unit,
        onSelectPhotoMode: () -> Unit,
        onSelectDocMode: () -> Unit,
        onSelectDocOutputMode: (DocOutputMode) -> Unit,
        onToggleEnhance: () -> Unit,
        onUndoPage: () -> Unit,
        onSendPdf: () -> Unit,
        onShutter: () -> Unit,
        onFlipCamera: () -> Unit,
        onCancel: () -> Unit,
    ) {
        val view = LocalView.current
        val title = when {
            scanDocMode -> stringResource(R.string.activity_camera)
            targetAi -> "Continuity Camera → Ask AI"
            else -> "Continuity Camera → PC Shelf"
        }
        val subtitle = statusOverride ?: when {
            scanDocMode -> "Captured $pageCount page(s) · ${docOutputMode.label} · Auto-crop"
            else -> "Snap a photo to send straight to Nens on PC"
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NensColors.OledBlack),
        ) {
            AndroidView(
                factory = { ctx -> PreviewView(ctx).also { onBindPreview(it) } },
                modifier = Modifier.fillMaxSize(),
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                NensCard(
                    containerColor = NensColors.CardSurface.copy(alpha = 0.88f),
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = NensColors.TextPrimary,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = NensColors.TextSecondary,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            NensPillChip(
                                label = "Photo",
                                selected = !scanDocMode,
                                accent = NensColors.AccentCyan,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    HapticHelper.tap(view)
                                    onSelectPhotoMode()
                                },
                            )
                            NensPillChip(
                                label = "Scan Doc → PDF",
                                selected = scanDocMode,
                                accent = NensColors.AccentCyan,
                                modifier = Modifier.weight(1.25f),
                                onClick = {
                                    HapticHelper.tap(view)
                                    onSelectDocMode()
                                },
                            )
                            if (scanDocMode) {
                                val isBw = docOutputMode == DocOutputMode.BW_DOC
                                NensPillChip(
                                    label = if (isBw) "B&W" else "Color",
                                    selected = isBw,
                                    accent = NensColors.AccentAmber,
                                    onClick = {
                                        HapticHelper.tap(view)
                                        onSelectDocOutputMode(
                                            if (isBw) DocOutputMode.COLOR else DocOutputMode.BW_DOC
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                NensCard(
                    containerColor = NensColors.CardSurface.copy(alpha = 0.9f),
                    cornerRadius = 24.dp,
                    contentPadding = PaddingValues(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AnimatedVisibility(visible = scanDocMode) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    DocOutputMode.entries.forEach { m ->
                                        NensPillChip(
                                            label = m.label,
                                            selected = docOutputMode == m,
                                            accent = NensColors.AccentCyan,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                HapticHelper.tap(view)
                                                onSelectDocOutputMode(m)
                                            },
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            HapticHelper.tap(view)
                                            onToggleEnhance()
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (enhanceDoc) NensColors.AccentEmerald.copy(alpha = 0.14f) else NensColors.CardSurfaceHi,
                                            contentColor = if (enhanceDoc) NensColors.AccentEmerald else NensColors.TextSecondary,
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp),
                                    ) {
                                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (enhanceDoc) "Enhance ON" else "Enhance OFF", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            HapticHelper.tap(view)
                                            onUndoPage()
                                        },
                                        enabled = pageCount > 0 && !busy,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = NensColors.CardSurfaceHi,
                                            contentColor = NensColors.TextPrimary,
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        modifier = Modifier
                                            .weight(0.95f)
                                            .height(40.dp),
                                    ) {
                                        Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Undo", maxLines = 1)
                                    }
                                    Button(
                                        onClick = {
                                            HapticHelper.tap(view)
                                            onSendPdf()
                                        },
                                        enabled = pageCount > 0 && !busy,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = NensColors.AccentEmerald,
                                            contentColor = ComposeColor.Black,
                                            disabledContainerColor = NensColors.CardSurfaceHi,
                                            disabledContentColor = NensColors.TextSecondary,
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        modifier = Modifier
                                            .weight(1.2f)
                                            .height(40.dp),
                                    ) {
                                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Send PDF ($pageCount)", fontWeight = FontWeight.Bold, maxLines = 1)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onCancel,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = NensColors.CardSurfaceHi,
                                    contentColor = NensColors.TextPrimary,
                                ),
                                modifier = Modifier
                                    .weight(0.95f)
                                    .height(50.dp),
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = {
                                    HapticHelper.tap(view)
                                    onShutter()
                                },
                                enabled = !busy,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NensColors.AccentCyan,
                                    contentColor = ComposeColor.Black,
                                    disabledContainerColor = NensColors.CardSurfaceHi,
                                    disabledContentColor = NensColors.TextSecondary,
                                ),
                                modifier = Modifier
                                    .weight(1.45f)
                                    .height(50.dp),
                            ) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (scanDocMode) "+ Add Page" else "Snap Photo",
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    HapticHelper.tap(view)
                                    onFlipCamera()
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = NensColors.CardSurfaceHi,
                                    contentColor = NensColors.AccentCyan,
                                ),
                                modifier = Modifier
                                    .weight(0.85f)
                                    .height(50.dp),
                            ) {
                                Icon(Icons.Rounded.Cameraswitch, contentDescription = "Flip Camera", modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
