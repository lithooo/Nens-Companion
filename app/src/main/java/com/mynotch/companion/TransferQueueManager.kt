package com.mynotch.companion

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

enum class QueuedTransferStatus {
    QUEUED,
    UPLOADING,
    WAITING_RETRY,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class QueuedTransferItem(
    val id: String,
    val uriString: String,
    val fileName: String,
    val totalBytes: Long,
    val bytesSent: Long,
    val routeLabel: String,
    val status: QueuedTransferStatus,
    val attempts: Int,
    val errorMsg: String?,
)

/**
 * Manages outbound Phone -> PC file transfers with live progress tracking,
 * cancellation, backoff retry, and automatic wake-up on Wi-Fi <-> 4G/Tailscale switches.
 */
object TransferQueueManager {
    private const val MAX_ATTEMPTS = 4

    private val _items = MutableStateFlow<List<QueuedTransferItem>>(emptyList())
    val items: StateFlow<List<QueuedTransferItem>> = _items.asStateFlow()

    private val workerExec = Executors.newSingleThreadExecutor()
    private val retryScheduler = Executors.newSingleThreadScheduledExecutor()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val socketRefs = ConcurrentHashMap<String, AtomicReference<Socket?>>()
    private val continuityTargets = ConcurrentHashMap<String, String>()
    private val chunkStates = ConcurrentHashMap<String, ChunkResumeState>()
    private val workerActive = AtomicBoolean(false)

    @Volatile
    private var appCtx: Context? = null

