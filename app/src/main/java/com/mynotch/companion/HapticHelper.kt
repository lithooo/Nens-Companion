package com.mynotch.companion

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Layered haptic feedback helper providing distinct tactile signatures for light taps,
 * Drag-Lock engagement (double-tick), and pinch-zoom boundary detents.
 */
object HapticHelper {
    private fun vibrator(ctx: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun tap(view: View) {
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            HapticFeedbackConstants.KEYBOARD_TAP
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(flag)
    }

    fun dragLockEngage(view: View) {
        val v = vibrator(view.context)
        if (v != null && v.hasVibrator()) {
            val eff = VibrationEffect.createWaveform(
                longArrayOf(0L, 14L, 38L, 22L),
                intArrayOf(0, 150, 0, 235),
                -1,
            )
            v.vibrate(eff)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    fun zoomBoundary(view: View) {
        val v = vibrator(view.context)
        if (v != null && v.hasVibrator()) {
            val eff = VibrationEffect.createOneShot(18L, 180)
            v.vibrate(eff)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }
}
