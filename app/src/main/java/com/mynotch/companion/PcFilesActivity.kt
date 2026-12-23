package com.mynotch.companion

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.SurfaceTexture
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.view.Surface
import android.view.TextureView
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import com.mynotch.companion.ui.components.NensCard
import com.mynotch.companion.ui.components.NensConfirmSheet
import com.mynotch.companion.ui.components.NensIconButton
import com.mynotch.companion.ui.components.NensPillChip
import com.mynotch.companion.ui.components.NensShimmerBox
import com.mynotch.companion.ui.theme.MotionSpecs
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.NensTheme
import com.mynotch.companion.ui.theme.TabularStyle
import com.mynotch.companion.ui.theme.nensTactilePress
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private enum class PreviewFileKind {
    IMAGE,
    VIDEO,
    PDF,
    OTHER,
}

private fun classifyPreviewKind(ext: String): PreviewFileKind =
    when (ext.trim().trimStart('.').lowercase(Locale.US)) {
        "png", "jpg", "jpeg", "webp", "bmp", "gif", "ico", "tif", "tiff" -> PreviewFileKind.IMAGE
        "mp4", "mov", "mkv", "webm", "m4v", "avi", "wmv" -> PreviewFileKind.VIDEO
        "pdf" -> PreviewFileKind.PDF
        else -> PreviewFileKind.OTHER
    }

private sealed interface PreviewBodyState {
    data class Loading(
        val progressBytes: Long = 0L,
        val totalBytes: Long = 0L,
        val label: String = "Loading preview...",
    ) : PreviewBodyState

    data class ImageReady(val bitmap: Bitmap, val route: String) : PreviewBodyState
    data class VideoReady(val file: File, val route: String) : PreviewBodyState
    data class PdfReady(val file: File, val route: String) : PreviewBodyState
    data class OtherReady(val file: File?, val route: String) : PreviewBodyState
    data class Error(val message: String) : PreviewBodyState
}

private data class QuickPreviewState(
    val sessionId: Long,
    val root: String,
    val entry: PcFileEntry,
    val kind: PreviewFileKind,
    val body: PreviewBodyState,
    val isDownloadingToDevice: Boolean = false,
    val isPreparingShare: Boolean = false,
)

private data class PcFilesUiState(
    val pcName: String = "",
    val root: String = "this_pc",
    val currentPath: String = "",
    val drives: List<LogicalDriveInfo> = emptyList(),
    val quickAccess: List<QuickAccessShortcut> = emptyList(),
    val searchQuery: String = "",
    val sortMode: String = "newest",
    val routeLabel: String = "",
    val isRefreshing: Boolean = false,
    val statusLine: String = "Loading...",
    val protectedFolderMessage: String? = null,
    val uploadingLabel: String? = null,
    val uploadProgress: Float? = null,
    val rawEntries: List<PcFileEntry> = emptyList(),
    val selectedPaths: Set<String> = emptySet(),
    val batchBusy: Boolean = false,
    val preview: QuickPreviewState? = null,
)

class PcFilesActivity : AppCompatActivity() {

    private val ioExec = Executors.newSingleThreadExecutor()
    private val previewExec = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateFlow = MutableStateFlow(PcFilesUiState())
    private val previewSessionCounter = AtomicLong(0L)
    private var activePreviewCancel: AtomicBoolean? = null

