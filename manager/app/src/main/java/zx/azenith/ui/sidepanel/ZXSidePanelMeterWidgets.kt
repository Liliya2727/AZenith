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

import androidx.compose.animation.animateColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import zx.azenith.ui.util.KEY_SIDEPANEL_BANNER_IMAGE
import zx.azenith.ui.util.getBannerGradientAlpha
import zx.azenith.ui.util.getSidepanelBannerImage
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
    isMerged: Boolean
) {
    val scheme = MaterialTheme.colorScheme
    val fpsText = heldFpsText(state)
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
    val lastTap = stringResource(
        if (isRecording) R.string.sidepanel_stop_recording else R.string.sidepanel_start_recording
    )
    val noActiveGameMsg = stringResource(R.string.sidepanel_toast_no_active_game)
    val triggerFpsRecord: () -> Unit = {
        if (!state.recordGameActive && !isRecording) {
            state.showToast(noActiveGameMsg)
        } else {
            state.onToggleRecord?.invoke()
        }
    }

    val inner: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedContent(
                targetState = finished,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(220)) +
                        scaleIn(initialScale = 0.96f, animationSpec = tween(220))) togetherWith
                        (fadeOut(animationSpec = tween(160)) +
                            scaleOut(targetScale = 0.96f, animationSpec = tween(160)))
                },
                label = "FrameRateRow"
            ) { isFinishedState ->
                if (isFinishedState) {
                    val outcome = state.recordFinishedOutcome
                    val isSaved = outcome != "too_short" && outcome != "incomplete"
                    val container = when (outcome) {
                        "too_short" -> scheme.errorContainer
                        "incomplete" -> scheme.tertiaryContainer
                        else -> scheme.primaryContainer
                    }
                    val content = when (outcome) {
                        "too_short" -> scheme.onErrorContainer
                        "incomplete" -> scheme.onTertiaryContainer
                        else -> scheme.onPrimaryContainer
                    }
                    val iconName = when (outcome) {
                        "too_short" -> "close"
                        "incomplete" -> "warning"
                        else -> "check"
                    }
                    val titleText = when (outcome) {
                        "too_short" -> "Recording discarded"
                        else -> "Recording saved"
                    }
                    val subtitleText = when (outcome) {
                        "too_short" -> "Too short to save"
                        "incomplete" -> "Partial session data"
                        else -> "Ready in Framerate Data"
                    }
                    val chipText = when (outcome) {
                        "too_short" -> "Discarded"
                        "incomplete" -> "Partial"
                        else -> "Saved"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isMerged) Modifier.padding(start = 2.dp, end = 2.dp)
                                else Modifier
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SidePanelMorphBadge(
                                active = isSaved,
                                inactiveShape = SidePanelExpressiveShapes.Cookie9,
                                activeShape = SidePanelExpressiveShapes.SoftBurst,
                                containerColor = container,
                                size = 38.dp
                            ) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get(iconName),
                                    contentDescription = null,
                                    tint = content,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = titleText,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = container
                        ) {
                            Text(
                                text = chipText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = content,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                } else {
                    val recAccent = scheme.error
                    val isDisabled = !state.recordGameActive && !isRecording
                    val recTransition = updateTransition(targetState = isRecording, label = "FpsRecState")
                    val badgeBg by recTransition.animateColor(
                        transitionSpec = { tween(220) },
                        label = "FpsRecBadgeBg"
                    ) { rec -> if (rec) recAccent else scheme.primaryContainer }
                    val badgeFg by recTransition.animateColor(
                        transitionSpec = { tween(220) },
                        label = "FpsRecBadgeFg"
                    ) { rec -> if (rec) scheme.onError else scheme.onPrimaryContainer }
                    val btnBg by recTransition.animateColor(
                        transitionSpec = { tween(220) },
                        label = "FpsRecBtnBg"
                    ) { rec -> if (rec) recAccent else scheme.primaryContainer }
                    val btnFg by recTransition.animateColor(
                        transitionSpec = { tween(220) },
                        label = "FpsRecBtnFg"
                    ) { rec -> if (rec) scheme.onError else scheme.onPrimaryContainer }
                    val btnCorner by recTransition.animateDp(
                        transitionSpec = { spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow) },
                        label = "FpsRecBtnCorner"
                    ) { rec -> if (rec) 10.dp else 18.dp }
                    val dotCorner by recTransition.animateDp(
                        transitionSpec = { spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium) },
                        label = "FpsRecDotCorner"
                    ) { rec -> if (rec) 2.dp else 4.dp }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SidePanelMorphBadge(
                                active = isRecording,
                                inactiveShape = SidePanelExpressiveShapes.Cookie9,
                                activeShape = SidePanelExpressiveShapes.SoftBurst,
                                containerColor = badgeBg,
                                size = 38.dp
                            ) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get("monitoring"),
                                    contentDescription = null,
                                    tint = badgeFg,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.sidepanel_fps_record_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isRecording) {
                                        stringResource(R.string.screenrec_recording_timer, elapsedText)
                                    } else {
                                        stringResource(R.string.sidepanel_fps_record_desc)
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = if (isRecording) recAccent else scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        val btnShape = RoundedCornerShape(btnCorner)
                        Surface(
                            shape = btnShape,
                            color = btnBg,
                            contentColor = btnFg,
                            modifier = Modifier
                                .alpha(if (isDisabled) 0.5f else 1f)
                                .clip(btnShape)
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
                                        .clip(RoundedCornerShape(dotCorner))
                                        .background(if (isRecording) scheme.onError else recAccent)
                                )
                                Text(
                                    text = stringResource(if (isRecording) R.string.common_stop else R.string.common_start),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isMerged) {
        inner()
    } else {
        M3WidgetCard(
            onClick = if (!finished) triggerFpsRecord else null
        ) {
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
                    text = stringResource(R.string.common_record),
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
    isMerged: Boolean
) {
    val scheme = MaterialTheme.colorScheme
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
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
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
                SidePanelPolygonBadge(
                    shape = SidePanelExpressiveShapes.Cookie9,
                    containerColor = scheme.primaryContainer,
                    size = 38.dp
                ) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("wifi_tethering"),
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.sidepanel_network_accel),
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface
                )
            }

            Text(
                text = "${state.pingMs} ms",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = scheme.primary
            )
        }
    }
}

