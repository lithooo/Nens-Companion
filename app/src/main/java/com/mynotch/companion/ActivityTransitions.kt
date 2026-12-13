package com.mynotch.companion

import android.app.Activity
import android.content.Intent
import android.os.Build

/**
 * Symmetric iOS-grade open/close transition helpers across all secondary Nens Companion activities.
 */
fun Activity.registerNensActivityTransitions() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_OPEN,
            R.anim.nens_activity_open_enter,
            R.anim.nens_activity_open_exit,
        )
        overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_CLOSE,
            R.anim.nens_activity_close_enter,
            R.anim.nens_activity_close_exit,
        )
    }
}

fun Activity.applyNensOpenTransition() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        @Suppress("DEPRECATION")
        overridePendingTransition(
            R.anim.nens_activity_open_enter,
            R.anim.nens_activity_open_exit,
        )
    }
}

fun Activity.applyNensCloseTransition() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        @Suppress("DEPRECATION")
        overridePendingTransition(
            R.anim.nens_activity_close_enter,
            R.anim.nens_activity_close_exit,
        )
    }
}

fun Activity.startActivityWithNensTransition(intent: Intent) {
    startActivity(intent)
    applyNensOpenTransition()
}
