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

package zx.azenith.ui.sidepanel

import androidx.compose.ui.res.stringResource
import zx.azenith.R
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale

private fun formatElapsedRec(elapsedSec: Long): String {
    val safe = elapsedSec.coerceAtLeast(0L)
    val mins = safe / 60L
    val secs = safe % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

@Composable
private fun rememberRecElapsedSeconds(isRecording: Boolean, startMs: Long): Long {
    var elapsedSec by remember(isRecording, startMs) { mutableLongStateOf(0L) }
    LaunchedEffect(isRecording, startMs) {
        if (!isRecording || startMs <= 0L) {
            elapsedSec = 0L
            return@LaunchedEffect
        }
        while (isActive) {
            elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(0L)
            delay(500L)
        }
    }
    return elapsedSec
}

@Composable
fun ScreenRecordWidget(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val isRec = state.isScreenRecording
    val elapsedSec = rememberRecElapsedSeconds(isRec, state.screenRecordStartMs)
    val timerText = formatElapsedRec(elapsedSec)

    val recAccent = scheme.error
    val recTransition = updateTransition(targetState = isRec, label = "ScreenRecState")
    val badgeBg by recTransition.animateColor(
        transitionSpec = { tween(220) },
        label = "ScreenRecBadgeBg"
    ) { rec -> if (rec) recAccent else scheme.primaryContainer }
    val badgeFg by recTransition.animateColor(
        transitionSpec = { tween(220) },
        label = "ScreenRecBadgeFg"
    ) { rec -> if (rec) scheme.onError else scheme.onPrimaryContainer }
    val btnBg by recTransition.animateColor(
        transitionSpec = { tween(220) },
        label = "ScreenRecBtnBg"
    ) { rec -> if (rec) recAccent else scheme.primaryContainer }
    val btnFg by recTransition.animateColor(
        transitionSpec = { tween(220) },
        label = "ScreenRecBtnFg"
    ) { rec -> if (rec) scheme.onError else scheme.onPrimaryContainer }
    val btnCorner by recTransition.animateDp(
        transitionSpec = { spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow) },
        label = "ScreenRecBtnCorner"
    ) { rec -> if (rec) 10.dp else 18.dp }
    val dotCorner by recTransition.animateDp(
        transitionSpec = { spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium) },
        label = "ScreenRecDotCorner"
    ) { rec -> if (rec) 2.dp else 4.dp }

    val resLabel = when (state.screenRecResolution) {
        "1080p" -> "1080"
        "native" -> "Native"
        else -> "720"
    }
    val specText = "$resLabel@${state.screenRecFps} ${state.screenRecBitrateMbps}Mbps"

    M3WidgetCard(
        onClick = { state.openSubscreen("screenRecord") }
    ) {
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
                    active = isRec,
                    inactiveShape = SidePanelExpressiveShapes.Cookie6,
                    activeShape = SidePanelExpressiveShapes.SoftBurst,
                    containerColor = badgeBg,
                    size = 38.dp
                ) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("videocam"),
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.screenrec_widget_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isRec) stringResource(R.string.screenrec_recording_timer, timerText) else specText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = if (isRec) recAccent else scheme.onSurfaceVariant,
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
                    .clip(btnShape)
                    .clickable { state.toggleScreenRecord() }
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
                            .background(if (isRec) scheme.onError else recAccent)
                    )
                    Text(
                        text = stringResource(if (isRec) R.string.common_stop else R.string.common_start),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
fun ScreenRecordFloatingIndicator(
    state: ZXSidePanelStateHolder,
    onStopClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val elapsedSec = rememberRecElapsedSeconds(state.isScreenRecording, state.screenRecordStartMs)
    val timerText = formatElapsedRec(elapsedSec)

    // Blink at 1 Hz in lockstep with the elapsed timer so the overlay window
    // does not force 60/120fps SurfaceFlinger recomposition over the game.
    val dotAlpha = if (elapsedSec % 2L == 0L) 1f else 0.35f

    Surface(
        shape = CircleShape,
        color = scheme.surfaceContainerHigh.copy(alpha = 0.94f),
        shadowElevation = 4.dp,
        tonalElevation = 2.dp,
        modifier = modifier
    ) {
        AnimatedContent(
            targetState = state.screenRecSavedFeedback,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(initialScale = 0.88f, animationSpec = tween(180)))
                    .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.92f, animationSpec = tween(120)))
            },
            label = "ScreenRecIndicatorState"
        ) { isSaved ->
            if (isSaved) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("check_circle"),
                        contentDescription = stringResource(R.string.gamespace_saved),
                        tint = Color(0xFF34C759),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.screenrec_record_saved),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else {
                Row(
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .graphicsLayer { alpha = dotAlpha }
                            .clip(CircleShape)
                            .background(Color(0xFFFF3B30))
                    )
                    Text(
                        text = "REC",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color(0xFFFF3B30),
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = timerText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                    Surface(
                        shape = CircleShape,
                        color = scheme.errorContainer,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onStopClick)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(scheme.onErrorContainer)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ScreenRecordSubscreen(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val resolutions = listOf(
        "720p" to stringResource(R.string.screenrec_res_720p_light),
        "1080p" to stringResource(R.string.screenrec_res_1080p_hd),
        "native" to stringResource(R.string.screenrec_res_native)
    )
    val fpsOptions = remember { listOf(30 to "30 FPS", 60 to "60 FPS", 90 to "90 FPS", 120 to "120 FPS") }
    val bitrateOptions = remember {
        listOf(4 to "4 Mbps", 6 to "6 Mbps", 8 to "8 Mbps", 12 to "12 Mbps", 16 to "16 Mbps", 20 to "20 Mbps")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Main Start/Stop Card
        M3WidgetCard(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SidePanelMorphBadge(
                        active = state.isScreenRecording,
                        inactiveShape = SidePanelExpressiveShapes.Cookie6,
                        activeShape = SidePanelExpressiveShapes.SoftBurst,
                        containerColor = if (state.isScreenRecording) scheme.error else scheme.primaryContainer,
                        size = 38.dp
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("videocam"),
                            contentDescription = null,
                            tint = if (state.isScreenRecording) scheme.onError else scheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.sidepanel_screenrecord_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        Text(
                            text = if (state.isScreenRecording) {
                                stringResource(R.string.screenrec_recording_in_progress)
                            } else {
                                stringResource(R.string.screenrec_saved_location)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.isScreenRecording) scheme.error else scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                M3ExpressiveSwitch(
                    checked = state.isScreenRecording,
                    onCheckedChange = { state.toggleScreenRecord() }
                )
            }
        }

        // 2. Resolution
        M3WidgetCard(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.screenrec_resolution),
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                resolutions.forEach { (id, label) ->
                    val active = state.screenRecResolution == id
                    M3ToggleTile(
                        active = active,
                        onClick = { state.updateScreenRecResolution(id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = label, style = MaterialTheme.typography.labelLarge)
                            AnimatedVisibility(
                                visible = active,
                                enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.7f, animationSpec = tween(160)),
                                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.7f, animationSpec = tween(120)),
                                label = "ScreenRecResCheck"
                            ) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get("check_circle"),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Frame Rate
        M3WidgetCard(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.screenrec_frame_rate),
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                fpsOptions.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { (fps, label) ->
                            val active = state.screenRecFps == fps
                            M3ToggleTile(
                                active = active,
                                onClick = { state.updateScreenRecFps(fps) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Bitrate
        M3WidgetCard(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.screenrec_video_bitrate),
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                bitrateOptions.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { (mbps, label) ->
                            val active = state.screenRecBitrateMbps == mbps
                            M3ToggleTile(
                                active = active,
                                onClick = { state.updateScreenRecBitrateMbps(mbps) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Audio Source
        val audioOptions = remember {
            listOf(
                "none" to R.string.common_off,
                "internal" to R.string.screenrec_audio_internal,
                "mic" to R.string.screenrec_audio_mic,
                "both" to R.string.screenrec_audio_both
            )
        }
        M3WidgetCard(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.screenrec_audio_source),
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                audioOptions.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { (id, labelRes) ->
                            val active = state.screenRecAudioMode == id
                            M3ToggleTile(
                                active = active,
                                onClick = { state.updateScreenRecAudioMode(id) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = stringResource(labelRes), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        // 6. Floating Indicator
        M3WidgetCard(
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.screenrec_floating_indicator),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.screenrec_floating_indicator_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                M3ExpressiveSwitch(
                    checked = state.screenRecFloatingIndicator,
                    onCheckedChange = { state.updateScreenRecFloatingIndicator(!state.screenRecFloatingIndicator) }
                )
            }
        }
    }
}
