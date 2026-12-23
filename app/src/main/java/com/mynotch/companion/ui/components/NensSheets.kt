package com.mynotch.companion.ui.components

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mynotch.companion.ConnectionRoutePref
import com.mynotch.companion.PairedPcConfig
import com.mynotch.companion.R
import com.mynotch.companion.RouteBenchmarkResult
import com.mynotch.companion.RouteRecommendation
import com.mynotch.companion.ui.theme.MotionSpecs
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.TabularStyle
import com.mynotch.companion.ui.theme.nensTactilePress
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ObsidianPcSelectorSheet(
    pairedPcs: List<PairedPcConfig>,
    activePc: PairedPcConfig?,
    activeRouteLabel: String,
    isOnline: Boolean,
    onSelectPc: (PairedPcConfig) -> Unit,
    onPairAnotherPc: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Paired Windows PCs",
                        color = NensColors.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${pairedPcs.size} device${if (pairedPcs.size == 1) "" else "s"} configured",
                        color = NensColors.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
            }

            pairedPcs.forEach { pc ->
                val isCurrent = pc.token == activePc?.token
                val endpointSub = buildList {
                    if (pc.pcLanIp.isNotBlank()) add("LAN ${pc.pcLanIp}")
                    if (pc.pcTailscaleIp.isNotBlank()) add("TS ${pc.pcTailscaleIp}")
                    if (isCurrent && activeRouteLabel.isNotBlank()) {
                        add(if (isOnline) activeRouteLabel.removePrefix("Connected · ") else "Offline")
                    }
                }.joinToString(" · ").ifBlank { "Port ${pc.pcPort}" }

                val rowInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .nensTactilePress(rowInt, pressedScale = 0.97f)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(
                            interactionSource = rowInt,
                            indication = null,
                        ) {
                            onDismiss()
                            onSelectPc(pc)
                        },
                    shape = RoundedCornerShape(18.dp),
                    color = if (isCurrent) NensColors.AccentEmerald.copy(alpha = 0.11f) else NensColors.CardSurfaceHi,
                    border = BorderStroke(
                        0.5.dp,
                        if (isCurrent) NensColors.AccentEmerald.copy(alpha = 0.35f) else NensColors.HairlineRim,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isCurrent) NensColors.AccentEmerald.copy(alpha = 0.16f)
                                    else NensColors.CardPressed
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Computer,
                                contentDescription = null,
                                tint = if (isCurrent) NensColors.AccentEmerald else NensColors.TextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (isCurrent) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(if (isOnline) NensColors.AccentEmerald else NensColors.AccentAmber),
                                    )
                                }
                                Text(
                                    text = pc.pcName,
                                    color = NensColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = endpointSub,
                                style = TabularStyle,
                                color = NensColors.TextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Active PC",
                                tint = NensColors.AccentEmerald,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            val pairInt = remember { MutableInteractionSource() }
            Button(
                onClick = {
                    onDismiss()
                    onPairAnotherPc()
                },
                interactionSource = pairInt,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .nensTactilePress(pairInt),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NensColors.AccentCyan,
                    contentColor = NensColors.OledBlack,
                ),
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("+ Pair Another PC", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ObsidianRouteSwitcherSheet(
    pairedPc: PairedPcConfig?,
    selectedPref: ConnectionRoutePref,
    activeRouteLabel: String,
    isOnline: Boolean,
    routeProbing: Boolean,
    recommendation: RouteRecommendation?,
    benchmarkResult: RouteBenchmarkResult? = null,
    benchmarkRunning: Boolean = false,
    onRunBenchmark: () -> Unit = {},
    onReprobeRoute: () -> Unit = {},
    onSelectRoute: (ConnectionRoutePref) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Connection Route",
                        color = NensColors.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isOnline) activeRouteLabel else "Select preferred transport path",
                        color = if (isOnline) NensColors.AccentEmerald else NensColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (routeProbing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = NensColors.AccentCyan,
                    )
                } else {
                    OutlinedButton(
                        onClick = onReprobeRoute,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Re-probe",
                            color = NensColors.AccentCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            if (recommendation != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = NensColors.AccentAmber.copy(alpha = 0.12f),
                    border = BorderStroke(0.5.dp, NensColors.AccentAmber.copy(alpha = 0.36f)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = NensColors.AccentAmber,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = recommendation.bannerText,
                                color = NensColors.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 17.sp,
                            )
                        }
                        recommendation.recommendedRoute?.let { recRoute ->
                            val swInt = remember { MutableInteractionSource() }
                            Button(
                                onClick = { onSelectRoute(recRoute) },
                                interactionSource = swInt,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .nensTactilePress(swInt),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NensColors.AccentAmber,
                                    contentColor = NensColors.OledBlack,
                                ),
                            ) {
                                Text(
                                    text = "Switch to ${recRoute.displayLabel}" +
                                        (recommendation.recommendedLatencyMs?.let { " (${it}ms)" } ?: ""),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            // 1-Tap 4-Route Latency Benchmark Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = NensColors.CardSurfaceHi,
                border = BorderStroke(0.5.dp, NensColors.HairlineRim),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "4-Route Latency Benchmark",
                                color = NensColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = benchmarkResult?.fastestLabel?.let { "Fastest: $it" }
                                    ?: "Ping USB ADB, Wi-Fi, Tailscale & Cloudflare in parallel",
                                color = if (benchmarkResult?.fastestLabel != null) NensColors.AccentEmerald else NensColors.TextSecondary,
                                fontSize = 11.sp,
                            )
                        }
                        OutlinedButton(
                            onClick = onRunBenchmark,
                            enabled = !benchmarkRunning,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            if (benchmarkRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = NensColors.AccentCyan,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Speed,
                                    contentDescription = null,
                                    tint = NensColors.AccentCyan,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (benchmarkRunning) "Pinging..." else "Benchmark All Routes",
                                color = NensColors.AccentCyan,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    if (benchmarkResult != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BenchmarkLatencyBadge(
                                    label = "USB ADB",
                                    icon = Icons.Rounded.Usb,
                                    ms = benchmarkResult.usbMs,
                                    isFastest = benchmarkResult.fastestLabel == "USB ADB",
                                    nullText = "Disconnected",
                                    modifier = Modifier.weight(1f),
                                )
                                BenchmarkLatencyBadge(
                                    label = "Wi-Fi",
                                    icon = Icons.Rounded.Wifi,
                                    ms = benchmarkResult.wifiMs,
                                    isFastest = benchmarkResult.fastestLabel == "Local Wi-Fi",
                                    nullText = "Offline",
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BenchmarkLatencyBadge(
                                    label = "Tailscale",
                                    icon = Icons.Rounded.Hub,
                                    ms = benchmarkResult.tailscaleMs,
                                    isFastest = benchmarkResult.fastestLabel == "Tailscale",
                                    nullText = "Offline",
                                    modifier = Modifier.weight(1f),
                                )
                                BenchmarkLatencyBadge(
                                    label = "Cloudflare",
                                    icon = Icons.Rounded.Cloud,
                                    ms = benchmarkResult.cloudflareMs,
                                    isFastest = benchmarkResult.fastestLabel == "Cloudflare",
                                    nullText = "Offline",
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            val rows = listOf(
                RouteRowSpec(
                    pref = ConnectionRoutePref.AUTO,
                    icon = Icons.Rounded.AutoAwesome,
                    accent = NensColors.AccentCyan,
                    subtitle = "Smart failover: Local Wi-Fi -> Tailscale -> Tunnel",
                    configured = true,
                ),
                RouteRowSpec(
                    pref = ConnectionRoutePref.LOCAL_WIFI,
                    icon = Icons.Rounded.Wifi,
                    accent = NensColors.AccentEmerald,
                    subtitle = pairedPc?.pcLanIp?.takeIf { it.isNotBlank() }?.let { "$it:${pairedPc.pcPort}" }
                        ?: "No LAN IP saved",
                    configured = !pairedPc?.pcLanIp.isNullOrBlank(),
                ),
                RouteRowSpec(
                    pref = ConnectionRoutePref.TAILSCALE,
                    icon = Icons.Rounded.Hub,
                    accent = NensColors.AccentCyan,
                    subtitle = pairedPc?.pcTailscaleIp?.takeIf { it.isNotBlank() }?.let { "$it:${pairedPc.pcPort}" }
                        ?: "No Tailscale IP saved",
                    configured = !pairedPc?.pcTailscaleIp.isNullOrBlank(),
                ),
                RouteRowSpec(
                    pref = ConnectionRoutePref.CLOUDFLARE,
                    icon = Icons.Rounded.Cloud,
                    accent = NensColors.AccentViolet,
                    subtitle = pairedPc?.pcTunnelUrl?.takeIf { it.isNotBlank() }
                        ?.removePrefix("https://")?.substringBefore('/')
                        ?: "No Cloudflare Tunnel URL saved",
                    configured = !pairedPc?.pcTunnelUrl.isNullOrBlank(),
                ),
            )

            rows.forEach { row ->
                val isSelected = selectedPref == row.pref
                val rowInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .nensTactilePress(rowInt, enabled = row.configured, pressedScale = 0.97f)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(
                            enabled = row.configured,
                            interactionSource = rowInt,
                            indication = null,
                        ) {
                            onSelectRoute(row.pref)
                        },
                    shape = RoundedCornerShape(18.dp),
                    color = when {
                        isSelected -> row.accent.copy(alpha = 0.13f)
                        row.configured -> NensColors.CardSurfaceHi
                        else -> NensColors.CardSurfaceHi.copy(alpha = 0.45f)
                    },
                    border = BorderStroke(
                        0.5.dp,
                        if (isSelected) row.accent.copy(alpha = 0.40f) else NensColors.HairlineRim,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (row.configured) row.accent.copy(alpha = 0.15f)
                                    else NensColors.CardPressed
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = row.icon,
                                contentDescription = row.pref.displayLabel,
                                tint = if (row.configured) row.accent else NensColors.TextMuted,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.pref.displayLabel,
                                color = if (row.configured) NensColors.TextPrimary else NensColors.TextMuted,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = row.subtitle,
                                style = TabularStyle,
                                color = NensColors.TextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val rowBenchMs = when (row.pref) {
                            ConnectionRoutePref.LOCAL_WIFI -> benchmarkResult?.wifiMs
                            ConnectionRoutePref.TAILSCALE -> benchmarkResult?.tailscaleMs
                            ConnectionRoutePref.CLOUDFLARE -> benchmarkResult?.cloudflareMs
                            else -> null
                        }
                        val isFastestRow = benchmarkResult?.fastestRoute == row.pref && row.pref != ConnectionRoutePref.AUTO
                        if (rowBenchMs != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isFastestRow) NensColors.AccentEmerald.copy(alpha = 0.16f) else NensColors.CardSurface,
                                border = BorderStroke(
                                    0.5.dp,
                                    if (isFastestRow) NensColors.AccentEmerald.copy(alpha = 0.45f) else NensColors.HairlineRim,
                                ),
                            ) {
                                Text(
                                    text = "${rowBenchMs}ms",
                                    style = TabularStyle,
                                    color = if (isFastestRow) NensColors.AccentEmerald else NensColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Selected route",
                                tint = row.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

private data class RouteRowSpec(
    val pref: ConnectionRoutePref,
    val icon: ImageVector,
    val accent: Color,
    val subtitle: String,
    val configured: Boolean,
)

@Composable
private fun BenchmarkLatencyBadge(
    label: String,
    icon: ImageVector,
    ms: Long?,
    isFastest: Boolean,
    nullText: String = "Offline",
    modifier: Modifier = Modifier,
) {
    val accent = when {
        isFastest -> NensColors.AccentEmerald
        ms != null -> NensColors.AccentCyan
        else -> NensColors.TextMuted
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (isFastest) NensColors.AccentEmerald.copy(alpha = 0.14f) else NensColors.CardSurface,
        border = BorderStroke(0.5.dp, if (isFastest) NensColors.AccentEmerald.copy(alpha = 0.45f) else NensColors.HairlineRim),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = accent, modifier = Modifier.size(14.dp))
            Text(text = label, color = NensColors.TextSecondary, fontSize = 10.sp, maxLines = 1)
            Text(
                text = ms?.let { "${it}ms" } ?: nullText,
                style = TabularStyle,
                color = accent,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ScreenshotPreviewDialog(
    preview: Triple<Bitmap, String, String>,
    onSaveScreenshot: (Bitmap, String) -> Unit,
    onShareScreenshot: (Bitmap) -> Unit,
    onDismiss: () -> Unit,
) {
    val (bmp, pcName, route) = preview
    val dialogScale = remember(preview) { Animatable(0.92f) }
    val dialogAlpha = remember(preview) { Animatable(0f) }
    LaunchedEffect(preview) {
        launch { dialogScale.animateTo(1f, MotionSpecs.ModalSpring) }
        launch { dialogAlpha.animateTo(1f, tween(180)) }
    }
    Dialog(onDismissRequest = onDismiss) {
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
                    onClick = onDismiss,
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
