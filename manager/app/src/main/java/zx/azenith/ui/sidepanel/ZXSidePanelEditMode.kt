/*
 * Copyright (C) 2026-2027 Zexshia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package zx.azenith.ui.sidepanel

import zx.azenith.ui.gamespace.BentoSliderCard
import zx.azenith.ui.livemonitor.LiveMonitorWidget

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import zx.azenith.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import zx.azenith.ui.component.ZenithSlider


@Composable
fun EditModeWidgetCard(
    widgetId: String,
    index: Int,
    state: ZXSidePanelStateHolder,
    span: Int = state.getWidgetSpan(widgetId),
    onReportBounds: (cardBoundsInRoot: Rect, removeBtnBoundsInRoot: Rect, resizeGripBoundsInRoot: Rect) -> Unit,
    modifier: Modifier = Modifier
) {
    val meta = state.widgetCatalog[widgetId] ?: return
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var cardBounds by remember { mutableStateOf(Rect.Zero) }
    var removeBtnBounds by remember { mutableStateOf(Rect.Zero) }
    var resizeGripBounds by remember { mutableStateOf(Rect.Zero) }
    var previewTier by remember { mutableStateOf<Int?>(null) }

    val isBeingDragged = state.draggingWidgetId == widgetId && !state.draggingFromLibrary

    Box(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
            .onGloballyPositioned { coords ->
                cardBounds = coords.boundsInRoot()
                onReportBounds(cardBounds, removeBtnBounds, resizeGripBounds)
            }
            .graphicsLayer {
                alpha = if (isBeingDragged) 0.22f else 1f
                scaleX = if (isBeingDragged) 0.96f else 1f
                scaleY = if (isBeingDragged) 0.96f else 1f
            }
    ) {
        // Inner Widget with live resizing preview + touch shield so child controls cannot be clicked in edit mode
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = 0.94f }
        ) {
            SidePanelWidgetContent(
                widgetId = widgetId,
                state = state,
                isMerged = false,
                span = span,
                overrideTier = previewTier
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(widgetId) {
                        detectTapGestures { }
                    }
                    .pointerInput(widgetId) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                        }
                    }
            )
        }

        // Circular '-' Remove Button at Top-Right
        Surface(
            shape = CircleShape,
            color = scheme.errorContainer,
            contentColor = scheme.onErrorContainer,
            shadowElevation = 4.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(26.dp)
                .clip(CircleShape)
                .onGloballyPositioned { coords ->
                    removeBtnBounds = coords.boundsInRoot()
                    onReportBounds(cardBounds, removeBtnBounds, resizeGripBounds)
                }
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    state.removeWidgetToLibrary(widgetId)
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = ZXSidePanelIcons.get("remove"),
                    contentDescription = "Remove widget",
                    tint = scheme.onErrorContainer,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // Corner Mirrored 'L' Resize Grip at Bottom-Right
        Box(
            contentAlignment = Alignment.BottomEnd,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 4.dp, end = 4.dp)
                .size(34.dp)
                .clip(RoundedCornerShape(bottomEnd = 16.dp))
                .onGloballyPositioned { coords ->
                    resizeGripBounds = coords.boundsInRoot()
                    onReportBounds(cardBounds, removeBtnBounds, resizeGripBounds)
                }
                .pointerInput(widgetId) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var totalDy = 0f
                        var dragged = false
                        val initialTier = state.getWidgetHeightTier(widgetId)
                        var pendingTier = initialTier
                        val vStepThreshold = 46.dp.toPx()

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                previewTier = null
                                if (dragged) {
                                    if (pendingTier != initialTier) {
                                        state.setWidgetHeightTier(widgetId, pendingTier)
                                    }
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                } else {
                                    val nextTier = if (initialTier >= 3) 1 else initialTier + 1
                                    state.setWidgetHeightTier(widgetId, nextTier)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                break
                            }
                            val dy = change.position.y - down.position.y
                            totalDy = dy
                            if (abs(totalDy) > viewConfiguration.touchSlop) {
                                dragged = true
                                change.consume()
                                val stepV = (totalDy / vStepThreshold).toInt()
                                val nextTier = (initialTier + stepV).coerceIn(1, 3)
                                if (nextTier != pendingTier) {
                                    pendingTier = nextTier
                                    previewTier = nextTier
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.size(22.dp).padding(3.dp)) {
                val strokeW = 2.4.dp.toPx()
                val w = size.width
                val h = size.height
                val cornerRadius = 3.dp.toPx()
                val gripColor = scheme.primary

                // Outer mirrored 'L' corner bracket: _|
                val path = Path().apply {
                    moveTo(w * 0.35f, h - strokeW / 2f)
                    lineTo(w - cornerRadius, h - strokeW / 2f)
                    quadraticTo(w, h - strokeW / 2f, w, h - cornerRadius)
                    lineTo(w, h * 0.35f)
                }
                drawPath(
                    path = path,
                    color = gripColor,
                    style = Stroke(
                        width = strokeW,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // Inner mirrored 'L' corner bracket
                val innerPath = Path().apply {
                    moveTo(w * 0.65f, h - strokeW * 2.5f)
                    lineTo(w - cornerRadius - strokeW * 1.4f, h - strokeW * 2.5f)
                    quadraticTo(
                        w - strokeW * 1.4f,
                        h - strokeW * 2.5f,
                        w - strokeW * 1.4f,
                        h - cornerRadius - strokeW * 1.4f
                    )
                    lineTo(w - strokeW * 1.4f, h * 0.65f)
                }
                drawPath(
                    path = innerPath,
                    color = gripColor.copy(alpha = 0.65f),
                    style = Stroke(
                        width = strokeW * 0.85f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

@Composable
fun WidgetDropLandingPlaceholder(
    widgetId: String,
    state: ZXSidePanelStateHolder,
    span: Int = 3,
    modifier: Modifier = Modifier
) {
    val meta = state.widgetCatalog[widgetId] ?: return
    val scheme = MaterialTheme.colorScheme
    val targetHeight = if (span == 1) 96.dp else if (span == 2) 90.dp else 84.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(targetHeight)
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.primaryContainer.copy(alpha = 0.18f))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.dp.toPx()
            val dashPx = 10.dp.toPx()
            val gapPx = 6.dp.toPx()
            drawRoundRect(
                color = scheme.primary.copy(alpha = 0.85f),
                cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
                style = Stroke(
                    width = strokePx,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashPx, gapPx), 0f)
                )
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = ZXSidePanelIcons.get(meta.icon),
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(if (span == 1) 22.dp else 20.dp)
            )
            if (span >= 2) {
                Text(
                    text = "Drop here",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.primary
                )
            }
        }
    }
}

@Composable
fun DroppingWidgetAnimationOverlay(
    widgetId: String,
    state: ZXSidePanelStateHolder,
    initialOffset: Offset,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val meta = state.widgetCatalog[widgetId] ?: run {
        onFinished()
        return
    }
    val scheme = MaterialTheme.colorScheme
    val animProgress = remember { Animatable(0f) }

    androidx.compose.runtime.LaunchedEffect(widgetId) {
        animProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.74f,
                stiffness = Spring.StiffnessMediumLow
            )
        )
        onFinished()
    }

    val progress = animProgress.value
    val currentScale = 1.04f - (0.04f * progress)
    val currentAlpha = (1f - ((progress - 0.72f) / 0.28f)).coerceIn(0f, 1f)
    val dropYShift = progress * 16.dp.value

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerHighest.copy(alpha = 0.96f),
        border = BorderStroke(
            width = (2.dp.value * (1f - progress)).coerceAtLeast(0.5f).dp,
            color = scheme.primary.copy(alpha = (1f - progress).coerceIn(0f, 1f))
        ),
        shadowElevation = (28.dp.value * (1f - progress)).coerceAtLeast(0f).dp,
        modifier = modifier
            .offset {
                IntOffset(
                    initialOffset.x.roundToInt(),
                    (initialOffset.y + dropYShift).roundToInt()
                )
            }
            .widthIn(min = 240.dp, max = 304.dp)
            .graphicsLayer {
                scaleX = currentScale
                scaleY = currentScale
                alpha = currentAlpha
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.primaryContainer,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get(meta.icon),
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = meta.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = meta.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun DraggedWidgetMockupOverlay(
    widgetId: String,
    state: ZXSidePanelStateHolder,
    modifier: Modifier = Modifier
) {
    val meta = state.widgetCatalog[widgetId] ?: return
    val scheme = MaterialTheme.colorScheme
    val isHoverLibrary = state.isHoveringLibraryDropZone

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerHighest.copy(alpha = 0.96f),
        border = BorderStroke(
            width = 2.dp,
            color = if (isHoverLibrary) scheme.error else scheme.primary
        ),
        shadowElevation = 28.dp,
        modifier = modifier
            .widthIn(min = 240.dp, max = 304.dp)
            .graphicsLayer {
                scaleX = 1.03f
                scaleY = 1.03f
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isHoverLibrary) scheme.errorContainer else scheme.primaryContainer,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get(meta.icon),
                            contentDescription = null,
                            tint = if (isHoverLibrary) scheme.onErrorContainer else scheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = meta.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isHoverLibrary) "Release to move to library" else meta.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isHoverLibrary) scheme.error else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Miniature visual mockup skeleton of the widget being carried
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(0.45f)
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(scheme.primary.copy(alpha = 0.45f))
                    )
                    Box(
                        modifier = Modifier
                            .weight(0.35f)
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(scheme.secondaryContainer)
                    )
                    Box(
                        modifier = Modifier
                            .weight(0.2f)
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceContainerHighest)
                    )
                }
            }
        }
    }
}
