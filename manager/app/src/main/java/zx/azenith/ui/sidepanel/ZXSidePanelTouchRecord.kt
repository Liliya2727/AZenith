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

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

@Composable
fun TouchRecordSubscreen(
    state: ZXSidePanelStateHolder
) {
    val scheme = MaterialTheme.colorScheme
    val isBusy = state.touchRecPhase != TouchRecPhase.IDLE
    val editingRecord = state.touchRecords.firstOrNull { it.id == state.editingTouchRecordId }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. New Record Card
        M3WidgetCard(
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isBusy) scheme.error.copy(alpha = 0.16f) else scheme.primaryContainer,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("touch_app"),
                                contentDescription = null,
                                tint = if (isBusy) scheme.error else scheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Touch Record",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "Standby waits for first touch",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (isBusy) scheme.error else scheme.primaryContainer,
                    contentColor = if (isBusy) scheme.onError else scheme.onPrimaryContainer,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            if (isBusy) {
                                state.onStopTouchRecordRequest?.invoke(false)
                            } else {
                                state.onStartTouchRecordRequest?.invoke()
                            }
                        }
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
                                .background(if (isBusy) scheme.onError else scheme.error)
                        )
                        Text(
                            text = if (isBusy) "Stop" else "Record",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
            Text(
                text = "Note: automated input may violate online game anti-cheat rules.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }

        // 2. Inline Overlay Editor when a record is selected for editing
        if (editingRecord != null) {
            M3WidgetCard(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Edit ${editingRecord.name}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface
                    )
                    Surface(
                        shape = CircleShape,
                        color = scheme.primaryContainer,
                        contentColor = scheme.onPrimaryContainer,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { state.editingTouchRecordId = null }
                    ) {
                        Text(
                            text = "Done",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Trigger Label Presets
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = "Overlay badge",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                    val idxNum = (state.touchRecords.indexOfFirst { it.id == editingRecord.id } + 1).coerceAtLeast(1)
                    val presets = listOf("R$idxNum", "A", "B", "C", "M1")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { badge ->
                            val selected = editingRecord.label == badge
                            val pillShape = RoundedCornerShape(10.dp)
                            Surface(
                                shape = pillShape,
                                color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                                contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(30.dp)
                                    .clip(pillShape)
                                    .clickable { state.updateTouchRecord(editingRecord.copy(label = badge)) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                // Playback Mode: Once vs Loop
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(false to "Once", true to "Loop").forEach { (isLoop, label) ->
                        val selected = editingRecord.loopMode == isLoop
                        val pillShape = RoundedCornerShape(12.dp)
                        Surface(
                            shape = pillShape,
                            color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                            contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(pillShape)
                                .clickable { state.updateTouchRecord(editingRecord.copy(loopMode = isLoop)) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                )
                            }
                        }
                    }
                }

                SidePanelFilledSlider(
                    label = "Button size",
                    valueText = "${editingRecord.sizeDp}dp",
                    value = editingRecord.sizeDp.toFloat(),
                    min = 34f,
                    max = 64f,
                    step = 2f,
                    onValueChange = { state.updateTouchRecord(editingRecord.copy(sizeDp = it.roundToInt())) }
                )

                SidePanelFilledSlider(
                    label = "Opacity",
                    valueText = "${editingRecord.opacity}%",
                    value = editingRecord.opacity.toFloat(),
                    min = 35f,
                    max = 100f,
                    step = 5f,
                    onValueChange = { state.updateTouchRecord(editingRecord.copy(opacity = it.roundToInt())) }
                )

                SidePanelFilledSlider(
                    label = "Playback speed",
                    valueText = String.format(Locale.US, "%.2fx", editingRecord.speed),
                    value = editingRecord.speed,
                    min = 0.5f,
                    max = 2.0f,
                    step = 0.25f,
                    onValueChange = { state.updateTouchRecord(editingRecord.copy(speed = it)) }
                )
            }
        }

        // 3. Saved Records List
        if (state.touchRecords.isEmpty()) {
            M3WidgetCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("touch_app"),
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "No touch records yet",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface
                    )
                    Text(
                        text = "Tap Record, then touch screen to capture",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        } else {
            state.touchRecords.forEach { rec ->
                val isPlaying = state.playingTouchRecordId == rec.id
                val durText = String.format(Locale.US, "%.1fs", rec.durationMs / 1000f)
                val modeText = if (rec.loopMode) "Loop" else "Once"

                M3WidgetCard(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isPlaying) scheme.primary else scheme.surfaceContainerHighest,
                                contentColor = if (isPlaying) scheme.onPrimary else scheme.primary,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = rec.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rec.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$durText • ${String.format(Locale.US, "%.2gx", rec.speed)} • $modeText",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        M3ExpressiveSwitch(
                            checked = rec.overlayVisible,
                            onCheckedChange = {
                                state.updateTouchRecord(rec.copy(overlayVisible = !rec.overlayVisible))
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val playShape = RoundedCornerShape(10.dp)
                        Surface(
                            shape = playShape,
                            color = if (isPlaying) scheme.error else scheme.primaryContainer,
                            contentColor = if (isPlaying) scheme.onError else scheme.onPrimaryContainer,
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(playShape)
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
                            shape = playShape,
                            color = if (state.editingTouchRecordId == rec.id) scheme.secondaryContainer else scheme.surfaceContainerHighest,
                            contentColor = if (state.editingTouchRecordId == rec.id) scheme.onSecondaryContainer else scheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(playShape)
                                .clickable {
                                    state.editingTouchRecordId =
                                        if (state.editingTouchRecordId == rec.id) null else rec.id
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
                                    text = "Edit",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                        }

                        Surface(
                            shape = playShape,
                            color = scheme.errorContainer.copy(alpha = 0.7f),
                            contentColor = scheme.onErrorContainer,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(playShape)
                                .clickable { state.deleteTouchRecord(rec.id) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get("delete"),
                                    contentDescription = "Delete",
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

@Composable
fun TouchRecordFloatingPill(
    state: ZXSidePanelStateHolder,
    onStop: () -> Unit,
    onCancel: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isRecording = state.touchRecPhase == TouchRecPhase.RECORDING
    var elapsedSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isRecording, state.touchRecStartMs) {
        if (isRecording && state.touchRecStartMs > 0L) {
            while (isActive) {
                elapsedSec = ((android.os.SystemClock.elapsedRealtime() - state.touchRecStartMs) / 1000L).coerceAtLeast(0L)
                delay(250L)
            }
        } else {
            elapsedSec = 0L
        }
    }
    val timerText = String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)

    Surface(
        shape = CircleShape,
        color = scheme.surfaceContainerHigh.copy(alpha = 0.94f),
        contentColor = scheme.onSurface,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (isRecording) scheme.error else scheme.tertiary)
            )
            Text(
                text = if (isRecording) "REC $timerText" else "Standby • Touch screen",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface
            )
            Surface(
                shape = CircleShape,
                color = if (isRecording) scheme.error else scheme.surfaceContainerHighest,
                contentColor = if (isRecording) scheme.onError else scheme.onSurface,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        if (isRecording) onStop() else onCancel()
                    }
            ) {
                Text(
                    text = if (isRecording) "Stop" else "Cancel",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
fun TouchRecordTriggerBubble(
    record: SidePanelTouchRecordItem,
    isPlaying: Boolean
) {
    val scheme = MaterialTheme.colorScheme
    val bgColor by animateColorAsState(
        targetValue = if (isPlaying) scheme.error else scheme.primaryContainer,
        animationSpec = tween(180),
        label = "TouchTriggerBg"
    )
    val fgColor by animateColorAsState(
        targetValue = if (isPlaying) scheme.onError else scheme.onPrimaryContainer,
        animationSpec = tween(180),
        label = "TouchTriggerFg"
    )
    val alpha = (record.opacity / 100f).coerceIn(0.35f, 1f)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        contentColor = fgColor,
        shadowElevation = 6.dp,
        modifier = Modifier
            .size(record.sizeDp.dp)
            .alpha(alpha)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isPlaying) {
                Icon(
                    imageVector = ZXSidePanelIcons.get("stop"),
                    contentDescription = "Stop ${record.name}",
                    tint = fgColor,
                    modifier = Modifier.size((record.sizeDp * 0.45f).dp)
                )
            } else {
                Text(
                    text = record.label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = fgColor,
                    maxLines = 1
                )
            }
        }
    }
}
