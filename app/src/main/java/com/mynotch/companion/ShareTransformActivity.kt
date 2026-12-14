package com.mynotch.companion

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.NensTheme
import com.mynotch.companion.ui.theme.TabularStyle
import java.util.concurrent.Executors

class ShareTransformActivity : AppCompatActivity() {
    private val exec = Executors.newSingleThreadExecutor()
    private var selectedPreset by mutableStateOf("Compress")
    private var uploading by mutableStateOf(false)
    private var progressFrac by mutableFloatStateOf(0f)
    private var statusText by mutableStateOf("Choose a quick target preset and open in PC Transform Studio")

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            Toast.makeText(this, "Pair Nens PC first inside the app", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        val uris = extractSharedUris(intent)
        if (uris.isEmpty()) {
            Toast.makeText(this, "No supported image, PDF, or video found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setContent {
            NensTheme {
                ShareTransformSheet(
                    pcName = cfg.pcName,
                    fileCount = uris.size,
                    selectedPreset = selectedPreset,
                    uploading = uploading,
                    progressFrac = progressFrac,
                    statusText = statusText,
                    onSelectPreset = { selectedPreset = it },
                    onConfirm = { startUpload(cfg, uris) },
                    onDismiss = { finish() },
                )
            }
        }
    }

    private fun startUpload(cfg: PairedPcConfig, uris: List<Uri>) {
        if (uploading) return
        uploading = true
        statusText = "Sending ${uris.size} item(s) to ${cfg.pcName} Transform Studio..."
        exec.execute {
            try {
                var lastRoute = "Wi-Fi"
                for ((idx, uri) in uris.withIndex()) {
                    val rec = HybridClient.sendUriToPc(
                        ctx = this,
                        cfg = cfg,
                        uri = uri,
                        continuityTarget = "transform",
                    ) { done, total, route ->
                        lastRoute = route
                        val itemFrac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.5f
                        val overall = ((idx + itemFrac) / uris.size.toFloat()).coerceIn(0f, 1f)
                        runOnUiThread {
                            progressFrac = overall
                            statusText = "${idx + 1}/${uris.size} via $route · ${(overall * 100).toInt()}%"
                        }
                    }
                    lastRoute = rec.route
                }
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Opened Transform Studio on ${cfg.pcName} ($selectedPreset · $lastRoute) ✓",
                        Toast.LENGTH_LONG,
                    ).show()
                    finish()
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    uploading = false
                    progressFrac = 0f
                    statusText = "Upload failed: ${t.message}"
                    Toast.makeText(this, "Transform upload failed: ${t.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onDestroy() {
        exec.shutdownNow()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun extractSharedUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val u = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(u)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                list ?: emptyList()
            }
            else -> emptyList()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ShareTransformSheet(
    pcName: String,
    fileCount: Int,
    selectedPreset: String,
    uploading: Boolean,
    progressFrac: Float,
    statusText: String,
    onSelectPreset: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val presets = listOf("Compress", "WebP", "PNG", "JPEG", "PDF", "MP4 / GIF")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f)),
    ) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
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
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NensColors.AccentCyan.copy(alpha = 0.14f),
                        border = BorderStroke(0.5.dp, NensColors.AccentCyan.copy(alpha = 0.30f)),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = NensColors.AccentCyan,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Transform on $pcName",
                            color = NensColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "$fileCount shared item(s) · Quick Format Picker",
                            style = TabularStyle,
                            color = NensColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    presets.forEach { preset ->
                        NensPillChip(
                            label = preset,
                            selected = selectedPreset == preset,
                            accent = NensColors.AccentCyan,
                            onClick = { if (!uploading) onSelectPreset(preset) },
                        )
                    }
                }

                Text(
                    text = statusText,
                    style = TabularStyle,
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                )

                if (uploading) {
                    LinearProgressIndicator(
                        progress = { progressFrac.coerceIn(0.04f, 1f) },
                        color = NensColors.AccentCyan,
                        trackColor = NensColors.CardSurfaceHi,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.CardSurfaceHi,
                            contentColor = NensColors.TextPrimary,
                        ),
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onConfirm,
                        enabled = !uploading,
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.AccentCyan,
                            contentColor = NensColors.OledBlack,
                        ),
                    ) {
                        Text(
                            text = if (uploading) "Sending..." else "Open on PC ($selectedPreset)",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}