    fun enqueueUris(
        ctx: Context,
        uris: List<Uri>,
        continuityTarget: String? = null,
    ) {
        if (uris.isEmpty()) return
        val app = ctx.applicationContext
        appCtx = app

        val newItems = uris.map { uri ->
            runCatching {
                app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val (name, size) = HybridClient.resolveUriMeta(app, uri)
            val id = UUID.randomUUID().toString()
            cancelFlags[id] = AtomicBoolean(false)
            socketRefs[id] = AtomicReference(null)
            if (size > HybridClient.CHUNKED_UPLOAD_THRESHOLD_BYTES) {
                chunkStates[id] = ChunkResumeState(uploadId = id.replace("-", "").take(32))
            }
            if (!continuityTarget.isNullOrBlank()) {
                continuityTargets[id] = continuityTarget
            }
            NensLog.i("Queue", "Enqueued $name ($size B) id=${id.take(8)}")
            QueuedTransferItem(
                id = id,
                uriString = uri.toString(),
                fileName = name,
                totalBytes = size.coerceAtLeast(0L),
                bytesSent = 0L,
                routeLabel = "Queued",
                status = QueuedTransferStatus.QUEUED,
                attempts = 0,
                errorMsg = null,
            )
        }
        _items.update { cur -> cur + newItems }
        kickWorker()
    }

    fun cancel(id: String) {
        cancelFlags[id]?.set(true)
        runCatching { socketRefs[id]?.getAndSet(null)?.close() }
        chunkStates.remove(id)
        NensLog.i("Queue", "Cancelled transfer id=${id.take(8)}")
        updateItem(id) { item ->
            if (item.status == QueuedTransferStatus.COMPLETED) item
            else item.copy(status = QueuedTransferStatus.CANCELLED, errorMsg = "Cancelled")
        }
    }

    fun retry(ctx: Context, id: String) {
        appCtx = ctx.applicationContext
        cancelFlags.getOrPut(id) { AtomicBoolean(false) }.set(false)
        val confirmed = chunkStates[id]?.totalConfirmedBytes() ?: 0L
        NensLog.i("Queue", "Manual retry id=${id.take(8)} resumingFrom=$confirmed B")
        updateItem(id) { item ->
            item.copy(
                status = QueuedTransferStatus.QUEUED,
                attempts = 0,
                bytesSent = confirmed,
                routeLabel = if (confirmed > 0L) "Resuming..." else "Queued",
                errorMsg = null,
            )
        }
        kickWorker()
    }

    fun clearFinished() {
        val removedIds = mutableListOf<String>()
        _items.update { list ->
            val kept = ArrayList<QueuedTransferItem>(list.size)
            for (it in list) {
                val finished = it.status == QueuedTransferStatus.COMPLETED ||
                    it.status == QueuedTransferStatus.CANCELLED ||
                    it.status == QueuedTransferStatus.FAILED
                if (finished) {
                    removedIds.add(it.id)
                } else {
                    kept.add(it)
                }
            }
            kept
        }
        removedIds.forEach { id ->
            cancelFlags.remove(id)
            socketRefs.remove(id)
            continuityTargets.remove(id)
            chunkStates.remove(id)
        }
    }

    fun onNetworkChanged(ctx: Context) {
        appCtx = ctx.applicationContext
        var wokeAny = false
        _items.update { list ->
            list.map { item ->
                if (item.status == QueuedTransferStatus.WAITING_RETRY && cancelFlags[item.id]?.get() != true) {
                    wokeAny = true
                    item.copy(
                        status = QueuedTransferStatus.QUEUED,
                        routeLabel = "Reconnecting...",
                        errorMsg = null,
                    )
                } else {
                    item
                }
            }
        }
        if (wokeAny) {
            NensLog.i("Queue", "Network changed — waking waiting transfers")
            kickWorker()
        }
    }

    private fun kickWorker() {
        if (!workerActive.compareAndSet(false, true)) return
        workerExec.execute {
            try {
                while (true) {
                    val next = _items.value.firstOrNull { it.status == QueuedTransferStatus.QUEUED } ?: break
                    val ctx = appCtx ?: break
                    processItem(ctx, next.id)
                }
            } finally {
                workerActive.set(false)
                if (_items.value.any { it.status == QueuedTransferStatus.QUEUED }) {
                    kickWorker()
                }
            }
        }
    }

    private fun processItem(ctx: Context, id: String) {
        val snap = _items.value.firstOrNull { it.id == id } ?: return
        val cancelFlag = cancelFlags.getOrPut(id) { AtomicBoolean(false) }
        val sockRef = socketRefs.getOrPut(id) { AtomicReference(null) }
        if (cancelFlag.get()) {
            updateItem(id) { it.copy(status = QueuedTransferStatus.CANCELLED, errorMsg = "Cancelled") }
            return
        }

        val cfg = Prefs.getPairedPc(ctx)
        if (cfg == null) {
            updateItem(id) { it.copy(status = QueuedTransferStatus.FAILED, errorMsg = "Pair your PC first") }
            return
        }

        val attemptNum = snap.attempts + 1
        val resumeState = chunkStates[id]
        val initialSent = resumeState?.totalConfirmedBytes() ?: 0L
        updateItem(id) {
            it.copy(
                status = QueuedTransferStatus.UPLOADING,
                attempts = attemptNum,
                bytesSent = initialSent,
                routeLabel = if (initialSent > 0L) "Resuming..." else "Connecting...",
                errorMsg = null,
            )
        }

        try {
            val target = continuityTargets[id]
            val rec = HybridClient.sendUriToPc(
                ctx = ctx,
                cfg = cfg,
                uri = Uri.parse(snap.uriString),
                continuityTarget = target,
                onProgress = { sent, total, route ->
                    updateItem(id) { cur ->
                        if (cur.status == QueuedTransferStatus.CANCELLED) cur
                        else cur.copy(
                            bytesSent = maxOf(sent, resumeState?.totalConfirmedBytes() ?: 0L),
                            totalBytes = maxOf(cur.totalBytes, total),
                            routeLabel = route,
                        )
                    }
                },
                cancelFlag = cancelFlag,
                activeSocketRef = sockRef,
                resumeState = resumeState,
            )
            chunkStates.remove(id)
            updateItem(id) { cur ->
                cur.copy(
                    bytesSent = rec.bytes,
                    totalBytes = maxOf(cur.totalBytes, rec.bytes),
                    routeLabel = rec.route,
                    status = QueuedTransferStatus.COMPLETED,
                    errorMsg = null,
                )
            }
            ctx.sendBroadcast(Intent(MyNotchReceiverService.ACTION_BROADCAST_STATE).setPackage(ctx.packageName))
        } catch (_: CancellationException) {
            chunkStates.remove(id)
            updateItem(id) { it.copy(status = QueuedTransferStatus.CANCELLED, errorMsg = "Cancelled") }
        } catch (t: Throwable) {
            if (cancelFlag.get()) {
                chunkStates.remove(id)
                updateItem(id) { it.copy(status = QueuedTransferStatus.CANCELLED, errorMsg = "Cancelled") }
                return
            }
            val confirmedSoFar = resumeState?.totalConfirmedBytes() ?: 0L
            NensLog.w("Queue", "Transfer ${snap.fileName} attempt $attemptNum/$MAX_ATTEMPTS failed (confirmed=$confirmedSoFar B)", t)
            if (attemptNum < MAX_ATTEMPTS) {
                val delayMs = when (attemptNum) {
                    1 -> 2_000L
                    2 -> 5_000L
                    else -> 10_000L
                }
                updateItem(id) {
                    it.copy(
                        status = QueuedTransferStatus.WAITING_RETRY,
                        bytesSent = confirmedSoFar,
                        routeLabel = "Retry ${attemptNum + 1}/$MAX_ATTEMPTS in ${delayMs / 1000L}s",
                        errorMsg = t.message ?: "Network interrupted",
                    )
                }
                retryScheduler.schedule({
                    if (cancelFlag.get()) return@schedule
                    var promoted = false
                    updateItem(id) { cur ->
                        if (cur.status == QueuedTransferStatus.WAITING_RETRY) {
                            promoted = true
                            cur.copy(status = QueuedTransferStatus.QUEUED, errorMsg = null)
                        } else {
                            cur
                        }
                    }
                    if (promoted) kickWorker()
                }, delayMs, TimeUnit.MILLISECONDS)
            } else {
                updateItem(id) {
                    it.copy(
                        status = QueuedTransferStatus.FAILED,
                        routeLabel = "Failed",
                        errorMsg = t.message ?: "Transfer failed",
                    )
                }
            }
        }
    }

    private fun updateItem(id: String, transform: (QueuedTransferItem) -> QueuedTransferItem) {
        _items.update { list ->
            list.map { item -> if (item.id == id) transform(item) else item }
        }
    }
}
