package com.mynotch.companion

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.util.concurrent.Executors

class MediaToggleTileService : TileService() {
    private val exec = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        super.onStartListening()
        val cfg = Prefs.getPairedPc(this)
        qsTile?.apply {
            state = if (cfg != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "Play/Pause PC"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = cfg?.pcName ?: "Unpaired"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val cfg = Prefs.getPairedPc(this) ?: run {
            qsTile?.let { t ->
                t.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) t.subtitle = "Unpaired"
                t.updateTile()
            }
            return
        }
        exec.execute {
            val ok = runCatching { HybridClient.sendPcRemoteAction(cfg, "play_pause") }.isSuccess
            mainHandler.post {
                qsTile?.let { t ->
                    t.state = Tile.STATE_ACTIVE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        t.subtitle = if (ok) "Toggled" else "Offline"
                    }
                    t.updateTile()
                }
            }
        }
    }

    override fun onDestroy() {
        exec.shutdownNow()
        super.onDestroy()
    }
}
