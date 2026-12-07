package com.mynotch.companion

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Bundle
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
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.theme.NensColors
import androidx.compose.ui.res.stringResource
import com.mynotch.companion.R
import com.mynotch.companion.ui.theme.NensTheme
import org.json.JSONObject
import java.util.EnumMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class QrScanActivity : AppCompatActivity() {
    private var previewView: PreviewView? = null
    private var camera: Camera? = null
    private val handlingScan = AtomicBoolean(false)
    private val camExecutor = Executors.newSingleThreadExecutor()
    private val qrReader = QRCodeReader()

    private var statusText by mutableStateOf("Point camera at the QR in Nens Settings → Phone Drop")
    private var torchOn by mutableStateOf(false)
    private var showManualSheet by mutableStateOf(false)

    private val camPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else {
            statusText = "Camera permission needed to scan QR (or use Manual Entry below)"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
        )
        super.onCreate(savedInstanceState)

        setContent {
            NensTheme {
                QrScanScreen(
                    statusText = statusText,
                    torchOn = torchOn,
                    showManualSheet = showManualSheet,
                    onBindPreview = { pv ->
                        previewView = pv
                        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            startCamera()
                        }
                    },
                    onToggleTorch = {
                        torchOn = !torchOn
                        camera?.cameraControl?.enableTorch(torchOn)
                    },
                    onOpenManual = { showManualSheet = true },
                    onDismissManual = { showManualSheet = false },
                    onSubmitManual = { rawJson, lanIp, tsIp, portText, token ->
                        showManualSheet = false
                        val raw = rawJson.trim()
                        val json = if (raw.startsWith("{")) {
                            raw
                        } else {
                            JSONObject()
                                .put("pc_name", "PC")
                                .put("lan_ip", lanIp.trim())
                                .put("tailscale_ip", tsIp.trim())
                                .put("port", portText.trim().toIntOrNull() ?: 47821)
                                .put("token", token.trim())
                                .toString()
                        }
                        handlePairingJson(json)
                    },
                    onClose = { finish() },
                )
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            camPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onDestroy() {
        camExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun startCamera() {
        val pv = previewView ?: return
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = pv.surfaceProvider
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(camExecutor) { image ->
                analyzeFrame(image)
            }
            provider.unbindAll()
            camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            camera?.cameraControl?.enableTorch(torchOn)
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyzeFrame(image: ImageProxy) {
        if (handlingScan.get()) {
            image.close()
            return
        }
        try {
            val plane = image.planes.firstOrNull() ?: return
            val buf = plane.buffer
            val bytes = ByteArray(buf.remaining())
            buf.get(bytes)
            val w = image.width
            val h = image.height
            val src = PlanarYUVLuminanceSource(bytes, plane.rowStride, h, 0, 0, w, h, false)
            val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
                put(DecodeHintType.TRY_HARDER, true)
            }
            val decoded = runCatching { qrReader.decode(BinaryBitmap(HybridBinarizer(src)), hints) }.getOrNull()
                ?: runCatching { qrReader.decode(BinaryBitmap(HybridBinarizer(src.invert())), hints) }.getOrNull()
            if (decoded != null && decoded.text.isNotBlank()) {
                val txt = decoded.text.trim()
                if (txt.startsWith("{") && handlingScan.compareAndSet(false, true)) {
                    runOnUiThread { handlePairingJson(txt) }
                }
            }
        } finally {
            image.close()
        }
    }

    private fun handlePairingJson(rawJson: String) {
        val parsed = runCatching {
            val o = JSONObject(rawJson)
            val token = o.getString("token").trim()
            require(token.length >= 16)
            PairedPcConfig(
                pcName = o.optString("pc_name", "PC").ifBlank { "PC" },
                pcLanIp = o.optString("lan_ip", ""),
                pcTailscaleIp = o.optString("tailscale_ip", ""),
                pcPort = o.optInt("port", 47821).coerceIn(1024, 65535),
                token = token,
                localListenPort = 47821,
                pcTunnelUrl = o.optString("tunnel_url", "").trim(),
                pcMac = WakeOnLanHelper.normalizeMac(o.optString("pc_mac", "")) ?: "",
            )
        }.getOrNull()

        if (parsed == null) {
            handlingScan.set(false)
            Toast.makeText(this, "Invalid Nens pairing QR", Toast.LENGTH_SHORT).show()
            return
        }

        statusText = "Connecting to ${parsed.pcName}..."
        camExecutor.execute {
            try {
                val route = HybridClient.sendHello(this, parsed, isPair = true)
                Prefs.savePairedPc(this, parsed)
                MyNotchReceiverService.start(this)
                runOnUiThread {
                    Toast.makeText(this, "Paired with ${parsed.pcName} ($route) ✓", Toast.LENGTH_LONG).show()
                    finish()
                }
            } catch (t: Throwable) {
                handlingScan.set(false)
                runOnUiThread {
                    statusText = "Pairing failed: ${t.message}"
                    Toast.makeText(this, "Could not reach PC: ${t.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QrScanScreen(
    statusText: String,
    torchOn: Boolean,
    showManualSheet: Boolean,
    onBindPreview: (PreviewView) -> Unit,
    onToggleTorch: () -> Unit,
    onOpenManual: () -> Unit,
    onDismissManual: () -> Unit,
    onSubmitManual: (rawJson: String, lanIp: String, tsIp: String, port: String, token: String) -> Unit,
    onClose: () -> Unit,
) {
    val view = LocalView.current
    val inf = rememberInfiniteTransition(label = "qr_scan_anim")
    val scanLinePos by inf.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scan_line",
    )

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

        // OLED dimmed mask + cyan viewfinder reticle & animated scan line
        Canvas(modifier = Modifier.fillMaxSize()) {
            val boxPx = minOf(size.width, size.height) * 0.64f
            val left = (size.width - boxPx) * 0.5f
            val top = (size.height - boxPx) * 0.45f
            val rect = Rect(left, top, left + boxPx, top + boxPx)
            val cutPath = Path().apply {
                addRoundRect(RoundRect(rect, CornerRadius(24.dp.toPx(), 24.dp.toPx())))
            }
            clipPath(cutPath, clipOp = ClipOp.Difference) {
                drawRect(Color.Black.copy(alpha = 0.62f))
            }
            drawRoundRect(
                color = NensColors.AccentCyan.copy(alpha = 0.9f),
                topLeft = rect.topLeft,
                size = rect.size,
                cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
            )
            val lineY = rect.top + rect.height * scanLinePos
            drawLine(
                color = NensColors.AccentCyan.copy(alpha = 0.78f),
                start = Offset(rect.left + 18.dp.toPx(), lineY),
                end = Offset(rect.right - 18.dp.toPx(), lineY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(NensColors.CardSurface.copy(alpha = 0.85f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            tint = NensColors.AccentCyan,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.activity_qr_scan),
                        style = MaterialTheme.typography.titleMedium,
                        color = NensColors.TextPrimary,
                    )
                }
                NensPillChip(
                    label = stringResource(R.string.home_close),
                    selected = false,
                    accent = NensColors.TextSecondary,
                    onClick = {
                        HapticHelper.tap(view)
                        onClose()
                    },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NensCard(
                    containerColor = NensColors.CardSurface.copy(alpha = 0.92f),
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NensColors.TextPrimary,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            HapticHelper.tap(view)
                            onToggleTorch()
                        },
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (torchOn) NensColors.AccentAmber.copy(alpha = 0.16f) else NensColors.CardSurface.copy(alpha = 0.9f),
                            contentColor = if (torchOn) NensColors.AccentAmber else NensColors.TextPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                    ) {
                        Icon(
                            imageVector = if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (torchOn) "Torch ON" else "Flashlight")
                    }

                    Button(
                        onClick = {
                            HapticHelper.tap(view)
                            onOpenManual()
                        },
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.AccentCyan,
                            contentColor = Color.Black,
                        ),
                        modifier = Modifier
                            .weight(1.35f)
                            .height(50.dp),
                    ) {
                        Text(
                            text = "Manual Pair / JSON",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }

    if (showManualSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var rawJson by remember { mutableStateOf("") }
        var lanIp by remember { mutableStateOf("") }
        var tsIp by remember { mutableStateOf("") }
        var port by remember { mutableStateOf("47821") }
        var token by remember { mutableStateOf("") }

        ModalBottomSheet(
            onDismissRequest = onDismissManual,
            sheetState = sheetState,
            containerColor = NensColors.CardSurface,
            contentColor = NensColors.TextPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Manual Pairing",
                        style = MaterialTheme.typography.titleMedium,
                        color = NensColors.TextPrimary,
                    )
                    IconButton(onClick = onDismissManual) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = NensColors.TextSecondary)
                    }
                }

                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NensColors.AccentCyan,
                    unfocusedBorderColor = NensColors.HairlineStrong,
                    focusedTextColor = NensColors.TextPrimary,
                    unfocusedTextColor = NensColors.TextPrimary,
                    focusedLabelColor = NensColors.AccentCyan,
                    unfocusedLabelColor = NensColors.TextSecondary,
                )
                OutlinedTextField(
                    value = rawJson,
                    onValueChange = { rawJson = it },
                    label = { Text("Paste Pairing JSON (optional)") },
                    colors = fieldColors,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = lanIp,
                    onValueChange = { lanIp = it },
                    label = { Text("PC Local Wi-Fi IP (e.g. 192.168.1.10)") },
                    colors = fieldColors,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tsIp,
                    onValueChange = { tsIp = it },
                    label = { Text("PC Tailscale IP (optional, 100.x.y.z)") },
                    colors = fieldColors,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it },
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = fieldColors,
                        singleLine = true,
                        modifier = Modifier.weight(0.9f),
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("256-bit Token") },
                        colors = fieldColors,
                        singleLine = true,
                        modifier = Modifier.weight(1.6f),
                    )
                }
                Button(
                    onClick = {
                        HapticHelper.tap(view)
                        onSubmitManual(rawJson, lanIp, tsIp, port, token)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NensColors.AccentCyan,
                        contentColor = Color.Black,
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Text("Pair Now", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
