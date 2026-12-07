package com.mynotch.companion

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.roundToInt

class RemoteTabController(private val host: MainActivity) {
    private data class AppMixerRowHolder(
        val pid: Int,
        val displayName: String,
        val nameTv: TextView,
        val muteBtn: Button,
        val slider: AppleCapsuleSliderView,
        var muted: Boolean,
        var lastCommitMs: Long = 0L,
    )

    private lateinit var remoteLiveContainer: LinearLayout
    private lateinit var remoteOfflineCard: LinearLayout
    private lateinit var offlineTitleTv: TextView
    private lateinit var offlineSubTv: TextView
    private lateinit var offlineStatusTv: TextView
    private lateinit var wakePcBtn: Button

    private lateinit var remoteGlowBanner: View
    private lateinit var remoteHeaderSub: TextView
    private lateinit var remoteSessionsScroll: HorizontalScrollView
    private lateinit var remoteSessionsRow: LinearLayout
    lateinit var remoteMediaContent: LinearLayout
        private set
    private lateinit var remoteAlbumArtImg: ImageView
    private lateinit var remoteTrackTv: TextView
    private lateinit var remoteArtistTv: TextView
    private lateinit var remotePlayBtn: Button
    private lateinit var remotePcAudioBtn: Button
    private lateinit var remoteVolLabelTv: TextView
    lateinit var remoteVolSlider: AppleCapsuleSliderView
        private set
    private lateinit var remoteMuteBtn: Button
    private lateinit var brightnessCard: LinearLayout
    private lateinit var brightnessLabelTv: TextView
    private lateinit var brightnessSlider: AppleCapsuleSliderView
    private lateinit var audioOutputScroll: HorizontalScrollView
    private lateinit var audioOutputRow: LinearLayout
    private lateinit var appVolContainer: LinearLayout
    private val appMixerRows = linkedMapOf<Int, AppMixerRowHolder>()

    var lastVolCommitMs = 0L
    private var lastVolumePct = 50
    private var lastMuted = false
    private var lastBrightnessCommitMs = 0L
    private var lastBrightnessLiveMs = 0L
    private var lastBrightnessPct = 70
    private var isOfflineUi = false
    private var wakeAttemptGen = 0
    private var lastDynamicAccentColor = Color.parseColor("#38BDF8")
    var selectedMediaSessionId: String = ""
        private set
    var lastSessions: List<MediaSessionItem> = emptyList()
        private set
    private var lastAppVolumes: List<AppAudioSessionItem> = emptyList()
    private var lastAudioOutputs: List<AudioOutputDeviceItem> = emptyList()
    private var lastAmbientRgb = intArrayOf(56, 189, 248)
    private var lastAlbumArtKey = ""
    private var cachedAlbumBitmap: Bitmap? = null

    @SuppressLint("ClickableViewAccessibility")
    fun build(d: Float, pad: Int): LinearLayout {
        val rootCol = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }

