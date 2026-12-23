package com.mynotch.companion.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.DesktopAccessDisabled
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mynotch.companion.AppAudioSessionItem
import com.mynotch.companion.R
import com.mynotch.companion.SystemStatsSnapshot
import com.mynotch.companion.ui.components.NensBentoButton
import com.mynotch.companion.ui.components.NensCapsuleSlider
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensConfirmSheet
import com.mynotch.companion.ui.components.NensControlCenterSlider
import com.mynotch.companion.ui.components.NensEdgeFadeOverlay
import com.mynotch.companion.ui.components.NensIconButton
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.components.OdometerText
import com.mynotch.companion.ui.theme.MotionSpecs
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.TabularStyle
import com.mynotch.companion.ui.theme.nensTactilePress
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class PowerOption(
    val action: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val destructive: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteScreen(
    state: NensUiState,
    onRefresh: () -> Unit,
    onWakePc: () -> Unit,
    onRetryOnline: () -> Unit,
    onSelectMediaSession: (String) -> Unit,
    onMediaAction: (String) -> Unit,
    onTogglePcAudioStream: () -> Unit,
    onVolumeDragState: (Boolean) -> Unit,
    onVolumeCommit: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onBrightnessDragState: (Boolean) -> Unit,
    onBrightnessLive: (Int) -> Unit,
    onBrightnessCommit: (Int) -> Unit,
    onScanOutputs: () -> Unit,
    onSelectAudioOutput: (String) -> Unit,
    onSyncAppVolumes: () -> Unit,
    onAppDragState: (Boolean) -> Unit,
    onAppVolumeCommit: (Int, Int) -> Unit,
    onAppToggleMute: (Int, Boolean) -> Unit,
    onPowerAction: (String) -> Unit,
    onScheduleShutdownTimer: (Int) -> Unit,
    onCancelShutdownTimer: () -> Unit,
    onQuickScreenshot: () -> Unit,
    onOpenWebcam: () -> Unit,
    onFocusGuardAction: (String) -> Unit = {},
    onRecorderAction: (String) -> Unit = {},
    onTickerAction: (String) -> Unit = {},
) {
    val cfg = state.pairedPc
    val st = state.remoteStatus
    val showOffline = cfg != null && !state.isOnline

    var showMixerSheet by remember { mutableStateOf(false) }
    var showPowerSheet by remember { mutableStateOf(false) }
    var showCustomShutdownDialog by remember { mutableStateOf(false) }
    var pendingPowerConfirm by remember { mutableStateOf<PowerOption?>(null) }

    val targetShutdownMs = state.shutdownTargetEpochMs
    var shutdownRemainingSecs by remember(targetShutdownMs) {
        mutableLongStateOf(
            if (targetShutdownMs != null && targetShutdownMs > 0L) {
                ((targetShutdownMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
            } else {
                0L
            }
        )
    }
    LaunchedEffect(targetShutdownMs) {
        if (targetShutdownMs != null && targetShutdownMs > 0L) {
            while (true) {
                val rem = ((targetShutdownMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                shutdownRemainingSecs = rem
                if (rem <= 0L) break
                delay(1_000L)
            }
        } else {
            shutdownRemainingSecs = 0L
        }
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack),
    ) {
        AnimatedContent(
            targetState = showOffline,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
            label = "remoteOnlineOffline",
        ) { offline ->
            if (offline) {
                SmartOfflineRemoteView(
                    pcName = cfg?.pcName ?: "PC",
                    lastSeenText = state.lastSeenText,
                    hasMac = !cfg?.pcMac.isNullOrBlank(),
                    isCellularOnly = state.isCellularOnly,
                    wakeInProgress = state.wakeInProgress,
                    wakeStatusMsg = state.wakeStatusMsg,
                    onWakePc = onWakePc,
                    onRetry = onRetryOnline,
                )
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.remote_title),
                                    color = NensColors.TextPrimary,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.65).sp,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = when {
                                            cfg == null -> "Not paired"
                                            st != null -> "${st.pcName} · ${st.routeLabel} · "
                                            else -> "${cfg.pcName} · ${state.routeLabel}"
                                        },
                                        color = NensColors.TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (st != null) {
                                        OdometerText(
                                            text = "${st.latencyMs}ms",
                                            color = NensColors.AccentCyan,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                            NensIconButton(
                                icon = Icons.Rounded.Refresh,
                                contentDescription = "Refresh Remote",
                                tint = NensColors.AccentCyan,
                                onClick = onRefresh,
                            )
                        }
                    }

                    // Now Playing Hero Card with luminance-clamped glow & session pager
                    item {
                        val sessions = st?.sessions.orEmpty()
                        val ambientColor = remember(st?.ambientRgb) {
                            val rgb = st?.ambientRgb ?: intArrayOf(56, 189, 248)
                            val r = rgb.getOrElse(0) { 56 }.coerceIn(0, 255)
                            val g = rgb.getOrElse(1) { 189 }.coerceIn(0, 255)
                            val b = rgb.getOrElse(2) { 248 }.coerceIn(0, 255)
                            val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                            val boost = if (luma < 115f) (135f / luma.coerceAtLeast(24f)).coerceAtMost(2.8f) else 1f
                            val ar = (r * boost + 24).roundToInt().coerceIn(85, 255)
                            val ag = (g * boost + 24).roundToInt().coerceIn(85, 255)
                            val ab = (b * boost + 24).roundToInt().coerceIn(85, 255)
                            Color(ar, ag, ab)
                        }

                        NensCard(
                            containerColor = NensColors.CardSurfaceHi,
                            cornerRadius = 24.dp,
                            borderBrush = NensColors.accentSpecularRim(ambientColor, topAlpha = 0.36f, bottomAlpha = 0.06f),
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                ambientColor.copy(alpha = 0.24f),
                                                NensColors.CardSurfaceHi.copy(alpha = 0.94f),
                                                NensColors.CardSurfaceHi,
                                            )
                                        )
                                    )
                                    .padding(16.dp),
                            ) {
                                Column {
                                    if (sessions.isNotEmpty()) {
                                        val selectedIdx = sessions.indexOfFirst { it.sessionId == state.selectedSessionId }
                                            .takeIf { it >= 0 }
                                            ?: sessions.indexOfFirst { it.isActive }.takeIf { it >= 0 }
                                            ?: 0
                                        val pagerState = rememberPagerState(
                                            initialPage = selectedIdx,
                                            pageCount = { sessions.size },
                                        )
                                        LaunchedEffect(selectedIdx) {
                                            if (pagerState.currentPage != selectedIdx) {
                                                pagerState.animateScrollToPage(selectedIdx)
                                            }
                                        }
                                        LaunchedEffect(pagerState.currentPage) {
                                            val item = sessions.getOrNull(pagerState.currentPage)
                                            if (item != null && item.sessionId != state.selectedSessionId) {
                                                onSelectMediaSession(item.sessionId)
                                            }
                                        }
                                        HorizontalPager(state = pagerState) { page ->
                                            val item = sessions[page]
                                            NowPlayingHeroContent(
                                                title = item.title.ifBlank { item.appLabel },
                                                subtitle = listOfNotNull(
                                                    item.artist.takeIf { it.isNotBlank() },
                                                    item.appLabel.takeIf { it.isNotBlank() },
                                                ).joinToString(" · "),
                                                albumArt = state.albumArt,
                                                accent = ambientColor,
                                            )
                                        }
                                        if (sessions.size > 1) {
                                            Spacer(Modifier.height(8.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.Center,
                                            ) {
                                                sessions.forEachIndexed { idx, _ ->
                                                    val active = idx == pagerState.currentPage
                                                    Box(
                                                        modifier = Modifier
                                                            .padding(horizontal = 3.dp)
                                                            .size(width = if (active) 16.dp else 6.dp, height = 6.dp)
                                                            .clip(CircleShape)
                                                            .background(
                                                                if (active) ambientColor else NensColors.TextMuted.copy(alpha = 0.5f)
                                                            ),
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        NowPlayingHeroContent(
                                            title = st?.trackTitle?.ifBlank { stringResource(R.string.remote_nothing_playing) } ?: stringResource(R.string.remote_nothing_playing),
                                            subtitle = st?.trackArtist?.ifBlank { "Play audio on PC to control here" }
                                                ?: "Play audio on PC to control here",
                                            albumArt = state.albumArt,
                                            accent = ambientColor,
                                        )
                                    }

                                    Spacer(Modifier.height(14.dp))
                                    val activePlaying = sessions.firstOrNull { it.sessionId == state.selectedSessionId }?.isPlaying
                                        ?: (st?.isPlaying == true)

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TransportPillButton(
                                            icon = Icons.Rounded.SkipPrevious,
                                            contentDesc = "Previous",
                                            modifier = Modifier.weight(1f),
                                            onClick = { onMediaAction("prev") },
                                        )
                                        TransportPillButton(
                                            icon = if (activePlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDesc = "Play Pause",
                                            tint = NensColors.OledBlack,
                                            bg = ambientColor,
                                            modifier = Modifier.weight(1.35f),
                                            onClick = { onMediaAction("play_pause") },
                                        )
                                        TransportPillButton(
                                            icon = Icons.Rounded.SkipNext,
                                            contentDesc = "Next",
                                            modifier = Modifier.weight(1f),
                                            onClick = { onMediaAction("next") },
                                        )
                                    }

                                    Spacer(Modifier.height(12.dp))
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        NensPillChip(
                                            label = if (state.pcAudioStreaming) {
                                                stringResource(R.string.remote_listen_pc_on)
                                            } else {
                                                stringResource(R.string.remote_listen_pc_off)
                                            },
                                            selected = state.pcAudioStreaming,
                                            accent = NensColors.AccentEmerald,
                                            modifier = Modifier.wrapContentWidth(),
                                            onClick = onTogglePcAudioStream,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // iOS Control-Center Pill Sliders (Volume & Brightness)
                    item {
                        var volLive by remember(st?.volumePct) {
                            mutableIntStateOf(st?.volumePct ?: 50)
                        }
                        val brFromServer = st?.brightnessPct
                        var brLive by remember(brFromServer) {
                            mutableIntStateOf(brFromServer ?: 80)
                        }
                        val isMuted = st?.muted == true

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            NensControlCenterSlider(
                                value = volLive,
                                label = "Volume",
                                icon = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                enabled = cfg != null,
                                muted = isMuted,
                                accentColor = NensColors.AccentCyan,
                                onDragStateChanged = onVolumeDragState,
                                onValueChangeLive = { volLive = it },
                                onValueCommit = onVolumeCommit,
                                trailingContent = {
                                    NensPillChip(
                                        label = if (isMuted) stringResource(R.string.remote_muted) else stringResource(R.string.remote_mute),
                                        selected = isMuted,
                                        accent = NensColors.AccentRose,
                                        onClick = onToggleMute,
                                    )
                                },
                            )

                            if (brFromServer != null) {
                                NensControlCenterSlider(
                                    value = brLive,
                                    label = "Brightness",
                                    icon = Icons.Rounded.BrightnessHigh,
                                    enabled = cfg != null,
                                    accentColor = NensColors.AccentAmber,
                                    onDragStateChanged = onBrightnessDragState,
                                    onValueChangeLive = {
                                        brLive = it
                                        onBrightnessLive(it)
                                    },
                                    onValueCommit = onBrightnessCommit,
                                )
                            }
                        }
                    }

                    // Audio Output Switcher Card
                    item {
                        NensCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Headphones,
                                        contentDescription = null,
                                        tint = NensColors.AccentCyan,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Audio Output",
                                        color = NensColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                NensPillChip(
                                    label = "Scan",
                                    selected = false,
                                    onClick = onScanOutputs,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            if (state.audioOutputs.isEmpty()) {
                                Text(
                                    text = "Tap Scan to enumerate Windows audio endpoints.",
                                    color = NensColors.TextSecondary,
                                    fontSize = 12.sp,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    state.audioOutputs.forEach { dev ->
                                        val isActive = dev.isDefault
                                        val devInt = remember(dev.id) { MutableInteractionSource() }
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .nensTactilePress(devInt, pressedScale = 0.98f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable(
                                                    interactionSource = devInt,
                                                    indication = null,
                                                ) {
                                                    onSelectAudioOutput(dev.id)
                                                },
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (isActive) NensColors.AccentEmerald.copy(alpha = 0.14f) else NensColors.SurfaceRecessed,
                                            border = BorderStroke(
                                                0.75.dp,
                                                if (isActive) NensColors.accentSpecularRim(NensColors.AccentEmerald, 0.45f, 0.12f) else NensColors.SpecularRimBrush,
                                            ),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isActive) NensColors.AccentEmerald else NensColors.TextMuted.copy(alpha = 0.5f)),
                                                )
                                                Text(
                                                    text = dev.name,
                                                    color = if (isActive) NensColors.TextPrimary else NensColors.TextSecondary,
                                                    fontSize = 13.sp,
                                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                if (isActive) {
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = NensColors.AccentEmerald.copy(alpha = 0.18f),
                                                        border = BorderStroke(0.5.dp, NensColors.AccentEmerald.copy(alpha = 0.45f)),
                                                    ) {
                                                        Text(
                                                            text = "Active",
                                                            color = NensColors.AccentEmerald,
                                                            fontSize = 10.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Live PC System Monitor Card (Borderless #121214 OLED, foreground-only)
                    if (cfg != null) {
                        item(key = "pc_system_monitor") {
                            SystemMonitorCard(stats = state.systemStats)
                        }
                    }

                    // Laptop Battery Health Card (v1.7.0)
                    val batHealth = st?.batteryHealth
                    if (cfg != null && batHealth?.hasBattery == true) {
                        item(key = "pc_battery_health_card") {
                            val batColor = when {
                                batHealth.activeAlert != null -> NensColors.AccentAmber
                                !batHealth.isCharging && batHealth.percent <= 20 -> NensColors.AccentRose
                                else -> NensColors.AccentEmerald
                            }
                            val remStr = batHealth.remainingMinutes?.takeIf { it > 0 }?.let { mins ->
                                if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
                            }
                            NensCard(
                                containerColor = NensColors.CardSurface,
                                cornerRadius = 24.dp,
                                borderColor = if (batHealth.activeAlert != null) NensColors.AccentAmber.copy(alpha = 0.30f) else NensColors.HairlineRim,
                                contentPadding = PaddingValues(16.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(batColor.copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = if (batHealth.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                                                contentDescription = "Laptop Battery",
                                                tint = batColor,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = "Laptop Battery Health",
                                                color = NensColors.TextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                text = buildList {
                                                    add(
                                                        when {
                                                            batHealth.isCharging -> "Charging"
                                                            batHealth.onAc -> "On AC Power"
                                                            else -> "On Battery"
                                                        },
                                                    )
                                                    if (remStr != null) add("~$remStr left")
                                                }.joinToString(" · "),
                                                style = TabularStyle,
                                                color = NensColors.TextSecondary,
                                                fontSize = 11.5.sp,
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        OdometerText(
                                            text = "${batHealth.percent}%",
                                            color = batColor,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        batHealth.watts?.takeIf { it > 0.1f }?.let { w ->
                                            OdometerText(
                                                text = String.format(Locale.US, "%.1f W", w),
                                                color = NensColors.AccentCyan,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                }
                                if (batHealth.alert80Enabled || batHealth.alert20Enabled || batHealth.activeAlert != null) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (batHealth.alert80Enabled) {
                                            NensPillChip(
                                                label = "80% Charge Limit",
                                                selected = batHealth.percent >= 80 && batHealth.isCharging,
                                                accent = NensColors.AccentAmber,
                                                onClick = {},
                                            )
                                        }
                                        if (batHealth.alert20Enabled) {
                                            NensPillChip(
                                                label = "20% Low Alert",
                                                selected = batHealth.percent <= 20 && !batHealth.isCharging,
                                                accent = NensColors.AccentRose,
                                                onClick = {},
                                            )
                                        }
                                    }
                                }
                                batHealth.activeAlert?.let { alertMsg ->
                                    Spacer(Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = NensColors.AccentAmber.copy(alpha = 0.12f),
                                        border = BorderStroke(0.5.dp, NensColors.AccentAmber.copy(alpha = 0.30f)),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = alertMsg,
                                            color = NensColors.AccentAmber,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Nens v1.7.0 Feature Sync Card (Screen Recorder, Focus Distraction Guard, Live Ticker)
                    if (cfg != null && (st?.recorder != null || st?.focusGuard != null || st?.liveTicker != null)) {
                        item(key = "nens_v17_controls_card") {
                            NensCard(
                                containerColor = NensColors.CardSurface,
                                cornerRadius = 24.dp,
                                contentPadding = PaddingValues(16.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    // 1. Screen Recorder
                                    st?.recorder?.let { rec ->
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.FiberManualRecord,
                                                        contentDescription = null,
                                                        tint = if (rec.active && !rec.paused) NensColors.AccentRose else NensColors.TextMuted,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Text(
                                                        text = "Screen Recorder",
                                                        color = NensColors.TextPrimary,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                }
                                                Text(
                                                    text = when {
                                                        rec.active && rec.paused -> "Paused · ${formatCountdown(rec.elapsedSecs)}"
                                                        rec.active -> "REC ${formatCountdown(rec.elapsedSecs)}"
                                                        else -> "Ready (${rec.format.uppercase(Locale.US)})"
                                                    },
                                                    style = TabularStyle,
                                                    color = if (rec.active) NensColors.AccentRose else NensColors.TextSecondary,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                NensPillChip(
                                                    label = if (rec.active) "Stop" else "Start",
                                                    selected = rec.active,
                                                    accent = if (rec.active) NensColors.AccentRose else NensColors.AccentEmerald,
                                                    onClick = { onRecorderAction(if (rec.active) "stop" else "start") },
                                                )
                                                if (rec.active) {
                                                    NensPillChip(
                                                        label = if (rec.paused) "Resume" else "Pause",
                                                        selected = rec.paused,
                                                        accent = NensColors.AccentAmber,
                                                        onClick = { onRecorderAction("pause") },
                                                    )
                                                }
                                                NensPillChip(
                                                    label = "Include Nens",
                                                    selected = rec.includeNens,
                                                    accent = NensColors.AccentCyan,
                                                    onClick = { onRecorderAction("toggle_include_nens") },
                                                )
                                                NensPillChip(
                                                    label = "GIF Mode",
                                                    selected = rec.gifMode,
                                                    accent = NensColors.AccentViolet,
                                                    onClick = { onRecorderAction("toggle_gif_mode") },
                                                )
                                            }
                                        }
                                    }

                                    // 2. Focus Distraction Guard
                                    st?.focusGuard?.let { fg ->
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Shield,
                                                        contentDescription = null,
                                                        tint = when {
                                                            fg.activeNudge != null -> NensColors.AccentAmber
                                                            fg.enabled -> NensColors.AccentEmerald
                                                            else -> NensColors.TextMuted
                                                        },
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Text(
                                                        text = "Focus Distraction Guard",
                                                        color = NensColors.TextPrimary,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                }
                                                Text(
                                                    text = when {
                                                        fg.snoozed -> "Snoozed"
                                                        fg.activeNudge != null -> fg.activeNudge
                                                        fg.enabled -> "Active"
                                                        else -> "Off"
                                                    },
                                                    color = if (fg.activeNudge != null) NensColors.AccentAmber else NensColors.TextSecondary,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                NensPillChip(
                                                    label = if (fg.enabled) "Guard ON" else "Guard OFF",
                                                    selected = fg.enabled,
                                                    accent = NensColors.AccentEmerald,
                                                    onClick = { onFocusGuardAction("toggle") },
                                                )
                                                NensPillChip(
                                                    label = "Snooze 5m",
                                                    selected = fg.snoozed,
                                                    accent = NensColors.AccentAmber,
                                                    onClick = { onFocusGuardAction("snooze_5m") },
                                                )
                                            }
                                        }
                                    }

                                    // 3. Live Ticker Quick Card
                                    st?.liveTicker?.let { ticker ->
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.ShowChart,
                                                        contentDescription = null,
                                                        tint = NensColors.AccentCyan,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Column {
                                                        Text(
                                                            text = "Live Ticker · ${ticker.modeLabel}",
                                                            color = NensColors.TextPrimary,
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                        )
                                                        if (ticker.summary.isNotBlank()) {
                                                            Text(
                                                                text = ticker.summary,
                                                                style = TabularStyle,
                                                                color = NensColors.AccentEmerald,
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            ticker.items.take(3).forEach { ti ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) {
                                                        if (ti.isLive) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(6.dp)
                                                                    .clip(CircleShape)
                                                                    .background(NensColors.AccentEmerald),
                                                            )
                                                        }
                                                        Text(
                                                            text = ti.symbol,
                                                            color = NensColors.TextPrimary,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        if (ti.secondary.isNotBlank()) {
                                                            Text(
                                                                text = ti.secondary,
                                                                color = NensColors.TextMuted,
                                                                fontSize = 11.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = ti.primary,
                                                        style = TabularStyle,
                                                        color = if (ti.isLive) NensColors.AccentEmerald else NensColors.TextSecondary,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                NensPillChip(
                                                    label = "Cycle Mode",
                                                    selected = false,
                                                    accent = NensColors.AccentCyan,
                                                    onClick = { onTickerAction("cycle_mode") },
                                                )
                                                NensPillChip(
                                                    label = "Refresh",
                                                    selected = false,
                                                    accent = NensColors.AccentEmerald,
                                                    onClick = { onTickerAction("refresh") },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Active Shutdown Timer Live Countdown Banner
                    item(key = "shutdown_countdown_banner") {
                        AnimatedVisibility(
                            visible = targetShutdownMs != null && shutdownRemainingSecs > 0L,
                            enter = MotionSpecs.collapseEnter(),
                            exit = MotionSpecs.collapseExit(),
                        ) {
                            ShutdownTimerCountdownBanner(
                                remainingSecs = shutdownRemainingSecs,
                                onCancel = onCancelShutdownTimer,
                            )
                        }
                    }

                    // Clean 2x2 Remote Controls Grid (Zero Duplicates)
                    item(key = "remote_controls_grid") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                NensBentoButton(
                                    title = "App Mixer",
                                    subtitle = "${state.appVolumes.size} WASAPI app(s)",
                                    icon = Icons.Rounded.Tune,
                                    accent = NensColors.AccentCyan,
                                    enabled = cfg != null,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onSyncAppVolumes()
                                        showMixerSheet = true
                                    },
                                )
                                NensBentoButton(
                                    title = "PC Power",
                                    subtitle = if (shutdownRemainingSecs > 0L) {
                                        "Shutdown ${formatCountdown(shutdownRemainingSecs)}"
                                    } else {
                                        "Lock, Sleep, Timer"
                                    },
                                    icon = Icons.Rounded.PowerSettingsNew,
                                    accent = NensColors.AccentRose,
                                    enabled = cfg != null,
                                    modifier = Modifier.weight(1f),
                                    onClick = { showPowerSheet = true },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                NensBentoButton(
                                    title = "Screenshot PC",
                                    subtitle = "Full-res screen grab",
                                    icon = Icons.Rounded.ScreenshotMonitor,
                                    accent = NensColors.AccentEmerald,
                                    enabled = cfg != null,
                                    modifier = Modifier.weight(1f),
                                    onClick = onQuickScreenshot,
                                )
                                NensBentoButton(
                                    title = stringResource(R.string.action_webcam),
                                    subtitle = stringResource(R.string.action_webcam_sub),
                                    icon = Icons.Rounded.Videocam,
                                    accent = NensColors.AccentViolet,
                                    enabled = cfg != null,
                                    modifier = Modifier.weight(1f),
                                    onClick = onOpenWebcam,
                                )
                            }
                        }
                    }
                }
                    NensEdgeFadeOverlay()
                }
            }
        }
    }

    if (showMixerSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMixerSheet = false },
            sheetState = sheetState,
            containerColor = NensColors.CardElevated,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Per-App Volume Mixer",
                        color = NensColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    NensPillChip(
                        label = "Sync",
                        selected = true,
                        onClick = onSyncAppVolumes,
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (state.appVolumes.isEmpty()) {
                    Text(
                        text = "No active WASAPI audio sessions reported by PC.",
                        color = NensColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(state.appVolumes, key = { it.pid }) { app ->
                            AppMixerRowCard(
                                app = app,
                                onDragState = onAppDragState,
                                onCommit = { pct -> onAppVolumeCommit(app.pid, pct) },
                                onToggleMute = { onAppToggleMute(app.pid, !app.muted) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    if (showPowerSheet) {
        val options = remember {
            listOf(
                PowerOption("lock", "Lock PC", "Locks Windows session immediately", Icons.Rounded.Lock, false),
                PowerOption("monitor_off", "Display Off", "Turns off PC monitors", Icons.Rounded.DesktopAccessDisabled, false),
                PowerOption("sleep", "Sleep", "Suspends PC (Wake-on-LAN ready on S3)", Icons.Rounded.NightlightRound, false),
                PowerOption("restart", "Restart", "Reboots Windows after 1.5s", Icons.Rounded.RestartAlt, true),
                PowerOption("shutdown", "Shutdown", "Powers off Windows cleanly", Icons.Rounded.PowerSettingsNew, true),
            )
        }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPowerSheet = false },
            sheetState = sheetState,
            containerColor = NensColors.CardElevated,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "PC Power",
                    color = NensColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (targetShutdownMs != null && shutdownRemainingSecs > 0L) {
                    ShutdownTimerCountdownBanner(
                        remainingSecs = shutdownRemainingSecs,
                        onCancel = onCancelShutdownTimer,
                    )
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = NensColors.CardSurfaceHi,
                    border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = NensColors.AccentAmber,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Shutdown Timer",
                                color = NensColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(15, 30, 60).forEach { mins ->
                                NensPillChip(
                                    label = "${mins}m",
                                    selected = false,
                                    accent = NensColors.AccentAmber,
                                    onClick = { onScheduleShutdownTimer(mins) },
                                )
                            }
                            NensPillChip(
                                label = "Custom",
                                selected = false,
                                accent = NensColors.AccentCyan,
                                onClick = { showCustomShutdownDialog = true },
                            )
                        }
                    }
                }
                options.forEach { opt ->
                    NensCard(
                        containerColor = NensColors.CardSurfaceHi,
                        cornerRadius = 18.dp,
                        contentPadding = PaddingValues(14.dp),
                        onClick = {
                            showPowerSheet = false
                            pendingPowerConfirm = opt
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = opt.icon,
                                contentDescription = opt.label,
                                tint = if (opt.destructive) NensColors.AccentRose else NensColors.AccentCyan,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = opt.label,
                                    color = if (opt.destructive) NensColors.AccentRose else NensColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = opt.subtitle,
                                    color = NensColors.TextSecondary,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    pendingPowerConfirm?.let { opt ->
        NensConfirmSheet(
            title = "Confirm ${opt.label}",
            message = "${opt.subtitle}. Send '${opt.label}' command to ${cfg?.pcName ?: "your PC"}?",
            confirmLabel = opt.label,
            destructive = opt.destructive,
            onConfirm = { onPowerAction(opt.action) },
            onDismiss = { pendingPowerConfirm = null },
        )
    }

    if (showCustomShutdownDialog) {
        CustomShutdownMinutesDialog(
            onSchedule = { mins ->
                showCustomShutdownDialog = false
                onScheduleShutdownTimer(mins)
            },
            onDismiss = { showCustomShutdownDialog = false },
        )
    }
}

private fun formatCountdown(totalSecs: Long): String {
    val s = totalSecs.coerceAtLeast(0L)
    val hrs = s / 3600L
    val mins = (s % 3600L) / 60L
    val secs = s % 60L
    return if (hrs > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

@Composable
private fun ShutdownTimerCountdownBanner(
    remainingSecs: Long,
    onCancel: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = NensColors.AccentRose.copy(alpha = 0.14f),
        border = BorderStroke(0.5.dp, NensColors.AccentRose.copy(alpha = 0.28f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = NensColors.AccentRose,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Scheduled Shutdown",
                    color = NensColors.AccentRose,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                OdometerText(
                    text = formatCountdown(remainingSecs),
                    color = NensColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            val cancelInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = onCancel,
                interactionSource = cancelInteraction,
                modifier = Modifier.nensTactilePress(cancelInteraction),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NensColors.AccentRose,
                    contentColor = Color.White,
                ),
            ) {
                Text("Cancel Timer", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CustomShutdownMinutesDialog(
    onSchedule: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var minsInput by remember { mutableStateOf("45") }
    val parsed = minsInput.trim().toIntOrNull()
    val valid = parsed != null && parsed in 1..480

    val dialogScale = remember { Animatable(0.92f) }
    val dialogAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { dialogScale.animateTo(1f, MotionSpecs.ModalSpring) }
        launch { dialogAlpha.animateTo(1f, tween(180)) }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.graphicsLayer {
                val s = dialogScale.value
                scaleX = s
                scaleY = s
                alpha = dialogAlpha.value
            },
            shape = RoundedCornerShape(26.dp),
            color = NensColors.CardElevated,
            border = BorderStroke(0.5.dp, NensColors.HairlineStrong),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Custom Shutdown Timer",
                    color = NensColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Enter minutes until PC shutdown (1–480).",
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                )
                OutlinedTextField(
                    value = minsInput,
                    onValueChange = { s -> minsInput = s.filter { it.isDigit() }.take(3) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = { Text("Minutes (1-480)", color = NensColors.TextMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NensColors.AccentCyan,
                        unfocusedBorderColor = NensColors.HairlineStrong,
                        focusedTextColor = NensColors.TextPrimary,
                        unfocusedTextColor = NensColors.TextPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val cancelInt = remember { MutableInteractionSource() }
                    val scheduleInt = remember { MutableInteractionSource() }
                    Button(
                        onClick = onDismiss,
                        interactionSource = cancelInt,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .nensTactilePress(cancelInt),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.CardSurfaceHi,
                            contentColor = NensColors.TextPrimary,
                        ),
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { if (parsed != null) onSchedule(parsed) },
                        enabled = valid,
                        interactionSource = scheduleInt,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .nensTactilePress(scheduleInt, enabled = valid),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.AccentAmber,
                            contentColor = NensColors.OledBlack,
                        ),
                    ) {
                        Text("Schedule", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemMonitorCard(stats: SystemStatsSnapshot?) {
    NensCard(
        containerColor = NensColors.CardSurface,
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = NensColors.AccentCyan,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "PC System Monitor",
                        color = NensColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = if (stats != null) "Live" else "Connecting...",
                    color = if (stats != null) NensColors.AccentEmerald else NensColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatMetricColumn(
                    label = "CPU",
                    value = stats?.let { "${it.cpuPct.roundToInt()}%" } ?: "—",
                    fraction = (stats?.cpuPct ?: 0f) / 100f,
                    accent = NensColors.AccentCyan,
                    modifier = Modifier.weight(1f),
                )
                StatMetricColumn(
                    label = "GPU",
                    value = stats?.let { "${it.gpuPct.roundToInt()}%" } ?: "—",
                    fraction = (stats?.gpuPct ?: 0f) / 100f,
                    accent = NensColors.AccentViolet,
                    modifier = Modifier.weight(1f),
                )
                StatMetricColumn(
                    label = "RAM",
                    value = stats?.let { "${it.ramPct.roundToInt()}%" } ?: "—",
                    fraction = (stats?.ramPct ?: 0f) / 100f,
                    accent = NensColors.AccentEmerald,
                    modifier = Modifier.weight(1f),
                )
            }

            val ramDetail = if (stats != null && stats.ramTotalGb > 0f) {
                String.format(Locale.US, "RAM %.1f / %.1f GB", stats.ramUsedGb, stats.ramTotalGb)
            } else {
                "RAM —"
            }
            val cpuTempStr = stats?.cpuTempC?.let { "${it.roundToInt()}°C" } ?: "—"
            val gpuTempStr = stats?.gpuTempC?.let { "${it.roundToInt()}°C" } ?: "—"

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = ramDetail,
                    style = TabularStyle,
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "CPU ",
                            color = NensColors.TextMuted,
                            fontSize = 12.sp,
                        )
                        OdometerText(
                            text = cpuTempStr,
                            color = NensColors.AccentCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "·",
                        color = NensColors.TextMuted,
                        fontSize = 12.sp,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "GPU ",
                            color = NensColors.TextMuted,
                            fontSize = 12.sp,
                        )
                        OdometerText(
                            text = gpuTempStr,
                            color = NensColors.AccentViolet,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMetricColumn(
    label: String,
    value: String,
    fraction: Float,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val animatedFrac by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = MotionSpecs.SpatialSpring,
        label = "statFrac_$label",
    )
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = NensColors.SurfaceRecessed,
        border = BorderStroke(0.75.dp, NensColors.SpecularRimBrush),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = label,
                color = NensColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
            OdometerText(
                text = value,
                color = NensColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(NensColors.CardSurfaceHi),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFrac)
                        .height(3.dp)
                        .background(accent),
                )
            }
        }
    }
}

@Composable
private fun NowPlayingHeroContent(
    title: String,
    subtitle: String,
    albumArt: android.graphics.Bitmap?,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (albumArt != null) {
            Image(
                bitmap = albumArt.asImageBitmap(),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(18.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(NensColors.CardSurfaceHi),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speaker,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = NensColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = NensColors.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TransportPillButton(
    icon: ImageVector,
    contentDesc: String,
    modifier: Modifier = Modifier,
    tint: Color = NensColors.TextPrimary,
    bg: Color = NensColors.CardSurfaceHi,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .height(46.dp)
            .nensTactilePress(interactionSource = interactionSource, pressedScale = 0.93f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = if (bg == NensColors.CardSurfaceHi) BorderStroke(0.5.dp, NensColors.HairlineRim) else null,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun AppMixerRowCard(
    app: AppAudioSessionItem,
    onDragState: (Boolean) -> Unit,
    onCommit: (Int) -> Unit,
    onToggleMute: () -> Unit,
) {
    var liveVol by remember(app.pid, app.volumePct) { mutableIntStateOf(app.volumePct) }
    NensCard(
        containerColor = NensColors.CardSurfaceHi,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = app.displayName.ifBlank { app.processName },
                color = NensColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (app.muted) "Muted" else "$liveVol%",
                style = TabularStyle,
                color = if (app.muted) NensColors.AccentRose else NensColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.width(8.dp))
            NensPillChip(
                label = if (app.muted) "Unmute" else "Mute",
                selected = app.muted,
                accent = NensColors.AccentRose,
                onClick = onToggleMute,
            )
        }
        Spacer(Modifier.height(6.dp))
        // Live WASAPI VU Peak Meter hairline bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(NensColors.CardSurface),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(app.peakLevel.coerceIn(0f, 1f))
                    .height(3.dp)
                    .background(NensColors.AccentEmerald),
            )
        }
        Spacer(Modifier.height(6.dp))
        NensCapsuleSlider(
            value = liveVol,
            accentColor = if (app.muted) NensColors.AccentRose else NensColors.AccentCyan,
            onDragStateChanged = onDragState,
            onValueChangeLive = { liveVol = it },
            onValueCommit = onCommit,
        )
    }
}

@Composable
private fun SmartOfflineRemoteView(
    pcName: String,
    lastSeenText: String,
    hasMac: Boolean,
    isCellularOnly: Boolean,
    wakeInProgress: Boolean,
    wakeStatusMsg: String?,
    onWakePc: () -> Unit,
    onRetry: () -> Unit,
) {
    val pulse = rememberInfiniteTransition(label = "wakePulse")
    val glowAlpha by pulse.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(tween(1000), RepeatMode.Reverse),
        label = "wakeGlow",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        NensCard(
            containerColor = NensColors.CardSurface,
            borderColor = NensColors.AccentCyan.copy(alpha = if (wakeInProgress) glowAlpha else 0.14f),
            contentPadding = PaddingValues(24.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(NensColors.AccentCyan.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = NensColors.AccentCyan,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "$pcName is Offline",
                color = NensColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Last seen $lastSeenText",
                color = NensColors.TextSecondary,
                fontSize = 13.sp,
            )
            if (isCellularOnly) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(NensColors.AccentAmber.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "On Cellular data — Wake-on-LAN requires Wi-Fi on the same LAN as your PC (Wi-Fi wakes Sleep S3; Ethernet for Shutdown S5).",
                        color = NensColors.AccentAmber,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    )
                }
            }
            if (!wakeStatusMsg.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = wakeStatusMsg,
                    color = NensColors.AccentAmber,
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.height(20.dp))
            val wakeInt = remember { MutableInteractionSource() }
            val retryInt = remember { MutableInteractionSource() }
            Button(
                onClick = onWakePc,
                enabled = hasMac && !wakeInProgress,
                interactionSource = wakeInt,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .nensTactilePress(wakeInt, enabled = hasMac && !wakeInProgress),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NensColors.AccentCyan,
                    contentColor = NensColors.OledBlack,
                    disabledContainerColor = NensColors.CardSurfaceHi,
                    disabledContentColor = NensColors.TextMuted,
                ),
            ) {
                Text(
                    text = when {
                        !hasMac -> "No MAC Address (Re-Pair Once)"
                        wakeInProgress -> "Waking $pcName..."
                        else -> "Wake PC (Start)"
                    },
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onRetry,
                interactionSource = retryInt,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .nensTactilePress(retryInt),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NensColors.CardSurfaceHi,
                    contentColor = NensColors.TextPrimary,
                ),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Retry Now", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
