package com.mynotch.companion.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Centralized 2026 iOS-grade spring & transition physics for Nens Companion.
 * Keeps every screen, modal, pill, odometer digit, and press response cohesive at 60/120Hz.
 */
object MotionSpecs {
    val SpatialSpring = spring<Float>(
        dampingRatio = 0.84f,
        stiffness = 380f,
    )

    val SpatialIntOffsetSpring = spring<IntOffset>(
        dampingRatio = 0.86f,
        stiffness = 410f,
    )

    val SpatialIntSizeSpring = spring<IntSize>(
        dampingRatio = 0.86f,
        stiffness = 400f,
    )

    val TabPillSpring = spring<Float>(
        dampingRatio = 0.78f,
        stiffness = 430f,
    )

    val IconMicroSpring = spring<Float>(
        dampingRatio = 0.56f,
        stiffness = 520f,
    )

    val ModalSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = 390f,
    )

    val PressSpring = spring<Float>(
        dampingRatio = 0.74f,
        stiffness = 520f,
    )

    val OdometerSpring = spring<IntOffset>(
        dampingRatio = 0.86f,
        stiffness = 480f,
    )

    fun modalEnter(): EnterTransition =
        fadeIn(animationSpec = tween(210)) + scaleIn(
            initialScale = 0.94f,
            animationSpec = ModalSpring,
        )

    fun modalExit(): ExitTransition =
        fadeOut(animationSpec = tween(170)) + scaleOut(
            targetScale = 0.94f,
            animationSpec = ModalSpring,
        )

    fun collapseEnter(): EnterTransition =
        fadeIn(animationSpec = tween(200)) + expandVertically(
            animationSpec = SpatialIntSizeSpring,
        )

    fun collapseExit(): ExitTransition =
        fadeOut(animationSpec = tween(160)) + shrinkVertically(
            animationSpec = SpatialIntSizeSpring,
        )
}

/**
 * Reusable tactile press compression (`0.95f` scale + spring release) rendered exclusively inside
 * `graphicsLayer` with deferred state reads to avoid per-frame recompositions.
 */
fun Modifier.nensTactilePress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.95f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (enabled && pressed) pressedScale else 1f,
        animationSpec = MotionSpecs.PressSpring,
        label = "tactilePressScale",
    )
    this.graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
    }
}
