package com.mynotch.companion

import android.graphics.Color as AndroidColor
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynotch.companion.ui.components.NensIconButton
import com.mynotch.companion.ui.components.OdometerText
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.NensTheme
import com.mynotch.companion.ui.theme.TabularStyle
import com.mynotch.companion.ui.theme.nensTactilePress
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

private data class NotesUiState(
    val pcName: String = "",
    val snapshot: RemoteNotesSnapshot = RemoteNotesSnapshot(),
    val isRefreshing: Boolean = false,
    val isOffline: Boolean = false,
    val hasPendingSync: Boolean = false,
    val statusText: String = "Syncing...",
)

class NotesActivity : AppCompatActivity() {

    private val ioExec = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateFlow = MutableStateFlow(NotesUiState())
    private val syncInFlight = AtomicBoolean(false)
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    private var pendingAutoSync: Runnable? = null
    private lateinit var pcToken: String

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
        pcToken = cfg.token
        val cached = Prefs.getCachedNotes(this, pcToken)
        val dirty = Prefs.isNotesDirty(this, pcToken)
        stateFlow.update {
            it.copy(
                pcName = cfg.pcName,
                snapshot = cached,
                hasPendingSync = dirty,
                statusText = if (dirty) "Local cache · Pending sync" else "Cached · Syncing...",
            )
        }

