package com.mynotch.companion.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.mynotch.companion.ui.theme.MotionSpecs
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.TabularStyle

/**
 * Rolling odometer numeric display with tabular figures (`tnum`) so live metrics,
 * timers, latency, and percentages roll smoothly without horizontal jitter.
 */
@Composable
fun OdometerText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = TabularStyle,
    color: Color = NensColors.TextPrimary,
    fontSize: TextUnit = 16.sp,
    fontWeight: FontWeight = FontWeight.Bold,
    letterSpacing: TextUnit = TextUnit.Unspecified,
) {
    val mergedStyle = style.copy(
        fontFeatureSettings = "tnum",
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        letterSpacing = letterSpacing,
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            text.forEachIndexed { index, ch ->
                if (ch.isDigit()) {
                    AnimatedContent(
                        targetState = ch,
                        transitionSpec = {
                            val dir = if (targetState >= initialState) -1 else 1
                            (slideInVertically(animationSpec = MotionSpecs.OdometerSpring) { h -> dir * (h / 2) } +
                                fadeIn(animationSpec = tween(110))) togetherWith
                                (slideOutVertically(animationSpec = MotionSpecs.OdometerSpring) { h -> -dir * (h / 2) } +
                                    fadeOut(animationSpec = tween(90)))
                        },
                        modifier = Modifier.clipToBounds(),
                        label = "odometerDigit_$index",
                    ) { digit ->
                        Text(
                            text = digit.toString(),
                            style = mergedStyle,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                } else {
                    Text(
                        text = ch.toString(),
                        style = mergedStyle,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
