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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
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
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun SidePanelWidgetContent(
    widgetId: String,
    state: ZXSidePanelStateHolder,
    isMerged: Boolean = false
) {
    when (widgetId) {
        "fpsHeader" -> FpsMeterWidget(state, isMerged)
        "speedometers" -> SpeedometersWidget(state, isMerged)
        "profileSwitch" -> ProfileSegmentedWidget(state, isMerged)
        "refreshRate" -> RefreshRateWidget(state)
        "nowPlaying" -> NowPlayingWidget(state)
        "screenRecord" -> ScreenRecordWidget(state)
        "sliders" -> BrightnessVolumeSliderWidget(state)
        "quickTools" -> QuickToolsWidget(state)
        "antiInterference" -> AntiInterferenceWidget(state)
        "liveMonitor" -> LiveMonitorWidget(state)
        "crosshair" -> CrosshairWidget(state)
        "displayTouch" -> DisplayTouchWidget(state)
        "networkPing" -> NetworkPingWidget(state)
        "thermalBattery" -> ThermalBatteryWidget(state)
        "networkClock" -> NetworkClockWidget(state)
    }
}

@Composable
private fun ProfileSegmentedWidget(
    state: ZXSidePanelStateHolder,
    isMerged: Boolean
) {
    val scheme = MaterialTheme.colorScheme
    val perfLabel = stringResource(
        if (state.isLiteMode) R.string.preset_perf_lite else R.string.Profile_Performance
    )
    val profiles = listOf(
        "saving" to stringResource(R.string.preset_eco),
        "balanced" to stringResource(R.string.Profile_Balanced),
        "performance" to perfLabel
    )

    val inner: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Auto Mode + Current Running Profile + Profile Session Duration Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val autoChipContainer by animateColorAsState(
                    targetValue = if (state.isAutoMode) scheme.tertiaryContainer else scheme.surfaceContainerHighest,
                    animationSpec = tween(durationMillis = 220),
                    label = "AutoModeChipContainer"
                )
                val autoChipContent by animateColorAsState(
                    targetValue = if (state.isAutoMode) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
                    animationSpec = tween(durationMillis = 220),
                    label = "AutoModeChipContent"
                )

                Surface(
                    shape = CircleShape,
                    color = autoChipContainer,
                    contentColor = autoChipContent,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { state.toggleAutoMode() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get(if (state.isAutoMode) "auto_fix_high" else "tune"),
                            contentDescription = null,
                            tint = autoChipContent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(if (state.isAutoMode) R.string.sidepanel_auto_mode else R.string.sidepanel_manual_mode),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = autoChipContent,
                            maxLines = 1
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHighest,
                    contentColor = scheme.onSurfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("schedule"),
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = state.profileDurationText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum"
                            ),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                profiles.forEach { (id, label) ->
                    val isSelected = state.activeProfile == id
                    val containerColor by animateColorAsState(
                        targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                        animationSpec = tween(durationMillis = 250),
                        label = "ProfileContainerColor"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                        animationSpec = tween(durationMillis = 250),
                        label = "ProfileContentColor"
                    )
                    val shape = RoundedCornerShape(16.dp)

                    Surface(
                        shape = shape,
                        color = containerColor,
                        contentColor = contentColor,
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer {
                                alpha = if (!isSelected && state.isAutoMode && state.isRootAvailable) 0.72f else 1f
                            }
                            .clip(shape)
                            .clickable { state.selectPerformanceProfile(id) }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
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
private fun RefreshRateWidget(
    state: ZXSidePanelStateHolder
) {
    val rates = state.supportedRefreshRates
    if (rates.size <= 1) return
    val scheme = MaterialTheme.colorScheme
    val currentHz = state.currentRefreshRate

    M3WidgetCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHighest,
                    contentColor = scheme.onSurface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("speed"),
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(R.string.sidepanel_refresh_rate),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
                val pendingHz = state.pendingRefreshRateHz
                val isApplying = pendingHz != null
                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHighest
                ) {
                    AnimatedContent(
                        targetState = pendingHz,
                        transitionSpec = {
                            fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                        },
                        label = "RefreshRateBadgeState"
                    ) { targetPending ->
                        if (targetPending != null) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(11.dp),
                                    strokeWidth = 1.8.dp,
                                    color = scheme.primary
                                )
                                Text(
                                    text = "$targetPending Hz",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = scheme.primary,
                                    maxLines = 1
                                )
                            }
                        } else {
                            Text(
                                text = "$currentHz Hz",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = scheme.primary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            val rowModifier = if (rates.size > 4) {
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            } else {
                Modifier.fillMaxWidth()
            }

            val pendingHz = state.pendingRefreshRateHz
            val isApplying = pendingHz != null

            Row(
                modifier = rowModifier,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rates.forEach { hz ->
                    val isPendingTarget = pendingHz != null && kotlin.math.abs(hz - pendingHz) <= 2
                    val isSelected = if (isApplying) isPendingTarget else kotlin.math.abs(hz - currentHz) <= 2
                    val containerColor by animateColorAsState(
                        targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                        animationSpec = tween(durationMillis = 220),
                        label = "RefreshRateChipBg"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                        animationSpec = tween(durationMillis = 220),
                        label = "RefreshRateChipFg"
                    )
                    val chipAlpha by animateFloatAsState(
                        targetValue = if (isApplying && !isPendingTarget) 0.55f else 1f,
                        animationSpec = tween(durationMillis = 180),
                        label = "RefreshRateChipAlpha"
                    )
                    val shape = RoundedCornerShape(12.dp)
                    Surface(
                        shape = shape,
                        color = containerColor,
                        contentColor = contentColor,
                        modifier = (if (rates.size <= 4) Modifier.weight(1f) else Modifier.widthIn(min = 56.dp))
                            .alpha(chipAlpha)
                            .clip(shape)
                            .clickable(enabled = !isApplying) { state.selectRefreshRate(hz) }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = isPendingTarget,
                                transitionSpec = {
                                    fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                                },
                                label = "RefreshRateChipContent"
                            ) { loadingThisChip ->
                                if (loadingThisChip) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = contentColor
                                    )
                                } else {
                                    Text(
                                        text = "${hz}Hz",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = contentColor,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingWidget(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val np = state.nowPlaying

    val playBtnContainer by animateColorAsState(
        targetValue = if (np.isPlaying) scheme.primary else scheme.primaryContainer,
        animationSpec = tween(200),
        label = "NowPlayingPlayBg"
    )
    val playBtnContent by animateColorAsState(
        targetValue = if (np.isPlaying) scheme.onPrimary else scheme.onPrimaryContainer,
        animationSpec = tween(200),
        label = "NowPlayingPlayFg"
    )

    val canSeek = np.hasMedia && np.durationMs > 0L
    var isDraggingSeek by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var livePositionMs by remember { mutableLongStateOf(np.positionMs) }

    LaunchedEffect(np.positionMs, np.positionUpdateTimeMs, np.isPlaying, np.durationMs, np.playbackSpeed) {
        fun computePos(): Long {
            if (!np.hasMedia || np.durationMs <= 0L) return 0L
            val base = np.positionMs
            val computed = if (np.isPlaying && np.positionUpdateTimeMs > 0L) {
                val delta = (android.os.SystemClock.elapsedRealtime() - np.positionUpdateTimeMs).coerceAtLeast(0L)
                base + (delta * np.playbackSpeed).toLong()
            } else {
                base
            }
            return computed.coerceIn(0L, np.durationMs)
        }
        livePositionMs = computePos()
        if (np.isPlaying && np.durationMs > 0L) {
            while (isActive) {
                delay(500L)
                if (!isDraggingSeek) {
                    livePositionMs = computePos()
                }
            }
        }
    }

    val displayFraction = if (isDraggingSeek) {
        dragFraction
    } else if (canSeek) {
        (livePositionMs.toFloat() / np.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val displayPosMs = if (isDraggingSeek && canSeek) {
        (dragFraction * np.durationMs).toLong().coerceIn(0L, np.durationMs)
    } else {
        livePositionMs
    }

    M3WidgetCard(
        onClick = if (!np.hasMedia && !np.listenerEnabled) {
            { state.onMediaActionRequest?.invoke("open_access") }
        } else null
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (np.artwork != null && np.hasMedia) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.primaryContainer,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Image(
                            bitmap = np.artwork,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    SidePanelPolygonBadge(
                        shape = SidePanelExpressiveShapes.Cookie6,
                        containerColor = scheme.primaryContainer,
                        size = 38.dp
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("music_note"),
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = if (np.hasMedia) np.title.ifBlank { stringResource(R.string.sidepanel_unknown_track) } else stringResource(R.string.sidepanel_nothing_playing),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            np.hasMedia -> np.artist.ifBlank { if (np.isPlaying) "Playing" else "Paused" }
                            !np.listenerEnabled -> "Tap to allow media access"
                            else -> "No active media"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { state.onMediaActionRequest?.invoke("prev") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("skip_previous"),
                            contentDescription = stringResource(R.string.prev),
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    SidePanelMorphBadge(
                        active = np.isPlaying,
                        inactiveShape = SidePanelExpressiveShapes.Circle,
                        activeShape = SidePanelExpressiveShapes.Cookie12,
                        containerColor = playBtnContainer,
                        size = 34.dp,
                        onClick = { state.onMediaActionRequest?.invoke("play_pause") }
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get(if (np.isPlaying) "pause" else "play_arrow"),
                            contentDescription = if (np.isPlaying) "Pause" else "Play",
                            tint = playBtnContent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { state.onMediaActionRequest?.invoke("next") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("skip_next"),
                            contentDescription = stringResource(R.string.next),
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = formatMediaTime(displayPosMs),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1
                )
                val waveAmplitudeDp by animateDpAsState(
                    targetValue = if (np.isPlaying && !isDraggingSeek && canSeek) 2.2.dp else 0.dp,
                    animationSpec = tween(durationMillis = 260),
                    label = "NowPlayingWaveAmp"
                )
                val handleHeightDp by animateDpAsState(
                    targetValue = if (isDraggingSeek) 16.dp else 13.dp,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
                    label = "NowPlayingHandleHeight"
                )
                val waveTransition = rememberInfiniteTransition(label = "NowPlayingWavePhase")
                val wavePhase by waveTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = (2.0 * PI).toFloat(),
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1200, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "NowPlayingWavePhaseVal"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .pointerInput(canSeek, np.durationMs) {
                            if (!canSeek) return@pointerInput
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                val targetMs = (frac * np.durationMs).toLong()
                                livePositionMs = targetMs
                                state.onMediaSeekRequest?.invoke(targetMs)
                            }
                        }
                        .pointerInput(canSeek, np.durationMs) {
                            if (!canSeek) return@pointerInput
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    isDraggingSeek = true
                                    dragFraction = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    dragFraction = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                },
                                onDragEnd = {
                                    val targetMs = (dragFraction * np.durationMs).toLong()
                                    livePositionMs = targetMs
                                    isDraggingSeek = false
                                    state.onMediaSeekRequest?.invoke(targetMs)
                                },
                                onDragCancel = {
                                    isDraggingSeek = false
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val activeColor = scheme.primary
                    val inactiveColor = scheme.surfaceContainerHighest
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val centerY = size.height / 2f
                        val strokePx = 3.dp.toPx()
                        val handleW = 3.5.dp.toPx()
                        val handleH = handleHeightDp.toPx()
                        val gapPx = 3.5.dp.toPx()
                        val minX = handleW / 2f
                        val maxX = (size.width - handleW / 2f).coerceAtLeast(minX)
                        val handleX = minX + (maxX - minX) * displayFraction

                        // Active wavy track (left of handle)
                        val activeEndX = (handleX - handleW / 2f - gapPx).coerceAtLeast(0f)
                        if (activeEndX > strokePx) {
                            val ampPx = waveAmplitudeDp.toPx()
                            val wavelengthPx = 18.dp.toPx()
                            val wavePath = Path()
                            val stepPx = 2.dp.toPx().coerceAtLeast(1f)
                            var x = strokePx / 2f
                            var first = true
                            while (x <= activeEndX) {
                                val fade = ((activeEndX - x) / (6.dp.toPx())).coerceIn(0f, 1f)
                                val y = centerY + sin((x / wavelengthPx) * (2.0 * PI) - wavePhase).toFloat() * ampPx * fade
                                if (first) {
                                    wavePath.moveTo(x, y)
                                    first = false
                                } else {
                                    wavePath.lineTo(x, y)
                                }
                                x += stepPx
                            }
                            if (!first) {
                                wavePath.lineTo(activeEndX, centerY)
                                drawPath(
                                    path = wavePath,
                                    color = activeColor,
                                    style = Stroke(
                                        width = strokePx,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }

                        // Inactive straight track (right of handle)
                        val inactiveStartX = (handleX + handleW / 2f + gapPx).coerceAtMost(size.width)
                        if (size.width - inactiveStartX > strokePx) {
                            drawLine(
                                color = inactiveColor,
                                start = Offset(inactiveStartX, centerY),
                                end = Offset(size.width - strokePx / 2f, centerY),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round
                            )
                        }

                        // Vertical rounded bar handle
                        drawRoundRect(
                            color = activeColor,
                            topLeft = Offset(handleX - handleW / 2f, centerY - handleH / 2f),
                            size = Size(handleW, handleH),
                            cornerRadius = CornerRadius(handleW / 2f, handleW / 2f)
                        )
                    }
                }
                Text(
                    text = formatMediaTime(if (canSeek) np.durationMs else 0L),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

private fun formatMediaTime(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

@Composable
private fun BrightnessVolumeSliderWidget(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    var isDraggingBrightness by remember { mutableStateOf(false) }
    var brightnessFraction by remember {
        mutableFloatStateOf((state.brightness / 100f).coerceIn(0.05f, 1f))
    }
    LaunchedEffect(state.brightness) {
        if (!isDraggingBrightness) {
            brightnessFraction = (state.brightness / 100f).coerceIn(0.05f, 1f)
        }
    }
    val brightnessPercent = (brightnessFraction * 100).roundToInt().coerceIn(5, 100)
    val brightnessIcon = when {
        state.autoBrightness -> Icons.Rounded.BrightnessAuto
        brightnessFraction < 0.33f -> Icons.Rounded.BrightnessLow
        brightnessFraction < 0.66f -> Icons.Rounded.BrightnessMedium
        else -> Icons.Rounded.BrightnessHigh
    }

    var isDraggingVolume by remember { mutableStateOf(false) }
    var volumeFraction by remember {
        mutableFloatStateOf(if (state.muted) 0f else (state.volume / 100f).coerceIn(0f, 1f))
    }
    LaunchedEffect(state.volume, state.muted) {
        if (!isDraggingVolume) {
            volumeFraction = if (state.muted) 0f else (state.volume / 100f).coerceIn(0f, 1f)
        }
    }
    val volumePercent = if (state.muted) 0 else (volumeFraction * 100).roundToInt().coerceIn(0, 100)
    val volumeIcon = when {
        state.muted || volumeFraction <= 0.01f -> Icons.AutoMirrored.Rounded.VolumeOff
        volumeFraction < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
        else -> Icons.AutoMirrored.Rounded.VolumeUp
    }

    M3WidgetCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ConnectedFilledSlider(
                    icon = brightnessIcon,
                    label = stringResource(if (state.autoBrightness) R.string.sidepanel_auto_brightness else R.string.sidepanel_brightness),
                    valueText = "$brightnessPercent%",
                    value = brightnessFraction,
                    minFraction = 0.05f,
                    accent = scheme.tertiary,
                    onAccent = scheme.onTertiary,
                    onIconClick = { state.toggleAutoBrightness() },
                    onValueChange = { newFraction ->
                        isDraggingBrightness = true
                        brightnessFraction = newFraction.coerceIn(0.05f, 1f)
                        state.updateHorizontalBrightness((brightnessFraction * 100).roundToInt().coerceIn(5, 100))
                    },
                    onValueChangeFinished = {
                        isDraggingBrightness = false
                        state.commitHorizontalBrightness((brightnessFraction * 100).roundToInt().coerceIn(5, 100))
                    },
                    modifier = Modifier.weight(1f)
                )
                SidePanelMorphBadge(
                    active = state.autoBrightness,
                    inactiveShape = SidePanelExpressiveShapes.Circle,
                    activeShape = SidePanelExpressiveShapes.Sunny,
                    containerColor = if (state.autoBrightness) scheme.tertiaryContainer else scheme.surfaceContainerHighest,
                    size = 40.dp,
                    onClick = { state.toggleAutoBrightness() }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrightnessAuto,
                        contentDescription = stringResource(R.string.sidepanel_auto_brightness),
                        tint = if (state.autoBrightness) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ConnectedFilledSlider(
                    icon = volumeIcon,
                    label = stringResource(R.string.sidepanel_volume),
                    valueText = if (state.muted) stringResource(R.string.sidepanel_muted) else "$volumePercent%",
                    value = volumeFraction,
                    minFraction = 0f,
                    accent = if (state.muted) scheme.onSurfaceVariant else scheme.primary,
                    onAccent = if (state.muted) scheme.surface else scheme.onPrimary,
                    onIconClick = { state.toggleMuteAudio() },
                    onValueChange = { newFraction ->
                        isDraggingVolume = true
                        volumeFraction = newFraction.coerceIn(0f, 1f)
                        if (state.muted && volumeFraction > 0.01f) {
                            state.muted = false
                        }
                        state.updateHorizontalVolume((volumeFraction * 100).roundToInt().coerceIn(0, 100))
                    },
                    onValueChangeFinished = {
                        isDraggingVolume = false
                        state.commitHorizontalVolume((volumeFraction * 100).roundToInt().coerceIn(0, 100))
                    },
                    modifier = Modifier.weight(1f)
                )
                SidePanelMorphBadge(
                    active = state.muted,
                    inactiveShape = SidePanelExpressiveShapes.Circle,
                    activeShape = SidePanelExpressiveShapes.Slanted,
                    containerColor = if (state.muted) scheme.errorContainer else scheme.surfaceContainerHighest,
                    size = 40.dp,
                    onClick = { state.toggleMuteAudio() }
                ) {
                    Icon(
                        imageVector = if (state.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = stringResource(if (state.muted) R.string.sidepanel_unmute else R.string.sidepanel_mute),
                        tint = if (state.muted) scheme.onErrorContainer else scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectedFilledSlider(
    icon: ImageVector,
    label: String,
    valueText: String,
    value: Float,
    minFraction: Float,
    accent: Color,
    onAccent: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    onIconClick: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pagerLock = LocalSidePanelPagerLock.current
    var lastHapticBucket by remember { mutableIntStateOf(-1) }
    val clamped = value.coerceIn(0f, 1f)

    fun emitFromX(x: Float, widthPx: Float) {
        if (widthPx <= 0f) return
        val rawFrac = (x / widthPx).coerceIn(0f, 1f)
        val next = (if (isRtl) 1f - rawFrac else rawFrac).coerceIn(minFraction, 1f)
        val bucket = (next * 20f).roundToInt()
        if (bucket != lastHapticBucket) {
            lastHapticBucket = bucket
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        onValueChange(next)
    }

    @Composable
    fun SliderContentRow(
        iconColor: Color,
        labelColor: Color,
        valueColor: Color,
        interactive: Boolean,
        rowModifier: Modifier = Modifier
    ) {
        Row(
            modifier = rowModifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .then(
                            if (interactive && onIconClick != null) {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onIconClick
                                )
                            } else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = if (interactive) label else null,
                        tint = iconColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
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
            .height(40.dp)
            .clip(CircleShape)
            .background(scheme.surfaceContainerHighest)
            .sidePanelSliderDrag(
                minFraction, isRtl,
                enabled = true,
                onPagerLock = pagerLock,
                onDragAt = { x, w -> emitFromX(x, w) },
                onDragFinish = { onValueChangeFinished() }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        // Base content (visible on unfilled track)
        SliderContentRow(
            iconColor = accent,
            labelColor = scheme.onSurface,
            valueColor = scheme.onSurfaceVariant,
            interactive = false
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

        // Clipped contrast overlay (exact pixel split on filled pill so text never clashes)
        SliderContentRow(
            iconColor = onAccent,
            labelColor = onAccent,
            valueColor = onAccent,
            interactive = true,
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
private fun QuickToolsWidget(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    M3WidgetCard(
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(R.string.sidepanel_quick_access_tools),
            style = MaterialTheme.typography.titleSmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.visibleQuickTools.forEach { tool ->
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = when {
                        isPressed -> 0.96f
                        tool.active -> 1.03f
                        else -> 1f
                    },
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
                    label = "QuickToolScale"
                )
                val containerColor by animateColorAsState(
                    targetValue = if (tool.active) scheme.primaryContainer else scheme.surfaceContainerHigh,
                    animationSpec = tween(durationMillis = 250),
                    label = "QuickToolContainer"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (tool.active) scheme.onPrimaryContainer else scheme.onSurface,
                    animationSpec = tween(durationMillis = 250),
                    label = "QuickToolContent"
                )
                val shape = RoundedCornerShape(20.dp)

                Surface(
                    shape = shape,
                    color = containerColor,
                    contentColor = contentColor,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(shape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = androidx.compose.material3.ripple(),
                            onClick = { state.triggerQuickTool(tool.id) }
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get(tool.icon),
                            contentDescription = tool.name,
                            tint = contentColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = tool.name.substringBefore(" "),
                            style = MaterialTheme.typography.labelSmall,
                            color = contentColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AntiInterferenceWidget(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    M3WidgetCard(
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(R.string.sidepanel_anti_interference),
            style = MaterialTheme.typography.titleSmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.visibleAntiInterference.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { item ->
                        M3ToggleTile(
                            active = item.active,
                            onClick = { state.toggleAntiInterference(item.id) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.Start
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get(item.icon),
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    if (item.active) {
                                        Icon(
                                            imageVector = ZXSidePanelIcons.get("check_circle"),
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .graphicsLayer { alpha = 0.8f }
                                        )
                                    }
                                }
                                val itemLabel = when (item.id) {
                                    "dnd" -> stringResource(R.string.sidepanel_tool_dnd)
                                    "gesture_lock" -> stringResource(R.string.sidepanel_tool_lock_gesture)
                                    else -> item.name
                                }
                                Text(
                                    text = itemLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CrosshairWidget(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val styles = remember {
        listOf(
            "dot" to R.string.crosshair_style_dot,
            "cross" to R.string.crosshair_style_cross,
            "circle" to R.string.crosshair_style_circle,
            "chevron" to R.string.crosshair_style_angle
        )
    }

    M3WidgetCard(
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { state.openSubscreen("crosshair") }
                    ),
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
                            imageVector = ZXSidePanelIcons.get("my_location"),
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.crosshair_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                M3ExpressiveSwitch(
                    checked = state.crosshair.enabled,
                    onCheckedChange = { state.toggleCrosshairQuick() }
                )

                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { state.openSubscreen("crosshair") }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("chevron_right"),
                            contentDescription = stringResource(R.string.sidepanel_open_crosshair_settings),
                            tint = scheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            styles.forEach { (id, labelRes) ->
                val isSelected = state.crosshair.style == id
                val scale by animateFloatAsState(
                    targetValue = if (isSelected) 1.05f else 1f,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
                    label = "CrosshairStyleScale"
                )
                val containerColor by animateColorAsState(
                    targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHigh,
                    animationSpec = tween(durationMillis = 250),
                    label = "CrosshairStyleContainer"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                    animationSpec = tween(durationMillis = 250),
                    label = "CrosshairStyleContent"
                )
                val shape = RoundedCornerShape(16.dp)

                Surface(
                    shape = shape,
                    color = containerColor,
                    contentColor = contentColor,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(shape)
                        .clickable { state.setCrosshairStyle(id) }
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DisplayTouchWidget(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val filters = remember {
        listOf(
            "standard" to R.string.color_filter_standard,
            "hdr" to R.string.color_preset_vivid,
            "night" to R.string.color_filter_night_vision,
            "warm" to R.string.color_filter_eye_comfort
        )
    }

    M3WidgetCard(
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { state.openSubscreen("display") }
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = scheme.secondaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("display_settings"),
                            contentDescription = null,
                            tint = scheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.color_scheme),
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface
                )
            }

            Surface(
                shape = CircleShape,
                color = scheme.surfaceContainerHigh,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { state.openSubscreen("display") }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("chevron_right"),
                        contentDescription = stringResource(R.string.sidepanel_open_display_settings),
                        tint = scheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filters.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { (id, labelRes) ->
                        val isSelected = state.visualFilter == id
                        val containerColor by animateColorAsState(
                            targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHigh,
                            animationSpec = tween(durationMillis = 250),
                            label = "DisplayFilterContainer"
                        )
                        val contentColor by animateColorAsState(
                            targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                            animationSpec = tween(durationMillis = 250),
                            label = "DisplayFilterContent"
                        )
                        val shape = RoundedCornerShape(20.dp)

                        Surface(
                            shape = shape,
                            color = containerColor,
                            contentColor = contentColor,
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .clickable { state.selectVisualFilter(id) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = contentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("check"),
                                        contentDescription = null,
                                        tint = contentColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