        setContent {
            val st by stateFlow.collectAsState()
            NensTheme {
                NotesComposeScreen(
                    state = st,
                    onBack = { finish() },
                    onRefresh = { syncWithPc(userInitiated = true) },
                    onQuickNoteChange = ::handleQuickNoteEdit,
                    onAddTodo = ::handleAddTodo,
                    onToggleTodo = ::handleToggleTodo,
                    onDeleteTodo = ::handleDeleteTodo,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        registerNetWatcher()
        syncWithPc(userInitiated = false)
    }

    override fun onStop() {
        pendingAutoSync?.let { mainHandler.removeCallbacks(it) }
        pendingAutoSync = null
        unregisterNetWatcher()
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

    private fun handleQuickNoteEdit(newText: String) {
        val now = System.currentTimeMillis()
        val updated = stateFlow.value.snapshot.let { cur ->
            if (cur.quickNote == newText) return
            cur.copy(
                quickNote = newText,
                quickNoteUpdatedAtMs = now,
                updatedAtMs = maxOf(cur.updatedAtMs, now),
            )
        }
        Prefs.saveCachedNotes(this, pcToken, updated, dirty = true)
        stateFlow.update {
            it.copy(
                snapshot = updated,
                hasPendingSync = true,
                statusText = if (it.isOffline) "Offline · Saved locally" else "Saving...",
            )
        }
        scheduleSync(750L)
    }

    private fun handleAddTodo(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        val now = System.currentTimeMillis()
        val newItem = RemoteNoteItem(
            id = UUID.randomUUID().toString(),
            text = clean,
            checked = false,
            updatedAtMs = now,
            deleted = false,
        )
        val cur = stateFlow.value.snapshot
        val updated = cur.copy(
            items = listOf(newItem) + cur.items,
            updatedAtMs = maxOf(cur.updatedAtMs, now),
        )
        Prefs.saveCachedNotes(this, pcToken, updated, dirty = true)
        stateFlow.update {
            it.copy(
                snapshot = updated,
                hasPendingSync = true,
                statusText = if (it.isOffline) "Offline · Saved locally" else "Syncing...",
            )
        }
        scheduleSync(120L)
    }

    private fun handleToggleTodo(id: String) {
        val now = System.currentTimeMillis()
        val cur = stateFlow.value.snapshot
        val updatedItems = cur.items.map { item ->
            if (item.id == id) {
                item.copy(checked = !item.checked, updatedAtMs = now)
            } else {
                item
            }
        }
        val updated = cur.copy(
            items = updatedItems,
            updatedAtMs = maxOf(cur.updatedAtMs, now),
        )
        Prefs.saveCachedNotes(this, pcToken, updated, dirty = true)
        stateFlow.update {
            it.copy(
                snapshot = updated,
                hasPendingSync = true,
                statusText = if (it.isOffline) "Offline · Saved locally" else "Syncing...",
            )
        }
        scheduleSync(120L)
    }

    private fun handleDeleteTodo(id: String) {
        val now = System.currentTimeMillis()
        val cur = stateFlow.value.snapshot
        val updatedItems = cur.items.map { item ->
            if (item.id == id) {
                item.copy(deleted = true, updatedAtMs = now)
            } else {
                item
            }
        }
        val updatedDeleted = (cur.deletedIds + id).distinct()
        val updated = cur.copy(
            items = updatedItems,
            deletedIds = updatedDeleted,
            updatedAtMs = maxOf(cur.updatedAtMs, now),
        )
        Prefs.saveCachedNotes(this, pcToken, updated, dirty = true)
        stateFlow.update {
            it.copy(
                snapshot = updated,
                hasPendingSync = true,
                statusText = if (it.isOffline) "Offline · Saved locally" else "Syncing...",
            )
        }
        scheduleSync(120L)
    }

    private fun scheduleSync(delayMs: Long) {
        pendingAutoSync?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { syncWithPc(userInitiated = false) }
        pendingAutoSync = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun syncWithPc(userInitiated: Boolean) {
        val cfg = Prefs.getPairedPc(this) ?: return
        if (!syncInFlight.compareAndSet(false, true)) {
            if (userInitiated) {
                stateFlow.update { it.copy(isRefreshing = true) }
            }
            return
        }
        if (userInitiated) {
            stateFlow.update { it.copy(isRefreshing = true) }
        }
        ioExec.execute {
            try {
                val localBefore = Prefs.getCachedNotes(this, pcToken)
                val wasDirty = Prefs.isNotesDirty(this, pcToken)
                val (remote, route) = HybridClient.fetchNotes(this, cfg)
                val merged = Prefs.mergeNotesLww(localBefore, remote)
                val needPush = wasDirty || snapshotsDiffer(merged, remote)
                val finalSnapshot: RemoteNotesSnapshot
                val finalRoute: String
                if (needPush) {
                    val (pushed, postRoute) = HybridClient.syncNotes(this, cfg, merged)
                    finalSnapshot = pushed
                    finalRoute = postRoute
                } else {
                    finalSnapshot = merged
                    finalRoute = route
                }
                mainHandler.post {
                    // Re-merge with any keystrokes typed while the network call was in flight
                    val latestLocal = Prefs.getCachedNotes(this, pcToken)
                    val stillNewerLocal = latestLocal.updatedAtMs > localBefore.updatedAtMs
                    val settled = if (stillNewerLocal) {
                        Prefs.mergeNotesLww(latestLocal, finalSnapshot)
                    } else {
                        finalSnapshot
                    }
                    Prefs.saveCachedNotes(this, pcToken, settled, dirty = stillNewerLocal)
                    stateFlow.update {
                        it.copy(
                            snapshot = settled,
                            isRefreshing = false,
                            isOffline = false,
                            hasPendingSync = stillNewerLocal,
                            statusText = if (stillNewerLocal) "Saving..." else "Synced · $finalRoute",
                        )
                    }
                    if (stillNewerLocal) {
                        scheduleSync(350L)
                    }
                }
            } catch (_: Throwable) {
                mainHandler.post {
                    val dirtyNow = Prefs.isNotesDirty(this, pcToken)
                    stateFlow.update {
                        it.copy(
                            isRefreshing = false,
                            isOffline = true,
                            hasPendingSync = dirtyNow,
                            statusText = if (dirtyNow) {
                                "Offline · Saved locally (will sync on reconnect)"
                            } else {
                                "Offline · Showing cached notes"
                            },
                        )
                    }
                }
            } finally {
                syncInFlight.set(false)
            }
        }
    }

    private fun snapshotsDiffer(a: RemoteNotesSnapshot, b: RemoteNotesSnapshot): Boolean {
        if (a.quickNote != b.quickNote || a.quickNoteUpdatedAtMs != b.quickNoteUpdatedAtMs) return true
        val aActive = a.items.filter { !it.deleted }.associateBy { it.id }
        val bActive = b.items.filter { !it.deleted }.associateBy { it.id }
        if (aActive.keys != bActive.keys) return true
        for ((id, itemA) in aActive) {
            val itemB = bActive[id] ?: return true
            if (itemA.text != itemB.text || itemA.checked != itemB.checked) return true
        }
        return false
    }

    private fun registerNetWatcher() {
        unregisterNetWatcher()
        val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainHandler.post {
                    if (stateFlow.value.isOffline || Prefs.isNotesDirty(this@NotesActivity, pcToken)) {
                        syncWithPc(userInitiated = false)
                    }
                }
            }
        }
        netCallback = cb
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.registerNetworkCallback(req, cb) }
    }

    private fun unregisterNetWatcher() {
        val cb = netCallback ?: return
        netCallback = null
        val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotesComposeScreen(
    state: NotesUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onQuickNoteChange: (String) -> Unit,
    onAddTodo: (String) -> Unit,
    onToggleTodo: (String) -> Unit,
    onDeleteTodo: (String) -> Unit,
) {
    val view = LocalView.current
    var newTaskText by remember { mutableStateOf("") }
    val activeItems = remember(state.snapshot.items) {
        state.snapshot.items
            .filter { !it.deleted }
            .sortedWith(compareBy<RemoteNoteItem> { it.checked }.thenByDescending { it.updatedAtMs })
    }
    val completedCount = remember(activeItems) { activeItems.count { it.checked } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                NensIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    size = 40.dp,
                    iconSize = 20.dp,
                    onClick = onBack,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.activity_notes),
                        color = NensColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        state.isOffline -> NensColors.AccentAmber
                                        state.hasPendingSync -> NensColors.AccentCyan
                                        else -> NensColors.AccentEmerald
                                    }
                                ),
                        )
                        Text(
                            text = "${state.pcName} · ${state.statusText}",
                            color = NensColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            NensIconButton(
                icon = Icons.Rounded.Refresh,
                contentDescription = "Sync Notes",
                size = 40.dp,
                iconSize = 19.dp,
                tint = NensColors.AccentCyan,
                onClick = onRefresh,
            )
        }

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "scratchpad_header") {
                    Text(
                        text = "Quick Scratchpad",
                        color = NensColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }

                item(key = "scratchpad_card") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = NensColors.CardSurface,
                        border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 128.dp)
                                .padding(16.dp),
                        ) {
                            if (state.snapshot.quickNote.isEmpty()) {
                                Text(
                                    text = "Write a quick note — syncs two-way with PC Notch...",
                                    color = NensColors.TextMuted,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                )
                            }
                            BasicTextField(
                                value = state.snapshot.quickNote,
                                onValueChange = onQuickNoteChange,
                                textStyle = TextStyle(
                                    color = NensColors.TextPrimary,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                ),
                                cursorBrush = SolidColor(NensColors.AccentCyan),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 96.dp),
                            )
                        }
                    }
                }

                item(key = "todo_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "To-Do Checklist",
                            color = NensColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (activeItems.isNotEmpty()) {
                            OdometerText(
                                text = "$completedCount/${activeItems.size} done",
                                color = NensColors.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                item(key = "todo_add_row") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = NensColors.CardSurfaceHi,
                        border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (newTaskText.isEmpty()) {
                                    Text(
                                        text = "Add a checklist item...",
                                        color = NensColors.TextMuted,
                                        fontSize = 14.sp,
                                    )
                                }
                                BasicTextField(
                                    value = newTaskText,
                                    onValueChange = { newTaskText = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = NensColors.TextPrimary,
                                        fontSize = 14.sp,
                                    ),
                                    cursorBrush = SolidColor(NensColors.AccentCyan),
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Sentences,
                                        imeAction = ImeAction.Done,
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            if (newTaskText.isNotBlank()) {
                                                HapticHelper.tap(view)
                                                onAddTodo(newTaskText)
                                                newTaskText = ""
                                            }
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (newTaskText.isNotBlank()) {
                                        HapticHelper.tap(view)
                                        onAddTodo(newTaskText)
                                        newTaskText = ""
                                    }
                                },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Add Item",
                                    tint = if (newTaskText.isNotBlank()) NensColors.AccentCyan else NensColors.TextMuted,
                                )
                            }
                        }
                    }
                }

                if (activeItems.isEmpty()) {
                    item(key = "todo_empty") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = NensColors.CardSurface,
                        ) {
                            Text(
                                text = "No checklist items yet. Add one above or on your PC Notch.",
                                color = NensColors.TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(
                        items = activeItems,
                        key = { it.id },
                    ) { item ->
                        TodoChecklistRow(
                            item = item,
                            modifier = Modifier.animateItem(),
                            onToggle = {
                                HapticHelper.tap(view)
                                onToggleTodo(item.id)
                            },
                            onDelete = {
                                HapticHelper.tap(view)
                                onDeleteTodo(item.id)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TodoChecklistRow(
    item: RemoteNoteItem,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val iconColor by animateColorAsState(
        targetValue = if (item.checked) NensColors.AccentEmerald else NensColors.TextSecondary,
        animationSpec = tween(180),
        label = "todoCheckTint",
    )
    val rowInteraction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .nensTactilePress(rowInteraction, pressedScale = 0.97f)
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
                onClick = onToggle,
            ),
        shape = RoundedCornerShape(20.dp),
        color = NensColors.CardSurface,
        border = BorderStroke(0.5.dp, NensColors.HairlineRim),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onToggle,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = if (item.checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (item.checked) "Mark incomplete" else "Mark complete",
                    tint = iconColor,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = item.text,
                color = if (item.checked) NensColors.TextMuted else NensColors.TextPrimary,
                fontSize = 14.sp,
                textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp),
            )
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete item",
                    tint = NensColors.TextMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
