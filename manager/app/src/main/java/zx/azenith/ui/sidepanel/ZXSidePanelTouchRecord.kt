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

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt
import zx.azenith.R

@Composable
fun TouchRecordSubscreen(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val isBusy = state.touchRecPhase != TouchRecPhase.IDLE

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Record action card
        val recTransition = updateTransition(targetState = isBusy, label = "TouchMacroRecState")
        val btnBg by recTransition.animateColor(
            transitionSpec = { tween(200) },
            label = "touchRecBtnBg"
        ) { busy -> if (busy) scheme.error else scheme.primary }
        val btnFg by recTransition.animateColor(
            transitionSpec = { tween(200) },
            label = "touchRecBtnFg"
        ) { busy -> if (busy) scheme.onError else scheme.onPrimary }
        val btnCorner by recTransition.animateDp(
            transitionSpec = { spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow) },
            label = "touchRecBtnCorner"
        ) { busy -> if (busy) 10.dp else 18.dp }
        val dotCorner by recTransition.animateDp(
            transitionSpec = { spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium) },
            label = "touchRecDotCorner"
        ) { busy -> if (busy) 2.dp else 4.dp }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SidePanelMorphBadge(
                            active = isBusy,
                            inactiveShape = SidePanelExpressiveShapes.Cookie12,
                            activeShape = SidePanelExpressiveShapes.SoftBurst,
                            containerColor = if (isBusy) scheme.error else scheme.primaryContainer,
                            size = 38.dp
                        ) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("touch_app"),
                                contentDescription = null,
                                tint = if (isBusy) scheme.onError else scheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.touchmacro_new_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(
                                    when (state.touchRecPhase) {
                                        TouchRecPhase.STANDBY -> R.string.touchmacro_status_standby
                                        TouchRecPhase.RECORDING -> R.string.touchmacro_status_recording
                                        TouchRecPhase.REVIEW -> R.string.touchmacro_status_review
                                        TouchRecPhase.IDLE -> R.string.touchmacro_status_idle
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    val pillShape = RoundedCornerShape(btnCorner)
                    Surface(
                        shape = pillShape,
                        color = btnBg,
                        contentColor = btnFg,
                        modifier = Modifier
                            .height(34.dp)
                            .clip(pillShape)
                            .clickable {
                                if (state.touchRecPhase == TouchRecPhase.IDLE) {
                                    state.onStartTouchRecordRequest?.invoke()
                                } else if (state.touchRecPhase == TouchRecPhase.REVIEW) {
                                    state.onDiscardTouchRecordRequest?.invoke()
                                } else {
                                    state.onStopTouchRecordRequest?.invoke(false)
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(RoundedCornerShape(dotCorner))
                                    .background(if (isBusy) scheme.onError else scheme.errorContainer)
                            )
                            Text(
                                text = stringResource(
                                    when (state.touchRecPhase) {
                                        TouchRecPhase.IDLE -> R.string.common_record
                                        TouchRecPhase.REVIEW -> R.string.common_cancel
                                        else -> R.string.common_stop
                                    }
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.surfaceContainerHighest.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("warning"),
                            contentDescription = null,
                            tint = scheme.tertiary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(R.string.touchmacro_disclaimer),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }

        // Saved macros list
        if (state.touchRecords.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SidePanelPolygonBadge(
                        shape = SidePanelExpressiveShapes.SoftBurst,
                        containerColor = scheme.secondaryContainer,
                        size = 44.dp
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("touch_app"),
                            contentDescription = null,
                            tint = scheme.onSecondaryContainer,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.touchmacro_empty_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.touchmacro_empty_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            state.touchRecords.forEach { rec ->
                val isPlaying = state.playingTouchRecordId == rec.id
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SidePanelMorphBadge(
                                    active = isPlaying,
                                    inactiveShape = SidePanelExpressiveShapes.Cookie6,
                                    activeShape = SidePanelExpressiveShapes.SoftBurst,
                                    containerColor = if (isPlaying) scheme.errorContainer else scheme.primaryContainer,
                                    size = 38.dp
                                ) {
                                    Text(
                                        text = rec.label.take(3),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isPlaying) scheme.onErrorContainer else scheme.onPrimaryContainer
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    val durText = formatTouchDuration(rec.durationMs)
                                    val modeText = stringResource(if (rec.loopMode) R.string.touchmacro_mode_loop else R.string.touchmacro_mode_once)
                                    Text(
                                        text = rec.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$durText • ${String.format(Locale.US, "%.2gx", rec.speed)} • $modeText",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            val isEnabledHere = rec.isEnabledForPackage(state.activeGamePackage)
                            M3ExpressiveSwitch(
                                checked = isEnabledHere,
                                onCheckedChange = {
                                    state.updateTouchRecord(
                                        rec.withEnabledForPackage(state.activeGamePackage, !isEnabledHere)
                                    )
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val btnShape = RoundedCornerShape(10.dp)
                            Surface(
                                shape = btnShape,
                                color = if (isPlaying) scheme.error else scheme.primaryContainer,
                                contentColor = if (isPlaying) scheme.onError else scheme.onPrimaryContainer,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .clip(btnShape)
                                    .clickable { state.onTogglePlayTouchRecordRequest?.invoke(rec) }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get(if (isPlaying) "stop" else "play_arrow"),
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.size(4.dp))
                                    Text(
                                        text = if (isPlaying) "Stop" else "Play",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }

                            Surface(
                                shape = btnShape,
                                color = scheme.surfaceContainerHighest,
                                contentColor = scheme.onSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .clip(btnShape)
                                    .clickable {
                                        state.editingTouchRecordId = rec.id
                                        state.openSubscreen("touchMacroEdit")
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("edit"),
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.size(4.dp))
                                    Text(
                                        text = stringResource(R.string.common_edit),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                }
                            }

                            Surface(
                                shape = btnShape,
                                color = scheme.errorContainer.copy(alpha = 0.7f),
                                contentColor = scheme.onErrorContainer,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(btnShape)
                                    .clickable { state.deleteTouchRecord(rec.id) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("delete"),
                                        contentDescription = stringResource(R.string.common_delete),
                                        modifier = Modifier.size(15.dp)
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
fun TouchMacroEditSubscreen(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val record = state.touchRecords.firstOrNull { it.id == state.editingTouchRecordId }

    if (record == null) {
        LaunchedEffect(Unit) {
            state.editingTouchRecordId = null
            state.openSubscreen("touchRecord")
        }
        return
    }

    var nameInput by remember(record.id) { mutableStateOf(record.name) }
    val badgePresets = listOf("R1", "R2", "A", "B", "1", "2", "★", "⚡")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Preview + Overlay visibility card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    TouchRecordTriggerBubble(
                        record = record.copy(sizeDp = 44, opacity = 100),
                        isPlaying = false,
                        playbackStartMs = 0L
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.touchmacro_floating_trigger),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.touchmacro_floating_trigger_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                M3ExpressiveSwitch(
                    checked = record.overlayVisible,
                    onCheckedChange = {
                        state.updateTouchRecord(record.copy(overlayVisible = !record.overlayVisible))
                    }
                )
            }
        }

        // Custom Name & Badge card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.touchmacro_name_label),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface
                )
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { raw ->
                        val cleaned = raw.replace("\n", "").take(24)
                        nameInput = cleaned
                        val trimmed = cleaned.trim()
                        if (trimmed.isNotEmpty()) {
                            state.updateTouchRecord(record.copy(name = trimmed))
                        }
                    },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.touchmacro_enter_name_hint),
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = scheme.surfaceContainerHighest,
                        unfocusedContainerColor = scheme.surfaceContainerHighest,
                        focusedBorderColor = scheme.primary,
                        unfocusedBorderColor = scheme.outlineVariant.copy(alpha = 0.5f)
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(R.string.touchmacro_overlay_badge),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    badgePresets.forEach { preset ->
                        val selected = record.label == preset
                        Surface(
                            shape = CircleShape,
                            color = if (selected) scheme.primary else scheme.surfaceContainerHighest,
                            contentColor = if (selected) scheme.onPrimary else scheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .clip(CircleShape)
                                .clickable {
                                    state.updateTouchRecord(record.copy(label = preset))
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = preset,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Playback mode & speed card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.touchmacro_playback_mode),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(false to R.string.touchmacro_mode_once, true to R.string.touchmacro_mode_loop).forEach { (loop, titleRes) ->
                        val selected = record.loopMode == loop
                        val shape = RoundedCornerShape(12.dp)
                        Surface(
                            shape = shape,
                            color = if (selected) scheme.primary else scheme.surfaceContainerHighest,
                            contentColor = if (selected) scheme.onPrimary else scheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(shape)
                                .clickable { state.updateTouchRecord(record.copy(loopMode = loop)) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = stringResource(titleRes),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                        }
                    }
                }

                SidePanelFilledSlider(
                    label = stringResource(R.string.touchmacro_playback_speed),
                    valueText = String.format(Locale.US, "%.2fx", record.speed),
                    value = record.speed,
                    min = 0.5f,
                    max = 2.0f,
                    step = 0.05f,
                    onValueChange = { v ->
                        val snapped = (v * 20f).roundToInt() / 20f
                        state.updateTouchRecord(record.copy(speed = snapped.coerceIn(0.5f, 2.0f)))
                    }
                )
            }
        }

        // Overlay appearance card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SidePanelFilledSlider(
                    label = stringResource(R.string.touchmacro_button_size),
                    valueText = "${record.sizeDp}dp",
                    value = record.sizeDp.toFloat(),
                    min = 34f,
                    max = 64f,
                    onValueChange = { v ->
                        state.updateTouchRecord(record.copy(sizeDp = v.roundToInt().coerceIn(34, 64)))
                    }
                )

                SidePanelFilledSlider(
                    label = stringResource(R.string.livemonitor_opacity),
                    valueText = "${record.opacity}%",
                    value = record.opacity.toFloat(),
                    min = 35f,
                    max = 100f,
                    onValueChange = { v ->
                        state.updateTouchRecord(record.copy(opacity = v.roundToInt().coerceIn(35, 100)))
                    }
                )
            }
        }
    }
}

@Composable
fun TouchRecordFloatingPill(
    state: ZXSidePanelStateHolder,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val phase = state.touchRecPhase
    var elapsedSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(phase, state.touchRecStartMs) {
        if (phase == TouchRecPhase.RECORDING && state.touchRecStartMs > 0L) {
            while (isActive) {
                elapsedSec = ((SystemClock.elapsedRealtime() - state.touchRecStartMs) / 1000L).coerceAtLeast(0L)
                delay(250L)
            }
        } else {
            elapsedSec = 0L
        }
    }
    val timerText = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)

    val dotColor by animateColorAsState(
        targetValue = when (phase) {
            TouchRecPhase.RECORDING -> scheme.error
            TouchRecPhase.REVIEW -> scheme.primary
            else -> scheme.tertiary
        },
        animationSpec = tween(200),
        label = "TouchRecDotColor"
    )

    val pulseTransition = rememberInfiniteTransition(label = "TouchRecDotPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "TouchRecPulseAlpha"
    )
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.82f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "TouchRecPulseScale"
    )

    Surface(
        shape = CircleShape,
        color = scheme.surfaceContainerHigh.copy(alpha = 0.94f),
        contentColor = scheme.onSurface
    ) {
        Row(
            modifier = Modifier.padding(start = 9.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        if (phase == TouchRecPhase.RECORDING) {
                            alpha = pulseAlpha
                            scaleX = pulseScale
                            scaleY = pulseScale
                        }
                    }
                    .clip(CircleShape)
                    .background(dotColor)
            )

            AnimatedContent(
                targetState = phase,
                transitionSpec = {
                    ((fadeIn(tween(150)) + scaleIn(initialScale = 0.94f, animationSpec = tween(150))) togetherWith
                        (fadeOut(tween(100)) + scaleOut(targetScale = 0.94f, animationSpec = tween(100))))
                        .using(null)
                },
                label = "TouchRecPillPhase"
            ) { currentPhase ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    when (currentPhase) {
                        TouchRecPhase.STANDBY -> {
                            Text(
                                text = stringResource(R.string.touchmacro_tap_to_record),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                            Surface(
                                shape = CircleShape,
                                color = scheme.surfaceContainerHighest,
                                contentColor = scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onCancel)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("close"),
                                        contentDescription = stringResource(R.string.cd_cancel),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }

                        TouchRecPhase.RECORDING -> {
                            Text(
                                text = timerText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = scheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                            Surface(
                                shape = CircleShape,
                                color = scheme.error,
                                contentColor = scheme.onError,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onStop)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("stop"),
                                        contentDescription = stringResource(R.string.cd_stop),
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }

                        TouchRecPhase.REVIEW -> {
                            Text(
                                text = formatTouchDuration(state.pendingTouchRecDurationMs),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = scheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                            Surface(
                                shape = CircleShape,
                                color = scheme.surfaceContainerHighest,
                                contentColor = scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onCancel)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("close"),
                                        contentDescription = stringResource(R.string.cd_cancel),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = scheme.secondaryContainer,
                                contentColor = scheme.onSecondaryContainer,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onRetry)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("restart_alt"),
                                        contentDescription = stringResource(R.string.cd_retry),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = scheme.primary,
                                contentColor = scheme.onPrimary,
                                modifier = Modifier
                                    .height(24.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onSave)
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(R.string.common_save),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        TouchRecPhase.IDLE -> Unit
                    }
                }
            }
        }
    }
}

@Composable
fun TouchRecordTriggerBubble(
    record: SidePanelTouchRecordItem,
    isPlaying: Boolean,
    playbackStartMs: Long = 0L
) {
    val scheme = MaterialTheme.colorScheme
    val alphaFactor = (record.opacity / 100f).coerceIn(0.35f, 1f)
    val bg by animateColorAsState(
        targetValue = if (isPlaying) scheme.error else scheme.surfaceContainerHigh,
        animationSpec = tween(160),
        label = "triggerBg"
    )
    val fg by animateColorAsState(
        targetValue = if (isPlaying) scheme.onError else scheme.primary,
        animationSpec = tween(160),
        label = "triggerFg"
    )

    var progress by remember(record.id, isPlaying) { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying, playbackStartMs, record.durationMs, record.speed, record.loopMode) {
        if (isPlaying && playbackStartMs > 0L) {
            val effectiveDurationMs = (
                record.durationMs.coerceAtLeast(250L).toDouble() /
                    record.speed.coerceIn(0.5f, 2.0f).toDouble()
                ).toLong().coerceAtLeast(250L)
            val cycleMs = effectiveDurationMs + 80L
            while (isActive) {
                val elapsed = (SystemClock.elapsedRealtime() - playbackStartMs).coerceAtLeast(0L)
                progress = if (record.loopMode) {
                    ((elapsed % cycleMs).toFloat() / effectiveDurationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    (elapsed.toFloat() / effectiveDurationMs.toFloat()).coerceIn(0f, 1f)
                }
                delay(32L)
            }
        } else {
            progress = 0f
        }
    }

    val outerSize = (record.sizeDp + 10).dp
    Box(
        modifier = Modifier
            .size(outerSize)
            .alpha(if (isPlaying) 0.96f else alphaFactor),
        contentAlignment = Alignment.Center
    ) {
        if (isPlaying) {
            CircularWavyProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxSize(),
                color = scheme.primary,
                trackColor = scheme.surfaceContainerHighest.copy(alpha = 0.55f)
            )
        }

        Surface(
            shape = CircleShape,
            color = bg,
            contentColor = fg,
            shadowElevation = 6.dp,
            border = if (!isPlaying) {
                BorderStroke(1.5.dp, scheme.primary.copy(alpha = 0.55f))
            } else {
                null
            },
            modifier = Modifier.size(record.sizeDp.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isPlaying) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("stop"),
                        contentDescription = stringResource(R.string.cd_stop),
                        modifier = Modifier.size((record.sizeDp * 0.44f).dp)
                    )
                } else {
                    Text(
                        text = record.label.take(3),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = (record.sizeDp * 0.27f).coerceIn(10f, 16f).sp
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun formatTouchDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val tenths = ((durationMs % 1000L) / 100L).coerceIn(0L, 9L)
    return if (totalSec < 60L) {
        "${totalSec}.${tenths}s"
    } else {
        String.format(Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L)
    }
}
