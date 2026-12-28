/*
 * Copyright (C) 2026-2027 Zexshia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package zx.azenith.ui.sidepanel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toPath
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Matrix
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class M3SliderVariant {
    Primary,
    Secondary,
    Red,
    Green,
    Blue
}

/**
 * Callback provided by the SidePanel pager host so horizontal sliders can lock
 * `HorizontalPager` scrolling the instant a finger touches down on a slider.
 */
internal val LocalSidePanelPagerLock = compositionLocalOf<(Boolean) -> Unit> { {} }

/**
 * Immediate-consume horizontal slider drag modifier. Consumes pointer down and
 * every subsequent move before any parent `HorizontalPager` can claim horizontal
 * touch slop, and holds [onPagerLock] until the gesture ends or is cancelled.
 */
internal fun Modifier.sidePanelSliderDrag(
    vararg keys: Any?,
    enabled: Boolean = true,
    onPagerLock: (Boolean) -> Unit,
    onDragAt: (x: Float, widthPx: Float) -> Unit,
    onDragFinish: () -> Unit = {}
): Modifier = pointerInput(*keys, enabled) {
    if (!enabled) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        onPagerLock(true)
        try {
            onDragAt(down.position.x, size.width.toFloat())
            while (true) {
                val event = awaitPointerEvent()
                val active = event.changes.firstOrNull { it.id == down.id }
                    ?: event.changes.firstOrNull()
                    ?: break
                if (!active.pressed) {
                    active.consume()
                    break
                }
                active.consume()
                onDragAt(active.position.x, size.width.toFloat())
            }
        } finally {
            onPagerLock(false)
            onDragFinish()
        }
    }
}