        // Smart OLED Offline / Wake-on-LAN Card (shown automatically when paired PC is unreachable)
        remoteOfflineCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (18 * d).toInt(), pad, (18 * d).toInt())
            visibility = View.GONE
        }
        val offTop = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val offDot = View(host).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#F59E0B"))
            }
        }
        offlineTitleTv = TextView(host).apply {
            text = "PC is Offline"
            textSize = 18f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        offTop.addView(offDot, LinearLayout.LayoutParams((10 * d).toInt(), (10 * d).toInt()).apply {
            marginEnd = (10 * d).toInt()
        })
        offTop.addView(offlineTitleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        remoteOfflineCard.addView(offTop, host.marginBottom((6 * d).toInt()))

        offlineSubTv = TextView(host).apply {
            text = "Last seen --"
            textSize = 12.5f
            setTextColor(Color.parseColor("#94A3B8"))
        }
        remoteOfflineCard.addView(offlineSubTv, host.marginBottom((16 * d).toInt()))

        wakePcBtn = Button(host).apply {
            text = "Wake PC (Start)"
            textSize = 14.5f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener {
                HapticHelper.tap(it)
                triggerWakeOnLan()
            }
        }
        remoteOfflineCard.addView(wakePcBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (50 * d).toInt(),
        ).apply {
            bottomMargin = (10 * d).toInt()
        })

        offlineStatusTv = TextView(host).apply {
            text = "Tap Wake PC to broadcast a Magic Packet over your Wi-Fi or wired LAN."
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
        }
        remoteOfflineCard.addView(offlineStatusTv, host.marginBottom((12 * d).toInt()))

        val retryBtn = Button(host).apply {
            text = "Retry Now"
            textSize = 13f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                HapticHelper.tap(it)
                offlineStatusTv.text = "Checking PC connection..."
                host.refreshRemoteStatus()
            }
        }
        remoteOfflineCard.addView(retryBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (44 * d).toInt(),
        ))
        rootCol.addView(remoteOfflineCard, host.marginBottom((12 * d).toInt()))

        remoteLiveContainer = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        val col = remoteLiveContainer
        rootCol.addView(col)

        val mediaCard = FrameLayout(host).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#121214"))
                cornerRadius = 20 * d
            }
            clipToOutline = true
        }
        remoteGlowBanner = View(host).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (165 * d).toInt(),
            )
        }
        mediaCard.addView(remoteGlowBanner)

        val mediaInner = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (16 * d).toInt(), pad, (16 * d).toInt())
        }
        val hdr = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        remoteHeaderSub = TextView(host).apply {
            text = "Now Playing · PC"
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
        }
        val refBtn = Button(host).apply {
            text = "Refresh"
            textSize = 11.5f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt())
            setOnClickListener {
                host.refreshRemoteStatus()
                refreshAppVolumes()
            }
        }
        hdr.addView(remoteHeaderSub, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        hdr.addView(refBtn)
        mediaInner.addView(hdr)

        remoteSessionsRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        remoteSessionsScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            setPadding(0, (10 * d).toInt(), 0, (4 * d).toInt())
            addView(remoteSessionsRow)
        }
        mediaInner.addView(remoteSessionsScroll)

        // Swipeable Media Cover + Title Block
        remoteMediaContent = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (10 * d).toInt(), 0, (14 * d).toInt())
        }
        val coverFrame = FrameLayout(host).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A1A1D"))
                cornerRadius = 16 * d
            }
            clipToOutline = true
        }
        remoteAlbumArtImg = ImageView(host).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(android.R.drawable.ic_media_play)
            setColorFilter(Color.parseColor("#38BDF8"))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        coverFrame.addView(remoteAlbumArtImg)

        val textStack = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        remoteTrackTv = TextView(host).apply {
            text = "No Active Media"
            textSize = 17.5f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        remoteArtistTv = TextView(host).apply {
            text = "Play music or video on your PC (swipe to switch)"
            textSize = 12.5f
            setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, (4 * d).toInt(), 0, 0)
        }
        textStack.addView(remoteTrackTv)
        textStack.addView(remoteArtistTv)

        remoteMediaContent.addView(coverFrame, LinearLayout.LayoutParams((68 * d).toInt(), (68 * d).toInt()).apply {
            marginEnd = (14 * d).toInt()
        })
        remoteMediaContent.addView(textStack, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        var swipeDownX = 0f
        var swipeDownY = 0f
        remoteMediaContent.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    swipeDownX = ev.x
                    swipeDownY = ev.y
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = ev.x - swipeDownX
                    val dy = ev.y - swipeDownY
                    if (abs(dx) > 48f * d && abs(dx) > abs(dy) && lastSessions.size > 1) {
                        cycleMediaSession(dir = if (dx < 0) 1 else -1)
                        HapticHelper.tap(v)
                    }
                    true
                }
                else -> false
            }
        }
        mediaInner.addView(remoteMediaContent)

        val ctrlRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        val prevBtn = Button(host).apply {
            text = "⏮ Prev"
            textSize = 13.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { host.sendRemote("prev") }
        }
        remotePlayBtn = Button(host).apply {
            text = "Play / Pause"
            textSize = 14f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener { host.sendRemote("play_pause") }
        }
        val nextBtn = Button(host).apply {
            text = "Next ⏭"
            textSize = 13.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { host.sendRemote("next") }
        }
        ctrlRow.addView(prevBtn, LinearLayout.LayoutParams(0, (48 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        ctrlRow.addView(remotePlayBtn, LinearLayout.LayoutParams(0, (48 * d).toInt(), 1.4f).apply { marginEnd = (8 * d).toInt() })
        ctrlRow.addView(nextBtn, LinearLayout.LayoutParams(0, (48 * d).toInt(), 1f))
        mediaInner.addView(ctrlRow)
        mediaCard.addView(mediaInner)
        col.addView(mediaCard, host.marginBottom((12 * d).toInt()))

        // PC Audio -> Phone Headphones + Focus & Clipboard Quick Sheets
        val streamCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        remotePcAudioBtn = Button(host).apply {
            text = "Listen to PC Audio on Phone: OFF"
            textSize = 13f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { togglePcAudioStream() }
        }
        streamCard.addView(remotePcAudioBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (46 * d).toInt()).apply {
            bottomMargin = (8 * d).toInt()
        })
        val quickRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        val openFocusBtn = Button(host).apply {
            text = "Focus & Sound Mixer"
            textSize = 12.5f
            setTextColor(Color.parseColor("#A7F3D0"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { host.startActivity(Intent(host, FocusMixerActivity::class.java)) }
        }
        val openClipBtn = Button(host).apply {
            text = "PC Clipboard (15)"
            textSize = 12.5f
            setTextColor(Color.parseColor("#BAE6FD"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { host.startActivity(Intent(host, ClipboardHistoryActivity::class.java)) }
        }
        quickRow.addView(openFocusBtn, LinearLayout.LayoutParams(0, (42 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        quickRow.addView(openClipBtn, LinearLayout.LayoutParams(0, (42 * d).toInt(), 1f))
        streamCard.addView(quickRow)
        col.addView(streamCard, host.marginBottom((12 * d).toInt()))

        // System Volume Capsule Card
        val volCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        val volTop = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        remoteVolLabelTv = TextView(host).apply {
            text = "System Volume · --%"
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        remoteMuteBtn = Button(host).apply {
            text = "Mute"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_chip)
            setOnClickListener { host.sendRemote("mute") }
        }
        volTop.addView(remoteVolLabelTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        volTop.addView(remoteMuteBtn)
        volCard.addView(volTop, host.marginBottom((8 * d).toInt()))

        remoteVolSlider = AppleCapsuleSliderView(host).apply {
            onProgressLive = { pct ->
                remoteVolLabelTv.text = "System Volume · $pct%"
            }
            onProgressCommit = { pct ->
                lastVolCommitMs = SystemClock.elapsedRealtime()
                lastVolumePct = pct
                lastMuted = false
                remoteVolLabelTv.text = "System Volume · $pct%"
                host.sendRemote("volume", pct)
            }
        }
        volCard.addView(remoteVolSlider, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        col.addView(volCard, host.marginBottom((12 * d).toInt()))

        // Screen Brightness Capsule Card
        brightnessCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        brightnessLabelTv = TextView(host).apply {
            text = "Screen Brightness · --%"
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        brightnessCard.addView(brightnessLabelTv, host.marginBottom((8 * d).toInt()))

        brightnessSlider = AppleCapsuleSliderView(host).apply {
            accentColor = Color.parseColor("#FBBF24")
            progress = lastBrightnessPct
            onProgressLive = { pct ->
                brightnessLabelTv.text = "Screen Brightness · $pct%"
                val nowMs = SystemClock.elapsedRealtime()
                if (nowMs - lastBrightnessLiveMs >= 75L) {
                    lastBrightnessLiveMs = nowMs
                    sendBrightness(pct, live = true)
                }
            }
            onProgressCommit = { pct ->
                lastBrightnessCommitMs = SystemClock.elapsedRealtime()
                lastBrightnessPct = pct
                brightnessLabelTv.text = "Screen Brightness · $pct%"
                sendBrightness(pct, live = false)
            }
        }
        brightnessCard.addView(brightnessSlider, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        col.addView(brightnessCard, host.marginBottom((12 * d).toInt()))

        // PC Audio Output Switcher Card
        val outCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        val outHdr = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val outTitle = TextView(host).apply {
            text = "PC Audio Output"
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        val outRefBtn = Button(host).apply {
            text = "Scan"
            textSize = 11.5f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt())
            setOnClickListener {
                HapticHelper.tap(it)
                refreshAudioOutputs()
            }
        }
        outHdr.addView(outTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        outHdr.addView(outRefBtn)
        outCard.addView(outHdr, host.marginBottom((8 * d).toInt()))

        audioOutputRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        audioOutputScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            addView(audioOutputRow)
        }
        outCard.addView(audioOutputScroll)
        col.addView(outCard, host.marginBottom((12 * d).toInt()))

        // Per-App Volume Mixer Card (WASAPI)
        val appMixerCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        val appMixerHdr = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appMixerTitle = TextView(host).apply {
            text = "Per-App Volume Mixer"
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        val refreshAppsBtn = Button(host).apply {
            text = "Sync"
            textSize = 11.5f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt())
            setOnClickListener { refreshAppVolumes() }
        }
        appMixerHdr.addView(appMixerTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        appMixerHdr.addView(refreshAppsBtn)
        appMixerCard.addView(appMixerHdr, host.marginBottom((8 * d).toInt()))

        appVolContainer = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        appVolContainer.addView(host.bodyLabel("No active Windows audio apps yet."))
        appMixerCard.addView(appVolContainer)
        col.addView(appMixerCard, host.marginBottom((12 * d).toInt()))

        // Power Actions Row
        val pwrCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        val pwrTitle = TextView(host).apply {
            text = "PC Power"
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B8"))
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        pwrCard.addView(pwrTitle)

        val pwrRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        val lockBtn = Button(host).apply {
            text = "Lock PC"
            textSize = 12.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                host.confirmPowerAction("Lock Windows PC?", "Your PC screen will lock immediately.", "Lock", "lock")
            }
        }
        val dispBtn = Button(host).apply {
            text = "Display Off"
            textSize = 12.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                host.confirmPowerAction("Turn Off PC Display?", "Moves monitor(s) into power-saving standby.", "Turn Off", "monitor_off")
            }
        }
        val sleepBtn = Button(host).apply {
            text = "Sleep"
            textSize = 12.5f
            setTextColor(Color.parseColor("#FCA5A5"))
            setBackgroundResource(R.drawable.btn_rose)
            setOnClickListener {
                host.confirmPowerAction("Put PC to Sleep?", "Active remote streams will disconnect.", "Sleep", "sleep")
            }
        }
        pwrRow.addView(lockBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        pwrRow.addView(dispBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        pwrRow.addView(sleepBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 0.9f))
        pwrCard.addView(pwrRow)

        val pwrRow2 = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        val restartBtn = Button(host).apply {
            text = "Restart"
            textSize = 12.5f
            setTextColor(Color.parseColor("#F43F5E"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_rose)
            setOnClickListener {
                host.confirmPowerAction(
                    "Restart Windows PC?",
                    "Your PC will close open apps and reboot immediately.",
                    "Restart",
                    "restart",
                    destructive = true,
                )
            }
        }
        val shutdownBtn = Button(host).apply {
            text = "Shutdown"
            textSize = 12.5f
            setTextColor(Color.parseColor("#F43F5E"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_rose)
            setOnClickListener {
                host.confirmPowerAction(
                    "Shut Down Windows PC?",
                    "Your PC will power off immediately. Unsaved work may be lost.",
                    "Shut Down",
                    "shutdown",
                    destructive = true,
                )
            }
        }
        pwrRow2.addView(restartBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        pwrRow2.addView(shutdownBtn, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f))
        pwrCard.addView(pwrRow2, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = (8 * d).toInt()
        })

        val shotBtn = Button(host).apply {
            text = "Screenshot PC (Full Resolution)"
            textSize = 13f
            setTextColor(Color.parseColor("#E0F2FE"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { host.captureAndPreviewPcScreenshot() }
        }
        pwrCard.addView(shotBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (46 * d).toInt(),
        ).apply {
            topMargin = (10 * d).toInt()
        })
        col.addView(pwrCard)

        updateAmbientGlowBackground(lastAmbientRgb)
        return rootCol
    }

    fun refreshHeaderForConfig(cfg: PairedPcConfig?) {
        if (!::remoteHeaderSub.isInitialized) return
        remoteHeaderSub.text = if (cfg == null) "Remote · Not Paired" else "Now Playing · ${cfg.pcName}"
        if (cfg == null) {
            showOnlineState()
        } else if (isOfflineUi && ::offlineTitleTv.isInitialized) {
            offlineTitleTv.text = "${cfg.pcName} is Offline"
            offlineSubTv.text = "Last seen ${Prefs.formatRelativeLastSeen(host)}"
        }
    }

    fun showOfflineState() {
        val cfg = Prefs.getPairedPc(host) ?: return
        if (!::remoteOfflineCard.isInitialized || !::remoteLiveContainer.isInitialized) return
        offlineTitleTv.text = "${cfg.pcName} is Offline"
        offlineSubTv.text = "Last seen ${Prefs.formatRelativeLastSeen(host)}"
        if (!isOfflineUi) {
            isOfflineUi = true
            remoteLiveContainer.visibility = View.GONE
            remoteOfflineCard.alpha = 0f
            remoteOfflineCard.visibility = View.VISIBLE
            remoteOfflineCard.animate().alpha(1f).setDuration(200L).start()
        }
    }

    fun showOnlineState() {
        wakeAttemptGen++
        if (!::remoteOfflineCard.isInitialized || !::remoteLiveContainer.isInitialized) return
        wakePcBtn.isEnabled = true
        wakePcBtn.text = "Wake PC (Start)"
        if (isOfflineUi) {
            isOfflineUi = false
            remoteOfflineCard.visibility = View.GONE
            remoteLiveContainer.alpha = 0f
            remoteLiveContainer.visibility = View.VISIBLE
            remoteLiveContainer.animate().alpha(1f).setDuration(200L).start()
        }
    }

    private fun triggerWakeOnLan() {
        val cfg = Prefs.getPairedPc(host)
        if (cfg == null || cfg.pcMac.isBlank()) {
            offlineStatusTv.text = "No saved PC MAC address yet. Pair or connect once on Wi-Fi first."
            return
        }
        val gen = ++wakeAttemptGen
        wakePcBtn.isEnabled = false
        wakePcBtn.text = "Sending Magic Packet..."
        offlineStatusTv.text = "Broadcasting Wake-on-LAN packets to ${cfg.pcMac}..."
        host.ioExec.execute {
            val res = WakeOnLanHelper.sendMagicPacket(cfg.pcMac)
            host.runOnUiThread {
                if (wakeAttemptGen != gen) return@runOnUiThread
                res.onSuccess { sentCount ->
                    wakePcBtn.text = "Waking ${cfg.pcName}..."
                    offlineStatusTv.text = "Wake signal sent ($sentCount packets) — waiting for PC (1/15)..."
                    pollWakeAttempt(cfg, gen, attempt = 1)
                }.onFailure { err ->
                    wakePcBtn.isEnabled = true
                    wakePcBtn.text = "Wake PC (Start)"
                    offlineStatusTv.text = err.message ?: "Unable to broadcast Wake-on-LAN packet."
                }
            }
        }
    }

    private fun pollWakeAttempt(cfg: PairedPcConfig, gen: Int, attempt: Int) {
        if (wakeAttemptGen != gen) return
        if (attempt > 15) {
            wakePcBtn.isEnabled = true
            wakePcBtn.text = "Wake PC (Start)"
            offlineStatusTv.text = "PC did not wake yet. Ensure it's in Sleep (Wi-Fi) or wired Ethernet with BIOS Wake-on-LAN enabled."
            return
        }
        host.mainHandler.postDelayed({
            if (wakeAttemptGen != gen) return@postDelayed
            offlineStatusTv.text = "Waiting for ${cfg.pcName} to boot ($attempt/15)..."
            host.ioExec.execute {
                val ok = runCatching { HybridClient.sendHello(host, cfg, isPair = false) }.isSuccess
                if (ok) {
                    host.runOnUiThread {
                        if (wakeAttemptGen != gen) return@runOnUiThread
                        showOnlineState()
                        host.refreshRemoteStatus()
                        host.refreshUi()
                    }
                } else {
                    host.runOnUiThread { pollWakeAttempt(cfg, gen, attempt + 1) }
                }
            }
        }, 2000L)
    }

    private fun sendBrightness(pct: Int, live: Boolean) {
        val cfg = Prefs.getPairedPc(host) ?: return
        lastBrightnessPct = pct.coerceIn(0, 100)
        host.ioExec.execute {
            runCatching { HybridClient.setBrightness(cfg, lastBrightnessPct, host) }
                .onSuccess { res ->
                    if (!live) {
                        host.runOnUiThread {
                            lastBrightnessCommitMs = SystemClock.elapsedRealtime()
                            applyBrightnessUi(res.brightnessPct ?: lastBrightnessPct, fromCommit = true)
                        }
                    }
                }
        }
    }

    fun applyBrightnessUi(pctOpt: Int?, fromCommit: Boolean = false) {
        if (!::brightnessCard.isInitialized) return
        if (pctOpt == null) {
            brightnessCard.visibility = View.GONE
            return
        }
        brightnessCard.visibility = View.VISIBLE
        val clamped = pctOpt.coerceIn(0, 100)
        val nowMs = SystemClock.elapsedRealtime()
        if (!fromCommit && (brightnessSlider.isDragging || (nowMs - lastBrightnessCommitMs) < 2200L)) {
            return
        }
        lastBrightnessPct = clamped
        brightnessSlider.progress = clamped
        brightnessLabelTv.text = "Screen Brightness · $clamped%"
    }

    fun onRemoteStatusSuccess(st: RemotePcStatus) {
        if (::remoteHeaderSub.isInitialized) {
            remoteHeaderSub.text = "${st.pcName} · ${st.routeLabel} · ${st.latencyMs}ms"
        }
        updateAmbientGlowBackground(st.ambientRgb)
        renderMediaSessions(st.sessions)
        val activeSel = st.sessions.firstOrNull { it.sessionId.equals(selectedMediaSessionId, ignoreCase = true) }
        if (activeSel != null) {
            applyActiveTrackUi(
                title = activeSel.title.ifBlank { activeSel.appLabel },
                artist = listOf(activeSel.artist, activeSel.appLabel).filter { it.isNotBlank() }.joinToString(" · "),
                playing = activeSel.isPlaying,
                sessionId = activeSel.sessionId,
                pcName = st.pcName,
                routeLabel = st.routeLabel,
                hasMedia = true,
            )
        } else {
            applyActiveTrackUi(
                title = st.trackTitle,
                artist = st.trackArtist,
                playing = st.isPlaying,
                sessionId = "",
                pcName = st.pcName,
                routeLabel = st.routeLabel,
                hasMedia = st.hasMedia,
            )
        }
        applyVolumeUi(st.volumePct, st.muted)
        applyBrightnessUi(st.brightnessPct)
    }

    fun applyActiveTrackUi(
        title: String,
        artist: String,
        playing: Boolean,
        sessionId: String,
        pcName: String,
        routeLabel: String,
        hasMedia: Boolean,
    ) {
        if (hasMedia || title.isNotBlank()) {
            val dispTitle = title.ifBlank { "Playing Media" }
            val dispArtist = artist.ifBlank { pcName }
            remoteTrackTv.text = dispTitle
            remoteArtistTv.text = dispArtist
            remotePlayBtn.text = if (playing) "Pause" else "Play"
            host.homeCtrl.updateMiniMedia(true, dispTitle, "$dispArtist · ${if (playing) "Playing" else "Paused"}", playing)

            val artKey = "$dispTitle|$dispArtist|$sessionId"
            if (artKey != lastAlbumArtKey) {
                lastAlbumArtKey = artKey
                val cfg = Prefs.getPairedPc(host)
                if (cfg != null) {
                    host.mediaExec.execute {
                        val bmp = HybridClient.fetchAlbumArt(host, cfg, sessionId)
                        host.runOnUiThread {
                            if (lastAlbumArtKey == artKey) {
                                cachedAlbumBitmap = bmp
                                if (bmp != null) {
                                    remoteAlbumArtImg.clearColorFilter()
                                    remoteAlbumArtImg.setImageBitmap(bmp)
                                } else {
                                    remoteAlbumArtImg.setColorFilter(Color.parseColor("#38BDF8"))
                                    remoteAlbumArtImg.setImageResource(android.R.drawable.ic_media_play)
                                }
                                host.homeCtrl.updateMiniArt(bmp)
                            }
                        }
                    }
                }
            }
        } else {
            lastAlbumArtKey = ""
            cachedAlbumBitmap = null
            remoteTrackTv.text = "No Active Media"
            remoteArtistTv.text = if (routeLabel.isNotBlank()) "Connected via $routeLabel" else "Play music or video on PC"
            remotePlayBtn.text = "Play / Pause"
            remoteAlbumArtImg.setColorFilter(Color.parseColor("#38BDF8"))
            remoteAlbumArtImg.setImageResource(android.R.drawable.ic_media_play)
            host.homeCtrl.updateMiniMedia(false, "No Active PC Media", "Tap to open Remote & Per-App Mixer", false)
            host.homeCtrl.updateMiniArt(null)
        }
    }

    fun togglePcAudioStream() {
        val cfg = Prefs.getPairedPc(host) ?: return
        if (PcAudioStreamPlayer.isStreaming()) {
            PcAudioStreamPlayer.stop()
            updatePcAudioButtonUi()
        } else {
            PcAudioStreamPlayer.start(cfg) { streaming, msg ->
                host.runOnUiThread {
                    updatePcAudioButtonUi(msg)
                    if (!streaming && msg != null) {
                        Toast.makeText(host, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun updatePcAudioButtonUi(customMsg: String? = null) {
        if (!::remotePcAudioBtn.isInitialized) return
        val on = PcAudioStreamPlayer.isStreaming()
        if (on) {
            remotePcAudioBtn.text = customMsg ?: "Listening to PC Audio · Live (Tap to Stop)"
            remotePcAudioBtn.setTextColor(Color.parseColor("#A7F3D0"))
            remotePcAudioBtn.setBackgroundResource(R.drawable.btn_emerald)
        } else {
            remotePcAudioBtn.text = "Listen to PC Audio on Phone: OFF"
            remotePcAudioBtn.setTextColor(Color.WHITE)
            remotePcAudioBtn.setBackgroundResource(R.drawable.btn_secondary)
        }
    }

    private fun cycleMediaSession(dir: Int) {
        if (lastSessions.size <= 1) return
        val curIdx = lastSessions.indexOfFirst { it.sessionId.equals(selectedMediaSessionId, ignoreCase = true) }
            .takeIf { it >= 0 } ?: 0
        val nextIdx = (curIdx + dir + lastSessions.size) % lastSessions.size
        val next = lastSessions[nextIdx]
        selectedMediaSessionId = next.sessionId

        remoteMediaContent.translationX = dir * 24f * host.resources.displayMetrics.density
        remoteMediaContent.alpha = 0.35f
        remoteMediaContent.animate().translationX(0f).alpha(1f).setDuration(170L).start()

        renderMediaSessions(lastSessions)
        applyActiveTrackUi(
            title = next.title.ifBlank { next.appLabel },
            artist = listOf(next.artist, next.appLabel).filter { it.isNotBlank() }.joinToString(" · "),
            playing = next.isPlaying,
            sessionId = next.sessionId,
            pcName = Prefs.getPairedPc(host)?.pcName ?: "PC",
            routeLabel = "",
            hasMedia = true,
        )
    }

    fun updateAmbientGlowBackground(rgb: IntArray) {
        lastAmbientRgb = rgb
        val r = rgb.getOrElse(0) { 56 }.coerceIn(0, 255)
        val g = rgb.getOrElse(1) { 189 }.coerceIn(0, 255)
        val b = rgb.getOrElse(2) { 248 }.coerceIn(0, 255)
        val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val boost = if (luma < 115f) (135f / luma.coerceAtLeast(24f)).coerceAtMost(2.8f) else 1f
        val ar = (r * boost + 24).roundToInt().coerceIn(85, 255)
        val ag = (g * boost + 24).roundToInt().coerceIn(85, 255)
        val ab = (b * boost + 24).roundToInt().coerceIn(85, 255)
        lastDynamicAccentColor = Color.rgb(ar, ag, ab)

        if (::remoteGlowBanner.isInitialized) {
            remoteGlowBanner.background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(122, ar, ag, ab), Color.TRANSPARENT),
            )
        }
        if (::remoteVolSlider.isInitialized) {
            remoteVolSlider.accentColor = lastDynamicAccentColor
        }
        if (::remoteHeaderSub.isInitialized) {
            remoteHeaderSub.setTextColor(Color.rgb((ar + 40).coerceAtMost(255), (ag + 40).coerceAtMost(255), (ab + 40).coerceAtMost(255)))
        }
        for (row in appMixerRows.values) {
            row.slider.accentColor = lastDynamicAccentColor
        }
    }

    fun refreshAudioOutputs() {
        val cfg = Prefs.getPairedPc(host) ?: return
        host.ioExec.execute {
            runCatching { HybridClient.fetchAudioOutputs(host, cfg) }
                .onSuccess { list ->
                    host.runOnUiThread { renderAudioOutputs(list) }
                }
        }
    }

    private fun renderAudioOutputs(outputs: List<AudioOutputDeviceItem>) {
        if (!::audioOutputRow.isInitialized) return
        lastAudioOutputs = outputs
        audioOutputRow.removeAllViews()
        if (outputs.isEmpty()) {
            audioOutputRow.addView(host.bodyLabel("No audio playback endpoints found."))
            return
        }
        val d = host.resources.displayMetrics.density
        val cfg = Prefs.getPairedPc(host) ?: return
        for (dev in outputs) {
            val btn = Button(host).apply {
                text = if (dev.isDefault) "● ${dev.name}" else dev.name
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(if (dev.isDefault) Color.BLACK else Color.parseColor("#E2E8F0"))
                setTypeface(null, if (dev.isDefault) Typeface.BOLD else Typeface.NORMAL)
                background = GradientDrawable().apply {
                    setColor(if (dev.isDefault) lastDynamicAccentColor else Color.parseColor("#1A1A1D"))
                    cornerRadius = 14 * d
                }
                setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
                setOnClickListener {
                    HapticHelper.tap(it)
                    val prev = lastAudioOutputs
                    renderAudioOutputs(prev.map { x -> x.copy(isDefault = x.id == dev.id) })
                    host.ioExec.execute {
                        runCatching { HybridClient.setAudioOutput(cfg, dev.id) }
                            .onSuccess {
                                host.runOnUiThread {
                                    Toast.makeText(host, "Output: ${dev.name} ✓", Toast.LENGTH_SHORT).show()
                                }
                                refreshAudioOutputs()
                            }
                            .onFailure { err ->
                                host.runOnUiThread {
                                    renderAudioOutputs(prev)
                                    Toast.makeText(host, "Switch failed: ${err.message}", Toast.LENGTH_SHORT).show()
                                }
                            }
                    }
                }
            }
            audioOutputRow.addView(btn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                (38 * d).toInt(),
            ).apply { marginEnd = (8 * d).toInt() })
        }
    }

    fun refreshAppVolumes() {
        val cfg = Prefs.getPairedPc(host) ?: return
        host.ioExec.execute {
            runCatching { HybridClient.fetchAppVolumes(host, cfg) }
                .onSuccess { list ->
                    host.runOnUiThread { renderAppVolumes(list) }
                }
        }
    }

    private fun renderAppVolumes(apps: List<AppAudioSessionItem>) {
        if (!::appVolContainer.isInitialized) return
        lastAppVolumes = apps
        if (appMixerRows.values.any { it.slider.isDragging }) {
            return
        }
        val nowMs = SystemClock.elapsedRealtime()
        val samePids = apps.isNotEmpty() && apps.map { it.pid } == appMixerRows.keys.toList()
        if (samePids) {
            for (appItem in apps) {
                val h = appMixerRows[appItem.pid] ?: continue
                h.slider.accentColor = lastDynamicAccentColor
                if (!h.slider.isDragging && (nowMs - h.lastCommitMs) >= 1000L) {
                    h.slider.progress = appItem.volumePct
                    h.muted = appItem.muted
                    h.nameTv.text = if (appItem.muted) "${appItem.displayName} · Muted" else "${appItem.displayName} · ${appItem.volumePct}%"
                    h.muteBtn.text = if (appItem.muted) "Unmute" else "Mute"
                    h.muteBtn.setTextColor(Color.parseColor(if (appItem.muted) "#FCA5A5" else "#CBD5E1"))
                    h.muteBtn.setBackgroundResource(if (appItem.muted) R.drawable.btn_rose else R.drawable.pill_chip)
                }
            }
            return
        }

        appMixerRows.clear()
        appVolContainer.removeAllViews()
        if (apps.isEmpty()) {
            appVolContainer.addView(host.bodyLabel("No active Windows playback apps right now."))
            return
        }
        val d = host.resources.displayMetrics.density
        val cfg = Prefs.getPairedPc(host) ?: return
        for (appItem in apps) {
            val rowWrap = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1A1A1D"))
                    cornerRadius = 14 * d
                }
                setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
            }
            val top = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val nameTv = TextView(host).apply {
                text = if (appItem.muted) "${appItem.displayName} · Muted" else "${appItem.displayName} · ${appItem.volumePct}%"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            lateinit var holder: AppMixerRowHolder
            val muteBtn = Button(host).apply {
                text = if (appItem.muted) "Unmute" else "Mute"
                textSize = 11f
                setTextColor(Color.parseColor(if (appItem.muted) "#FCA5A5" else "#CBD5E1"))
                setBackgroundResource(if (appItem.muted) R.drawable.btn_rose else R.drawable.pill_chip)
                setPadding((10 * d).toInt(), (3 * d).toInt(), (10 * d).toInt(), (3 * d).toInt())
            }
            val slider = AppleCapsuleSliderView(host).apply {
                progress = appItem.volumePct
                accentColor = lastDynamicAccentColor
            }
            holder = AppMixerRowHolder(
                pid = appItem.pid,
                displayName = appItem.displayName,
                nameTv = nameTv,
                muteBtn = muteBtn,
                slider = slider,
                muted = appItem.muted,
            )
            appMixerRows[appItem.pid] = holder

            muteBtn.setOnClickListener {
                HapticHelper.tap(it)
                val targetMute = !holder.muted
                holder.muted = targetMute
                holder.lastCommitMs = SystemClock.elapsedRealtime()
                muteBtn.text = if (targetMute) "Unmute" else "Mute"
                muteBtn.setTextColor(Color.parseColor(if (targetMute) "#FCA5A5" else "#CBD5E1"))
                muteBtn.setBackgroundResource(if (targetMute) R.drawable.btn_rose else R.drawable.pill_chip)
                nameTv.text = if (targetMute) "${appItem.displayName} · Muted" else "${appItem.displayName} · ${slider.progress}%"
                host.ioExec.execute {
                    runCatching { HybridClient.setAppVolume(cfg, appItem.pid, null, targetMute) }
                        .onSuccess { (v, m) ->
                            host.runOnUiThread {
                                holder.muted = m
                                holder.lastCommitMs = SystemClock.elapsedRealtime()
                                if (!slider.isDragging) slider.progress = v
                                nameTv.text = if (m) "${appItem.displayName} · Muted" else "${appItem.displayName} · $v%"
                            }
                        }
                }
            }
            slider.onProgressLive = { pct ->
                nameTv.text = "${appItem.displayName} · $pct%"
            }
            slider.onProgressCommit = { pct ->
                holder.lastCommitMs = SystemClock.elapsedRealtime()
                holder.muted = false
                nameTv.text = "${appItem.displayName} · $pct%"
                host.ioExec.execute {
                    runCatching { HybridClient.setAppVolume(cfg, appItem.pid, pct, false) }
                        .onSuccess { (v, m) ->
                            host.runOnUiThread {
                                holder.muted = m
                                holder.lastCommitMs = SystemClock.elapsedRealtime()
                                if (!slider.isDragging) slider.progress = v
                                nameTv.text = if (m) "${appItem.displayName} · Muted" else "${appItem.displayName} · $v%"
                                muteBtn.text = if (m) "Unmute" else "Mute"
                                muteBtn.setTextColor(Color.parseColor(if (m) "#FCA5A5" else "#CBD5E1"))
                                muteBtn.setBackgroundResource(if (m) R.drawable.btn_rose else R.drawable.pill_chip)
                            }
                        }
                }
            }

            top.addView(nameTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            top.addView(muteBtn)
            rowWrap.addView(top, host.marginBottom((4 * d).toInt()))
            rowWrap.addView(slider)
            appVolContainer.addView(rowWrap, host.marginBottom((8 * d).toInt()))
        }
    }

    private fun renderMediaSessions(sessions: List<MediaSessionItem>) {
        lastSessions = sessions
        if (!::remoteSessionsRow.isInitialized) return
        remoteSessionsRow.removeAllViews()
        if (sessions.isEmpty()) {
            remoteSessionsScroll.visibility = View.GONE
            selectedMediaSessionId = ""
            return
        }
        if (selectedMediaSessionId.isNotBlank() && sessions.none { it.sessionId.equals(selectedMediaSessionId, ignoreCase = true) }) {
            selectedMediaSessionId = ""
        }
        if (selectedMediaSessionId.isBlank()) {
            selectedMediaSessionId = sessions.firstOrNull { it.isActive }?.sessionId
                ?: sessions.first().sessionId
        }
        remoteSessionsScroll.visibility = View.VISIBLE
        val d = host.resources.displayMetrics.density
        for (item in sessions) {
            val selected = item.sessionId.equals(selectedMediaSessionId, ignoreCase = true)
            val card = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (selected) "#1E293B" else "#16161A"))
                    cornerRadius = 14 * d
                    setStroke(
                        (1.2f * d).toInt().coerceAtLeast(1),
                        if (selected) lastDynamicAccentColor else Color.parseColor("#27272A"),
                    )
                }
                setOnClickListener {
                    HapticHelper.tap(it)
                    selectedMediaSessionId = item.sessionId
                    renderMediaSessions(lastSessions)
                    applyActiveTrackUi(
                        title = item.title.ifBlank { item.appLabel },
                        artist = listOf(item.artist, item.appLabel).filter { s -> s.isNotBlank() }.joinToString(" · "),
                        playing = item.isPlaying,
                        sessionId = item.sessionId,
                        pcName = Prefs.getPairedPc(host)?.pcName ?: "PC",
                        routeLabel = "",
                        hasMedia = true,
                    )
                }
            }
            val appLine = TextView(host).apply {
                text = (if (item.isPlaying) "▶ " else "⏸ ") + item.appLabel
                textSize = 11.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (selected) "#7DD3FC" else "#E2E8F0"))
                maxLines = 1
            }
            val titleLine = TextView(host).apply {
                text = item.title.ifBlank { "Idle Session" }
                textSize = 11f
                setTextColor(Color.parseColor("#94A3B8"))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            card.addView(appLine)
            card.addView(titleLine)
            remoteSessionsRow.addView(card, LinearLayout.LayoutParams((142 * d).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = (8 * d).toInt()
            })
        }
    }

    fun applyVolumeUi(volPct: Int, muted: Boolean, fromCommit: Boolean = false) {
        val nowMs = SystemClock.elapsedRealtime()
        if (::remoteVolSlider.isInitialized) {
            if (remoteVolSlider.isDragging) return
            if (!fromCommit && (nowMs - lastVolCommitMs) < 1000L) return
            remoteVolSlider.progress = volPct.coerceIn(0, 100)
        }
        lastVolumePct = volPct.coerceIn(0, 100)
        lastMuted = muted
        remoteVolLabelTv.text = if (muted) "System Volume · Muted" else "System Volume · ${lastVolumePct}%"
        if (muted) {
            remoteMuteBtn.text = "Muted"
            remoteMuteBtn.setTextColor(Color.parseColor("#FCA5A5"))
            remoteMuteBtn.setBackgroundResource(R.drawable.btn_rose)
        } else {
            remoteMuteBtn.text = "Mute"
            remoteMuteBtn.setTextColor(Color.WHITE)
            remoteMuteBtn.setBackgroundResource(R.drawable.pill_chip)
        }
    }
}
