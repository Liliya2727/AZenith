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

@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class
)

package zx.azenith.ui.gamespace

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import zx.azenith.ui.component.RegisterGamepadActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import zx.azenith.R
import zx.azenith.ui.component.LocalSharedTransitionScope
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.util.AudioUtil
import zx.azenith.ui.util.BgmManager
import zx.azenith.ui.util.BgmRepeatMode
import zx.azenith.ui.util.BgmTrack
import zx.azenith.ui.util.fireTapHaptic

private const val NOW_PLAYING_SHARED_KEY = "gamespace_now_playing_card"
private val NOW_PLAYING_SHARED_CLIP_SHAPE = RoundedCornerShape(28.dp)
private fun nowPlayingBoundsSpec() = spring<Rect>(
    dampingRatio = 0.86f,
    stiffness = 380f
)

/**
 * Adaptive layout modes for the NowPlaying dialog depending on available vertical height.
 */
private enum class NowPlayingLayoutMode {
    LARGE,
    EXPANDED,
    COMPACT,
    ULTRA_COMPACT
}

/**
 * Now Playing dot indicator for the Game Space status bar.
 */
@Composable
internal fun NowPlayingDot(
    visible: Boolean = true,
    isPanelOpen: Boolean = false,
    canExpand: Boolean = true,
    onOpenPanel: () -> Unit,
    onPositioned: (Rect) -> Unit = {},
    onEmergenceImpulse: () -> Unit = {},
    onMergeImpact: () -> Unit = {},
    onCollapseImpulse: () -> Unit = {},
    gamepadFocusable: Boolean = true
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val sharedScope = LocalSharedTransitionScope.current

    val currentTrack by BgmManager.currentTrack.collectAsStateWithLifecycle()
    val isPlaying by BgmManager.isPlaying.collectAsStateWithLifecycle()
    val positionMsState = BgmManager.playbackPositionMs.collectAsStateWithLifecycle()
    val albumArt by BgmManager.currentAlbumArt.collectAsStateWithLifecycle()
    val isEnabled by BgmManager.isEnabled.collectAsStateWithLifecycle()
    val nowPlayingEnabled by BgmManager.isNowPlayingEnabled.collectAsStateWithLifecycle()
    val songChangeNonce by BgmManager.songChangeNonce.collectAsStateWithLifecycle()

    var lastValidTrack by remember { mutableStateOf<BgmTrack?>(currentTrack ?: BgmTrack.DEFAULT) }
    LaunchedEffect(currentTrack) {
        if (currentTrack != null) {
            lastValidTrack = currentTrack
        }
    }
    val track = currentTrack ?: lastValidTrack ?: return

    val density = LocalDensity.current
    var isPresent by remember { mutableStateOf(visible) }
    var prevVisible by remember { mutableStateOf<Boolean?>(null) }

    val slotWidthDp = remember { Animatable(if (visible) 38f else 0f) }
    val gapWidthDp = remember { Animatable(if (visible) 8f else 0f) }
    val dropletOffsetX = remember { Animatable(0f) }
    val dropletScaleX = remember { Animatable(1f) }
    val dropletScaleY = remember { Animatable(1f) }
    val dropletAlpha = remember { Animatable(if (visible) 1f else 0f) }

    val bounceScale = remember { Animatable(1f) }
    val bounceOffsetY = remember { Animatable(0f) }
    val bounceAlpha = remember { Animatable(1f) }

    var isFirstComposition by remember { mutableStateOf(true) }

    var isExpanded by remember { mutableStateOf(false) }
    var displayedTrack by remember { mutableStateOf(track) }
    var lastObservedNonce by remember { mutableStateOf(songChangeNonce) }
    var wasPanelOpen by remember { mutableStateOf(isPanelOpen) }
    var lastMeasuredWidthDp by remember { mutableStateOf(38.dp) }

    LaunchedEffect(visible) {
        if (prevVisible == null) {
            prevVisible = visible
            if (visible) {
                dropletAlpha.snapTo(1f)
                dropletOffsetX.snapTo(0f)
                slotWidthDp.snapTo(38f)
                gapWidthDp.snapTo(8f)
            } else {
                dropletAlpha.snapTo(0f)
                slotWidthDp.snapTo(0f)
                gapWidthDp.snapTo(0f)
            }
            return@LaunchedEffect
        }
        if (visible == prevVisible) return@LaunchedEffect
        prevVisible = visible

        if (visible) {
            // Emergence: morph like a fallen water drop separating from status capsule
            isPresent = true
            isExpanded = false
            dropletAlpha.snapTo(1f)
            dropletOffsetX.snapTo(with(density) { -46.dp.toPx() })
            dropletScaleX.snapTo(1.0f)
            dropletScaleY.snapTo(1.0f)
            slotWidthDp.snapTo(0f)
            gapWidthDp.snapTo(0f)

            // Step 1: Open slot and animate droplet out of capsule
            launch {
                gapWidthDp.animateTo(
                    targetValue = 8f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                slotWidthDp.animateTo(
                    targetValue = 38f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                dropletOffsetX.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }

            // Step 2: Liquid stretch & snap squash wobble
            launch {
                dropletScaleX.animateTo(1.15f, tween(75, easing = FastOutSlowInEasing))
                onEmergenceImpulse()
                dropletScaleX.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                dropletScaleY.animateTo(0.90f, tween(75, easing = FastOutSlowInEasing))
                dropletScaleY.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }

            // Always emerge cleanly as a compact dot on first opening or toggle
            isExpanded = false
        } else {
            // Dismissal: morph like two water droplets merging into one
            if (isExpanded) {
                isExpanded = false
                delay(140L)
            }

            // Move into capsule and collapse slot & gap
            launch {
                gapWidthDp.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                slotWidthDp.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                dropletOffsetX.animateTo(
                    targetValue = with(density) { -46.dp.toPx() },
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                dropletScaleX.animateTo(
                    targetValue = 0.70f,
                    animationSpec = tween(100, easing = FastOutSlowInEasing)
                )
                dropletScaleX.animateTo(
                    targetValue = 1.0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                dropletScaleY.animateTo(
                    targetValue = 1.20f,
                    animationSpec = tween(100, easing = FastOutSlowInEasing)
                )
                dropletScaleY.animateTo(
                    targetValue = 1.0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }

            delay(100L)
            onMergeImpact()

            delay(220L)
            dropletAlpha.snapTo(0f)
            isPresent = false
        }
    }

    LaunchedEffect(songChangeNonce) {
        if (songChangeNonce != lastObservedNonce && songChangeNonce > 0L) {
            lastObservedNonce = songChangeNonce
            if (!isPanelOpen && canExpand) {
                if (isExpanded) {
                    isExpanded = false
                    launch {
                        delay(100L)
                        onCollapseImpulse()
                    }
                    delay(220L)
                }
                displayedTrack = track
                val textLen = maxOf(track.title.length, track.displayArtist.length)
                val duration = if (textLen > 18) {
                    (3500L + (textLen - 18) * 150L).coerceIn(4000L, 8000L)
                } else {
                    3500L
                }
                delay(60L)
                isExpanded = true
                delay(duration)
                isExpanded = false
                launch {
                    delay(100L)
                    onCollapseImpulse()
                }
            } else {
                displayedTrack = track
                isExpanded = false
            }
        }
    }

    LaunchedEffect(isPanelOpen) {
        if (isFirstComposition) {
            isFirstComposition = false
            return@LaunchedEffect
        }
        if (isPanelOpen) {
            wasPanelOpen = true
            if (sharedScope == null) {
                val wasExp = isExpanded
                isExpanded = false
                if (wasExp) {
                    launch {
                        delay(100L)
                        onCollapseImpulse()
                    }
                }
                launch {
                    bounceScale.animateTo(
                        targetValue = 0.68f,
                        animationSpec = spring(
                            dampingRatio = 0.7f,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                }
                launch {
                    bounceOffsetY.animateTo(
                        targetValue = with(density) { 20.dp.toPx() },
                        animationSpec = spring(
                            dampingRatio = 0.7f,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                }
                launch {
                    bounceAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(160)
                    )
                }
            }
        } else if (wasPanelOpen) {
            wasPanelOpen = false
            displayedTrack = currentTrack ?: track

            if (sharedScope == null) {
                bounceScale.snapTo(0.68f)
                bounceOffsetY.snapTo(with(density) { 22.dp.toPx() })
                bounceAlpha.snapTo(0.35f)

                launch {
                    bounceAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium)
                    )
                }
                launch {
                    bounceScale.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
                launch {
                    bounceOffsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
            } else {
                // Wait for the sharedBounds return morph to settle completely before expanding marquee pill
                delay(48L)
                withTimeoutOrNull(650L) {
                    snapshotFlow { sharedScope.isTransitionActive }.first { !it }
                }
                delay(60L)
            }

            if (canExpand) {
                isExpanded = true
                val textLen = maxOf(displayedTrack.title.length, displayedTrack.displayArtist.length)
                val duration = if (textLen > 18) {
                    (3500L + (textLen - 18) * 150L).coerceIn(4000L, 8000L)
                } else {
                    3500L
                }
                delay(duration)
                isExpanded = false
                launch {
                    delay(100L)
                    onCollapseImpulse()
                }
            } else {
                isExpanded = false
            }
        }
    }

    if (!isPresent) return

    val jacketRotation = rememberGameSpaceClock()
    val effectiveExpanded = isExpanded && canExpand

    val insideCapsuleDistancePx = with(density) { 46.dp.toPx() }
    val contentAlpha = (1f - (abs(dropletOffsetX.value) / insideCapsuleDistancePx)).coerceIn(0f, 1f)

    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (gapWidthDp.value > 0.01f) {
            Spacer(modifier = Modifier.width(gapWidthDp.value.dp))
        }

        Box(
            modifier = Modifier
                .then(
                    when {
                        slotWidthDp.value < 37.5f -> Modifier.width(slotWidthDp.value.dp)
                        isPanelOpen && sharedScope != null -> Modifier.width(lastMeasuredWidthDp)
                        else -> Modifier.widthIn(min = 38.dp).wrapContentWidth()
                    }
                )
                .height(38.dp)
                .onGloballyPositioned { coords ->
                    if (!isPanelOpen && coords.isAttached && coords.size.width > 0 && coords.size.height > 0) {
                        lastMeasuredWidthDp = with(density) { coords.size.width.toDp() }.coerceAtLeast(38.dp)
                        val bounds = coords.boundsInRoot()
                        if (bounds.width > 0f && bounds.height > 0f) {
                            onPositioned(bounds)
                        }
                    }
                }
        ) {
            // Liquid bridge drawn between status capsule and emerging/merging droplet
            val bridgeAlpha = dropletAlpha.value
            if (bridgeAlpha > 0.01f && slotWidthDp.value < 37.5f) {
                Canvas(
                    modifier = Modifier
                        .requiredHeight(38.dp)
                        .requiredWidth(38.dp)
                ) {
                    val H = size.height
                    val R = H / 2f
                    val cy = R

                    val cxDrop = R + dropletOffsetX.value
                    val cxCap = -gapWidthDp.value.dp.toPx() - R
                    val d = cxDrop - cxCap

                val dTouch = 2f * R
                val dSnap = 44.dp.toPx()

                if (d in 0.5f..dSnap) {
                    val bridgePath = Path()
                    val bridgeColor = scheme.surfaceContainerHigh.copy(alpha = bridgeAlpha)

                    if (d <= dTouch) {
                        bridgePath.moveTo(cxCap, cy - R)
                        bridgePath.lineTo(cxDrop, cy - R)
                        bridgePath.arcTo(
                            rect = Rect(cxDrop - R, cy - R, cxDrop + R, cy + R),
                            startAngleDegrees = -90f,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = false
                        )
                        bridgePath.lineTo(cxCap, cy + R)
                        bridgePath.arcTo(
                            rect = Rect(cxCap - R, cy - R, cxCap + R, cy + R),
                            startAngleDegrees = 90f,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = false
                        )
                        bridgePath.close()
                        drawPath(bridgePath, color = bridgeColor)
                    } else {
                        val stretch = ((d - dTouch) / (dSnap - dTouch)).coerceIn(0f, 1f)
                        val waistHalf = R * (1f - stretch).pow(0.75f)
                        val midX = (cxCap + cxDrop) / 2f

                        bridgePath.moveTo(cxCap, cy - R)
                        bridgePath.cubicTo(
                            cxCap + R * 0.4f, cy - R,
                            midX - 4.dp.toPx(), cy - waistHalf,
                            midX, cy - waistHalf
                        )
                        bridgePath.cubicTo(
                            midX + 4.dp.toPx(), cy - waistHalf,
                            cxDrop - R * 0.4f, cy - R,
                            cxDrop, cy - R
                        )
                        bridgePath.arcTo(
                            rect = Rect(cxDrop - R, cy - R, cxDrop + R, cy + R),
                            startAngleDegrees = -90f,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = false
                        )
                        bridgePath.lineTo(cxDrop, cy + R)
                        bridgePath.cubicTo(
                            cxDrop - R * 0.4f, cy + R,
                            midX + 4.dp.toPx(), cy + waistHalf,
                            midX, cy + waistHalf
                        )
                        bridgePath.cubicTo(
                            midX - 4.dp.toPx(), cy + waistHalf,
                            cxCap + R * 0.4f, cy + R,
                            cxCap, cy + R
                        )
                        bridgePath.arcTo(
                            rect = Rect(cxCap - R, cy - R, cxCap + R, cy + R),
                            startAngleDegrees = 90f,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = false
                        )
                        bridgePath.close()
                        drawPath(bridgePath, color = bridgeColor)
                    }
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = !isPanelOpen || sharedScope == null,
            enter = if (sharedScope != null) EnterTransition.None else fadeIn(animationSpec = tween(160)),
            exit = if (sharedScope != null) ExitTransition.None else fadeOut(animationSpec = tween(110))
        ) {
            val pillAnimScope = this
            val sharedPillMod = if (sharedScope != null) {
                with(sharedScope) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = NOW_PLAYING_SHARED_KEY),
                        animatedVisibilityScope = pillAnimScope,
                        boundsTransform = { _, _ -> nowPlayingBoundsSpec() },
                        enter = fadeIn(animationSpec = tween(durationMillis = 200, delayMillis = 60)),
                        exit = fadeOut(animationSpec = tween(durationMillis = 120)),
                        resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                            ContentScale.Crop,
                            Alignment.Center
                        ),
                        zIndexInOverlay = 2f,
                        clipInOverlayDuringTransition = OverlayClip(NOW_PLAYING_SHARED_CLIP_SHAPE)
                    )
                }
            } else Modifier

            Surface(
                shape = CircleShape,
                color = scheme.surfaceContainerHigh,
                modifier = Modifier
                    .then(sharedPillMod)
                    .requiredHeight(38.dp)
                    .then(
                        if (slotWidthDp.value < 37.5f) {
                            Modifier.requiredWidth(38.dp)
                        } else {
                            Modifier.wrapContentWidth()
                        }
                    )
                    .graphicsLayer {
                        scaleX = bounceScale.value * dropletScaleX.value
                        scaleY = bounceScale.value * dropletScaleY.value
                        translationX = dropletOffsetX.value
                        translationY = bounceOffsetY.value
                        alpha = bounceAlpha.value * dropletAlpha.value
                        transformOrigin = if (isPanelOpen || wasPanelOpen) TransformOrigin(1f, 0.5f) else TransformOrigin(0.5f, 0.5f)
                    }
                    .clip(CircleShape)
                    .then(
                        if (!isPanelOpen && gamepadFocusable) {
                            Modifier
                                .gamepadFocusOutline(shape = CircleShape, register = true)
                                .clickable {
                                    AudioUtil.playOk(context)
                                    onOpenPanel()
                                }
                        } else if (!isPanelOpen) {
                            // Top-bar now-playing chip: tap via pointerInput so it
                            // never becomes a focus target at all.
                            Modifier.pointerInput(onOpenPanel) {
                                detectTapGestures {
                                    AudioUtil.playOk(context)
                                    onOpenPanel()
                                }
                            }
                        } else Modifier
                    )
            ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .graphicsLayer {
                        alpha = contentAlpha
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                AnimatedVisibility(
                    visible = effectiveExpanded,
                    enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                            expandHorizontally(
                                expandFrom = Alignment.End,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            ) +
                            slideInHorizontally(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            ) { it / 3 },
                    exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                           shrinkHorizontally(
                               shrinkTowards = Alignment.End,
                               animationSpec = spring(
                                   dampingRatio = Spring.DampingRatioMediumBouncy,
                                   stiffness = Spring.StiffnessMediumLow
                                )
                           )
                ) {
                Row(
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.width(128.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = displayedTrack.title,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                lineHeight = 14.sp
                            ),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .fillMaxWidth()
                                .basicMarquee(
                                    iterations = Int.MAX_VALUE,
                                    repeatDelayMillis = 1000,
                                    initialDelayMillis = 600,
                                    velocity = 35.dp
                                )
                        )
                        val subtitle = displayedTrack.displayArtist
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                lineHeight = 11.sp
                            ),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .fillMaxWidth()
                                .basicMarquee(
                                    iterations = Int.MAX_VALUE,
                                    repeatDelayMillis = 1000,
                                    initialDelayMillis = 600,
                                    velocity = 35.dp
                                )
                        )
                    }
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(30.dp)
            ) {
                val ringStrokePx = with(LocalDensity.current) { 2.5.dp.toPx() }
                val ringStroke = remember(ringStrokePx) {
                    Stroke(width = ringStrokePx, cap = StrokeCap.Round)
                }
                CircularWavyProgressIndicator(
                    progress = {
                        val duration = track.durationMs.coerceAtLeast(1L)
                        (positionMsState.value.toFloat() / duration).coerceIn(0f, 1f)
                    },
                    modifier = Modifier.fillMaxSize(),
                    color = scheme.primary.copy(alpha = 0.85f),
                    trackColor = scheme.outlineVariant.copy(alpha = 0.3f),
                    stroke = ringStroke,
                    trackStroke = ringStroke,
                    wavelength = 10.dp
                )

                AnimatedContent(
                    targetState = albumArt,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(280, easing = FastOutSlowInEasing)) +
                         scaleIn(initialScale = 0.85f, animationSpec = tween(280, easing = FastOutSlowInEasing))) togetherWith
                        (fadeOut(animationSpec = tween(240, easing = FastOutSlowInEasing)) +
                         scaleOut(targetScale = 0.85f, animationSpec = tween(240, easing = FastOutSlowInEasing)))
                    },
                    label = "JacketMorph",
                    contentAlignment = Alignment.Center
                ) { art ->
                    if (art != null) {
                        val bitmap = remember(art) { art.asImageBitmap() }
                        Image(
                            bitmap = bitmap,
                            contentDescription = displayedTrack.title,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .graphicsLayer {
                                    rotationZ = (jacketRotation.floatValue * 72f) % 360f
                                },
                            contentScale = ContentScale.Crop
                        )
                    } else if (displayedTrack.isDefault) {
                        Icon(
                            painter = painterResource(R.drawable.ic_launcher_monochrome),
                            contentDescription = displayedTrack.title,
                            tint = scheme.primary,
                            modifier = Modifier
                                .size(17.dp)
                                .graphicsLayer {
                                    rotationZ = (jacketRotation.floatValue * 72f) % 360f
                                }
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = displayedTrack.title,
                            tint = scheme.primary,
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer {
                                    rotationZ = (jacketRotation.floatValue * 72f) % 360f
                                }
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

/**
 * Floating morphing dialog for Now Playing.
 * Morphs smoothly from the status dot using an overshoot spring animation.
 * Adaptively fits and re-layouts dynamically based on screen scale and height.
 * The playlist opens UPWARDS covering controls, preserving vertical space.
 */
@Composable
internal fun NowPlayingPanelOverlay(
    visible: Boolean,
    anchor: Rect? = null,
    endSafePad: Dp = 32.dp,
    hazeState: HazeState? = null,
    onClose: () -> Unit,
    onNavigateToAudioSettings: (() -> Unit)? = null
) {
    BackHandler(enabled = visible, onBack = onClose)

    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val sharedScope = LocalSharedTransitionScope.current
    val playPauseRequester = remember { FocusRequester() }

    AnimatedVisibility(
        visible = visible,
        enter = if (sharedScope != null) EnterTransition.None else fadeIn(animationSpec = tween(200)),
        exit = if (sharedScope != null) ExitTransition.None else fadeOut(animationSpec = tween(160)),
        modifier = Modifier.fillMaxSize()
    ) {
        val panelAnimScope = this
        GameSpacePopupContainer(
            visible = visible,
            name = "NowPlaying",
            modifier = Modifier.fillMaxSize(),
            firstFocusRequester = playPauseRequester
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val screenWidth = maxWidth
                val screenHeight = maxHeight

                val margin = 12.dp
                val dotTopDp = anchor?.let { with(density) { it.bottom.toDp() } } ?: 54.dp
                val dotRightDp = anchor?.let { with(density) { it.right.toDp() } } ?: (screenWidth - endSafePad)

                val dialogTop = (dotTopDp + 8.dp).coerceIn(8.dp, screenHeight - 120.dp)
                val availableHeight = (screenHeight - dialogTop - margin).coerceAtLeast(100.dp)

                // Select adaptive layout mode strictly based on available height in Compose DP
                val layoutMode = when {
                    availableHeight < 150.dp -> NowPlayingLayoutMode.ULTRA_COMPACT
                    availableHeight < 240.dp -> NowPlayingLayoutMode.COMPACT
                    availableHeight < 350.dp -> NowPlayingLayoutMode.EXPANDED
                    else -> NowPlayingLayoutMode.LARGE
                }

                val dialogWidth = when (layoutMode) {
                    NowPlayingLayoutMode.LARGE -> minOf(360.dp, screenWidth - 24.dp)
                    NowPlayingLayoutMode.EXPANDED -> minOf(350.dp, screenWidth - 24.dp)
                    NowPlayingLayoutMode.COMPACT -> minOf(340.dp, screenWidth - 24.dp)
                    NowPlayingLayoutMode.ULTRA_COMPACT -> minOf(320.dp, screenWidth - 24.dp)
                }

                val idealRight = dotRightDp
                val clampedRight = idealRight.coerceIn(dialogWidth + margin, screenWidth - margin)
                val dialogLeft = clampedRight - dialogWidth
                val cardShape = NOW_PLAYING_SHARED_CLIP_SHAPE

                val sharedCardMod = if (sharedScope != null) {
                    with(sharedScope) {
                        Modifier.sharedBounds(
                            sharedContentState = rememberSharedContentState(key = NOW_PLAYING_SHARED_KEY),
                            animatedVisibilityScope = panelAnimScope,
                            boundsTransform = { _, _ -> nowPlayingBoundsSpec() },
                            enter = fadeIn(animationSpec = tween(durationMillis = 220, delayMillis = 50)),
                            exit = fadeOut(animationSpec = tween(durationMillis = 180)),
                            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                                ContentScale.Crop,
                                Alignment.Center
                            ),
                            zIndexInOverlay = 2f,
                            clipInOverlayDuringTransition = OverlayClip(NOW_PLAYING_SHARED_CLIP_SHAPE)
                        )
                    }
                } else Modifier

                val isMorphing = sharedScope?.isTransitionActive == true
                val cardShadowElevation by animateDpAsState(
                    targetValue = if (visible && !isMorphing) 8.dp else 0.dp,
                    animationSpec = tween(durationMillis = if (isMorphing) 90 else 180),
                    label = "NowPlayingCardShadow"
                )

                // Fully transparent dismiss layer: Outside click closes the modal without darkening the screen
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .focusProperties { canFocus = false }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClose
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .offset(x = dialogLeft, y = dialogTop)
                            .focusProperties { canFocus = false }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                    ) {
                        Surface(
                            shape = cardShape,
                            color = scheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.24f)),
                            shadowElevation = cardShadowElevation,
                            modifier = Modifier
                                .then(sharedCardMod)
                                .width(dialogWidth)
                        ) {
                            NowPlayingDialogWindow(
                                layoutMode = layoutMode,
                                dialogWidth = dialogWidth,
                                availableHeight = availableHeight,
                                playPauseRequester = playPauseRequester,
                                onNavigateToAudioSettings = onNavigateToAudioSettings
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Manages the player content and the pull-up playlist sheet that opens UPWARDS.
 */
@Composable
private fun NowPlayingDialogWindow(
    layoutMode: NowPlayingLayoutMode,
    dialogWidth: Dp,
    availableHeight: Dp,
    playPauseRequester: FocusRequester,
    onNavigateToAudioSettings: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    val currentTrack by BgmManager.currentTrack.collectAsStateWithLifecycle()
    val isPlaying by BgmManager.isPlaying.collectAsStateWithLifecycle()
    val positionMs by BgmManager.playbackPositionMs.collectAsStateWithLifecycle()
    val albumArt by BgmManager.currentAlbumArt.collectAsStateWithLifecycle()
    val playlist by BgmManager.playlist.collectAsStateWithLifecycle()
    val repeatMode by BgmManager.repeatMode.collectAsStateWithLifecycle()
    val isShuffleEnabled by BgmManager.isShuffleEnabled.collectAsStateWithLifecycle()

    val track = currentTrack ?: BgmTrack.DEFAULT
    val durationMs = track.durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    // Pull-up playlist progress (0f = collapsed at bottom, 1f = fully covering dialog)
    val playlistProgress = remember { Animatable(0f) }

    val collapsedHeight = when (layoutMode) {
        NowPlayingLayoutMode.LARGE -> if (availableHeight >= 460.dp) 365.dp else 340.dp
        NowPlayingLayoutMode.EXPANDED -> 230.dp
        NowPlayingLayoutMode.COMPACT -> 138.dp
        NowPlayingLayoutMode.ULTRA_COMPACT -> 94.dp
    }
    val maxExpandedHeight = when (layoutMode) {
        NowPlayingLayoutMode.LARGE -> minOf(availableHeight, 480.dp).coerceAtLeast(collapsedHeight)
        NowPlayingLayoutMode.EXPANDED -> minOf(availableHeight, 360.dp).coerceAtLeast(collapsedHeight)
        NowPlayingLayoutMode.COMPACT -> minOf(availableHeight, 280.dp).coerceAtLeast(collapsedHeight)
        NowPlayingLayoutMode.ULTRA_COMPACT -> minOf(availableHeight, 200.dp).coerceAtLeast(collapsedHeight)
    }

    val currentCardHeight = collapsedHeight + (maxExpandedHeight - collapsedHeight) * playlistProgress.value
    val triggerBarHeight = 44.dp
    val totalTravelDp = (collapsedHeight - triggerBarHeight).coerceAtLeast(1.dp)
    val totalTravelPx = with(density) { totalTravelDp.toPx() }
    val updatedTotalTravelPx by rememberUpdatedState(totalTravelPx)

    Box(
        modifier = Modifier
            .width(dialogWidth)
            .height(currentCardHeight)
            .clip(RoundedCornerShape(28.dp))
    ) {
        // LAYER 1: Player controls underneath
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = triggerBarHeight)
        ) {
            when (layoutMode) {
                NowPlayingLayoutMode.LARGE -> {
                    LargePlayerContent(
                        track = track,
                        albumArt = albumArt,
                        isPlaying = isPlaying,
                        durationMs = durationMs,
                        progress = progress,
                        positionMs = positionMs,
                        repeatMode = repeatMode,
                        isShuffleEnabled = isShuffleEnabled,
                        availableHeight = availableHeight,
                        playPauseRequester = playPauseRequester
                    )
                }
                NowPlayingLayoutMode.EXPANDED -> {
                    ExpandedPlayerContent(
                        track = track,
                        albumArt = albumArt,
                        isPlaying = isPlaying,
                        durationMs = durationMs,
                        progress = progress,
                        positionMs = positionMs,
                        repeatMode = repeatMode,
                        isShuffleEnabled = isShuffleEnabled,
                        playPauseRequester = playPauseRequester
                    )
                }
                NowPlayingLayoutMode.COMPACT -> {
                    CompactPlayerContent(
                        track = track,
                        isPlaying = isPlaying,
                        durationMs = durationMs,
                        progress = progress,
                        positionMs = positionMs,
                        playPauseRequester = playPauseRequester
                    )
                }
                NowPlayingLayoutMode.ULTRA_COMPACT -> {
                    UltraCompactPlayerContent(
                        track = track,
                        isPlaying = isPlaying,
                        playPauseRequester = playPauseRequester
                    )
                }
            }

            if (onNavigateToAudioSettings != null && layoutMode == NowPlayingLayoutMode.LARGE) {
                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHighest,
                    contentColor = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 12.dp, end = 12.dp)
                        .size(32.dp)
                        .gamepadFocusOutline(
                            shape = CircleShape,
                            register = true,
                            onActivate = {
                                AudioUtil.playOk(context)
                                onNavigateToAudioSettings()
                            }
                        )
                        .clip(CircleShape)
                        .focusProperties { canFocus = false }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                AudioUtil.playOk(context)
                                onNavigateToAudioSettings()
                            }
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Audio settings",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // LAYER 2: Draggable pull-up Playlist Sheet (opens UPWARDS, covering seekbar & controls)
        val currentSheetOffsetY = (totalTravelPx * (1f - playlistProgress.value)).roundToInt()
        val togglePlaylist: () -> Unit = {
            coroutineScope.launch {
                AudioUtil.playOk(context)
                val target = if (playlistProgress.value > 0.5f) 0f else 1f
                playlistProgress.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
        }
        val playlistListState = rememberLazyListState()
        RegisterGamepadActions(
            enabled = playlistProgress.value > 0.5f,
            scrollState = playlistListState
        )

        Surface(
            shape = RoundedCornerShape(
                topStart = 24.dp,
                topEnd = 24.dp,
                bottomStart = 28.dp,
                bottomEnd = 28.dp
            ),
            color = scheme.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .height(currentCardHeight)
                .offset { IntOffset(0, currentSheetOffsetY) }
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header & Drag Handle (44 dp) — Box keeps the center drag pill dead-center
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(triggerBarHeight)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .gamepadFocusOutline(
                            shape = RoundedCornerShape(14.dp),
                            register = true,
                            onActivate = togglePlaylist
                        )
                        .padding(horizontal = 4.dp)
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { deltaPx ->
                                val deltaFraction = -deltaPx / updatedTotalTravelPx
                                val nextProgress = (playlistProgress.value + deltaFraction).coerceIn(0f, 1f)
                                coroutineScope.launch {
                                    playlistProgress.snapTo(nextProgress)
                                }
                            },
                            onDragStopped = { velocity ->
                                coroutineScope.launch {
                                    val target = when {
                                        velocity < -350f -> 1f
                                        velocity > 350f -> 0f
                                        else -> if (playlistProgress.value > 0.4f) 1f else 0f
                                    }
                                    playlistProgress.animateTo(
                                        targetValue = target,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                }
                            }
                        )
                        .focusProperties { canFocus = false }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = togglePlaylist
                        )
                ) {
                    Row(
                        modifier = Modifier.align(Alignment.CenterStart),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.bgm_now_playing_playlist),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            ),
                            color = scheme.onSurface
                        )
                        ExpressiveBadge(
                            text = "${playlist.size}",
                            container = scheme.secondaryContainer,
                            content = scheme.onSecondaryContainer
                        )
                    }

                    // Dead-center drag handle pill
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(34.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(scheme.onSurfaceVariant.copy(alpha = 0.42f))
                    )

                    // Right trigger action indicator with continuous chevron rotation
                    Row(
                        modifier = Modifier.align(Alignment.CenterEnd),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (playlistProgress.value > 0.5f) {
                                stringResource(R.string.bgm_now_playing_title)
                            } else {
                                stringResource(R.string.bgm_view_playlist)
                            },
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            ),
                            color = scheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer {
                                    rotationZ = playlistProgress.value * 180f
                                }
                        )
                    }
                }

                // Playlist Track List (visible as sheet is pulled up)
                if (playlistProgress.value > 0.05f) {
                    val listAlpha = ((playlistProgress.value - 0.1f) / 0.9f).coerceIn(0f, 1f)
                    val showTopFade by remember(playlistListState) {
                        derivedStateOf { playlistListState.canScrollBackward }
                    }
                    val showBottomFade by remember(playlistListState) {
                        derivedStateOf { playlistListState.canScrollForward }
                    }
                    val topFadeAlpha by animateFloatAsState(
                        targetValue = if (showTopFade) 1f else 0f,
                        animationSpec = tween(160),
                        label = "PlaylistTopFade"
                    )
                    val bottomFadeAlpha by animateFloatAsState(
                        targetValue = if (showBottomFade) 1f else 0f,
                        animationSpec = tween(160),
                        label = "PlaylistBottomFade"
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .graphicsLayer { alpha = listAlpha }
                    ) {
                        LazyColumn(
                            state = playlistListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(playlist.size, key = { index -> playlist[index].id }) { index ->
                                val item = playlist[index]
                                val isCurrent = item.id == track.id
                                val itemBg = if (isCurrent) scheme.secondaryContainer.copy(alpha = 0.6f) else Color.Transparent
                                val selectTrack: () -> Unit = {
                                    AudioUtil.playOk(context)
                                    BgmManager.selectTrack(context, item)
                                    // Collapse sheet back down to reveal player controls
                                    coroutineScope.launch {
                                        playlistProgress.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = itemBg,
                                    contentColor = if (isCurrent) scheme.onSecondaryContainer else scheme.onSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .gamepadFocusOutline(
                                            shape = RoundedCornerShape(14.dp),
                                            register = true,
                                            onActivate = selectTrack
                                        )
                                        .focusProperties { canFocus = false }
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = selectTrack
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isCurrent) scheme.primaryContainer else scheme.surfaceContainerHigh,
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                if (isCurrent && isPlaying) {
                                                    NowPlayingBars(color = scheme.onPrimaryContainer, modifier = Modifier.size(14.dp))
                                                } else if (item.isDefault) {
                                                    Icon(
                                                        painter = painterResource(R.drawable.ic_launcher_monochrome),
                                                        contentDescription = null,
                                                        tint = if (isCurrent) scheme.onPrimaryContainer else scheme.primary,
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Rounded.MusicNote,
                                                        contentDescription = null,
                                                        tint = if (isCurrent) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                    fontSize = 11.5.sp,
                                                    lineHeight = 14.sp
                                                ),
                                                color = if (isCurrent) scheme.onSecondaryContainer else scheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = item.displayArtist,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, lineHeight = 12.sp),
                                                color = if (isCurrent) scheme.onSecondaryContainer.copy(alpha = 0.8f)
                                                else scheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (item.formattedDuration.isNotEmpty()) {
                                            Text(
                                                text = item.formattedDuration,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 9.5.sp,
                                                    fontFeatureSettings = "tnum"
                                                ),
                                                color = if (isCurrent) scheme.onSecondaryContainer.copy(alpha = 0.9f)
                                                else scheme.onSurfaceVariant.copy(alpha = 0.75f)
                                            )
                                        }
                                    }
                                }
                            }

                            if (onNavigateToAudioSettings != null && playlist.size <= 1) {
                                item(key = "add_music_cta") {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = scheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp)
                                            .gamepadFocusOutline(
                                                shape = RoundedCornerShape(16.dp),
                                                register = true,
                                                onActivate = {
                                                    AudioUtil.playOk(context)
                                                    onNavigateToAudioSettings()
                                                }
                                            )
                                            .clip(RoundedCornerShape(16.dp))
                                            .focusProperties { canFocus = false }
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = {
                                                    AudioUtil.playOk(context)
                                                    onNavigateToAudioSettings()
                                                }
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = scheme.primaryContainer,
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.LibraryMusic,
                                                        contentDescription = null,
                                                        tint = scheme.onPrimaryContainer,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Manage playlist",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = scheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "Add custom music in Audio Settings",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = scheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = null,
                                                tint = scheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (topFadeAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .height(14.dp)
                                    .graphicsLayer { alpha = topFadeAlpha }
                                    .background(
                                        Brush.verticalGradient(
                                            0f to scheme.surfaceContainerHighest,
                                            1f to Color.Transparent
                                        )
                                    )
                            )
                        }
                        if (bottomFadeAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(16.dp)
                                    .graphicsLayer { alpha = bottomFadeAlpha }
                                    .background(
                                        Brush.verticalGradient(
                                            0f to Color.Transparent,
                                            1f to scheme.surfaceContainerHighest
                                        )
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// Player Contents (Large, Expanded, Compact, Ultra-Compact)
// ──────────────────────────────────────────────────────────────────────────────

@Composable
private fun LargePlayerContent(
    track: BgmTrack,
    albumArt: Bitmap?,
    isPlaying: Boolean,
    durationMs: Long,
    progress: Float,
    positionMs: Long,
    repeatMode: BgmRepeatMode,
    isShuffleEnabled: Boolean,
    availableHeight: Dp,
    playPauseRequester: FocusRequester
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme

    val artSize = if (availableHeight >= 460.dp) 140.dp else 125.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Hero Album Cover Art
        ExpressiveJacket(
            art = albumArt,
            track = track,
            isPlaying = isPlaying,
            size = artSize,
            onClick = { AudioUtil.playOk(context) }
        )

        Spacer(Modifier.height(8.dp))

        // Title & Artist with smooth track-change transition
        AnimatedContent(
            targetState = track,
            contentKey = { it.id },
            transitionSpec = {
                (fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 4 }) togetherWith
                    (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 4 })
            },
            label = "LargeTrackMetaTransition"
        ) { targetTrack ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = targetTrack.title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.5.sp,
                        lineHeight = 21.sp,
                        letterSpacing = (-0.3).sp
                    ),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(
                        iterations = Int.MAX_VALUE,
                        repeatDelayMillis = 1000,
                        initialDelayMillis = 600,
                        velocity = 40.dp
                    )
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = targetTrack.displayArtist,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        lineHeight = 16.sp
                    ),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Squiggly seekbar with timestamps
        var scrubFraction by remember { mutableStateOf<Float?>(null) }
        val shownFraction = scrubFraction ?: progress

        ExpressiveSquigglySeekbar(
            progress = shownFraction,
            isPlaying = isPlaying,
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
            onValueChange = { scrubFraction = it },
            onValueChangeFinished = { fraction ->
                scrubFraction = null
                BgmManager.seekTo((fraction * durationMs).toLong())
                fireTapHaptic(haptic)
            }
        )

        Spacer(Modifier.height(2.dp))

        val elapsedMs = (shownFraction * durationMs).toLong()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BgmManager.formatTimeMs(elapsedMs),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = scheme.onSurfaceVariant
            )
            Text(
                text = track.formattedDuration.ifEmpty { "0:00" },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = scheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(6.dp))

        // 5-button transport controls
        val repeatIcon = if (repeatMode == BgmRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExpressiveToggleButton(
                icon = repeatIcon,
                contentDescription = if (repeatMode == BgmRepeatMode.ONE)
                    stringResource(R.string.bgm_now_playing_repeat_one)
                else stringResource(R.string.bgm_now_playing_repeat_all),
                isActive = repeatMode == BgmRepeatMode.ONE,
                activeColor = scheme.tertiaryContainer,
                activeContent = scheme.onTertiaryContainer,
                inactiveColor = Color.Transparent,
                inactiveContent = scheme.onSurfaceVariant,
                defaultShape = RoundedCornerShape(19.dp),
                activeShape = RoundedCornerShape(12.dp),
                size = 38.dp,
                iconSize = 18.dp,
                rotationDegrees = if (repeatMode == BgmRepeatMode.ONE) 180f else 0f,
                onClick = { BgmManager.toggleRepeatMode(context) }
            )

            ExpressiveNudgeButton(
                icon = Icons.Rounded.SkipPrevious,
                contentDescription = stringResource(R.string.bgm_now_playing_previous),
                nudgeDp = (-4).dp,
                tint = scheme.onSurface,
                container = scheme.surfaceContainerHighest,
                size = 48.dp,
                iconSize = 21.dp,
                defaultShape = RoundedCornerShape(24.dp),
                pressedShape = RoundedCornerShape(12.dp),
                onClick = {
                    AudioUtil.playOk(context)
                    BgmManager.playPreviousOrRestart(context)
                }
            )

            ExpressivePlayPauseButton(
                isPlaying = isPlaying,
                tint = scheme.onPrimary,
                container = scheme.primary,
                size = if (isPlaying) 68.dp else 56.dp,
                height = 54.dp,
                iconSize = 25.dp,
                modifier = Modifier.focusRequester(playPauseRequester),
                onClick = {
                    AudioUtil.playOk(context)
                    BgmManager.togglePlayPause(context)
                }
            )

            ExpressiveNudgeButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.bgm_now_playing_next),
                nudgeDp = 4.dp,
                tint = scheme.onSurface,
                container = scheme.surfaceContainerHighest,
                size = 48.dp,
                iconSize = 21.dp,
                defaultShape = RoundedCornerShape(24.dp),
                pressedShape = RoundedCornerShape(12.dp),
                onClick = {
                    AudioUtil.playOk(context)
                    BgmManager.playNext(context)
                }
            )

            ExpressiveToggleButton(
                icon = Icons.Rounded.Shuffle,
                contentDescription = stringResource(R.string.bgm_shuffle),
                isActive = isShuffleEnabled,
                activeColor = scheme.tertiaryContainer,
                activeContent = scheme.onTertiaryContainer,
                inactiveColor = Color.Transparent,
                inactiveContent = scheme.onSurfaceVariant,
                defaultShape = RoundedCornerShape(19.dp),
                activeShape = RoundedCornerShape(12.dp),
                size = 38.dp,
                iconSize = 18.dp,
                rotationDegrees = 0f,
                onClick = { BgmManager.toggleShuffle(context) }
            )
        }
    }
}

@Composable
private fun ExpandedPlayerContent(
    track: BgmTrack,
    albumArt: Bitmap?,
    isPlaying: Boolean,
    durationMs: Long,
    progress: Float,
    positionMs: Long,
    repeatMode: BgmRepeatMode,
    isShuffleEnabled: Boolean,
    playPauseRequester: FocusRequester
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 4.dp)
    ) {
        // Header: Album cover + title + artist (NO X close button)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExpressiveJacket(
                art = albumArt,
                track = track,
                isPlaying = isPlaying,
                onClick = { AudioUtil.playOk(context) }
            )

            Spacer(Modifier.width(12.dp))

            AnimatedContent(
                targetState = track,
                contentKey = { it.id },
                transitionSpec = {
                    (fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 4 }) togetherWith
                        (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 4 })
                },
                modifier = Modifier.weight(1f),
                label = "ExpandedTrackMetaTransition"
            ) { targetTrack ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = targetTrack.title,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp,
                            lineHeight = 21.sp,
                            letterSpacing = (-0.3).sp
                        ),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.basicMarquee(
                            iterations = Int.MAX_VALUE,
                            repeatDelayMillis = 1000,
                            initialDelayMillis = 600,
                            velocity = 40.dp
                        )
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = targetTrack.displayArtist,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            lineHeight = 17.sp
                        ),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Squiggly seekbar with timestamps
        var scrubFraction by remember { mutableStateOf<Float?>(null) }
        val shownFraction = scrubFraction ?: progress

        ExpressiveSquigglySeekbar(
            progress = shownFraction,
            isPlaying = isPlaying,
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
            onValueChange = { scrubFraction = it },
            onValueChangeFinished = { fraction ->
                scrubFraction = null
                BgmManager.seekTo((fraction * durationMs).toLong())
                fireTapHaptic(haptic)
            }
        )

        Spacer(Modifier.height(2.dp))

        val elapsedMs = (shownFraction * durationMs).toLong()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BgmManager.formatTimeMs(elapsedMs),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = scheme.onSurfaceVariant
            )
            Text(
                text = track.formattedDuration.ifEmpty { "0:00" },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = scheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(6.dp))

        // 5-button transport controls
        val repeatIcon = if (repeatMode == BgmRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExpressiveToggleButton(
                icon = repeatIcon,
                contentDescription = if (repeatMode == BgmRepeatMode.ONE)
                    stringResource(R.string.bgm_now_playing_repeat_one)
                else stringResource(R.string.bgm_now_playing_repeat_all),
                isActive = repeatMode == BgmRepeatMode.ONE,
                activeColor = scheme.tertiaryContainer,
                activeContent = scheme.onTertiaryContainer,
                inactiveColor = Color.Transparent,
                inactiveContent = scheme.onSurfaceVariant,
                defaultShape = RoundedCornerShape(19.dp),
                activeShape = RoundedCornerShape(12.dp),
                size = 38.dp,
                iconSize = 18.dp,
                rotationDegrees = if (repeatMode == BgmRepeatMode.ONE) 180f else 0f,
                onClick = { BgmManager.toggleRepeatMode(context) }
            )

            ExpressiveNudgeButton(
                icon = Icons.Rounded.SkipPrevious,
                contentDescription = stringResource(R.string.bgm_now_playing_previous),
                nudgeDp = (-4).dp,
                tint = scheme.onSurface,
                container = scheme.surfaceContainerHighest,
                size = 48.dp,
                iconSize = 21.dp,
                defaultShape = RoundedCornerShape(24.dp),
                pressedShape = RoundedCornerShape(12.dp),
                onClick = {
                    AudioUtil.playOk(context)
                    BgmManager.playPreviousOrRestart(context)
                }
            )

            ExpressivePlayPauseButton(
                isPlaying = isPlaying,
                tint = scheme.onPrimary,
                container = scheme.primary,
                size = if (isPlaying) 68.dp else 56.dp,
                height = 54.dp,
                iconSize = 25.dp,
                modifier = Modifier.focusRequester(playPauseRequester),
                onClick = {
                    AudioUtil.playOk(context)
                    BgmManager.togglePlayPause(context)
                }
            )

            ExpressiveNudgeButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.bgm_now_playing_next),
                nudgeDp = 4.dp,
                tint = scheme.onSurface,
                container = scheme.surfaceContainerHighest,
                size = 48.dp,
                iconSize = 21.dp,
                defaultShape = RoundedCornerShape(24.dp),
                pressedShape = RoundedCornerShape(12.dp),
                onClick = {
                    AudioUtil.playOk(context)
                    BgmManager.playNext(context)
                }
            )

            ExpressiveToggleButton(
                icon = Icons.Rounded.Shuffle,
                contentDescription = stringResource(R.string.bgm_shuffle),
                isActive = isShuffleEnabled,
                activeColor = scheme.tertiaryContainer,
                activeContent = scheme.onTertiaryContainer,
                inactiveColor = Color.Transparent,
                inactiveContent = scheme.onSurfaceVariant,
                defaultShape = RoundedCornerShape(19.dp),
                activeShape = RoundedCornerShape(12.dp),
                size = 38.dp,
                iconSize = 18.dp,
                rotationDegrees = 0f,
                onClick = { BgmManager.toggleShuffle(context) }
            )
        }
    }
}