@Composable
fun SidePanelFilledSlider(
    label: String,
    valueText: String,
    value: Float,
    min: Float,
    max: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    step: Float = 1f,
    variant: M3SliderVariant = M3SliderVariant.Primary,
    enabled: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pagerLock = LocalSidePanelPagerLock.current
    val (accent, onAccent) = when (variant) {
        M3SliderVariant.Primary -> scheme.primary to scheme.onPrimary
        M3SliderVariant.Secondary -> scheme.secondary to scheme.onSecondary
        M3SliderVariant.Red -> Color(0xFFFF6B6B) to Color.White
        M3SliderVariant.Green -> Color(0xFF51CF66) to Color.Black
        M3SliderVariant.Blue -> Color(0xFF4DABF7) to Color.White
    }
    val range = (max - min).coerceAtLeast(0.001f)
    val clamped = ((value - min) / range).coerceIn(0f, 1f)
    var lastHapticBucket by remember { mutableIntStateOf(-1) }

    fun emitFromX(x: Float, widthPx: Float) {
        if (widthPx <= 0f) return
        val rawFrac = (x / widthPx).coerceIn(0f, 1f)
        val frac = if (isRtl) 1f - rawFrac else rawFrac
        val rawVal = min + frac * range
        val snapped = if (step > 0f) {
            (Math.round((rawVal - min) / step) * step + min).coerceIn(min, max)
        } else {
            rawVal.coerceIn(min, max)
        }
        val bucket = (frac * 20f).toInt()
        if (bucket != lastHapticBucket) {
            lastHapticBucket = bucket
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        onValueChange(snapped)
    }

    @Composable
    fun SliderLabelRow(
        labelColor: Color,
        valueColor: Color,
        rowModifier: Modifier = Modifier
    ) {
        Row(
            modifier = rowModifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = valueColor,
                maxLines = 1
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(scheme.surfaceContainerHighest)
            .sidePanelSliderDrag(
                min, max, step, isRtl,
                enabled = enabled,
                onPagerLock = pagerLock,
                onDragAt = { x, w -> emitFromX(x, w) }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        // Base text on unfilled track
        SliderLabelRow(
            labelColor = scheme.onSurface,
            valueColor = scheme.onSurfaceVariant
        )

        val fillWidth = maxWidth * clamped
        if (fillWidth > 0.dp) {
            Box(
                modifier = Modifier
                    .width(fillWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(accent)
            )
        }

        // Exact split-contrast overlay clipped to the filled bar
        SliderLabelRow(
            labelColor = onAccent,
            valueColor = onAccent,
            rowModifier = Modifier.drawWithContent {
                val splitX = size.width * clamped
                if (splitX > 0f) {
                    val clipLeft = if (isRtl) size.width - splitX else 0f
                    val clipRight = if (isRtl) size.width else splitX
                    clipRect(left = clipLeft, top = 0f, right = clipRight, bottom = size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
        )
    }
}

@Composable
fun M3ExpressiveLinearSlider(
    value: Float,
    min: Float,
    max: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    step: Float = 1f,
    variant: M3SliderVariant = M3SliderVariant.Primary
) {
    val scheme = MaterialTheme.colorScheme
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val activeColor = when (variant) {
        M3SliderVariant.Primary -> scheme.primary
        M3SliderVariant.Secondary -> scheme.secondary
        M3SliderVariant.Red -> Color(0xFFFF6B6B)
        M3SliderVariant.Green -> Color(0xFF51CF66)
        M3SliderVariant.Blue -> Color(0xFF4DABF7)
    }

    var isDragging by remember { mutableStateOf(false) }
    val handleWidth by animateDpAsState(
        targetValue = if (isDragging) 10.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "SliderHandleWidth"
    )
    val handleScaleY by animateFloatAsState(
        targetValue = if (isDragging) 1.2f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "SliderHandleScaleY"
    )

    val range = (max - min).coerceAtLeast(0.001f)
    val fraction = ((value - min) / range).coerceIn(0f, 1f)

    fun snapAndEmit(rawFraction: Float) {
        val directional = if (isRtl) 1f - rawFraction else rawFraction
        val clamped = directional.coerceIn(0f, 1f)
        val rawVal = min + clamped * range
        val snapped = if (step > 0f) {
            (Math.round((rawVal - min) / step) * step + min).coerceIn(min, max)
        } else {
            rawVal.coerceIn(min, max)
        }
        onValueChange(snapped)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .pointerInput(min, max, step, isRtl) {
                detectTapGestures(
                    onPress = { offset ->
                        isDragging = true
                        snapAndEmit(offset.x / size.width.toFloat().coerceAtLeast(1f))
                        tryAwaitRelease()
                        isDragging = false
                    }
                )
            }
            .pointerInput(min, max, step, isRtl) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        snapAndEmit(offset.x / size.width.toFloat().coerceAtLeast(1f))
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        snapAndEmit(change.position.x / size.width.toFloat().coerceAtLeast(1f))
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val totalWidth = maxWidth
        val reservedForHandle = handleWidth + 8.dp
        val trackAvailable = (totalWidth - reservedForHandle).coerceAtLeast(0.dp)
        val activeWidth = trackAvailable * fraction
        val inactiveWidth = trackAvailable * (1f - fraction)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Active Track
            Box(
                modifier = Modifier
                    .width(activeWidth)
                    .height(20.dp)
                    .clip(
                        RoundedCornerShape(
                            topStart = 12.dp,
                            bottomStart = 12.dp,
                            topEnd = 4.dp,
                            bottomEnd = 4.dp
                        )
                    )
                    .background(activeColor)
            )

            // Handle
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .width(handleWidth)
                    .height(32.dp)
                    .graphicsLayer {
                        scaleY = handleScaleY
                    }
                    .clip(CircleShape)
                    .background(activeColor)
            )

            // Inactive Track with Stop Dot
            Box(
                modifier = Modifier
                    .width(inactiveWidth)
                    .height(20.dp)
                    .clip(
                        RoundedCornerShape(
                            topStart = 4.dp,
                            bottomStart = 4.dp,
                            topEnd = 12.dp,
                            bottomEnd = 12.dp
                        )
                    )
                    .background(scheme.surfaceContainerHighest),
                contentAlignment = Alignment.CenterEnd
            ) {
                if (inactiveWidth >= 10.dp) {
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(scheme.onSurfaceVariant.copy(alpha = 0.65f))
                    )
                }
            }
        }
    }
}

@Composable
fun M3ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val trackColor by animateColorAsState(
        targetValue = if (checked) scheme.primary else scheme.surfaceContainerHighest,
        animationSpec = tween(durationMillis = 250),
        label = "SwitchTrackColor"
    )
    val thumbSize by animateDpAsState(
        targetValue = if (checked) 24.dp else 16.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "SwitchThumbSize"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "SwitchThumbOffset"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) scheme.onPrimary else scheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 250),
        label = "SwitchThumbColor"
    )

    Box(
        modifier = modifier
            .requiredSize(width = 52.dp, height = 32.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCheckedChange
            )
            .padding(4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbColor),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = ZXSidePanelIcons.get("check"),
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
fun M3ToggleTile(
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val tileTransition = updateTransition(targetState = active, label = "ToggleTileState")
    val cornerRadius by tileTransition.animateDp(
        transitionSpec = { spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow) },
        label = "ToggleTileCorner"
    ) { isActive -> if (isActive) 24.dp else 14.dp }
    val containerColor by tileTransition.animateColor(
        transitionSpec = { tween(durationMillis = 220) },
        label = "ToggleTileContainer"
    ) { isActive -> if (isActive) scheme.primaryContainer else scheme.surfaceContainerHighest }
    val contentColor by tileTransition.animateColor(
        transitionSpec = { tween(durationMillis = 220) },
        label = "ToggleTileContent"
    ) { isActive -> if (isActive) scheme.onPrimaryContainer else scheme.onSurface }
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
        label = "ToggleTilePressScale"
    )

    val shape = RoundedCornerShape(cornerRadius)

    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(shape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Box(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

@Composable
fun M3WidgetCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(6.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        shape = shape,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(shape)
                        .clickable(onClick = onClick)
                } else Modifier
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}

@Composable
fun M3ExpressiveRadialGauge(
    percent: Int,
    label: String,
    activeColor: Color,
    badgeContainerColor: Color,
    badgeContentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "GaugePressScale"
    )

    val animatedPercent by animateFloatAsState(
        targetValue = percent.toFloat(),
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 360f),
        label = "GaugeSweepPercent"
    )

    val shape = RoundedCornerShape(16.dp)

    Surface(
        shape = shape,
        color = scheme.surfaceContainer,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            val inactiveStrokeColor = scheme.surfaceContainerHighest
            val stopDotColor = scheme.onSurfaceVariant.copy(alpha = 0.7f)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(140f / 116f)
            ) {
                val scaleX = size.width / 140f
                val scaleY = size.height / 116f
                val s = min(scaleX, scaleY)

                val cx = size.width / 2f
                val cy = 62f * s
                val radius = 48f * s
                val strokeW = 10f * s

                val totalSweepLen = 217.82f
                val gapLength = 14f
                val clamped = animatedPercent.coerceIn(4f, 96f)
                val activeLen = max(4f, (clamped / 100f) * totalSweepLen - gapLength / 2f)
                val inactiveLen = max(4f, ((100f - clamped) / 100f) * totalSweepLen - gapLength / 2f)
                val inactiveStartLen = activeLen + gapLength

                val activeSweepDeg = (activeLen / totalSweepLen) * 240f
                val inactiveSweepDeg = (inactiveLen / totalSweepLen) * 240f
                val inactiveStartDeg = 150f + (inactiveStartLen / totalSweepLen) * 240f
                val pillAngle = -120f + (clamped / 100f) * 240f

                val arcTopLeft = Offset(cx - radius, cy - radius)
                val arcSize = Size(radius * 2f, radius * 2f)

                // Inactive Arc
                drawArc(
                    color = inactiveStrokeColor,
                    startAngle = inactiveStartDeg,
                    sweepAngle = inactiveSweepDeg,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )

                // Active Arc
                drawArc(
                    color = activeColor,
                    startAngle = 150f,
                    sweepAngle = activeSweepDeg,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )

                // Stop Dot at +120deg from top (-90deg + 120deg = +30deg)
                rotate(degrees = 120f, pivot = Offset(cx, cy)) {
                    drawCircle(
                        color = stopDotColor,
                        radius = 2.2f * s,
                        center = Offset(cx, cy - radius)
                    )
                }

                // Pill Indicator Needle
                rotate(degrees = pillAngle, pivot = Offset(cx, cy)) {
                    val pillW = 5f * s
                    val pillH = 14f * s
                    drawRoundRect(
                        color = activeColor,
                        topLeft = Offset(cx - pillW / 2f, cy - radius - pillH / 2f),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(2.5f * s, 2.5f * s)
                    )
                }
            }

            // Center Readout Overlay
            Column(
                modifier = Modifier.padding(top = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = "$percent",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = scheme.onSurface
                    )
                    Text(
                        text = "%",
                        style = MaterialTheme.typography.labelSmall,
                        color = activeColor,
                        modifier = Modifier.padding(start = 1.dp, bottom = 3.dp)
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Surface(
                    shape = CircleShape,
                    color = badgeContainerColor
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeContentColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun CrosshairReticleCanvas(
    crosshair: SidePanelCrosshairState,
    modifier: Modifier = Modifier
) {
    val color = crosshair.parsedColor
    val alpha = (crosshair.opacity / 100f).coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .size(120.dp)
            .graphicsLayer {
                this.alpha = alpha
            }
    ) {
        val scale = size.width / 120f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val sz = crosshair.size * scale
        val gap = crosshair.gap * scale
        val thick = crosshair.thickness * scale
        val rad = crosshair.circleRadius * scale
        val rot = crosshair.rotation

        fun drawReticlePass(strokeColor: Color, extraStroke: Float) {
            val currentThick = thick + extraStroke
            if (crosshair.showCircle) {
                drawCircle(
                    color = strokeColor,
                    radius = rad,
                    center = Offset(cx, cy),
                    style = Stroke(width = currentThick)
                )
            }
            if (crosshair.showCross) {
                rotate(degrees = rot, pivot = Offset(cx, cy)) {
                    // Top line
                    drawLine(
                        color = strokeColor,
                        start = Offset(cx, cy - gap - sz / 2f),
                        end = Offset(cx, cy - gap),
                        strokeWidth = currentThick,
                        cap = StrokeCap.Round
                    )
                    // Bottom line
                    drawLine(
                        color = strokeColor,
                        start = Offset(cx, cy + gap),
                        end = Offset(cx, cy + gap + sz / 2f),
                        strokeWidth = currentThick,
                        cap = StrokeCap.Round
                    )
                    // Left line
                    drawLine(
                        color = strokeColor,
                        start = Offset(cx - gap - sz / 2f, cy),
                        end = Offset(cx - gap, cy),
                        strokeWidth = currentThick,
                        cap = StrokeCap.Round
                    )
                    // Right line
                    drawLine(
                        color = strokeColor,
                        start = Offset(cx + gap, cy),
                        end = Offset(cx + gap + sz / 2f, cy),
                        strokeWidth = currentThick,
                        cap = StrokeCap.Round
                    )
                }
            }
            if (crosshair.showAngle) {
                val path = Path().apply {
                    moveTo(cx - sz / 2f, cy + sz / 2.6f + gap / 2f)
                    lineTo(cx, cy + gap / 2f)
                    lineTo(cx + sz / 2f, cy + sz / 2.6f + gap / 2f)
                }
                drawPath(
                    path = path,
                    color = strokeColor,
                    style = Stroke(
                        width = currentThick,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
            if (crosshair.showDot) {
                val dotR = max(2f * scale, thick * 0.95f) + extraStroke / 2f
                drawCircle(
                    color = strokeColor,
                    radius = dotR,
                    center = Offset(cx, cy)
                )
            }
        }

        // Drop shadow outline pass matching `filter: drop-shadow(0px 0px 2px rgba(0,0,0,0.9))`
        if (crosshair.outline) {
            drawReticlePass(Color.Black.copy(alpha = 0.75f), 2.5f * scale)
        }
        drawReticlePass(color, 0f)
    }
}

/**
 * Holds the last valid frame rate so a dropped reading (0) does not blank the HUD.
 * The minimum shown is 1 FPS, so a stale value never renders as "0 FPS".
 */
@Composable
fun heldFpsText(state: ZXSidePanelStateHolder): String {
    var held by remember { mutableIntStateOf(state.currentFps.coerceAtLeast(1)) }
    LaunchedEffect(state.currentFps) {
        if (state.currentFps > 0) held = state.currentFps
    }
    return held.coerceAtLeast(1).toString()
}

@Composable
fun M3ToastSnackbar(
    visible: Boolean,
    message: String,
    iconName: String,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 2 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 2 },
        modifier = modifier
    ) {
        Surface(
            shape = CircleShape,
            color = scheme.surfaceContainerHighest,
            shadowElevation = 10.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = ZXSidePanelIcons.get(iconName),
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface
                )
            }
        }
    }
}

/** Normalized Material 3 Expressive polygons shared across SidePanel tiles and controls. */
internal object SidePanelExpressiveShapes {
    val Circle: RoundedPolygon by lazy { MaterialShapes.Circle.normalized() }
    val Cookie6: RoundedPolygon by lazy { MaterialShapes.Cookie6Sided.normalized() }
    val Cookie9: RoundedPolygon by lazy { MaterialShapes.Cookie9Sided.normalized() }
    val Cookie12: RoundedPolygon by lazy { MaterialShapes.Cookie12Sided.normalized() }
    val Sunny: RoundedPolygon by lazy { MaterialShapes.Sunny.normalized() }
    val SoftBurst: RoundedPolygon by lazy { MaterialShapes.SoftBurst.normalized() }
    val Slanted: RoundedPolygon by lazy { MaterialShapes.Slanted.normalized() }
}

/** Static Material 3 Expressive polygon container drawn with zero per-frame allocations. */
@Composable
internal fun SidePanelPolygonBadge(
    shape: RoundedPolygon,
    containerColor: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val morph = remember(shape) { Morph(shape, shape) }
    val path = remember { Path() }
    val matrix = remember { Matrix() }

    Box(
        modifier = modifier
            .size(size)
            .drawBehind {
                path.rewind()
                val outline = morph.toPath(1f, path)
                matrix.reset()
                matrix.scale(this.size.width, this.size.height)
                outline.transform(matrix)
                drawPath(outline, containerColor)
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * Interactive Material 3 Expressive polygon badge that morphs smoothly between
 * [inactiveShape] and [activeShape] with a subtle rotation and color transition.
 */
@Composable
internal fun SidePanelMorphBadge(
    active: Boolean,
    inactiveShape: RoundedPolygon,
    activeShape: RoundedPolygon,
    containerColor: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val transition = updateTransition(targetState = active, label = "SidePanelMorphBadge")
    val morphProgress by transition.animateFloat(
        transitionSpec = { spring(dampingRatio = 0.62f, stiffness = 360f) },
        label = "MorphProgress"
    ) { isActive -> if (isActive) 1f else 0f }
    val spinDeg by transition.animateFloat(
        transitionSpec = { spring(dampingRatio = 0.65f, stiffness = 280f) },
        label = "MorphSpin"
    ) { isActive -> if (isActive) 24f else 0f }
    val animatedColor by animateColorAsState(
        targetValue = containerColor,
        animationSpec = tween(durationMillis = 220),
        label = "MorphColor"
    )

    val morph = remember(inactiveShape, activeShape) { Morph(inactiveShape, activeShape) }
    val path = remember { Path() }
    val matrix = remember { Matrix() }

    Box(
        modifier = modifier
            .size(size)
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onClick)
                } else Modifier
            )
            .drawBehind {
                path.rewind()
                val outline = morph.toPath(morphProgress.coerceIn(0f, 1f), path)
                matrix.reset()
                matrix.scale(this.size.width, this.size.height)
                outline.transform(matrix)
                rotate(degrees = spinDeg) {
                    drawPath(outline, animatedColor)
                }
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}
