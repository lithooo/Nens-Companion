package com.mynotch.companion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class MyNotchReceiverService : Service() {
    companion object {
        const val ACTION_BROADCAST_STATE = "com.mynotch.companion.STATE_UPDATED"
        const val ACTION_FOCUS_SYNCED = "com.mynotch.companion.FOCUS_SYNCED"
        const val ACTION_CLIPBOARD_UPDATED = "com.mynotch.companion.CLIPBOARD_UPDATED"
        const val ACTION_TRANSPORT_CHANGED = "com.mynotch.companion.TRANSPORT_CHANGED"
        const val EXTRA_WS_CONNECTED = "ws_connected"
        const val EXTRA_ROUTE_LABEL = "route_label"
        const val EXTRA_RECONNECTING = "reconnecting"
        const val ACTION_MEDIA_PREV = "com.mynotch.companion.MEDIA_PREV"
        const val ACTION_MEDIA_PLAY_PAUSE = "com.mynotch.companion.MEDIA_PLAY_PAUSE"
        const val ACTION_MEDIA_NEXT = "com.mynotch.companion.MEDIA_NEXT"
        const val ACTION_MEDIA_DISMISSED = "com.mynotch.companion.MEDIA_DISMISSED"
        const val ACTION_FOCUS_PAUSE = "com.mynotch.companion.FOCUS_PAUSE"
        @Volatile
        var pcFocusDndActive: Boolean = false
        @Volatile
        var latestFocusStatus: RemoteFocusStatus? = null
        @Volatile
        var activeInstance: MyNotchReceiverService? = null

        fun updateLatestFocusStatus(focus: RemoteFocusStatus) {
            latestFocusStatus = focus
            pcFocusDndActive = focus.deepFocus
            activeInstance?.syncFocusNotification(focus)
        }
        private const val CH_SERVICE = "mynotch_sync_service"
        private const val CH_TRANSFER = "mynotch_transfers"
        private const val CH_MEDIA = "mynotch_pc_media"
        private const val CH_PC_EVENTS = "nens_pc_events"
        private const val CH_FOCUS = "nens_focus_timer"
        private const val NOTIF_SERVICE_ID = 1001
        private const val NOTIF_MEDIA_ID = 1002
        private const val NOTIF_FOCUS_ID = 1003

        fun syncMediaStatusFromUi(st: RemotePcStatus) {
            activeInstance?.let { svc ->
                svc.workerPool.execute { svc.updateLockscreenMedia(st) }
            }
        }

        fun start(ctx: Context) {
            val intent = Intent(ctx, MyNotchReceiverService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ctx.startForegroundService(intent)
                } else {
                    ctx.startService(intent)
                }
            }.onFailure { err ->
                android.util.Log.w("MyNotchReceiverSvc", "Deferred foreground start from background: ${err.message}")
            }
        }

        fun ensureChannels(ctx: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.createNotificationChannel(
                    NotificationChannel(CH_SERVICE, "Nens Sync Service", NotificationManager.IMPORTANCE_MIN).apply {
                        setShowBadge(false)
                        description = "Keeps Nens ready to receive files over Wi-Fi and Tailscale"
                    }
                )
                nm.createNotificationChannel(
                    NotificationChannel(CH_TRANSFER, "File Transfers", NotificationManager.IMPORTANCE_HIGH).apply {
                        description = "Completed and active PC <-> Phone transfers"
                    }
                )
                nm.createNotificationChannel(
                    NotificationChannel(CH_MEDIA, "PC Media Controller", NotificationManager.IMPORTANCE_LOW).apply {
                        setShowBadge(false)
                        setSound(null, null)
                        enableVibration(false)
                        description = "Lockscreen & Bluetooth media controls synced with Nens PC"
                    }
                )
                nm.createNotificationChannel(
                    NotificationChannel(CH_PC_EVENTS, "PC Tasks & Downloads", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "Completed PC transforms, screen recordings, and Focus timers"
                    }
                )
                nm.createNotificationChannel(
                    NotificationChannel(CH_FOCUS, "Focus Timer Sync", NotificationManager.IMPORTANCE_LOW).apply {
                        setShowBadge(false)
                        setSound(null, null)
                        enableVibration(false)
                        description = "Active Focus / Pomodoro countdown synced from Nens PC"
                    }
                )
            }
        }

        fun clearMediaNotification(ctx: Context) {
            activeInstance?.let { svc ->
                runCatching {
                    svc.mediaSession?.isActive = false
                }
            }
            runCatching {
                val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(NOTIF_MEDIA_ID)
                nm.cancel(NOTIF_FOCUS_ID)
            }
            CryptoHelper.clearReplayCache()
        }

        fun stopForUnpair(ctx: Context) {
            clearMediaNotification(ctx)
            runCatching {
                ctx.stopService(Intent(ctx, MyNotchReceiverService::class.java))
            }
        }
    }

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var udpAnnounceSocket: DatagramSocket? = null
    private val workerPool = Executors.newCachedThreadPool()
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    private var clipMgr: ClipboardManager? = null
    private var clipLogProcess: Process? = null
    private var clipLogThread: Thread? = null
    @Volatile
    private var lastPcClipInjectMs: Long = 0L
    private val bgClipListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (System.currentTimeMillis() - lastPcClipInjectMs < 1_500L) return@OnPrimaryClipChangedListener
        android.util.Log.i("NensClipSync", "OnPrimaryClipChangedListener fired in receiver service")
        ClipboardSyncHelper.scheduleBackgroundSync(this, 80L, allowActivityFallback = false)
    }
    private var lastReportedPct = -1
    private var lastReportedChg: Boolean? = null
    private var lastBatteryPushMs = 0L
    private var screenshotObserver: ContentObserver? = null
    private var screenshotSyncPending: Runnable? = null
    @Volatile
    private var serviceStartSec: Long = System.currentTimeMillis() / 1000L
    private var heartbeatFuture: java.util.concurrent.ScheduledFuture<*>? = null
    private val netSyncGen = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var lastPcBatteryAlertState: Int = 0 // 0=normal, 1=low, 2=full
    @Volatile
    private var isScreenInteractive: Boolean = true
    private var mediaSession: MediaSession? = null
    private var cachedAlbumKey: String = ""
    private var cachedAlbumArt: Bitmap? = null
    @Volatile
    private var dismissedTrackKey: String? = null
    private var wsClient: NensWebSocketClient? = null
    @Volatile
    private var lastWsClipId: Long = -1L

    fun forceReconnectNow() {
        HybridClient.clearRouteCache()
        wsClient?.forceReconnectNow()
        scheduleIpSync()
    }

    fun markLocalPcClipInjected() {
        lastPcClipInjectMs = System.currentTimeMillis()
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    startPcBatteryMonitor(fast = false, initialDelaySec = 60L)
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    startPcBatteryMonitor(fast = true, initialDelaySec = 2L)
                    scheduleIpSync()
                }
                Intent.ACTION_USER_PRESENT -> {
                    scheduleIpSync()
                }
            }
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val pct = when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val lv = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val sc = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    if (lv >= 0) (lv * 100) / sc else NetworkHelper.batteryPercent(this@MyNotchReceiverService) ?: -1
                }
                else -> NetworkHelper.batteryPercent(this@MyNotchReceiverService) ?: -1
            }
            if (pct < 0) return
            val chg = NetworkHelper.isCharging(this@MyNotchReceiverService)
            val now = System.currentTimeMillis()
            val chgChanged = lastReportedChg != chg
            val thresholdHit = (pct == 100 && chg && lastReportedPct != 100) || (pct <= 15 && !chg && (lastReportedPct > 15 || lastReportedPct < 0))
            val bigDelta = kotlin.math.abs(pct - lastReportedPct) >= 5 && (now - lastBatteryPushMs > 15_000L)
            if (chgChanged || thresholdHit || bigDelta) {
                lastReportedPct = pct
                lastReportedChg = chg
                lastBatteryPushMs = now
                scheduleIpSync()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        HybridClient.warmContext(this)
        ensureChannels(this)
        val notif = buildServiceNotification("Listening for PC transfers (Wi-Fi + Tailscale)")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_SERVICE_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_SERVICE_ID, notif)
        }
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        isScreenInteractive = pm?.isInteractive ?: true
        initMediaSession()
        registerScreenWatcher()
        startServerLoop()
        startUdpAnnounceListener()
        registerNetworkWatcher()
        registerBatteryWatcher()
        registerClipboardMonitors()
        registerScreenshotObserver()
        startWebSocketClient()
        if (Prefs.getPairedPc(this) != null) {
            scheduleIpSync()
        }
        startPcBatteryMonitor(fast = isScreenInteractive, initialDelaySec = 8L)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!running.get()) {
            startServerLoop()
        }
        when (intent?.action) {
            ACTION_MEDIA_PREV -> triggerMediaAction("prev")
            ACTION_MEDIA_PLAY_PAUSE -> triggerMediaAction("play_pause")
            ACTION_MEDIA_NEXT -> triggerMediaAction("next")
            ACTION_FOCUS_PAUSE -> {
                val cfg = Prefs.getPairedPc(this)
                if (cfg != null) {
                    workerPool.execute {
                        runCatching {
                            val updated = HybridClient.sendFocusAction(cfg, JSONObject().put("action", "toggle_timer"))
                                ?: HybridClient.fetchFocusStatus(this, cfg)
                            updateLatestFocusStatus(updated)
                            sendBroadcast(Intent(ACTION_FOCUS_SYNCED).setPackage(packageName))
                        }
                    }
                }
            }
            ACTION_MEDIA_DISMISSED -> {
                dismissedTrackKey = cachedAlbumKey.ifBlank { "__dismissed__" }
                runCatching {
                    mediaSession?.setPlaybackState(
                        PlaybackState.Builder()
                            .setState(PlaybackState.STATE_NONE, 0L, 0f)
                            .build()
                    )
                    mediaSession?.isActive = false
                }
                runCatching {
                    (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_MEDIA_ID)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        activeInstance = null
        running.set(false)
        runCatching { serverSocket?.close() }
        runCatching { udpAnnounceSocket?.close() }
        runCatching { unregisterReceiver(batteryReceiver) }
        runCatching { unregisterReceiver(screenStateReceiver) }
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        runCatching {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_MEDIA_ID)
        }
        clipMgr?.let { cm -> runCatching { cm.removePrimaryClipChangedListener(bgClipListener) } }
        runCatching { clipLogProcess?.destroy() }
        clipLogThread?.interrupt()
        netCallback?.let { cb ->
            runCatching {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                cm.unregisterNetworkCallback(cb)
            }
        }
        screenshotObserver?.let { obs -> runCatching { contentResolver.unregisterContentObserver(obs) } }
        screenshotSyncPending?.let { mainHandler.removeCallbacks(it) }
        wsClient?.stop()
        wsClient = null
        scheduler.shutdownNow()
        workerPool.shutdownNow()
        super.onDestroy()
    }

    private fun registerScreenshotObserver() {
        val obs = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                if (!Prefs.isAutoScreenshotSyncEnabled(this@MyNotchReceiverService)) return
                if (!PhoneGalleryHelper.hasGalleryPermission(this@MyNotchReceiverService)) return
                if (Prefs.getPairedPc(this@MyNotchReceiverService) == null) return
                screenshotSyncPending?.let { mainHandler.removeCallbacks(it) }
                val task = Runnable {
                    workerPool.execute { checkAndPushLatestScreenshot() }
                }
                screenshotSyncPending = task
                mainHandler.postDelayed(task, 850L)
            }
        }
        screenshotObserver = obs
        runCatching {
            contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                obs,
            )
        }
    }

    private fun checkAndPushLatestScreenshot() {
        if (!Prefs.isAutoScreenshotSyncEnabled(this)) return
        if (!PhoneGalleryHelper.hasGalleryPermission(this)) return
        val cfg = Prefs.getPairedPc(this) ?: return
        val cols = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.RELATIVE_PATH,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.IS_PENDING,
            )
        } else {
            arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED,
            )
        }
        val minSec = (serviceStartSec - 2L).coerceAtLeast(0L)
        runCatching {
            contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                cols,
                "${MediaStore.Images.Media.DATE_ADDED} >= ?",
                arrayOf(minSec.toString()),
                "${MediaStore.Images.Media.DATE_ADDED} DESC",
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = c.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    c.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                } else -1
                val pendCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    c.getColumnIndex(MediaStore.Images.Media.IS_PENDING)
                } else -1

                while (c.moveToNext()) {
                    if (pendCol >= 0 && c.getInt(pendCol) != 0) continue
                    val id = c.getLong(idCol)
                    val name = if (nameCol >= 0) c.getString(nameCol).orEmpty() else ""
                    val rel = if (relCol >= 0) c.getString(relCol).orEmpty() else ""
                    val inScreenshots = rel.contains("Screenshot", ignoreCase = true) ||
                        name.startsWith("Screenshot", ignoreCase = true)
                    if (!inScreenshots) continue
                    val prevId = Prefs.getLastSyncedScreenshotId(this)
                    if (id <= prevId) return
                    Prefs.setLastSyncedScreenshotId(this, id)
                    val itemUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    HybridClient.sendUriToPc(
                        this,
                        cfg,
                        itemUri,
                        continuityTarget = "photo_shelf",
                    ) { _, _, _ -> }
                    android.util.Log.i("NensClipSync", "Auto-synced screenshot id=$id ($name) to ${cfg.pcName} Shelf")
                    return
                }
            }
        }.onFailure {
            android.util.Log.w("NensClipSync", "Auto screenshot sync failed: ${it.message}")
        }
    }

    private fun initMediaSession() {
        val ms = MediaSession(this, "NensPcMedia")
        ms.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = triggerMediaAction("play")
            override fun onPause() = triggerMediaAction("pause")
            override fun onSkipToNext() = triggerMediaAction("next")
            override fun onSkipToPrevious() = triggerMediaAction("prev")
        }, mainHandler)
        mediaSession = ms
    }

    private fun triggerMediaAction(action: String) {
        dismissedTrackKey = null
        val cfg = Prefs.getPairedPc(this) ?: return
        workerPool.execute {
            runCatching {
                HybridClient.sendPcRemoteAction(cfg, action)
                Thread.sleep(110L)
                val st = HybridClient.fetchPcRemoteStatus(this, cfg)
                updateLockscreenMedia(st)
                sendBroadcast(Intent(ACTION_BROADCAST_STATE).setPackage(packageName))
            }
        }
    }

    private fun updateLockscreenMedia(st: RemotePcStatus) {
        val ms = mediaSession ?: return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val activeSess = st.sessions.firstOrNull { it.isActive } ?: st.sessions.firstOrNull()
        val hasTrack = st.hasMedia || (activeSess != null && activeSess.title.isNotBlank())
        if (!hasTrack) {
            ms.isActive = false
            nm.cancel(NOTIF_MEDIA_ID)
            NensNowPlayingWidget.updateCacheAndRefresh(
                ctx = this,
                title = "",
                artist = "",
                isPlaying = false,
                hasMedia = false,
                pcName = st.pcName,
                isOnline = true,
                albumArt = null,
                updateArtFile = true,
            )
            return
        }

        val title = (activeSess?.title?.takeIf { it.isNotBlank() } ?: st.trackTitle).ifBlank { "Playing on ${st.pcName}" }
        val artist = (activeSess?.artist?.takeIf { it.isNotBlank() } ?: st.trackArtist).ifBlank { st.pcName }
        val playing = activeSess?.isPlaying ?: st.isPlaying

        val artKey = "$title|$artist|${activeSess?.sessionId.orEmpty()}"
        if (artKey != cachedAlbumKey) {
            val cfg = Prefs.getPairedPc(this)
            val bmp = if (cfg != null) {
                HybridClient.fetchAlbumArt(this, cfg, activeSess?.sessionId.orEmpty())
            } else null
            cachedAlbumKey = artKey
            cachedAlbumArt = bmp
        }
        NensNowPlayingWidget.updateCacheAndRefresh(
            ctx = this,
            title = title,
            artist = artist,
            isPlaying = playing,
            hasMedia = true,
            pcName = st.pcName,
            isOnline = true,
            albumArt = cachedAlbumArt,
            updateArtFile = true,
        )

        if (!Prefs.isMediaNotificationEnabled(this)) {
            ms.setPlaybackState(
                PlaybackState.Builder()
                    .setState(PlaybackState.STATE_NONE, 0L, 0f)
                    .build()
            )
            ms.isActive = false
            nm.cancel(NOTIF_MEDIA_ID)
            return
        }

        val dismissed = dismissedTrackKey
        if (dismissed != null) {
            if (dismissed == artKey || dismissed == "__dismissed__") {
                if (dismissed == "__dismissed__") {
                    dismissedTrackKey = artKey
                }
                ms.isActive = false
                nm.cancel(NOTIF_MEDIA_ID)
                return
            } else {
                // Track changed — allow notification for the new track.
                dismissedTrackKey = null
            }
        }

        val meta = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, activeSess?.album?.takeIf { it.isNotBlank() } ?: st.pcName)
            .apply { cachedAlbumArt?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }
            .build()
        ms.setMetadata(meta)

        val pbState = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS
            )
            .setState(
                if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                if (playing) 1f else 0f,
            )
            .build()
        ms.setPlaybackState(pbState)
        ms.isActive = true

        val openPi = PendingIntent.getActivity(
            this,
            510,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val prevPi = PendingIntent.getService(
            this,
            511,
            Intent(this, MyNotchReceiverService::class.java).setAction(ACTION_MEDIA_PREV),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val ppPi = PendingIntent.getService(
            this,
            512,
            Intent(this, MyNotchReceiverService::class.java).setAction(ACTION_MEDIA_PLAY_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val nextPi = PendingIntent.getService(
            this,
            513,
            Intent(this, MyNotchReceiverService::class.java).setAction(ACTION_MEDIA_NEXT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val dismissPi = PendingIntent.getService(
            this,
            514,
            Intent(this, MyNotchReceiverService::class.java).setAction(ACTION_MEDIA_DISMISSED),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val prevAct = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            "Previous",
            prevPi,
        ).build()
        val ppAct = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            ),
            if (playing) "Pause" else "Play",
            ppPi,
        ).build()
        val nextAct = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Next",
            nextPi,
        ).build()

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            mediaStyle.setMediaSession(ms.sessionToken)
        }

        val nb = Notification.Builder(this, CH_MEDIA)
            .setSmallIcon(R.drawable.ic_stat_nens)
            .setContentTitle(title)
            .setContentText("$artist · ${st.pcName}")
            .setContentIntent(openPi)
            .setDeleteIntent(dismissPi)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(false)
            .addAction(prevAct)
            .addAction(ppAct)
            .addAction(nextAct)
            .setStyle(mediaStyle)
        cachedAlbumArt?.let { nb.setLargeIcon(it) }
        nm.notify(NOTIF_MEDIA_ID, nb.build())
    }

    private fun registerScreenWatcher() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenStateReceiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(screenStateReceiver, filter)
            }
        }
    }

    private fun startPcBatteryMonitor(fast: Boolean = true, initialDelaySec: Long = 10L) {
        val periodSec = if (fast) 25L else 120L
        heartbeatFuture?.cancel(false)
        heartbeatFuture = scheduler.scheduleAtFixedRate({
            runCatching {
                val cfg = Prefs.getPairedPc(this) ?: return@scheduleAtFixedRate
                val st = HybridClient.fetchPcRemoteStatus(this, cfg)
                updateLockscreenMedia(st)
                st.focus?.let { updateLatestFocusStatus(it) }
                NensPcStatusWidget.updateCacheAndRefresh(
                    ctx = this,
                    pcName = st.pcName,
                    isOnline = true,
                    routeLabel = st.routeLabel,
                    batteryPct = st.batteryPct,
                    hasBattery = st.hasBattery,
                    batteryCharging = st.batteryCharging,
                )
                sendBroadcast(Intent(ACTION_BROADCAST_STATE).setPackage(packageName))
                if (!Prefs.isPcBatteryAlertsEnabled(this) || !st.hasBattery) return@scheduleAtFixedRate
                val openPi = PendingIntent.getActivity(
                    this,
                    502,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                if (!st.batteryCharging && st.batteryPct in 1..14 && lastPcBatteryAlertState != 1) {
                    lastPcBatteryAlertState = 1
                    postContinuityNotif(
                        2005,
                        "${st.pcName} Battery Low (${st.batteryPct}%)",
                        "Plug in your PC charger soon",
                        openPi,
                        false,
                    )
                } else if (st.batteryCharging && st.batteryPct >= 100 && lastPcBatteryAlertState != 2) {
                    lastPcBatteryAlertState = 2
                    postContinuityNotif(
                        2005,
                        "${st.pcName} Fully Charged (100%)",
                        "PC battery reached 100% — you can unplug the charger",
                        openPi,
                        false,
                    )
                } else if (st.batteryPct in 20..95) {
                    lastPcBatteryAlertState = 0
                }
            }
        }, initialDelaySec, periodSec, TimeUnit.SECONDS)
    }

    private fun buildServiceNotification(sub: String): Notification {
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val clipPi = PendingIntent.getActivity(
            this,
            101,
            Intent(this, ClipboardPushActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_nens)
            .setContentTitle("Nens Companion Ready")
            .setContentText(sub)
            .setContentIntent(pi)
            .addAction(android.R.drawable.ic_menu_share, "Clipboard -> PC", clipPi)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    private fun registerClipboardMonitors() {
        clipMgr = (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.also {
            runCatching { it.addPrimaryClipChangedListener(bgClipListener) }
        }
        startLogcatClipboardMonitor()
    }

    private fun startLogcatClipboardMonitor() {
        if (ContextCompat.checkSelfPermission(this, "android.permission.READ_LOGS") != PackageManager.PERMISSION_GRANTED) {
            return
        }
        if (clipLogThread?.isAlive == true) return
        android.util.Log.i("NensClipSync", "Starting READ_LOGS clipboard monitor thread")
        clipLogThread = Thread({
            while (running.get() && !Thread.currentThread().isInterrupted) {
                runCatching {
                    val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-v", "brief", "-T", "1"))
                    clipLogProcess = proc
                    proc.inputStream.bufferedReader().use { reader ->
                        while (running.get() && !Thread.currentThread().isInterrupted) {
                            val line = reader.readLine() ?: break
                            val isClipEvent = line.contains("ClipboardService") ||
                                line.contains("SemClipboard") ||
                                line.contains("ClipboardEx") ||
                                line.contains("setPrimaryClip") ||
                                line.contains("PrimaryClip")
                            if (isClipEvent &&
                                !line.contains("NensClipSync") &&
                                !line.contains("com.mynotch.companion")
                            ) {
                                val now = System.currentTimeMillis()
                                if (now - lastPcClipInjectMs >= 1_500L) {
                                    android.util.Log.i("NensClipSync", "READ_LOGS detected system clip event: ${line.take(96)}")
                                    ClipboardSyncHelper.scheduleBackgroundSync(
                                        this@MyNotchReceiverService,
                                        90L,
                                        allowActivityFallback = false,
                                    )
                                }
                            }
                        }
                    }
                }.onFailure {
                    android.util.Log.w("NensClipSync", "READ_LOGS monitor error: ${it.message}")
                }
                if (running.get()) {
                    runCatching { Thread.sleep(2_000L) }
                }
            }
        }, "NensClipLogWatcher").apply {
            isDaemon = true
            start()
        }
    }

    private fun registerBatteryWatcher() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(batteryReceiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(batteryReceiver, filter)
            }
        }
    }

    private fun startWebSocketClient() {
        wsClient?.stop()
        val client = NensWebSocketClient(
            openEndpoint = { cfg -> HybridClient.openWebSocketEndpoint(this, cfg) },
            onEvent = { type, payload ->
                when (type) {
                    "clipboard_updated" -> {
                        val idHint = payload.optLong("id", -1L)
                        workerPool.execute { pullLatestPcClipboardFromWs(idHint) }
                    }
                    "hello" -> {
                        sendBroadcast(Intent(ACTION_BROADCAST_STATE).setPackage(packageName))
                    }
                }
            },
            onConnectionStateChanged = { connected, routeLabel ->
                if (connected) {
                    Prefs.setLastRouteStatus(this, "Connected · $routeLabel")
                }
                sendBroadcast(
                    Intent(ACTION_TRANSPORT_CHANGED)
                        .setPackage(packageName)
                        .putExtra(EXTRA_WS_CONNECTED, connected)
                        .putExtra(EXTRA_ROUTE_LABEL, routeLabel)
                        .putExtra(EXTRA_RECONNECTING, !connected && routeLabel.contains("Reconnect", true)),
                )
            },
        )
        wsClient = client
        client.start { Prefs.getPairedPc(this) }
    }

    private fun pullLatestPcClipboardFromWs(idHint: Long) {
        if (idHint > 0L && idHint == lastWsClipId) return
        val cfg = Prefs.getPairedPc(this) ?: return
        if (!Prefs.isAutoClipSyncEnabled(this)) {
            sendBroadcast(Intent(ACTION_CLIPBOARD_UPDATED).setPackage(packageName))
            return
        }
        val latest = runCatching { HybridClient.fetchLatestClipboard(this, cfg) }.getOrNull() ?: return
        if (latest.id > 0L && latest.id == lastWsClipId) return
        lastWsClipId = latest.id
        if (latest.hasImage) {
            val imgBytes = runCatching {
                HybridClient.fetchLatestClipboardImage(this, cfg, latest.id)
            }.getOrNull()
            if (imgBytes != null && imgBytes.isNotEmpty()) {
                val imgHash = ClipboardSyncHelper.sha256Bytes(imgBytes)
                if (imgHash != Prefs.getLastSyncedClipHash(this)) {
                    val clipDir = File(cacheDir, "clipboard_images").apply { mkdirs() }
                    clipDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { runCatching { it.delete() } }
                    val cacheFile = File(clipDir, "pc_clip_${latest.id.takeIf { it > 0L } ?: System.currentTimeMillis()}.png")
                    cacheFile.writeBytes(imgBytes)
                    val fpUri = runCatching {
                        FileProvider.getUriForFile(this, "${packageName}.fileprovider", cacheFile)
                    }.getOrNull()
                    if (fpUri != null) {
                        Prefs.recordPcClipReceived(this, imgHash, isImage = true)
                        Prefs.setLastSyncedClipHash(this, imgHash)
                        lastPcClipInjectMs = System.currentTimeMillis()
                        mainHandler.post {
                            runCatching {
                                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val cd = ClipData(ClipDescription("PC Clipboard Image", arrayOf("image/png")), ClipData.Item(fpUri))
                                cm.setPrimaryClip(cd)
                            }
                        }
                    }
                }
            }
        } else if (latest.text.isNotBlank() && !ClipboardSyncAccessibilityService.looksLikeBinaryGarbage(latest.text)) {
            val txtHash = ClipboardSyncHelper.sha256Hex(latest.text)
            if (txtHash != Prefs.getLastSyncedClipHash(this)) {
                Prefs.recordPcClipReceived(this, txtHash, isImage = false)
                Prefs.setLastSyncedClipHash(this, txtHash)
                lastPcClipInjectMs = System.currentTimeMillis()
                mainHandler.post {
                    runCatching {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Nens PC Clipboard", latest.text))
                    }
                }
            }
        }
        sendBroadcast(Intent(ACTION_CLIPBOARD_UPDATED).setPackage(packageName))
    }

    private fun registerNetworkWatcher() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                HybridClient.clearRouteCache()
                NensLog.i("Net", "Network available (tsVpn=${NetworkHelper.isTailscaleVpnActive(this@MyNotchReceiverService)})")
                TransferQueueManager.onNetworkChanged(this@MyNotchReceiverService)
                sendBroadcast(
                    Intent(ACTION_TRANSPORT_CHANGED)
                        .setPackage(packageName)
                        .putExtra(EXTRA_RECONNECTING, true),
                )
                wsClient?.forceReconnectNow()
                scheduleIpSync()
            }
            override fun onLost(network: Network) {
                HybridClient.clearRouteCache()
                NensLog.w("Net", "Network lost")
                sendBroadcast(
                    Intent(ACTION_TRANSPORT_CHANGED)
                        .setPackage(packageName)
                        .putExtra(EXTRA_RECONNECTING, true),
                )
                wsClient?.forceReconnectNow()
                scheduleIpSync()
            }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                HybridClient.clearRouteCache()
                wsClient?.forceReconnectNow()
                scheduleIpSync()
            }
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                HybridClient.clearRouteCache()
                TransferQueueManager.onNetworkChanged(this@MyNotchReceiverService)
                wsClient?.forceReconnectNow()
                scheduleIpSync()
            }
        }
        netCallback = cb
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.registerNetworkCallback(req, cb) }
    }

    private fun scheduleIpSync() {
        val gen = netSyncGen.incrementAndGet()
        val delaysMs = longArrayOf(350L, 1_800L, 4_500L)
        fun attempt(idx: Int) {
            if (idx >= delaysMs.size || netSyncGen.get() != gen) return
            scheduler.schedule({
                if (netSyncGen.get() != gen) return@schedule
                val cfg = Prefs.getPairedPc(this) ?: return@schedule
                val ok = runCatching {
                    val (winner, _) = HybridClient.fastParallelHealthProbe(this, cfg)
                    val refreshedCfg = Prefs.getPairedPc(this) ?: cfg
                    if (winner != null || idx == delaysMs.lastIndex) {
                        HybridClient.sendHello(this, refreshedCfg, isPair = false)
                        HybridClient.fetchPcRemoteStatus(this, refreshedCfg)
                        sendBroadcast(Intent(ACTION_BROADCAST_STATE).setPackage(packageName))
                        true
                    } else {
                        false
                    }
                }.getOrDefault(false)
                if (!ok) {
                    attempt(idx + 1)
                }
            }, delaysMs[idx], TimeUnit.MILLISECONDS)
        }
        attempt(0)
    }

    private fun startUdpAnnounceListener() {
        val listenPort = Prefs.getPairedPc(this)?.localListenPort ?: 47821
        workerPool.execute {
            runCatching {
                val ds = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 2_000
                    bind(InetSocketAddress(listenPort))
                }
                udpAnnounceSocket = ds
                val buf = ByteArray(1536)
                while (running.get()) {
                    try {
                        val pkt = DatagramPacket(buf, buf.size)
                        ds.receive(pkt)
                        val msg = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8).trim()
                        if (msg.startsWith("MYNOTCH_ANNOUNCE ")) {
                            val jsonStr = msg.removePrefix("MYNOTCH_ANNOUNCE ").trim()
                            val o = runCatching { JSONObject(jsonStr) }.getOrNull() ?: continue
                            if (o.optBoolean("stream_enc_supported", false)) {
                                HybridClient.peerStreamEncSupported = true
                            }
                            if (Prefs.getPairedPc(this) != null) {
                                Prefs.updatePcNetworkMetadata(
                                    this,
                                    pcName = o.optString("pc_name", ""),
                                    lanIp = o.optString("lan_ip", ""),
                                    tailscaleIp = o.optString("tailscale_ip", ""),
                                    tunnelUrl = o.optString("tunnel_url", ""),
                                    pcMac = o.optString("pc_mac", ""),
                                )
                                sendBroadcast(Intent(ACTION_BROADCAST_STATE).setPackage(packageName))
                                scheduleIpSync()
                            }
                        }
                    } catch (_: java.net.SocketTimeoutException) {
                        // Poll loop continues cleanly
                    }
                }
            }
        }
    }

    private fun startServerLoop() {
        if (!running.compareAndSet(false, true)) return
        val listenPort = Prefs.getPairedPc(this)?.localListenPort ?: 47821
        workerPool.execute {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress("0.0.0.0", listenPort))
                serverSocket = ss
                while (running.get()) {
                    val sock = try {
                        ss.accept()
                    } catch (_: Throwable) {
                        if (!running.get()) break else continue
                    }
                    workerPool.execute { handleSocket(sock) }
                }
            } catch (_: Throwable) {
                running.set(false)
            }
        }
    }

    private fun handleSocket(sock: Socket) {
        sock.use { s ->
            s.soTimeout = 45_000
            val inp = BufferedInputStream(s.getInputStream(), 65_536)
            val hdrBytes = readHeaders(inp) ?: return
            val hdrText = hdrBytes.toString(Charsets.UTF_8)
            val lines = hdrText.lines()
            val reqLine = lines.firstOrNull().orEmpty().split(" ")
            val method = reqLine.getOrNull(0).orEmpty()
            val target = reqLine.getOrNull(1).orEmpty()
            val pathOnly = target.substringBefore('?')
            val query = target.substringAfter('?', "")

            var authBearer = ""
            var contentLen = -1L
            var hdrFileSize = -1L
            var contentType = ""
            var hdrFileName = ""
            var hdrClipType = ""
            var expect100 = false
            for (line in lines.drop(1)) {
                val idx = line.indexOf(':')
                if (idx <= 0) continue
                val k = line.substring(0, idx).trim().lowercase()
                val v = line.substring(idx + 1).trim()
                when (k) {
                    "authorization" -> if (v.startsWith("Bearer ", ignoreCase = true)) {
                        authBearer = v.substring(7).trim()
                    }
                    "x-notch-token" -> if (authBearer.isEmpty()) {
                        authBearer = v.trim()
                    }
                    "content-length" -> contentLen = v.toLongOrNull() ?: -1L
                    "x-file-size" -> hdrFileSize = v.toLongOrNull() ?: -1L
                    "content-type" -> contentType = v.lowercase()
                    "x-file-name" -> hdrFileName = urlDecode(v)
                    "x-clipboard-type" -> hdrClipType = v.lowercase()
                    "expect" -> if (v.equals("100-continue", ignoreCase = true)) expect100 = true
                }
            }

            val cfg = Prefs.getPairedPcs(this).firstOrNull { constantTimeEquals(authBearer, it.token) }
            val os = s.getOutputStream()
            if (cfg == null) {
                writeJson(os, 401, """{"ok":false,"error":"unauthorized"}""")
                return
            }

            val strictMode = Prefs.isStrictEncryptionEnabled(this)
            HybridClient.strictEncryptionEnabled = strictMode
            val reqStreamEnc = CryptoHelper.headerHasChunkedStreamEnc(hdrText)
            if (reqStreamEnc) {
                HybridClient.peerStreamEncSupported = true
            }
            val reqEnc = CryptoHelper.parseEncHeadersFromBlock(hdrText)
            if (reqEnc == null && CryptoHelper.headerDeclaresEncV2(hdrText)) {
                writeJson(os, 400, """{"ok":false,"error":"invalid_enc_v2_headers"}""")
                return
            }
            var reqAad: ByteArray? = null
            if (reqEnc?.version == EncProtocolVersion.V2) {
                val nonceB64 = CryptoHelper.encodeNonce(reqEnc.nonce)
                val tsSecs = reqEnc.tsSecs ?: 0L
                val err = CryptoHelper.validateAndRecordV2Replay(nonceB64, tsSecs)
                if (err != null) {
                    val code = if (err == "nonce_replayed") 409 else 403
                    NensLog.w("Server", "Rejected $method $pathOnly: $err ($code)")
                    writeJson(os, code, """{"ok":false,"error":"$err"}""")
                    return
                }
                reqAad = CryptoHelper.buildV2Aad(method, pathOnly, tsSecs)
            }
            val isUploadEncrypted = pathOnly == "/upload" && (reqStreamEnc || reqEnc != null)
            if (strictMode && !isUploadEncrypted && reqEnc?.version != EncProtocolVersion.V2) {
                writeJson(
                    os,
                    426,
                    """{"ok":false,"error":"encryption_required","required":"aes256gcm-v2"}""",
                )
                return
            }
            val encKey = CryptoHelper.deriveKey(cfg.token)
            val respEncCtx: ResponseEncCtx? = reqEnc?.let { parsed ->
                ResponseEncCtx(encKey, parsed.version, method.uppercase(), pathOnly)
            }

            val ips = NetworkHelper.detectLocalIps()
            val peerHost = s.inetAddress?.hostAddress.orEmpty()
            val routeLabel = if (peerHost.startsWith("100.")) "Tailscale" else "Local Wi-Fi"

            if (method == "GET" && pathOnly == "/ping") {
                val resp = JSONObject()
                    .put("ok", true)
                    .put("phone_name", NetworkHelper.deviceName())
                    .put("lan_ip", ips.lanIp)
                    .put("tailscale_ip", ips.tailscaleIp)
                    .put("port", cfg.localListenPort)
                    .put("charging", NetworkHelper.isCharging(this))
                    .put("plugged_usb", NetworkHelper.isUsbPlugged(this))
                    .put("enc_supported", true)
                    .put("enc_v2_supported", true)
                    .put("stream_enc_supported", true)
                NetworkHelper.batteryPercent(this)?.let { resp.put("battery_pct", it) }
                Prefs.setLastRouteStatus(this, "Connected · $routeLabel")
                sendBroadcast(Intent(ACTION_BROADCAST_STATE).setPackage(packageName))
                writeJson(os, 200, resp.toString(), respEncCtx)
                return
            }

            if (method == "POST" && pathOnly == "/pc-network-update") {
                val body = readMaybeEncryptedBody(inp, contentLen, 16 * 1024, reqEnc, reqAad, encKey)
                if (body == null) {
                    writeJson(os, 400, """{"ok":false,"error":"invalid network update body"}""", respEncCtx)
                    return
                }
                val o = runCatching { JSONObject(body.toString(Charsets.UTF_8)) }.getOrNull()
                Prefs.updatePcNetworkMetadata(
                    this,
                    pcName = o?.optString("pc_name", ""),
                    lanIp = o?.optString("lan_ip", ""),
                    tailscaleIp = o?.optString("tailscale_ip", ""),
                    tunnelUrl = o?.optString("tunnel_url", ""),
                    port = o?.optInt("port", 0),
                    pcMac = o?.optString("pc_mac", ""),
                )
                Prefs.setLastRouteStatus(this, "Connected · Updated ($routeLabel)")
                NensLog.i("Server", "Received /pc-network-update via $routeLabel")
                sendBroadcast(Intent(ACTION_BROADCAST_STATE).setPackage(packageName))
                writeJson(os, 200, """{"ok":true}""", respEncCtx)
                return
            }

            if (method == "GET" && pathOnly == "/recent-photos") {
                val lim = query.split('&')
                    .firstOrNull { it.startsWith("limit=") }
                    ?.removePrefix("limit=")
                    ?.toIntOrNull() ?: 12
                val resp = PhoneGalleryHelper.listRecentPhotosJson(this, lim)
                writeJson(os, 200, resp.toString(), respEncCtx)
                return
            }

            if (method == "GET" && pathOnly == "/photo-thumb") {
                val id = query.split('&')
                    .firstOrNull { it.startsWith("id=") }
                    ?.removePrefix("id=")
                    ?.toLongOrNull() ?: -1L
                val size = query.split('&')
                    .firstOrNull { it.startsWith("size=") }
                    ?.removePrefix("size=")
                    ?.toIntOrNull() ?: 240
                val bytes = if (id >= 0L) PhoneGalleryHelper.loadThumbJpeg(this, id, size) else null
                if (bytes == null) {
                    writeJson(os, 404, """{"ok":false,"error":"thumbnail unavailable"}""", respEncCtx)
                } else {
                    writeBytes(os, 200, "image/jpeg", bytes, respEncCtx = respEncCtx)
                }
                return
            }

            if (method == "GET" && pathOnly == "/photo-full") {
                val id = query.split('&')
                    .firstOrNull { it.startsWith("id=") }
                    ?.removePrefix("id=")
                    ?.toLongOrNull() ?: -1L
                val photo = if (id >= 0L) PhoneGalleryHelper.loadFullPhoto(this, id) else null
                if (photo == null) {
                    writeJson(os, 404, """{"ok":false,"error":"photo unavailable"}""", respEncCtx)
                } else {
                    val (name, mime, bytes) = photo
                    val encName = java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                    writeBytes(os, 200, mime, bytes, "X-File-Name: $encName\r\n", respEncCtx = respEncCtx)
                }
                return
            }

            if (method == "POST" && pathOnly == "/reply-notification") {
                val body = readMaybeEncryptedBody(inp, contentLen, 64 * 1024, reqEnc, reqAad, encKey)
                if (body == null) {
                    writeJson(os, 400, """{"ok":false,"error":"invalid reply body"}""", respEncCtx)
                    return
                }
                val obj = runCatching { JSONObject(body.toString(Charsets.UTF_8)) }.getOrNull()
                val rKey = obj?.optString("reply_key", "").orEmpty()
                val rText = obj?.optString("text", "").orEmpty()
                val ok = PhoneNotifListenerService.sendDirectReply(this, rKey, rText)
                if (ok) {
                    writeJson(os, 200, """{"ok":true}""", respEncCtx)
                } else {
                    writeJson(os, 400, """{"ok":false,"error":"notification reply action expired"}""", respEncCtx)
                }
                return
            }

            if (method == "POST" && pathOnly == "/dismiss-notification") {
                val body = readMaybeEncryptedBody(inp, contentLen, 16 * 1024, reqEnc, reqAad, encKey)
                if (body == null) {
                    writeJson(os, 400, """{"ok":false,"error":"invalid dismiss body"}""", respEncCtx)
                    return
                }
                val sbnKey = runCatching { JSONObject(body.toString(Charsets.UTF_8)).optString("sbn_key", "") }.getOrDefault("")
                val ok = PhoneNotifListenerService.dismissNotificationByKey(sbnKey)
                if (ok) {
                    writeJson(os, 200, """{"ok":true}""", respEncCtx)
                } else {
                    writeJson(os, 400, """{"ok":false,"error":"notification unavailable"}""", respEncCtx)
                }
                return
            }

            if (method == "POST" && pathOnly == "/clipboard") {
                val typeQ = query.split('&').firstOrNull { it.startsWith("type=") }?.removePrefix("type=")?.lowercase().orEmpty()
                val body = readMaybeEncryptedBody(inp, contentLen, 16 * 1024 * 1024, reqEnc, reqAad, encKey)
                if (body == null) {
                    writeJson(os, 400, """{"ok":false,"error":"clipboard body invalid"}""", respEncCtx)
                    return
                }
                val hasPngMagic = body.size >= 8 &&
                    body[0] == 0x89.toByte() && body[1] == 0x50.toByte() &&
                    body[2] == 0x4E.toByte() && body[3] == 0x47.toByte()
                val hasJpegMagic = body.size >= 3 &&
                    body[0] == 0xFF.toByte() && body[1] == 0xD8.toByte() && body[2] == 0xFF.toByte()
                val hasWebpMagic = body.size >= 12 &&
                    String(body, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                    String(body, 8, 4, Charsets.US_ASCII) == "WEBP"
                val hasGifMagic = body.size >= 6 &&
                    (String(body, 0, 6, Charsets.US_ASCII) == "GIF87a" || String(body, 0, 6, Charsets.US_ASCII) == "GIF89a")
                val isImg = typeQ == "image" ||
                    hdrClipType == "image" ||
                    contentType.startsWith("image/") ||
                    hasPngMagic || hasJpegMagic || hasWebpMagic || hasGifMagic

                if (isImg) {
                    val (mime, ext) = when {
                        hasJpegMagic -> "image/jpeg" to "jpg"
                        hasWebpMagic -> "image/webp" to "webp"
                        hasGifMagic -> "image/gif" to "gif"
                        else -> "image/png" to "png"
                    }
                    val rawName = query.split('&').firstOrNull { it.startsWith("name=") }
                        ?.removePrefix("name=")?.let(::urlDecode).orEmpty()
                        .ifBlank { "pc_clipboard_${System.currentTimeMillis() / 1000}.$ext" }
                    val imgName = if (rawName.contains('.')) rawName else "$rawName.$ext"

                    val saved = MediaStoreSaver.saveStreamToDownloadsMyNotch(
                        this,
                        imgName,
                        body.size.toLong(),
                    ) { out ->
                        out.write(body)
                        body.size.toLong()
                    }

                    // Expose clean FileProvider image URI with explicit image MIME (never coerceToText plain text!)
                    val clipDir = File(cacheDir, "clipboard_images").apply { mkdirs() }
                    clipDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { runCatching { it.delete() } }
                    val cacheFile = File(clipDir, "pc_clip_${System.currentTimeMillis()}.$ext")
                    cacheFile.writeBytes(body)
                    val fpUri = runCatching {
                        FileProvider.getUriForFile(this, "${packageName}.fileprovider", cacheFile)
                    }.getOrNull() ?: saved.uri

                    val imgHash = ClipboardSyncHelper.sha256Bytes(body)
                    Prefs.recordPcClipReceived(this, imgHash, isImage = true)
                    Prefs.setLastSyncedClipHash(this, imgHash)
                    lastPcClipInjectMs = System.currentTimeMillis()

                    mainHandler.post {
                        runCatching {
                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val desc = ClipDescription("PC Clipboard Image", arrayOf(mime))
                            val cd = ClipData(desc, ClipData.Item(fpUri))
                            cm.setPrimaryClip(cd)
                        }
                    }
                    val nid = (System.currentTimeMillis() and 0x7FFF_FFFF).toInt().coerceAtLeast(4000)
                    postCompletedNotif(nid, saved, routeLabel)
                    writeJson(os, 200, """{"ok":true,"kind":"image"}""", respEncCtx)
                } else {
                    val rawStr = body.toString(Charsets.UTF_8)
                    val jsonObj = runCatching { JSONObject(rawStr) }.getOrNull()
                    val textVal = jsonObj?.optString("text", rawStr) ?: rawStr
                    val shouldPin = jsonObj?.optBoolean("pin", false) == true
                    if (textVal.isBlank() || ClipboardSyncAccessibilityService.looksLikeBinaryGarbage(textVal)) {
                        writeJson(os, 400, """{"ok":false,"error":"binary data rejected as text"}""", respEncCtx)
                        return
                    }
                    if (shouldPin) {
                        Prefs.addPinnedSnippet(this, textVal, cfg.pcName)
                        sendBroadcast(Intent(ACTION_BROADCAST_STATE).setPackage(packageName))
                    }
                    val txtHash = ClipboardSyncHelper.sha256Hex(textVal)
                    Prefs.recordPcClipReceived(this, txtHash, isImage = false)
                    Prefs.setLastSyncedClipHash(this, txtHash)
                    lastPcClipInjectMs = System.currentTimeMillis()
                    mainHandler.post {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("MyNotch PC Clipboard", textVal))
                    }
                    postContinuityNotif(
                        4102,
                        if (shouldPin) "Pinned Snippet from ${cfg.pcName}" else "Clipboard Synced from ${cfg.pcName}",
                        textVal.take(120),
                        null,
                        false,
                    )
                    writeJson(os, 200, """{"ok":true,"kind":"text"}""", respEncCtx)
                }
                return
            }

            if (method == "POST" && pathOnly == "/open-url") {
                val body = readMaybeEncryptedBody(inp, contentLen, 64 * 1024, reqEnc, reqAad, encKey)
                if (body == null) {
                    writeJson(os, 400, """{"ok":false,"error":"invalid url body"}""", respEncCtx)
                    return
                }
                val url = runCatching { JSONObject(body.toString(Charsets.UTF_8)).optString("url", "") }.getOrDefault("").trim()
                val low = url.lowercase()
                if (!(low.startsWith("http://") || low.startsWith("https://"))) {
                    writeJson(os, 400, """{"ok":false,"error":"invalid url"}""", respEncCtx)
                    return
                }
                val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val pi = PendingIntent.getActivity(this, 4105, viewIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                postContinuityNotif(4105, "Link from ${cfg.pcName}", url, pi, false)
                mainHandler.post { runCatching { startActivity(viewIntent) } }
                writeJson(os, 200, """{"ok":true}""", respEncCtx)
                return
            }

            if (method == "POST" && pathOnly == "/continuity-camera") {
                val body = readMaybeEncryptedBody(inp, contentLen, 16 * 1024, reqEnc, reqAad, encKey) ?: ByteArray(0)
                val target = runCatching { JSONObject(body.toString(Charsets.UTF_8)).optString("target", "shelf") }.getOrDefault("shelf")
                val camIntent = Intent(this, ContinuityCameraActivity::class.java).apply {
                    putExtra("target_ai", target == "ai")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val pi = PendingIntent.getActivity(this, 4108, camIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                postContinuityNotif(4108, "Continuity Camera (${cfg.pcName})", "Tap to snap a photo for PC ${if (target == "ai") "Ask AI" else "Shelf"}", pi, false)
                mainHandler.post { runCatching { startActivity(camIntent) } }
                writeJson(os, 200, """{"ok":true}""", respEncCtx)
                return
            }

            if (method == "POST" && pathOnly == "/dnd") {
                val body = readMaybeEncryptedBody(inp, contentLen, 16 * 1024, reqEnc, reqAad, encKey) ?: ByteArray(0)
                val active = runCatching { JSONObject(body.toString(Charsets.UTF_8)).optBoolean("active", false) }.getOrDefault(false)
                pcFocusDndActive = active
                sendBroadcast(Intent(ACTION_BROADCAST_STATE).setPackage(packageName))
                writeJson(os, 200, """{"ok":true,"focus_dnd":$active}""", respEncCtx)
                return
            }

            if (method == "POST" && pathOnly == "/focus-sync") {
                val body = readMaybeEncryptedBody(inp, contentLen, 32 * 1024, reqEnc, reqAad, encKey)
                if (body == null) {
                    writeJson(os, 400, """{"ok":false,"error":"invalid focus-sync body"}""", respEncCtx)
                    return
                }
                val o = runCatching { JSONObject(body.toString(Charsets.UTF_8)) }.getOrNull()
                val focusObj = o?.optJSONObject("focus")
                if (focusObj != null) {
                    val parsed = HybridClient.parseFocusSnapshot(focusObj)
                    updateLatestFocusStatus(parsed)
                    sendBroadcast(Intent(ACTION_FOCUS_SYNCED).setPackage(packageName))
                    sendBroadcast(Intent(ACTION_BROADCAST_STATE).setPackage(packageName))
                }
                writeJson(os, 200, """{"ok":true}""", respEncCtx)
                return
            }

            if (method == "POST" && pathOnly == "/pc-event") {
                val body = readMaybeEncryptedBody(inp, contentLen, 16 * 1024, reqEnc, reqAad, encKey)
                if (body == null) {
                    writeJson(os, 400, """{"ok":false,"error":"invalid pc-event body"}""", respEncCtx)
                    return
                }
                val o = runCatching { JSONObject(body.toString(Charsets.UTF_8)) }.getOrNull()
                val kind = o?.optString("kind", "task").orEmpty()
                val title = o?.optString("title", "Nens PC Update").orEmpty().ifBlank { "Nens PC Update" }
                val msgBody = o?.optString("body", "").orEmpty()
                val pcName = o?.optString("pc_name", cfg.pcName).orEmpty().ifBlank { cfg.pcName }
                postPcEventNotif(kind, "$title · $pcName", msgBody)
                writeJson(os, 200, """{"ok":true}""", respEncCtx)
                return
            }

            if (method == "POST" && pathOnly == "/ring") {
                val ringIntent = Intent(this, FindPhoneRingActivity::class.java).apply {
                    putExtra("pc_name", cfg.pcName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                val pi = PendingIntent.getActivity(this, 4199, ringIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                postContinuityNotif(4199, "Finding Your Phone", "Ringing from ${cfg.pcName} — tap to Stop", pi, true)
                mainHandler.post { runCatching { startActivity(ringIntent) } }
                writeJson(os, 200, """{"ok":true}""", respEncCtx)
                return
            }

            if (method == "POST" && pathOnly == "/upload") {
                if (expect100) {
                    os.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    os.flush()
                }
                val qName = query.split('&')
                    .firstOrNull { it.startsWith("name=") }
                    ?.removePrefix("name=")
                    ?.let(::urlDecode)
                    .orEmpty()
                val rawName = qName.ifBlank { hdrFileName.ifBlank { "pc_file.bin" } }

                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MyNotch:Receive")?.apply {
                    acquire(10 * 60 * 1000L)
                }
                val notifId = (System.currentTimeMillis() and 0x7FFF_FFFF).toInt().coerceAtLeast(2000)
                val expectedSize = if (hdrFileSize > 0L) hdrFileSize else contentLen
                try {
                    val saved = MediaStoreSaver.saveStreamToDownloadsMyNotch(
                        this,
                        rawName,
                        expectedSize,
                    ) { out ->
                        if (reqStreamEnc) {
                            var written = 0L
                            var lastUi = 0L
                            while (true) {
                                val plain = CryptoHelper.readChunkedFrame(inp, encKey) ?: break
                                if (plain.isNotEmpty()) {
                                    out.write(plain)
                                    written += plain.size
                                    if (expectedSize > 512_000L) {
                                        val now = System.currentTimeMillis()
                                        if (now - lastUi >= 90L) {
                                            lastUi = now
                                            val pct = ((written * 100L) / expectedSize).toInt().coerceIn(0, 100)
                                            postProgressNotif(notifId, rawName, pct, routeLabel)
                                        }
                                    }
                                }
                            }
                            written
                        } else if (reqEnc != null && contentLen in 1L..(64L * 1024L * 1024L)) {
                            val plain = readMaybeEncryptedBody(inp, contentLen, 64 * 1024 * 1024, reqEnc, reqAad, encKey)
                                ?: error("Failed decrypting upload body")
                            out.write(plain)
                            plain.size.toLong()
                        } else {
                            MediaStoreSaver.copyFixedOrChunked(inp, out, contentLen) { done ->
                                if (contentLen > 512_000L) {
                                    val pct = ((done * 100L) / contentLen).toInt().coerceIn(0, 100)
                                    postProgressNotif(notifId, rawName, pct, routeLabel)
                                }
                            }
                        }
                    }
                    val rec = TransferRecord(
                        direction = "PC -> Phone",
                        fileName = saved.fileName,
                        bytes = saved.bytesWritten,
                        route = routeLabel,
                        timestampMs = System.currentTimeMillis(),
                        uriString = saved.uri.toString(),
                        mimeType = saved.mimeType,
                    )
                    Prefs.appendHistory(this, rec)
                    Prefs.setLastRouteStatus(this, "Connected · $routeLabel")
                    postCompletedNotif(notifId, saved, routeLabel)
                    sendBroadcast(Intent(ACTION_BROADCAST_STATE).setPackage(packageName))

                    val okJson = JSONObject()
                        .put("ok", true)
                        .put("saved_as", saved.fileName)
                        .put("bytes", saved.bytesWritten)
                        .toString()
                    writeJson(os, 200, okJson, respEncCtx)
                } catch (t: Throwable) {
                    NensLog.e("ServerUpload", "Inbound /upload failed for $rawName", t)
                    writeJson(os, 500, JSONObject().put("ok", false).put("error", t.message ?: "error").toString(), respEncCtx)
                } finally {
                    runCatching { if (wl?.isHeld == true) wl.release() }
                }
                return
            }

            writeJson(os, 404, """{"ok":false,"error":"not found"}""")
        }
    }

    private fun postProgressNotif(id: Int, name: String, pct: Int, route: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = NotificationCompat.Builder(this, CH_TRANSFER)
            .setSmallIcon(R.drawable.ic_stat_nens)
            .setContentTitle("Receiving from PC ($route)")
            .setContentText("$name · $pct%")
            .setProgress(100, pct, false)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
        nm.notify(id, n)
    }

    private fun postPcEventNotif(kind: String, title: String, sub: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val nid = when (kind) {
            "transform" -> 4201
            "recording" -> 4202
            "focus" -> 4203
            else -> 4200
        }
        val pi = PendingIntent.getActivity(
            this,
            nid,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, CH_PC_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_nens)
            .setContentTitle(title)
            .setContentText(sub.ifBlank { "Completed on PC" })
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        nm.notify(nid, n)
    }

    private fun syncFocusNotification(focus: RemoteFocusStatus) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!focus.timerRunning) {
            nm.cancel(NOTIF_FOCUS_ID)
            return
        }
        val mm = focus.remainingSecs / 60
        val ss = focus.remainingSecs % 60
        val clock = String.format(java.util.Locale.US, "%02d:%02d", mm, ss)
        val label = when {
            focus.isBreak -> "Break"
            focus.mode == "timer" -> "Quick Timer"
            focus.mode == "stopwatch" -> "Stopwatch"
            else -> "Pomodoro"
        }
        val stateWord = if (focus.paused) "Paused" else "Running"
        val openPi = PendingIntent.getActivity(
            this,
            NOTIF_FOCUS_ID,
            Intent(this, FocusMixerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pausePi = PendingIntent.getService(
            this,
            NOTIF_FOCUS_ID + 1,
            Intent(this, MyNotchReceiverService::class.java).setAction(ACTION_FOCUS_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, CH_FOCUS)
            .setSmallIcon(R.drawable.ic_stat_nens)
            .setContentTitle("$label · $clock ($stateWord)")
            .setContentText(if (focus.deepFocus) "Deep Focus DND Active" else "Synced with Nens PC")
            .setContentIntent(openPi)
            .addAction(
                if (focus.paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (focus.paused) "Resume" else "Pause",
                pausePi,
            )
            .setOnlyAlertOnce(true)
            .setOngoing(!focus.paused)
            .setAutoCancel(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        nm.notify(NOTIF_FOCUS_ID, n)
    }

    private fun postCompletedNotif(id: Int, saved: SavedMediaResult, route: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(saved.uri, saved.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openPi = PendingIntent.getActivity(
            this,
            id,
            Intent.createChooser(viewIntent, "Open ${saved.fileName}"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, CH_TRANSFER)
            .setSmallIcon(R.drawable.ic_stat_nens)
            .setContentTitle("Received from PC: ${saved.fileName}")
            .setContentText("${NetworkHelper.formatBytes(saved.bytesWritten)} · Saved to Downloads/MyNotch ($route)")
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_menu_view, "Open", openPi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        nm.notify(id, n)
    }

    private fun postContinuityNotif(
        id: Int,
        title: String,
        sub: String,
        pi: PendingIntent?,
        fullScreenAlarm: Boolean,
    ) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val b = NotificationCompat.Builder(this, CH_TRANSFER)
            .setSmallIcon(R.drawable.ic_stat_nens)
            .setContentTitle(title)
            .setContentText(sub)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        if (pi != null) {
            b.setContentIntent(pi)
            if (fullScreenAlarm) {
                b.setCategory(NotificationCompat.CATEGORY_ALARM)
                b.setFullScreenIntent(pi, true)
            }
        }
        nm.notify(id, b.build())
    }

    private class ResponseEncCtx(
        val key: ByteArray,
        val version: EncProtocolVersion,
        val method: String,
        val pathOnly: String,
    )

    private fun readMaybeEncryptedBody(
        inp: InputStream,
        contentLen: Long,
        maxBytes: Int,
        reqEnc: ParsedEncHeaders?,
        reqAad: ByteArray?,
        encKey: ByteArray,
    ): ByteArray? {
        val raw = readBodyCapped(inp, contentLen, maxBytes) ?: return null
        if (reqEnc == null || raw.isEmpty()) return raw
        return runCatching { CryptoHelper.decryptWithAad(encKey, reqEnc.nonce, raw, reqAad) }.getOrNull()
    }

    private fun readBodyCapped(inp: InputStream, contentLen: Long, maxBytes: Int): ByteArray? {
        if (contentLen < 0 || contentLen > maxBytes) return null
        val out = ByteArrayOutputStream(contentLen.toInt())
        val buf = ByteArray(16_384)
        var rem = contentLen
        while (rem > 0) {
            val n = inp.read(buf, 0, minOf(buf.size.toLong(), rem).toInt())
            if (n <= 0) return null
            out.write(buf, 0, n)
            rem -= n
        }
        return out.toByteArray()
    }

    private fun readHeaders(inp: InputStream): ByteArray? {
        val out = ByteArrayOutputStream(1024)
        var state = 0
        while (out.size() < 32_768) {
            val b = inp.read()
            if (b < 0) return null
            out.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) return out.toByteArray() else 0
                else -> 0
            }
        }
        return null
    }

    private fun writeJson(
        os: java.io.OutputStream,
        status: Int,
        json: String,
        respEncCtx: ResponseEncCtx? = null,
    ) {
        val reason = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            409 -> "Conflict"
            426 -> "Upgrade Required"
            else -> "Error"
        }
        val plain = json.toByteArray(Charsets.UTF_8)
        val wire: ByteArray
        val encHdr = if (respEncCtx != null) {
            when (respEncCtx.version) {
                EncProtocolVersion.V2 -> {
                    val ts = CryptoHelper.currentUnixSecs()
                    val aad = CryptoHelper.buildV2Aad(respEncCtx.method, respEncCtx.pathOnly, ts)
                    val (nonce, ct) = CryptoHelper.encryptWithAad(respEncCtx.key, plain, aad)
                    wire = ct
                    "X-Nens-Enc: aes256gcm-v2\r\nX-Nens-Nonce: ${CryptoHelper.encodeNonce(nonce)}\r\nX-Nens-Ts: $ts\r\n"
                }
                EncProtocolVersion.V1 -> {
                    val (nonce, ct) = CryptoHelper.encrypt(respEncCtx.key, plain)
                    wire = ct
                    "X-Nens-Enc: aes256gcm\r\nX-Nens-Nonce: ${CryptoHelper.encodeNonce(nonce)}\r\n"
                }
            }
        } else {
            wire = plain
            ""
        }
        val raw = "HTTP/1.1 $status $reason\r\nContent-Type: application/json\r\nContent-Length: ${wire.size}\r\n${encHdr}Connection: close\r\n\r\n"
        os.write(raw.toByteArray(Charsets.US_ASCII))
        os.write(wire)
        os.flush()
    }

    private fun writeBytes(
        os: java.io.OutputStream,
        status: Int,
        contentType: String,
        bytes: ByteArray,
        extraHeaders: String = "",
        respEncCtx: ResponseEncCtx? = null,
    ) {
        val wire: ByteArray
        val encHdr = if (respEncCtx != null) {
            when (respEncCtx.version) {
                EncProtocolVersion.V2 -> {
                    val ts = CryptoHelper.currentUnixSecs()
                    val aad = CryptoHelper.buildV2Aad(respEncCtx.method, respEncCtx.pathOnly, ts)
                    val (nonce, ct) = CryptoHelper.encryptWithAad(respEncCtx.key, bytes, aad)
                    wire = ct
                    "X-Nens-Enc: aes256gcm-v2\r\nX-Nens-Nonce: ${CryptoHelper.encodeNonce(nonce)}\r\nX-Nens-Ts: $ts\r\n"
                }
                EncProtocolVersion.V1 -> {
                    val (nonce, ct) = CryptoHelper.encrypt(respEncCtx.key, bytes)
                    wire = ct
                    "X-Nens-Enc: aes256gcm\r\nX-Nens-Nonce: ${CryptoHelper.encodeNonce(nonce)}\r\n"
                }
            }
        } else {
            wire = bytes
            ""
        }
        val raw = "HTTP/1.1 $status OK\r\nContent-Type: $contentType\r\nContent-Length: ${wire.size}\r\n${encHdr}${extraHeaders}Connection: close\r\n\r\n"
        os.write(raw.toByteArray(Charsets.US_ASCII))
        os.write(wire)
        os.flush()
    }

    private fun urlDecode(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.isEmpty() || a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }
}