@Composable
private fun CompactPlayerContent(
    track: BgmTrack,
    isPlaying: Boolean,
    durationMs: Long,
    progress: Float,
    positionMs: Long,
    playPauseRequester: FocusRequester
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp)
    ) {
        // One-line title + artist on left, huge Pause + Next on right (NO X close button)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 19.sp
                    ),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(
                        iterations = Int.MAX_VALUE,
                        repeatDelayMillis = 1000,
                        initialDelayMillis = 600,
                        velocity = 35.dp
                    )
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = track.displayArtist,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    ),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(10.dp))

            // Pause button on the right
            ExpressivePlayPauseButton(
                isPlaying = isPlaying,
                tint = scheme.onPrimary,
                container = scheme.primary,
                size = if (isPlaying) 54.dp else 46.dp,
                height = 42.dp,
                iconSize = 22.dp,
                modifier = Modifier.focusRequester(playPauseRequester),
                onClick = {
                    AudioUtil.playOk(context)
                    BgmManager.togglePlayPause(context)
                }
            )

            Spacer(Modifier.width(6.dp))

            // Next button
            ExpressiveNudgeButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.bgm_now_playing_next),
                nudgeDp = 4.dp,
                tint = scheme.onSurface,
                container = scheme.surfaceContainerHighest,
                size = 42.dp,
                iconSize = 20.dp,
                defaultShape = RoundedCornerShape(21.dp),
                pressedShape = RoundedCornerShape(10.dp),
                onClick = {
                    AudioUtil.playOk(context)
                    BgmManager.playNext(context)
                }
            )
        }

        Spacer(Modifier.height(5.dp))

        // Seekbar below this one-line layout
        var scrubFraction by remember { mutableStateOf<Float?>(null) }
        val shownFraction = scrubFraction ?: progress

        ExpressiveSquigglySeekbar(
            progress = shownFraction,
            isPlaying = isPlaying,
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
            onValueChange = { scrubFraction = it },
            onValueChangeFinished = { fraction ->
                scrubFraction = null
                BgmManager.seekTo((fraction * durationMs).toLong())
                fireTapHaptic(haptic)
            }
        )

        Spacer(Modifier.height(1.dp))

        val elapsedMs = (shownFraction * durationMs).toLong()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = BgmManager.formatTimeMs(elapsedMs),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 9.5.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = scheme.onSurfaceVariant
            )
            Text(
                text = track.formattedDuration.ifEmpty { "0:00" },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 9.5.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = scheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UltraCompactPlayerContent(
    track: BgmTrack,
    isPlaying: Boolean,
    playPauseRequester: FocusRequester
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                ),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarquee(
                    iterations = Int.MAX_VALUE,
                    repeatDelayMillis = 1000,
                    initialDelayMillis = 600,
                    velocity = 35.dp
                )
            )
            Text(
                text = track.displayArtist,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.width(10.dp))

        ExpressivePlayPauseButton(
            isPlaying = isPlaying,
            tint = scheme.onPrimary,
            container = scheme.primary,
            size = 44.dp,
            height = 38.dp,
            iconSize = 20.dp,
            modifier = Modifier.focusRequester(playPauseRequester),
            onClick = {
                AudioUtil.playOk(context)
                BgmManager.togglePlayPause(context)
            }
        )

        Spacer(Modifier.width(6.dp))

        ExpressiveNudgeButton(
            icon = Icons.Rounded.SkipNext,
            contentDescription = stringResource(R.string.bgm_now_playing_next),
            nudgeDp = 3.dp,
            tint = scheme.onSurface,
            container = scheme.surfaceContainerHighest,
            size = 38.dp,
            iconSize = 18.dp,
            defaultShape = RoundedCornerShape(19.dp),
            pressedShape = RoundedCornerShape(10.dp),
            onClick = {
                AudioUtil.playOk(context)
                BgmManager.playNext(context)
            }
        )
    }
}

