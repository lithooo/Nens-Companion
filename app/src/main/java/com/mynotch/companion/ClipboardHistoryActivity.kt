package com.mynotch.companion

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.NensTheme
import com.mynotch.companion.ui.theme.TabularStyle
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

private data class ClipboardUiState(
    val pcName: String = "",
    val statusLine: String = "Fetching PC clipboard history...",
    val isRefreshing: Boolean = false,
    val query: String = "",
    val latest: RemoteClipboardLatest? = null,
    val latestImageBytes: ByteArray? = null,
    val latestImageBitmap: Bitmap? = null,
    val items: List<RemoteClipboardItem> = emptyList(),
    val pinnedSnippets: List<PinnedSnippet> = emptyList(),
)

class ClipboardHistoryActivity : AppCompatActivity() {

    private val ioExec = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateFlow = MutableStateFlow(ClipboardUiState())

    private val clipboardPushReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            loadHistory()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
        )
        super.onCreate(savedInstanceState)
        registerNensActivityTransitions()

        val cfg = Prefs.getPairedPc(this)
        if (cfg == null) {
            Toast.makeText(this, "Pair your PC first", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        stateFlow.update { it.copy(pcName = cfg.pcName, pinnedSnippets = Prefs.getPinnedSnippets(this)) }

        setContent {
            val st by stateFlow.collectAsState()
            NensTheme {
                ClipboardHistoryComposeScreen(
                    state = st,
                    onBack = { finish() },
                    onRefresh = ::loadHistory,
                    onQueryChange = { q -> stateFlow.update { it.copy(query = q) } },
                    onCopyItem = ::copyItemToPhoneClipboard,
                    onCopyText = ::copyTextToPhoneClipboard,
                    onCopyLatestImage = ::copyLatestImageToClipboard,
                    onSaveLatestImage = ::saveLatestImageToDownloads,
                    onUndoPcClipboard = ::undoPcClipboard,
                    onAddSnippet = ::addAndPinSnippet,
                    onPushSnippetToPc = ::pushPinnedSnippetToPc,
                    onRemoveSnippet = ::removePinnedSnippet,
                )
            }
        }

        loadHistory()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(MyNotchReceiverService.ACTION_CLIPBOARD_UPDATED)
        ContextCompat.registerReceiver(this, clipboardPushReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStop() {
        runCatching { unregisterReceiver(clipboardPushReceiver) }
        super.onStop()
    }

    override fun finish() {
        super.finish()
        applyNensCloseTransition()
    }

    override fun onDestroy() {
        ioExec.shutdownNow()
        super.onDestroy()
    }

    private fun loadHistory() {
        val cfg = Prefs.getPairedPc(this) ?: return
        stateFlow.update { it.copy(isRefreshing = true) }
        ioExec.execute {
            runCatching {
                val items = HybridClient.fetchPcClipboardHistory(this, cfg)
                val latest = runCatching { HybridClient.fetchLatestClipboard(this, cfg) }.getOrNull()
                val imgBytes = if (latest?.hasImage == true) {
                    runCatching { HybridClient.fetchLatestClipboardImage(this, cfg, latest.id) }.getOrNull()
                } else null
                val imgBmp = imgBytes?.let { b ->
                    runCatching { BitmapFactory.decodeByteArray(b, 0, b.size) }.getOrNull()
                }
                Triple(items, latest, imgBytes to imgBmp)
            }.onSuccess { (items, latest, imgPair) ->
                val merged = Prefs.mergeRemotePinnedSnippets(this, items)
                mainHandler.post {
                    stateFlow.update {
                        it.copy(
                            isRefreshing = false,
                            items = items,
                            latest = latest,
                            latestImageBytes = imgPair.first,
                            latestImageBitmap = imgPair.second,
                            pinnedSnippets = merged,
                            statusLine = "${cfg.pcName} · ${items.size} recent item(s)",
                        )
                    }
                }
            }.onFailure { err ->
                mainHandler.post {
                    stateFlow.update {
                        it.copy(
                            isRefreshing = false,
                            statusLine = "Offline or unreachable: ${err.message}",
                        )
                    }
                }
            }
        }
    }

    private fun copyItemToPhoneClipboard(item: RemoteClipboardItem) {
        val txt = item.text.ifBlank { item.preview }
        if (txt.isBlank()) {
            Toast.makeText(this, "Image-only item", Toast.LENGTH_SHORT).show()
            return
        }
        copyTextToPhoneClipboard(txt)
    }

    private fun copyTextToPhoneClipboard(txt: String) {
        val hash = ClipboardSyncHelper.sha256Hex(txt)
        Prefs.recordPcClipReceived(this, hash, isImage = false)
        Prefs.setLastSyncedClipHash(this, hash)
        MyNotchReceiverService.activeInstance?.markLocalPcClipInjected()
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Nens PC Clipboard", txt))
        Toast.makeText(this, "Copied to phone clipboard ✓", Toast.LENGTH_SHORT).show()
    }

    private fun copyLatestImageToClipboard() {
        val bytes = stateFlow.value.latestImageBytes ?: return
        val clipDir = File(cacheDir, "clipboard_images").apply { mkdirs() }
        val file = File(clipDir, "pc_latest_${System.currentTimeMillis()}.png")
        file.writeBytes(bytes)
        val fpUri = runCatching {
            FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        }.getOrNull() ?: return
        val hash = ClipboardSyncHelper.sha256Bytes(bytes)
        Prefs.recordPcClipReceived(this, hash, isImage = true)
        Prefs.setLastSyncedClipHash(this, hash)
        MyNotchReceiverService.activeInstance?.markLocalPcClipInjected()
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData(ClipDescription("Nens PC Screenshot", arrayOf("image/png")), ClipData.Item(fpUri)))
        Toast.makeText(this, "Screenshot copied to clipboard ✓", Toast.LENGTH_SHORT).show()
    }

    private fun saveLatestImageToDownloads() {
        val bytes = stateFlow.value.latestImageBytes ?: return
        val id = stateFlow.value.latest?.id?.takeIf { it > 0L } ?: (System.currentTimeMillis() / 1000L)
        ioExec.execute {
            runCatching {
                MediaStoreSaver.saveStreamToDownloadsMyNotch(
                    this,
                    "pc_clipboard_$id.png",
                    bytes.size.toLong(),
                ) { out ->
                    out.write(bytes)
                    bytes.size.toLong()
                }
            }.onSuccess {
                mainHandler.post {
                    Toast.makeText(this, "Saved to Download/Nens ✓", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { err ->
                mainHandler.post {
                    Toast.makeText(this, "Save failed: ${err.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun undoPcClipboard() {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.sendClipboardUndo(this, cfg) }
                .onSuccess { route ->
                    mainHandler.post {
                        Toast.makeText(this, "Undid PC clipboard ($route) ✓", Toast.LENGTH_SHORT).show()
                        loadHistory()
                    }
                }
                .onFailure { err ->
                    mainHandler.post {
                        Toast.makeText(this, "Undo failed: ${err.message}", Toast.LENGTH_SHORT).show()
                    }
                }
        }
    }

    private fun addAndPinSnippet(txt: String) {
        val updated = Prefs.addPinnedSnippet(this, txt, "Phone")
        stateFlow.update { it.copy(pinnedSnippets = updated) }
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.sendClipboardTextToPc(this, cfg, txt, pin = true) }
        }
    }

    private fun pushPinnedSnippetToPc(snippet: PinnedSnippet) {
        val cfg = Prefs.getPairedPc(this) ?: return
        ioExec.execute {
            runCatching { HybridClient.sendClipboardTextToPc(this, cfg, snippet.text, pin = true) }
                .onSuccess { route ->
                    mainHandler.post { Toast.makeText(this, "Pinned on ${cfg.pcName} ($route) ✓", Toast.LENGTH_SHORT).show() }
                }
                .onFailure { err ->
                    mainHandler.post { Toast.makeText(this, "Push failed: ${err.message}", Toast.LENGTH_SHORT).show() }
                }
        }
    }

    private fun removePinnedSnippet(snippet: PinnedSnippet) {
        val updated = Prefs.removePinnedSnippet(this, snippet.id)
        stateFlow.update { it.copy(pinnedSnippets = updated) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClipboardHistoryComposeScreen(
    state: ClipboardUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onQueryChange: (String) -> Unit,
    onCopyItem: (RemoteClipboardItem) -> Unit,
    onCopyText: (String) -> Unit,
    onCopyLatestImage: () -> Unit,
    onSaveLatestImage: () -> Unit,
    onUndoPcClipboard: () -> Unit,
    onAddSnippet: (String) -> Unit,
    onPushSnippetToPc: (PinnedSnippet) -> Unit,
    onRemoveSnippet: (PinnedSnippet) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    val filtered = remember(state.items, state.query) {
        val q = state.query.trim().lowercase()
        if (q.isEmpty()) {
            state.items
        } else {
            state.items.filter {
                it.text.lowercase().contains(q) ||
                    it.preview.lowercase().contains(q) ||
                    it.kind.lowercase().contains(q)
            }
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
                        text = stringResource(R.string.activity_clipboard_history),
                        color = NensColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NensColors.CardSurfaceHi,
                    border = BorderStroke(0.75.dp, NensColors.HairlineRim),
                ) {
                    IconButton(onClick = { showAddDialog = true }, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Pin Snippet",
                            tint = NensColors.AccentAmber,
                            modifier = Modifier.size(20.dp),
                        )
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

        Spacer(Modifier.height(12.dp))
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
                    if (state.query.isEmpty()) {
                        Text(
                            text = "Filter recent PC clipboard items...",
                            color = NensColors.TextMuted,
                            fontSize = 13.sp,
                        )
                    }
                    BasicTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = NensColors.TextPrimary, fontSize = 13.sp),
                        cursorBrush = SolidColor(NensColors.AccentCyan),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f),
        ) {
            if (filtered.isEmpty() && !state.isRefreshing) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (state.query.isNotBlank()) "No matching clipboard entries." else "No PC clipboard history yet.",
                        color = NensColors.TextSecondary,
                        fontSize = 14.sp,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                ) {
                    val latest = state.latest
                    if (latest != null && state.query.isBlank() && (latest.hasImage || latest.text.isNotBlank() || latest.preview.isNotBlank())) {
                        item(key = "latest_pc_clipboard_hero") {
                            NensCard(
                                containerColor = NensColors.CardSurfaceHi,
                                cornerRadius = 22.dp,
                                borderColor = NensColors.AccentCyan.copy(alpha = 0.28f),
                                contentPadding = PaddingValues(14.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (latest.hasImage) "LATEST SCREENSHOT ON PC" else "LATEST ON PC",
                                        color = NensColors.AccentCyan,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (latest.hasImage && latest.imageWidth > 0 && latest.imageHeight > 0) {
                                        Text(
                                            text = "${latest.imageWidth}×${latest.imageHeight}",
                                            style = TabularStyle,
                                            color = NensColors.TextMuted,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                if (latest.hasImage && state.latestImageBitmap != null) {
                                    Image(
                                        bitmap = state.latestImageBitmap.asImageBitmap(),
                                        contentDescription = "Latest PC Clipboard Image",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(180.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(NensColors.OledBlack),
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        NensPillChip(
                                            label = "Copy Image",
                                            selected = true,
                                            accent = NensColors.AccentCyan,
                                            onClick = onCopyLatestImage,
                                        )
                                        NensPillChip(
                                            label = "Save",
                                            selected = false,
                                            accent = NensColors.AccentEmerald,
                                            onClick = onSaveLatestImage,
                                        )
                                        if (latest.canUndo) {
                                            NensPillChip(
                                                label = "Undo PC",
                                                selected = false,
                                                accent = NensColors.AccentAmber,
                                                onClick = onUndoPcClipboard,
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = latest.text.ifBlank { latest.preview },
                                        color = NensColors.TextPrimary,
                                        fontSize = 13.5.sp,
                                        lineHeight = 19.sp,
                                        maxLines = 5,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        NensPillChip(
                                            label = "Copy",
                                            selected = true,
                                            accent = NensColors.AccentCyan,
                                            onClick = { onCopyText(latest.text.ifBlank { latest.preview }) },
                                        )
                                        if (latest.canUndo) {
                                            NensPillChip(
                                                label = "Undo PC",
                                                selected = false,
                                                accent = NensColors.AccentAmber,
                                                onClick = onUndoPcClipboard,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (state.pinnedSnippets.isNotEmpty() && state.query.isBlank()) {
                        item(key = "snippets_hdr") {
                            Text(
                                text = "Pinned Snippets Vault",
                                color = NensColors.AccentAmber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        items(state.pinnedSnippets, key = { "sn_${it.id}" }) { snip ->
                            NensCard(
                                cornerRadius = 18.dp,
                                borderColor = NensColors.AccentAmber.copy(alpha = 0.25f),
                                contentPadding = PaddingValues(12.dp),
                                onClick = { onCopyText(snip.text) },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Rounded.Star, contentDescription = null, tint = NensColors.AccentAmber, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = snip.text,
                                        color = NensColors.TextPrimary,
                                        fontSize = 13.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = { onCopyText(snip.text) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = NensColors.AccentCyan, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { onPushSnippetToPc(snip) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Rounded.Send, contentDescription = "Push to PC", tint = NensColors.AccentEmerald, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { onRemoveSnippet(snip) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = NensColors.TextMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                    items(filtered, key = { it.id }) { item ->
                        val timeStr = remember(item.timestampSecs) {
                            if (item.timestampSecs > 0L) {
                                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(item.timestampSecs * 1000L))
                            } else {
                                ""
                            }
                        }
                        val accent = if (item.pinned) NensColors.AccentAmber else NensColors.AccentCyan
                        NensCard(
                            cornerRadius = 18.dp,
                            contentPadding = PaddingValues(14.dp),
                            onClick = { onCopyItem(item) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (item.pinned) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = "Pinned",
                                            tint = NensColors.AccentAmber,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = item.kind.uppercase(),
                                        color = accent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Text(
                                    text = timeStr,
                                    style = TabularStyle,
                                    color = NensColors.TextMuted,
                                    fontSize = 11.sp,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = item.text.ifBlank { item.preview },
                                color = NensColors.TextPrimary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var snippetDraft by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { showAddDialog = false }) {
            NensCard(cornerRadius = 24.dp, containerColor = NensColors.CardElevated, contentPadding = PaddingValues(18.dp)) {
                Text("Pin Snippet to Vault", color = NensColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = snippetDraft,
                    onValueChange = { snippetDraft = it },
                    placeholder = { Text("Enter text, command, or link...", color = NensColors.TextMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NensColors.AccentAmber,
                        unfocusedBorderColor = NensColors.HairlineStrong,
                        focusedTextColor = NensColors.TextPrimary,
                        unfocusedTextColor = NensColors.TextPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showAddDialog = false },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = NensColors.CardSurfaceHi, contentColor = NensColors.TextPrimary),
                    ) { Text("Cancel") }
                    Button(
                        onClick = {
                            val t = snippetDraft.trim()
                            if (t.isNotEmpty()) {
                                onAddSnippet(t)
                                showAddDialog = false
                            }
                        },
                        enabled = snippetDraft.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = NensColors.AccentAmber, contentColor = NensColors.OledBlack),
                    ) { Text("Pin & Sync", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}
