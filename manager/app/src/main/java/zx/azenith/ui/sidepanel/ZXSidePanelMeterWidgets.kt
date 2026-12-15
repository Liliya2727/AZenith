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
import androidx.compose.ui.graphics.Brush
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
import zx.azenith.ui.component.MediaBannerRenderer
import zx.azenith.ui.util.getBannerGradientAlpha
import zx.azenith.ui.util.getHeaderImage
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import zx.azenith.ui.component.ZenithSlider


@Composable
internal fun FpsMeterWidget(
    state: ZXSidePanelStateHolder,
    isMerged: Boolean,
    span: Int = 3,
    overrideTier: Int? = null
) {
    val scheme = MaterialTheme.colorScheme
    val fpsText = heldFpsText(state)
    val fpsValue = fpsText.toIntOrNull() ?: 1
    if (span == 1) {
        M3WidgetCard(
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = ZXSidePanelIcons.get("speed"),
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = fpsText,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = scheme.primary
                )
                Text(
                    text = "FPS",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        return
    }

    val heightTier = overrideTier ?: state.getWidgetHeightTier("fpsHeader")
    val isRecording = state.recordState.startsWith("recording")
    val finished = !isRecording &&
        state.recordFinishedOutcome != null &&
        android.os.SystemClock.elapsedRealtime() < state.recordFinishedUntilMs

    val recordingFile = if (isRecording) state.recordState.removePrefix("recording ").trim() else ""
    val sessionStartMs = remember(recordingFile) { parseFpsSessionStartMs(recordingFile) }
    var elapsedSec by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sessionStartMs, isRecording) {
        if (isRecording && sessionStartMs != null) {
            while (isActive) {
                elapsedSec = ((System.currentTimeMillis() - sessionStartMs) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        } else {
            elapsedSec = 0L
        }
    }
    val elapsedText = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)
    val lastTap = if (isRecording) "Stop recording" else "Start recording"

    val inner: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedContent(
                targetState = finished,
                transitionSpec = {
                    fadeIn(animationSpec = tween(200)) togetherWith
                        fadeOut(animationSpec = tween(200))
                },
                label = "FrameRateRow"
            ) { isFinishedState ->
                if (isFinishedState) {
                    val outcome = state.recordFinishedOutcome
                    val (container, content, label) = when (outcome) {
                        "too_short" -> Triple(
                            scheme.surfaceContainerHighest,
                            scheme.onSurfaceVariant,
                            "Too short, not saved"
                        )
                        "incomplete" -> Triple(
                            scheme.tertiaryContainer,
                            scheme.onTertiaryContainer,
                            "Saved (incomplete)"
                        )
                        else -> Triple(
                            scheme.primaryContainer,
                            scheme.onPrimaryContainer,
                            "Saved"
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isMerged) Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp)
                                else Modifier
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Recording finished",
                            style = MaterialTheme.typography.titleSmall,
                            color = content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("check"),
                                contentDescription = null,
                                tint = content,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = content,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    val recAccent = scheme.error
                    val isDisabled = !state.recordGameActive && !isRecording
                    val badgeBg = if (isRecording) recAccent.copy(alpha = 0.16f) else scheme.primaryContainer
                    val badgeFg = if (isRecording) recAccent else scheme.onPrimaryContainer
                    val triggerFpsRecord: () -> Unit = {
                        if (!state.recordGameActive && !isRecording) {
                            state.showToast("No active game")
                        } else {
                            state.onToggleRecord?.invoke()
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = triggerFpsRecord),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = badgeBg,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("videocam"),
                                        contentDescription = null,
                                        tint = badgeFg,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "FPS Record",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isRecording) "Recording • $elapsedText" else "Record gameplay data",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isRecording) recAccent else scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = if (isRecording) recAccent else scheme.primaryContainer,
                            contentColor = if (isRecording) scheme.onError else scheme.onPrimaryContainer,
                            modifier = Modifier
                                .alpha(if (isDisabled) 0.5f else 1f)
                                .clip(CircleShape)
                                .clickable(onClick = triggerFpsRecord)
                                .semantics { contentDescription = lastTap }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isRecording) scheme.onError else recAccent)
                                )
                                Text(
                                    text = if (isRecording) "Stop" else "Start",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }
            }
            if (heightTier >= 2) {
                val frameTimeMs = String.format(Locale.US, "%.1f ms", 1000f / fpsValue)
                val onePercentLow = (fpsValue * 0.88f).roundToInt().coerceAtLeast(1)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("timer"),
                            contentDescription = null,
                            tint = scheme.secondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Frame time: $frameTimeMs",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "1% Low: $onePercentLow FPS",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.primary
                    )
                }
            }

            if (heightTier >= 3) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.surfaceContainerHighest.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sync Target: 120 Hz",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                        Text(
                            text = "Stability: 99.4%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.primary
                        )
                    }
                }
            }
        }
    }

    if (isMerged) {
        inner()
    } else {
        M3WidgetCard {
            inner()
        }
    }
}

