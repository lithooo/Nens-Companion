package com.mynotch.companion

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors

class FocusMixerActivity : AppCompatActivity() {
    private val ioExec = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var statusSubTv: TextView
    private lateinit var phaseTv: TextView
    private lateinit var countdownTv: TextView
    private lateinit var timerToggleBtn: Button
    private lateinit var dndBtn: Button
    private lateinit var playAmbientBtn: Button
    private lateinit var masterVolTv: TextView
    private lateinit var masterVolSlider: AppleCapsuleSliderView
    private lateinit var mixesRow: LinearLayout
    private lateinit var channelsCol: LinearLayout

    private var lastStatus: RemoteFocusStatus? = null
    private val pollRunnable = object : Runnable {
        override fun run() {
            refreshStatus(quiet = true)
            mainHandler.postDelayed(this, 2_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            Toast.makeText(this, "Pair your PC first", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val d = resources.displayMetrics.density
        val pad = (18 * d).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(pad, (16 * d).toInt(), pad, pad)
        }

        // Top Bar
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleTv = TextView(this).apply {
            text = "Focus & Mixer"
            textSize = 24f
            setTextColor(Color.parseColor("#F8FAFC"))
            setTypeface(null, Typeface.BOLD)
        }
        statusSubTv = TextView(this).apply {
            text = "${cfg.pcName} · Syncing Focus Engine"
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
        }
        titleCol.addView(titleTv)
        titleCol.addView(statusSubTv)
        val closeBtn = Button(this).apply {
            text = "Close"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
            setOnClickListener { finish() }
        }
        top.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(closeBtn)
        root.addView(top, marginBottom((14 * d).toInt()))

        val scroll = ScrollView(this).apply { isFillViewport = true }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Pomodoro Hero Squircle
        val pomoCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (16 * d).toInt(), pad, (16 * d).toInt())
        }
        val pomoHdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        phaseTv = TextView(this).apply {
            text = "FOCUS SESSION"
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
        }
        dndBtn = Button(this).apply {
            text = "Deep Focus: OFF"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
            setOnClickListener {
                HapticHelper.tap(it)
                sendAction(JSONObject().put("action", "toggle_dnd"))
            }
        }
        pomoHdr.addView(phaseTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pomoHdr.addView(dndBtn)
        pomoCard.addView(pomoHdr)

        countdownTv = TextView(this).apply {
            text = "25:00"
            textSize = 44f
            fontFeatureSettings = "tnum"
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, (8 * d).toInt(), 0, (12 * d).toInt())
        }
        pomoCard.addView(countdownTv)

        val timerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        timerToggleBtn = Button(this).apply {
            text = "Start Timer"
            textSize = 13.5f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener {
                HapticHelper.tap(it)
                sendAction(JSONObject().put("action", "toggle_timer"))
            }
        }
        val resetBtn = Button(this).apply {
            text = "Reset"
            textSize = 13.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                HapticHelper.tap(it)
                sendAction(JSONObject().put("action", "reset_timer"))
            }
        }
        timerRow.addView(timerToggleBtn, LinearLayout.LayoutParams(0, (46 * d).toInt(), 1.5f).apply { marginEnd = (8 * d).toInt() })
        timerRow.addView(resetBtn, LinearLayout.LayoutParams(0, (46 * d).toInt(), 1f))
        pomoCard.addView(timerRow, marginBottom((10 * d).toInt()))

        val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((idx, mins) in listOf(15, 25, 45, 60).withIndex()) {
            val b = Button(this).apply {
                text = "${mins}m"
                textSize = 12f
                setTextColor(Color.parseColor("#CBD5E1"))
                setBackgroundResource(R.drawable.btn_secondary)
                setOnClickListener {
                    HapticHelper.tap(it)
                    sendAction(JSONObject().put("action", "set_minutes").put("minutes", mins))
                }
            }
            presetRow.addView(b, LinearLayout.LayoutParams(0, (38 * d).toInt(), 1f).apply {
                if (idx < 3) marginEnd = (6 * d).toInt()
            })
        }
        pomoCard.addView(presetRow)
        body.addView(pomoCard, marginBottom((12 * d).toInt()))

