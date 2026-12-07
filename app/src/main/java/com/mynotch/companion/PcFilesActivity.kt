package com.mynotch.companion

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.components.NensShimmerBox
import com.mynotch.companion.ui.theme.NensColors
import androidx.compose.ui.res.stringResource
import com.mynotch.companion.R
import com.mynotch.companion.ui.theme.NensTheme
import com.mynotch.companion.ui.theme.TabularStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

private data class PcFilesUiState(
    val pcName: String = "",
    val root: String = "downloads",
    val currentPath: String = "",
    val searchQuery: String = "",
    val sortMode: String = "newest",
    val routeLabel: String = "",
    val isRefreshing: Boolean = false,
    val statusLine: String = "Loading...",
    val rawEntries: List<PcFileEntry> = emptyList(),
)

class PcFilesActivity : AppCompatActivity() {

    private val ioExec = Executors.newSingleThreadExecutor()
    private val thumbExec = Executors.newFixedThreadPool(3)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateFlow = MutableStateFlow(PcFilesUiState())

    private val thumbCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
        )
        super.onCreate(savedInstanceState)

        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            Toast.makeText(this, "Pair your PC first", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        stateFlow.update { it.copy(pcName = cfg.pcName) }

        setContent {
            val st by stateFlow.collectAsState()
            NensTheme {
                PcFilesComposeScreen(
                    state = st,
                    onBack = { finish() },
                    onSwitchRoot = { root ->
                        if (stateFlow.value.root != root) {
                            stateFlow.update { it.copy(root = root, currentPath = "") }
                            loadDirectory()
                        }
                    },
                    onGoUp = {
                        val cur = stateFlow.value.currentPath
                        if (cur.isNotEmpty()) {
                            val parent = if (cur.contains('/')) cur.substringBeforeLast('/') else ""
                            stateFlow.update { it.copy(currentPath = parent) }
                            loadDirectory()
                        }
                    },
                    onRefresh = ::loadDirectory,
                    onSearchChange = { q -> stateFlow.update { it.copy(searchQuery = q) } },
                    onSortChange = { s -> stateFlow.update { it.copy(sortMode = s) } },
                    onEntryClick = ::handleEntryClick,
                    loadThumb = ::loadFileThumbSuspend,
                )
            }
        }

        loadDirectory()
    }

    override fun onDestroy() {
        thumbCache.evictAll()
        thumbExec.shutdownNow()
        ioExec.shutdownNow()
        super.onDestroy()
    }

    private fun loadDirectory() {
        val cfg = Prefs.getPairedPc(this) ?: return
        val root = stateFlow.value.root
        val relPath = stateFlow.value.currentPath
        stateFlow.update { it.copy(isRefreshing = true, statusLine = "Loading ${root.replaceFirstChar { c -> c.uppercase() }}...") }
        ioExec.execute {
            runCatching {
                HybridClient.listPcFiles(this, cfg, root, relPath)
            }.onSuccess { (entries, route) ->
                mainHandler.post {
                    stateFlow.update {
                        it.copy(
                            isRefreshing = false,
                            routeLabel = route,
                            rawEntries = entries,
                            statusLine = "${entries.size} item(s) · via $route",
                        )
                    }
                }
            }.onFailure { err ->
                mainHandler.post {
                    stateFlow.update {
                        it.copy(isRefreshing = false, statusLine = "Error: ${err.message}")
                    }
                }
            }
        }
    }

    private fun handleEntryClick(entry: PcFileEntry) {
        if (entry.isDir) {
            stateFlow.update { it.copy(currentPath = entry.relPath) }
            loadDirectory()
            return
        }
        val cfg = Prefs.getPairedPc(this) ?: return
        val root = stateFlow.value.root
        Toast.makeText(this, "Downloading ${entry.name}...", Toast.LENGTH_SHORT).show()
        ioExec.execute {
            runCatching {
                HybridClient.downloadPcFileToDownloads(this, cfg, root, entry) { _, _ -> }
            }.onSuccess { (_, route) ->
                mainHandler.post {
                    Toast.makeText(this, "Saved to Download/Nens via $route ✓", Toast.LENGTH_LONG).show()
                }
            }.onFailure { err ->
                mainHandler.post {
                    Toast.makeText(this, "Download failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private suspend fun loadFileThumbSuspend(root: String, entry: PcFileEntry): Bitmap? {
        if (entry.isDir) return null
        val key = "$root:${entry.relPath}:${entry.modifiedSec}"
        thumbCache.get(key)?.let { return it }
        val cfg = Prefs.getPairedPc(this) ?: return null
        return withContext(Dispatchers.IO) {
            val bmp = runCatching {
                HybridClient.fetchPcFileThumb(this@PcFilesActivity, cfg, root, entry.relPath, 160)
            }.getOrNull()
            if (bmp != null) thumbCache.put(key, bmp)
            bmp
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PcFilesComposeScreen(
    state: PcFilesUiState,
    onBack: () -> Unit,
    onSwitchRoot: (String) -> Unit,
    onGoUp: () -> Unit,
    onRefresh: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (String) -> Unit,
    onEntryClick: (PcFileEntry) -> Unit,
    loadThumb: suspend (String, PcFileEntry) -> Bitmap?,
) {
    val visibleEntries = remember(state.rawEntries, state.searchQuery, state.sortMode) {
        val q = state.searchQuery.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            state.rawEntries
        } else {
            state.rawEntries.filter {
                it.name.lowercase().contains(q) || it.ext.lowercase().contains(q)
            }
        }
        when (state.sortMode) {
            "name" -> filtered.sortedWith(compareBy<PcFileEntry> { !it.isDir }.thenBy { it.name.lowercase() })
            "size" -> filtered.sortedWith(compareBy<PcFileEntry> { !it.isDir }.thenByDescending { it.size })
            else -> filtered.sortedWith(compareBy<PcFileEntry> { !it.isDir }.thenByDescending { it.modifiedSec })
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NensColors.CardSurfaceHi,
                    border = BorderStroke(0.75.dp, NensColors.HairlineRim),
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = NensColors.TextPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "${state.pcName} · ${stringResource(R.string.activity_pc_files)}",
                        color = NensColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = state.statusLine,
                        style = TabularStyle,
                        color = NensColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (state.currentPath.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = NensColors.CardSurfaceHi,
                        border = BorderStroke(0.75.dp, NensColors.HairlineRim),
                    ) {
                        IconButton(onClick = onGoUp, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = "Up",
                                tint = NensColors.AccentCyan,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NensColors.CardSurfaceHi,
                    border = BorderStroke(0.75.dp, NensColors.HairlineRim),
                ) {
                    IconButton(onClick = onRefresh, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                            tint = NensColors.AccentCyan,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            NensPillChip(
                label = "Downloads",
                selected = state.root == "downloads",
                onClick = { onSwitchRoot("downloads") },
            )
            NensPillChip(
                label = "Desktop",
                selected = state.root == "desktop",
                onClick = { onSwitchRoot("desktop") },
            )
            val rootLabel = if (state.root == "desktop") "Desktop" else "Downloads"
            val crumb = if (state.currentPath.isBlank()) "/$rootLabel" else "/$rootLabel/${state.currentPath}"
            Text(
                text = crumb,
                color = NensColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(10.dp))
        // Borderless search bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = NensColors.CardSurface,
            border = BorderStroke(0.75.dp, NensColors.HairlineRim),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = NensColors.TextMuted,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = "Search files by name or extension...",
                            color = NensColors.TextMuted,
                            fontSize = 13.sp,
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = TextStyle(color = NensColors.TextPrimary, fontSize = 13.sp),
                        cursorBrush = SolidColor(NensColors.AccentCyan),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NensPillChip(
                label = "Newest",
                selected = state.sortMode == "newest",
                onClick = { onSortChange("newest") },
            )
            NensPillChip(
                label = "Name",
                selected = state.sortMode == "name",
                onClick = { onSortChange("name") },
            )
            NensPillChip(
                label = "Size",
                selected = state.sortMode == "size",
                onClick = { onSortChange("size") },
            )
        }

        Spacer(Modifier.height(10.dp))
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f),
        ) {
            if (visibleEntries.isEmpty() && !state.isRefreshing) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (state.searchQuery.isNotBlank()) "No matching files." else "Folder is empty.",
                        color = NensColors.TextSecondary,
                        fontSize = 14.sp,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 18.dp),
                ) {
                    items(
                        items = visibleEntries,
                        key = { "${state.root}:${it.relPath}" },
                    ) { entry ->
                        PcFileRowCard(
                            root = state.root,
                            entry = entry,
                            loadThumb = loadThumb,
                            onClick = { onEntryClick(entry) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PcFileRowCard(
    root: String,
    entry: PcFileEntry,
    loadThumb: suspend (String, PcFileEntry) -> Bitmap?,
    onClick: () -> Unit,
) {
    var thumb by remember(root, entry.relPath, entry.modifiedSec) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(root, entry.relPath, entry.modifiedSec) { mutableStateOf(!entry.isDir) }

    LaunchedEffect(root, entry.relPath, entry.modifiedSec) {
        if (!entry.isDir) {
            thumb = loadThumb(root, entry)
        }
        loading = false
    }

    val dateStr = remember(entry.modifiedSec) {
        if (entry.modifiedSec > 0L) {
            SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date(entry.modifiedSec * 1000L))
        } else {
            ""
        }
    }

    NensCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(12.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (entry.isDir) NensColors.AccentCyan.copy(alpha = 0.14f) else NensColors.CardSurfaceHi),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    thumb != null -> Image(
                        bitmap = thumb!!.asImageBitmap(),
                        contentDescription = entry.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    loading -> NensShimmerBox(modifier = Modifier.fillMaxSize(), cornerRadius = 12.dp)
                    else -> Text(
                        text = if (entry.isDir) "DIR" else entry.ext.uppercase().ifBlank { "FILE" }.take(4),
                        color = if (entry.isDir) NensColors.AccentCyan else NensColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    color = NensColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val meta = if (entry.isDir) {
                    if (dateStr.isNotEmpty()) "Folder · $dateStr" else "Folder"
                } else {
                    val sz = NetworkHelper.formatBytes(entry.size)
                    if (dateStr.isNotEmpty()) "$sz · $dateStr" else sz
                }
                Text(
                    text = meta,
                    style = TabularStyle,
                    color = NensColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