// ──────────────────────────────────────────────────────────────────────────────
// Expressive Atoms
// ──────────────────────────────────────────────────────────────────────────────

@Composable
private fun ExpressiveJacket(
    art: Bitmap?,
    track: BgmTrack,
    isPlaying: Boolean,
    size: Dp = 56.dp,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme

    val isLarge = size > 80.dp
    val defaultCorner = if (isLarge) 30.dp else 28.dp
    val activeCorner = if (isLarge) 20.dp else 16.dp
    val jacketCorner by animateDpAsState(
        targetValue = if (isPlaying) activeCorner else defaultCorner,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 600f),
        label = "JacketCorner"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 500f),
        label = "JacketPress"
    )

    val bitmap = art?.let { remember(it) { it.asImageBitmap() } }

    if (bitmap == null && track.isDefault) {
        MorphBadge(
            shape = BentoShapes.Cookie12,
            pressedShape = BentoShapes.SoftBurst,
            color = scheme.primaryContainer,
            size = size,
            engaged = { if (isPressed) 1f else 0f },
            modifier = Modifier
                .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                .focusProperties { canFocus = false }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_launcher_monochrome),
                contentDescription = track.title,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size(if (isLarge) size * 0.56f else size * 0.58f)
            )
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(jacketCorner),
        color = if (bitmap != null) scheme.surfaceContainerHighest else scheme.secondaryContainer,
        border = if (bitmap != null) BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.25f)) else null,
        shadowElevation = if (isLarge) 6.dp else 0.dp,
        modifier = Modifier
            .size(size)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .focusProperties { canFocus = false }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = track.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = scheme.onSecondaryContainer,
                    modifier = Modifier.size(if (isLarge) size * 0.42f else 24.dp)
                )
            }
        }
    }
}