        // Ambient Master + Saved Mixes Card
        val masterCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (14 * d).toInt(), pad, (14 * d).toInt())
        }
        val ambHdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        masterVolTv = TextView(this).apply {
            text = "Ambient Mixer · 65%"
            textSize = 14.5f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        playAmbientBtn = Button(this).apply {
            text = "Play Sounds"
            textSize = 12f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setPadding((14 * d).toInt(), (5 * d).toInt(), (14 * d).toInt(), (5 * d).toInt())
            setOnClickListener {
                HapticHelper.tap(it)
                sendAction(JSONObject().put("action", "toggle_play"))
            }
        }
        ambHdr.addView(masterVolTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        ambHdr.addView(playAmbientBtn)
        masterCard.addView(ambHdr, marginBottom((8 * d).toInt()))

        masterVolSlider = AppleCapsuleSliderView(this).apply {
            accentColor = Color.parseColor("#34D399")
            onProgressLive = { pct -> masterVolTv.text = "Ambient Mixer · $pct%" }
            onProgressCommit = { pct ->
                sendAction(JSONObject().put("action", "master_volume").put("volume", pct / 100.0))
            }
        }
        masterCard.addView(masterVolSlider, marginBottom((10 * d).toInt()))

        mixesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val mixScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(mixesRow)
        }
        masterCard.addView(mixScroll)
        body.addView(masterCard, marginBottom((12 * d).toInt()))

        // 9 Sound Channels Card
        channelsCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(channelsCol)

        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        NetworkHelper.applySafeInsets(this, root)
        refreshStatus(quiet = false)
    }

    override fun onStart() {
        super.onStart()
        mainHandler.removeCallbacks(pollRunnable)
        mainHandler.postDelayed(pollRunnable, 2_000L)
    }

    override fun onStop() {
        mainHandler.removeCallbacks(pollRunnable)
        super.onStop()
    }

    override fun onDestroy() {
        ioExec.shutdownNow()
        super.onDestroy()
    }

    private fun marginBottom(px: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { bottomMargin = px }

    private fun sendAction(payload: JSONObject) {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.sendFocusAction(cfg, payload) }
                .onSuccess {
                    Thread.sleep(70L)
                    refreshStatus(quiet = true)
                }
                .onFailure { err ->
                    runOnUiThread { Toast.makeText(this, "Focus sync failed: ${err.message}", Toast.LENGTH_SHORT).show() }
                }
        }
    }

    private fun refreshStatus(quiet: Boolean) {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.fetchFocusStatus(this, cfg) }
                .onSuccess { st ->
                    runOnUiThread { applyStatusUi(st, cfg.pcName) }
                }
                .onFailure { err ->
                    if (!quiet) {
                        runOnUiThread { statusSubTv.text = "Offline: ${err.message}" }
                    }
                }
        }
    }

    private fun applyStatusUi(st: RemoteFocusStatus, pcName: String) {
        val prevCount = lastStatus?.channels?.size ?: -1
        lastStatus = st
        statusSubTv.text = "$pcName · Live Sync ✓"

        val mins = st.remainingSecs / 60
        val secs = st.remainingSecs % 60
        countdownTv.text = String.format(Locale.US, "%02d:%02d", mins, secs)
        phaseTv.text = when {
            st.isBreak && st.timerRunning -> "BREAK · RUNNING"
            st.isBreak -> "BREAK · PAUSED"
            st.timerRunning -> "FOCUS · RUNNING"
            else -> "FOCUS · READY"
        }
        phaseTv.setTextColor(Color.parseColor(if (st.isBreak) "#34D399" else "#38BDF8"))
        timerToggleBtn.text = if (st.timerRunning) "Pause" else "Start"

        if (st.deepFocus) {
            dndBtn.text = "Deep Focus: ON"
            dndBtn.setTextColor(Color.parseColor("#A7F3D0"))
            dndBtn.setBackgroundResource(R.drawable.btn_emerald)
        } else {
            dndBtn.text = "Deep Focus: OFF"
            dndBtn.setTextColor(Color.WHITE)
            dndBtn.setBackgroundResource(R.drawable.pill_chip)
        }

        playAmbientBtn.text = if (st.playing) "Pause Sounds" else "Play Sounds"
        masterVolTv.text = "Ambient Mixer · ${st.masterVolumePct}%"
        masterVolSlider.progress = st.masterVolumePct

        val d = resources.displayMetrics.density
        mixesRow.removeAllViews()
        for (mix in st.mixes) {
            val chip = Button(this).apply {
                text = mix.name
                textSize = 11.5f
                setTextColor(Color.parseColor("#E0F2FE"))
                setBackgroundResource(R.drawable.pill_chip)
                setPadding((12 * d).toInt(), (5 * d).toInt(), (12 * d).toInt(), (5 * d).toInt())
                setOnClickListener {
                    HapticHelper.tap(it)
                    sendAction(JSONObject().put("action", "apply_mix").put("name", mix.name))
                }
            }
            mixesRow.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = (8 * d).toInt() })
        }

        // Only rebuild rows cleanly (preserving active drags if channel count matches)
        if (prevCount != st.channels.size || channelsCol.childCount != st.channels.size) {
            channelsCol.removeAllViews()
            val pad = (14 * d).toInt()
            for (ch in st.channels) {
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor(if (ch.active) "#16202C" else "#121214"))
                        cornerRadius = 18 * d
                    }
                    setPadding(pad, (11 * d).toInt(), pad, (11 * d).toInt())
                    tag = ch.id
                }
                val topRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val lblTv = TextView(this).apply {
                    text = ch.label
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                }
                val toggleBtn = Button(this).apply {
                    text = if (ch.active) "ON · ${ch.volumePct}%" else "OFF"
                    textSize = 11.5f
                    setTextColor(Color.parseColor(if (ch.active) "#A7F3D0" else "#94A3B8"))
                    setBackgroundResource(if (ch.active) R.drawable.btn_emerald else R.drawable.pill_chip)
                    setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
                    setOnClickListener {
                        HapticHelper.tap(it)
                        sendAction(JSONObject().put("action", "toggle_sound").put("sound_id", ch.id))
                    }
                }
                topRow.addView(lblTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                topRow.addView(toggleBtn)

                val slider = AppleCapsuleSliderView(this).apply {
                    progress = ch.volumePct
                    accentColor = Color.parseColor(if (ch.active) "#38BDF8" else "#64748B")
                    onProgressLive = { pct ->
                        toggleBtn.text = if (ch.active) "ON · $pct%" else "OFF · $pct%"
                    }
                    onProgressCommit = { pct ->
                        sendAction(
                            JSONObject()
                                .put("action", "set_sound_volume")
                                .put("sound_id", ch.id)
                                .put("volume", pct / 100.0)
                        )
                    }
                }
                card.addView(topRow, marginBottom((4 * d).toInt()))
                card.addView(slider)
                channelsCol.addView(card, marginBottom((8 * d).toInt()))
            }
        } else {
            for (i in st.channels.indices) {
                val ch = st.channels[i]
                val card = channelsCol.getChildAt(i) as? LinearLayout ?: continue
                (card.background as? GradientDrawable)?.setColor(
                    Color.parseColor(if (ch.active) "#16202C" else "#121214")
                )
                val topRow = card.getChildAt(0) as? LinearLayout
                val toggleBtn = topRow?.getChildAt(1) as? Button
                toggleBtn?.apply {
                    text = if (ch.active) "ON · ${ch.volumePct}%" else "OFF"
                    setTextColor(Color.parseColor(if (ch.active) "#A7F3D0" else "#94A3B8"))
                    setBackgroundResource(if (ch.active) R.drawable.btn_emerald else R.drawable.pill_chip)
                }
                val slider = card.getChildAt(1) as? AppleCapsuleSliderView
                slider?.apply {
                    progress = ch.volumePct
                    accentColor = Color.parseColor(if (ch.active) "#38BDF8" else "#64748B")
                }
            }
        }
    }
}
