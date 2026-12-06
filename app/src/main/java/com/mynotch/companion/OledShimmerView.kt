package com.mynotch.companion

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * Pure OLED skeleton shimmer (#141418 -> #24242B -> #141418) for asynchronous loading placeholders.
 */
class OledShimmerView(
    context: Context,
    private val cornerRadiusDp: Float = 12f,
) : View(context) {

    private var phase = 0f
    private var anim: ValueAnimator? = null
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141418")
        style = Paint.Style.FILL
    }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rect = RectF()
    private val colors = intArrayOf(
        Color.TRANSPARENT,
        Color.parseColor("#24242B"),
        Color.TRANSPARENT,
    )
    private val positions = floatArrayOf(0f, 0.5f, 1f)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startShimmer()
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isAttachedToWindow) {
            startShimmer()
        } else if (visibility != VISIBLE) {
            anim?.cancel()
            anim = null
        }
    }

    private fun startShimmer() {
        if (anim?.isRunning == true) return
        anim = ValueAnimator.ofFloat(-0.45f, 1.45f).apply {
            duration = 1150L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 1f || h <= 1f) return
        val rad = cornerRadiusDp * resources.displayMetrics.density
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, rad, rad, basePaint)

        val sx = w * phase
        val bandW = w * 0.65f
        sheenPaint.shader = LinearGradient(
            sx,
            0f,
            sx + bandW,
            h,
            colors,
            positions,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(rect, rad, rad, sheenPaint)
    }
}