@Composable
private fun ExpressiveSquigglySeekbar(
    progress: Float,
    isPlaying: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(progress) }
    val currentFraction = (if (isDragging) dragProgress else progress).coerceIn(0f, 1f)

    val amplitudeDp by animateDpAsState(
        targetValue = if (isPlaying && !isDragging) 3.5.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 350f),
        label = "WaveAmplitude"
    )
    val thumbWidthDp by animateDpAsState(
        targetValue = if (isDragging) 6.dp else 4.dp,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 600f),
        label = "ThumbWidth"
    )
    val thumbHeightDp by animateDpAsState(
        targetValue = if (isDragging) 26.dp else 18.dp,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 600f),
        label = "ThumbHeight"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "WavePhase")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "PhaseShift"
    )

    val latestFraction by rememberUpdatedState(currentFraction)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    val delta = when (event.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> -0.05f
                        KeyEvent.KEYCODE_DPAD_RIGHT -> 0.05f
                        else -> 0f
                    }
                    if (delta != 0f) {
                        val next = (latestFraction + delta).coerceIn(0f, 1f)
                        latestOnValueChange(next)
                        latestOnValueChangeFinished(next)
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
            .gamepadFocusOutline(
                shape = RoundedCornerShape(8.dp),
                register = true,
                slider = true
            )
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val newFraction = (offset.x / size.width).coerceIn(0f, 1f)
                    onValueChange(newFraction)
                    onValueChangeFinished(newFraction)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragProgress = (offset.x / size.width).coerceIn(0f, 1f)
                        onValueChange(dragProgress)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragProgress = (change.position.x / size.width).coerceIn(0f, 1f)
                        onValueChange(dragProgress)
                    },
                    onDragEnd = {
                        isDragging = false
                        onValueChangeFinished(dragProgress)
                    },
                    onDragCancel = {
                        isDragging = false
                        onValueChangeFinished(dragProgress)
                    }
                )
            }
    ) {
        val strokeWidthPx = 4.dp.toPx()
        val thumbWidthPx = thumbWidthDp.toPx()
        val thumbHeightPx = thumbHeightDp.toPx()
        val gapPx = 7.dp.toPx()
        val wavelengthPx = 22.dp.toPx()
        val amplitudePx = amplitudeDp.toPx()
        val centerY = size.height / 2f

        val usableWidth = (size.width - thumbWidthPx).coerceAtLeast(1f)
        val thumbCenterX = (thumbWidthPx / 2f) + (usableWidth * currentFraction)

        // Active squiggly wave (left of vertical-bar thumb)
        val activeEndX = (thumbCenterX - thumbWidthPx / 2f - gapPx).coerceAtLeast(0f)
        if (activeEndX > 0f) {
            val wavePath = Path()
            val stepPx = 2f
            var x = 0f
            while (x <= activeEndX) {
                val angularFreq = (2f * Math.PI / wavelengthPx).toFloat()
                val y = centerY + amplitudePx * kotlin.math.sin(angularFreq * x - phase)
                if (x == 0f) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                x += stepPx
            }
            drawPath(
                path = wavePath,
                color = activeColor,
                style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Inactive flat track + end-stop dot (right of vertical-bar thumb)
        val inactiveStartX = (thumbCenterX + thumbWidthPx / 2f + gapPx).coerceAtMost(size.width)
        val trackEndX = size.width - (strokeWidthPx / 2f)
        if (inactiveStartX < trackEndX) {
            drawLine(
                color = inactiveColor,
                start = Offset(inactiveStartX, centerY),
                end = Offset(trackEndX, centerY),
                strokeWidth = strokeWidthPx,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = activeColor,
                radius = 2.dp.toPx(),
                center = Offset(trackEndX, centerY)
            )
        }

        // Vertical bar thumb
        drawRect(
            color = activeColor,
            topLeft = Offset(
                x = thumbCenterX - thumbWidthPx / 2f,
                y = centerY - thumbHeightPx / 2f
            ),
            size = Size(width = thumbWidthPx, height = thumbHeightPx)
        )
    }
}

@Composable
private fun Modifier.expressiveBounceClickable(
    pressedScale: Float = 0.88f,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 500f),
        label = "ExpressiveBounceScale"
    )

    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .focusProperties { canFocus = false }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}

