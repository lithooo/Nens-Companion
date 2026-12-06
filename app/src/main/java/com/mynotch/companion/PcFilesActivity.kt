package com.mynotch.companion

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class PcFilesActivity : AppCompatActivity() {
    private val ioExec = Executors.newSingleThreadExecutor()
    private val thumbExec = Executors.newFixedThreadPool(3)
    private var currentRoot = "downloads"
    private var currentPath = ""
    private var currentEntries: List<PcFileEntry> = emptyList()
    private var lastRoute = "Wi-Fi"
    private var searchQuery = ""
    private var sortMode = "newest" // "newest", "name", "size"
    private var renderGen = 0

    private val thumbCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private lateinit var desktopTabBtn: Button
    private lateinit var downloadsTabBtn: Button
    private lateinit var searchEt: EditText
    private val sortBtns = mutableMapOf<String, Button>()
    private lateinit var pathBannerTv: TextView
    private lateinit var upBtn: Button
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var listContainer: LinearLayout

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
        val rootCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(pad, (16 * d).toInt(), pad, pad)
        }

        // Top Bar
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleTv = TextView(this).apply {
            text = "PC Files"
            textSize = 24f
            setTextColor(Color.parseColor("#F8FAFC"))
            setTypeface(null, Typeface.BOLD)
        }
        val subTv = TextView(this).apply {
            text = "${cfg.pcName} · Desktop & Downloads"
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
        }
        titleCol.addView(titleTv)
        titleCol.addView(subTv)
        val closeBtn = Button(this).apply {
            text = "Close"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
            setOnClickListener { finish() }
        }
        topRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topRow.addView(closeBtn)
        rootCol.addView(topRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (12 * d).toInt()
        })

        // Root Switcher ([Downloads | Desktop])
        val switchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        downloadsTabBtn = Button(this).apply {
            text = "Downloads"
            textSize = 13f
            setOnClickListener { switchRoot("downloads") }
        }
        desktopTabBtn = Button(this).apply {
            text = "Desktop"
            textSize = 13f
            setOnClickListener { switchRoot("desktop") }
        }
        switchRow.addView(downloadsTabBtn, LinearLayout.LayoutParams(0, (42 * d).toInt(), 1f).apply { marginEnd = (8 * d).toInt() })
        switchRow.addView(desktopTabBtn, LinearLayout.LayoutParams(0, (42 * d).toInt(), 1f))
        rootCol.addView(switchRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (10 * d).toInt()
        })

        // Borderless Search + Sort Chips Row
        searchEt = EditText(this).apply {
            hint = "Search files..."
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.WHITE)
            textSize = 13f
            isSingleLine = true
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#121214"))
                cornerRadius = 14 * d
            }
            setPadding((14 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString()?.trim().orEmpty()
                    renderEntries(lastRoute)
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        rootCol.addView(searchEt, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (8 * d).toInt()
        })

        val sortRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val sortOpts = listOf("newest" to "Newest", "name" to "Name", "size" to "Size")
        sortOpts.forEachIndexed { idx, (key, lbl) ->
            val btn = Button(this).apply {
                text = lbl
                textSize = 11.5f
                setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
                setOnClickListener {
                    HapticHelper.tap(it)
                    sortMode = key
                    updateSortStyles()
                    renderEntries(lastRoute)
                }
            }
            sortBtns[key] = btn
            sortRow.addView(btn, LinearLayout.LayoutParams(0, (34 * d).toInt(), 1f).apply {
                if (idx < sortOpts.lastIndex) marginEnd = (6 * d).toInt()
            })
        }
        rootCol.addView(sortRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (10 * d).toInt()
        })

        // Breadcrumb + Up Bar
        val crumbRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.card_bg)
            setPadding((14 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt())
        }
        pathBannerTv = TextView(this).apply {
            text = "/Downloads"
            textSize = 12.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }
        upBtn = Button(this).apply {
            text = "↑ Up"
            textSize = 11.5f
            setTextColor(Color.parseColor("#38BDF8"))
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
            visibility = View.GONE
            setOnClickListener { navigateUp() }
        }
        val refBtn = Button(this).apply {
            text = "Refresh"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.pill_chip)
            setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
            setOnClickListener { loadDirectory() }
        }
        crumbRow.addView(pathBannerTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        crumbRow.addView(upBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = (6 * d).toInt() })
        crumbRow.addView(refBtn)
        rootCol.addView(crumbRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = (10 * d).toInt()
        })

        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(listContainer)
        swipeRefresh = SwipeRefreshLayout(this).apply {
            setProgressBackgroundColorSchemeColor(Color.parseColor("#121214"))
            setColorSchemeColors(Color.parseColor("#38BDF8"), Color.parseColor("#34D399"))
            addView(scroll)
            setOnRefreshListener {
                HapticHelper.tap(this)
                loadDirectory()
            }
        }
        rootCol.addView(swipeRefresh, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(rootCol)
        NetworkHelper.applySafeInsets(this, rootCol)
        updateTabStyles()
        updateSortStyles()
        loadDirectory()
    }

    override fun onDestroy() {
        ioExec.shutdownNow()
        thumbExec.shutdownNow()
        thumbCache.evictAll()
        super.onDestroy()
    }

    private fun switchRoot(root: String) {
        currentRoot = root
        currentPath = ""
        updateTabStyles()
        loadDirectory()
    }

    private fun navigateUp() {
        if (currentPath.isEmpty()) return
        currentPath = currentPath.substringBeforeLast('/', "")
        loadDirectory()
    }

    private fun updateTabStyles() {
        val isDown = currentRoot == "downloads"
        if (isDown) {
            downloadsTabBtn.setTextColor(Color.BLACK)
            downloadsTabBtn.setTypeface(null, Typeface.BOLD)
            downloadsTabBtn.setBackgroundResource(R.drawable.btn_primary)
            desktopTabBtn.setTextColor(Color.WHITE)
            desktopTabBtn.setTypeface(null, Typeface.NORMAL)
            desktopTabBtn.setBackgroundResource(R.drawable.btn_secondary)
        } else {
            desktopTabBtn.setTextColor(Color.BLACK)
            desktopTabBtn.setTypeface(null, Typeface.BOLD)
            desktopTabBtn.setBackgroundResource(R.drawable.btn_primary)
            downloadsTabBtn.setTextColor(Color.WHITE)
            downloadsTabBtn.setTypeface(null, Typeface.NORMAL)
            downloadsTabBtn.setBackgroundResource(R.drawable.btn_secondary)
        }
    }

    private fun updateSortStyles() {
        for ((k, btn) in sortBtns) {
            if (k == sortMode) {
                btn.setTextColor(Color.BLACK)
                btn.setTypeface(null, Typeface.BOLD)
                btn.setBackgroundResource(R.drawable.btn_primary)
            } else {
                btn.setTextColor(Color.parseColor("#CBD5E1"))
                btn.setTypeface(null, Typeface.NORMAL)
                btn.setBackgroundResource(R.drawable.pill_chip)
            }
        }
    }

    private fun loadDirectory() {
        val cfg = Prefs.getPairedPc(this) ?: return
        val rootLabel = if (currentRoot == "desktop") "Desktop" else "Downloads"
        pathBannerTv.text = if (currentPath.isEmpty()) "/$rootLabel" else "/$rootLabel/$currentPath"
        upBtn.visibility = if (currentPath.isEmpty()) View.GONE else View.VISIBLE

        listContainer.removeAllViews()
        listContainer.addView(TextView(this).apply {
            text = "Loading $rootLabel..."
            textSize = 13f
            setTextColor(Color.parseColor("#94A3B8"))
        })

        ioExec.execute {
            runCatching { HybridClient.listPcFiles(this, cfg, currentRoot, currentPath) }
                .onSuccess { (entries, route) ->
                    runOnUiThread {
                        swipeRefresh.isRefreshing = false
                        currentEntries = entries
                        lastRoute = route
                        renderEntries(route)
                    }
                }
                .onFailure { err ->
                    runOnUiThread {
                        swipeRefresh.isRefreshing = false
                        listContainer.removeAllViews()
                        listContainer.addView(TextView(this).apply {
                            text = "Failed: ${err.message}"
                            textSize = 13f
                            setTextColor(Color.parseColor("#F87171"))
                        })
                    }
                }
        }
    }

    private fun renderEntries(route: String) {
        val cfg = Prefs.getPairedPc(this)
        renderGen += 1
        val myGen = renderGen
        listContainer.removeAllViews()
        val d = resources.displayMetrics.density

        val q = searchQuery.lowercase()
        val filtered = currentEntries.filter {
            q.isEmpty() || it.name.lowercase().contains(q) || it.ext.lowercase().contains(q)
        }
        val sorted = when (sortMode) {
            "name" -> filtered.sortedWith(compareBy<PcFileEntry> { !it.isDir }.thenBy { it.name.lowercase() })
            "size" -> filtered.sortedWith(compareBy<PcFileEntry> { !it.isDir }.thenByDescending { it.size })
            else -> filtered.sortedWith(compareBy<PcFileEntry> { !it.isDir }.thenByDescending { it.modifiedSec })
        }

        if (sorted.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = if (currentEntries.isEmpty()) "Folder is empty ($route)" else "No files match \"$searchQuery\""
                textSize = 13f
                setTextColor(Color.parseColor("#64748B"))
            })
            return
        }

        val dateFmt = SimpleDateFormat("MMM d · HH:mm", Locale.getDefault())
        val thumbSizePx = (46 * d).toInt()
        for (item in sorted) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((12 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#121214"))
                    cornerRadius = 18 * d
                }
                setOnClickListener {
                    HapticHelper.tap(it)
                    if (item.isDir) {
                        currentPath = item.relPath
                        loadDirectory()
                    } else {
                        downloadFile(item)
                    }
                }
            }

            // Rounded Squircle Thumbnail Container (Badge fallback + real PC thumbnail overlay)
            val thumbWrap = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (item.isDir) "#172554" else "#1E293B"))
                    cornerRadius = 12 * d
                }
                clipToOutline = true
            }
            val badge = TextView(this).apply {
                text = if (item.isDir) "DIR" else item.ext.uppercase().ifBlank { "FILE" }.take(4)
                textSize = 10.5f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (item.isDir) "#38BDF8" else "#E2E8F0"))
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            val thumbImg = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            val shimmerView = OledShimmerView(this, 12f).apply {
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            thumbWrap.addView(badge)
            thumbWrap.addView(shimmerView)
            thumbWrap.addView(thumbImg)

            if (!item.isDir && cfg != null) {
                val cacheKey = "${currentRoot}:${item.relPath}:${item.modifiedSec}"
                val cached = thumbCache.get(cacheKey)
                if (cached != null) {
                    thumbImg.setImageBitmap(cached)
                    thumbImg.visibility = View.VISIBLE
                    badge.visibility = View.GONE
                    shimmerView.visibility = View.GONE
                } else {
                    shimmerView.visibility = View.VISIBLE
                    thumbImg.tag = cacheKey
                    thumbExec.execute {
                        val bmp = HybridClient.fetchPcFileThumb(this, cfg, currentRoot, item.relPath, 160)
                        if (bmp != null) {
                            thumbCache.put(cacheKey, bmp)
                        }
                        runOnUiThread {
                            if (renderGen == myGen && thumbImg.tag == cacheKey) {
                                shimmerView.visibility = View.GONE
                                if (bmp != null) {
                                    thumbImg.setImageBitmap(bmp)
                                    thumbImg.visibility = View.VISIBLE
                                    badge.visibility = View.GONE
                                }
                            }
                        }
                    }
                }
            }

            val infoCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val nameTv = TextView(this).apply {
                text = item.name
                textSize = 14f
                setTextColor(Color.WHITE)
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val metaStr = if (item.isDir) {
                "Folder · ${if (item.modifiedSec > 0) dateFmt.format(Date(item.modifiedSec * 1000L)) else ""}"
            } else {
                "${NetworkHelper.formatBytes(item.size)} · ${if (item.modifiedSec > 0) dateFmt.format(Date(item.modifiedSec * 1000L)) else ""}"
            }
            val metaTv = TextView(this).apply {
                text = metaStr.trimEnd(' ', '·')
                textSize = 11.5f
                setTextColor(Color.parseColor("#94A3B8"))
                setPadding(0, (3 * d).toInt(), 0, 0)
            }
            infoCol.addView(nameTv)
            infoCol.addView(metaTv)

            val actionHint = TextView(this).apply {
                text = if (item.isDir) "›" else "↓"
                textSize = 16f
                setTextColor(Color.parseColor("#38BDF8"))
                setTypeface(null, Typeface.BOLD)
                setPadding((10 * d).toInt(), 0, (4 * d).toInt(), 0)
            }

            card.addView(thumbWrap, LinearLayout.LayoutParams(thumbSizePx, thumbSizePx).apply {
                marginEnd = (12 * d).toInt()
            })
            card.addView(infoCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(actionHint)

            listContainer.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = (8 * d).toInt()
            })
        }
    }

    private fun downloadFile(item: PcFileEntry) {
        val cfg = Prefs.getPairedPc(this) ?: return
        Toast.makeText(this, "Downloading ${item.name}...", Toast.LENGTH_SHORT).show()
        ioExec.execute {
            runCatching { HybridClient.downloadPcFileToDownloads(this, cfg, currentRoot, item) }
                .onSuccess { (_, route) ->
                    runOnUiThread {
                        Toast.makeText(this, "Saved to Download/Nens via $route ✓", Toast.LENGTH_LONG).show()
                    }
                }
                .onFailure { err ->
                    runOnUiThread {
                        Toast.makeText(this, "Download failed: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
        }
    }
}
