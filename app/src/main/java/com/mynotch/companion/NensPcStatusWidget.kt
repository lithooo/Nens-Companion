package com.mynotch.companion

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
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
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class NensPcStatusWidget : GlanceAppWidget() {

    companion object {
        private const val PREF_NAME = "nens_pc_status_widget"
        private const val KEY_PC_NAME = "pc_name"
        private const val KEY_ONLINE = "online"
        private const val KEY_ROUTE = "route"
        private const val KEY_CPU_PCT = "cpu_pct"
        private const val KEY_RAM_PCT = "ram_pct"
        private const val KEY_BATTERY_PCT = "battery_pct"
        private const val KEY_HAS_BATTERY = "has_battery"
        private const val KEY_CHARGING = "charging"

        val ACTION_KEY = ActionParameters.Key<String>("pc_action")
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun updateCacheAndRefresh(
            ctx: Context,
            pcName: String,
            isOnline: Boolean,
            routeLabel: String,
            cpuPct: Float? = null,
            ramPct: Float? = null,
            batteryPct: Int? = null,
            hasBattery: Boolean? = null,
            batteryCharging: Boolean? = null,
        ) {
            val appCtx = ctx.applicationContext
            scope.launch {
                val sp = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                val ed = sp.edit()
                    .putString(KEY_PC_NAME, pcName)
                    .putBoolean(KEY_ONLINE, isOnline)
                    .putString(KEY_ROUTE, routeLabel)
                if (cpuPct != null) ed.putFloat(KEY_CPU_PCT, cpuPct)
                if (ramPct != null) ed.putFloat(KEY_RAM_PCT, ramPct)
                if (batteryPct != null) ed.putInt(KEY_BATTERY_PCT, batteryPct)
                if (hasBattery != null) ed.putBoolean(KEY_HAS_BATTERY, hasBattery)
                if (batteryCharging != null) ed.putBoolean(KEY_CHARGING, batteryCharging)
                ed.apply()

                runCatching {
                    val mgr = GlanceAppWidgetManager(appCtx)
                    val ids = mgr.getGlanceIds(NensPcStatusWidget::class.java)
                    ids.forEach { gid -> NensPcStatusWidget().update(appCtx, gid) }
                }
            }
        }
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val cfg = Prefs.getPairedPc(context)
        val pcName = sp.getString(KEY_PC_NAME, null)?.takeIf { it.isNotBlank() } ?: cfg?.pcName ?: "Nens PC"
        val isOnline = sp.getBoolean(KEY_ONLINE, false)
        val route = sp.getString(KEY_ROUTE, "") ?: ""
        val cpuPct = sp.getFloat(KEY_CPU_PCT, -1f)
        val ramPct = sp.getFloat(KEY_RAM_PCT, -1f)
        val batPct = sp.getInt(KEY_BATTERY_PCT, -1)
        val hasBattery = sp.getBoolean(KEY_HAS_BATTERY, false)
        val charging = sp.getBoolean(KEY_CHARGING, false)

        provideContent {
            PcStatusWidgetContent(
                isPaired = cfg != null,
                pcName = pcName,
                isOnline = isOnline,
                route = route,
                cpuPct = cpuPct,
                ramPct = ramPct,
                batteryPct = batPct,
                hasBattery = hasBattery,
                charging = charging,
            )
        }
    }
}

class NensPcStatusWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NensPcStatusWidget()
}

class PcStatusActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val act = parameters[NensPcStatusWidget.ACTION_KEY] ?: return
        val cfg = Prefs.getPairedPc(context) ?: return
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                HybridClient.sendPcRemoteAction(cfg, act)
                true
            }.getOrDefault(false)
        }
        withContext(Dispatchers.Main) {
            Toast.makeText(
                context,
                if (ok) "Sent '$act' to ${cfg.pcName} ✓" else "Could not reach ${cfg.pcName}",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun PcStatusWidgetContent(
    isPaired: Boolean,
    pcName: String,
    isOnline: Boolean,
    route: String,
    cpuPct: Float,
    ramPct: Float,
    batteryPct: Int,
    hasBattery: Boolean,
    charging: Boolean,
) {
    val bgCard = ColorProvider(Color(0xFF111114))
    val pillBg = ColorProvider(Color(0xFF1A1A1F))
    val primary = ColorProvider(Color(0xFFF8FAFC))
    val secondary = ColorProvider(Color(0xFF94A3B8))
    val emerald = ColorProvider(Color(0xFF34D399))
    val rose = ColorProvider(Color(0xFFF87171))
    val cyan = ColorProvider(Color(0xFF38BDF8))
    val amber = ColorProvider(Color(0xFFFBBF24))

    val dotColor = when {
        !isPaired -> amber
        isOnline -> emerald
        else -> rose
    }
    val statusText = when {
        !isPaired -> "Tap to Pair"
        isOnline -> route.removePrefix("Connected · ").ifBlank { "Online" }
        else -> "Offline"
    }
    val statsParts = buildList {
        if (cpuPct >= 0f) add("CPU ${cpuPct.roundToInt()}%")
        if (ramPct >= 0f) add("RAM ${ramPct.roundToInt()}%")
        if (hasBattery && batteryPct >= 0) {
            add(if (charging) "Bat $batteryPct%⚡" else "Bat $batteryPct%")
        }
    }
    val statsLine = when {
        !isPaired -> "Open Nens Companion to pair your PC"
        statsParts.isNotEmpty() -> statsParts.joinToString(" · ")
        isOnline -> "Connected & ready"
        else -> "Tap Trackpad or Wake from app"
    }

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Color(0xFF000000)))
            .padding(4.dp),
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(bgCard)
                .cornerRadius(22.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(8.dp)
                        .background(dotColor)
                        .cornerRadius(4.dp),
                ) {}
                Spacer(GlanceModifier.width(7.dp))
                Text(
                    text = pcName,
                    style = TextStyle(
                        color = primary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
                Text(
                    text = statusText,
                    style = TextStyle(
                        color = dotColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }

            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = statsLine,
                style = TextStyle(
                    color = secondary,
                    fontSize = 11.5.sp,
                ),
                maxLines = 1,
            )

            Spacer(GlanceModifier.defaultWeight())

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(34.dp)
                        .background(pillBg)
                        .cornerRadius(12.dp)
                        .clickable(actionStartActivity<ClipboardPushActivity>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Send Clip",
                        style = TextStyle(color = cyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                }
                Spacer(GlanceModifier.width(6.dp))
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(34.dp)
                        .background(pillBg)
                        .cornerRadius(12.dp)
                        .clickable(
                            actionRunCallback<PcStatusActionCallback>(
                                actionParametersOf(NensPcStatusWidget.ACTION_KEY to "lock")
                            )
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Lock PC",
                        style = TextStyle(color = amber, fontSize = 11.5.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                }
                Spacer(GlanceModifier.width(6.dp))
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(34.dp)
                        .background(pillBg)
                        .cornerRadius(12.dp)
                        .clickable(actionStartActivity<TrackpadActivity>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Trackpad",
                        style = TextStyle(color = emerald, fontSize = 11.5.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