@Composable
private fun ExpressiveToggleButton(
    icon: ImageVector,
    contentDescription: String?,
    isActive: Boolean,
    activeColor: Color,
    activeContent: Color,
    inactiveColor: Color,
    inactiveContent: Color,
    defaultShape: Shape,
    activeShape: Shape,
    size: Dp,
    iconSize: Dp,
    rotationDegrees: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.80f else 1f,
        animationSpec = spring(dampingRatio = 0.48f, stiffness = 500f),
        label = "ToggleScale"
    )
    val rotation by animateFloatAsState(
        targetValue = rotationDegrees,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 650f),
        label = "ToggleRotation"
    )

    val resolvedShape = when {
        isPressed -> RoundedCornerShape(12.dp)
        isActive -> activeShape
        else -> defaultShape
    }

    Surface(
        shape = resolvedShape,
        color = if (isActive) activeColor else inactiveColor,
        contentColor = if (isActive) activeContent else inactiveContent,
        modifier = modifier
            .size(size)
            .gamepadFocusOutline(
                shape = resolvedShape,
                register = true,
                onActivate = onClick
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = rotation
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            .expressiveBounceClickable(pressedScale = 0.80f, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isActive) activeContent else inactiveContent,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer { rotationZ = rotation }
            )
        }
    }
}

