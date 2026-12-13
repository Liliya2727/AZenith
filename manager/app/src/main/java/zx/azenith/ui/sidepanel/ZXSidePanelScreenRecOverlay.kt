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
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
    state: ZXSidePanelStateHolder,
    span: Int = 3,
    overrideTier: Int? = null
) {
    val scheme = MaterialTheme.colorScheme
    val isRec = state.isScreenRecording
    val elapsedSec = rememberRecElapsedSeconds(isRec, state.screenRecordStartMs)
    val timerText = formatElapsedRec(elapsedSec)

    val recAccent = scheme.error
    val badgeBg by animateColorAsState(
        targetValue = if (isRec) recAccent else scheme.surfaceContainerHighest,
        animationSpec = tween(220),
        label = "ScreenRecBadgeBg"
    )
    val badgeFg by animateColorAsState(
        targetValue = if (isRec) scheme.onError else scheme.primary,
        animationSpec = tween(220),
        label = "ScreenRecBadgeFg"
    )

    if (span == 1) {
        M3WidgetCard(
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { state.toggleScreenRecord() },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = ZXSidePanelIcons.get("videocam"),
                    contentDescription = null,
                    tint = if (isRec) recAccent else scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isRec) timerText else "REC",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isRec) recAccent else scheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = if (isRec) "Stop" else "Record",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        return
    }

    M3WidgetCard(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { state.toggleScreenRecord() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = badgeBg,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("videocam"),
                            contentDescription = null,
                            tint = badgeFg,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Screen Record",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isRec) "Recording • $timerText" else "Tap to record gameplay",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isRec) recAccent else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = if (isRec) recAccent else scheme.primaryContainer,
                contentColor = if (isRec) scheme.onError else scheme.onPrimaryContainer,
                modifier = Modifier
                    .clip(CircleShape)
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
                            .clip(CircleShape)
                            .background(if (isRec) scheme.onError else recAccent)
                    )
                    Text(
                        text = if (isRec) "Stop" else "Start",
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

    val pulseTransition = rememberInfiniteTransition(label = "RecDotPulse")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "RecDotAlpha"
    )

    Surface(
        shape = CircleShape,
        color = scheme.surfaceContainerHigh.copy(alpha = 0.94f),
        shadowElevation = 4.dp,
        tonalElevation = 2.dp,
        modifier = modifier
    ) {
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
