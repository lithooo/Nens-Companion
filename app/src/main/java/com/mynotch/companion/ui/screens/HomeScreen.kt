package com.mynotch.companion.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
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
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mynotch.companion.ConnectionRoutePref
import com.mynotch.companion.HapticHelper
import com.mynotch.companion.NetworkHelper
import com.mynotch.companion.PinnedSnippet
import com.mynotch.companion.QueuedTransferItem
import com.mynotch.companion.QueuedTransferStatus
import com.mynotch.companion.R
import com.mynotch.companion.TransferRecord
import com.mynotch.companion.ui.components.NensBentoButton
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensEdgeFadeOverlay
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: NensUiState,
    onRefresh: () -> Unit,
    onScanQr: () -> Unit,
    onOpenPcSheet: () -> Unit,
    onOpenRouteSheet: () -> Unit,
    onSelectRecommendedRoute: (ConnectionRoutePref) -> Unit,
    onDismissRouteRecommendation: () -> Unit,
    onPing: () -> Unit,
    onOpenRemoteTab: () -> Unit,
    onMediaAction: (String) -> Unit,
    onOpenPcFiles: () -> Unit,
    onOpenClipboardHistory: () -> Unit,
    onOpenFocusMixer: () -> Unit,
    onOpenNotes: () -> Unit,
    onFocusToggleTimer: () -> Unit,
    onFocusToggleDnd: () -> Unit,
    onFocusGuardAction: (String) -> Unit = {},
    onScanDocument: () -> Unit,
    onOpenVoiceMemo: () -> Unit,
    onSendFiles: () -> Unit,
    onPushClipboard: () -> Unit,
    onOpenTransfer: (TransferRecord) -> Unit,
    loadTransferThumb: suspend (TransferRecord) -> Bitmap?,
    onCancelQueuedTransfer: (String) -> Unit,
    onRetryQueuedTransfer: (String) -> Unit,
    onClearFinishedTransfers: () -> Unit,
    onCopySnippet: (PinnedSnippet) -> Unit = {},
    onAddSnippet: (String) -> Unit = {},
    onPushSnippet: (PinnedSnippet) -> Unit = {},
    onRemoveSnippet: (PinnedSnippet) -> Unit = {},
    onRemoveTransfer: (TransferRecord) -> Unit = {},
) {
    val cfg = state.pairedPc
    val paired = cfg != null
    val st = state.remoteStatus
    var transferFilter by remember { mutableStateOf("All") }
    var showAddSnippetDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack),
    ) {
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            // 1. Clean Header Bar: Nens + LITHO ▾ PC Selector Pill + AES v2 Badge + QR
            item {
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
                        Text(
                            text = stringResource(R.string.home_title),
                            color = NensColors.TextPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.65).sp,
                        )
                        if (paired) {
                            val pcChipInteraction = remember { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = NensColors.SurfaceRecessed,
                                border = BorderStroke(0.75.dp, NensColors.SpecularRimBrush),
                                modifier = Modifier
                                    .nensTactilePress(pcChipInteraction, pressedScale = 0.94f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(
                                        interactionSource = pcChipInteraction,
                                        indication = null,
                                        onClick = onOpenPcSheet,
                                    ),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (state.isOnline) NensColors.AccentEmerald else NensColors.AccentAmber),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = cfg?.pcName ?: "PC",
                                        color = NensColors.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.ExpandMore,
                                        contentDescription = "Switch PC",
                                        tint = NensColors.TextSecondary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NensStatusPill(
                            isPaired = paired,
                            isOnline = state.isOnline,
                            routeLabel = state.routeLabel,
                            encV2Active = state.encV2Active,
                            strictEncryption = state.settings.strictEncryption,
                            reconnecting = state.reconnecting,
                        )
                        NensIconButton(
                            icon = Icons.Rounded.QrCodeScanner,
                            contentDescription = if (paired) "Pair Another PC" else "Scan QR",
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
                // OLED Shimmer Skeleton while fetching initial PC status
                if (!state.initialLoadDone && st == null) {
                    item(key = "home_status_shimmer") {
                        NensShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp),
                            cornerRadius = 24.dp,
                        )
                    }
                }
                // Smart Route Failure Recommendation Banner
                item(key = "route_recommendation_banner") {
                    val rec = state.routeRecommendation
                    AnimatedVisibility(
                        visible = rec != null,
                        enter = MotionSpecs.collapseEnter(),
                        exit = MotionSpecs.collapseExit(),
                    ) {
                        if (rec != null) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = NensColors.AccentAmber.copy(alpha = 0.12f),
                                border = BorderStroke(0.5.dp, NensColors.AccentAmber.copy(alpha = 0.34f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = NensColors.AccentAmber,
                                            modifier = Modifier
                                                .padding(top = 1.dp)
                                                .size(18.dp),
                                        )
                                        Text(
                                            text = rec.bannerText,
                                            color = NensColors.TextPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            lineHeight = 17.sp,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = onDismissRouteRecommendation,
                                            modifier = Modifier.size(24.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Dismiss",
                                                tint = NensColors.TextSecondary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                    rec.recommendedRoute?.let { targetRoute ->
                                        val switchInt = remember { MutableInteractionSource() }
                                        Button(
                                            onClick = { onSelectRecommendedRoute(targetRoute) },
                                            interactionSource = switchInt,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(40.dp)
                                                .nensTactilePress(switchInt),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = NensColors.AccentAmber,
                                                contentColor = NensColors.OledBlack,
                                            ),
                                        ) {
                                            Text(
                                                text = "Switch to ${targetRoute.displayLabel}" +
                                                    (rec.recommendedLatencyMs?.let { " (${it}ms)" } ?: ""),
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Full-Width Hero Connection & Route Card
                item(key = "hero_connection_card") {
                    val activeRouteDisplay = when {
                        state.isOnline -> state.routeLabel
                            .removePrefix("Connected · ")
                            .replace(Regex("""\s*\(\d+\s*ms\)"""), "")
                            .trim()
                        state.preferredRoute != ConnectionRoutePref.AUTO -> "${state.preferredRoute.displayLabel} (Offline)"
                        else -> state.routeLabel
                    }
                    val routeAccent = when {
                        !state.isOnline -> NensColors.AccentRose
                        activeRouteDisplay.contains("Cloudflare", ignoreCase = true) -> NensColors.AccentViolet
                        activeRouteDisplay.contains("Tailscale", ignoreCase = true) -> NensColors.AccentCyan
                        else -> NensColors.AccentEmerald
                    }
                    NensCard(
                        containerColor = NensColors.CardSurface,
                        cornerRadius = 24.dp,
                        contentPadding = PaddingValues(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val routePillInt = remember { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = routeAccent.copy(alpha = 0.13f),
                                border = BorderStroke(0.5.dp, routeAccent.copy(alpha = 0.30f)),
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .nensTactilePress(routePillInt, pressedScale = 0.95f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(
                                        interactionSource = routePillInt,
                                        indication = null,
                                        onClick = onOpenRouteSheet,
                                    ),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Wifi,
                                        contentDescription = "Route",
                                        tint = routeAccent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = activeRouteDisplay,
                                        color = NensColors.TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (st != null && state.isOnline) {
                                        Text(
                                            text = " · ",
                                            color = NensColors.TextSecondary,
                                            fontSize = 12.sp,
                                        )
                                        OdometerText(
                                            text = "${st.latencyMs}ms",
                                            color = routeAccent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    Spacer(Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.ExpandMore,
                                        contentDescription = "Change Route",
                                        tint = NensColors.TextSecondary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }

                            Spacer(Modifier.width(8.dp))

                            NensPillChip(
                                label = "Ping",
                                selected = state.isOnline,
                                accent = NensColors.AccentCyan,
                                onClick = onPing,
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = if (state.preferredRoute == ConnectionRoutePref.AUTO) {
                                        "Auto Route · ${cfg!!.pcLanIp.ifBlank { cfg.pcTailscaleIp.ifBlank { "Tunnel" } }}"
                                    } else {
                                        "Pinned: ${state.preferredRoute.displayLabel}"
                                    },
                                    style = TabularStyle,
                                    color = NensColors.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Phone ",
                                        color = NensColors.TextMuted,
                                        fontSize = 11.5.sp,
                                    )
                                    OdometerText(
                                        text = state.phoneBatteryPct?.let { "$it%" } ?: "—",
                                        color = NensColors.TextSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = " · ${if (state.usbPlugged) "USB" else state.localIps.lanIp.ifBlank { "Wi-Fi" }}",
                                        style = TabularStyle,
                                        color = NensColors.TextMuted,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            if (st?.hasBattery == true) {
                                val bh = st.batteryHealth
                                val batPct = bh?.percent ?: st.batteryPct
                                val batChg = bh?.isCharging ?: st.batteryCharging
                                val batColor = when {
                                    bh?.activeAlert != null -> NensColors.AccentAmber
                                    !batChg && batPct <= 20 -> NensColors.AccentRose
                                    batChg && batPct >= 80 && bh?.alert80Enabled == true -> NensColors.AccentAmber
                                    else -> NensColors.AccentEmerald
                                }
                                val wattsStr = bh?.watts?.takeIf { it > 0.1f }?.let {
                                    String.format(Locale.US, "%.1fW", it)
                                }
                                val remStr = bh?.remainingMinutes?.takeIf { it > 0 }?.let { mins ->
                                    if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = batColor.copy(alpha = 0.12f),
                                        border = BorderStroke(0.5.dp, batColor.copy(alpha = 0.25f)),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (batChg) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                                                contentDescription = "PC Battery",
                                                tint = batColor,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(Modifier.width(3.dp))
                                            OdometerText(
                                                text = "$batPct%",
                                                color = batColor,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            if (wattsStr != null) {
                                                Spacer(Modifier.width(5.dp))
                                                Text(
                                                    text = wattsStr,
                                                    style = TabularStyle,
                                                    color = batColor.copy(alpha = 0.9f),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }
                                    }
                                    if (remStr != null || bh?.activeAlert != null) {
                                        Text(
                                            text = listOfNotNull(
                                                remStr?.let { "~$it" },
                                                if (bh?.activeAlert != null) "Health Alert" else null,
                                            ).joinToString(" · "),
                                            style = TabularStyle,
                                            color = if (bh?.activeAlert != null) NensColors.AccentAmber else NensColors.TextMuted,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Optional Full-Width Compact Now Playing Strip (shown only when media is active)
                val activeSession = st?.sessions?.firstOrNull { it.sessionId == state.selectedSessionId }
                    ?: st?.sessions?.firstOrNull { it.isActive }
                    ?: st?.sessions?.firstOrNull()
                val trackTitle = activeSession?.title?.takeIf { it.isNotBlank() }
                    ?: st?.trackTitle?.takeIf { it.isNotBlank() }
                val trackArtist = activeSession?.artist?.takeIf { it.isNotBlank() }
                    ?: st?.trackArtist.orEmpty()
                val playing = activeSession?.isPlaying ?: (st?.isPlaying == true)
                val hasMedia = trackTitle != null && (st?.hasMedia == true || activeSession != null)

                if (hasMedia && state.isOnline) {
                    item(key = "home_compact_media_pill") {
                        NensCard(
                            containerColor = NensColors.CardSurface,
                            cornerRadius = 20.dp,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            onClick = onOpenRemoteTab,
                        ) {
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
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp)),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(NensColors.CardSurfaceHi),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = NensColors.AccentCyan,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = trackTitle ?: "",
                                        color = NensColors.TextPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = trackArtist.ifBlank { if (playing) "Playing on PC" else "Paused" },
                                        color = NensColors.TextSecondary,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                NensIconButton(
                                    icon = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "Play Pause",
                                    size = 34.dp,
                                    iconSize = 18.dp,
                                    cornerRadius = 11.dp,
                                    onClick = { onMediaAction("play_pause") },
                                )
                                NensIconButton(
                                    icon = Icons.Rounded.SkipNext,
                                    contentDescription = "Next Track",
                                    size = 34.dp,
                                    iconSize = 18.dp,
                                    cornerRadius = 11.dp,
                                    onClick = { onMediaAction("next") },
                                )
                            }
                        }
                    }
                }
            }

            // Live Focus Sync Card (when active)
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
                            val fg = st?.focusGuard
                            if (fg != null && (fg.enabled || fg.activeNudge != null || fg.snoozed)) {
                                NensPillChip(
                                    label = when {
                                        fg.snoozed -> "Snoozed"
                                        fg.activeNudge != null -> "Snooze 5m"
                                        else -> "Guard"
                                    },
                                    selected = fg.enabled && !fg.snoozed,
                                    accent = if (fg.activeNudge != null) NensColors.AccentAmber else NensColors.AccentCyan,
                                    onClick = {
                                        onFocusGuardAction(if (fg.activeNudge != null) "snooze_5m" else "toggle")
                                    },
                                )
                            }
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

            // 4. Clean 2x2 Quick-Action Grid (1-Tap Actions, zero horizontal scrolling)
            item(key = "quick_action_pills") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CompactQuickActionPill(
                            label = stringResource(R.string.action_send_files),
                            icon = Icons.Rounded.UploadFile,
                            accent = NensColors.AccentCyan,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onSendFiles,
                        )
                        CompactQuickActionPill(
                            label = stringResource(R.string.action_push_clip),
                            icon = Icons.Rounded.ContentCopy,
                            accent = NensColors.AccentAmber,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onPushClipboard,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CompactQuickActionPill(
                            label = stringResource(R.string.action_voice_memo),
                            icon = Icons.Rounded.Mic,
                            accent = NensColors.AccentRose,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenVoiceMemo,
                        )
                        CompactQuickActionPill(
                            label = stringResource(R.string.action_scan_pdf),
                            icon = Icons.Rounded.DocumentScanner,
                            accent = NensColors.AccentEmerald,
                            enabled = paired,
                            modifier = Modifier.weight(1f),
                            onClick = onScanDocument,
                        )
                    }
                }
            }

            // 5. Clean 2x2 Core Tools Bento Grid (Zero Duplicates)
            item(key = "core_tools_header") {
                Text(
                    text = stringResource(R.string.home_core_tools),
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 2.dp, start = 4.dp),
                )
            }

            item(key = "core_tools_bento") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                }
            }

            // Active Transfer Queue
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

            // Pinned Snippets Vault (Bidirectional PC Shelf <-> Android)
            if (paired) {
                item(key = "pinned_snippets_hdr") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = NensColors.AccentAmber,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Pinned Snippets",
                                color = NensColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        NensPillChip(
                            label = "+ Pin",
                            selected = false,
                            accent = NensColors.AccentAmber,
                            onClick = { showAddSnippetDialog = true },
                        )
                    }
                }

                if (state.pinnedSnippets.isNotEmpty()) {
                    items(
                        items = state.pinnedSnippets.take(4),
                        key = { "home_snip_${it.id}" },
                    ) { snip ->
                        SwipeableHomeSnippetCard(
                            snippet = snip,
                            modifier = Modifier.animateItem(),
                            onCopy = { onCopySnippet(snip) },
                            onPush = { onPushSnippet(snip) },
                            onDismiss = { onRemoveSnippet(snip) },
                        )
                    }
                } else {
                    item(key = "pinned_snippets_empty") {
                        NensCard(
                            containerColor = NensColors.CardSurface,
                            cornerRadius = 18.dp,
                            contentPadding = PaddingValues(14.dp),
                            onClick = { showAddSnippetDialog = true },
                        ) {
                            Text(
                                text = "Tap + Pin to save reusable commands, OTPs, or links synced with PC.",
                                color = NensColors.TextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }

            // 6. iOS Inset-Grouped Recent Transfers Section + Filter Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.home_recent_transfers),
                        color = NensColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                    )
                    if (state.recentTransfers.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("All", "Images", "Docs", "Links").forEach { f ->
                                NensPillChip(
                                    label = f,
                                    selected = transferFilter == f,
                                    accent = NensColors.AccentCyan,
                                    onClick = { transferFilter = f },
                                )
                            }
                        }
                    }
                }
            }

            val filteredTransfers = state.recentTransfers.filter { rec ->
                val nameLow = rec.fileName.lowercase(Locale.US)
                val mimeLow = rec.mimeType.orEmpty().lowercase(Locale.US)
                when (transferFilter) {
                    "Images" -> mimeLow.startsWith("image/") || nameLow.endsWith(".png") || nameLow.endsWith(".jpg") || nameLow.endsWith(".jpeg") || nameLow.endsWith(".webp") || nameLow.endsWith(".gif")
                    "Docs" -> mimeLow.contains("pdf") || mimeLow.startsWith("text/") || nameLow.endsWith(".pdf") || nameLow.endsWith(".doc") || nameLow.endsWith(".docx") || nameLow.endsWith(".txt")
                    "Links" -> mimeLow.contains("url") || nameLow.startsWith("http") || nameLow.contains("link")
                    else -> true
                }
            }

            if (filteredTransfers.isEmpty()) {
                item {
                    NensCard(contentPadding = PaddingValues(16.dp)) {
                        Text(
                            text = if (state.recentTransfers.isEmpty()) "No transfers yet." else "No $transferFilter transfers.",
                            color = NensColors.TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }
            } else {
                item(key = "recent_transfers_grouped_card") {
                    val visible = filteredTransfers.take(15)
                    NensCard(
                        containerColor = NensColors.CardSurface,
                        cornerRadius = 24.dp,
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        visible.forEachIndexed { idx, rec ->
                            RecentTransferGroupedRow(
                                rec = rec,
                                loadThumb = loadTransferThumb,
                                onClick = { onOpenTransfer(rec) },
                                onSwipeDismiss = { onRemoveTransfer(rec) },
                            )
                            if (idx < visible.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 66.dp, end = 14.dp),
                                    thickness = 0.5.dp,
                                    color = NensColors.HairlineRim,
                                )
                            }
                        }
                    }
                }
            }
        }
        }
        NensEdgeFadeOverlay()
    }

    if (showAddSnippetDialog) {
        var draft by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { showAddSnippetDialog = false }) {
            NensCard(
                cornerRadius = 24.dp,
                containerColor = NensColors.CardElevated,
                contentPadding = PaddingValues(18.dp),
            ) {
                Text("New Pinned Snippet", color = NensColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Text, URL, or command...", color = NensColors.TextMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NensColors.AccentAmber,
                        unfocusedBorderColor = NensColors.HairlineStrong,
                        focusedTextColor = NensColors.TextPrimary,
                        unfocusedTextColor = NensColors.TextPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showAddSnippetDialog = false },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = NensColors.CardSurfaceHi, contentColor = NensColors.TextPrimary),
                    ) { Text("Cancel") }
                    Button(
                        onClick = {
                            val clean = draft.trim()
                            if (clean.isNotEmpty()) {
                                onAddSnippet(clean)
                                showAddSnippetDialog = false
                            }
                        },
                        enabled = draft.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = NensColors.AccentAmber, contentColor = NensColors.OledBlack),
                    ) { Text("Pin & Sync", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun CompactQuickActionPill(
    label: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .nensTactilePress(interactionSource, enabled = enabled, pressedScale = 0.94f)
            .clip(RoundedCornerShape(22.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(22.dp),
        color = if (enabled) NensColors.CardSurfaceHi else NensColors.CardSurface.copy(alpha = 0.55f),
        border = if (enabled) BorderStroke(0.75.dp, NensColors.SpecularRimBrush) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                accent.copy(alpha = if (enabled) 0.22f else 0.08f),
                                accent.copy(alpha = if (enabled) 0.10f else 0.04f),
                            )
                        )
                    )
                    .border(
                        width = 0.75.dp,
                        brush = NensColors.accentSpecularRim(accent, topAlpha = 0.36f, bottomAlpha = 0.08f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (enabled) accent else NensColors.TextMuted,
                    modifier = Modifier.size(17.dp),
                )
            }
            Text(
                text = label,
                color = if (enabled) NensColors.TextPrimary else NensColors.TextMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SwipeableHomeSnippetCard(
    snippet: PinnedSnippet,
    modifier: Modifier = Modifier,
    onCopy: () -> Unit,
    onPush: () -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    var dragX by remember(snippet.id) { mutableFloatStateOf(0f) }
    NensCard(
        modifier = modifier
            .offset { IntOffset(dragX.roundToInt(), 0) }
            .graphicsLayer { alpha = (1f - (abs(dragX) / 420f)).coerceIn(0.3f, 1f) }
            .pointerInput(snippet.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (abs(dragX) > 150f) {
                            HapticHelper.tap(view)
                            onDismiss()
                        } else {
                            dragX = 0f
                        }
                    },
                    onDragCancel = { dragX = 0f },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        dragX += amount
                    },
                )
            },
        cornerRadius = 18.dp,
        borderColor = NensColors.AccentAmber.copy(alpha = 0.22f),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        onClick = onCopy,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = snippet.text,
                    color = NensColors.TextPrimary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${snippet.source} · Swipe to dismiss",
                    color = NensColors.TextMuted,
                    fontSize = 10.sp,
                )
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = NensColors.AccentCyan, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onPush, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Rounded.Send, contentDescription = "Push to PC", tint = NensColors.AccentEmerald, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun RecentTransferGroupedRow(
    rec: TransferRecord,
    loadThumb: suspend (TransferRecord) -> Bitmap?,
    onClick: () -> Unit,
    onSwipeDismiss: () -> Unit = {},
) {
    val view = LocalView.current
    var thumb by remember(rec.uriString, rec.timestampMs) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(rec.uriString, rec.timestampMs) { mutableStateOf(!rec.uriString.isNullOrBlank()) }
    var dragX by remember(rec.timestampMs) { mutableFloatStateOf(0f) }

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
    val rowInteraction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .offset { IntOffset(dragX.roundToInt(), 0) }
            .graphicsLayer { alpha = (1f - (abs(dragX) / 420f)).coerceIn(0.3f, 1f) }
            .pointerInput(rec.timestampMs) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (abs(dragX) > 160f) {
                            HapticHelper.tap(view)
                            onSwipeDismiss()
                        } else {
                            dragX = 0f
                        }
                    },
                    onDragCancel = { dragX = 0f },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        dragX += amount
                    },
                )
            }
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(11.dp))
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
                loading -> NensShimmerBox(modifier = Modifier.fillMaxSize(), cornerRadius = 11.dp)
                else -> Icon(
                    imageVector = if (isIncoming) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                    contentDescription = rec.direction,
                    tint = if (isIncoming) NensColors.AccentEmerald else NensColors.AccentCyan,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = rec.fileName,
                color = NensColors.TextPrimary,
                fontSize = 13.5.sp,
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