@Composable
private fun ExpressiveNudgeButton(
    icon: ImageVector,
    contentDescription: String?,
    nudgeDp: Dp,
    tint: Color,
    container: Color,
    size: Dp,
    iconSize: Dp,
    defaultShape: Shape,
    pressedShape: Shape,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.84f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 500f),
        label = "NudgeScale"
    )
    val nudgeTranslationX by animateFloatAsState(
        targetValue = if (isPressed) nudgeDp.value * LocalDensity.current.density else 0f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 500f),
        label = "NudgeX"
    )

    val resolvedShape = if (isPressed) pressedShape else defaultShape

    Surface(
        shape = resolvedShape,
        color = container,
        contentColor = tint,
        modifier = modifier
            .size(size)
            .gamepadFocusOutline(
                shape = resolvedShape,
                register = true,
                onActivate = onClick
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = nudgeTranslationX
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            .expressiveBounceClickable(pressedScale = 0.84f, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun ExpressivePlayPauseButton(
    isPlaying: Boolean,
    tint: Color,
    container: Color,
    size: Dp,
    height: Dp,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val corner by animateDpAsState(
        targetValue = if (isPlaying) 18.dp else 28.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 600f),
        label = "PlayPauseCorner"
    )
    val pressedCorner by animateDpAsState(
        targetValue = 13.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 600f),
        label = "PlayPausePressedCorner"
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 500f),
        label = "PlayPauseScale"
    )

    val resolvedCorner = if (isPressed) pressedCorner else corner
    val resolvedShape = RoundedCornerShape(resolvedCorner)

    Surface(
        shape = resolvedShape,
        color = container,
        contentColor = tint,
        modifier = modifier
            .width(size)
            .height(height)
            .gamepadFocusOutline(
                shape = resolvedShape,
                register = true,
                onActivate = onClick
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            .expressiveBounceClickable(pressedScale = 0.86f, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(iconSize)
        ) {
            Crossfade(
                targetState = isPlaying,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 650f),
                label = "PlayPauseIcon"
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playing)
                        stringResource(R.string.bgm_now_playing_pause)
                    else stringResource(R.string.bgm_now_playing_play),
                    tint = tint,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

@Composable
private fun ExpressiveBadge(
    text: String,
    container: Color,
    content: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp
            )
        )
    }
}

@Composable
private fun NowPlayingBars(
    color: Color,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "EqBars")
    val bar1 = transition.animateFloat(
        initialValue = 0.3f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(400, easing = LinearEasing), RepeatMode.Reverse
        ), label = "bar1"
    )
    val bar2 = transition.animateFloat(
        initialValue = 0.6f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            tween(350, easing = LinearEasing), RepeatMode.Reverse
        ), label = "bar2"
    )
    val bar3 = transition.animateFloat(
        initialValue = 0.4f, targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            tween(500, easing = LinearEasing), RepeatMode.Reverse
        ), label = "bar3"
    )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(bar1, bar2, bar3).forEach { barState ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleY = barState.value
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .clip(RoundedCornerShape(1.dp))
                    .background(color)
            )
        }
    }
}
