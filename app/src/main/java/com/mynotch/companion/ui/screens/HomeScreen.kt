package com.mynotch.companion.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mynotch.companion.NetworkHelper
import com.mynotch.companion.PairedPcConfig
import com.mynotch.companion.QueuedTransferItem
import com.mynotch.companion.QueuedTransferStatus
import com.mynotch.companion.R
import com.mynotch.companion.TransferRecord
import com.mynotch.companion.ui.components.NensBentoButton
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensIconButton
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.components.NensShimmerBox
import com.mynotch.companion.ui.components.NensStatusPill
import com.mynotch.companion.ui.components.OdometerText
import com.mynotch.companion.ui.theme.MotionSpecs
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.TabularStyle
import com.mynotch.companion.ui.theme.nensTactilePress
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: NensUiState,
    onRefresh: () -> Unit,
    onScanQr: () -> Unit,
    onSwitchPc: (PairedPcConfig) -> Unit,
    onPing: () -> Unit,
    onOpenRemoteTab: () -> Unit,
    onMediaAction: (String) -> Unit,
    onOpenPcFiles: () -> Unit,
    onOpenClipboardHistory: () -> Unit,
    onOpenFocusMixer: () -> Unit,
    onOpenNotes: () -> Unit,
    onFocusToggleTimer: () -> Unit,
    onFocusToggleDnd: () -> Unit,
    onScanDocument: () -> Unit,
    onOpenWebcam: () -> Unit,
    onOpenVoiceMemo: () -> Unit,
    onQuickScreenshot: () -> Unit,
    onSendFiles: () -> Unit,
    onPushClipboard: () -> Unit,
    onOpenTrackpadActivity: () -> Unit,
    onOpenTransfer: (TransferRecord) -> Unit,
    loadTransferThumb: suspend (TransferRecord) -> Bitmap?,
    onCancelQueuedTransfer: (String) -> Unit,
    onRetryQueuedTransfer: (String) -> Unit,
    onClearFinishedTransfers: () -> Unit,
    onSaveScreenshot: (Bitmap, String) -> Unit,
    onShareScreenshot: (Bitmap) -> Unit,
    onDismissScreenshot: () -> Unit,
) {
    val cfg = state.pairedPc
    val paired = cfg != null
    val st = state.remoteStatus

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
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
                            text = "Nens",
                            color = NensColors.TextPrimary,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.7).sp,
                        )
                        if (paired) {
                            var showPcMenu by remember { mutableStateOf(false) }
                            val pcChipInteraction = remember { MutableInteractionSource() }
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = NensColors.CardSurfaceHi,
                                    border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                                    modifier = Modifier
                                        .nensTactilePress(pcChipInteraction, pressedScale = 0.94f)
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable(
                                            interactionSource = pcChipInteraction,
                                            indication = null,
                                        ) { showPcMenu = true },
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = cfg?.pcName ?: "PC",
                                            color = NensColors.AccentCyan,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.width(2.dp))
                                        Icon(
                                            imageVector = Icons.Rounded.ExpandMore,
                                            contentDescription = "Switch PC",
                                            tint = NensColors.AccentCyan,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showPcMenu,
                                    onDismissRequest = { showPcMenu = false },
                                    containerColor = NensColors.CardSurfaceHi,
                                ) {
                                    state.pairedPcs.forEach { pc ->
                                        val isCur = pc.token == cfg?.token
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = pc.pcName,
                                                    color = if (isCur) NensColors.AccentCyan else NensColors.TextPrimary,
                                                    fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                                                )
                                            },
                                            trailingIcon = if (isCur) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = NensColors.AccentCyan,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            } else null,
                                            onClick = {
                                                showPcMenu = false
                                                onSwitchPc(pc)
                                            },
                                        )
                                    }
                                    HorizontalDivider(color = NensColors.HairlineRim)
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "+ Pair Another PC",
                                                color = NensColors.AccentEmerald,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        },
                                        onClick = {
                                            showPcMenu = false
                                            onScanQr()
                                        },
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Not paired with a Windows PC",
                                color = NensColors.TextSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NensStatusPill(
                            isPaired = paired,
                            isOnline = state.isOnline,
                            routeLabel = state.routeLabel,
                            encV2Active = state.encV2Active,
                            strictEncryption = state.settings.strictEncryption,
                        )
                        NensIconButton(
                            icon = Icons.Rounded.QrCodeScanner,
                            contentDescription = if (paired) "Re-Pair QR" else "Scan QR",
                            tint = NensColors.AccentCyan,
                            onClick = onScanQr,
                        )
                    }
                }
            }

            if (!paired) {
                item {
                    NensCard(containerColor = NensColors.CardSurface) {
                        Text(
                            text = "Pair Your Windows PC",
                            color = NensColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Open Nens Settings -> Phone Drop on Windows and scan the one-time 256-bit QR code to unlock encrypted Remote, Trackpad, and File Continuity.",
                            color = NensColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                        Spacer(Modifier.height(14.dp))
                        val pairInteraction = remember { MutableInteractionSource() }
                        Button(
                            onClick = onScanQr,
                            interactionSource = pairInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .nensTactilePress(pairInteraction),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NensColors.AccentCyan,
                                contentColor = NensColors.OledBlack,
                            ),
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.home_scan_qr_pair), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                // Hero Bento Row: Connection / Battery + Live Mini Media
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        NensCard(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Connection",
                                    color = NensColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (st?.hasBattery == true) {
                                    val batColor = if (!st.batteryCharging && st.batteryPct < 20) {
                                        NensColors.AccentRose
                                    } else {
                                        NensColors.AccentEmerald
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (st.batteryCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                                            contentDescription = "PC Battery",
                                            tint = batColor,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        OdometerText(
                                            text = "${st.batteryPct}%",
                                            color = batColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = state.routeLabel,
                                color = NensColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "LAN ${cfg!!.pcLanIp.ifBlank { "—" }}:${cfg.pcPort}",
                                style = TabularStyle,
                                color = NensColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Phone ",
                                    color = NensColors.TextMuted,
                                    fontSize = 11.sp,
                                )
                                OdometerText(
                                    text = state.phoneBatteryPct?.let { "$it%" } ?: "—",
                                    color = NensColors.TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Normal,
                                )
                                Text(
                                    text = " · ${if (state.usbPlugged) "USB" else state.localIps.lanIp.ifBlank { "Wi-Fi" }}",
                                    color = NensColors.TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                NensPillChip(
                                    label = "Ping PC",
                                    selected = state.isOnline,
                                    accent = NensColors.AccentCyan,
                                    onClick = onPing,
                                )
                                if (st != null && state.isOnline) {
                                    OdometerText(
                                        text = "${st.latencyMs}ms",
                                        color = NensColors.AccentCyan,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        val activeSession = st?.sessions?.firstOrNull { it.sessionId == state.selectedSessionId }
                            ?: st?.sessions?.firstOrNull { it.isActive }
                            ?: st?.sessions?.firstOrNull()
                        val trackTitle = activeSession?.title?.takeIf { it.isNotBlank() }
                            ?: st?.trackTitle?.takeIf { it.isNotBlank() }
                        val trackArtist = activeSession?.artist?.takeIf { it.isNotBlank() }
                            ?: st?.trackArtist.orEmpty()
                        val playing = activeSession?.isPlaying ?: (st?.isPlaying == true)
                        val hasMedia = trackTitle != null && (st?.hasMedia == true || activeSession != null)
                        val rgb = st?.ambientRgb
                        val glowColor = if (rgb != null && rgb.size >= 3 && hasMedia) {
                            Color(rgb[0].coerceIn(40, 255), rgb[1].coerceIn(40, 255), rgb[2].coerceIn(40, 255))
                        } else {
                            NensColors.AccentCyan
                        }

                        NensCard(
                            modifier = Modifier.weight(1f),
                            containerColor = NensColors.CardSurface,
                            contentPadding = PaddingValues(14.dp),
                            onClick = onOpenRemoteTab,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(glowColor.copy(alpha = 0.22f), Color.Transparent),
                                        )
                                    ),
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        if (state.albumArt != null) {
                                            Image(
                                                bitmap = state.albumArt.asImageBitmap(),
                                                contentDescription = "Album Art",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(RoundedCornerShape(12.dp)),
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(NensColors.CardSurfaceHi),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = null,
                                                    tint = NensColors.AccentCyan,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = trackTitle ?: "No PC Media",
                                                color = NensColors.TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = if (hasMedia) {
                                                    trackArtist.ifBlank { if (playing) "Playing" else "Paused" }
                                                } else {
                                                    "Tap for Remote"
                                                },
                                                color = NensColors.TextSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        val playInteraction = remember { MutableInteractionSource() }
                                        val nextInteraction = remember { MutableInteractionSource() }
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = NensColors.CardSurfaceHi,
                                            border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(34.dp)
                                                .nensTactilePress(playInteraction, pressedScale = 0.93f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(
                                                    interactionSource = playInteraction,
                                                    indication = null,
                                                ) { onMediaAction("play_pause") },
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                    contentDescription = "Play Pause",
                                                    tint = NensColors.TextPrimary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = NensColors.CardSurfaceHi,
                                            border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                                            modifier = Modifier
                                                .width(42.dp)
                                                .height(34.dp)
                                                .nensTactilePress(nextInteraction, pressedScale = 0.92f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(
                                                    interactionSource = nextInteraction,
                                                    indication = null,
                                                ) { onMediaAction("next") },
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.SkipNext,
                                                    contentDescription = "Next Track",
                                                    tint = NensColors.TextPrimary,
                                                    modifier = Modifier.size(18.dp),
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

            val focus = state.focusStatus
            if (paired && focus != null && (focus.timerRunning || focus.paused || focus.deepFocus)) {
                item(key = "live_focus_sync_card") {
                    var liveSecs by remember(focus.remainingSecs, focus.timerRunning, focus.paused, focus.mode, focus.updatedAtMs) {
                        mutableIntStateOf(focus.remainingSecs)
                    }
                    LaunchedEffect(focus.remainingSecs, focus.timerRunning, focus.paused, focus.mode, focus.updatedAtMs) {
                        if (focus.timerRunning && !focus.paused) {
                            while (true) {
                                delay(1_000L)
                                liveSecs = if (focus.mode == "stopwatch") {
                                    liveSecs + 1
                                } else {
                                    (liveSecs - 1).coerceAtLeast(0)
                                }
                            }
                        }
                    }
                    val mm = liveSecs / 60
                    val ss = liveSecs % 60
                    val modeName = when (focus.mode) {
                        "timer" -> "Timer"
                        "stopwatch" -> "Stopwatch"
                        else -> if (focus.isBreak) "Break" else "Pomodoro"
                    }
                    val statusTag = when {
                        focus.timerRunning && !focus.paused -> "Running"
                        focus.paused -> "Paused"
                        else -> "Active"
                    }
                    val presetPart = focus.presetLabel.ifBlank { focus.preset }.takeIf { it.isNotBlank() }
                    val accent = if (focus.isBreak) NensColors.AccentEmerald else NensColors.AccentViolet

                    NensCard(
                        modifier = Modifier.animateItem(),
                        borderColor = accent.copy(alpha = 0.22f),
                        contentPadding = PaddingValues(14.dp),
                        onClick = onOpenFocusMixer,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "$modeName · $statusTag",
                                        color = accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (presetPart != null) {
                                        Text(
                                            text = "· $presetPart",
                                            color = NensColors.TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                OdometerText(
                                    text = String.format(Locale.US, "%02d:%02d", mm, ss),
                                    color = NensColors.TextPrimary,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.5).sp,
                                )
                            }
                            NensPillChip(
                                label = if (focus.deepFocus) "DND ON" else "DND",
                                selected = focus.deepFocus,
                                accent = NensColors.AccentEmerald,
                                onClick = onFocusToggleDnd,
                            )
                            val focusPlayInteraction = remember { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = accent.copy(alpha = 0.16f),
                                border = BorderStroke(0.5.dp, accent.copy(alpha = 0.30f)),
                                modifier = Modifier
                                    .size(40.dp)
                                    .nensTactilePress(focusPlayInteraction, pressedScale = 0.92f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(
                                        interactionSource = focusPlayInteraction,
                                        indication = null,
                                        onClick = onFocusToggleTimer,
                                    ),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (focus.timerRunning && !focus.paused) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (focus.timerRunning && !focus.paused) "Pause Focus" else "Start Focus",
                                        tint = accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.home_quick_actions),
                    color = NensColors.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NensBentoButton(
                            title = stringResource(R.string.action_pc_files),
                            subtitle = stringResource(R.string.action_pc_files_sub),
                            icon = Icons.Rounded.FolderOpen,
                            accent = NensColors.AccentCyan,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenPcFiles,
                        )
                        NensBentoButton(
                            title = stringResource(R.string.action_clipboard),
                            subtitle = stringResource(R.string.action_clipboard_sub),
                            icon = Icons.Rounded.ContentPaste,
                            accent = NensColors.AccentEmerald,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenClipboardHistory,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val focusSub = state.focusStatus?.let { fs ->
                            val mm = fs.remainingSecs / 60
                            val ss = fs.remainingSecs % 60
                            val tStr = String.format(Locale.US, "%02d:%02d", mm, ss)
                            when {
                                fs.timerRunning && !fs.paused -> "Running · $tStr"
                                fs.paused -> "Paused · $tStr"
                                fs.deepFocus -> "Deep Focus · $tStr"
                                else -> null
                            }
                        } ?: stringResource(R.string.action_focus_mixer_sub)
                        NensBentoButton(
                            title = stringResource(R.string.action_focus_mixer),
                            subtitle = focusSub,
                            icon = Icons.Rounded.SelfImprovement,
                            accent = NensColors.AccentViolet,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenFocusMixer,
                        )
                        NensBentoButton(
                            title = stringResource(R.string.action_notes),
                            subtitle = stringResource(R.string.action_notes_sub),
                            icon = Icons.Rounded.EditNote,
                            accent = NensColors.AccentAmber,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenNotes,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NensBentoButton(
                            title = stringResource(R.string.action_scan_doc),
                            subtitle = stringResource(R.string.action_scan_doc_sub),
                            icon = Icons.Rounded.DocumentScanner,
                            accent = NensColors.AccentAmber,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onScanDocument,
                        )
                        NensBentoButton(
                            title = stringResource(R.string.action_webcam),
                            subtitle = stringResource(R.string.action_webcam_sub),
                            icon = Icons.Rounded.Videocam,
                            accent = NensColors.AccentCyan,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenWebcam,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NensBentoButton(
                            title = stringResource(R.string.action_voice_memo),
                            subtitle = stringResource(R.string.action_voice_memo_sub),
                            icon = Icons.Rounded.Mic,
                            accent = NensColors.AccentRose,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenVoiceMemo,
                        )
                        NensBentoButton(
                            title = stringResource(R.string.action_screenshot),
                            subtitle = stringResource(R.string.action_screenshot_sub),
                            icon = Icons.Rounded.ScreenshotMonitor,
                            accent = NensColors.AccentEmerald,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onQuickScreenshot,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NensBentoButton(
                            title = stringResource(R.string.action_send_files),
                            subtitle = stringResource(R.string.action_send_files_sub),
                            icon = Icons.Rounded.UploadFile,
                            accent = NensColors.AccentCyan,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onSendFiles,
                        )
                        NensBentoButton(
                            title = stringResource(R.string.action_push_clip),
                            subtitle = stringResource(R.string.action_push_clip_sub),
                            icon = Icons.Rounded.ContentCopy,
                            accent = NensColors.AccentAmber,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onPushClipboard,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NensBentoButton(
                            title = stringResource(R.string.action_live_pad),
                            subtitle = stringResource(R.string.action_live_pad_sub),
                            icon = Icons.Rounded.TouchApp,
                            accent = NensColors.AccentViolet,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenTrackpadActivity,
                        )
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

            if (state.transferQueue.isNotEmpty()) {
                val hasFinished = state.transferQueue.any {
                    it.status == QueuedTransferStatus.COMPLETED ||
                        it.status == QueuedTransferStatus.CANCELLED ||
                        it.status == QueuedTransferStatus.FAILED
                }
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Transfer Queue",
                            color = NensColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (hasFinished) {
                            NensPillChip(
                                label = stringResource(R.string.home_clear),
                                selected = false,
                                accent = NensColors.TextSecondary,
                                onClick = onClearFinishedTransfers,
                            )
                        }
                    }
                }
                items(
                    items = state.transferQueue,
                    key = { "q_${it.id}" },
                ) { qItem ->
                    TransferQueueRow(
                        item = qItem,
                        modifier = Modifier.animateItem(),
                        onCancel = { onCancelQueuedTransfer(qItem.id) },
                        onRetry = { onRetryQueuedTransfer(qItem.id) },
                    )
                }
            }

            item {
                Text(
                    text = "Recent Transfers",
                    color = NensColors.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                )
            }

            if (state.recentTransfers.isEmpty()) {
                item {
                    NensCard(contentPadding = PaddingValues(16.dp)) {
                        Text(
                            text = "No transfers yet.",
                            color = NensColors.TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }
            } else {
                items(
                    items = state.recentTransfers.take(15),
                    key = { "${it.timestampMs}_${it.fileName}" },
                ) { rec ->
                    RecentTransferRow(
                        rec = rec,
                        modifier = Modifier.animateItem(),
                        loadThumb = loadTransferThumb,
                        onClick = { onOpenTransfer(rec) },
                    )
                }
            }
        }
    }

    val preview = state.screenshotPreview
    if (preview != null) {
        val (bmp, pcName, route) = preview
        val dialogScale = remember(preview) { Animatable(0.92f) }
        val dialogAlpha = remember(preview) { Animatable(0f) }
        LaunchedEffect(preview) {
            launch { dialogScale.animateTo(1f, MotionSpecs.ModalSpring) }
            launch { dialogAlpha.animateTo(1f, tween(180)) }
        }
        Dialog(onDismissRequest = onDismissScreenshot) {
            NensCard(
                modifier = Modifier.graphicsLayer {
                    val s = dialogScale.value
                    scaleX = s
                    scaleY = s
                    alpha = dialogAlpha.value
                },
                cornerRadius = 26.dp,
                containerColor = NensColors.CardElevated,
                borderColor = NensColors.HairlineStrong,
                contentPadding = PaddingValues(18.dp),
            ) {
                Text(
                    text = "PC Screenshot",
                    color = NensColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "$pcName · ${bmp.width}×${bmp.height} · via $route",
                    style = TabularStyle,
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(12.dp))
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PC Screenshot",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NensColors.OledBlack),
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val saveInt = remember { MutableInteractionSource() }
                    val shareInt = remember { MutableInteractionSource() }
                    val closeInt = remember { MutableInteractionSource() }
                    Button(
                        onClick = { onSaveScreenshot(bmp, pcName) },
                        interactionSource = saveInt,
                        modifier = Modifier
                            .weight(1f)
                            .nensTactilePress(saveInt),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.AccentEmerald,
                            contentColor = NensColors.OledBlack,
                        ),
                    ) {
                        Text(stringResource(R.string.home_save), fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onShareScreenshot(bmp) },
                        interactionSource = shareInt,
                        modifier = Modifier
                            .weight(1f)
                            .nensTactilePress(shareInt),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.AccentCyan,
                            contentColor = NensColors.OledBlack,
                        ),
                    ) {
                        Text(stringResource(R.string.home_share), fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onDismissScreenshot,
                        interactionSource = closeInt,
                        modifier = Modifier.nensTactilePress(closeInt),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.CardSurfaceHi,
                            contentColor = NensColors.TextPrimary,
                        ),
                    ) {
                        Text(stringResource(R.string.home_close))
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentTransferRow(
    rec: TransferRecord,
    modifier: Modifier = Modifier,
    loadThumb: suspend (TransferRecord) -> Bitmap?,
    onClick: () -> Unit,
) {
    var thumb by remember(rec.uriString, rec.timestampMs) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(rec.uriString, rec.timestampMs) { mutableStateOf(!rec.uriString.isNullOrBlank()) }

    LaunchedEffect(rec.uriString, rec.timestampMs) {
        if (!rec.uriString.isNullOrBlank()) {
            thumb = loadThumb(rec)
        }
        loading = false
    }

    val isIncoming = rec.direction.startsWith("PC")
    val timeStr = remember(rec.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(rec.timestampMs))
    }

    NensCard(
        modifier = modifier,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(12.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NensColors.CardSurfaceHi),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    thumb != null -> Image(
                        bitmap = thumb!!.asImageBitmap(),
                        contentDescription = rec.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    loading -> NensShimmerBox(modifier = Modifier.fillMaxSize(), cornerRadius = 12.dp)
                    else -> Icon(
                        imageVector = if (isIncoming) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                        contentDescription = rec.direction,
                        tint = if (isIncoming) NensColors.AccentEmerald else NensColors.AccentCyan,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = rec.fileName,
                    color = NensColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${rec.direction} · ${NetworkHelper.formatBytes(rec.bytes)} · ${rec.route} · $timeStr",
                    style = TabularStyle,
                    color = NensColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TransferQueueRow(
    item: QueuedTransferItem,
    modifier: Modifier = Modifier,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    val total = item.totalBytes.coerceAtLeast(1L)
    val frac = if (item.status == QueuedTransferStatus.COMPLETED) {
        1f
    } else if (item.totalBytes > 0L) {
        (item.bytesSent.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val pct = (frac * 100f).toInt().coerceIn(0, 100)
    val accent = when (item.status) {
        QueuedTransferStatus.UPLOADING -> NensColors.AccentCyan
        QueuedTransferStatus.WAITING_RETRY -> NensColors.AccentAmber
        QueuedTransferStatus.COMPLETED -> NensColors.AccentEmerald
        QueuedTransferStatus.FAILED -> NensColors.AccentRose
        QueuedTransferStatus.QUEUED, QueuedTransferStatus.CANCELLED -> NensColors.TextSecondary
    }
    val statusText = when (item.status) {
        QueuedTransferStatus.QUEUED -> "Queued"
        QueuedTransferStatus.UPLOADING -> "${item.routeLabel} · ${NetworkHelper.formatBytes(item.bytesSent)}/${NetworkHelper.formatBytes(item.totalBytes)}"
        QueuedTransferStatus.WAITING_RETRY -> item.routeLabel
        QueuedTransferStatus.COMPLETED -> "Sent · ${item.routeLabel} (${NetworkHelper.formatBytes(item.bytesSent)})"
        QueuedTransferStatus.FAILED -> item.errorMsg ?: "Transfer failed"
        QueuedTransferStatus.CANCELLED -> "Cancelled"
    }

    NensCard(
        modifier = modifier,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.fileName,
                        color = NensColors.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (item.status == QueuedTransferStatus.UPLOADING) {
                            OdometerText(
                                text = "$pct%",
                                color = accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = statusText,
                            style = TabularStyle,
                            color = accent,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (item.status == QueuedTransferStatus.FAILED) {
                    IconButton(onClick = onRetry, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Retry transfer",
                            tint = NensColors.AccentCyan,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (item.status == QueuedTransferStatus.QUEUED ||
                    item.status == QueuedTransferStatus.UPLOADING ||
                    item.status == QueuedTransferStatus.WAITING_RETRY
                ) {
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cancel transfer",
                            tint = NensColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            if (item.status == QueuedTransferStatus.UPLOADING ||
                item.status == QueuedTransferStatus.WAITING_RETRY ||
                item.status == QueuedTransferStatus.COMPLETED
            ) {
                LinearProgressIndicator(
                    progress = { frac },
                    color = accent,
                    trackColor = NensColors.CardSurfaceHi,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp)),
                )
            }
        }
    }
}
