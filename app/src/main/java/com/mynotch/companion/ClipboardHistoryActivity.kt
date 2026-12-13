package com.mynotch.companion

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.theme.NensColors
import androidx.compose.ui.res.stringResource
import com.mynotch.companion.R
import com.mynotch.companion.ui.theme.NensTheme
import com.mynotch.companion.ui.theme.TabularStyle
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
    val items: List<RemoteClipboardItem> = emptyList(),
)

class ClipboardHistoryActivity : AppCompatActivity() {

    private val ioExec = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateFlow = MutableStateFlow(ClipboardUiState())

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
        stateFlow.update { it.copy(pcName = cfg.pcName) }

        setContent {
            val st by stateFlow.collectAsState()
            NensTheme {
                ClipboardHistoryComposeScreen(
                    state = st,
                    onBack = { finish() },
                    onRefresh = ::loadHistory,
                    onQueryChange = { q -> stateFlow.update { it.copy(query = q) } },
                    onCopyItem = ::copyItemToPhoneClipboard,
                )
            }
        }

        loadHistory()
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
                HybridClient.fetchPcClipboardHistory(this, cfg)
            }.onSuccess { items ->
                mainHandler.post {
                    stateFlow.update {
                        it.copy(
                            isRefreshing = false,
                            items = items,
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
        val hash = ClipboardSyncHelper.sha256Hex(txt)
        Prefs.recordPcClipReceived(this, hash, isImage = false)
        Prefs.setLastSyncedClipHash(this, hash)
        MyNotchReceiverService.activeInstance?.markLocalPcClipInjected()
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Nens PC Clipboard", txt))
        Toast.makeText(this, "Copied to phone clipboard ✓", Toast.LENGTH_SHORT).show()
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
) {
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
}
