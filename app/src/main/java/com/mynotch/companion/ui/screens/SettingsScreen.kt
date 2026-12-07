package com.mynotch.companion.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynotch.companion.ui.components.NensCapsuleSlider
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensConfirmSheet
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.TabularStyle
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    state: NensUiState,
    onGrantNotifications: () -> Unit,
    onGrantAccessibility: () -> Unit,
    onGrantBatteryExemption: () -> Unit,
    onGrantGallery: () -> Unit,
    onGrantOverlay: () -> Unit,
    onCopyReadLogsCmd: () -> Unit,
    onToggleStrictEncryption: (Boolean) -> Unit,
    onRePairQr: () -> Unit,
    onUnpairConfirm: () -> Unit,
    onToggleAutoClipSync: (Boolean) -> Unit,
    onToggleAutoScreenshotSync: (Boolean) -> Unit,
    onToggleNotifForwarding: (Boolean) -> Unit,
    onOpenMutedAppsDialog: () -> Unit,
    onTogglePcBatteryAlerts: (Boolean) -> Unit,
    onTrackpadSensitivityCommit: (Float) -> Unit,
    onRunTestLabTool: (Int) -> Unit,
) {
    val perms = state.permissions
    val sets = state.settings
    val paired = state.pairedPc != null

    var showUnpairConfirm by remember { mutableStateOf(false) }
    var testLabExpanded by remember { mutableStateOf(false) }
    var sensLive by remember(sets.trackpadSensitivity) { mutableFloatStateOf(sets.trackpadSensitivity) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Settings",
                    color = NensColors.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                )
                Text(
                    text = "Permissions, AES-256-GCM v2 Security & Diagnostics",
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                )
            }
        }

        // 1. Unified Permissions Health Card (4 live animated emerald/amber dots)
        item {
            NensCard {
                Text(
                    text = "Permissions Health",
                    color = NensColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Tap any tile to grant or verify Android system access.",
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PermissionDotTile(
                            label = "Notifications",
                            ok = perms.notifListenerOk,
                            modifier = Modifier.weight(1f),
                            onClick = onGrantNotifications,
                        )
                        PermissionDotTile(
                            label = "Clipboard Sync",
                            ok = perms.accessibilityOk,
                            modifier = Modifier.weight(1f),
                            onClick = onGrantAccessibility,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PermissionDotTile(
                            label = "Battery Unrestricted",
                            ok = perms.batteryUnrestrictedOk,
                            modifier = Modifier.weight(1f),
                            onClick = onGrantBatteryExemption,
                        )
                        PermissionDotTile(
                            label = "Gallery",
                            ok = perms.galleryOk,
                            modifier = Modifier.weight(1f),
                            onClick = onGrantGallery,
                        )
                    }
                }
                if (!perms.overlayOk) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onGrantOverlay,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.AccentAmber.copy(alpha = 0.16f),
                            contentColor = NensColors.AccentAmber,
                        ),
                    ) {
                        Text("Grant Display Over Apps (Overlay Fallback)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (perms.readLogsOk) "Optional ADB READ_LOGS: Granted" else "Optional ADB READ_LOGS: Not set",
                        color = if (perms.readLogsOk) NensColors.AccentEmerald else NensColors.TextMuted,
                        fontSize = 11.sp,
                    )
                    NensPillChip(
                        label = "Copy ADB Cmd",
                        selected = false,
                        onClick = onCopyReadLogsCmd,
                    )
                }
            }
        }

        // 2. Security & Connection Card
        item {
            NensCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = NensColors.AccentEmerald,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Security & Connection",
                        color = NensColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(12.dp))

                SettingsSwitchRow(
                    title = "Strict AES-256-GCM Only",
                    subtitle = "Require v2 AAD + timestamp verification; reject plain or v1 LAN payloads",
                    checked = sets.strictEncryption,
                    accent = NensColors.AccentEmerald,
                    onCheckedChange = onToggleStrictEncryption,
                )
                SettingsSwitchRow(
                    title = "Auto Clipboard Sync",
                    subtitle = "Push copied phone text & images automatically",
                    checked = sets.autoClipSync,
                    onCheckedChange = onToggleAutoClipSync,
                )
                SettingsSwitchRow(
                    title = "Auto Screenshot Sync",
                    subtitle = "Push new phone screenshots to PC Shelf",
                    checked = sets.autoScreenshotSync,
                    onCheckedChange = onToggleAutoScreenshotSync,
                )
                SettingsSwitchRow(
                    title = "Notification Forwarding",
                    subtitle = "Mirror phone alerts & inline Quick Reply to Windows Notch",
                    checked = sets.notifForwarding,
                    onCheckedChange = onToggleNotifForwarding,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    NensPillChip(
                        label = "Muted Apps (${sets.mutedPackageCount})",
                        selected = sets.mutedPackageCount > 0,
                        accent = NensColors.AccentAmber,
                        onClick = onOpenMutedAppsDialog,
                    )
                }
                SettingsSwitchRow(
                    title = "PC Battery Alerts",
                    subtitle = "Notify when Windows laptop drops below 15% or hits 100%",
                    checked = sets.pcBatteryAlerts,
                    onCheckedChange = onTogglePcBatteryAlerts,
                )

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Trackpad Sensitivity",
                        color = NensColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = String.format(java.util.Locale.US, "%.2fx", sensLive),
                        style = TabularStyle,
                        color = NensColors.AccentCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                val sensPct = (((sensLive - 0.6f) / 2.6f) * 100f).roundToInt().coerceIn(0, 100)
                NensCapsuleSlider(
                    value = sensPct,
                    onValueChangeLive = { p -> sensLive = 0.6f + (p / 100f) * 2.6f },
                    onValueCommit = { p ->
                        val v = (0.6f + (p / 100f) * 2.6f).coerceIn(0.6f, 3.2f)
                        sensLive = v
                        onTrackpadSensitivityCommit(v)
                    },
                )

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onRePairQr,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.CardSurfaceHi,
                            contentColor = NensColors.TextPrimary,
                        ),
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (paired) "Re-Pair (Scan QR)" else "Scan QR", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { showUnpairConfirm = true },
                        enabled = paired,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.AccentRose.copy(alpha = 0.16f),
                            contentColor = NensColors.AccentRose,
                            disabledContainerColor = NensColors.CardSurfaceHi.copy(alpha = 0.5f),
                            disabledContentColor = NensColors.TextMuted,
                        ),
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Unpair & Clear", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 3. Expandable 6-Tool AES-GCM Test Lab Accordion Card
        item {
            NensCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { testLabExpanded = !testLabExpanded },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.BugReport,
                            contentDescription = null,
                            tint = NensColors.AccentViolet,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "AES-GCM Test Lab (6 Tools)",
                                color = NensColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Live encrypted diagnostics against PC",
                                color = NensColors.TextSecondary,
                                fontSize = 11.sp,
                            )
                        }
                    }
                    Icon(
                        imageVector = if (testLabExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = NensColors.TextSecondary,
                    )
                }

                AnimatedVisibility(visible = testLabExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val tools = remember {
                            listOf(
                                1 to "1. Ping & AES-GCM",
                                2 to "2. Push Test Clip",
                                3 to "3. Vol/AppMixer",
                                4 to "4. Focus/Clipboard",
                                5 to "5. Screen Health",
                                6 to "6. Test Notif Sync",
                            )
                        }
                        for (row in tools.chunked(2)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                row.forEach { (id, label) ->
                                    Button(
                                        onClick = { onRunTestLabTool(id) },
                                        enabled = !state.testLabRunning,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = NensColors.CardSurfaceHi,
                                            contentColor = NensColors.TextPrimary,
                                        ),
                                    ) {
                                        Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = NensColors.OledBlack,
                            border = BorderStroke(0.75.dp, NensColors.HairlineRim),
                        ) {
                            Text(
                                text = state.testLabResult,
                                style = TabularStyle,
                                color = NensColors.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUnpairConfirm) {
        NensConfirmSheet(
            title = "Unpair & Clear Token?",
            message = "This removes the stored 256-bit pair token, clears PC MAC/network details, and stops the lockscreen media service until you scan QR again.",
            confirmLabel = "Unpair & Clear Token",
            destructive = true,
            onConfirm = onUnpairConfirm,
            onDismiss = { showUnpairConfirm = false },
        )
    }
}

@Composable
private fun PermissionDotTile(
    label: String,
    ok: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val dotColor by animateColorAsState(
        targetValue = if (ok) NensColors.AccentEmerald else NensColors.AccentAmber,
        animationSpec = tween(260),
        label = "permDot$label",
    )
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = NensColors.CardSurfaceHi,
        border = BorderStroke(0.75.dp, dotColor.copy(alpha = 0.25f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    color = NensColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (ok) "Active" else "Tap to Grant",
                    color = dotColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color = NensColors.AccentCyan,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(
                text = title,
                color = NensColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = NensColors.TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = NensColors.OledBlack,
                checkedTrackColor = accent,
                uncheckedThumbColor = NensColors.TextSecondary,
                uncheckedTrackColor = NensColors.CardSurfaceHi,
            ),
        )
    }
}