@Composable
internal fun ThermalBatteryWidget(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val isActive = state.isBypassChargingActive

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
                SidePanelPolygonBadge(
                    shape = SidePanelExpressiveShapes.Cookie6,
                    containerColor = scheme.tertiaryContainer,
                    size = 38.dp
                ) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("thermostat"),
                        contentDescription = null,
                        tint = scheme.onTertiaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.section_power_thermal),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface
                    )
                    Text(
                        text = stringResource(
                            R.string.sidepanel_thermal_battery_status,
                            state.tempCelsius,
                            state.batteryLevel
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = if (isActive) "Active" else "${state.tempCelsius}°C",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = if (isActive) scheme.primary else scheme.onSurface
            )
        }
    }
}

@Composable
fun NetworkClockWidget(
    state: ZXSidePanelStateHolder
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

    val isConnected = state.isWifiNetwork || state.isCellularNetwork
    val networkIcon = if (state.isWifiNetwork) "wifi" else "signal_cellular_alt"
    val networkLabel = if (state.isWifiNetwork) "Wi-Fi" else if (state.isCellularNetwork) "Cellular" else "Offline"
    val targetPingColor = when {
        state.pingMs < 50 -> scheme.primary
        state.pingMs < 100 -> Color(0xFFFFB300)
        else -> scheme.error
    }
    val targetPingContentColor = when {
        state.pingMs < 50 -> scheme.onPrimary
        state.pingMs < 100 -> Color.Black
        else -> scheme.onError
    }
    val pingBg by animateColorAsState(
        targetValue = targetPingColor.copy(alpha = 0.9f),
        animationSpec = tween(260),
        label = "BannerPingBg"
    )
    val pingFg by animateColorAsState(
        targetValue = targetPingContentColor,
        animationSpec = tween(260),
        label = "BannerPingFg"
    )

    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
    }
    var bannerUri by remember { mutableStateOf(context.getSidepanelBannerImage()) }
    val gradientAlpha = remember { context.getBannerGradientAlpha() }
    val fpsText = heldFpsText(state)

    androidx.compose.runtime.DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_SIDEPANEL_BANNER_IMAGE) {
                bannerUri = context.getSidepanelBannerImage()
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    M3WidgetCard(
        contentPadding = PaddingValues(0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f)
        ) {
            Crossfade(
                targetState = bannerUri,
                animationSpec = tween(durationMillis = 380),
                label = "SidepanelLiveBannerFade"
            ) { currentUri ->
                MediaBannerRenderer(
                    uriString = currentUri,
                    modifier = Modifier.fillMaxSize()
                )
            }
            val bottomScrimAlpha = gradientAlpha.coerceAtLeast(0.92f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.38f to scheme.surfaceContainerLow.copy(alpha = 0.22f),
                            0.72f to scheme.surfaceContainerLow.copy(alpha = 0.72f),
                            1.0f to scheme.surfaceContainerLow.copy(alpha = bottomScrimAlpha)
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SidePanelMorphBadge(
                    active = isConnected,
                    inactiveShape = SidePanelExpressiveShapes.Circle,
                    activeShape = SidePanelExpressiveShapes.Cookie9,
                    containerColor = if (isConnected) {
                        scheme.primaryContainer.copy(alpha = 0.94f)
                    } else {
                        scheme.surfaceContainerHighest.copy(alpha = 0.9f)
                    },
                    size = 38.dp
                ) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get(networkIcon),
                        contentDescription = null,
                        tint = if (isConnected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        AnimatedContent(
                            targetState = clockText,
                            transitionSpec = {
                                (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 })
                                    .togetherWith(fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 3 })
                            },
                            label = "BannerClockTick"
                        ) { targetClock ->
                            Text(
                                text = targetClock,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = scheme.onSurface
                            )
                        }
                        AnimatedVisibility(
                            visible = isConnected,
                            enter = fadeIn(tween(180)) + expandHorizontally(),
                            exit = fadeOut(tween(140)) + shrinkHorizontally(),
                            label = "BannerPingPillVisibility"
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = pingBg
                            ) {
                                Text(
                                    text = "${state.pingMs} ms",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.sp,
                                        lineHeight = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = pingFg,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(
                            R.string.sidepanel_network_battery_status,
                            networkLabel,
                            state.batteryLevel
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val fpsContentDesc = stringResource(R.string.cd_frame_rate_value, fpsText)
                Row(
                    modifier = Modifier
                        .padding(end = 2.dp)
                        .semantics { contentDescription = fpsContentDesc },
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = fpsText,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = scheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "FPS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
            }
        }
    }
}
