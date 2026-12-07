package com.mynotch.companion

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.text.TextUtils
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeTabController(private val host: MainActivity) {
    private val transferThumbCache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private lateinit var routeBadge: TextView
    private lateinit var homePcBatTv: TextView
    private lateinit var pingBtn: Button
    private lateinit var pcDetailTv: TextView
    private lateinit var ipsDetailTv: TextView
    private lateinit var homeMiniMediaCard: LinearLayout
    private lateinit var homeMiniArtImg: ImageView
    private lateinit var homeMiniTrackTv: TextView
    private lateinit var homeMiniSubTv: TextView
    private lateinit var homeMiniPlayBtn: Button
    private lateinit var homeMiniNextBtn: Button
    private lateinit var camShelfBtn: Button
    private lateinit var docScanBtn: Button
    private lateinit var camAiBtn: Button
    private lateinit var webcamBtn: Button
    private lateinit var focusBtn: Button
    private lateinit var clipHistBtn: Button
    private lateinit var sendBtn: Button
    private lateinit var clipPcBtn: Button
    private lateinit var voiceMemoBtn: Button
    private lateinit var openTrackpadBtn: Button
    private lateinit var pcFilesBtn: Button
    lateinit var historyContainer: LinearLayout
        private set

    fun build(d: Float, pad: Int, btnH: Int): LinearLayout {
        val col = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }

        // Hero Bento Card: Connection + PC Battery
        val statusCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding(pad, (15 * d).toInt(), pad, (15 * d).toInt())
        }
        val statusTop = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        routeBadge = TextView(host).apply {
            text = "● Connect to PC"
            textSize = 14.5f
            setTextColor(Color.parseColor("#FBBF24"))
            setTypeface(null, Typeface.BOLD)
        }
        homePcBatTv = TextView(host).apply {
            text = ""
            textSize = 11.5f
            setTextColor(Color.parseColor("#34D399"))
            setTypeface(null, Typeface.BOLD)
            visibility = View.GONE
            setPadding(0, 0, (8 * d).toInt(), 0)
        }
        pingBtn = Button(host).apply {
            text = "Ping"
            textSize = 11.5f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
            setOnClickListener { host.pingNow() }
        }
        statusTop.addView(routeBadge, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        statusTop.addView(homePcBatTv)
        statusTop.addView(pingBtn)

        pcDetailTv = TextView(host).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, (8 * d).toInt(), 0, (3 * d).toInt())
        }
        ipsDetailTv = TextView(host).apply {
            textSize = 11.5f
            setTextColor(Color.parseColor("#64748B"))
        }
        statusCard.addView(statusTop)
        statusCard.addView(pcDetailTv)
        statusCard.addView(ipsDetailTv)
        col.addView(statusCard, host.marginBottom((10 * d).toInt()))

        // Live Mini Media Bento Card (tap opens Remote)
        homeMiniMediaCard = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
            setOnClickListener {
                HapticHelper.tap(it)
                host.selectTab(1, animate = true)
            }
        }
        val artWrap = FrameLayout(host).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A1A1D"))
                cornerRadius = 12 * d
            }
            clipToOutline = true
        }
        homeMiniArtImg = ImageView(host).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(android.R.drawable.ic_media_play)
            setColorFilter(Color.parseColor("#38BDF8"))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        artWrap.addView(homeMiniArtImg)

        val miniInfo = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        homeMiniTrackTv = TextView(host).apply {
            text = "No Active PC Media"
            textSize = 13.5f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        homeMiniSubTv = TextView(host).apply {
            text = "Tap to open Remote & Per-App Mixer"
            textSize = 11.5f
            setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        miniInfo.addView(homeMiniTrackTv)
        miniInfo.addView(homeMiniSubTv)

        homeMiniPlayBtn = Button(host).apply {
            text = "⏯"
            textSize = 13f
            setTextColor(Color.BLACK)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener {
                HapticHelper.tap(it)
                host.sendRemote("play_pause")
            }
        }
        homeMiniNextBtn = Button(host).apply {
            text = "⏭"
            textSize = 12.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_chip)
            setOnClickListener {
                HapticHelper.tap(it)
                host.sendRemote("next")
            }
        }
        homeMiniMediaCard.addView(artWrap, LinearLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt()).apply { marginEnd = (10 * d).toInt() })
        homeMiniMediaCard.addView(miniInfo, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        homeMiniMediaCard.addView(homeMiniPlayBtn, LinearLayout.LayoutParams((40 * d).toInt(), (36 * d).toInt()).apply { marginEnd = (6 * d).toInt() })
        homeMiniMediaCard.addView(homeMiniNextBtn, LinearLayout.LayoutParams((40 * d).toInt(), (36 * d).toInt()))
        col.addView(homeMiniMediaCard, host.marginBottom((12 * d).toInt()))

        // Bento Row 1: Camera -> Shelf | Scan Doc -> PDF
        val camRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        camShelfBtn = Button(host).apply {
            text = "Camera → Shelf"
            textSize = 13f
            setTextColor(Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_primary)
            setOnClickListener {
                host.startActivity(Intent(host, ContinuityCameraActivity::class.java).putExtra("target_ai", false))
            }
        }
        docScanBtn = Button(host).apply {
            text = "Scan Doc → PDF"
            textSize = 13f
            setTextColor(Color.parseColor("#A7F3D0"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_emerald)
            setOnClickListener {
                host.startActivity(Intent(host, ContinuityCameraActivity::class.java).putExtra("scan_doc", true))
            }
        }
        camRow.addView(camShelfBtn, LinearLayout.LayoutParams(0, btnH, 1f).apply { marginEnd = (10 * d).toInt() })
        camRow.addView(docScanBtn, LinearLayout.LayoutParams(0, btnH, 1f))
        col.addView(camRow, host.marginBottom((10 * d).toInt()))

        // Bento Row 2: Camera -> Ask AI | Wireless Webcam
        val aiCamRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        camAiBtn = Button(host).apply {
            text = "Camera → Ask AI"
            textSize = 13f
            setTextColor(Color.parseColor("#E0F2FE"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                host.startActivity(Intent(host, ContinuityCameraActivity::class.java).putExtra("target_ai", true))
            }
        }
        webcamBtn = Button(host).apply {
            text = "Wireless Webcam"
            textSize = 13f
            setTextColor(Color.parseColor("#38BDF8"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                host.startActivity(Intent(host, WirelessWebcamActivity::class.java))
            }
        }
        aiCamRow.addView(camAiBtn, LinearLayout.LayoutParams(0, btnH, 1f).apply { marginEnd = (10 * d).toInt() })
        aiCamRow.addView(webcamBtn, LinearLayout.LayoutParams(0, btnH, 1f))
        col.addView(aiCamRow, host.marginBottom((10 * d).toInt()))

        // Bento Row 3: PC Focus Mixer | PC Clipboard History
        val toolsRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        focusBtn = Button(host).apply {
            text = "PC Focus Mixer"
            textSize = 13f
            setTextColor(Color.parseColor("#A7F3D0"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                host.startActivity(Intent(host, FocusMixerActivity::class.java))
            }
        }
        clipHistBtn = Button(host).apply {
            text = "PC Clipboard"
            textSize = 13f
            setTextColor(Color.parseColor("#BAE6FD"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                host.startActivity(Intent(host, ClipboardHistoryActivity::class.java))
            }
        }
        toolsRow.addView(focusBtn, LinearLayout.LayoutParams(0, btnH, 1f).apply { marginEnd = (10 * d).toInt() })
        toolsRow.addView(clipHistBtn, LinearLayout.LayoutParams(0, btnH, 1f))
        col.addView(toolsRow, host.marginBottom((10 * d).toInt()))

        // Bento Row 4: Send Files | Push Clipboard
        val fileRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        sendBtn = Button(host).apply {
            text = "Send Files"
            textSize = 13f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { host.launchFilePicker() }
        }
        clipPcBtn = Button(host).apply {
            text = "Push Clipboard"
            textSize = 13f
            setTextColor(Color.parseColor("#E0F2FE"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { host.pushClipboardNow() }
        }
        fileRow.addView(sendBtn, LinearLayout.LayoutParams(0, btnH, 1f).apply { marginEnd = (10 * d).toInt() })
        fileRow.addView(clipPcBtn, LinearLayout.LayoutParams(0, btnH, 1f))
        col.addView(fileRow, host.marginBottom((10 * d).toInt()))

        // Bento Row 5: Voice Memo (Audio only) | Live Screen & Pad
        val studioRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        voiceMemoBtn = Button(host).apply {
            text = "Voice Memo"
            textSize = 13f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener { host.startActivity(Intent(host, VoiceMemoActivity::class.java)) }
        }
        openTrackpadBtn = Button(host).apply {
            text = "Live Screen & Pad"
            textSize = 13f
            setTextColor(Color.parseColor("#E0F2FE"))
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                host.startActivity(Intent(host, TrackpadActivity::class.java))
            }
        }
        studioRow.addView(voiceMemoBtn, LinearLayout.LayoutParams(0, btnH, 1f).apply { marginEnd = (10 * d).toInt() })
        studioRow.addView(openTrackpadBtn, LinearLayout.LayoutParams(0, btnH, 1f))
        col.addView(studioRow, host.marginBottom((10 * d).toInt()))

        pcFilesBtn = Button(host).apply {
            text = "Browse PC Files (Thumbnails & Search)"
            textSize = 13f
            setTextColor(Color.parseColor("#E0F2FE"))
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.btn_secondary)
            setOnClickListener {
                host.startActivity(Intent(host, PcFilesActivity::class.java))
            }
        }
        col.addView(pcFilesBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, btnH).apply {
            bottomMargin = (16 * d).toInt()
        })

        val histTitle = TextView(host).apply {
            text = "Recent Transfers"
            textSize = 15.5f
            setTextColor(Color.parseColor("#F8FAFC"))
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        col.addView(histTitle)

        historyContainer = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        col.addView(historyContainer)
        return col
    }

    fun refresh(cfg: PairedPcConfig?, ips: LocalIps) {
        val usbTag = if (NetworkHelper.isUsbPlugged(host)) " · USB ⚡" else ""
        val pBat = NetworkHelper.batteryPercent(host)
        val phoneBatTag = if (pBat != null) " · Bat ${pBat}%" else ""
        ipsDetailTv.text = "${NetworkHelper.deviceName(host)}$phoneBatTag · Wi-Fi: ${ips.lanIp.ifBlank { "—" }} · TS: ${ips.tailscaleIp.ifBlank { "Off" }}$usbTag"

        if (cfg == null) {
            routeBadge.text = "● Ready to Pair"
            routeBadge.setTextColor(Color.parseColor("#FBBF24"))
            pcDetailTv.text = "Tap 'Scan QR' above and point at Nens Settings → Phone Drop."
            setActionsEnabled(false)
        } else {
            val st = Prefs.getLastRouteStatus(host)
            routeBadge.text = "● ${cfg.pcName} · $st"
            routeBadge.setTextColor(
                when {
                    st.contains("Wi-Fi") -> Color.parseColor("#34D399")
                    st.contains("Cloudflare") -> Color.parseColor("#A78BFA")
                    st.contains("Tailscale") -> Color.parseColor("#38BDF8")
                    else -> Color.parseColor("#F87171")
                }
            )
            val cfTag = if (cfg.pcTunnelUrl.isNotBlank()) " · 443 ✓" else ""
            pcDetailTv.text = "LAN: ${cfg.pcLanIp.ifBlank { "—" }}:${cfg.pcPort} · TS: ${cfg.pcTailscaleIp.ifBlank { "—" }}$cfTag"
            setActionsEnabled(true)
        }
        renderRecentTransfers()
    }

    private fun setActionsEnabled(enabled: Boolean) {
        sendBtn.isEnabled = enabled
        camShelfBtn.isEnabled = enabled
        docScanBtn.isEnabled = enabled
        camAiBtn.isEnabled = enabled
        webcamBtn.isEnabled = enabled
        focusBtn.isEnabled = enabled
        clipHistBtn.isEnabled = enabled
        voiceMemoBtn.isEnabled = enabled
        openTrackpadBtn.isEnabled = enabled
        pcFilesBtn.isEnabled = enabled
        clipPcBtn.isEnabled = enabled
        pingBtn.isEnabled = enabled
    }

    fun updatePcBattery(st: RemotePcStatus) {
        if (!::homePcBatTv.isInitialized) return
        if (st.hasBattery) {
            val chgStr = if (st.batteryCharging) "⚡" else ""
            homePcBatTv.text = "PC ${st.batteryPct}%$chgStr"
            homePcBatTv.setTextColor(
                Color.parseColor(
                    if (!st.batteryCharging && st.batteryPct < 20) "#F87171" else "#34D399"
                )
            )
            homePcBatTv.visibility = View.VISIBLE
        } else {
            homePcBatTv.visibility = View.GONE
        }
    }

    fun updateMiniMedia(hasTrack: Boolean, title: String, sub: String, playing: Boolean) {
        if (!::homeMiniTrackTv.isInitialized) return
        homeMiniTrackTv.text = title
        homeMiniSubTv.text = sub
        homeMiniPlayBtn.text = if (!hasTrack) "⏯" else if (playing) "⏸" else "▶"
    }

    fun updateMiniArt(bmp: Bitmap?) {
        if (!::homeMiniArtImg.isInitialized) return
        if (bmp != null) {
            homeMiniArtImg.clearColorFilter()
            homeMiniArtImg.setImageBitmap(bmp)
        } else {
            homeMiniArtImg.setColorFilter(Color.parseColor("#38BDF8"))
            homeMiniArtImg.setImageResource(android.R.drawable.ic_media_play)
        }
    }

    fun renderRecentTransfers() {
        historyContainer.removeAllViews()
        val items = Prefs.getHistory(host)
        val d = host.resources.displayMetrics.density
        if (items.isEmpty()) {
            historyContainer.addView(
                TextView(host).apply {
                    text = "No transfers yet."
                    textSize = 12.5f
                    setTextColor(Color.parseColor("#64748B"))
                }
            )
            return
        }
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val thumbPx = (44 * d).toInt()
        for (rec in items) {
            val card = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.card_bg)
                setPadding((12 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
                setOnClickListener {
                    if (!rec.uriString.isNullOrBlank()) {
                        runCatching {
                            val vi = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse(rec.uriString), rec.mimeType ?: "*/*")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            host.startActivity(Intent.createChooser(vi, "Open ${rec.fileName}"))
                        }
                    }
                }
            }

            val thumbFrame = FrameLayout(host).apply {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1A1A1D"))
                    cornerRadius = 12 * d
                }
                clipToOutline = true
            }
            val dirBadge = TextView(host).apply {
                text = if (rec.direction.startsWith("PC")) "↓" else "↑"
                textSize = 15f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (rec.direction.startsWith("PC")) "#34D399" else "#38BDF8"))
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            val thumbIv = ImageView(host).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            thumbFrame.addView(dirBadge)
            thumbFrame.addView(thumbIv)

            if (!rec.uriString.isNullOrBlank()) {
                val uStr = rec.uriString
                val cached = transferThumbCache.get(uStr)
                if (cached != null) {
                    thumbIv.setImageBitmap(cached)
                    thumbIv.visibility = View.VISIBLE
                    dirBadge.visibility = View.GONE
                } else {
                    thumbIv.tag = uStr
                    host.mediaExec.execute {
                        val bmp = loadLocalTransferThumbnail(Uri.parse(uStr))
                        if (bmp != null) {
                            transferThumbCache.put(uStr, bmp)
                            host.runOnUiThread {
                                if (thumbIv.tag == uStr) {
                                    thumbIv.setImageBitmap(bmp)
                                    thumbIv.visibility = View.VISIBLE
                                    dirBadge.visibility = View.GONE
                                }
                            }
                        }
                    }
                }
            }

            val textCol = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
            val top = TextView(host).apply {
                text = rec.fileName
                textSize = 14f
                setTextColor(Color.WHITE)
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val meta = TextView(host).apply {
                text = "${rec.direction} · ${NetworkHelper.formatBytes(rec.bytes)} · ${rec.route} · ${fmt.format(Date(rec.timestampMs))}"
                textSize = 11.5f
                setTextColor(Color.parseColor("#94A3B8"))
                setPadding(0, (3 * d).toInt(), 0, 0)
            }
            textCol.addView(top)
            textCol.addView(meta)

            card.addView(thumbFrame, LinearLayout.LayoutParams(thumbPx, thumbPx).apply { marginEnd = (12 * d).toInt() })
            card.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            historyContainer.addView(card, host.marginBottom((8 * d).toInt()))
        }
    }

    private fun loadLocalTransferThumbnail(uri: Uri): Bitmap? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                host.contentResolver.loadThumbnail(uri, Size(128, 128), null)
            } else {
                host.contentResolver.openInputStream(uri)?.use { inp ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                    BitmapFactory.decodeStream(inp, null, opts)
                }
            }
        }.getOrNull()
    }

    fun evictCache() {
        transferThumbCache.evictAll()
    }
}
