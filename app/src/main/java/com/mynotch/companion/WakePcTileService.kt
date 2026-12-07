package com.mynotch.companion

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.util.concurrent.Executors

class WakePcTileService : TileService() {
    private val exec = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        super.onStartListening()
        val cfg = Prefs.getPairedPc(this)
        val hasMac = cfg != null && cfg.pcMac.isNotBlank()
        qsTile?.apply {
            state = if (hasMac) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "Wake PC"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = when {
                    cfg == null -> "Unpaired"
                    !hasMac -> "No MAC"
                    else -> cfg.pcName
                }
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val cfg = Prefs.getPairedPc(this)
        if (cfg == null || cfg.pcMac.isBlank()) {
            qsTile?.let { t ->
                t.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    t.subtitle = if (cfg == null) "Unpaired" else "No MAC"
                }
                t.updateTile()
            }
            return
        }
        if (NetworkHelper.isCellularOnly(this)) {
            qsTile?.let { t ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    t.subtitle = "Needs Wi-Fi"
                }
                t.updateTile()
            }
            return
        }
        exec.execute {
            val ok = WakeOnLanHelper.sendMagicPacket(cfg.pcMac).isSuccess
            mainHandler.post {
                qsTile?.let { t ->
                    t.state = Tile.STATE_ACTIVE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        t.subtitle = if (ok) "Magic packet sent" else "WoL failed"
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
