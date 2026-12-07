package com.mynotch.companion

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynotch.companion.ui.components.NensCapsuleSlider
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.theme.NensColors
import androidx.compose.ui.res.stringResource
import com.mynotch.companion.R
import com.mynotch.companion.ui.theme.NensTheme
import com.mynotch.companion.ui.theme.TabularStyle
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

private data class FocusUiState(
    val pcName: String = "",
    val focusStatus: RemoteFocusStatus? = null,
    val statusText: String = "Syncing Focus Engine...",
)

class FocusMixerActivity : AppCompatActivity() {

    private val ioExec = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateFlow = MutableStateFlow(FocusUiState())

    private var sliderDragging = false
    private var lastSliderCommitMs = 0L

    private val pollRunnable = object : Runnable {
        override fun run() {
            refreshStatus(quiet = true)
            mainHandler.postDelayed(this, 2_000L)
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
        stateFlow.update { it.copy(pcName = cfg.pcName) }

        setContent {
            val st by stateFlow.collectAsState()
            NensTheme {
                FocusMixerComposeScreen(
                    state = st,
                    onBack = { finish() },
                    onRefresh = { refreshStatus(quiet = false) },
                    onSendAction = ::sendAction,
                    onSliderDragState = { dragging -> sliderDragging = dragging },
                    onSliderCommitGrace = { lastSliderCommitMs = SystemClock.elapsedRealtime() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        refreshStatus(quiet = false)
        mainHandler.removeCallbacks(pollRunnable)
        mainHandler.postDelayed(pollRunnable, 2_000L)
    }

    override fun onStop() {
        mainHandler.removeCallbacks(pollRunnable)
        super.onStop()
    }

    override fun onDestroy() {
        ioExec.shutdownNow()
        super.onDestroy()
    }

    private fun refreshStatus(quiet: Boolean) {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching {
                HybridClient.fetchFocusStatus(this, cfg)
            }.onSuccess { fs ->
                mainHandler.post {
                    val now = SystemClock.elapsedRealtime()
                    if (sliderDragging || (now - lastSliderCommitMs < 1_000L)) {
                        val cur = stateFlow.value.focusStatus
                        if (cur != null) {
                            stateFlow.update {
                                it.copy(
                                    focusStatus = fs.copy(
                                        masterVolumePct = cur.masterVolumePct,
                                        channels = fs.channels.mapIndexed { idx, ch ->
                                            val old = cur.channels.getOrNull(idx)
                                            if (old != null && old.id == ch.id) ch.copy(volumePct = old.volumePct) else ch
                                        },
                                    ),
                                    statusText = "${cfg.pcName} · Synced",
                                )
                            }
                            return@post
                        }
                    }
                    stateFlow.update {
                        it.copy(
                            focusStatus = fs,
                            statusText = "${cfg.pcName} · Synced",
                        )
                    }
                }
            }.onFailure { err ->
                if (!quiet) {
                    mainHandler.post {
                        stateFlow.update { it.copy(statusText = "Error: ${err.message}") }
                    }
                }
            }
        }
    }

    private fun sendAction(payload: JSONObject) {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching {
                HybridClient.sendFocusAction(cfg, payload)
                Thread.sleep(70)
                refreshStatus(quiet = true)
            }.onFailure { err ->
                mainHandler.post {
                    Toast.makeText(this, "Focus action failed: ${err.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
private fun FocusMixerComposeScreen(
    state: FocusUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSendAction: (JSONObject) -> Unit,
    onSliderDragState: (Boolean) -> Unit,
    onSliderCommitGrace: () -> Unit,
) {
    val fs = state.focusStatus
    val mins = (fs?.remainingSecs ?: 0) / 60
    val secs = (fs?.remainingSecs ?: 0) % 60
    val phaseLabel = when {
        fs == null -> "FOCUS · READY"
        fs.isBreak && fs.timerRunning -> "BREAK · RUNNING"
        fs.isBreak -> "BREAK · PAUSED"
        fs.timerRunning -> "FOCUS · RUNNING"
        else -> "FOCUS · READY"
    }
    val phaseColor = if (fs?.isBreak == true) NensColors.AccentEmerald else NensColors.AccentCyan
    val progress = if (fs != null && fs.totalSecs > 0) {
        1f - (fs.remainingSecs.toFloat() / fs.totalSecs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = NensColors.CardSurfaceHi,
                        border = BorderStroke(0.75.dp, NensColors.HairlineRim),
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = NensColors.TextPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.activity_focus_mixer),
                            color = NensColors.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = state.statusText,
                            color = NensColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NensColors.CardSurfaceHi,
                    border = BorderStroke(0.75.dp, NensColors.HairlineRim),
                ) {
                    IconButton(onClick = onRefresh, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                            tint = NensColors.AccentCyan,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }

        // Pomodoro Timer Hero Card
        item {
            NensCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = phaseLabel,
                        color = phaseColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    NensPillChip(
                        label = if (fs?.deepFocus == true) "Deep Focus: ON" else "Deep Focus: OFF",
                        selected = fs?.deepFocus == true,
                        accent = NensColors.AccentEmerald,
                        onClick = { onSendAction(JSONObject().put("action", "toggle_dnd")) },
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = String.format(java.util.Locale.US, "%02d:%02d", mins, secs),
                    style = TabularStyle,
                    color = NensColors.TextPrimary,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = phaseColor,
                    trackColor = NensColors.CardSurfaceHi,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSendAction(JSONObject().put("action", "toggle_timer")) },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = phaseColor,
                            contentColor = NensColors.OledBlack,
                        ),
                    ) {
                        Icon(
                            imageVector = if (fs?.timerRunning == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (fs?.timerRunning == true) "Pause" else "Start", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onSendAction(JSONObject().put("action", "reset_timer")) },
                        modifier = Modifier.height(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.CardSurfaceHi,
                            contentColor = NensColors.TextPrimary,
                        ),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val activeMins = (fs?.totalSecs ?: 1500) / 60
                    listOf(15, 25, 45, 60).forEach { m ->
                        NensPillChip(
                            label = "${m}m",
                            selected = activeMins == m,
                            onClick = { onSendAction(JSONObject().put("action", "set_minutes").put("minutes", m)) },
                        )
                    }
                }
            }
        }

        // Master Ambient Volume + Saved Mixes Card
        item {
            var masterLive by remember(fs?.masterVolumePct) { mutableIntStateOf(fs?.masterVolumePct ?: 65) }
            NensCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Master Ambient Volume",
                            color = NensColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "$masterLive%",
                            style = TabularStyle,
                            color = NensColors.AccentEmerald,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    NensPillChip(
                        label = if (fs?.playing == true) "Pause Sounds" else "Play Sounds",
                        selected = fs?.playing == true,
                        accent = NensColors.AccentEmerald,
                        onClick = { onSendAction(JSONObject().put("action", "toggle_play")) },
                    )
                }
                Spacer(Modifier.height(6.dp))
                NensCapsuleSlider(
                    value = masterLive,
                    accentColor = NensColors.AccentEmerald,
                    onDragStateChanged = onSliderDragState,
                    onValueChangeLive = { masterLive = it },
                    onValueCommit = { pct ->
                        onSliderCommitGrace()
                        onSendAction(JSONObject().put("action", "master_volume").put("volume", pct / 100.0))
                    },
                )
                val mixes = fs?.mixes.orEmpty()
                if (mixes.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(mixes, key = { it.name }) { mix ->
                            NensPillChip(
                                label = mix.name,
                                selected = false,
                                accent = NensColors.AccentViolet,
                                onClick = { onSendAction(JSONObject().put("action", "apply_mix").put("name", mix.name)) },
                            )
                        }
                    }
                }
            }
        }

        // 9-Channel Sound Layers
        if (fs != null) {
            items(fs.channels, key = { it.id }) { ch ->
                var chVol by remember(ch.id, ch.volumePct) { mutableIntStateOf(ch.volumePct) }
                NensCard(
                    containerColor = if (ch.active) NensColors.CardSurfaceHi else NensColors.CardSurface,
                    borderColor = if (ch.active) NensColors.AccentCyan.copy(alpha = 0.28f) else NensColors.HairlineRim,
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = ch.label,
                            color = NensColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        NensPillChip(
                            label = if (ch.active) "ON · $chVol%" else "OFF",
                            selected = ch.active,
                            accent = NensColors.AccentEmerald,
                            onClick = { onSendAction(JSONObject().put("action", "toggle_sound").put("sound_id", ch.id)) },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    NensCapsuleSlider(
                        value = chVol,
                        accentColor = if (ch.active) NensColors.AccentCyan else NensColors.TextMuted,
                        onDragStateChanged = onSliderDragState,
                        onValueChangeLive = { chVol = it },
                        onValueCommit = { pct ->
                            onSliderCommitGrace()
                            onSendAction(
                                JSONObject()
                                    .put("action", "set_sound_volume")
                                    .put("sound_id", ch.id)
                                    .put("volume", pct / 100.0),
                            )
                        },
                    )
                }
            }
        }
    }
}
