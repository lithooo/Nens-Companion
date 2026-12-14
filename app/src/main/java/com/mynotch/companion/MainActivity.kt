package com.mynotch.companion

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.os.LocaleListCompat
import com.mynotch.companion.ui.components.NensNavItem
import com.mynotch.companion.ui.components.NensSpringBottomBar
import com.mynotch.companion.ui.components.ObsidianPcSelectorSheet
import com.mynotch.companion.ui.components.ObsidianRouteSwitcherSheet
import com.mynotch.companion.ui.components.ScreenshotPreviewDialog
import com.mynotch.companion.ui.screens.CompanionSettingsState
import com.mynotch.companion.ui.screens.HomeScreen
import com.mynotch.companion.ui.screens.NensUiState
import com.mynotch.companion.ui.screens.PermissionsHealthState
import com.mynotch.companion.ui.screens.RemoteScreen
import com.mynotch.companion.ui.screens.SettingsScreen
import com.mynotch.companion.ui.screens.TrackpadScreen
import com.mynotch.companion.ui.theme.MotionSpecs
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.NensTheme
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private val ioExec = Executors.newSingleThreadExecutor()
    private val tpExec = Executors.newSingleThreadExecutor()
    private val mediaExec = Executors.newFixedThreadPool(2)
    private val updaterExec = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val uiState = MutableStateFlow(NensUiState())
    private val activeTabFlow = MutableStateFlow(0)

    private var lastActivePcToken: String? = null
    private var tpSocket: HybridClient.TrackpadSocketClient? = null
    private var lastVolCommitMs = 0L
    private var volDragging = false
    private var lastBrightnessCommitMs = 0L
    private var lastBrightnessLiveMs = 0L
    private var brightnessDragging = false
    private var lastAppMixCommitMs = 0L
    private var appDragging = false
    private var lastArtKey = ""

    private val mainNetGen = AtomicLong(0L)
    private val wakeAttemptGen = AtomicLong(0L)
    private var mainNetCallback: ConnectivityManager.NetworkCallback? = null

    private val transferThumbCache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshStateFromPrefs()
            MyNotchReceiverService.latestFocusStatus?.let { fs ->
                uiState.update { it.copy(focusStatus = fs) }
            }
        }
    }

    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            pingNow(silent = true)
            refreshRemoteStatus()
            mainHandler.postDelayed(this, 30_000L)
        }
    }

    private val statsPollRunnable = object : Runnable {
        override fun run() {
            if (activeTabFlow.value == 1 && uiState.value.isOnline) {
                refreshSystemStats()
            }
            mainHandler.postDelayed(this, 3_000L)
        }
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshStateFromPrefs() }

    private val galleryPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshStateFromPrefs()
        toast(if (granted) "Gallery permission granted ✓" else "Gallery permission denied")
    }

    private val pickFilesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        val cfg = Prefs.getPairedPc(this) ?: run {
            toast("Pair your PC first")
            return@registerForActivityResult
        }
        TransferQueueManager.enqueueUris(this, uris)
        toast("Queued ${uris.size} file(s) for ${cfg.pcName}")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
        )
        super.onCreate(savedInstanceState)

        MyNotchReceiverService.ensureChannels(this)
        HybridClient.warmContext(this)
        HybridClient.strictEncryptionEnabled = Prefs.isStrictEncryptionEnabled(this)
        HybridClient.preferredRoute = Prefs.getPreferredRoute(this)
        if (Prefs.getPairedPc(this) != null) {
            MyNotchReceiverService.start(this)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val savedLang = Prefs.getAppLanguage(this)
        val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if ((savedLang == "ar" && !currentTags.startsWith("ar")) ||
            (savedLang == "en" && currentTags.startsWith("ar"))
        ) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(savedLang))
        }

        refreshStateFromPrefs()

        setContent {
            val st by uiState.collectAsState()
            val queue by TransferQueueManager.items.collectAsState()
            val curTab by activeTabFlow.collectAsState()
            var showPcSheet by remember { mutableStateOf(false) }
            var showRouteSheet by remember { mutableStateOf(false) }

            LaunchedEffect(queue) {
                uiState.update { it.copy(transferQueue = queue) }
                if (queue.any { it.status == QueuedTransferStatus.COMPLETED }) {
                    refreshStateFromPrefs()
                }
            }

            val navHome = stringResource(R.string.nav_home)
            val navRemote = stringResource(R.string.nav_remote)
            val navTrackpad = stringResource(R.string.nav_trackpad)
            val navSettings = stringResource(R.string.nav_settings)
            val navItems = remember(navHome, navRemote, navTrackpad, navSettings) {
                listOf(
                    NensNavItem(navHome, Icons.Rounded.Home),
                    NensNavItem(navRemote, Icons.Rounded.Tune),
                    NensNavItem(navTrackpad, Icons.Rounded.TouchApp),
                    NensNavItem(navSettings, Icons.Rounded.Settings),
                )
            }

            NensTheme(language = st.settings.appLanguage) {
                val rtlSign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(NensColors.OledBlack),
                ) {
                    AnimatedContent(
                        targetState = curTab,
                        transitionSpec = {
                            val forward = targetState >= initialState
                            val dir = (if (forward) 1 else -1) * rtlSign
                            (slideInHorizontally(animationSpec = MotionSpecs.SpatialIntOffsetSpring) { w -> dir * (w / 6) } +
                                fadeIn(animationSpec = tween(190))) togetherWith
                                (slideOutHorizontally(animationSpec = MotionSpecs.SpatialIntOffsetSpring) { w -> -dir * (w / 10) } +
                                    fadeOut(animationSpec = tween(140)))
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "mainTabTransition",
                    ) { page ->
                        when (page) {
                            0 -> HomeScreen(
                                state = st,
                                onRefresh = ::refreshAllDashboardData,
                                onScanQr = { startActivityWithNensTransition(Intent(this@MainActivity, QrScanActivity::class.java)) },
                                onOpenPcSheet = { showPcSheet = true },
                                onOpenRouteSheet = { showRouteSheet = true },
                                onSelectRecommendedRoute = ::selectConnectionRoute,
                                onDismissRouteRecommendation = { uiState.update { it.copy(routeRecommendation = null) } },
                                onPing = { pingNow(silent = false) },
                                onOpenRemoteTab = { onTabSelected(1) },
                                onMediaAction = { act -> sendRemote(act) },
                                onOpenPcFiles = { startActivityWithNensTransition(Intent(this@MainActivity, PcFilesActivity::class.java)) },
                                onOpenClipboardHistory = { startActivityWithNensTransition(Intent(this@MainActivity, ClipboardHistoryActivity::class.java)) },
                                onOpenFocusMixer = { startActivityWithNensTransition(Intent(this@MainActivity, FocusMixerActivity::class.java)) },
                                onOpenNotes = { startActivityWithNensTransition(Intent(this@MainActivity, NotesActivity::class.java)) },
                                onFocusToggleTimer = { sendQuickFocusAction(JSONObject().put("action", "toggle_timer")) },
                                onFocusToggleDnd = { sendQuickFocusAction(JSONObject().put("action", "toggle_dnd")) },
                                onScanDocument = {
                                    startActivityWithNensTransition(Intent(this@MainActivity, ContinuityCameraActivity::class.java).putExtra("scan_doc", true))
                                },
                                onOpenVoiceMemo = { startActivityWithNensTransition(Intent(this@MainActivity, VoiceMemoActivity::class.java)) },
                                onSendFiles = { pickFilesLauncher.launch(arrayOf("*/*")) },
                                onPushClipboard = ::pushClipboardNow,
                                onOpenTransfer = ::openTransferRecord,
                                loadTransferThumb = ::loadTransferThumbSuspend,
                                onCancelQueuedTransfer = { TransferQueueManager.cancel(it) },
                                onRetryQueuedTransfer = { TransferQueueManager.retry(this@MainActivity, it) },
                                onClearFinishedTransfers = { TransferQueueManager.clearFinished() },
                                onCopySnippet = ::copyPinnedSnippet,
                                onAddSnippet = ::addAndPushPinnedSnippet,
                                onPushSnippet = ::pushPinnedSnippetToPc,
                                onRemoveSnippet = ::removePinnedSnippet,
                                onRemoveTransfer = ::removeTransferRecord,
                            )

                            1 -> RemoteScreen(
                                state = st,
                                onRefresh = {
                                    uiState.update { it.copy(isRefreshing = true) }
                                    refreshRemoteStatus()
                                    refreshSystemStats()
                                    refreshAppVolumes()
                                    refreshAudioOutputs()
                                },
                                onWakePc = ::triggerWakeOnLan,
                                onRetryOnline = {
                                    uiState.update { it.copy(wakeStatusMsg = "Checking PC connection...") }
                                    refreshRemoteStatus()
                                },
                                onSelectMediaSession = { sid ->
                                    uiState.update { it.copy(selectedSessionId = sid) }
                                    fetchAlbumArtIfNeeded()
                                },
                                onMediaAction = { act -> sendRemote(act) },
                                onTogglePcAudioStream = ::togglePcAudioStream,
                                onVolumeDragState = { dragging -> volDragging = dragging },
                                onVolumeCommit = { pct ->
                                    lastVolCommitMs = SystemClock.elapsedRealtime()
                                    sendRemote("volume", pct)
                                },
                                onToggleMute = { sendRemote("mute") },
                                onBrightnessDragState = { dragging -> brightnessDragging = dragging },
                                onBrightnessLive = ::sendBrightnessLiveThrottled,
                                onBrightnessCommit = { pct ->
                                    lastBrightnessCommitMs = SystemClock.elapsedRealtime()
                                    sendBrightnessCommit(pct)
                                },
                                onScanOutputs = ::refreshAudioOutputs,
                                onSelectAudioOutput = ::selectAudioOutput,
                                onSyncAppVolumes = ::refreshAppVolumes,
                                onAppDragState = { dragging -> appDragging = dragging },
                                onAppVolumeCommit = ::commitAppVolume,
                                onAppToggleMute = ::toggleAppMute,
                                onPowerAction = { act -> sendRemote(act) },
                                onScheduleShutdownTimer = ::schedulePcShutdownTimer,
                                onCancelShutdownTimer = ::cancelPcShutdownTimer,
                                onQuickScreenshot = ::captureAndPreviewPcScreenshot,
                                onOpenWebcam = { startActivityWithNensTransition(Intent(this@MainActivity, WirelessWebcamActivity::class.java)) },
                            )

                            2 -> TrackpadScreen(
                                state = st,
                                isActiveTab = curTab == 2,
                                tpExec = tpExec,
                                ensureSocket = ::ensureTrackpadSocket,
                                onRefreshMonitors = ::loadMonitors,
                                onToggleSharp = { sharp ->
                                    Prefs.setStreamSharpMode(this@MainActivity, sharp)
                                    refreshStateFromPrefs()
                                },
                                onTogglePreferMjpeg = { preferMjpeg ->
                                    Prefs.setStreamPreferMjpeg(this@MainActivity, preferMjpeg)
                                    refreshStateFromPrefs()
                                },
                                onSelectBitratePreset = { preset ->
                                    Prefs.setStreamBitratePreset(this@MainActivity, preset)
                                    refreshStateFromPrefs()
                                },
                                onToggleDirectTouch = { direct ->
                                    Prefs.setDirectTouchMode(this@MainActivity, direct)
                                    refreshStateFromPrefs()
                                },
                                onSensitivityChange = { sens ->
                                    Prefs.setTrackpadSensitivity(this@MainActivity, sens)
                                    refreshStateFromPrefs()
                                },
                                onOpenFullscreen = { startScreen, monIdx ->
                                    HybridClient.stopActiveScreenStream()
                                    tpSocket?.cancelPendingAndClose()
                                    startActivityWithNensTransition(
                                        Intent(this@MainActivity, TrackpadActivity::class.java)
                                            .putExtra("start_screen", startScreen)
                                            .putExtra("monitor_index", monIdx),
                                    )
                                },
                            )

                            else -> SettingsScreen(
                                state = st,
                                onGrantNotifications = { openSettingsIntent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
                                onGrantAccessibility = {
                                    toast("Enable 'Nens Auto-Sync Clipboard' under Downloaded Apps")
                                    openSettingsIntent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                },
                                onGrantBatteryExemption = ::requestBatteryExemption,
                                onGrantGallery = { galleryPermLauncher.launch(PhoneGalleryHelper.requiredPermission()) },
                                onGrantOverlay = ::openOverlayPermissionSettings,
                                onCopyReadLogsCmd = ::copyReadLogsCommand,
                                onToggleStrictEncryption = { on ->
                                    Prefs.setStrictEncryptionEnabled(this@MainActivity, on)
                                    HybridClient.strictEncryptionEnabled = on
                                    refreshStateFromPrefs()
                                },
                                onOpenRouteSheet = { showRouteSheet = true },
                                onToggleMediaNotification = { on ->
                                    Prefs.setMediaNotificationEnabled(this@MainActivity, on)
                                    if (!on) {
                                        MyNotchReceiverService.clearMediaNotification(this@MainActivity)
                                    } else {
                                        uiState.value.remoteStatus?.let { MyNotchReceiverService.syncMediaStatusFromUi(it) }
                                    }
                                    refreshStateFromPrefs()
                                },
                                onSwitchPc = ::switchActivePc,
                                onRemovePc = ::removePairedPc,
                                onRePairQr = { startActivityWithNensTransition(Intent(this@MainActivity, QrScanActivity::class.java)) },
                                onUnpairConfirm = ::unpairAndClearToken,
                                onCheckUpdates = ::checkForAppUpdate,
                                onDownloadAndInstallUpdate = ::downloadAndInstallAppUpdate,
                                onToggleAutoClipSync = { on ->
                                    Prefs.setAutoClipSyncEnabled(this@MainActivity, on)
                                    refreshStateFromPrefs()
                                },
                                onToggleAutoScreenshotSync = { on ->
                                    if (on && !PhoneGalleryHelper.hasGalleryPermission(this@MainActivity)) {
                                        galleryPermLauncher.launch(PhoneGalleryHelper.requiredPermission())
                                    }
                                    Prefs.setAutoScreenshotSyncEnabled(this@MainActivity, on)
                                    refreshStateFromPrefs()
                                },
                                onToggleNotifForwarding = { on ->
                                    Prefs.setNotifForwardEnabled(this@MainActivity, on)
                                    refreshStateFromPrefs()
                                },
                                onOpenMutedAppsDialog = ::showMutedAppsDialog,
                                onTogglePcBatteryAlerts = { on ->
                                    Prefs.setPcBatteryAlertsEnabled(this@MainActivity, on)
                                    refreshStateFromPrefs()
                                },
                                onTrackpadSensitivityCommit = { sens ->
                                    Prefs.setTrackpadSensitivity(this@MainActivity, sens)
                                    refreshStateFromPrefs()
                                },
                                onRunTestLabTool = ::runTestLabTool,
                                onSelectLanguage = { lang ->
                                    Prefs.setAppLanguage(this@MainActivity, lang)
                                    refreshStateFromPrefs()
                                    AppCompatDelegate.setApplicationLocales(
                                        LocaleListCompat.forLanguageTags(lang)
                                    )
                                },
                                onExportLogs = ::exportAndShareAppLogs,
                            )
                        }
                    }

                    val miniView = LocalView.current
                    val rsMini = st.remoteStatus
                    val activeMiniSess = rsMini?.sessions?.firstOrNull { it.sessionId == st.selectedSessionId }
                        ?: rsMini?.sessions?.firstOrNull { it.isActive }
                        ?: rsMini?.sessions?.firstOrNull()
                    val miniTitle = activeMiniSess?.title?.takeIf { it.isNotBlank() } ?: rsMini?.trackTitle.orEmpty()
                    val miniArtist = activeMiniSess?.artist?.takeIf { it.isNotBlank() } ?: rsMini?.trackArtist.orEmpty()
                    val miniPlaying = activeMiniSess?.isPlaying ?: (rsMini?.isPlaying == true)
                    val miniKey = "$miniTitle|$miniArtist"
                    var dismissedMiniKey by remember { mutableStateOf<String?>(null) }
                    var miniDragX by remember(miniKey) { mutableFloatStateOf(0f) }
                    if (dismissedMiniKey != null && dismissedMiniKey != miniKey && miniPlaying) {
                        dismissedMiniKey = null
                    }
                    val showMiniBar = st.isOnline &&
                        curTab != 1 &&
                        rsMini != null &&
                        (rsMini.hasMedia || activeMiniSess != null) &&
                        miniTitle.isNotBlank() &&
                        miniPlaying &&
                        dismissedMiniKey != miniKey

                    AnimatedVisibility(
                        visible = showMiniBar,
                        enter = slideInVertically(animationSpec = MotionSpecs.SpatialIntOffsetSpring) { it / 2 } + fadeIn(tween(180)),
                        exit = slideOutVertically(animationSpec = MotionSpecs.SpatialIntOffsetSpring) { it / 2 } + fadeOut(tween(140)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, bottom = 86.dp),
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset { IntOffset(miniDragX.roundToInt(), 0) }
                                .pointerInput(miniKey) {
                                    detectHorizontalDragGestures(
                                        onDragEnd = {
                                            if (abs(miniDragX) > 110f) {
                                                HapticHelper.tap(miniView)
                                                dismissedMiniKey = miniKey
                                            }
                                            miniDragX = 0f
                                        },
                                        onDragCancel = { miniDragX = 0f },
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            miniDragX = (miniDragX + dragAmount).coerceIn(-220f, 220f)
                                        },
                                    )
                                }
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onTabSelected(1) },
                            shape = RoundedCornerShape(20.dp),
                            color = NensColors.CardElevated.copy(alpha = 0.96f),
                            border = BorderStroke(0.5.dp, NensColors.HairlineStrong),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = NensColors.AccentCyan,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = miniTitle,
                                        color = NensColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (miniArtist.isNotBlank()) {
                                        Text(
                                            text = miniArtist,
                                            color = NensColors.TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        HapticHelper.tap(miniView)
                                        sendRemote("play_pause")
                                    },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = if (miniPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = "Play or pause",
                                        tint = NensColors.TextPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    NensSpringBottomBar(
                        items = navItems,
                        selectedIndex = curTab,
                        onSelect = ::onTabSelected,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )

                    if (showPcSheet && st.pairedPcs.isNotEmpty()) {
                        ObsidianPcSelectorSheet(
                            pairedPcs = st.pairedPcs,
                            activePc = st.pairedPc,
                            activeRouteLabel = st.routeLabel,
                            isOnline = st.isOnline,
                            onSelectPc = ::switchActivePc,
                            onPairAnotherPc = {
                                startActivityWithNensTransition(Intent(this@MainActivity, QrScanActivity::class.java))
                            },
                            onDismiss = { showPcSheet = false },
                        )
                    }

                    if (showRouteSheet && st.pairedPc != null) {
                        ObsidianRouteSwitcherSheet(
                            pairedPc = st.pairedPc,
                            selectedPref = st.preferredRoute,
                            activeRouteLabel = st.routeLabel,
                            isOnline = st.isOnline,
                            routeProbing = st.routeProbing,
                            recommendation = st.routeRecommendation,
                            benchmarkResult = st.routeBenchmark,
                            benchmarkRunning = st.benchmarkRunning,
                            onRunBenchmark = ::runRouteBenchmark,
                            onSelectRoute = ::selectConnectionRoute,
                            onDismiss = { showRouteSheet = false },
                        )
                    }

                    st.screenshotPreview?.let { preview ->
                        ScreenshotPreviewDialog(
                            preview = preview,
                            onSaveScreenshot = ::saveScreenshotToGallery,
                            onShareScreenshot = ::shareScreenshotBitmap,
                            onDismiss = { uiState.update { it.copy(screenshotPreview = null) } },
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(MyNotchReceiverService.ACTION_BROADCAST_STATE)
            addAction(MyNotchReceiverService.ACTION_FOCUS_SYNCED)
        }
        ContextCompat.registerReceiver(this, stateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        refreshStateFromPrefs()
        pingNow(silent = true)
        refreshRemoteStatus()
        if (activeTabFlow.value == 1) {
            refreshSystemStats()
            refreshAppVolumes()
            refreshAudioOutputs()
        }
        registerMainNetworkWatcher()
        mainHandler.removeCallbacks(heartbeatRunnable)
        mainHandler.postDelayed(heartbeatRunnable, 30_000L)
        mainHandler.removeCallbacks(statsPollRunnable)
        mainHandler.postDelayed(statsPollRunnable, 3_000L)
    }

    override fun onResume() {
        super.onResume()
        refreshStateFromPrefs()
        uiState.update { it.copy(pcAudioStreaming = PcAudioStreamPlayer.isStreaming()) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && Prefs.isAutoClipSyncEnabled(this)) {
            ClipboardSyncHelper.captureAndPush(
                ctx = this,
                force = false,
                allowOverlay = false,
                allowActivityFallback = false,
            )
        }
    }

    override fun onPause() {
        tpSocket?.cancelPendingAndClose()
        super.onPause()
    }

    override fun onStop() {
        tpSocket?.cancelPendingAndClose()
        mainHandler.removeCallbacks(heartbeatRunnable)
        mainHandler.removeCallbacks(statsPollRunnable)
        unregisterMainNetworkWatcher()
        runCatching { unregisterReceiver(stateReceiver) }
        super.onStop()
    }

    override fun onDestroy() {
        wakeAttemptGen.incrementAndGet()
        mainNetGen.incrementAndGet()
        tpExec.execute {
            runCatching { tpSocket?.close() }
            tpSocket = null
        }
        PcAudioStreamPlayer.stop()
        tpExec.shutdown()
        mediaExec.shutdownNow()
        ioExec.shutdownNow()
        updaterExec.shutdownNow()
        transferThumbCache.evictAll()
        super.onDestroy()
    }

    private fun onTabSelected(idx: Int) {
        val prev = activeTabFlow.value
        activeTabFlow.value = idx
        if (prev == 2 && idx != 2) {
            tpSocket?.cancelPendingAndClose()
            HybridClient.stopActiveScreenStream()
        }
        if (idx == 1) {
            refreshRemoteStatus()
            refreshSystemStats()
            refreshAppVolumes()
            refreshAudioOutputs()
        } else if (idx == 2) {
            loadMonitors()
        }
    }

    private fun refreshStateFromPrefs() {
        val cfg = Prefs.getPairedPc(this)
        val allPcs = Prefs.getPairedPcs(this)
        val ips = NetworkHelper.detectLocalIps()
        val canOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        val batUnrestricted = pm?.isIgnoringBatteryOptimizations(packageName) == true
        val strictEnc = Prefs.isStrictEncryptionEnabled(this)
        val prefRoute = Prefs.getPreferredRoute(this)
        HybridClient.strictEncryptionEnabled = strictEnc
        HybridClient.preferredRoute = prefRoute

        if (lastActivePcToken != cfg?.token) {
            lastActivePcToken = cfg?.token
            runCatching {
                tpExec.execute {
                    runCatching { tpSocket?.close() }
                    tpSocket = null
                }
            }
            PcAudioStreamPlayer.stop()
            CryptoHelper.clearReplayCache()
            MyNotchReceiverService.latestFocusStatus = null
            lastArtKey = ""
            uiState.update {
                it.copy(
                    remoteStatus = null,
                    focusStatus = null,
                    systemStats = null,
                    shutdownTargetEpochMs = null,
                    albumArt = null,
                    pcAudioStreaming = false,
                    appVolumes = emptyList(),
                    audioOutputs = emptyList(),
                    monitors = emptyList(),
                    selectedSessionId = "",
                    isOnline = false,
                    routeBenchmark = null,
                )
            }
        }

        uiState.update { cur ->
            cur.copy(
                pairedPc = cfg,
                pairedPcs = allPcs,
                localIps = ips,
                appVersion = UpdateChecker.currentVersionName(this),
                phoneName = NetworkHelper.deviceName(this),
                phoneBatteryPct = NetworkHelper.batteryPercent(this),
                usbPlugged = NetworkHelper.isUsbPlugged(this),
                routeLabel = if (cfg == null) "Unpaired" else Prefs.getLastRouteStatus(this),
                preferredRoute = prefRoute,
                lastSeenText = Prefs.formatRelativeLastSeen(this),
                encV2Active = HybridClient.lastResponseUsedV2,
                isCellularOnly = NetworkHelper.isCellularOnly(this),
                pcAudioStreaming = PcAudioStreamPlayer.isStreaming(),
                focusStatus = MyNotchReceiverService.latestFocusStatus ?: cur.focusStatus,
                recentTransfers = Prefs.getHistory(this),
                pinnedSnippets = Prefs.getPinnedSnippets(this),
                permissions = PermissionsHealthState(
                    accessibilityOk = ClipboardSyncAccessibilityService.isServiceEnabled(this),
                    overlayOk = canOverlay,
                    notifListenerOk = PhoneNotifListenerService.isGranted(this),
                    batteryUnrestrictedOk = batUnrestricted,
                    galleryOk = PhoneGalleryHelper.hasGalleryPermission(this),
                    readLogsOk = ContextCompat.checkSelfPermission(this, "android.permission.READ_LOGS") == PackageManager.PERMISSION_GRANTED,
                ),
                settings = CompanionSettingsState(
                    strictEncryption = strictEnc,
                    autoClipSync = Prefs.isAutoClipSyncEnabled(this),
                    autoScreenshotSync = Prefs.isAutoScreenshotSyncEnabled(this),
                    notifForwarding = Prefs.isNotifForwardEnabled(this),
                    mutedPackageCount = Prefs.getMutedNotifPackages(this).size,
                    pcBatteryAlerts = Prefs.isPcBatteryAlertsEnabled(this),
                    trackpadSensitivity = Prefs.getTrackpadSensitivity(this),
                    directTouch = Prefs.isDirectTouchMode(this),
                    streamSharp = Prefs.isStreamSharpMode(this),
                    streamPreferMjpeg = Prefs.isStreamPreferMjpeg(this),
                    streamBitratePreset = Prefs.getStreamBitratePreset(this),
                    mediaNotificationEnabled = Prefs.isMediaNotificationEnabled(this),
                    appLanguage = Prefs.getAppLanguage(this),
                ),
            )
        }
        NensAppWidgetProvider.requestUpdate(this)
    }

    private fun refreshAllDashboardData() {
        uiState.update { it.copy(isRefreshing = true) }
        pingNow(silent = true)
        refreshRemoteStatus()
        if (activeTabFlow.value == 1) {
            refreshAppVolumes()
            refreshAudioOutputs()
        }
    }

    private fun pingNow(silent: Boolean) {
        val cfg = Prefs.getPairedPc(this) ?: run {
            uiState.update { it.copy(isRefreshing = false, isOnline = false) }
            return
        }
        ioExec.execute {
            runCatching {
                val (route, ms) = HybridClient.measurePingMs(this, cfg)
                Prefs.setLastRouteStatus(this, "Connected · $route")
                route to ms
            }.onSuccess { (route, ms) ->
                mainHandler.post {
                    refreshStateFromPrefs()
                    uiState.update {
                        it.copy(
                            isOnline = true,
                            isRefreshing = false,
                            routeLabel = "Connected · $route",
                            routeRecommendation = null,
                            encV2Active = HybridClient.lastResponseUsedV2,
                        )
                    }
                    if (!silent) toast("${cfg.pcName} · $route (${ms}ms) ✓")
                }
            }.onFailure { err ->
                mainHandler.post {
                    uiState.update { it.copy(isRefreshing = false) }
                    if (!silent) toast("Offline: ${err.message}")
                }
                probeRouteRecommendationIfManual(cfg)
            }
        }
    }

    private fun refreshRemoteStatus() {
        val cfg = Prefs.getPairedPc(this) ?: run {
            uiState.update { it.copy(remoteStatus = null, isOnline = false, isRefreshing = false, initialLoadDone = true) }
            return
        }
        ioExec.execute {
            runCatching {
                HybridClient.fetchPcRemoteStatus(this, cfg)
            }.onSuccess { st ->
                MyNotchReceiverService.syncMediaStatusFromUi(st)
                mainHandler.post {
                    wakeAttemptGen.incrementAndGet()
                    val nowMs = SystemClock.elapsedRealtime()
                    val cur = uiState.value
                    val mergedVol = if (volDragging || (nowMs - lastVolCommitMs < 1_000L)) {
                        cur.remoteStatus?.volumePct ?: st.volumePct
                    } else {
                        st.volumePct
                    }
                    val mergedBr = if (brightnessDragging || (nowMs - lastBrightnessCommitMs < 2_200L)) {
                        cur.remoteStatus?.brightnessPct ?: st.brightnessPct
                    } else {
                        st.brightnessPct
                    }
                    val finalSt = st.copy(volumePct = mergedVol, brightnessPct = mergedBr)
                    val selId = cur.selectedSessionId.takeIf { id -> finalSt.sessions.any { it.sessionId == id } }
                        ?: finalSt.sessions.firstOrNull { it.isActive }?.sessionId
                        ?: finalSt.sessions.firstOrNull()?.sessionId
                        ?: ""
                    uiState.update {
                        it.copy(
                            isOnline = true,
                            isRefreshing = false,
                            initialLoadDone = true,
                            wakeInProgress = false,
                            wakeStatusMsg = null,
                            remoteStatus = finalSt,
                            focusStatus = finalSt.focus ?: MyNotchReceiverService.latestFocusStatus ?: it.focusStatus,
                            shutdownTargetEpochMs = finalSt.shutdownTargetEpochMs,
                            selectedSessionId = selId,
                            encV2Active = HybridClient.lastResponseUsedV2,
                            routeLabel = "Connected · ${finalSt.routeLabel}",
                            routeRecommendation = null,
                            lastSeenText = Prefs.formatRelativeLastSeen(this),
                        )
                    }
                    NensPcStatusWidget.updateCacheAndRefresh(
                        ctx = this,
                        pcName = finalSt.pcName,
                        isOnline = true,
                        routeLabel = finalSt.routeLabel,
                        batteryPct = if (finalSt.hasBattery) finalSt.batteryPct else null,
                        hasBattery = finalSt.hasBattery,
                        batteryCharging = finalSt.batteryCharging,
                    )
                    val selSess = finalSt.sessions.firstOrNull { it.sessionId == selId }
                        ?: finalSt.sessions.firstOrNull { it.isActive }
                        ?: finalSt.sessions.firstOrNull()
                    NensNowPlayingWidget.updateCacheAndRefresh(
                        ctx = this,
                        title = selSess?.title?.takeIf { it.isNotBlank() } ?: finalSt.trackTitle,
                        artist = selSess?.artist?.takeIf { it.isNotBlank() } ?: finalSt.trackArtist,
                        isPlaying = selSess?.isPlaying ?: finalSt.isPlaying,
                        hasMedia = finalSt.hasMedia || (selSess != null && selSess.title.isNotBlank()),
                        pcName = finalSt.pcName,
                        isOnline = true,
                        albumArt = null,
                        updateArtFile = false,
                    )
                    fetchAlbumArtIfNeeded()
                }
            }.onFailure { err ->
                NensLog.w("Status", "Remote status poll failed", err)
                val offlineLabel = if (NetworkHelper.isCaptivePortalOrUnvalidatedWifi(this)) {
                    "Wi-Fi login required"
                } else {
                    "Offline"
                }
                Prefs.setLastRouteStatus(this, offlineLabel)
                NensNowPlayingWidget.updateCacheAndRefresh(
                    ctx = this,
                    title = "",
                    artist = "",
                    isPlaying = false,
                    hasMedia = false,
                    pcName = cfg.pcName,
                    isOnline = false,
                    albumArt = null,
                    updateArtFile = false,
                )
                NensPcStatusWidget.updateCacheAndRefresh(
                    ctx = this,
                    pcName = cfg.pcName,
                    isOnline = false,
                    routeLabel = offlineLabel,
                )
                mainHandler.post {
                    uiState.update {
                        it.copy(
                            isOnline = false,
                            isRefreshing = false,
                            initialLoadDone = true,
                            routeLabel = offlineLabel,
                            lastSeenText = Prefs.formatRelativeLastSeen(this),
                            wakeStatusMsg = err.message,
                        )
                    }
                }
                probeRouteRecommendationIfManual(cfg)
            }
        }
    }

    private fun fetchAlbumArtIfNeeded() {
        val cfg = Prefs.getPairedPc(this) ?: return
        val st = uiState.value.remoteStatus ?: return
        val selId = uiState.value.selectedSessionId
        val activeSession = st.sessions.firstOrNull { it.sessionId == selId }
            ?: st.sessions.firstOrNull { it.isActive }
            ?: st.sessions.firstOrNull()
        val hasMedia = st.hasMedia || activeSession != null
        if (!hasMedia) {
            lastArtKey = ""
            uiState.update { it.copy(albumArt = null) }
            return
        }
        val title = activeSession?.title ?: st.trackTitle
        val artist = activeSession?.artist ?: st.trackArtist
        val key = "$title|$artist|$selId"
        if (key == lastArtKey && uiState.value.albumArt != null) return
        lastArtKey = key
        mediaExec.execute {
            val bmp = HybridClient.fetchAlbumArt(this, cfg, selId)
            NensNowPlayingWidget.updateCacheAndRefresh(
                ctx = this,
                title = title,
                artist = artist,
                isPlaying = activeSession?.isPlaying ?: st.isPlaying,
                hasMedia = true,
                pcName = st.pcName,
                isOnline = true,
                albumArt = bmp,
                updateArtFile = true,
            )
            mainHandler.post {
                if (lastArtKey == key) {
                    uiState.update { it.copy(albumArt = bmp) }
                }
            }
        }
    }

    private fun sendRemote(action: String, volPct: Int? = null) {
        val cfg = Prefs.getPairedPc(this) ?: return
        val sid = if (action in setOf("play", "pause", "play_pause", "next", "prev")) {
            uiState.value.selectedSessionId
        } else {
            ""
        }
        ioExec.execute {
            runCatching {
                HybridClient.sendPcRemoteAction(cfg, action, volPct, sid)
            }.onSuccess { res ->
                mainHandler.post {
                    when (action) {
                        "lock" -> toast("PC Locked ✓")
                        "monitor_off" -> toast("Display off ✓")
                        "sleep" -> toast("Sleep sent ✓")
                        "restart" -> toast("Restarting PC...")
                        "shutdown" -> toast("Shutting down PC...")
                        "mute" -> {
                            uiState.update { cur ->
                                cur.copy(
                                    remoteStatus = cur.remoteStatus?.copy(
                                        muted = res.muted ?: !cur.remoteStatus.muted,
                                        volumePct = res.volumePct ?: cur.remoteStatus.volumePct,
                                    )
                                )
                            }
                        }
                        "volume" -> {
                            uiState.update { cur ->
                                cur.copy(
                                    remoteStatus = cur.remoteStatus?.copy(
                                        volumePct = res.volumePct ?: (volPct ?: cur.remoteStatus.volumePct),
                                        muted = res.muted ?: cur.remoteStatus.muted,
                                    )
                                )
                            }
                        }
                    }
                }
                if (action !in setOf("sleep", "restart", "shutdown")) {
                    Thread.sleep(90)
                    refreshRemoteStatus()
                }
            }.onFailure { err ->
                mainHandler.post { toast("Action failed: ${err.message}") }
            }
        }
    }

    private fun sendBrightnessLiveThrottled(pct: Int) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBrightnessLiveMs < 75L) return
        lastBrightnessLiveMs = now
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.setBrightness(cfg, pct, this) }
        }
    }

    private fun sendBrightnessCommit(pct: Int) {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching {
                HybridClient.setBrightness(cfg, pct, this)
            }.onSuccess { res ->
                mainHandler.post {
                    uiState.update { cur ->
                        cur.copy(
                            remoteStatus = cur.remoteStatus?.copy(
                                brightnessPct = res.brightnessPct ?: pct
                            )
                        )
                    }
                }
            }.onFailure { err ->
                mainHandler.post { toast("Brightness failed: ${err.message}") }
            }
        }
    }

    private fun togglePcAudioStream() {
        if (PcAudioStreamPlayer.isStreaming()) {
            PcAudioStreamPlayer.stop()
            uiState.update { it.copy(pcAudioStreaming = false) }
            return
        }
        val cfg = Prefs.getPairedPc(this) ?: run {
            toast("Pair your PC first")
            return
        }
        PcAudioStreamPlayer.start(this, cfg) { streaming, msg ->
            mainHandler.post {
                uiState.update { it.copy(pcAudioStreaming = streaming) }
                if (!msg.isNullOrBlank()) toast(msg)
            }
        }
    }

    private fun refreshAudioOutputs() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.fetchAudioOutputs(this, cfg) }
                .onSuccess { list ->
                    mainHandler.post { uiState.update { it.copy(audioOutputs = list) } }
                }
        }
    }

    private fun selectAudioOutput(id: String) {
        val cfg = Prefs.getPairedPc(this) ?: return
        val prev = uiState.value.audioOutputs
        uiState.update { cur ->
            cur.copy(audioOutputs = cur.audioOutputs.map { it.copy(isDefault = it.id == id) })
        }
        ioExec.execute {
            runCatching { HybridClient.setAudioOutput(cfg, id) }
                .onSuccess {
                    mainHandler.post { toast("Audio output switched ✓") }
                    refreshAudioOutputs()
                }
                .onFailure { err ->
                    mainHandler.post {
                        uiState.update { it.copy(audioOutputs = prev) }
                        toast("Output switch failed: ${err.message}")
                    }
                }
        }
    }

    private fun refreshAppVolumes() {
        val cfg = Prefs.getPairedPc(this) ?: return
        val now = SystemClock.elapsedRealtime()
        if (appDragging || (now - lastAppMixCommitMs < 1_000L)) return
        ioExec.execute {
            runCatching { HybridClient.fetchAppVolumes(this, cfg) }
                .onSuccess { apps ->
                    mainHandler.post {
                        if (!appDragging) {
                            uiState.update { it.copy(appVolumes = apps) }
                        }
                    }
                }
        }
    }

    private fun commitAppVolume(pid: Int, pct: Int) {
        val cfg = Prefs.getPairedPc(this) ?: return
        lastAppMixCommitMs = SystemClock.elapsedRealtime()
        uiState.update { cur ->
            cur.copy(
                appVolumes = cur.appVolumes.map {
                    if (it.pid == pid) it.copy(volumePct = pct, muted = false) else it
                }
            )
        }
        ioExec.execute {
            runCatching { HybridClient.setAppVolume(cfg, pid, pct, false) }
        }
    }

    private fun toggleAppMute(pid: Int, targetMute: Boolean) {
        val cfg = Prefs.getPairedPc(this) ?: return
        lastAppMixCommitMs = SystemClock.elapsedRealtime()
        uiState.update { cur ->
            cur.copy(
                appVolumes = cur.appVolumes.map {
                    if (it.pid == pid) it.copy(muted = targetMute) else it
                }
            )
        }
        ioExec.execute {
            runCatching { HybridClient.setAppVolume(cfg, pid, null, targetMute) }
        }
    }

    private fun refreshSystemStats() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.fetchSystemStats(this, cfg) }
                .onSuccess { stats ->
                    NensPcStatusWidget.updateCacheAndRefresh(
                        ctx = this,
                        pcName = cfg.pcName,
                        isOnline = true,
                        routeLabel = uiState.value.routeLabel.removePrefix("Connected · "),
                        cpuPct = stats.cpuPct,
                        ramPct = stats.ramPct,
                    )
                    mainHandler.post { uiState.update { it.copy(systemStats = stats) } }
                }
        }
    }

    private fun sendQuickFocusAction(payload: JSONObject) {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching {
                HybridClient.sendFocusAction(cfg, payload) ?: HybridClient.fetchFocusStatus(this, cfg)
            }.onSuccess { updated ->
                mainHandler.post { uiState.update { it.copy(focusStatus = updated) } }
            }.onFailure { err ->
                mainHandler.post { toast("Focus sync failed: ${err.message}") }
            }
        }
    }

    private fun schedulePcShutdownTimer(minutes: Int) {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.scheduleShutdownTimer(this, cfg, minutes) }
                .onSuccess { (targetEpochMs, _) ->
                    mainHandler.post {
                        uiState.update { it.copy(shutdownTargetEpochMs = targetEpochMs) }
                        toast("PC shutdown scheduled in ${minutes}m ✓")
                    }
                }
                .onFailure { err ->
                    mainHandler.post { toast("Shutdown timer failed: ${err.message}") }
                }
        }
    }

    private fun cancelPcShutdownTimer() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.cancelShutdownTimer(this, cfg) }
                .onSuccess {
                    mainHandler.post {
                        uiState.update { it.copy(shutdownTargetEpochMs = null) }
                        toast("Shutdown timer cancelled ✓")
                    }
                }
                .onFailure { err ->
                    mainHandler.post { toast("Cancel failed: ${err.message}") }
                }
        }
    }

    private fun triggerWakeOnLan() {
        val cfg = Prefs.getPairedPc(this) ?: return
        if (cfg.pcMac.isBlank()) {
            toast("No PC MAC stored — scan QR once from Nens Settings")
            return
        }
        if (NetworkHelper.isCellularOnly(this)) {
            val hint = "Wake-on-LAN requires Wi-Fi on the same LAN as ${cfg.pcName} (Wi-Fi wakes Sleep S3; Ethernet for Shutdown S5)."
            uiState.update { it.copy(isCellularOnly = true, wakeStatusMsg = hint) }
            toast("Connect to Wi-Fi on your PC's LAN to send Wake-on-LAN")
            return
        }
        val myGen = wakeAttemptGen.incrementAndGet()
        uiState.update { it.copy(wakeInProgress = true, wakeStatusMsg = "Sending Wake-on-LAN magic packet...") }
        ioExec.execute {
            WakeOnLanHelper.sendMagicPacket(cfg.pcMac)
                .onSuccess {
                    mainHandler.post {
                        if (wakeAttemptGen.get() == myGen) {
                            uiState.update { it.copy(wakeStatusMsg = "Magic packet sent — waiting for ${cfg.pcName}...") }
                            pollWakeAttempt(cfg, myGen, 1)
                        }
                    }
                }
                .onFailure { err ->
                    mainHandler.post {
                        uiState.update {
                            it.copy(wakeInProgress = false, wakeStatusMsg = "WoL failed: ${err.message}")
                        }
                    }
                }
        }
    }

    private fun pollWakeAttempt(cfg: PairedPcConfig, gen: Long, attempt: Int) {
        if (wakeAttemptGen.get() != gen) return
        if (attempt > 15) {
            uiState.update {
                it.copy(
                    wakeInProgress = false,
                    wakeStatusMsg = "No response after 30s — check Ethernet/BIOS WoL or retry.",
                )
            }
            return
        }
        mainHandler.postDelayed({
            if (wakeAttemptGen.get() != gen) return@postDelayed
            ioExec.execute {
                val ok = runCatching { HybridClient.sendHello(this, cfg, isPair = false) }.isSuccess
                mainHandler.post {
                    if (wakeAttemptGen.get() != gen) return@post
                    if (ok) {
                        uiState.update { it.copy(isOnline = true, wakeInProgress = false, wakeStatusMsg = null) }
                        refreshRemoteStatus()
        refreshStateFromPrefs()
                    } else {
                        uiState.update { it.copy(wakeStatusMsg = "Waking ${cfg.pcName}... ($attempt/15)") }
                        pollWakeAttempt(cfg, gen, attempt + 1)
                    }
                }
            }
        }, 2_000L)
    }

    private fun pushClipboardNow() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ClipboardPushActivity.pushCurrentClipboard(this, cfg) { msg ->
            mainHandler.post { toast(msg) }
        }
    }

    private fun captureAndPreviewPcScreenshot() {
        val cfg = Prefs.getPairedPc(this) ?: run {
            toast("Pair your PC first")
            return
        }
        ioExec.execute {
            runCatching {
                val (bytes, route) = HybridClient.fetchPcScreenshot(this, cfg, 0)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: error("Invalid JPEG screenshot")
                Triple(bmp, cfg.pcName, route)
            }.onSuccess { preview ->
                mainHandler.post {
                    uiState.update { it.copy(screenshotPreview = preview) }
                }
            }.onFailure { err ->
                mainHandler.post { toast("Screenshot failed: ${err.message}") }
            }
        }
    }

    private fun saveScreenshotToGallery(bmp: Bitmap, pcName: String) {
        ioExec.execute {
            runCatching {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val name = "Nens_${pcName}_$stamp.jpg"
                val cv = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Nens")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                    ?: error("MediaStore insert failed")
                contentResolver.openOutputStream(uri)?.use { os ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, os)
                } ?: error("Output stream unavailable")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    contentResolver.update(uri, done, null, null)
                }
            }.onSuccess {
                mainHandler.post {
                    toast("Saved screenshot to Pictures/Nens ✓")
                    uiState.update { it.copy(screenshotPreview = null) }
                }
            }.onFailure { err ->
                mainHandler.post { toast("Save failed: ${err.message}") }
            }
        }
    }

    private fun shareScreenshotBitmap(bmp: Bitmap) {
        ioExec.execute {
            runCatching {
                val dir = File(cacheDir, "screenshots").apply { mkdirs() }
                val f = File(dir, "nens_pc_screenshot.jpg")
                FileOutputStream(f).use { fos -> bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos) }
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }.onSuccess { sendIntent ->
                mainHandler.post {
                    uiState.update { it.copy(screenshotPreview = null) }
                    startActivity(Intent.createChooser(sendIntent, "Share PC Screenshot"))
                }
            }.onFailure { err ->
                mainHandler.post { toast("Share failed: ${err.message}") }
            }
        }
    }

    private fun openTransferRecord(rec: TransferRecord) {
        val raw = rec.uriString ?: return
        runCatching {
            val uri = Uri.parse(raw)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, rec.mimeType ?: "*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, "Open ${rec.fileName}"))
        }.onFailure {
            toast("Unable to open ${rec.fileName}")
        }
    }

    private suspend fun loadTransferThumbSuspend(rec: TransferRecord): Bitmap? {
        val raw = rec.uriString ?: return null
        transferThumbCache.get(raw)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(raw)
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    contentResolver.loadThumbnail(uri, Size(128, 128), null)
                } else {
                    contentResolver.openInputStream(uri)?.use { inp ->
                        BitmapFactory.decodeStream(inp, null, BitmapFactory.Options().apply { inSampleSize = 4 })
                    }
                }
                if (bmp != null) transferThumbCache.put(raw, bmp)
                bmp
            }.getOrNull()
        }
    }

    private fun ensureTrackpadSocket(): HybridClient.TrackpadSocketClient? {
        val cfg = Prefs.getPairedPc(this) ?: return null
        val existing = tpSocket
        if (existing != null) return existing
        return HybridClient.TrackpadSocketClient(cfg).also { tpSocket = it }
    }

    private fun loadMonitors() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.fetchMonitors(cfg) }
                .onSuccess { list -> mainHandler.post { uiState.update { it.copy(monitors = list) } } }
        }
    }

    private fun unpairAndClearToken() {
        runCatching {
            tpExec.execute {
                runCatching { tpSocket?.close() }
                tpSocket = null
            }
        }
        PcAudioStreamPlayer.stop()
        Prefs.clearPairedPc(this)
        MyNotchReceiverService.stopForUnpair(this)
        MyNotchReceiverService.latestFocusStatus = null
        lastArtKey = ""
        uiState.update {
            it.copy(
                pairedPc = null,
                isOnline = false,
                remoteStatus = null,
                focusStatus = null,
                systemStats = null,
                shutdownTargetEpochMs = null,
                albumArt = null,
                pcAudioStreaming = false,
                appVolumes = emptyList(),
                audioOutputs = emptyList(),
                monitors = emptyList(),
                selectedSessionId = "",
                routeLabel = "Unpaired",
            )
        }
        refreshStateFromPrefs()
        toast("Unpaired & token cleared ✓")
    }

    private fun switchActivePc(target: PairedPcConfig) {
        Prefs.setActivePc(this, target.token)
        Prefs.setLastRouteStatus(this, "Switching...")
        uiState.update { it.copy(routeRecommendation = null) }
        refreshStateFromPrefs()
        refreshAllDashboardData()
        toast("Switched active PC to ${target.pcName}")
    }

    private fun selectConnectionRoute(pref: ConnectionRoutePref) {
        Prefs.setPreferredRoute(this, pref)
        HybridClient.preferredRoute = pref
        HybridClient.clearRouteCache()
        uiState.update {
            it.copy(
                preferredRoute = pref,
                routeRecommendation = null,
                routeProbing = true,
                routeLabel = if (pref == ConnectionRoutePref.AUTO) "Checking..." else "${pref.displayLabel}...",
            )
        }
        val cfg = Prefs.getPairedPc(this) ?: run {
            uiState.update { it.copy(routeProbing = false) }
            return
        }
        ioExec.execute {
            runCatching {
                HybridClient.fetchPcRemoteStatus(this, cfg)
            }.onSuccess { st ->
                MyNotchReceiverService.syncMediaStatusFromUi(st)
                mainHandler.post {
                    uiState.update {
                        it.copy(
                            isOnline = true,
                            routeProbing = false,
                            routeRecommendation = null,
                            remoteStatus = st,
                            routeLabel = "Connected · ${st.routeLabel}",
                            encV2Active = HybridClient.lastResponseUsedV2,
                        )
                    }
                    toast("Connected via ${st.routeLabel} ✓")
                }
            }.onFailure {
                val probes = if (pref != ConnectionRoutePref.AUTO) {
                    HybridClient.probeConfiguredRoutes(cfg, this, exclude = pref)
                } else {
                    emptyList()
                }
                val rec = RouteRecommendationEngine.buildRecommendation(pref, probes)
                mainHandler.post {
                    uiState.update {
                        it.copy(
                            isOnline = false,
                            routeProbing = false,
                            routeRecommendation = rec,
                            routeLabel = if (pref == ConnectionRoutePref.AUTO) "Offline" else "${pref.displayLabel} (Offline)",
                        )
                    }
                }
            }
        }
    }

    private fun probeRouteRecommendationIfManual(cfg: PairedPcConfig) {
        val pref = Prefs.getPreferredRoute(this)
        if (pref == ConnectionRoutePref.AUTO) return
        val probes = HybridClient.probeConfiguredRoutes(cfg, this, exclude = pref)
        val rec = RouteRecommendationEngine.buildRecommendation(pref, probes)
        mainHandler.post {
            if (Prefs.getPreferredRoute(this) == pref && !uiState.value.isOnline) {
                uiState.update { it.copy(routeRecommendation = rec) }
            }
        }
    }

    private fun removePairedPc(target: PairedPcConfig) {
        val remaining = Prefs.removePairedPc(this, target.token)
        if (remaining == null) {
            MyNotchReceiverService.stopForUnpair(this)
            toast("Removed ${target.pcName} (unpaired)")
        } else {
            toast("Removed ${target.pcName}; active: ${remaining.pcName}")
        }
        refreshStateFromPrefs()
        if (remaining != null) {
            refreshAllDashboardData()
        }
    }

    private fun checkForAppUpdate() {
        uiState.update { it.copy(updateChecking = true, updateStatusMsg = "Checking GitHub Releases...") }
        updaterExec.execute {
            runCatching { UpdateChecker.checkLatestRelease(this) }
                .onSuccess { upd ->
                    mainHandler.post {
                        if (upd != null) {
                            uiState.update {
                                it.copy(
                                    updateChecking = false,
                                    availableUpdateTag = upd.versionTag,
                                    availableUpdateUrl = upd.apkUrl,
                                    availableUpdateChecksumUrl = upd.checksumUrl,
                                    updateStatusMsg = "Update ${upd.versionTag} available!",
                                )
                            }
                        } else {
                            uiState.update {
                                it.copy(
                                    updateChecking = false,
                                    availableUpdateTag = null,
                                    availableUpdateUrl = null,
                                    availableUpdateChecksumUrl = null,
                                    updateStatusMsg = "You are on the latest version (v${UpdateChecker.currentVersionName(this)}).",
                                )
                            }
                        }
                    }
                }
                .onFailure { err ->
                    mainHandler.post {
                        uiState.update {
                            it.copy(
                                updateChecking = false,
                                updateStatusMsg = "Update check failed: ${err.message}",
                            )
                        }
                    }
                }
        }
    }

    private fun downloadAndInstallAppUpdate() {
        val url = uiState.value.availableUpdateUrl ?: return
        val cUrl = uiState.value.availableUpdateChecksumUrl
        uiState.update { it.copy(updateDownloadProgress = 0.02f, updateStatusMsg = "Downloading APK...") }
        updaterExec.execute {
            runCatching {
                UpdateChecker.downloadAndVerifyApk(this, url, cUrl) { frac, msg ->
                    mainHandler.post {
                        uiState.update { it.copy(updateDownloadProgress = frac, updateStatusMsg = msg) }
                    }
                }
            }.onSuccess { apk ->
                mainHandler.post {
                    uiState.update {
                        it.copy(updateDownloadProgress = null, updateStatusMsg = "Launching Android installer...")
                    }
                    val started = runCatching { UpdateChecker.launchApkInstaller(this, apk) }.getOrDefault(false)
                    if (!started) {
                        toast("Allow 'Install unknown apps' for Nens Companion, then tap Install again")
                    }
                }
            }.onFailure { err ->
                mainHandler.post {
                    uiState.update {
                        it.copy(
                            updateDownloadProgress = null,
                            updateStatusMsg = "Update failed: ${err.message}",
                        )
                    }
                    toast("Update failed: ${err.message}")
                }
            }
        }
    }

    private fun runTestLabTool(id: Int) {
        val cfg = Prefs.getPairedPc(this) ?: run {
            uiState.update { it.copy(testLabResult = "Pair with a Nens PC first.") }
            return
        }
        uiState.update { it.copy(testLabRunning = true, testLabResult = "Running tool #$id...") }
        ioExec.execute {
            val outMsg = runCatching {
                when (id) {
                    1 -> {
                        val (route, ms) = HybridClient.measurePingMs(this, cfg)
                        val v2Tag = if (HybridClient.lastResponseUsedV2) "AES-256-GCM v2" else "AES-256-GCM v1"
                        "$v2Tag Ping OK: ${cfg.pcName} via $route in ${ms}ms ✓"
                    }
                    2 -> {
                        val route = HybridClient.sendClipboardTextToPc(this, cfg, "Nens Test Lab Clipboard ✓")
                        "Pushed encrypted clipboard via $route ✓"
                    }
                    3 -> {
                        val st0 = HybridClient.fetchPcRemoteStatus(this, cfg)
                        val apps = HybridClient.fetchAppVolumes(this, cfg)
                        val targetVol = if (st0.volumePct <= 90) st0.volumePct + 5 else st0.volumePct - 5
                        HybridClient.sendPcRemoteAction(cfg, "volume", targetVol)
                        Thread.sleep(160)
                        HybridClient.sendPcRemoteAction(cfg, "volume", st0.volumePct)
                        "Vol Roundtrip (${st0.volumePct}% -> $targetVol% -> ${st0.volumePct}%): OK · ${apps.size} App Mixer session(s)"
                    }
                    4 -> {
                        val foc = HybridClient.fetchFocusStatus(this, cfg)
                        val clips = HybridClient.fetchPcClipboardHistory(this, cfg)
                        "Focus Sync OK (${foc.channels.size} sounds, ${foc.remainingSecs}s) · ${clips.size} clipboard item(s)"
                    }
                    5 -> {
                        val h = HybridClient.checkScreenHealth(cfg)
                        val mons = HybridClient.fetchMonitors(cfg)
                        "Screen Health: ok=${h.ok} · backend=${h.backend} · h264=${h.h264Supported} · ${mons.size} monitor(s), ${h.activeStreams} stream(s)"
                    }
                    else -> {
                        HybridClient.sendPhoneNotificationToPc(
                            cfg = cfg,
                            appName = "Nens Companion",
                            title = "Test Lab Notification",
                            bodyText = "Encrypted link from ${NetworkHelper.deviceName(this)}",
                            isCall = false,
                        )
                        "Test notification sent to ${cfg.pcName} Notch ✓"
                    }
                }
            }.getOrElse { err -> "Tool #$id failed: ${err.message}" }

            mainHandler.post {
                uiState.update { it.copy(testLabRunning = false, testLabResult = outMsg) }
                refreshRemoteStatus()
            }
        }
    }

    private fun openSettingsIntent(action: String) {
        runCatching { startActivity(Intent(action)) }
            .onFailure { toast("Unable to open Android settings") }
    }

    private fun openOverlayPermissionSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        } else {
            return
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) }
        }
    }

    private fun requestBatteryExemption() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = getSystemService(POWER_SERVICE) as? PowerManager
            if (pm?.isIgnoringBatteryOptimizations(packageName) == true) {
                toast("Battery optimization already unrestricted ✓")
                return
            }
            val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            runCatching { startActivity(i) }.onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            }
        }
    }

    private fun copyReadLogsCommand() {
        val cmd = "adb shell pm grant $packageName android.permission.READ_LOGS"
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Nens ADB Command", cmd))
        toast("Copied ADB command ✓")
    }

    private fun exportAndShareAppLogs() {
        ioExec.execute {
            runCatching {
                val (file, uri) = NensLog.exportLogFile(this)
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, file.name)
                    clipData = ClipData.newRawUri(file.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }.onSuccess { sendIntent ->
                mainHandler.post {
                    startActivity(
                        Intent.createChooser(sendIntent, getString(R.string.settings_export_logs))
                    )
                }
            }.onFailure { err ->
                NensLog.e("DiagExport", "Failed exporting app logs", err)
                mainHandler.post {
                    toast(getString(R.string.settings_export_logs_fail, err.message ?: "error"))
                }
            }
        }
    }

    private fun showMutedAppsDialog() {
        val pm = packageManager
        val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != packageName }
            .map { pm.getApplicationLabel(it).toString() to it.packageName }
            .sortedBy { it.first.lowercase() }
        if (installed.isEmpty()) {
            toast("No user apps found")
            return
        }
        val muted = Prefs.getMutedNotifPackages(this).toMutableSet()
        val labels = installed.map { it.first }.toTypedArray()
        val checked = BooleanArray(installed.size) { idx -> muted.contains(installed[idx].second) }
        AlertDialog.Builder(this)
            .setTitle("Mute Notification Forwarding For:")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val pkg = installed[which].second
                if (isChecked) muted.add(pkg) else muted.remove(pkg)
            }
            .setPositiveButton("Save") { _, _ ->
                Prefs.setMutedNotifPackages(this, muted)
        refreshStateFromPrefs()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun registerMainNetworkWatcher() {
        unregisterMainNetworkWatcher()
        val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                TransferQueueManager.onNetworkChanged(this@MainActivity)
                scheduleMainReconnect()
            }

            override fun onLost(network: Network) {
                scheduleMainReconnect()
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: android.net.LinkProperties) {
                TransferQueueManager.onNetworkChanged(this@MainActivity)
                scheduleMainReconnect()
            }
        }
        mainNetCallback = cb
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.registerNetworkCallback(req, cb) }
    }

    private fun unregisterMainNetworkWatcher() {
        val cb = mainNetCallback ?: return
        mainNetCallback = null
        val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    private fun scheduleMainReconnect() {
        val gen = mainNetGen.incrementAndGet()
        val delays = longArrayOf(450L, 2_000L, 5_000L)
        fun attempt(idx: Int) {
            if (idx >= delays.size || mainNetGen.get() != gen) return
            mainHandler.postDelayed({
                if (mainNetGen.get() != gen) return@postDelayed
                val cfg = Prefs.getPairedPc(this) ?: return@postDelayed
                ioExec.execute {
                    val ok = runCatching {
                        HybridClient.sendHello(this, cfg, isPair = false)
                        HybridClient.fetchPcRemoteStatus(this, cfg)
                    }.isSuccess
                    mainHandler.post {
                        if (mainNetGen.get() != gen) return@post
                        if (ok) {
        refreshStateFromPrefs()
                            refreshRemoteStatus()
                        } else {
                            attempt(idx + 1)
                        }
                    }
                }
            }, delays[idx])
        }
        attempt(0)
    }

    private fun runRouteBenchmark() {
        val cfg = Prefs.getPairedPc(this) ?: return
        if (uiState.value.benchmarkRunning) return
        uiState.update { it.copy(benchmarkRunning = true) }
        ioExec.execute {
            val res = runCatching { HybridClient.benchmarkAllRoutes(this, cfg) }.getOrNull()
            mainHandler.post {
                uiState.update {
                    it.copy(
                        routeBenchmark = res ?: it.routeBenchmark,
                        benchmarkRunning = false,
                    )
                }
            }
        }
    }

    private fun copyPinnedSnippet(snippet: PinnedSnippet) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Nens Snippet", snippet.text))
        toast("Copied snippet ✓")
    }

    private fun addAndPushPinnedSnippet(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        Prefs.addPinnedSnippet(this, clean, "phone")
        refreshStateFromPrefs()
        val cfg = Prefs.getPairedPc(this) ?: run {
            toast("Snippet pinned locally ✓")
            return
        }
        ioExec.execute {
            runCatching { HybridClient.sendClipboardTextToPc(this, cfg, clean, pin = true) }
                .onSuccess { route -> mainHandler.post { toast("Pinned to PC · $route ✓") } }
                .onFailure { mainHandler.post { toast("Pinned locally (PC offline)") } }
        }
    }

    private fun pushPinnedSnippetToPc(snippet: PinnedSnippet) {
        val cfg = Prefs.getPairedPc(this) ?: run {
            toast("Pair a PC first")
            return
        }
        ioExec.execute {
            runCatching { HybridClient.sendClipboardTextToPc(this, cfg, snippet.text, pin = true) }
                .onSuccess { route -> mainHandler.post { toast("Pinned to PC · $route ✓") } }
                .onFailure { err -> mainHandler.post { toast("Push failed: ${err.message}") } }
        }
    }

    private fun removePinnedSnippet(snippet: PinnedSnippet) {
        Prefs.removePinnedSnippet(this, snippet.id)
        refreshStateFromPrefs()
    }

    private fun removeTransferRecord(record: TransferRecord) {
        Prefs.removeHistoryItem(this, record.timestampMs)
        refreshStateFromPrefs()
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
