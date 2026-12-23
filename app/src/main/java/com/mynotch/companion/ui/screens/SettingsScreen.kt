package com.mynotch.companion.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynotch.companion.PairedPcConfig
import com.mynotch.companion.R
import com.mynotch.companion.ui.components.NensCapsuleSlider
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensConfirmSheet
import com.mynotch.companion.ui.components.NensEdgeFadeOverlay
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.components.OdometerText
import com.mynotch.companion.ui.theme.MotionSpecs
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.TabularStyle
import com.mynotch.companion.ui.theme.nensTactilePress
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
    onOpenRouteSheet: () -> Unit,
    onReprobeRoute: () -> Unit = {},
    onToggleMediaNotification: (Boolean) -> Unit,
    onSwitchPc: (PairedPcConfig) -> Unit,
    onRemovePc: (PairedPcConfig) -> Unit,
    onRePairQr: () -> Unit,
    onUnpairConfirm: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit,
    onToggleAutoClipSync: (Boolean) -> Unit,
    onToggleAutoScreenshotSync: (Boolean) -> Unit,
    onToggleNotifForwarding: (Boolean) -> Unit,
    onOpenMutedAppsDialog: () -> Unit,
    onTogglePcBatteryAlerts: (Boolean) -> Unit,
    onTrackpadSensitivityCommit: (Float) -> Unit,
    onRunTestLabTool: (Int) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onExportLogs: () -> Unit = {},
) {
    val perms = state.permissions
    val sets = state.settings
    val paired = state.pairedPc != null

    var showUnpairConfirm by remember { mutableStateOf(false) }
    var testLabExpanded by remember { mutableStateOf(false) }
    var sensLive by remember(sets.trackpadSensitivity) { mutableFloatStateOf(sets.trackpadSensitivity) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack),
    ) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text(
                    text = stringResource(R.string.settings_title),
                    color = NensColors.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.65).sp,
                )
                Text(
                    text = stringResource(R.string.settings_subtitle),
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                )
            }
        }

        // 0. Language / اللغة Card (Instant Bilingual + RTL Mirroring Switcher)
        item {
            NensCard {
                Text(
                    text = stringResource(R.string.settings_language_title),
                    color = NensColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_language_subtitle),
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NensPillChip(
                        label = stringResource(R.string.lang_english),
                        selected = sets.appLanguage != "ar",
                        onClick = { onSelectLanguage("en") },
                    )
                    NensPillChip(
                        label = stringResource(R.string.lang_arabic),
                        selected = sets.appLanguage == "ar",
                        onClick = { onSelectLanguage("ar") },
                    )
                }
            }
        }

        // 1. Unified Permissions Health Card (4 live animated emerald/amber dots)
        item {
            NensCard {
                Text(
                    text = stringResource(R.string.settings_perms_title),
                    color = NensColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_perms_subtitle),
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PermissionDotTile(
                            label = stringResource(R.string.perm_notifications),
                            ok = perms.notifListenerOk,
                            modifier = Modifier.weight(1f),
                            onClick = onGrantNotifications,
                        )
                        PermissionDotTile(
                            label = stringResource(R.string.perm_clipboard_sync),
                            ok = perms.accessibilityOk,
                            modifier = Modifier.weight(1f),
                            onClick = onGrantAccessibility,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PermissionDotTile(
                            label = stringResource(R.string.perm_battery_unrestricted),
                            ok = perms.batteryUnrestrictedOk,
                            modifier = Modifier.weight(1f),
                            onClick = onGrantBatteryExemption,
                        )
                        PermissionDotTile(
                            label = stringResource(R.string.perm_gallery),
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
                        Text(stringResource(R.string.perm_grant_overlay), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                val readLogsColor by animateColorAsState(
                    targetValue = if (perms.readLogsOk) NensColors.AccentEmerald else NensColors.AccentAmber,
                    animationSpec = tween(260),
                    label = "readLogsColor",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        color = readLogsColor.copy(alpha = 0.14f),
                        border = BorderStroke(0.5.dp, readLogsColor.copy(alpha = 0.28f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(readLogsColor),
                            )
                            Text(
                                text = "READ_LOGS: " + if (perms.readLogsOk) {
                                    stringResource(R.string.perm_read_logs_ok)
                                } else {
                                    stringResource(R.string.perm_read_logs_missing)
                                },
                                color = readLogsColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    NensPillChip(
                        label = stringResource(R.string.perm_copy_adb),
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
                        text = stringResource(R.string.settings_security_title),
                        color = NensColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(12.dp))

                val routeBtnInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .nensTactilePress(routeBtnInt, pressedScale = 0.97f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(
                            interactionSource = routeBtnInt,
                            indication = null,
                            onClick = onOpenRouteSheet,
                        ),
                    shape = RoundedCornerShape(16.dp),
                    color = NensColors.CardSurfaceHi,
                    border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = NensColors.AccentCyan,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.settings_connection_route_title),
                                    color = NensColors.TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = state.preferredRoute.displayLabel,
                                    color = NensColors.AccentCyan,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = "Choose Route",
                            tint = NensColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val liveStatus = com.mynotch.companion.MultiTransportEngine.formatTransportPillLabel(
                        isPaired = paired,
                        isOnline = state.isOnline,
                        reconnecting = state.reconnecting,
                        routeLabel = state.routeLabel,
                        encV2Active = state.encV2Active,
                        strictEncryption = sets.strictEncryption,
                    )
                    Text(
                        text = "Active: $liveStatus",
                        color = when {
                            state.reconnecting -> NensColors.AccentAmber
                            state.isOnline -> NensColors.AccentEmerald
                            else -> NensColors.TextSecondary
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    NensPillChip(
                        label = if (state.routeProbing || state.reconnecting) "Probing..." else "Re-probe Route",
                        selected = state.routeProbing || state.reconnecting,
                        accent = NensColors.AccentCyan,
                        onClick = onReprobeRoute,
                    )
                }

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_media_notif_title),
                    subtitle = stringResource(R.string.settings_media_notif_sub),
                    checked = sets.mediaNotificationEnabled,
                    accent = NensColors.AccentCyan,
                    onCheckedChange = onToggleMediaNotification,
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_strict_aes_title),
                    subtitle = stringResource(R.string.settings_strict_aes_sub),
                    checked = sets.strictEncryption,
                    accent = NensColors.AccentEmerald,
                    onCheckedChange = onToggleStrictEncryption,
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_clip_title),
                    subtitle = stringResource(R.string.settings_auto_clip_sub),
                    checked = sets.autoClipSync,
                    onCheckedChange = onToggleAutoClipSync,
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_shot_title),
                    subtitle = stringResource(R.string.settings_auto_shot_sub),
                    checked = sets.autoScreenshotSync,
                    onCheckedChange = onToggleAutoScreenshotSync,
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_notif_fwd_title),
                    subtitle = stringResource(R.string.settings_notif_fwd_sub),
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
                        label = stringResource(R.string.settings_muted_apps_fmt, sets.mutedPackageCount),
                        selected = sets.mutedPackageCount > 0,
                        accent = NensColors.AccentAmber,
                        onClick = onOpenMutedAppsDialog,
                    )
                }
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_pc_battery_title),
                    subtitle = stringResource(R.string.settings_pc_battery_sub),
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
                        text = stringResource(R.string.settings_trackpad_sens),
                        color = NensColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    OdometerText(
                        text = String.format(java.util.Locale.US, "%.2fx", sensLive),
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
                if (state.pairedPcs.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_paired_pcs_fmt, state.pairedPcs.size),
                        color = NensColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    state.pairedPcs.forEach { pc ->
                        val isAct = pc.token == state.pairedPc?.token
                        val pcRowInt = remember { MutableInteractionSource() }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .nensTactilePress(pcRowInt, pressedScale = 0.97f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(
                                    interactionSource = pcRowInt,
                                    indication = null,
                                ) { onSwitchPc(pc) },
                            color = if (isAct) NensColors.AccentCyan.copy(alpha = 0.12f) else NensColors.CardSurfaceHi,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.5.dp, if (isAct) NensColors.AccentCyan.copy(alpha = 0.35f) else NensColors.HairlineRim),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = if (isAct) NensColors.AccentCyan else Color.Transparent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pc.pcName,
                                        color = NensColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = pc.pcLanIp.ifBlank { pc.pcTailscaleIp.ifBlank { "LAN / Tailscale" } },
                                        style = TabularStyle,
                                        color = NensColors.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                    )
                                }
                                IconButton(
                                    onClick = { onRemovePc(pc) },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove PC",
                                        tint = NensColors.AccentRose,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val pairInt = remember { MutableInteractionSource() }
                    val unpairInt = remember { MutableInteractionSource() }
                    Button(
                        onClick = onRePairQr,
                        interactionSource = pairInt,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .nensTactilePress(pairInt),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.CardSurfaceHi,
                            contentColor = NensColors.TextPrimary,
                        ),
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (paired) stringResource(R.string.settings_pair_qr) else stringResource(R.string.settings_scan_qr), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { showUnpairConfirm = true },
                        enabled = paired,
                        interactionSource = unpairInt,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .nensTactilePress(unpairInt, enabled = paired),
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
                        Text(stringResource(R.string.settings_unpair_all), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 2.5 In-App Self-Updater Card
        item {
            NensCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = NensColors.AccentEmerald,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_updates_title),
                            color = NensColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = NensColors.AccentCyan.copy(alpha = 0.14f),
                        border = BorderStroke(0.5.dp, NensColors.AccentCyan.copy(alpha = 0.30f)),
                    ) {
                        Text(
                            text = "v${state.appVersion}",
                            style = TabularStyle,
                            color = NensColors.AccentCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = state.updateStatusMsg ?: stringResource(R.string.settings_updates_sub),
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                )
                state.updateDownloadProgress?.let { prog ->
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { prog.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                        color = NensColors.AccentEmerald,
                        trackColor = NensColors.CardSurfaceHi,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val checkUpdInt = remember { MutableInteractionSource() }
                    Button(
                        onClick = onCheckUpdates,
                        enabled = !state.updateChecking && state.updateDownloadProgress == null,
                        interactionSource = checkUpdInt,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .nensTactilePress(checkUpdInt, enabled = !state.updateChecking && state.updateDownloadProgress == null),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.CardSurfaceHi,
                            contentColor = NensColors.TextPrimary,
                        ),
                    ) {
                        Text(
                            text = if (state.updateChecking) stringResource(R.string.settings_updates_checking) else stringResource(R.string.settings_updates_check),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (!state.availableUpdateUrl.isNullOrBlank()) {
                        val installUpdInt = remember { MutableInteractionSource() }
                        Button(
                            onClick = onDownloadAndInstallUpdate,
                            enabled = state.updateDownloadProgress == null,
                            interactionSource = installUpdInt,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .nensTactilePress(installUpdInt, enabled = state.updateDownloadProgress == null),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NensColors.AccentEmerald,
                                contentColor = NensColors.OledBlack,
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_updates_install_fmt, state.availableUpdateTag ?: ""),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        // 2.75 Diagnostic Logs Export Card (1-click redacted .log Share Sheet)
        item {
            NensCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        tint = NensColors.AccentCyan,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_diag_logs_title),
                        color = NensColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.settings_diag_logs_sub),
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                val exportLogsInt = remember { MutableInteractionSource() }
                Button(
                    onClick = onExportLogs,
                    interactionSource = exportLogsInt,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .nensTactilePress(exportLogsInt),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NensColors.AccentCyan.copy(alpha = 0.16f),
                        contentColor = NensColors.AccentCyan,
                    ),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.settings_export_logs),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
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
                                text = stringResource(R.string.settings_test_lab_title),
                                color = NensColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.settings_test_lab_sub),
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

                AnimatedVisibility(
                    visible = testLabExpanded,
                    enter = MotionSpecs.collapseEnter(),
                    exit = MotionSpecs.collapseExit(),
                ) {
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
                                    val toolInt = remember { MutableInteractionSource() }
                                    Button(
                                        onClick = { onRunTestLabTool(id) },
                                        enabled = !state.testLabRunning,
                                        interactionSource = toolInt,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp)
                                            .nensTactilePress(toolInt, enabled = !state.testLabRunning, pressedScale = 0.94f),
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
                            color = NensColors.CardSurfaceHi,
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
        NensEdgeFadeOverlay()
    }

    if (showUnpairConfirm) {
        NensConfirmSheet(
            title = stringResource(R.string.settings_unpair_confirm_title),
            message = stringResource(R.string.settings_unpair_confirm_msg),
            confirmLabel = stringResource(R.string.settings_unpair_confirm_btn),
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
    val tileInteraction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .nensTactilePress(tileInteraction, pressedScale = 0.95f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = tileInteraction,
                indication = null,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(16.dp),
        color = NensColors.SurfaceRecessed,
        border = BorderStroke(0.75.dp, NensColors.accentSpecularRim(dotColor, topAlpha = 0.34f, bottomAlpha = 0.08f)),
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
                    text = if (ok) stringResource(R.string.perm_active) else stringResource(R.string.perm_tap_grant),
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
