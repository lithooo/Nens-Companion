package com.mynotch.companion.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynotch.companion.HapticHelper
import com.mynotch.companion.ui.theme.MotionSpecs
import com.mynotch.companion.ui.theme.NensColors
import com.mynotch.companion.ui.theme.nensTactilePress
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NensCard(
    modifier: Modifier = Modifier,
    containerColor: Color = NensColors.CardSurfaceHi,
    cornerRadius: Dp = 23.dp,
    borderColor: Color = NensColors.HairlineRim,
    borderBrush: Brush? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val resolvedBg by animateColorAsState(
        targetValue = if ((onClick != null || onLongClick != null) && pressed) NensColors.CardPressed else containerColor,
        animationSpec = tween(120),
        label = "cardBg",
    )
    val resolvedBorder = when {
        borderBrush != null -> BorderStroke(0.75.dp, borderBrush)
        borderColor == Color.Transparent -> null
        borderColor == NensColors.HairlineRim -> BorderStroke(0.75.dp, NensColors.SpecularRimBrush)
        else -> BorderStroke(
            0.75.dp,
            NensColors.accentSpecularRim(
                borderColor,
                topAlpha = (borderColor.alpha * 1.15f).coerceAtMost(0.55f),
                bottomAlpha = (borderColor.alpha * 0.35f).coerceAtLeast(0.05f),
            ),
        )
    }
    Surface(
        modifier = modifier
            .then(
                if (onClick != null || onLongClick != null) {
                    Modifier
                        .nensTactilePress(interactionSource = interactionSource, pressedScale = 0.96f)
                        .clip(shape)
                        .combinedClickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onClick?.invoke() },
                            onLongClick = onLongClick,
                        )
                } else {
                    Modifier.clip(shape)
                }
            ),
        shape = shape,
        color = resolvedBg,
        border = resolvedBorder,
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun NensIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconSize: Dp = 19.dp,
    containerColor: Color = NensColors.CardSurfaceHi,
    tint: Color = NensColors.TextPrimary,
    borderColor: Color = NensColors.HairlineRim,
    cornerRadius: Dp = 14.dp,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val bg by animateColorAsState(
        targetValue = if (pressed) NensColors.CardPressed else containerColor,
        animationSpec = tween(110),
        label = "iconBtnBg",
    )
    val resolvedBorder = when (borderColor) {
        Color.Transparent -> null
        NensColors.HairlineRim -> BorderStroke(0.75.dp, NensColors.SpecularRimBrush)
        else -> BorderStroke(0.75.dp, borderColor)
    }
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .size(size)
            .nensTactilePress(interactionSource = interactionSource, pressedScale = 0.92f)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = shape,
        color = bg,
        border = resolvedBorder,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
fun NensBentoButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    NensCard(
        modifier = modifier,
        containerColor = if (enabled) NensColors.CardSurfaceHi else NensColors.CardSurface.copy(alpha = 0.55f),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(15.dp),
        onClick = if (enabled) onClick else null,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accent.copy(alpha = if (enabled) 0.22f else 0.08f),
                            accent.copy(alpha = if (enabled) 0.10f else 0.04f),
                        )
                    )
                )
                .border(
                    width = 0.75.dp,
                    brush = NensColors.accentSpecularRim(accent),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (enabled) accent else NensColors.TextMuted,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            color = if (enabled) NensColors.TextPrimary else NensColors.TextMuted,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = NensColors.TextSecondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun NensCapsuleSlider(
    value: Int,
    onValueChangeLive: (Int) -> Unit,
    onValueCommit: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color = NensColors.AccentCyan,
    onDragStateChanged: (Boolean) -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    var isDragging by remember { mutableStateOf(false) }
    var localValue by remember { mutableIntStateOf(value.coerceIn(0, 100)) }
    val shownValue = if (isDragging) localValue else value.coerceIn(0, 100)

    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 18.dp else 10.dp,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "sliderHeight",
    )
    val animatedFill by animateFloatAsState(
        targetValue = shownValue / 100f,
        animationSpec = if (isDragging) tween(durationMillis = 16) else MotionSpecs.SpatialSpring,
        label = "sliderFill",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val widthF = size.width.toFloat().coerceAtLeast(1f)
                    fun toPct(px: Float): Int = ((px / widthF).coerceIn(0f, 1f) * 100f).roundToInt()

                    isDragging = true
                    onDragStateChanged(true)
                    var lastDetent = -1
                    var cur = toPct(down.position.x)
                    localValue = cur
                    onValueChangeLive(cur)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) {
                            break
                        }
                        if (change.positionChange() != Offset.Zero) {
                            change.consume()
                        }
                        val next = toPct(change.position.x)
                        if (next != cur) {
                            cur = next
                            localValue = cur
                            onValueChangeLive(cur)
                            val detent = when (cur) {
                                0, 25, 50, 75, 100 -> cur
                                else -> -1
                            }
                            if (detent >= 0 && detent != lastDetent) {
                                lastDetent = detent
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }

                    isDragging = false
                    onDragStateChanged(false)
                    onValueCommit(cur)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight),
        ) {
            val radius = size.height / 2f
            drawRoundRect(
                color = NensColors.CardSurfaceHi,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(radius, radius),
            )
            val fillW = (size.width * animatedFill.coerceIn(0f, 1f)).coerceAtLeast(if (shownValue > 0) size.height else 0f)
            if (fillW > 0f) {
                drawRoundRect(
                    color = if (enabled) accentColor else NensColors.TextMuted,
                    topLeft = Offset.Zero,
                    size = Size(fillW.coerceAtMost(size.width), size.height),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
        }
    }
}

