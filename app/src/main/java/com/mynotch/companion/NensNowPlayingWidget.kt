package com.mynotch.companion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class NensNowPlayingWidget : GlanceAppWidget() {

    companion object {
        private const val PREF_NAME = "nens_now_playing_widget"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_PC_NAME = "pc_name"
        private const val KEY_PLAYING = "playing"
        private const val KEY_HAS_MEDIA = "has_media"
        private const val KEY_ONLINE = "online"
        private const val ART_FILE_NAME = "nens_widget_art.jpg"

        val ACTION_KEY = ActionParameters.Key<String>("media_action")
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun updateCacheAndRefresh(
            ctx: Context,
            title: String,
            artist: String,
            isPlaying: Boolean,
            hasMedia: Boolean,
            pcName: String,
            isOnline: Boolean,
            albumArt: Bitmap? = null,
            updateArtFile: Boolean = albumArt != null,
        ) {
            val appCtx = ctx.applicationContext
            scope.launch {
                saveCacheAndRefreshSync(
                    ctx = appCtx,
                    title = title,
                    artist = artist,
                    isPlaying = isPlaying,
                    hasMedia = hasMedia,
                    pcName = pcName,
                    isOnline = isOnline,
                    albumArt = albumArt,
                    updateArtFile = updateArtFile,
                )
            }
        }

        suspend fun saveCacheAndRefreshSync(
            ctx: Context,
            title: String,
            artist: String,
            isPlaying: Boolean,
            hasMedia: Boolean,
            pcName: String,
            isOnline: Boolean,
            albumArt: Bitmap? = null,
            updateArtFile: Boolean = true,
        ) {
            val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            sp.edit()
                .putString(KEY_TITLE, title)
                .putString(KEY_ARTIST, artist)
                .putString(KEY_PC_NAME, pcName)
                .putBoolean(KEY_PLAYING, isPlaying)
                .putBoolean(KEY_HAS_MEDIA, hasMedia)
                .putBoolean(KEY_ONLINE, isOnline)
                .apply()

            val artFile = File(ctx.cacheDir, ART_FILE_NAME)
            if (updateArtFile) {
                runCatching {
                    if (albumArt != null && hasMedia) {
                        val scaled = if (albumArt.width > 240 || albumArt.height > 240) {
                            Bitmap.createScaledBitmap(albumArt, 200, 200, true)
                        } else {
                            albumArt
                        }
                        FileOutputStream(artFile).use { fos ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                        }
                        if (scaled !== albumArt) scaled.recycle()
                    } else if (!hasMedia && artFile.exists()) {
                        artFile.delete()
                    }
                }
            }

            runCatching {
                val mgr = GlanceAppWidgetManager(ctx)
                val ids = mgr.getGlanceIds(NensNowPlayingWidget::class.java)
                ids.forEach { gid -> NensNowPlayingWidget().update(ctx, gid) }
            }
        }
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val cfg = Prefs.getPairedPc(context)
        val pcName = sp.getString(KEY_PC_NAME, null)?.takeIf { it.isNotBlank() } ?: cfg?.pcName ?: "PC"
        val hasMedia = sp.getBoolean(KEY_HAS_MEDIA, false)
        val isOnline = sp.getBoolean(KEY_ONLINE, false)
        val isPlaying = sp.getBoolean(KEY_PLAYING, false)
        val title = sp.getString(KEY_TITLE, "").orEmpty()
        val artist = sp.getString(KEY_ARTIST, "").orEmpty()
        val artBmp = if (hasMedia) {
            runCatching {
                val f = File(context.cacheDir, ART_FILE_NAME)
                if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
            }.getOrNull()
        } else {
            null
        }

        provideContent {
            NowPlayingWidgetContent(
                isPaired = cfg != null,
                isOnline = isOnline,
                hasMedia = hasMedia,
                isPlaying = isPlaying,
                title = title,
                artist = artist,
                pcName = pcName,
                albumArt = artBmp,
            )
        }
    }
}

class NensNowPlayingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NensNowPlayingWidget()
}

class NowPlayingActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val act = parameters[NensNowPlayingWidget.ACTION_KEY] ?: return
        val cfg = Prefs.getPairedPc(context) ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                HybridClient.sendPcRemoteAction(cfg, act)
                delay(140L)
                val st = HybridClient.fetchPcRemoteStatus(context, cfg)
                MyNotchReceiverService.syncMediaStatusFromUi(st)
                val activeSess = st.sessions.firstOrNull { it.isActive } ?: st.sessions.firstOrNull()
                val title = activeSess?.title?.takeIf { it.isNotBlank() } ?: st.trackTitle
                val artist = activeSess?.artist?.takeIf { it.isNotBlank() } ?: st.trackArtist
                val hasMedia = st.hasMedia || activeSess != null
                val playing = activeSess?.isPlaying ?: st.isPlaying
                val art = if (hasMedia) {
                    HybridClient.fetchAlbumArt(context, cfg, activeSess?.sessionId.orEmpty())
                } else {
                    null
                }
                NensNowPlayingWidget.saveCacheAndRefreshSync(
                    ctx = context,
                    title = title,
                    artist = artist,
                    isPlaying = playing,
                    hasMedia = hasMedia,
                    pcName = st.pcName,
                    isOnline = true,
                    albumArt = art,
                    updateArtFile = true,
                )
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun NowPlayingWidgetContent(
    isPaired: Boolean,
    isOnline: Boolean,
    hasMedia: Boolean,
    isPlaying: Boolean,
    title: String,
    artist: String,
    pcName: String,
    albumArt: Bitmap?,
) {
    val bgCard = ColorProvider(Color(0xFF121214))
    val tileSurface = ColorProvider(Color(0xFF1A1A1D))
    val primary = ColorProvider(Color(0xFFF8FAFC))
    val secondary = ColorProvider(Color(0xFF94A3B8))
    val cyan = ColorProvider(Color(0xFF38BDF8))
    val emerald = ColorProvider(Color(0xFF34D399))
    val amber = ColorProvider(Color(0xFFFBBF24))

    val displayTitle = when {
        !isPaired -> "Nens Now Playing"
        hasMedia && title.isNotBlank() -> title
        isOnline -> "Nothing Playing"
        else -> "$pcName · Offline"
    }
    val displaySub = when {
        !isPaired -> "Tap to pair your PC"
        hasMedia && artist.isNotBlank() -> "$artist · $pcName"
        isOnline -> "Connected · $pcName"
        else -> "Open Nens or use Wake PC"
    }

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Color(0xFF000000)))
            .padding(4.dp),
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(bgCard)
                .cornerRadius(22.dp)
                .padding(12.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .size(56.dp)
                    .background(tileSurface)
                    .cornerRadius(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (albumArt != null) {
                    Image(
                        provider = ImageProvider(albumArt),
                        contentDescription = "Album Art",
                        contentScale = ContentScale.Crop,
                        modifier = GlanceModifier
                            .size(56.dp)
                            .cornerRadius(16.dp),
                    )
                } else {
                    Image(
                        provider = ImageProvider(R.drawable.ic_nens_music),
                        contentDescription = "Media",
                        modifier = GlanceModifier.size(28.dp),
                    )
                }
            }

            Spacer(GlanceModifier.width(12.dp))

            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayTitle,
                    style = TextStyle(
                        color = primary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = displaySub,
                    style = TextStyle(
                        color = when {
                            !isPaired -> amber
                            isOnline && hasMedia -> emerald
                            else -> secondary
                        },
                        fontSize = 11.5.sp,
                    ),
                    maxLines = 1,
                )
            }

            if (isPaired) {
                Spacer(GlanceModifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = GlanceModifier
                            .size(34.dp)
                            .background(tileSurface)
                            .cornerRadius(17.dp)
                            .clickable(
                                actionRunCallback<NowPlayingActionCallback>(
                                    actionParametersOf(NensNowPlayingWidget.ACTION_KEY to "prev")
                                )
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_nens_prev),
                            contentDescription = "Previous",
                            modifier = GlanceModifier.size(18.dp),
                        )
                    }
                    Spacer(GlanceModifier.width(6.dp))
                    Box(
                        modifier = GlanceModifier
                            .size(38.dp)
                            .background(cyan)
                            .cornerRadius(19.dp)
                            .clickable(
                                actionRunCallback<NowPlayingActionCallback>(
                                    actionParametersOf(NensNowPlayingWidget.ACTION_KEY to "play_pause")
                                )
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            provider = ImageProvider(if (isPlaying) R.drawable.ic_nens_pause else R.drawable.ic_nens_play),
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            modifier = GlanceModifier.size(20.dp),
                        )
                    }
                    Spacer(GlanceModifier.width(6.dp))
                    Box(
                        modifier = GlanceModifier
                            .size(34.dp)
                            .background(tileSurface)
                            .cornerRadius(17.dp)
                            .clickable(
                                actionRunCallback<NowPlayingActionCallback>(
                                    actionParametersOf(NensNowPlayingWidget.ACTION_KEY to "next")
                                )
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_nens_next),
                            contentDescription = "Next",
                            modifier = GlanceModifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
