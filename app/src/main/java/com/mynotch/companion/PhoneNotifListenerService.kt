package com.mynotch.companion

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Base64
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class PhoneNotifListenerService : NotificationListenerService() {
    data class ReplyHandle(
        val actionIntent: PendingIntent,
        val remoteInput: RemoteInput,
        val extras: Bundle?,
        val createdAtMs: Long,
    )

    companion object {
        private val replyHandles = ConcurrentHashMap<String, ReplyHandle>()

        @Volatile
        private var activeInstance: PhoneNotifListenerService? = null

        fun isGranted(ctx: Context): Boolean {
            val cn = ComponentName(ctx, PhoneNotifListenerService::class.java)
            val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners").orEmpty()
            return flat.split(':').any { ComponentName.unflattenFromString(it) == cn }
        }

        fun sendDirectReply(ctx: Context, replyKey: String, replyText: String): Boolean {
            val handle = replyHandles[replyKey] ?: return false
            if (replyText.isBlank()) return false
            return runCatching {
                val fillIn = Intent()
                handle.extras?.let { fillIn.putExtras(it) }
                val results = Bundle().apply {
                    putCharSequence(handle.remoteInput.resultKey, replyText)
                }
                RemoteInput.addResultsToIntent(arrayOf(handle.remoteInput), fillIn, results)
                handle.actionIntent.send(ctx, 0, fillIn)
                true
            }.getOrDefault(false)
        }

        fun dismissNotificationByKey(sbnKey: String): Boolean {
            val svc = activeInstance ?: return false
            if (sbnKey.isBlank()) return false
            return runCatching {
                svc.cancelNotification(sbnKey)
                true
            }.getOrDefault(false)
        }
    }

    private val sendExec = Executors.newSingleThreadExecutor()
    private var lastKey = ""
    private var lastSentMs = 0L

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this
    }

    private fun downscaleAndEncodeJpeg(bmp: Bitmap): String? {
        return runCatching {
            val w = bmp.width.coerceAtLeast(1)
            val h = bmp.height.coerceAtLeast(1)
            val maxDim = 480
            val scaled = if (w > maxDim || h > maxDim) {
                val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
                Bitmap.createScaledBitmap(
                    bmp,
                    (w * scale).toInt().coerceAtLeast(16),
                    (h * scale).toInt().coerceAtLeast(16),
                    true,
                )
            } else {
                bmp
            }
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            val bytes = baos.toByteArray()
            if (scaled !== bmp) scaled.recycle()
            if (bytes.isEmpty() || bytes.size > 240_000) null else Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun readBoundedUriBytes(uri: Uri, maxBytes: Int): ByteArray? {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { inp ->
                val baos = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes) return@use null
                    baos.write(buf, 0, n)
                }
                baos.toByteArray()
            }
        }.getOrNull()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notif = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == applicationContext.packageName) return
        if (!Prefs.isNotifForwardEnabled(this)) return
        val cfg = Prefs.getPairedPc(this) ?: return

        val flags = notif.flags
        val isCall = notif.category == android.app.Notification.CATEGORY_CALL
        if (!isCall && MyNotchReceiverService.pcFocusDndActive) return
        if ((flags and android.app.Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (!isCall && (flags and android.app.Notification.FLAG_ONGOING_EVENT) != 0) return
        if (pkg in Prefs.getMutedNotifPackages(this)) return

        val extras = notif.extras
        var title = extras?.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        var body = extras?.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val sbnKey = sbn.key.orEmpty()
        val groupKey = sbn.groupKey?.takeIf { it.isNotBlank() } ?: sbnKey.ifBlank { "$pkg:$title" }

        var messagesJson: JSONArray? = null
        var imageUriFromMsg: Uri? = null
        var audioUriFromMsg: Uri? = null
        var audioMimeFromMsg: String? = null

        val messagingStyle = runCatching {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notif)
        }.getOrNull()
        if (messagingStyle != null) {
            val convTitle = messagingStyle.conversationTitle?.toString()?.trim().orEmpty()
            if (convTitle.isNotEmpty()) {
                title = convTitle
            }
            val allMsgs = messagingStyle.messages
            if (allMsgs.isNotEmpty()) {
                val arr = JSONArray()
                val startIdx = (allMsgs.size - 6).coerceAtLeast(0)
                for (i in startIdx until allMsgs.size) {
                    val m = allMsgs[i]
                    val sender = m.person?.name?.toString()?.trim()?.ifBlank { title } ?: title
                    val txt = m.text?.toString()?.trim().orEmpty()
                    if (txt.isNotEmpty() || m.dataUri != null) {
                        arr.put(
                            JSONObject()
                                .put("sender", sender)
                                .put("text", txt.ifBlank { "[Media]" })
                                .put("ts", m.timestamp),
                        )
                    }
                    val mime = m.dataMimeType?.lowercase().orEmpty()
                    val uri = m.dataUri
                    if (uri != null) {
                        if (mime.startsWith("image/")) {
                            imageUriFromMsg = uri
                        } else if (mime.startsWith("audio/")) {
                            audioUriFromMsg = uri
                            audioMimeFromMsg = mime
                        }
                    }
                }
                if (arr.length() > 0) {
                    messagesJson = arr
                    if (body.isBlank()) {
                        val lastObj = arr.optJSONObject(arr.length() - 1)
                        val ls = lastObj?.optString("sender", "").orEmpty()
                        val lt = lastObj?.optString("text", "").orEmpty()
                        body = if (ls.isNotBlank() && ls != title) "$ls: $lt" else lt
                    }
                }
            }
        }

        if (title.isEmpty() && body.isEmpty() && !isCall) return

        val appName = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))

        var replyKey = ""
        var canReply = false
        val actions = notif.actions
        if (!isCall && actions != null) {
            outer@ for (act in actions) {
                val riList = act.remoteInputs ?: continue
                val ri = riList.firstOrNull() ?: continue
                val pi = act.actionIntent ?: continue
                replyKey = sbnKey.ifBlank { "$pkg:${System.currentTimeMillis()}" }
                replyHandles[replyKey] = ReplyHandle(pi, ri, act.extras, System.currentTimeMillis())
                if (replyHandles.size > 48) {
                    val oldest = replyHandles.entries.minByOrNull { it.value.createdAtMs }?.key
                    if (oldest != null) replyHandles.remove(oldest)
                }
                canReply = true
                break@outer
            }
        }

        val combinedLower = "$title $body".lowercase()
        var isVoiceNote = audioUriFromMsg != null ||
            combinedLower.contains("voice message") ||
            combinedLower.contains("voice note") ||
            combinedLower.contains("رسالة صوتية") ||
            combinedLower.contains("🎤") ||
            combinedLower.contains("🎙")
        var voiceNoteSecs: Int? = null
        if (isVoiceNote) {
            val match = Regex("""\b(\d{1,2}):(\d{2})\b""").find(combinedLower)
            if (match != null) {
                val mins = match.groupValues[1].toIntOrNull() ?: 0
                val secs = match.groupValues[2].toIntOrNull() ?: 0
                voiceNoteSecs = (mins * 60 + secs).coerceAtLeast(1)
            }
        }

        val extraBmp: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras?.getParcelable(android.app.Notification.EXTRA_PICTURE, Bitmap::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras?.getParcelable(android.app.Notification.EXTRA_PICTURE)
        }

        val dedup = "$pkg|$title|$body|$isCall|${messagesJson?.length() ?: 0}"
        val now = System.currentTimeMillis()
        if (dedup == lastKey && now - lastSentMs < 1500L) return
        lastKey = dedup
        lastSentMs = now

        sendExec.execute {
            runCatching {
                var imageB64: String? = null
                if (imageUriFromMsg != null) {
                    val imgBytes = readBoundedUriBytes(imageUriFromMsg!!, 4 * 1024 * 1024)
                    if (imgBytes != null) {
                        val bmp = BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size)
                        if (bmp != null) {
                            imageB64 = downscaleAndEncodeJpeg(bmp)
                            bmp.recycle()
                        }
                    }
                } else if (extraBmp != null && !extraBmp.isRecycled) {
                    imageB64 = downscaleAndEncodeJpeg(extraBmp)
                }

                var audioB64: String? = null
                var finalAudioMime: String? = null
                if (audioUriFromMsg != null) {
                    val aBytes = readBoundedUriBytes(audioUriFromMsg!!, 1_200_000)
                    if (aBytes != null && aBytes.isNotEmpty()) {
                        audioB64 = Base64.encodeToString(aBytes, Base64.NO_WRAP)
                        finalAudioMime = audioMimeFromMsg
                        isVoiceNote = true
                    }
                }

                HybridClient.sendPhoneNotificationToPc(
                    cfg = cfg,
                    appName = appName,
                    title = title,
                    bodyText = body,
                    isCall = isCall,
                    canReply = canReply,
                    replyKey = replyKey,
                    sbnKey = sbnKey,
                    groupKey = groupKey,
                    messagesJson = messagesJson,
                    imageB64 = imageB64,
                    audioB64 = audioB64,
                    audioMime = finalAudioMime,
                    isVoiceNote = isVoiceNote,
                    voiceNoteSecs = voiceNoteSecs,
                )
            }
        }
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        sendExec.shutdownNow()
        super.onDestroy()
    }
}