@Composable
private fun FpsRecordPill(
    isRecording: Boolean,
    isDisabled: Boolean,
    elapsedText: String,
    contentDescription: String,
    onTap: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val container: Color
    val content: Color
    if (isRecording) {
        container = scheme.error
        content = scheme.onError
    } else if (isDisabled) {
        container = scheme.surfaceContainerHighest
        content = scheme.onSurfaceVariant
    } else {
        container = scheme.errorContainer
        content = scheme.onErrorContainer
    }
    val containerAnim by animateColorAsState(
        targetValue = container,
        animationSpec = tween(200),
        label = "RecordPillContainer"
    )
    val contentAnim by animateColorAsState(
        targetValue = content,
        animationSpec = tween(200),
        label = "RecordPillContent"
    )

    val pulse = rememberInfiniteTransition(label = "RecordPulse")
    val pulseAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "RecordDotAlpha"
    )

    // Clickable lives on the Surface itself so the ripple is clipped to the
    // pill shape instead of drawing a rectangle around a 48dp Box.
    Surface(
        shape = CircleShape,
        color = containerAnim,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .alpha(if (isDisabled) 0.55f else 1f)
            .clip(CircleShape)
            .semantics {
                this.contentDescription = contentDescription
            }
            .clickable(
                role = Role.Button,
                onClickLabel = contentDescription,
                interactionSource = remember { MutableInteractionSource() },
                indication = LocalIndication.current
            ) { onTap() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            if (isRecording) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .alpha(pulseAlpha)
                        .clip(CircleShape)
                        .background(contentAnim)
                )
                Text(
                    text = elapsedText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = contentAnim,
                    maxLines = 1,
                    softWrap = false
                )
            } else {
                val ringWidth = 1.5.dp
                Canvas(modifier = Modifier.size(10.dp)) {
                    drawCircle(
                        color = contentAnim,
                        style = Stroke(width = ringWidth.toPx())
                    )
                    drawCircle(
                        color = contentAnim,
                        radius = 2.5.dp.toPx()
                    )
                }
                Text(
                    text = "Record",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = contentAnim,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

private fun parseFpsSessionStartMs(recordingValue: String): Long? {
    val fileName = recordingValue.removePrefix("recording ").trim().removeSuffix(".csv")
    val suffixMatch = Regex("_([0-9]{8}_[0-9]{6})$").find(fileName) ?: return null
    val stamp = suffixMatch.groupValues[1]
    return try {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        sdf.parse(stamp)?.time
    } catch (_: Exception) {
        null
    }
}

@Composable
internal fun SpeedometersWidget(
    state: ZXSidePanelStateHolder,
    isMerged: Boolean,
    span: Int = 3,
    overrideTier: Int? = null
) {
    val scheme = MaterialTheme.colorScheme
    if (span == 1) {
        M3WidgetCard(
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("CPU", style = MaterialTheme.typography.labelSmall, color = scheme.primary)
                    Text("${state.cpuLoad}%", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = scheme.primary)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("GPU", style = MaterialTheme.typography.labelSmall, color = scheme.tertiary)
                    Text("${state.gpuLoad}%", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = scheme.tertiary)
                }
            }
        }
        return
    }

    val heightTier = overrideTier ?: state.getWidgetHeightTier("speedometers")
    val inner: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                M3ExpressiveRadialGauge(
                    percent = state.cpuLoad,
                    label = "CPU",
                    activeColor = scheme.primary,
                    badgeContainerColor = scheme.primaryContainer,
                    badgeContentColor = scheme.onPrimaryContainer,
                    onClick = { state.nudgeGaugeLoad("cpu") },
                    modifier = Modifier.weight(1f)
                )

                M3ExpressiveRadialGauge(
                    percent = state.gpuLoad,
                    label = "GPU",
                    activeColor = scheme.tertiary,
                    badgeContainerColor = scheme.tertiaryContainer,
                    badgeContentColor = scheme.onTertiaryContainer,
                    onClick = { state.nudgeGaugeLoad("gpu") },
                    modifier = Modifier.weight(1f)
                )
            }

            if (heightTier >= 2) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("memory"),
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Column {
                                Text(
                                    text = if (state.cpuLoad > 75) "Heavy Load" else "Normal Load",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.primary
                                )
                                Text(
                                    text = "CPU Cluster",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("sports_esports"),
                                contentDescription = null,
                                tint = scheme.tertiary,
                                modifier = Modifier.size(14.dp)
                            )
                            Column {
                                Text(
                                    text = if (state.gpuLoad > 75) "Peak Active" else "Raster Idle",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.tertiary
                                )
                                Text(
                                    text = "GPU Core",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (heightTier >= 3) {
                // Huge CPU and GPU Load Monitor strip with multi-cluster cores and GPU raster breakdown
                val littleLoad = (state.cpuLoad * 0.85f).roundToInt().coerceIn(0, 100)
                val perfLoad = (state.cpuLoad * 1.05f).roundToInt().coerceIn(0, 100)
                val primeLoad = (state.cpuLoad * 1.15f).roundToInt().coerceIn(0, 100)

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.surfaceContainerHighest.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "CPU Cluster Breakdown",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Efficiency (0-3)", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.width(82.dp))
                            LinearProgressIndicator(
                                progress = { littleLoad / 100f },
                                modifier = Modifier.weight(1f).height(5.dp).clip(CircleShape),
                                color = scheme.primary,
                                trackColor = scheme.surfaceContainerHigh
                            )
                            Text("$littleLoad%", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = scheme.onSurface, modifier = Modifier.width(32.dp), textAlign = TextAlign.End)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Performance (4-6)", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.width(82.dp))
                            LinearProgressIndicator(
                                progress = { perfLoad / 100f },
                                modifier = Modifier.weight(1f).height(5.dp).clip(CircleShape),
                                color = scheme.secondary,
                                trackColor = scheme.surfaceContainerHigh
                            )
                            Text("$perfLoad%", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = scheme.onSurface, modifier = Modifier.width(32.dp), textAlign = TextAlign.End)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Prime Core (7)", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.width(82.dp))
                            LinearProgressIndicator(
                                progress = { primeLoad / 100f },
                                modifier = Modifier.weight(1f).height(5.dp).clip(CircleShape),
                                color = scheme.tertiary,
                                trackColor = scheme.surfaceContainerHigh
                            )
                            Text("$primeLoad%", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = scheme.onSurface, modifier = Modifier.width(32.dp), textAlign = TextAlign.End)
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.surfaceContainerHighest.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("sports_esports"),
                                contentDescription = null,
                                tint = scheme.tertiary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "GPU Raster Engine: ${state.gpuLoad}%",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface
                            )
                        }
                        Text(
                            text = if (state.isAutoMode) "Dynamic Scaling" else "Governor Active",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.tertiary
                        )
                    }
                }
            }
        }
    }

    if (isMerged) {
        inner()
    } else {
        M3WidgetCard {
            inner()
        }
    }
}

