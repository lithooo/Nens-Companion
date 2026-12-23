package com.mynotch.companion.ui.screens

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.mynotch.companion.AppAudioSessionItem
import com.mynotch.companion.AudioOutputDeviceItem
import com.mynotch.companion.ConnectionRoutePref
import com.mynotch.companion.LocalIps
import com.mynotch.companion.MonitorInfo
import com.mynotch.companion.PairedPcConfig
import com.mynotch.companion.PinnedSnippet
import com.mynotch.companion.QueuedTransferItem
import com.mynotch.companion.RemoteFocusStatus
import com.mynotch.companion.RemotePcStatus
import com.mynotch.companion.RouteBenchmarkResult
import com.mynotch.companion.RouteRecommendation
import com.mynotch.companion.StreamBitratePreset
import com.mynotch.companion.SystemStatsSnapshot
import com.mynotch.companion.TransferRecord

@Immutable
data class PermissionsHealthState(
    val accessibilityOk: Boolean = false,
    val overlayOk: Boolean = false,
    val notifListenerOk: Boolean = false,
    val batteryUnrestrictedOk: Boolean = false,
    val galleryOk: Boolean = false,
    val readLogsOk: Boolean = false,
)

@Immutable
data class CompanionSettingsState(
    val strictEncryption: Boolean = false,
    val autoClipSync: Boolean = true,
    val autoScreenshotSync: Boolean = false,
    val notifForwarding: Boolean = true,
    val mutedPackageCount: Int = 0,
    val pcBatteryAlerts: Boolean = true,
    val trackpadSensitivity: Float = 1.65f,
    val directTouch: Boolean = false,
    val streamSharp: Boolean = false,
    val streamPreferMjpeg: Boolean = false,
    val streamBitratePreset: StreamBitratePreset = StreamBitratePreset.BALANCED,
    val mediaNotificationEnabled: Boolean = true,
    val appLanguage: String = "en",
)

@Stable
data class NensUiState(
    val pairedPc: PairedPcConfig? = null,
    val pairedPcs: List<PairedPcConfig> = emptyList(),
    val localIps: LocalIps = LocalIps("", ""),
    val appVersion: String = "5.5.0",
    val updateChecking: Boolean = false,
    val availableUpdateTag: String? = null,
    val availableUpdateUrl: String? = null,
    val availableUpdateChecksumUrl: String? = null,
    val updateDownloadProgress: Float? = null,
    val updateStatusMsg: String? = null,
    val phoneName: String = "",
    val phoneBatteryPct: Int? = null,
    val usbPlugged: Boolean = false,
    val routeLabel: String = "Checking...",
    val preferredRoute: ConnectionRoutePref = ConnectionRoutePref.AUTO,
    val routeRecommendation: RouteRecommendation? = null,
    val routeProbing: Boolean = false,
    val reconnecting: Boolean = false,
    val routeBenchmark: RouteBenchmarkResult? = null,
    val benchmarkRunning: Boolean = false,
    val initialLoadDone: Boolean = false,
    val lastSeenText: String = "Never",
    val encV2Active: Boolean = false,
    val isCellularOnly: Boolean = false,
    val isOnline: Boolean = false,
    val isRefreshing: Boolean = false,
    val remoteStatus: RemotePcStatus? = null,
    val focusStatus: RemoteFocusStatus? = null,
    val systemStats: SystemStatsSnapshot? = null,
    val shutdownTargetEpochMs: Long? = null,
    val selectedSessionId: String = "",
    val albumArt: Bitmap? = null,
    val pcAudioStreaming: Boolean = false,
    val appVolumes: List<AppAudioSessionItem> = emptyList(),
    val audioOutputs: List<AudioOutputDeviceItem> = emptyList(),
    val monitors: List<MonitorInfo> = emptyList(),
    val transferQueue: List<QueuedTransferItem> = emptyList(),
    val recentTransfers: List<TransferRecord> = emptyList(),
    val pinnedSnippets: List<PinnedSnippet> = emptyList(),
    val screenshotPreview: Triple<Bitmap, String, String>? = null,
    val wakeInProgress: Boolean = false,
    val wakeStatusMsg: String? = null,
    val permissions: PermissionsHealthState = PermissionsHealthState(),
    val settings: CompanionSettingsState = CompanionSettingsState(),
    val testLabResult: String = "Tap any tool above to run an encrypted AES-GCM diagnostic against your PC.",
    val testLabRunning: Boolean = false,
)
