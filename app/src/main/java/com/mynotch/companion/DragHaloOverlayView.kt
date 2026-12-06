package com.mynotch.companion

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * Non-intercepting overlay rendering a glowing Cyan halo directly beneath the active finger
 * while Double-Tap-Hold Drag-Lock is engaged on the Trackpad.
 */
class DragHaloOverlayView(context: Context) : View(context) {
    init {
        isClickable = false
        isFocusable = false
    }

    private var active = false
    private var fingerX = 0f
    private var fingerY = 0f
    private var glowAlpha = 0f
    private var anim: ValueAnimator? = null

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * resources.displayMetrics.density
    }

    fun setHalo(isActive: Boolean, x: Float, y: Float) {
        fingerX = x
        fingerY = y
        if (isActive != active) {
            active = isActive
            animateGlow(if (isActive) 1f else 0f)
        }
        invalidate()
    }

    private fun animateGlow(target: Float) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(glowAlpha, target).apply {
            duration = 140L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                glowAlpha = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (glowAlpha <= 0.01f) return
        val d = resources.displayMetrics.density
        val radius = 56f * d
        val coreAlpha = (145f * glowAlpha).toInt().coerceIn(0, 255)
        val midAlpha = (72f * glowAlpha).toInt().coerceIn(0, 255)
        haloPaint.shader = RadialGradient(
            fingerX,
            fingerY,
            radius,
            intArrayOf(
                Color.argb(coreAlpha, 56, 189, 248),
                Color.argb(midAlpha, 56, 189, 248),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(fingerX, fingerY, radius, haloPaint)

        ringPaint.color = Color.argb((220f * glowAlpha).toInt().coerceIn(0, 255), 125, 211, 252)
        canvas.drawCircle(fingerX, fingerY, 22f * d, ringPaint)
    }
}