    private val uploadFilesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        uploadUrisToCurrentFolder(uris)
    }

    private val thumbCache = object : LruCache<String, Bitmap>(10 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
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
        stateFlow.update { it.copy(pcName = cfg.pcName) }

        setContent {
            val st by stateFlow.collectAsState()
            NensTheme {
                PcFilesComposeScreen(
                    state = st,
                    onBack = { finish() },
                    onSwitchRoot = { root ->
                        stateFlow.update {
                            it.copy(
                                root = root,
                                currentPath = "",
                                selectedPaths = emptySet(),
                                protectedFolderMessage = null,
                                searchQuery = "",
                            )
                        }
                        loadDirectory()
                    },
                    onNavigateBreadcrumb = { targetRoot, targetPath ->
                        stateFlow.update {
                            it.copy(
                                root = targetRoot,
                                currentPath = targetPath,
                                selectedPaths = emptySet(),
                                protectedFolderMessage = null,
                            )
                        }
                        loadDirectory()
                    },
                    onGoUp = {
                        val stCur = stateFlow.value
                        when {
                            stCur.currentPath.isNotEmpty() -> {
                                val parent = if (stCur.currentPath.contains('/')) stCur.currentPath.substringBeforeLast('/') else ""
                                stateFlow.update { it.copy(currentPath = parent, protectedFolderMessage = null) }
                                loadDirectory()
                            }
                            stCur.root != "this_pc" -> {
                                stateFlow.update { it.copy(root = "this_pc", currentPath = "", protectedFolderMessage = null, searchQuery = "") }
                                loadDirectory()
                            }
                        }
                    },
                    onRefresh = ::loadDirectory,
                    onUploadHere = { uploadFilesLauncher.launch(arrayOf("*/*")) },
                    onSearchChange = { q -> stateFlow.update { it.copy(searchQuery = q) } },
                    onSortChange = { s -> stateFlow.update { it.copy(sortMode = s) } },
                    onEntryClick = ::handleEntryClick,
                    onDirectDownload = ::downloadEntryToDevice,
                    onCreateFolder = ::createFolderOnPc,
                    onOpenOnPc = ::openEntryOnPc,
                    onRenameEntry = ::renameEntryOnPc,
                    onDeleteEntry = ::deleteEntryOnPc,
                    onToggleSelect = ::toggleSelection,
                    onClearSelection = { stateFlow.update { it.copy(selectedPaths = emptySet()) } },
                    onBatchDownload = ::batchDownloadSelected,
                    onBatchZip = ::batchZipSelected,
                    onBatchDelete = ::batchDeleteSelected,
                    loadThumb = ::loadFileThumbSuspend,
                    onRetryPreview = ::retryActivePreview,
                    onPreviewDownload = ::downloadActivePreview,
                    onPreviewShare = ::shareActivePreview,
                    onDismissPreview = ::dismissPreview,
                    onCleanupTempFile = { f -> previewExec.execute { runCatching { f.delete() } } },
                )
            }
        }

        loadDirectory()
    }

    override fun finish() {
        super.finish()
        applyNensCloseTransition()
    }

    override fun onDestroy() {
        activePreviewCancel?.set(true)
        activePreviewCancel = null
        purgePreviewCacheDir()
        thumbCache.evictAll()
        previewExec.shutdownNow()
        ioExec.shutdownNow()
        super.onDestroy()
    }

    private fun purgePreviewCacheDir() {
        runCatching {
            val dir = File(cacheDir, "pc_preview_cache")
            if (dir.isDirectory) {
                dir.listFiles()?.forEach { runCatching { it.delete() } }
            }
        }
    }

    private fun loadDirectory() {
        val cfg = Prefs.getPairedPc(this) ?: return
        val root = stateFlow.value.root
        val relPath = stateFlow.value.currentPath
        if (root == "this_pc") {
            stateFlow.update {
                it.copy(
                    isRefreshing = true,
                    protectedFolderMessage = null,
                    statusLine = "Loading This PC drives...",
                )
            }
            ioExec.execute {
                runCatching {
                    HybridClient.fetchThisPcRoots(this, cfg)
                }.onSuccess { snap ->
                    mainHandler.post {
                        stateFlow.update {
                            it.copy(
                                isRefreshing = false,
                                routeLabel = snap.route,
                                drives = snap.drives,
                                quickAccess = snap.quickAccess,
                                rawEntries = emptyList(),
                                protectedFolderMessage = null,
                                statusLine = "${snap.drives.size} drive(s) · ${snap.quickAccess.size} shortcuts · via ${snap.route}",
                            )
                        }
                    }
                }.onFailure { err ->
                    mainHandler.post {
                        stateFlow.update {
                            it.copy(
                                isRefreshing = false,
                                statusLine = "Error: ${err.message}",
                            )
                        }
                    }
                }
            }
            return
        }

        val rootTitle = stateFlow.value.drives.firstOrNull { it.rootId.equals(root, true) }?.letter
            ?: stateFlow.value.quickAccess.firstOrNull { it.id.equals(root, true) }?.label
            ?: root.replaceFirstChar { c -> c.uppercase() }
        stateFlow.update {
            it.copy(
                isRefreshing = true,
                protectedFolderMessage = null,
                statusLine = "Loading $rootTitle...",
            )
        }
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
                            protectedFolderMessage = null,
                            statusLine = "${entries.size} item(s) · via $route",
                        )
                    }
                }
            }.onFailure { err ->
                mainHandler.post {
                    if (err is ProtectedFolderException) {
                        stateFlow.update {
                            it.copy(
                                isRefreshing = false,
                                rawEntries = emptyList(),
                                protectedFolderMessage = err.message ?: "Protected system folder — Windows denied access.",
                                statusLine = "Protected system folder",
                            )
                        }
                    } else {
                        stateFlow.update {
                            it.copy(
                                isRefreshing = false,
                                protectedFolderMessage = null,
                                statusLine = "Error: ${err.message}",
                            )
                        }
                    }
                }
            }
        }
    }

    private fun uploadUrisToCurrentFolder(uris: List<android.net.Uri>) {
        val cfg = Prefs.getPairedPc(this) ?: return
        val root = stateFlow.value.root
        val curPath = stateFlow.value.currentPath
        if (root == "this_pc") {
            Toast.makeText(this, "Open a drive or folder first", Toast.LENGTH_SHORT).show()
            return
        }
        ioExec.execute {
            var okCount = 0
            var lastErr: String? = null
            for ((idx, uri) in uris.withIndex()) {
                val (fileName, _) = HybridClient.resolveUriMeta(this, uri)
                mainHandler.post {
                    stateFlow.update {
                        it.copy(
                            uploadingLabel = "Uploading ${idx + 1}/${uris.size}: $fileName",
                            uploadProgress = 0f,
                        )
                    }
                }
                runCatching {
                    HybridClient.uploadUriToPcFolder(this, cfg, root, curPath, uri) { done, total, _ ->
                        val frac = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                        mainHandler.post {
                            stateFlow.update { it.copy(uploadProgress = frac) }
                        }
                    }
                }.onSuccess {
                    okCount++
                }.onFailure { err ->
                    lastErr = err.message ?: "Upload failed"
                }
            }
            mainHandler.post {
                stateFlow.update { it.copy(uploadingLabel = null, uploadProgress = null) }
                if (okCount == uris.size) {
                    Toast.makeText(this, "Uploaded $okCount file(s) ✓", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this,
                        "Uploaded $okCount/${uris.size}: ${lastErr ?: "error"}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
                loadDirectory()
            }
        }
    }

    private fun handleEntryClick(entry: PcFileEntry) {
        if (stateFlow.value.selectedPaths.isNotEmpty()) {
            toggleSelection(entry)
            return
        }
        if (entry.isDir) {
            stateFlow.update { it.copy(currentPath = entry.relPath) }
            loadDirectory()
            return
        }
        openQuickPreview(stateFlow.value.root, entry)
    }

    private fun toggleSelection(entry: PcFileEntry) {
        stateFlow.update { st ->
            val cur = st.selectedPaths.toMutableSet()
            if (!cur.add(entry.relPath)) cur.remove(entry.relPath)
            st.copy(selectedPaths = cur)
        }
    }

    private fun batchDownloadSelected() {
        val cfg = Prefs.getPairedPc(this) ?: return
        val st = stateFlow.value
        val files = st.rawEntries.filter { !it.isDir && it.relPath in st.selectedPaths }
        if (files.isEmpty()) {
            Toast.makeText(this, "Select at least one file to download", Toast.LENGTH_SHORT).show()
            return
        }
        stateFlow.update { it.copy(batchBusy = true) }
        ioExec.execute {
            var okCount = 0
            files.forEach { entry ->
                runCatching {
                    HybridClient.downloadPcFileToDownloads(this, cfg, st.root, entry) { _, _ -> }
                }.onSuccess { okCount++ }
            }
            mainHandler.post {
                stateFlow.update { it.copy(batchBusy = false, selectedPaths = emptySet()) }
                Toast.makeText(this, "Downloaded $okCount/${files.size} file(s) to Download/Nens ✓", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun batchZipSelected() {
        val cfg = Prefs.getPairedPc(this) ?: return
        val st = stateFlow.value
        val paths = st.selectedPaths.toList()
        if (paths.isEmpty()) return
        stateFlow.update { it.copy(batchBusy = true) }
        ioExec.execute {
            runCatching {
                HybridClient.zipPcFilesBatch(this, cfg, st.root, paths)
            }.onSuccess { (zipRel, route) ->
                mainHandler.post {
                    stateFlow.update { it.copy(batchBusy = false, selectedPaths = emptySet()) }
                    Toast.makeText(this, "Created $zipRel on ${cfg.pcName} ($route) ✓", Toast.LENGTH_LONG).show()
                    loadDirectory()
                }
            }.onFailure { err ->
                mainHandler.post {
                    stateFlow.update { it.copy(batchBusy = false) }
                    Toast.makeText(this, "ZIP failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun batchDeleteSelected() {
        val cfg = Prefs.getPairedPc(this) ?: return
        val st = stateFlow.value
        val paths = st.selectedPaths.toList()
        if (paths.isEmpty()) return
        stateFlow.update { it.copy(batchBusy = true) }
        ioExec.execute {
            runCatching {
                HybridClient.deletePcFilesBatch(this, cfg, st.root, paths)
            }.onSuccess {
                mainHandler.post {
                    stateFlow.update { it.copy(batchBusy = false, selectedPaths = emptySet()) }
                    Toast.makeText(this, "Moved ${paths.size} item(s) to Recycle Bin ✓", Toast.LENGTH_SHORT).show()
                    loadDirectory()
                }
            }.onFailure { err ->
                mainHandler.post {
                    stateFlow.update { it.copy(batchBusy = false) }
                    Toast.makeText(this, "Batch delete failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun createFolderOnPc(folderName: String) {
        val clean = folderName.trim()
        if (clean.isEmpty()) return
        val cfg = Prefs.getPairedPc(this) ?: return
        val root = stateFlow.value.root
        val curPath = stateFlow.value.currentPath
        ioExec.execute {
            runCatching {
                HybridClient.createPcFolder(this, cfg, root, curPath, clean)
            }.onSuccess {
                mainHandler.post {
                    Toast.makeText(this, "Created folder '$clean' ✓", Toast.LENGTH_SHORT).show()
                    loadDirectory()
                }
            }.onFailure { err ->
                mainHandler.post {
                    Toast.makeText(this, "Create folder failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun openEntryOnPc(entry: PcFileEntry) {
        val cfg = Prefs.getPairedPc(this) ?: return
        val root = stateFlow.value.root
        ioExec.execute {
            runCatching {
                HybridClient.openPcFileOnPc(this, cfg, root, entry.relPath)
            }.onSuccess {
                mainHandler.post {
                    Toast.makeText(this, "Opened ${entry.name} on ${cfg.pcName} ✓", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { err ->
                mainHandler.post {
                    Toast.makeText(this, "Open on PC failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun renameEntryOnPc(entry: PcFileEntry, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty() || clean == entry.name) return
        val cfg = Prefs.getPairedPc(this) ?: return
        val root = stateFlow.value.root
        ioExec.execute {
            runCatching {
                HybridClient.renamePcFile(this, cfg, root, entry.relPath, clean)
            }.onSuccess {
                mainHandler.post {
                    Toast.makeText(this, "Renamed to '$clean' ✓", Toast.LENGTH_SHORT).show()
                    loadDirectory()
                }
            }.onFailure { err ->
                mainHandler.post {
                    Toast.makeText(this, "Rename failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun deleteEntryOnPc(entry: PcFileEntry) {
        val cfg = Prefs.getPairedPc(this) ?: return
        val root = stateFlow.value.root
        ioExec.execute {
            runCatching {
                HybridClient.deletePcFile(this, cfg, root, entry.relPath)
            }.onSuccess {
                mainHandler.post {
                    Toast.makeText(this, "Moved '${entry.name}' to Recycle Bin ✓", Toast.LENGTH_SHORT).show()
                    loadDirectory()
                }
            }.onFailure { err ->
                mainHandler.post {
                    Toast.makeText(this, "Delete failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun openQuickPreview(root: String, entry: PcFileEntry) {
        val cfg = Prefs.getPairedPc(this) ?: return
        activePreviewCancel?.set(true)
        val cancelFlag = AtomicBoolean(false)
        activePreviewCancel = cancelFlag
        val sessionId = previewSessionCounter.incrementAndGet()
        val kind = classifyPreviewKind(entry.ext)

        if (kind == PreviewFileKind.OTHER) {
            stateFlow.update {
                it.copy(
                    preview = QuickPreviewState(
                        sessionId = sessionId,
                        root = root,
                        entry = entry,
                        kind = kind,
                        body = PreviewBodyState.OtherReady(
                            file = null,
                            route = it.routeLabel.ifBlank { "PC" },
                        ),
                    )
                )
            }
            return
        }

        val initialLabel = when (kind) {
            PreviewFileKind.IMAGE -> "Fetching HD preview..."
            PreviewFileKind.VIDEO -> "Buffering encrypted video..."
            PreviewFileKind.PDF -> "Loading encrypted PDF..."
            PreviewFileKind.OTHER -> "Loading..."
        }
        stateFlow.update {
            it.copy(
                preview = QuickPreviewState(
                    sessionId = sessionId,
                    root = root,
                    entry = entry,
                    kind = kind,
                    body = PreviewBodyState.Loading(
                        progressBytes = 0L,
                        totalBytes = if (kind == PreviewFileKind.IMAGE) 0L else entry.size,
                        label = initialLabel,
                    ),
                )
            )
        }

        previewExec.execute {
            runCatching {
                when (kind) {
                    PreviewFileKind.IMAGE -> {
                        val bmp = HybridClient.fetchPcFileThumb(this, cfg, root, entry.relPath, 1280)
                        if (bmp != null) {
                            PreviewBodyState.ImageReady(
                                bitmap = bmp,
                                route = HybridClient.lastConnectedRoute.ifBlank { stateFlow.value.routeLabel.ifBlank { "PC" } },
                            )
                        } else {
                            // Fallback to downloading original image into temp cache if thumb decoder unsupported
                            val (file, route) = HybridClient.downloadPcFileToCache(this, cfg, root, entry, cancelFlag) { done, total ->
                                updatePreviewLoadingProgress(sessionId, done, total, "Loading full image...")
                            }
                            val decoded = android.graphics.BitmapFactory.decodeFile(file.absolutePath)
                            runCatching { file.delete() }
                            if (decoded != null) {
                                PreviewBodyState.ImageReady(decoded, route)
                            } else {
                                error("Unsupported image format")
                            }
                        }
                    }
                    PreviewFileKind.VIDEO -> {
                        val (file, route) = HybridClient.downloadPcFileToCache(this, cfg, root, entry, cancelFlag) { done, total ->
                            updatePreviewLoadingProgress(sessionId, done, total, "Streaming encrypted video...")
                        }
                        if (cancelFlag.get() || stateFlow.value.preview?.sessionId != sessionId) {
                            runCatching { file.delete() }
                            throw CancellationException("Preview dismissed")
                        }
                        PreviewBodyState.VideoReady(file = file, route = route)
                    }
                    PreviewFileKind.PDF -> {
                        val (file, route) = HybridClient.downloadPcFileToCache(this, cfg, root, entry, cancelFlag) { done, total ->
                            updatePreviewLoadingProgress(sessionId, done, total, "Downloading encrypted PDF...")
                        }
                        if (cancelFlag.get() || stateFlow.value.preview?.sessionId != sessionId) {
                            runCatching { file.delete() }
                            throw CancellationException("Preview dismissed")
                        }
                        PreviewBodyState.PdfReady(file = file, route = route)
                    }
                    PreviewFileKind.OTHER -> PreviewBodyState.OtherReady(null, stateFlow.value.routeLabel)
                }
            }.onSuccess { readyBody ->
                mainHandler.post {
                    stateFlow.update { st ->
                        val cur = st.preview
                        if (cur != null && cur.sessionId == sessionId && !cancelFlag.get()) {
                            st.copy(preview = cur.copy(body = readyBody))
                        } else {
                            when (readyBody) {
                                is PreviewBodyState.VideoReady -> previewExec.execute { runCatching { readyBody.file.delete() } }
                                is PreviewBodyState.PdfReady -> previewExec.execute { runCatching { readyBody.file.delete() } }
                                is PreviewBodyState.OtherReady -> readyBody.file?.let { f -> previewExec.execute { runCatching { f.delete() } } }
                                else -> {}
                            }
                            st
                        }
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                mainHandler.post {
                    stateFlow.update { st ->
                        val cur = st.preview
                        if (cur != null && cur.sessionId == sessionId) {
                            st.copy(preview = cur.copy(body = PreviewBodyState.Error(err.message ?: "Preview failed")))
                        } else {
                            st
                        }
                    }
                }
            }
        }
    }

    private fun updatePreviewLoadingProgress(sessionId: Long, done: Long, total: Long, label: String) {
        mainHandler.post {
            stateFlow.update { st ->
                val cur = st.preview
                if (cur != null && cur.sessionId == sessionId && cur.body is PreviewBodyState.Loading) {
                    st.copy(
                        preview = cur.copy(
                            body = PreviewBodyState.Loading(
                                progressBytes = done,
                                totalBytes = total,
                                label = label,
                            )
                        )
                    )
                } else {
                    st
                }
            }
        }
    }

    private fun retryActivePreview() {
        val cur = stateFlow.value.preview ?: return
        openQuickPreview(cur.root, cur.entry)
    }

    private fun dismissPreview() {
        activePreviewCancel?.set(true)
        activePreviewCancel = null
        val cur = stateFlow.value.preview
        stateFlow.update { it.copy(preview = null) }
        // VideoReady/PdfReady temp files are deleted in DisposableEffect after MediaPlayer/PdfRenderer close;
        // clean up OtherReady temp file if present.
        if (cur?.body is PreviewBodyState.OtherReady) {
            val f = cur.body.file
            if (f != null) {
                previewExec.execute { runCatching { f.delete() } }
            }
        }
    }

    private fun downloadEntryToDevice(entry: PcFileEntry) {
        if (entry.isDir) return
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

    private fun downloadActivePreview() {
        val cur = stateFlow.value.preview ?: return
        if (cur.isDownloadingToDevice) return
        val cfg = Prefs.getPairedPc(this) ?: return
        val sessionId = cur.sessionId
        stateFlow.update { st ->
            val p = st.preview
            if (p != null && p.sessionId == sessionId) {
                st.copy(preview = p.copy(isDownloadingToDevice = true))
            } else st
        }

        ioExec.execute {
            runCatching {
                val cachedPair: Pair<File, String>? = when (val b = cur.body) {
                    is PreviewBodyState.VideoReady -> if (b.file.exists()) b.file to b.route else null
                    is PreviewBodyState.PdfReady -> if (b.file.exists()) b.file to b.route else null
                    is PreviewBodyState.OtherReady -> if (b.file != null && b.file.exists()) b.file to b.route else null
                    else -> null
                }
                if (cachedPair != null) {
                    HybridClient.saveCachedFileToDownloads(this, cachedPair.first, cur.entry, cachedPair.second)
                    cachedPair.second
                } else {
                    val (_, route) = HybridClient.downloadPcFileToDownloads(this, cfg, cur.root, cur.entry) { _, _ -> }
                    route
                }
            }.onSuccess { route ->
                mainHandler.post {
                    stateFlow.update { st ->
                        val p = st.preview
                        if (p != null && p.sessionId == sessionId) {
                            st.copy(preview = p.copy(isDownloadingToDevice = false))
                        } else st
                    }
                    Toast.makeText(this, "Saved to Download/Nens via $route ✓", Toast.LENGTH_LONG).show()
                }
            }.onFailure { err ->
                mainHandler.post {
                    stateFlow.update { st ->
                        val p = st.preview
                        if (p != null && p.sessionId == sessionId) {
                            st.copy(preview = p.copy(isDownloadingToDevice = false))
                        } else st
                    }
                    Toast.makeText(this, "Download failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun shareActivePreview() {
        val cur = stateFlow.value.preview ?: return
        if (cur.isPreparingShare) return
        val cfg = Prefs.getPairedPc(this) ?: return
        val sessionId = cur.sessionId
        stateFlow.update { st ->
            val p = st.preview
            if (p != null && p.sessionId == sessionId) {
                st.copy(preview = p.copy(isPreparingShare = true))
            } else st
        }

        ioExec.execute {
            runCatching {
                val existingFile: File? = when (val b = cur.body) {
                    is PreviewBodyState.VideoReady -> b.file.takeIf { it.exists() }
                    is PreviewBodyState.PdfReady -> b.file.takeIf { it.exists() }
                    is PreviewBodyState.OtherReady -> b.file?.takeIf { it.exists() }
                    else -> null
                }
                val shareFile = existingFile ?: run {
                    runCatching {
                        HybridClient.downloadPcFileToCache(this, cfg, cur.root, cur.entry).first
                    }.getOrElse { err ->
                        val imgBody = cur.body as? PreviewBodyState.ImageReady ?: throw err
                        val dir = File(cacheDir, "pc_preview_cache").apply { mkdirs() }
                        val safeBase = cur.entry.name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "preview" }
                        val fallback = File(dir, "${UUID.randomUUID()}_${safeBase}.jpg")
                        FileOutputStream(fallback).use { fos ->
                            imgBody.bitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                        }
                        fallback
                    }
                }
                if (cur.body is PreviewBodyState.OtherReady && existingFile == null) {
                    mainHandler.post {
                        stateFlow.update { st ->
                            val p = st.preview
                            if (p != null && p.sessionId == sessionId) {
                                st.copy(preview = p.copy(body = PreviewBodyState.OtherReady(shareFile, cur.body.route)))
                            } else st
                        }
                    }
                }
                val ext = shareFile.extension.lowercase(Locale.US)
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", shareFile)
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, cur.entry.name)
                    clipData = ClipData.newRawUri(cur.entry.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }.onSuccess { sendIntent ->
                mainHandler.post {
                    stateFlow.update { st ->
                        val p = st.preview
                        if (p != null && p.sessionId == sessionId) {
                            st.copy(preview = p.copy(isPreparingShare = false))
                        } else st
                    }
                    startActivity(Intent.createChooser(sendIntent, "Share ${cur.entry.name}"))
                }
            }.onFailure { err ->
                mainHandler.post {
                    stateFlow.update { st ->
                        val p = st.preview
                        if (p != null && p.sessionId == sessionId) {
                            st.copy(preview = p.copy(isPreparingShare = false))
                        } else st
                    }
                    Toast.makeText(this, "Share failed: ${err.message}", Toast.LENGTH_LONG).show()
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
    onNavigateBreadcrumb: (String, String) -> Unit,
    onGoUp: () -> Unit,
    onRefresh: () -> Unit,
    onUploadHere: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (String) -> Unit,
    onEntryClick: (PcFileEntry) -> Unit,
    onDirectDownload: (PcFileEntry) -> Unit,
    onCreateFolder: (String) -> Unit,
    onOpenOnPc: (PcFileEntry) -> Unit,
    onRenameEntry: (PcFileEntry, String) -> Unit,
    onDeleteEntry: (PcFileEntry) -> Unit,
    onToggleSelect: (PcFileEntry) -> Unit,
    onClearSelection: () -> Unit,
    onBatchDownload: () -> Unit,
    onBatchZip: () -> Unit,
    onBatchDelete: () -> Unit,
    loadThumb: suspend (String, PcFileEntry) -> Bitmap?,
    onRetryPreview: () -> Unit,
    onPreviewDownload: () -> Unit,
    onPreviewShare: () -> Unit,
    onDismissPreview: () -> Unit,
    onCleanupTempFile: (File) -> Unit,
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

    val isThisPc = state.root == "this_pc"
    val breadcrumbs = remember(state.root, state.currentPath, state.drives, state.quickAccess) {
        ThisPcParser.buildBreadcrumbs(state.root, state.currentPath, state.drives, state.quickAccess)
    }

    BackHandler(enabled = state.preview != null || state.selectedPaths.isNotEmpty() || !isThisPc) {
        when {
            state.preview != null -> onDismissPreview()
            state.selectedPaths.isNotEmpty() -> onClearSelection()
            else -> onGoUp()
        }
    }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<PcFileEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<PcFileEntry?>(null) }
    var confirmBatchDelete by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                    NensIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                    )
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
                    if (!isThisPc) {
                        NensIconButton(
                            icon = Icons.Rounded.ArrowUpward,
                            contentDescription = "Up",
                            tint = NensColors.AccentCyan,
                            onClick = onGoUp,
                        )
                        NensIconButton(
                            icon = Icons.Rounded.UploadFile,
                            contentDescription = "Upload here",
                            tint = NensColors.AccentEmerald,
                            onClick = onUploadHere,
                        )
                        NensIconButton(
                            icon = Icons.Rounded.CreateNewFolder,
                            contentDescription = "New Folder",
                            tint = NensColors.AccentCyan,
                            onClick = { showNewFolderDialog = true },
                        )
                    }
                    NensIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Refresh",
                        tint = NensColors.AccentCyan,
                        onClick = onRefresh,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            // Clickable OLED Breadcrumb Navigation (This PC > D: > Folder > ...)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                breadcrumbs.forEachIndexed { idx, crumb ->
                    val isLast = idx == breadcrumbs.lastIndex
                    NensPillChip(
                        label = crumb.label,
                        selected = isLast,
                        accent = if (idx == 0) NensColors.AccentCyan else NensColors.AccentEmerald,
                        onClick = { onNavigateBreadcrumb(crumb.root, crumb.relPath) },
                    )
                    if (!isLast) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = NensColors.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            if (state.uploadingLabel != null) {
                Spacer(Modifier.height(8.dp))
                NensCard(
                    containerColor = NensColors.CardSurfaceHi,
                    cornerRadius = 16.dp,
                    borderColor = NensColors.AccentEmerald.copy(alpha = 0.28f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = state.uploadingLabel,
                        color = NensColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    val prog = state.uploadProgress
                    if (prog != null) {
                        LinearProgressIndicator(
                            progress = { prog },
                            color = NensColors.AccentEmerald,
                            trackColor = NensColors.CardPressed,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp)),
                        )
                    } else {
                        LinearProgressIndicator(
                            color = NensColors.AccentEmerald,
                            trackColor = NensColors.CardPressed,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp)),
                        )
                    }
                }
            }

            if (!isThisPc) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = NensColors.CardSurface,
                    border = BorderStroke(0.5.dp, NensColors.HairlineRim),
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
            }

            Spacer(Modifier.height(10.dp))
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.weight(1f),
            ) {
                when {
                    isThisPc -> {
                        ThisPcEntryContent(
                            isRefreshing = state.isRefreshing,
                            drives = state.drives,
                            quickAccess = state.quickAccess,
                            onOpenRoot = onSwitchRoot,
                        )
                    }
                    state.protectedFolderMessage != null -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            NensCard(
                                containerColor = NensColors.CardSurface,
                                cornerRadius = 24.dp,
                                borderColor = NensColors.AccentAmber.copy(alpha = 0.30f),
                                contentPadding = PaddingValues(20.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(NensColors.AccentAmber.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = NensColors.AccentAmber,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Protected system folder",
                                            color = NensColors.TextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = state.protectedFolderMessage,
                                            color = NensColors.TextSecondary,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    onClick = onGoUp,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NensColors.CardSurfaceHi,
                                        contentColor = NensColors.AccentCyan,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Go Back", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    state.isRefreshing && state.rawEntries.isEmpty() -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 18.dp),
                        ) {
                            items(7) {
                                NensShimmerBox(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(70.dp),
                                    cornerRadius = 18.dp,
                                )
                            }
                        }
                    }
                    visibleEntries.isEmpty() && !state.isRefreshing -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (state.searchQuery.isNotBlank()) "No matching files." else "Folder is empty.",
                                color = NensColors.TextSecondary,
                                fontSize = 14.sp,
                            )
                        }
                    }
                    else -> {
                        val multiMode = state.selectedPaths.isNotEmpty()
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = if (multiMode) 90.dp else 18.dp),
                        ) {
                            items(
                                items = visibleEntries,
                                key = { "${state.root}:${it.relPath}" },
                            ) { entry ->
                                PcFileRowCard(
                                    root = state.root,
                                    entry = entry,
                                    multiSelectMode = multiMode,
                                    isSelected = entry.relPath in state.selectedPaths,
                                    modifier = Modifier.animateItem(),
                                    loadThumb = loadThumb,
                                    onClick = { onEntryClick(entry) },
                                    onLongClick = { onToggleSelect(entry) },
                                    onDownloadClick = { onDirectDownload(entry) },
                                    onOpenOnPc = { onOpenOnPc(entry) },
                                    onRename = { renameTarget = entry },
                                    onDelete = { deleteTarget = entry },
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = state.selectedPaths.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    shape = RoundedCornerShape(22.dp),
                    color = NensColors.CardElevated,
                    border = BorderStroke(0.5.dp, NensColors.HairlineStrong),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "${state.selectedPaths.size} sel",
                            style = TabularStyle,
                            color = NensColors.AccentCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        NensPillChip(
                            label = "Download",
                            selected = true,
                            accent = NensColors.AccentCyan,
                            onClick = { if (!state.batchBusy) onBatchDownload() },
                        )
                        NensPillChip(
                            label = "ZIP on PC",
                            selected = true,
                            accent = NensColors.AccentEmerald,
                            onClick = { if (!state.batchBusy) onBatchZip() },
                        )
                        NensPillChip(
                            label = "Delete",
                            selected = true,
                            accent = NensColors.AccentRose,
                            onClick = { if (!state.batchBusy) confirmBatchDelete = true },
                        )
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = onClearSelection, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear selection", tint = NensColors.TextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = state.preview != null,
            enter = MotionSpecs.modalEnter(),
            exit = MotionSpecs.modalExit(),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(10f),
        ) {
            state.preview?.let { previewState ->
                PcFileQuickPreviewModal(
                    preview = previewState,
                    onRetry = onRetryPreview,
                    onDownload = onPreviewDownload,
                    onShare = onPreviewShare,
                    onDismiss = onDismissPreview,
                    onCleanupTempFile = onCleanupTempFile,
                )
            }
        }

        if (showNewFolderDialog) {
            val activeLabel = breadcrumbs.drop(1).joinToString("/") { it.label }.ifBlank { state.root }
            PcFileNameInputDialog(
                title = "New Folder",
                subtitle = "Create inside $activeLabel",
                initialValue = "",
                placeholder = "Folder name",
                confirmLabel = "Create",
                onConfirm = { name ->
                    showNewFolderDialog = false
                    onCreateFolder(name)
                },
                onDismiss = { showNewFolderDialog = false },
            )
        }

        renameTarget?.let { target ->
            PcFileNameInputDialog(
                title = "Rename",
                subtitle = target.name,
                initialValue = target.name,
                placeholder = "New name",
                confirmLabel = "Rename",
                onConfirm = { newName ->
                    renameTarget = null
                    onRenameEntry(target, newName)
                },
                onDismiss = { renameTarget = null },
            )
        }

        deleteTarget?.let { target ->
            NensConfirmSheet(
                title = "Move to Recycle Bin",
                message = "Move '${target.name}' to the Windows Recycle Bin on ${state.pcName}?",
                confirmLabel = "Delete",
                destructive = true,
                onConfirm = { onDeleteEntry(target) },
                onDismiss = { deleteTarget = null },
            )
        }

        if (confirmBatchDelete) {
            NensConfirmSheet(
                title = "Batch Delete to Recycle Bin",
                message = "Move ${state.selectedPaths.size} selected item(s) to the Windows Recycle Bin on ${state.pcName}?",
                confirmLabel = "Delete ${state.selectedPaths.size}",
                destructive = true,
                onConfirm = onBatchDelete,
                onDismiss = { confirmBatchDelete = false },
            )
        }
    }
}

@Composable
private fun ThisPcEntryContent(
    isRefreshing: Boolean,
    drives: List<LogicalDriveInfo>,
    quickAccess: List<QuickAccessShortcut>,
    onOpenRoot: (String) -> Unit,
) {
    if (isRefreshing && drives.isEmpty() && quickAccess.isEmpty()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(4) {
                NensShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp),
                    cornerRadius = 20.dp,
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item(key = "drives_hdr") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 2.dp, start = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Computer,
                    contentDescription = null,
                    tint = NensColors.AccentCyan,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Drives & Partitions",
                    color = NensColors.TextSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        if (drives.isEmpty()) {
            item(key = "drives_empty") {
                NensCard(
                    containerColor = NensColors.CardSurface,
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Text(
                        text = "Update Nens on Windows to v1.7.0+ to browse all mounted drives. Quick Access folders remain available below.",
                        color = NensColors.TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        } else {
            items(drives, key = { it.rootId }) { drive ->
                val frac = drive.usedFraction()
                val barColor = when {
                    frac >= 0.92f -> NensColors.AccentRose
                    frac >= 0.80f -> NensColors.AccentAmber
                    else -> NensColors.AccentCyan
                }
                val icon = when (drive.driveType.lowercase(Locale.US)) {
                    "removable" -> Icons.Rounded.Usb
                    "network" -> Icons.Rounded.CloudQueue
                    "cdrom" -> Icons.Rounded.Album
                    else -> Icons.Rounded.Storage
                }
                val rowInt = remember(drive.rootId) { MutableInteractionSource() }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = NensColors.CardSurface,
                    border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                    modifier = Modifier
                        .fillMaxWidth()
                        .nensTactilePress(rowInt, pressedScale = 0.98f)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(
                            interactionSource = rowInt,
                            indication = null,
                            onClick = { onOpenRoot(drive.rootId) },
                        ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(barColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = drive.label,
                                tint = barColor,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${drive.label} (${drive.letter})",
                                    color = NensColors.TextPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = drive.driveType.replaceFirstChar { it.uppercaseChar() },
                                    color = barColor,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            if (drive.totalBytes > 0L) {
                                Spacer(Modifier.height(7.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(NensColors.CardPressed),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac.coerceAtLeast(0.02f))
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(barColor),
                                    )
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = drive.storageSummary(),
                                style = TabularStyle,
                                color = NensColors.TextSecondary,
                                fontSize = 11.5.sp,
                            )
                        }
                    }
                }
            }
        }

        if (quickAccess.isNotEmpty()) {
            item(key = "qa_hdr") {
                Text(
                    text = "Quick Access",
                    color = NensColors.TextSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                )
            }
            val rows = quickAccess.chunked(2)
            items(rows.size, key = { "qa_row_$it" }) { rowIdx ->
                val pair = rows[rowIdx]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { sc ->
                        val (qIcon, qAccent) = when (sc.id.lowercase(Locale.US)) {
                            "desktop" -> Icons.Rounded.Computer to NensColors.AccentCyan
                            "downloads" -> Icons.Rounded.Download to NensColors.AccentEmerald
                            "documents" -> Icons.Rounded.Description to NensColors.AccentAmber
                            "pictures" -> Icons.Rounded.PhotoLibrary to NensColors.AccentViolet
                            "user_profile" -> Icons.Rounded.Person to NensColors.AccentRose
                            else -> Icons.Rounded.FolderShared to NensColors.AccentCyan
                        }
                        val qInt = remember(sc.id) { MutableInteractionSource() }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = NensColors.CardSurface,
                            border = BorderStroke(0.5.dp, NensColors.HairlineRim),
                            modifier = Modifier
                                .weight(1f)
                                .nensTactilePress(qInt, enabled = sc.exists, pressedScale = 0.96f)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(
                                    enabled = sc.exists,
                                    interactionSource = qInt,
                                    indication = null,
                                    onClick = { onOpenRoot(sc.id) },
                                ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(qAccent.copy(alpha = if (sc.exists) 0.15f else 0.06f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = qIcon,
                                        contentDescription = sc.label,
                                        tint = if (sc.exists) qAccent else NensColors.TextMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Text(
                                    text = sc.label,
                                    color = if (sc.exists) NensColors.TextPrimary else NensColors.TextMuted,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PcFileNameInputDialog(
    title: String,
    subtitle: String,
    initialValue: String,
    placeholder: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    val dialogScale = remember { Animatable(0.92f) }
    val dialogAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { dialogScale.animateTo(1f, MotionSpecs.ModalSpring) }
        launch { dialogAlpha.animateTo(1f, tween(180)) }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.graphicsLayer {
                val s = dialogScale.value
                scaleX = s
                scaleY = s
                alpha = dialogAlpha.value
            },
            shape = RoundedCornerShape(26.dp),
            color = NensColors.CardElevated,
            border = BorderStroke(0.5.dp, NensColors.HairlineStrong),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = title,
                    color = NensColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = subtitle,
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text(placeholder, color = NensColors.TextMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NensColors.AccentCyan,
                        unfocusedBorderColor = NensColors.HairlineStrong,
                        focusedTextColor = NensColors.TextPrimary,
                        unfocusedTextColor = NensColors.TextPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val cancelInt = remember { MutableInteractionSource() }
                    val confirmInt = remember { MutableInteractionSource() }
                    Button(
                        onClick = onDismiss,
                        interactionSource = cancelInt,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .nensTactilePress(cancelInt),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.CardSurfaceHi,
                            contentColor = NensColors.TextPrimary,
                        ),
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { onConfirm(text.trim()) },
                        enabled = text.isNotBlank(),
                        interactionSource = confirmInt,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .nensTactilePress(confirmInt, enabled = text.isNotBlank()),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NensColors.AccentCyan,
                            contentColor = NensColors.OledBlack,
                        ),
                    ) {
                        Text(confirmLabel, fontWeight = FontWeight.Bold)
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
    multiSelectMode: Boolean,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    loadThumb: suspend (String, PcFileEntry) -> Bitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onOpenOnPc: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var thumb by remember(root, entry.relPath, entry.modifiedSec) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(root, entry.relPath, entry.modifiedSec) { mutableStateOf(!entry.isDir) }
    var menuExpanded by remember { mutableStateOf(false) }
    val kind = remember(entry.ext) { classifyPreviewKind(entry.ext) }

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
        modifier = modifier,
        cornerRadius = 18.dp,
        borderColor = if (isSelected) NensColors.AccentCyan.copy(alpha = 0.55f) else NensColors.HairlineRim,
        containerColor = if (isSelected) NensColors.AccentCyan.copy(alpha = 0.10f) else NensColors.CardSurface,
        contentPadding = PaddingValues(12.dp),
        onClick = onClick,
        onLongClick = onLongClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (multiSelectMode) {
                Icon(
                    imageVector = if (isSelected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                    contentDescription = if (isSelected) "Selected" else "Not selected",
                    tint = if (isSelected) NensColors.AccentCyan else NensColors.TextMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (entry.isDir) NensColors.AccentCyan.copy(alpha = 0.14f) else NensColors.CardSurfaceHi),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    thumb != null -> {
                        Image(
                            bitmap = thumb!!.asImageBitmap(),
                            contentDescription = entry.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (kind == PreviewFileKind.VIDEO) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.68f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Video",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        } else if (kind == PreviewFileKind.PDF) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(2.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(NensColors.AccentRose.copy(alpha = 0.92f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = "PDF",
                                    color = Color.White,
                                    fontSize = 7.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }
                    }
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!entry.isDir) {
                    NensIconButton(
                        icon = Icons.Rounded.Download,
                        contentDescription = "Download ${entry.name}",
                        tint = NensColors.AccentCyan,
                        iconSize = 18.dp,
                        cornerRadius = 12.dp,
                        onClick = onDownloadClick,
                    )
                }
                Box {
                    NensIconButton(
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = "More actions for ${entry.name}",
                        tint = NensColors.TextSecondary,
                        iconSize = 18.dp,
                        cornerRadius = 12.dp,
                        onClick = { menuExpanded = true },
                    )
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = NensColors.CardSurfaceHi,
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open on PC", color = NensColors.TextPrimary) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = NensColors.AccentCyan,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenOnPc()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Rename", color = NensColors.TextPrimary) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = NensColors.TextPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete to Recycle Bin", color = NensColors.AccentRose) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = NensColors.AccentRose,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PcFileQuickPreviewModal(
    preview: QuickPreviewState,
    onRetry: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    onCleanupTempFile: (File) -> Unit,
) {
    val entry = preview.entry
    val subtitle = remember(preview.body, entry.size) {
        val sz = NetworkHelper.formatBytes(entry.size)
        when (val b = preview.body) {
            is PreviewBodyState.ImageReady -> "$sz · ${b.bitmap.width}×${b.bitmap.height} · via ${b.route}"
            is PreviewBodyState.VideoReady -> "$sz · Video · via ${b.route}"
            is PreviewBodyState.PdfReady -> "$sz · PDF · via ${b.route}"
            is PreviewBodyState.OtherReady -> "$sz · ${entry.ext.uppercase().ifBlank { "FILE" }}"
            else -> sz
        }
    }

    val scope = rememberCoroutineScope()
    val dragOffsetY = remember(preview.sessionId) { Animatable(0f) }
    val enterScale = remember(preview.sessionId) { Animatable(0.90f) }
    val enterAlpha = remember(preview.sessionId) { Animatable(0f) }
    LaunchedEffect(preview.sessionId) {
        launch { enterScale.animateTo(1f, MotionSpecs.ModalSpring) }
        launch { enterAlpha.animateTo(1f, tween(180)) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NensColors.OledBlack.copy(alpha = (1f - (dragOffsetY.value / 720f).coerceIn(0f, 0.5f))))
            .graphicsLayer {
                val dy = dragOffsetY.value
                val prog = (dy / 640f).coerceIn(0f, 1f)
                val s = enterScale.value * (1f - prog * 0.08f)
                translationY = dy
                scaleX = s
                scaleY = s
                alpha = enterAlpha.value * (1f - prog * 0.45f)
            }
            .pointerInput(preview.sessionId) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (dragOffsetY.value > 180f) {
                                dragOffsetY.animateTo(620f, tween(150))
                                onDismiss()
                            } else {
                                dragOffsetY.animateTo(0f, MotionSpecs.ModalSpring)
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            dragOffsetY.animateTo(0f, MotionSpecs.ModalSpring)
                        }
                    },
                    onVerticalDrag = { change, dragAmount ->
                        val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                        if (next > 0f || dragAmount > 0f) {
                            change.consume()
                            scope.launch { dragOffsetY.snapTo(next) }
                        }
                    },
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.20f)),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    color = NensColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = TabularStyle,
                    color = NensColors.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            NensIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Close preview",
                tint = NensColors.TextPrimary,
                iconSize = 20.dp,
                onClick = onDismiss,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (val body = preview.body) {
                is PreviewBodyState.Loading -> PreviewLoadingCard(body)
                is PreviewBodyState.Error -> PreviewErrorCard(body.message, onRetry)
                is PreviewBodyState.ImageReady -> ZoomableImagePreview(bitmap = body.bitmap)
                is PreviewBodyState.VideoReady -> InlineVideoPreview(
                    file = body.file,
                    onCleanupFile = onCleanupTempFile,
                )
                is PreviewBodyState.PdfReady -> InlinePdfPreview(
                    file = body.file,
                    onCleanupFile = onCleanupTempFile,
                )
                is PreviewBodyState.OtherReady -> OtherFileInfoCard(
                    root = preview.root,
                    entry = entry,
                )
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            shape = RoundedCornerShape(22.dp),
            color = NensColors.CardSurface,
            border = BorderStroke(0.5.dp, NensColors.HairlineRim),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val dlInt = remember { MutableInteractionSource() }
                val shInt = remember { MutableInteractionSource() }
                val clInt = remember { MutableInteractionSource() }
                Button(
                    onClick = onDownload,
                    enabled = !preview.isDownloadingToDevice,
                    interactionSource = dlInt,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .nensTactilePress(dlInt, enabled = !preview.isDownloadingToDevice),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NensColors.AccentEmerald,
                        contentColor = NensColors.OledBlack,
                    ),
                ) {
                    if (preview.isDownloadingToDevice) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = NensColors.OledBlack,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Download", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                Button(
                    onClick = onShare,
                    enabled = !preview.isPreparingShare,
                    interactionSource = shInt,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .nensTactilePress(shInt, enabled = !preview.isPreparingShare),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NensColors.AccentCyan,
                        contentColor = NensColors.OledBlack,
                    ),
                ) {
                    if (preview.isPreparingShare) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = NensColors.OledBlack,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Share", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                Button(
                    onClick = onDismiss,
                    interactionSource = clInt,
                    modifier = Modifier
                        .height(44.dp)
                        .nensTactilePress(clInt),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NensColors.CardSurfaceHi,
                        contentColor = NensColors.TextPrimary,
                    ),
                ) {
                    Text("Close", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PreviewLoadingCard(loading: PreviewBodyState.Loading) {
    NensCard(
        modifier = Modifier.fillMaxWidth(0.86f),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(
                color = NensColors.AccentCyan,
                strokeWidth = 3.dp,
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = loading.label,
                color = NensColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (loading.totalBytes > 0L) {
                val frac = (loading.progressBytes.toFloat() / loading.totalBytes.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { frac },
                    color = NensColors.AccentCyan,
                    trackColor = NensColors.CardSurfaceHi,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                )
                Text(
                    text = "${NetworkHelper.formatBytes(loading.progressBytes)} / ${NetworkHelper.formatBytes(loading.totalBytes)}",
                    style = TabularStyle,
                    color = NensColors.TextSecondary,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun PreviewErrorCard(
    message: String,
    onRetry: () -> Unit,
) {
    NensCard(
        modifier = Modifier.fillMaxWidth(0.86f),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Unable to preview file",
                color = NensColors.AccentRose,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = message,
                color = NensColors.TextSecondary,
                fontSize = 12.5.sp,
            )
            NensPillChip(
                label = "Retry",
                selected = true,
                accent = NensColors.AccentCyan,
                onClick = onRetry,
            )
        }
    }
}

@Composable
private fun ZoomableImagePreview(bitmap: Bitmap) {
    val scope = rememberCoroutineScope()
    val scaleAnim = remember(bitmap) { Animatable(1f) }
    var offsetX by remember(bitmap) { mutableFloatStateOf(0f) }
    var offsetY by remember(bitmap) { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(NensColors.OledBlack)
            .pointerInput(bitmap) {
                detectTapGestures(
                    onDoubleTap = {
                        scope.launch {
                            if (scaleAnim.value > 1.25f) {
                                offsetX = 0f
                                offsetY = 0f
                                scaleAnim.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 380f))
                            } else {
                                scaleAnim.animateTo(2.5f, spring(dampingRatio = 0.82f, stiffness = 380f))
                            }
                        }
                    },
                )
            }
            .pointerInput(bitmap) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scaleAnim.value * zoom).coerceIn(1f, 5f)
                    scope.launch { scaleAnim.snapTo(nextScale) }
                    if (nextScale > 1.01f) {
                        val maxX = ((nextScale - 1f) * size.width) / 2f
                        val maxY = ((nextScale - 1f) * size.height) / 2f
                        offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                        offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Image preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scaleAnim.value
                    scaleY = scaleAnim.value
                    translationX = offsetX
                    translationY = offsetY
                },
        )
        if (scaleAnim.value > 1.05f) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                shape = RoundedCornerShape(999.dp),
                color = NensColors.CardSurface.copy(alpha = 0.88f),
                border = BorderStroke(0.75.dp, NensColors.HairlineStrong),
            ) {
                Text(
                    text = "${(scaleAnim.value * 100f).roundToInt()}%",
                    style = TabularStyle,
                    color = NensColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun InlineVideoPreview(
    file: File,
    onCleanupFile: (File) -> Unit,
) {
    var mediaPlayer by remember(file) { mutableStateOf<MediaPlayer?>(null) }
    var activeSurface by remember(file) { mutableStateOf<Surface?>(null) }
    var isPrepared by remember(file) { mutableStateOf(false) }
    var isPlaying by remember(file) { mutableStateOf(false) }
    var isMuted by remember(file) { mutableStateOf(false) }
    var durationMs by remember(file) { mutableIntStateOf(0) }
    var positionMs by remember(file) { mutableIntStateOf(0) }
    var isSeeking by remember(file) { mutableStateOf(false) }
    var seekPreviewMs by remember(file) { mutableFloatStateOf(0f) }
    var aspectRatio by remember(file) { mutableFloatStateOf(16f / 9f) }
    var videoErr by remember(file) { mutableStateOf<String?>(null) }

    DisposableEffect(file) {
        onDispose {
            runCatching { mediaPlayer?.stop() }
            runCatching { mediaPlayer?.release() }
            mediaPlayer = null
            runCatching { activeSurface?.release() }
            activeSurface = null
            onCleanupFile(file)
        }
    }

    LaunchedEffect(file, isPrepared, isPlaying, isSeeking) {
        while (isPrepared && isPlaying) {
            if (!isSeeking) {
                val pos = runCatching { mediaPlayer?.currentPosition ?: 0 }.getOrDefault(0)
                positionMs = pos
            }
            delay(200L)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(NensColors.OledBlack),
            contentAlignment = Alignment.Center,
        ) {
            if (videoErr != null) {
                Text(
                    text = videoErr ?: "Unable to play video",
                    color = NensColors.AccentRose,
                    fontSize = 13.sp,
                )
            } else {
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio.coerceIn(0.35f, 3.0f)),
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                                    val surf = Surface(st)
                                    activeSurface = surf
                                    val mp = mediaPlayer ?: MediaPlayer().also { player ->
                                        mediaPlayer = player
                                        player.setOnPreparedListener { readyMp ->
                                            val vw = readyMp.videoWidth
                                            val vh = readyMp.videoHeight
                                            if (vw > 0 && vh > 0) {
                                                aspectRatio = vw.toFloat() / vh.toFloat()
                                            }
                                            durationMs = readyMp.duration.coerceAtLeast(0)
                                            isPrepared = true
                                            readyMp.setVolume(if (isMuted) 0f else 1f, if (isMuted) 0f else 1f)
                                            readyMp.start()
                                            isPlaying = true
                                        }
                                        player.setOnVideoSizeChangedListener { _, vw, vh ->
                                            if (vw > 0 && vh > 0) {
                                                aspectRatio = vw.toFloat() / vh.toFloat()
                                            }
                                        }
                                        player.setOnCompletionListener {
                                            isPlaying = false
                                            positionMs = durationMs
                                        }
                                        player.setOnErrorListener { _, what, extra ->
                                            isPrepared = false
                                            isPlaying = false
                                            videoErr = "Playback error ($what/$extra)"
                                            true
                                        }
                                        runCatching {
                                            player.setDataSource(file.absolutePath)
                                            player.setSurface(surf)
                                            player.prepareAsync()
                                        }.onFailure { err ->
                                            videoErr = err.message ?: "Cannot open video"
                                        }
                                    }
                                    runCatching { mp.setSurface(surf) }
                                }

                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}

                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    runCatching { mediaPlayer?.setSurface(null) }
                                    runCatching { activeSurface?.release() }
                                    activeSurface = null
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                            }
                        }
                    },
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = NensColors.CardSurface,
            border = BorderStroke(0.75.dp, NensColors.HairlineRim),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                val durFloat = durationMs.coerceAtLeast(1).toFloat()
                val shownPos = if (isSeeking) seekPreviewMs else positionMs.toFloat().coerceIn(0f, durFloat)
                Slider(
                    value = shownPos,
                    onValueChange = { v ->
                        isSeeking = true
                        seekPreviewMs = v
                    },
                    onValueChangeFinished = {
                        val target = seekPreviewMs.roundToInt().coerceIn(0, durationMs.coerceAtLeast(0))
                        runCatching { mediaPlayer?.seekTo(target) }
                        positionMs = target
                        isSeeking = false
                    },
                    valueRange = 0f..durFloat,
                    enabled = isPrepared,
                    colors = SliderDefaults.colors(
                        thumbColor = NensColors.AccentCyan,
                        activeTrackColor = NensColors.AccentCyan,
                        inactiveTrackColor = NensColors.CardSurfaceHi,
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = NensColors.AccentCyan.copy(alpha = 0.16f),
                            border = BorderStroke(0.75.dp, NensColors.AccentCyan.copy(alpha = 0.4f)),
                        ) {
                            IconButton(
                                onClick = {
                                    val mp = mediaPlayer ?: return@IconButton
                                    if (!isPrepared) return@IconButton
                                    if (isPlaying) {
                                        runCatching { mp.pause() }
                                        isPlaying = false
                                    } else {
                                        if (durationMs > 0 && positionMs >= durationMs - 200) {
                                            runCatching { mp.seekTo(0) }
                                            positionMs = 0
                                        }
                                        runCatching { mp.start() }
                                        isPlaying = true
                                    }
                                },
                                modifier = Modifier.size(38.dp),
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = NensColors.AccentCyan,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Text(
                            text = "${formatDurationMs(shownPos.roundToInt())} / ${formatDurationMs(durationMs)}",
                            style = TabularStyle,
                            color = NensColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }

                    IconButton(
                        onClick = {
                            val nextMuted = !isMuted
                            isMuted = nextMuted
                            runCatching {
                                mediaPlayer?.setVolume(if (nextMuted) 0f else 1f, if (nextMuted) 0f else 1f)
                            }
                        },
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (isMuted) "Unmute" else "Mute",
                            tint = if (isMuted) NensColors.TextMuted else NensColors.TextPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }
    }
}

private class PdfRenderSession(
    val pfd: ParcelFileDescriptor,
    val renderer: PdfRenderer,
    val pageCount: Int,
    val mutex: Mutex = Mutex(),
    val pageCache: LruCache<Int, Bitmap> = object : LruCache<Int, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    },
) {
    @Volatile
    var closed: Boolean = false
}

@Composable
private fun InlinePdfPreview(
    file: File,
    onCleanupFile: (File) -> Unit,
) {
    var session by remember(file) { mutableStateOf<PdfRenderSession?>(null) }
    var openError by remember(file) { mutableStateOf<String?>(null) }

    LaunchedEffect(file) {
        val opened = withContext(Dispatchers.IO) {
            runCatching {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                PdfRenderSession(pfd = pfd, renderer = renderer, pageCount = renderer.pageCount.coerceAtLeast(0))
            }
        }
        opened.onSuccess { s ->
            if (s.pageCount == 0) {
                runCatching { s.renderer.close() }
                runCatching { s.pfd.close() }
                openError = "PDF has no renderable pages"
            } else {
                session = s
            }
        }.onFailure { err ->
            openError = err.message ?: "Unable to render PDF"
        }
    }

    DisposableEffect(file) {
        onDispose {
            val s = session
            if (s != null) {
                s.closed = true
                s.pageCache.evictAll()
                runCatching { s.renderer.close() }
                runCatching { s.pfd.close() }
            }
            session = null
            onCleanupFile(file)
        }
    }

    when {
        openError != null -> Text(
            text = openError ?: "PDF error",
            color = NensColors.AccentRose,
            fontSize = 13.sp,
        )
        session == null -> CircularProgressIndicator(color = NensColors.AccentCyan)
        else -> {
            val activeSession = session!!
            val pagerState = rememberPagerState(pageCount = { activeSession.pageCount })
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .background(NensColors.CardSurface),
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { pageIndex ->
                    PdfPageView(
                        session = activeSession,
                        pageIndex = pageIndex,
                    )
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = NensColors.OledBlack.copy(alpha = 0.84f),
                    border = BorderStroke(0.75.dp, NensColors.HairlineStrong),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureAsPdf,
                            contentDescription = null,
                            tint = NensColors.AccentRose,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Page ${pagerState.currentPage + 1} / ${activeSession.pageCount}",
                            style = TabularStyle,
                            color = NensColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageView(
    session: PdfRenderSession,
    pageIndex: Int,
) {
    var pageBmp by remember(session, pageIndex) {
        mutableStateOf(session.pageCache.get(pageIndex))
    }

    LaunchedEffect(session, pageIndex) {
        if (pageBmp != null) return@LaunchedEffect
        val rendered = withContext(Dispatchers.IO) {
            session.mutex.withLock {
                if (session.closed) return@withLock null
                session.pageCache.get(pageIndex)?.let { return@withLock it }
                runCatching {
                    session.renderer.openPage(pageIndex).use { page ->
                        val targetW = 1240
                        val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val targetH = (targetW * aspect).roundToInt().coerceIn(200, 2400)
                        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(AndroidColor.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        session.pageCache.put(pageIndex, bmp)
                        bmp
                    }
                }.getOrNull()
            }
        }
        if (rendered != null) {
            pageBmp = rendered
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (pageBmp != null) {
            Image(
                bitmap = pageBmp!!.asImageBitmap(),
                contentDescription = "PDF page ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp)),
            )
        } else {
            NensShimmerBox(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .aspectRatio(0.77f),
                cornerRadius = 12.dp,
            )
        }
    }
}

@Composable
private fun OtherFileInfoCard(
    root: String,
    entry: PcFileEntry,
) {
    val ext = entry.ext.uppercase().ifBlank { "FILE" }
    val mime = remember(entry.ext) {
        MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(entry.ext.lowercase(Locale.US))
            ?: "application/octet-stream"
    }
    val dateText = remember(entry.modifiedSec) {
        if (entry.modifiedSec > 0L) {
            SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()).format(Date(entry.modifiedSec * 1000L))
        } else {
            "Unknown"
        }
    }
    val rootLabel = if (root == "desktop") "Desktop" else "Downloads"

    NensCard(
        modifier = Modifier.fillMaxWidth(0.92f),
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(NensColors.AccentCyan.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (ext == "TXT" || ext == "MD" || ext == "JSON") Icons.Rounded.Description else Icons.AutoMirrored.Rounded.InsertDriveFile,
                        contentDescription = ext,
                        tint = NensColors.AccentCyan,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        color = NensColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "$ext · $mime",
                        color = NensColors.TextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            FileMetaRow(label = "Size", value = NetworkHelper.formatBytes(entry.size))
            FileMetaRow(label = "Modified", value = dateText)
            FileMetaRow(label = "PC Path", value = "/$rootLabel/${entry.relPath}")
        }
    }
}

@Composable
private fun FileMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = NensColors.TextMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = TabularStyle,
            color = NensColors.TextPrimary,
            fontSize = 12.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatDurationMs(ms: Int): String {
    val totalSecs = (ms.coerceAtLeast(0) / 1000)
    val hrs = totalSecs / 3600
    val mins = (totalSecs % 3600) / 60
    val secs = totalSecs % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}