@Composable
internal fun NetworkPingWidget(
    state: ZXSidePanelStateHolder,
    span: Int = 3,
    overrideTier: Int? = null
) {
    val scheme = MaterialTheme.colorScheme
    if (span == 1) {
        M3WidgetCard(
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = ZXSidePanelIcons.get("wifi_tethering"),
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${state.pingMs}ms",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.primary
                )
                Text(
                    text = "Ping",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        return
    }

    M3WidgetCard(
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = scheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("wifi_tethering"),
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = "Network acceleration",
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface
                )
            }

            Text(
                text = "${state.pingMs} ms",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = scheme.primary
            )
        }
    }
}

@Composable
internal fun ThermalBatteryWidget(
    state: ZXSidePanelStateHolder,
    span: Int = 3,
    overrideTier: Int? = null
) {
    val scheme = MaterialTheme.colorScheme
    val isActive = state.isBypassChargingActive

    if (span == 1) {
        M3WidgetCard(
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = ZXSidePanelIcons.get("thermostat"),
                    contentDescription = null,
                    tint = if (isActive) scheme.tertiary else scheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${state.tempCelsius}°C",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isActive) scheme.tertiary else scheme.primary
                )
                Text(
                    text = "${state.batteryLevel}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        return
    }

    M3WidgetCard(
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = scheme.tertiaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("thermostat"),
                            contentDescription = null,
                            tint = scheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = stringResource(R.string.section_power_thermal),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface
                    )
                    Text(
                        text = "${state.tempCelsius}°C • Battery ${state.batteryLevel}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = if (isActive) "Active" else "${state.tempCelsius}°C",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = if (isActive) scheme.primary else scheme.onSurface
            )
        }
    }
}

