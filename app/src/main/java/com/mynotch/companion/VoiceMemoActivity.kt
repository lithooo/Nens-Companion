package com.mynotch.companion

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.components.OdometerText
import com.mynotch.companion.ui.theme.NensColors
import androidx.compose.ui.res.stringResource
import com.mynotch.companion.R
import com.mynotch.companion.ui.theme.NensTheme
import com.mynotch.companion.ui.theme.TabularStyle
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class VoiceMemoActivity : AppCompatActivity() {
    private val ioExec = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var recorder: MediaRecorder? = null
    private var outFile: File? = null
    private var startMs = 0L

    private var recording by mutableStateOf(false)
    private var uploading by mutableStateOf(false)
    private var elapsedSecs by mutableLongStateOf(0L)
    private var ampBars by mutableIntStateOf(0)
    private var errorMsg by mutableStateOf<String?>(null)

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startRecording()
        else Toast.makeText(this, "Microphone permission needed", Toast.LENGTH_SHORT).show()
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!recording) return
            elapsedSecs = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(0L)
            val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
            ampBars = (amp / 2200).coerceIn(1, 14)
            handler.postDelayed(this, 100L)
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

        setContent {
            NensTheme {
                VoiceMemoScreen(
                    pcName = cfg.pcName,
                    recording = recording,
                    uploading = uploading,
                    elapsedSecs = elapsedSecs,
                    ampBars = ampBars,
                    errorMsg = errorMsg,
                    onClose = {
                        stopRecorderQuiet()
                        finish()
                    },
                    onPrimaryClick = {
                        if (recording) stopAndSend() else ensureMicAndStart()
                    },
                )
            }
        }
    }

    private fun ensureMicAndStart() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startRecording()
        } else {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startRecording() {
        errorMsg = null
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val f = File(cacheDir, "VoiceMemo_$stamp.m4a")
        outFile = f
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            recording = true
            elapsedSecs = 0L
            ampBars = 1
            startMs = System.currentTimeMillis()
            handler.post(tickRunnable)
        } catch (t: Throwable) {
            runCatching { r.release() }
            errorMsg = "Mic error: ${t.message}"
            Toast.makeText(this, "Mic error: ${t.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopRecorderQuiet() {
        recording = false
        ampBars = 0
        handler.removeCallbacks(tickRunnable)
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
    }

    private fun stopAndSend() {
        stopRecorderQuiet()
        val f = outFile ?: return
        val cfg = Prefs.getPairedPc(this) ?: return
        uploading = true
        errorMsg = null
        ioExec.execute {
            val res = runCatching { HybridClient.uploadVoiceMemo(this, cfg, f) }
            runCatching { f.delete() }
            runOnUiThread {
                uploading = false
                res.onSuccess {
                    Toast.makeText(this, "Voice memo saved to PC Shelf ✓", Toast.LENGTH_SHORT).show()
                    finish()
                }.onFailure { err ->
                    errorMsg = "Upload failed: ${err.message}"
                    Toast.makeText(this, "Upload failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun finish() {
        super.finish()
        applyNensCloseTransition()
    }

    override fun onDestroy() {
        stopRecorderQuiet()
        ioExec.shutdownNow()
        super.onDestroy()
    }
}

@Composable
private fun VoiceMemoScreen(
    pcName: String,
    recording: Boolean,
    uploading: Boolean,
    elapsedSecs: Long,
    ampBars: Int,
    errorMsg: String?,
    onClose: () -> Unit,
    onPrimaryClick: () -> Unit,
) {
    val view = LocalView.current
    val actionColor by animateColorAsState(
        targetValue = when {
            recording -> NensColors.AccentRose
            else -> NensColors.AccentCyan
        },
        label = "memo_btn_color",
    )

    Surface(
        color = NensColors.OledBlack,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${stringResource(R.string.activity_voice_memo)} → $pcName",
                        style = MaterialTheme.typography.headlineSmall,
                        color = NensColors.TextPrimary,
                    )
                    Text(
                        text = "Audio Recording → Nens Shelf",
                        style = MaterialTheme.typography.bodySmall,
                        color = NensColors.AccentCyan,
                    )
                }
                NensPillChip(
                    label = "Close",
                    selected = false,
                    accent = NensColors.TextSecondary,
                    onClick = {
                        HapticHelper.tap(view)
                        onClose()
                    },
                )
            }

            NensCard(
                containerColor = NensColors.CardSurface,
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(NensColors.AccentCyan.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = NensColors.AccentCyan,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = "Direct AAC .m4a Shelf Transfer",
                            style = MaterialTheme.typography.titleMedium,
                            color = NensColors.TextPrimary,
                        )
                        Text(
                            text = "Records 44.1 kHz audio and transfers directly to your PC Shelf.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NensColors.TextSecondary,
                        )
                    }
                }
            }

            NensCard(
                containerColor = NensColors.CardSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(24.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    OdometerText(
                        text = "%02d:%02d".format(elapsedSecs / 60L, elapsedSecs % 60L),
                        color = NensColors.TextPrimary,
                        fontSize = 52.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.0).sp,
                    )
                    Spacer(Modifier.height(22.dp))
                    Row(
                        modifier = Modifier.height(48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (i in 1..14) {
                            val active = recording && i <= ampBars
                            val barHeight by animateDpAsState(
                                targetValue = if (active) (14 + ((i * 7) % 30)).dp else 8.dp,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                label = "bar_$i",
                            )
                            Box(
                                modifier = Modifier
                                    .width(7.dp)
                                    .height(barHeight)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (active) NensColors.AccentRose else NensColors.CardSurfaceHi
                                    ),
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = when {
                            uploading -> "Uploading .m4a to $pcName Shelf..."
                            recording -> "● Recording AAC audio..."
                            !errorMsg.isNullOrBlank() -> errorMsg
                            else -> "Tap Start Recording when ready"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            uploading -> NensColors.AccentCyan
                            recording -> NensColors.AccentRose
                            !errorMsg.isNullOrBlank() -> NensColors.AccentAmber
                            else -> NensColors.TextSecondary
                        },
                    )
                }
            }

            Button(
                onClick = {
                    HapticHelper.tap(view)
                    onPrimaryClick()
                },
                enabled = !uploading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = actionColor,
                    contentColor = if (recording) Color.White else Color.Black,
                    disabledContainerColor = NensColors.CardSurfaceHi,
                    disabledContentColor = NensColors.TextSecondary,
                ),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp),
            ) {
                if (uploading) {
                    CircularProgressIndicator(
                        color = NensColors.AccentCyan,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Sending to PC Shelf...", fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(
                        imageVector = if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (recording) "Stop & Send to PC" else "Start Recording",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                }
            }
        }
    }
}
