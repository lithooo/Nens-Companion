package com.mynotch.companion

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class ClipboardHistoryActivity : AppCompatActivity() {
    private val ioExec = Executors.newSingleThreadExecutor()
    private var allItems: List<RemoteClipboardItem> = emptyList()
    private var queryFilter: String = ""

    private lateinit var subTv: TextView
    private lateinit var searchEt: EditText
    private lateinit var listCol: LinearLayout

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

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleTv = TextView(this).apply {
            text = "PC Clipboard"
            textSize = 24f
            setTextColor(Color.parseColor("#F8FAFC"))
            setTypeface(null, Typeface.BOLD)
        }
        subTv = TextView(this).apply {
            text = "${cfg.pcName} · Tap item to copy"
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
        }
        titleCol.addView(titleTv)
        titleCol.addView(subTv)

        val refBtn = Button(this).apply {
            text = "Refresh"
            textSize = 12f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
            setOnClickListener { loadHistory() }
        }
        val closeBtn = Button(this).apply {
            text = "Close"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
            setOnClickListener { finish() }
        }
        top.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(refBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = (6 * d).toInt()
        })
        top.addView(closeBtn)
        root.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (12 * d).toInt()
        })

        // Borderless OLED Search Input
        searchEt = EditText(this).apply {
            hint = "Filter clipboard items..."
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.WHITE)
            textSize = 13.5f
            isSingleLine = true
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#121214"))
                cornerRadius = 16 * d
            }
            setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    queryFilter = s?.toString()?.trim().orEmpty()
                    renderItems()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        root.addView(searchEt, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (12 * d).toInt()
        })

        val scroll = ScrollView(this).apply { isFillViewport = true }
        listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listCol)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        NetworkHelper.applySafeInsets(this, root)
        loadHistory()
    }

    override fun onDestroy() {
        ioExec.shutdownNow()
        super.onDestroy()
    }

    private fun loadHistory() {
        val cfg = Prefs.getPairedPc(this) ?: return
        subTv.text = "${cfg.pcName} · Loading..."
        ioExec.execute {
            runCatching { HybridClient.fetchPcClipboardHistory(this, cfg) }
                .onSuccess { items ->
                    runOnUiThread {
                        allItems = items
                        subTv.text = "${cfg.pcName} · ${items.size} recent item(s)"
                        renderItems()
                    }
                }
                .onFailure { err ->
                    runOnUiThread {
                        subTv.text = "Failed: ${err.message}"
                    }
                }
        }
    }

    private fun renderItems() {
        listCol.removeAllViews()
        val d = resources.displayMetrics.density
        val filtered = if (queryFilter.isEmpty()) {
            allItems
        } else {
            val q = queryFilter.lowercase()
            allItems.filter {
                it.text.lowercase().contains(q) ||
                    it.preview.lowercase().contains(q) ||
                    it.kind.lowercase().contains(q)
            }
        }
        if (filtered.isEmpty()) {
            listCol.addView(TextView(this).apply {
                text = if (allItems.isEmpty()) "PC clipboard history is empty." else "No matching items."
                textSize = 13f
                setTextColor(Color.parseColor("#64748B"))
            })
            return
        }

        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        for (item in filtered) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#121214"))
                    cornerRadius = 18 * d
                }
                setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
                setOnClickListener { view ->
                    val txt = item.text.ifBlank { item.preview }
                    if (txt.isBlank()) {
                        Toast.makeText(this@ClipboardHistoryActivity, "Image-only item", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    HapticHelper.tap(view)
                    val hash = ClipboardSyncHelper.sha256Hex(txt)
                    Prefs.recordPcClipReceived(this@ClipboardHistoryActivity, hash, isImage = false)
                    Prefs.setLastSyncedClipHash(this@ClipboardHistoryActivity, hash)
                    MyNotchReceiverService.activeInstance?.markLocalPcClipInjected()
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Nens PC Clipboard", txt))
                    Toast.makeText(this@ClipboardHistoryActivity, "Copied to phone clipboard ✓", Toast.LENGTH_SHORT).show()
                }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val tagTv = TextView(this).apply {
                val pinStr = if (item.pinned) "★ " else ""
                text = "$pinStr${item.kind.uppercase()}"
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (item.pinned) "#FBBF24" else "#38BDF8"))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1A1A1D"))
                    cornerRadius = 10 * d
                }
                setPadding((8 * d).toInt(), (3 * d).toInt(), (8 * d).toInt(), (3 * d).toInt())
            }
            val timeTv = TextView(this).apply {
                text = if (item.timestampSecs > 0) fmt.format(Date(item.timestampSecs * 1000L)) else ""
                textSize = 11f
                setTextColor(Color.parseColor("#64748B"))
            }
            topRow.addView(tagTv)
            topRow.addView(LinearLayout(this), LinearLayout.LayoutParams(0, 1, 1f))
            topRow.addView(timeTv)

            val bodyTv = TextView(this).apply {
                text = item.text.ifBlank { item.preview }
                textSize = 13.5f
                setTextColor(Color.parseColor("#F8FAFC"))
                maxLines = 4
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, (8 * d).toInt(), 0, 0)
            }
            card.addView(topRow)
            card.addView(bodyTv)
            listCol.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = (8 * d).toInt() })
        }
    }
}