/**
 * 2026 iOS Control-Center style thick pill slider (`48.dp`) with luminous OLED fill,
 * inline icon + label, rolling OdometerText percentage, haptic detents, and optional trailing control.
 */
@Composable
fun NensControlCenterSlider(
    value: Int,
    label: String,
    icon: ImageVector,
    onValueChangeLive: (Int) -> Unit,
    onValueCommit: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    muted: Boolean = false,
    accentColor: Color = NensColors.AccentCyan,
    onDragStateChanged: (Boolean) -> Unit = {},
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var isDragging by remember { mutableStateOf(false) }
    var localValue by remember { mutableIntStateOf(value.coerceIn(0, 100)) }
    val shownValue = if (isDragging) localValue else value.coerceIn(0, 100)
    val effectiveAccent = if (muted) NensColors.AccentRose else accentColor

    val animatedFill by animateFloatAsState(
        targetValue = (if (muted) 0f else shownValue / 100f).coerceIn(0f, 1f),
        animationSpec = if (isDragging) tween(durationMillis = 16) else MotionSpecs.SpatialSpring,
        label = "ccSliderFill",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isDragging) 0.985f else 1f,
        animationSpec = MotionSpecs.PressSpring,
        label = "ccSliderScale",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        shape = RoundedCornerShape(20.dp),
        color = NensColors.SurfaceRecessed,
        border = BorderStroke(
            width = 0.75.dp,
            brush = if (isDragging) NensColors.accentSpecularRim(effectiveAccent, 0.55f, 0.16f) else NensColors.SpecularRimBrush,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(20.dp))
                .pointerInput(enabled, isRtl) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        down.consume()
                        val widthF = size.width.toFloat().coerceAtLeast(1f)
                        fun toPct(px: Float): Int {
                            val raw = (px / widthF).coerceIn(0f, 1f)
                            val frac = if (isRtl) 1f - raw else raw
                            return (frac * 100f).roundToInt()
                        }

                        isDragging = true
                        onDragStateChanged(true)
                        var lastDetent = -1
                        var cur = toPct(down.position.x)
                        localValue = cur
                        onValueChangeLive(cur)

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                break
                            }
                            if (change.positionChange() != Offset.Zero) {
                                change.consume()
                            }
                            val next = toPct(change.position.x)
                            if (next != cur) {
                                cur = next
                                localValue = cur
                                onValueChangeLive(cur)
                                val detent = when (cur) {
                                    0, 25, 50, 75, 100 -> cur
                                    else -> -1
                                }
                                if (detent >= 0 && detent != lastDetent) {
                                    lastDetent = detent
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }

                        isDragging = false
                        onDragStateChanged(false)
                        onValueCommit(cur)
                    }
                },
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
            ) {
                val fillW = (size.width * animatedFill).coerceIn(0f, size.width)
                if (fillW > 1f) {
                    val leftX = if (isRtl) size.width - fillW else 0f
                    val brush = Brush.horizontalGradient(
                        colors = listOf(
                            effectiveAccent.copy(alpha = if (enabled) 0.22f else 0.10f),
                            effectiveAccent.copy(alpha = if (enabled) 0.42f else 0.16f),
                        ),
                        startX = leftX,
                        endX = leftX + fillW,
                    )
                    drawRect(
                        brush = brush,
                        topLeft = Offset(leftX, 0f),
                        size = Size(fillW, size.height),
                    )
                    val edgeX = if (isRtl) leftX else (leftX + fillW - 2f).coerceAtLeast(0f)
                    drawRect(
                        color = effectiveAccent.copy(alpha = if (enabled) 0.72f else 0.25f),
                        topLeft = Offset(edgeX, 0f),
                        size = Size(2.5f, size.height),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (enabled) effectiveAccent else NensColors.TextMuted,
                        modifier = Modifier.size(19.dp),
                    )
                    Text(
                        text = label,
                        color = if (enabled) NensColors.TextPrimary else NensColors.TextMuted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (muted) {
                        Text(
                            text = "Muted",
                            color = NensColors.AccentRose,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    } else {
                        OdometerText(
                            text = "$shownValue%",
                            color = if (enabled) NensColors.TextPrimary else NensColors.TextMuted,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    trailingContent?.invoke()
                }
            }
        }
    }
}

@Immutable
data class NensNavItem(
    val label: String,
    val icon: ImageVector,
)

@Composable
fun NensSpringBottomBar(
    items: List<NensNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(32.dp),
            color = NensColors.CardElevated.copy(alpha = 0.94f),
            border = BorderStroke(0.75.dp, NensColors.SpecularRimStrongBrush),
            shadowElevation = 22.dp,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp),
            ) {
                val count = items.size.coerceAtLeast(1)
                val slotWidth = maxWidth / count
                val slotWidthPx = with(density) { slotWidth.toPx() }
                val safeSelected = selectedIndex.coerceIn(0, count - 1)
                val targetX = if (isRtl) {
                    -slotWidthPx * safeSelected
                } else {
                    slotWidthPx * safeSelected
                }
                val indicatorXState = animateFloatAsState(
                    targetValue = targetX,
                    animationSpec = MotionSpecs.TabPillSpring,
                    label = "obsidianTabPillX",
                )

                // Sliding pure-obsidian indicator capsule (deferred graphicsLayer read)
                Box(
                    modifier = Modifier
                        .width(slotWidth)
                        .fillMaxHeight()
                        .graphicsLayer { translationX = indicatorXState.value }
                        .clip(RoundedCornerShape(27.dp))
                        .background(NensColors.CardPressed)
                        .border(
                            width = 0.75.dp,
                            brush = Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.02f))
                            ),
                            shape = RoundedCornerShape(27.dp),
                        ),
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    items.forEachIndexed { idx, item ->
                        val selected = idx == selectedIndex
                        val interactionSource = remember { MutableInteractionSource() }
                        val iconScale = remember { Animatable(1f) }
                        val iconTransY = remember { Animatable(0f) }
                        val iconRot = remember { Animatable(0f) }

                        LaunchedEffect(selected) {
                            if (selected) {
                                when (idx) {
                                    0 -> {
                                        // Home: buoyant upward roof lift + settle
                                        launch {
                                            iconScale.snapTo(0.88f)
                                            iconScale.animateTo(1.14f, tween(95))
                                            iconScale.animateTo(1f, MotionSpecs.IconMicroSpring)
                                        }
                                        launch {
                                            iconTransY.animateTo(-5f, tween(105))
                                            iconTransY.animateTo(0f, MotionSpecs.IconMicroSpring)
                                        }
                                    }
                                    1 -> {
                                        // Remote / Tune: crisp slider/dial rock
                                        launch {
                                            iconScale.snapTo(0.90f)
                                            iconScale.animateTo(1.12f, tween(95))
                                            iconScale.animateTo(1f, MotionSpecs.IconMicroSpring)
                                        }
                                        launch {
                                            iconRot.animateTo(-14f, tween(85))
                                            iconRot.animateTo(9f, tween(95))
                                            iconRot.animateTo(0f, MotionSpecs.IconMicroSpring)
                                        }
                                    }
                                    2 -> {
                                        // Trackpad / Touch: tactile tap-press rebound
                                        launch {
                                            iconScale.animateTo(0.82f, tween(75))
                                            iconScale.animateTo(1.15f, tween(105))
                                            iconScale.animateTo(1f, MotionSpecs.IconMicroSpring)
                                        }
                                        launch {
                                            iconTransY.animateTo(3.5f, tween(75))
                                            iconTransY.animateTo(-2.5f, tween(100))
                                            iconTransY.animateTo(0f, MotionSpecs.IconMicroSpring)
                                        }
                                    }
                                    else -> {
                                        // Settings: brief mechanical cog detent nudge (never spins)
                                        launch {
                                            iconScale.snapTo(0.90f)
                                            iconScale.animateTo(1.10f, tween(95))
                                            iconScale.animateTo(1f, MotionSpecs.IconMicroSpring)
                                        }
                                        launch {
                                            iconRot.animateTo(34f, tween(120))
                                            iconRot.animateTo(0f, MotionSpecs.IconMicroSpring)
                                        }
                                    }
                                }
                            } else {
                                iconScale.animateTo(1f, tween(120))
                                iconTransY.animateTo(0f, tween(120))
                                iconRot.animateTo(0f, tween(120))
                            }
                        }

                        val iconTint by animateColorAsState(
                            targetValue = if (selected) NensColors.AccentCyan else NensColors.TextSecondary,
                            animationSpec = tween(180),
                            label = "navIconTint$idx",
                        )
                        val labelTint by animateColorAsState(
                            targetValue = if (selected) NensColors.TextPrimary else NensColors.TextSecondary,
                            animationSpec = tween(180),
                            label = "navLabelTint$idx",
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .nensTactilePress(interactionSource = interactionSource, pressedScale = 0.94f)
                                .clip(RoundedCornerShape(26.dp))
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                ) {
                                    HapticHelper.tap(view)
                                    onSelect(idx)
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = iconTint,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        val s = iconScale.value
                                        scaleX = s
                                        scaleY = s
                                        translationY = iconTransY.value
                                        rotationZ = iconRot.value
                                    },
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = item.label,
                                color = labelTint,
                                fontSize = 10.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NensShimmerBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
) {
    val transition = rememberInfiniteTransition(label = "nensShimmer")
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 700f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerShift",
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        NensColors.CardSurface,
                        NensColors.CardPressed,
                        NensColors.CardSurface,
                    ),
                    start = Offset(shift - 220f, 0f),
                    end = Offset(shift + 220f, 180f),
                )
            ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NensConfirmSheet(
    title: String,
    message: String,
    confirmLabel: String,
    destructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NensColors.CardElevated,
        contentColor = NensColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 10.dp),
        ) {
            Text(
                text = title,
                color = NensColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                color = NensColors.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val cancelInteraction = remember { MutableInteractionSource() }
                val confirmInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onDismiss,
                    interactionSource = cancelInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .nensTactilePress(cancelInteraction),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NensColors.CardSurfaceHi,
                        contentColor = NensColors.TextPrimary,
                    ),
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = {
                        onConfirm()
                        onDismiss()
                    },
                    interactionSource = confirmInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .nensTactilePress(confirmInteraction),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (destructive) NensColors.AccentRose else NensColors.AccentCyan,
                        contentColor = if (destructive) Color.White else NensColors.OledBlack,
                    ),
                ) {
                    Text(confirmLabel, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun NensStatusPill(
    isPaired: Boolean,
    isOnline: Boolean,
    routeLabel: String,
    encV2Active: Boolean,
    strictEncryption: Boolean,
    modifier: Modifier = Modifier,
    reconnecting: Boolean = false,
) {
    val label = com.mynotch.companion.MultiTransportEngine.formatTransportPillLabel(
        isPaired = isPaired,
        isOnline = isOnline,
        reconnecting = reconnecting,
        routeLabel = routeLabel,
        encV2Active = encV2Active,
        strictEncryption = strictEncryption,
    )
    val dotColor = when {
        !isPaired -> NensColors.AccentAmber
        reconnecting -> NensColors.AccentAmber
        !isOnline || routeLabel.contains("Offline", ignoreCase = true) -> NensColors.AccentRose
        routeLabel.contains("Cloudflare", ignoreCase = true) -> NensColors.AccentViolet
        routeLabel.contains("Tailscale", ignoreCase = true) -> NensColors.AccentCyan
        else -> NensColors.AccentEmerald
    }

    val pulse = rememberInfiniteTransition(label = "pillPulse")
    val alphaState = pulse.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "dotAlpha",
    )
    val scaleState = pulse.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "dotScale",
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = NensColors.CardSurfaceHi,
        border = BorderStroke(0.75.dp, NensColors.accentSpecularRim(dotColor, topAlpha = 0.36f, bottomAlpha = 0.10f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        alpha = if (isPaired && isOnline) alphaState.value else 1f
                        val s = if (isPaired && isOnline) scaleState.value else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = NensColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun NensPillChip(
    label: String,
    selected: Boolean,
    accent: Color = NensColors.AccentCyan,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.16f) else NensColors.CardSurfaceHi,
        animationSpec = tween(160),
        label = "chipBg",
    )
    val borderBrush = if (selected) {
        NensColors.accentSpecularRim(accent, topAlpha = 0.45f, bottomAlpha = 0.12f)
    } else {
        NensColors.SpecularRimBrush
    }
    val textColor by animateColorAsState(
        targetValue = if (selected) accent else NensColors.TextSecondary,
        animationSpec = tween(160),
        label = "chipText",
    )
    Surface(
        modifier = modifier
            .nensTactilePress(interactionSource = interactionSource, pressedScale = 0.94f)
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(0.75.dp, borderBrush),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Text(
                text = label,
                color = textColor,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Subtle pure-OLED `#000000` top and bottom edge fade masks so scrolling cards glide smoothly
 * underneath the status bar and floating bottom navigation pill.
 */
@Composable
fun NensEdgeFadeOverlay(
    modifier: Modifier = Modifier,
    topHeight: Dp = 18.dp,
    bottomHeight: Dp = 88.dp,
) {
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(topHeight)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(NensColors.OledBlack, Color.Transparent)
                    )
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bottomHeight)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, NensColors.OledBlack.copy(alpha = 0.92f))
                    )
                ),
        )
    }
}