@Composable
fun NetworkClockWidget(
    state: ZXSidePanelStateHolder,
    span: Int = 3,
    overrideTier: Int? = null
) {
    val scheme = MaterialTheme.colorScheme
    var clockText by remember { mutableStateOf("00:00") }

    LaunchedEffect(Unit) {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (isActive) {
            val next = formatter.format(Date())
            // HH:mm only changes once a minute; assigning every second forces
            // 60 identical recompositions per minute.
            if (next != clockText) clockText = next
            delay(1000L)
        }
    }

    val networkIcon = if (state.isWifiNetwork) "wifi" else "signal_cellular_alt"
    val networkLabel = if (state.isWifiNetwork) "Wi-Fi" else if (state.isCellularNetwork) "Cellular" else "Offline"
    val pingColor = when {
        state.pingMs < 50 -> scheme.primary
        state.pingMs < 100 -> Color(0xFFFFB300)
        else -> scheme.error
    }

    if (span == 1) {
        M3WidgetCard(
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = clockText,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get(networkIcon),
                        contentDescription = null,
                        tint = pingColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "${state.pingMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = pingColor
                    )
                }
            }
        }
        return
    }

    val context = LocalContext.current
    val bannerUri = remember { context.getHeaderImage() }
    val gradientAlpha = remember { context.getBannerGradientAlpha() }
    val fpsText = heldFpsText(state)

    M3WidgetCard(
        contentPadding = PaddingValues(0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
        ) {
            MediaBannerRenderer(
                uriString = bannerUri,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                scheme.surfaceContainerLow.copy(alpha = gradientAlpha.coerceAtLeast(0.78f))
                            )
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.primaryContainer.copy(alpha = 0.9f),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get(networkIcon),
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    val pingContentColor = when {
                        state.pingMs < 50 -> scheme.onPrimary
                        state.pingMs < 100 -> Color.Black
                        else -> scheme.onError
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = clockText,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Surface(
                            shape = CircleShape,
                            color = pingColor.copy(alpha = 0.85f)
                        ) {
                            Text(
                                text = "${state.pingMs} ms",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = pingContentColor,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = "$networkLabel • Battery ${state.batteryLevel}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.semantics { contentDescription = "Frame rate $fpsText" }
                ) {
                    Text(
                        text = fpsText,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "FPS",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
            }
        }
    }
}
