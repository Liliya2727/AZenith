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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package zx.azenith.ui.sidepanel

import zx.azenith.R
import androidx.compose.ui.res.stringResource
import zx.azenith.ui.component.LocalAppBlurEnabled
import zx.azenith.ui.component.LocalAppHazeState
import zx.azenith.ui.component.appBarFade
import zx.azenith.ui.gamespace.ZXFloatingAppManager
import zx.azenith.ui.livemonitor.FloatingMonitorPill
import zx.azenith.ui.livemonitor.LiveMonitorSubscreen
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.view.Choreographer
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.core.tween
import androidx.compose.ui.MotionDurationScale
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.min
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import zx.azenith.ui.theme.AZenithTheme
import zx.azenith.ui.component.ResetConfirmDialog
import zx.azenith.ui.util.ConfigUtils
import zx.azenith.ui.util.PropertyUtils
import zx.azenith.ui.util.RootUtils
import zx.azenith.ui.viewmodel.ApplistViewmodel
import zx.azenith.ui.viewmodel.AutoModeBus
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt


private object FixedMotionDurationScale : MotionDurationScale {
    override val scaleFactor: Float = 1f
}

/**
 * Root Composable orchestrating the smooth morph transition between the Edge Bar (`SwipeEdgeHandle`)
 * and the expanded Game Space Workspace (`SidepanelWorkspaceRow`).
 */
@Composable
fun SidePanelRoot(
    state: ZXSidePanelStateHolder,
    isLeft: Boolean,
    isHandleVisible: Boolean,
    isHandlePressed: Boolean,
    isExpanded: Boolean,
    isWindowFullScreen: Boolean,
    barHeightDp: Float,
    currentVerticalY: Int,
    onCollapseRequest: () -> Unit,
    onHudVisibilityChanged: (Boolean) -> Unit,
    onCrosshairVisibilityChanged: (Boolean) -> Unit
) {
    var clockTime by remember { mutableStateOf("04:05") }

    // Sync single floating HUD and crosshair window visibilities regardless of sidepanel expand/collapse state
    LaunchedEffect(isHandleVisible, state.floatingHudVisible, state.editMode) {
        onHudVisibilityChanged(isHandleVisible && state.floatingHudVisible && !state.editMode)
    }

    LaunchedEffect(isHandleVisible, state.crosshair.enabled, state.editMode) {
        onCrosshairVisibilityChanged(isHandleVisible && state.crosshair.enabled && !state.editMode)
    }

    // Clock update (telemetry is driven by ZXSidePanelService.startRealTelemetryMonitor)
    LaunchedEffect(Unit) {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (isActive) {
            val next = formatter.format(Date())
            if (next != clockTime) clockTime = next
            delay(1000L)
        }
    }

    // Smooth slide progress between 0f (hidden off-edge) and 1f (expanded sidepanel),
    // pinned to 1.0x MotionDurationScale so system animator scale never breaks or disables it.
    val openProgressAnim = remember { Animatable(if (isExpanded) 1f else 0f) }
    LaunchedEffect(isExpanded) {
        withContext(FixedMotionDurationScale) {
            openProgressAnim.animateTo(
                targetValue = if (isExpanded) 1f else 0f,
                animationSpec = if (isExpanded) {
                    spring(
                        dampingRatio = 0.78f,
                        stiffness = 400f
                    )
                } else {
                    spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 460f
                    )
                }
            )
        }
    }
    val openProgress = openProgressAnim.value

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {
        val configuration = LocalConfiguration.current
        val isCompactPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        // Sync handle offset & panel layout with the actual resized WindowManager surface height
        // rather than the logical isWindowFullScreen flag, avoiding 1-frame flicker/top-corner jumps.
        val isActuallyExpandedWindow = maxHeight > (barHeightDp + 64f).dp
        // Keep the edge handle hidden during full-screen/relayout transitions so SurfaceFlinger
        // never composites it at (0, 0) while moving the window from y=0 to currentVerticalY.
        val isHandleTransitioning = isActuallyExpandedWindow || isWindowFullScreen || isExpanded
        val handleAlphaAnim = remember { Animatable(if (!isHandleTransitioning) 1f else 0f) }
        LaunchedEffect(isHandleTransitioning) {
            if (isHandleTransitioning) {
                handleAlphaAnim.snapTo(0f)
            } else {
                delay(48L)
                withContext(FixedMotionDurationScale) {
                    handleAlphaAnim.animateTo(1f, tween(durationMillis = 120))
                }
            }
        }
        val handleAlpha = handleAlphaAnim.value

        // 1. Outside-tap dismiss scrim when expanded (full screen in editMode or portrait)
        if (isActuallyExpandedWindow && openProgress > 0.02f && (state.editMode || isCompactPortrait)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = (openProgress * 0.35f).coerceIn(0f, 0.35f)
                    }
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onCollapseRequest
                    )
            )
        }

        // 2. Swipe Edge Bar (#swipeEdgeArea) — rendered only in settled collapsed window
        if (isHandleVisible && !isHandleTransitioning && handleAlpha > 0.01f) {
            SwipeEdgeHandle(
                isLeft = isLeft,
                isPressed = isHandlePressed,
                isGestureLockActive = state.isGestureLockActive,
                barHeightDp = barHeightDp,
                barWidthDp = state.panelBarThickness.toFloat(),
                morphProgress = 0f,
                modifier = Modifier
                    .align(if (isLeft) AbsoluteAlignment.TopLeft else AbsoluteAlignment.TopRight)
                    .graphicsLayer { alpha = handleAlpha }
            )
        }

        // 3. Sidepanel Workspace Row (slides in from screen edge with subtle overshoot)
        if (isActuallyExpandedWindow && openProgress > 0.01f) {
            val horizPad = if (isCompactPortrait) 8.dp else 12.dp
            val availableWidthDp = (maxWidth - horizPad * 2).coerceAtLeast(280.dp)
            val availableHeightDp = (maxHeight - 16.dp).coerceAtLeast(240.dp)

            Box(
                modifier = Modifier
                    .then(if (state.editMode) Modifier.fillMaxSize() else Modifier)
                    .align(if (isLeft) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight)
                    // Manual safe-area padding (system display cutout safe-area inset is disabled)
                    .padding(horizontal = if (state.editMode) 0.dp else horizPad, vertical = if (state.editMode) 0.dp else 8.dp)
                    .graphicsLayer {
                        val slideOffset = (1f - openProgress) * size.width
                        translationX = if (isLeft) -slideOffset else slideOffset
                        alpha = (openProgress * 2.5f).coerceIn(0f, 1f)
                    }
            ) {
                SidepanelWorkspaceRow(
                    state = state,
                    clockTime = clockTime,
                    isLeft = isLeft,
                    availableWidthDp = availableWidthDp,
                    availableHeightDp = availableHeightDp,
                    isCompactPortrait = isCompactPortrait
                )
            }
        }

        // 4. Reset confirmation modal — hosted at the root so the scrim covers the whole
        // window; the workspace node is panel-sized and carries the morph graphicsLayer
        val resetSpec = state.resetConfirm
        if (resetSpec != null) {
            ResetConfirmDialog(
                visible = true,
                onDismiss = { state.dismissResetConfirm() },
                onConfirm = {
                    resetSpec.onConfirm()
                    state.dismissResetConfirm()
                },
                title = resetSpec.title,
                message = resetSpec.message,
                confirmText = resetSpec.confirmText
            )
        }
    }
}

/**
 * Compact, dynamically scaled Swipe Edge Bar that excludes system back gestures
 * and smoothly stretches/condenses as the sidepanel opens and closes.
 */
@Composable
private fun SwipeEdgeHandle(
    isLeft: Boolean,
    isPressed: Boolean,
    isGestureLockActive: Boolean,
    barHeightDp: Float,
    barWidthDp: Float,
    morphProgress: Float,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme

    if (isGestureLockActive) {
        val bubbleScale by animateFloatAsState(
            targetValue = if (isPressed) 0.92f else 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            ),
            label = "GestureLockBubbleScale"
        )
        Box(
            modifier = modifier
                .size(44.dp)
                .systemGestureExclusion(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .graphicsLayer {
                        scaleX = bubbleScale
                        scaleY = bubbleScale
                        alpha = (1f - morphProgress).coerceIn(0f, 1f)
                    }
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.surfaceContainerHigh.copy(alpha = 0.86f))
                    .border(
                        width = 1.2.dp,
                        color = scheme.primary.copy(alpha = if (isPressed) 1f else 0.72f),
                        shape = RoundedCornerShape(14.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = ZXSidePanelIcons.get("touch_app"),
                    contentDescription = "Sidepanel",
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        return
    }

    val barWidth by animateDpAsState(
        targetValue = if (isPressed || morphProgress > 0.05f) (barWidthDp + 2f).dp else barWidthDp.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "SwipeEdgeBarWidth"
    )
    val barColor by animateColorAsState(
        targetValue = if (isPressed || morphProgress > 0.05f) {
            scheme.primary.copy(alpha = 0.85f)
        } else {
            scheme.primaryContainer.copy(alpha = 0.35f)
        },
        animationSpec = tween(durationMillis = 180),
        label = "SwipeEdgeBarColor"
    )
    val outlineColor by animateColorAsState(
        targetValue = if (isPressed || morphProgress > 0.05f) {
            scheme.primary
        } else {
            scheme.primary.copy(alpha = 0.88f)
        },
        animationSpec = tween(durationMillis = 180),
        label = "SwipeEdgeBarOutline"
    )

    val dynamicHeight = (barHeightDp * (1f + morphProgress * 0.45f)).dp

    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier = modifier
            .width(32.dp)
            .height((barHeightDp + 32f).dp)
            .systemGestureExclusion(),
        contentAlignment = if (isLeft) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight
    ) {
        val pillShape = if (isLeft != isRtl) {
            RoundedCornerShape(topEnd = 999.dp, bottomEnd = 999.dp)
        } else {
            RoundedCornerShape(topStart = 999.dp, bottomStart = 999.dp)
        }
        Box(
            modifier = Modifier
                .graphicsLayer {
                    alpha = (1f - morphProgress).coerceIn(0f, 1f)
                    val shiftPx = morphProgress * 10.dp.toPx()
                    translationX = if (isLeft) shiftPx else -shiftPx
                }
                .width(barWidth)
                .height(dynamicHeight)
                .border(
                    width = 1.5.dp,
                    color = outlineColor,
                    shape = pillShape
                )
                .background(
                    color = barColor,
                    shape = pillShape
                )
        )
    }
}

@Composable
private fun SidepanelWorkspaceRow(
    state: ZXSidePanelStateHolder,
    clockTime: String,
    isLeft: Boolean,
    availableWidthDp: Dp,
    availableHeightDp: Dp,
    isCompactPortrait: Boolean
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val feedListState = rememberLazyListState()
    val editListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val dashboardBlocks by remember {
        derivedStateOf {
            state.buildFeedBlocks().filter { it.category == "overview" }
        }
    }

    var workspaceRootOrigin by remember { mutableStateOf(Offset.Zero) }
    var mainFeedRootBounds by remember { mutableStateOf(Rect.Zero) }
    var rightDrawerRootBounds by remember { mutableStateOf(Rect.Zero) }

    val editCardBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    val editRemoveBtnBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    val libraryCardBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    val libraryAddBtnBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    var dropPlaceholderBounds by remember { mutableStateOf(Rect.Zero) }

    LaunchedEffect(state.draggingWidgetId) {
        if (state.draggingWidgetId == null) {
            dropPlaceholderBounds = Rect.Zero
        }
    }

    val updateDragFromRootPointer: (Offset) -> Unit = { pointerInRoot ->
        val pointerInWorkspace = pointerInRoot - workspaceRootOrigin
        val overLibrary = state.editMode &&
            rightDrawerRootBounds.width > 0f &&
            rightDrawerRootBounds.contains(pointerInRoot)

        val maxIdx = if (state.draggingFromLibrary) {
            state.activeWidgets.size
        } else {
            (state.activeWidgets.size - 1).coerceAtLeast(0)
        }

        val computedIndex = when {
            overLibrary -> -1
            // Keep current drop target stable while pointer stays over the active DropPlaceholder
            // to prevent layout-shift oscillation.
            state.dropTargetIndex >= 0 &&
                !state.isHoveringLibraryDropZone &&
                dropPlaceholderBounds.width > 0f &&
                dropPlaceholderBounds.height > 0f &&
                dropPlaceholderBounds.contains(pointerInRoot) -> {
                state.dropTargetIndex.coerceIn(0, maxIdx)
            }
            else -> {
                val dragId = state.draggingWidgetId
                val orderedRemaining = if (state.draggingFromLibrary || dragId == null) {
                    state.activeWidgets.toList()
                } else {
                    state.activeWidgets.filter { it != dragId }
                }
                val candidates = orderedRemaining.mapIndexedNotNull { remIdx, wId ->
                    val rect = editCardBoundsMap[wId]
                    val inViewport = mainFeedRootBounds.height <= 0f || (rect != null && rect.overlaps(mainFeedRootBounds))
                    if (rect != null && rect.width > 0f && rect.height > 0f && inViewport) {
                        Triple(remIdx, wId, rect)
                    } else {
                        null
                    }
                }
                if (candidates.isEmpty()) {
                    0
                } else {
                    // 1) Exact 2D hit -> 2) Same vertical band, closest in X -> 3) Closest in Y (tie-break X)
                    val matching = candidates.firstOrNull { (_, _, rect) ->
                        rect.contains(pointerInRoot)
                    } ?: candidates
                        .filter { (_, _, rect) -> pointerInRoot.y >= rect.top && pointerInRoot.y <= rect.bottom }
                        .minByOrNull { (_, _, rect) -> abs(pointerInRoot.x - rect.center.x) }
                    ?: candidates.minByOrNull { (_, _, rect) ->
                        val dy = when {
                            pointerInRoot.y < rect.top -> rect.top - pointerInRoot.y
                            pointerInRoot.y > rect.bottom -> pointerInRoot.y - rect.bottom
                            else -> 0f
                        }
                        val dx = when {
                            pointerInRoot.x < rect.left -> rect.left - pointerInRoot.x
                            pointerInRoot.x > rect.right -> pointerInRoot.x - rect.right
                            else -> 0f
                        }
                        dy * 1000f + dx
                    }

                    if (matching != null) {
                        val (remIdx, _, rect) = matching
                        val after = pointerInRoot.y > rect.center.y
                        (if (after) remIdx + 1 else remIdx).coerceIn(0, maxIdx)
                    } else {
                        0
                    }
                }
            }
        }

        state.updateWidgetDrag(
            pointerInWorkspace = pointerInWorkspace,
            targetIndex = computedIndex,
            hoveringLibrary = overLibrary
        )
    }

    // Smooth 60fps auto-scroll while dragging a widget near the top or bottom edge of the main feed
    LaunchedEffect(state.draggingWidgetId) {
        while (state.draggingWidgetId != null) {
            if (!state.isHoveringLibraryDropZone && mainFeedRootBounds.height > 0f) {
                val pointerRootY = workspaceRootOrigin.y + state.dragPointerInWorkspace.y
                val edgeZonePx = (44f * density.density).coerceAtMost(mainFeedRootBounds.height * 0.25f)
                val topZone = mainFeedRootBounds.top + edgeZonePx
                val bottomZone = mainFeedRootBounds.bottom - edgeZonePx
                val maxStepPx = 7f * density.density

                val scrollDelta = when {
                    pointerRootY < topZone && editListState.canScrollBackward -> {
                        val intensity = ((topZone - pointerRootY) / edgeZonePx).coerceIn(0.15f, 1.0f)
                        -maxStepPx * intensity
                    }
                    pointerRootY > bottomZone && editListState.canScrollForward -> {
                        val intensity = ((pointerRootY - bottomZone) / edgeZonePx).coerceIn(0.15f, 1.0f)
                        maxStepPx * intensity
                    }
                    else -> 0f
                }

                if (abs(scrollDelta) > 0.5f) {
                    editListState.scrollBy(scrollDelta)
                    updateDragFromRootPointer(workspaceRootOrigin + state.dragPointerInWorkspace)
                }
            }
            delay(16L)
        }
    }

    val onSelectDestination: (String) -> Unit = { destination ->
        if (state.activeSubscreen != null) state.closeSubscreen()
        if (state.editMode) state.toggleEditMode(false)
        state.activeDestination = destination
        coroutineScope.launch { feedListState.scrollToItem(0) }
    }

    val railWidth = if (isCompactPortrait) 54.dp else 64.dp
    val rowSpacing = if (isCompactPortrait) 6.dp else 8.dp
    val targetMainWidth = if (isCompactPortrait) {
        (availableWidthDp - railWidth - rowSpacing).coerceAtMost(304.dp)
    } else {
        if (state.editMode) 304.dp else 296.dp
    }

    val targetHeight = if (isCompactPortrait) {
        (availableHeightDp * 0.66f).coerceAtMost(560.dp).coerceAtLeast(380.dp.coerceAtMost(availableHeightDp))
    } else {
        (availableHeightDp * 0.92f).coerceAtMost(780.dp)
    }

    Box(
        modifier = Modifier
            .then(if (state.editMode) Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface) else Modifier.height(targetHeight))
            .onGloballyPositioned { coords ->
                workspaceRootOrigin = coords.positionInRoot()
            }
            .pointerInput(state.editMode) {
                if (!state.editMode) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val downInRoot = workspaceRootOrigin + down.position

                    val hitActiveId = if (state.activeSubscreen == null && mainFeedRootBounds.contains(downInRoot)) {
                        state.activeWidgets.firstOrNull { wId ->
                            val cardRect = editCardBoundsMap[wId]
                            val removeRect = editRemoveBtnBoundsMap[wId]
                            cardRect != null &&
                                cardRect.width > 0f &&
                                cardRect.contains(downInRoot) &&
                                (removeRect == null || !removeRect.inflate(4f).contains(downInRoot))
                        }
                    } else {
                        null
                    }

                    val hitLibraryId = if (hitActiveId == null && rightDrawerRootBounds.contains(downInRoot)) {
                        state.libraryWidgets.firstOrNull { wId ->
                            val cardRect = libraryCardBoundsMap[wId]
                            val addRect = libraryAddBtnBoundsMap[wId]
                            cardRect != null &&
                                cardRect.width > 0f &&
                                cardRect.contains(downInRoot) &&
                                (addRect == null || !addRect.inflate(4f).contains(downInRoot))
                        }
                    } else {
                        null
                    }

                    if (hitActiveId == null && hitLibraryId == null) {
                        return@awaitEachGesture
                    }

                    val pointerId = down.id
                    val slopPx = viewConfiguration.touchSlop
                    val holdDurationMs = 350L
                    val startTime = System.currentTimeMillis()
                    var cancelled = false

                    // Hold phase: require finger to stay still on the widget for 1.0 second before picking up
                    while (!cancelled && (System.currentTimeMillis() - startTime) < holdDurationMs) {
                        val remaining = holdDurationMs - (System.currentTimeMillis() - startTime)
                        if (remaining <= 0) break

                        val event = withTimeoutOrNull(remaining) {
                            awaitPointerEvent(PointerEventPass.Initial)
                        } ?: break

                        val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) {
                            cancelled = true
                            break
                        }

                        val currentInRoot = workspaceRootOrigin + change.position
                        val dist = (currentInRoot - downInRoot).getDistance()
                        if (dist >= slopPx) {
                            // User moved finger before 1s -> scrolling gesture, cancel hold so LazyColumn can scroll smoothly
                            cancelled = true
                            break
                        }
                    }

                    if (cancelled) {
                        return@awaitEachGesture
                    }

                    // 1 second elapsed holding the widget: trigger haptic and pick it up!
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                    if (hitActiveId != null) {
                        val cardRect = editCardBoundsMap[hitActiveId] ?: Rect(downInRoot, 0f)
                        val srcIdx = state.activeWidgets.indexOf(hitActiveId).coerceAtLeast(0)
                        val grabOffset = (downInRoot - cardRect.topLeft).let {
                            Offset(it.x.coerceIn(10f, (cardRect.width - 10f).coerceAtLeast(10f)), it.y.coerceIn(10f, (cardRect.height - 10f).coerceAtLeast(10f)))
                        }
                        state.startWidgetDrag(
                            widgetId = hitActiveId,
                            fromLibrary = false,
                            sourceIndex = srcIdx,
                            initialPointerInWorkspace = downInRoot - workspaceRootOrigin,
                            grabOffset = grabOffset
                        )
                    } else if (hitLibraryId != null) {
                        val cardRect = libraryCardBoundsMap[hitLibraryId] ?: Rect(downInRoot, 0f)
                        val grabOffset = (downInRoot - cardRect.topLeft).let {
                            Offset(it.x.coerceIn(20f, 220f), it.y.coerceIn(12f, 44f))
                        }
                        state.startWidgetDrag(
                            widgetId = hitLibraryId,
                            fromLibrary = true,
                            sourceIndex = -1,
                            initialPointerInWorkspace = downInRoot - workspaceRootOrigin,
                            grabOffset = grabOffset
                        )
                    }
                    updateDragFromRootPointer(downInRoot)

                    // Drag phase: consume all events and update position until released
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) {
                            change?.consume()
                            state.commitWidgetDrag()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            break
                        }
                        change.consume()
                        val currentInRoot = workspaceRootOrigin + change.position
                        updateDragFromRootPointer(currentInRoot)
                    }
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        val reportActiveCardBounds: (String, Rect, Rect) -> Unit = { wId, cardRect, removeBtnRect ->
            editCardBoundsMap[wId] = cardRect
            editRemoveBtnBoundsMap[wId] = removeBtnRect
        }
        val clearActiveCardBounds: (String) -> Unit = { wId ->
            editCardBoundsMap.remove(wId)
            editRemoveBtnBoundsMap.remove(wId)
        }
        val reportLibraryCardBounds: (String, Rect, Rect) -> Unit = { wId, cardRect, addBtnRect ->
            libraryCardBoundsMap[wId] = cardRect
            libraryAddBtnBoundsMap[wId] = addBtnRect
        }
        val clearLibraryCardBounds: (String) -> Unit = { wId ->
            libraryCardBoundsMap.remove(wId)
            libraryAddBtnBoundsMap.remove(wId)
        }

        AnimatedContent(
            targetState = state.editMode,
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220))) togetherWith
                    (fadeOut(tween(160)) + scaleOut(targetScale = 0.96f, animationSpec = tween(160)))
            },
            label = "EditModeWorkspaceTransition"
        ) { inEditMode ->
            if (inEditMode) {
                val padH = if (isCompactPortrait) 12.dp else 16.dp
                val padV = if (isCompactPortrait) 10.dp else 12.dp
                val safeLeft = with(density) { state.safeInsetLeftPx.toDp() }
                val safeTop = with(density) { state.safeInsetTopPx.toDp() }
                val safeRight = with(density) { state.safeInsetRightPx.toDp() }
                val safeBottom = with(density) { state.safeInsetBottomPx.toDp() }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(0.dp),
                    color = scheme.surfaceContainerLowest.copy(alpha = 0.98f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                PaddingValues.Absolute(
                                    left = safeLeft + padH,
                                    top = safeTop + padV,
                                    right = safeRight + padH,
                                    bottom = safeBottom + padV
                                )
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    text = stringResource(R.string.sidepanel_configure_widgets),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.sidepanel_configure_widgets_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = scheme.primary,
                                contentColor = scheme.onPrimary,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { state.toggleEditMode(false) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("check"),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.quick_settings_done),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                        }
                        if (isCompactPortrait) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                EditModeActivePanel(
                                    state = state,
                                    editListState = editListState,
                                    onFeedBoundsChanged = { mainFeedRootBounds = it },
                                    onReportActiveCardBounds = reportActiveCardBounds,
                                    onClearActiveCardBounds = clearActiveCardBounds,
                                    onPlaceholderBoundsChanged = { dropPlaceholderBounds = it },
                                    modifier = Modifier
                                        .weight(1.35f)
                                        .fillMaxWidth()
                                )
                                RightWidgetDrawer(
                                    state = state,
                                    drawerWidth = availableWidthDp - 24.dp,
                                    onDrawerBoundsChanged = { rightDrawerRootBounds = it },
                                    onReportLibraryCardBounds = reportLibraryCardBounds,
                                    onClearLibraryCardBounds = clearLibraryCardBounds,
                                    modifier = Modifier
                                        .weight(0.65f)
                                        .fillMaxWidth()
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                EditModeActivePanel(
                                    state = state,
                                    editListState = editListState,
                                    onFeedBoundsChanged = { mainFeedRootBounds = it },
                                    onReportActiveCardBounds = reportActiveCardBounds,
                                    onClearActiveCardBounds = clearActiveCardBounds,
                                    onPlaceholderBoundsChanged = { dropPlaceholderBounds = it },
                                    modifier = Modifier
                                        .weight(1.15f)
                                        .fillMaxHeight()
                                )
                                RightWidgetDrawer(
                                    state = state,
                                    drawerWidth = availableWidthDp * 0.45f,
                                    onDrawerBoundsChanged = { rightDrawerRootBounds = it },
                                    onReportLibraryCardBounds = reportLibraryCardBounds,
                                    onClearLibraryCardBounds = clearLibraryCardBounds,
                                    modifier = Modifier
                                        .weight(0.95f)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            } else {
                val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                val railFirstInRow = isLeft != isRtl
                Row(
                    modifier = Modifier.fillMaxHeight(),
                    horizontalArrangement = Arrangement.spacedBy(rowSpacing),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (railFirstInRow) {
                        DetachedLeftRail(
                            state = state,
                            railWidth = railWidth,
                            onDestinationSelected = onSelectDestination
                        )

                        MainSidepanelContent(
                            state = state,
                            clockTime = clockTime,
                            panelWidth = targetMainWidth,
                            dashboardBlocks = dashboardBlocks,
                            feedListState = feedListState,
                            onFeedBoundsChanged = { mainFeedRootBounds = it },
                            onReportActiveCardBounds = reportActiveCardBounds,
                            modifier = Modifier.fillMaxHeight()
                        )
                    } else {
                        MainSidepanelContent(
                            state = state,
                            clockTime = clockTime,
                            panelWidth = targetMainWidth,
                            dashboardBlocks = dashboardBlocks,
                            feedListState = feedListState,
                            onFeedBoundsChanged = { mainFeedRootBounds = it },
                            onReportActiveCardBounds = reportActiveCardBounds,
                            modifier = Modifier.fillMaxHeight()
                        )

                        DetachedLeftRail(
                            state = state,
                            railWidth = railWidth,
                            onDestinationSelected = onSelectDestination
                        )
                    }
                }
            }
        }

        // Floating Picked-Up Widget Mockup Overlay during Drag-and-Drop
        val activeDragId = state.draggingWidgetId
        if (activeDragId != null) {
            DraggedWidgetMockupOverlay(
                widgetId = activeDragId,
                state = state,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        IntOffset(
                            (state.dragPointerInWorkspace.x - state.dragGrabOffset.x).roundToInt(),
                            (state.dragPointerInWorkspace.y - state.dragGrabOffset.y).roundToInt()
                        )
                    }
            )
        }

        // Falling / Dropping Widget Animation Overlay
        val droppingId = state.droppingWidgetId
        if (droppingId != null) {
            DroppingWidgetAnimationOverlay(
                widgetId = droppingId,
                state = state,
                initialOffset = state.droppingWidgetOffset,
                onFinished = {
                    state.droppingWidgetId = null
                },
                modifier = Modifier.align(Alignment.TopStart)
            )
        }
    }
}

@Composable
private fun DetachedLeftRail(
    state: ZXSidePanelStateHolder,
    railWidth: Dp,
    onDestinationSelected: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val navItems = listOf(
        Triple("dashboard", stringResource(R.string.nav_home), "space_dashboard"),
        Triple("quickSettings", stringResource(R.string.sidepanel_nav_quick), "grid_view"),
        Triple("settings", stringResource(R.string.nav_settings), "tune")
    )

    val railShape = if (state.panelStyle == 0) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.small
    val railScrollState = rememberScrollState()

    Surface(
        shape = railShape,
        color = Color.Transparent,
        shadowElevation = 24.dp,
        modifier = Modifier
            .width(railWidth)
            .fillMaxHeight()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(scheme.surfaceContainerLow.copy(alpha = (state.panelOpacity / 100f).coerceIn(0.1f, 1f)))
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(railScrollState)
                    .padding(top = 8.dp, bottom = 14.dp, start = 4.dp, end = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top: Section Scroll Shortcuts
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    navItems.forEach { (destination, label, iconName) ->
                        val isActive = state.activeDestination == destination
                        val navTransition = updateTransition(targetState = isActive, label = "NavRailItem")
                        val pillScale by navTransition.animateFloat(
                            transitionSpec = { spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium) },
                            label = "NavRailPillScale"
                        ) { active -> if (active) 1.08f else 1f }
                        val pillColor by navTransition.animateColor(
                            transitionSpec = { tween(durationMillis = 220) },
                            label = "NavRailPillColor"
                        ) { active -> if (active) scheme.secondaryContainer else scheme.surfaceContainerLow.copy(alpha = 0f) }
                        val iconColor by navTransition.animateColor(
                            transitionSpec = { tween(durationMillis = 220) },
                            label = "NavRailIconColor"
                        ) { active -> if (active) scheme.onSecondaryContainer else scheme.onSurfaceVariant }
                        val labelColor by navTransition.animateColor(
                            transitionSpec = { tween(durationMillis = 220) },
                            label = "NavRailLabelColor"
                        ) { active -> if (active) scheme.onSurface else scheme.onSurfaceVariant }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onDestinationSelected(destination) }
                                )
                                .padding(vertical = 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(40.dp)
                                    .height(24.dp)
                                    .graphicsLayer {
                                        scaleX = pillScale
                                        scaleY = pillScale
                                    }
                                    .clip(CircleShape)
                                    .background(pillColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get(iconName),
                                    contentDescription = label,
                                    tint = iconColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = labelColor,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Tonal Divider
                Box(
                    modifier = Modifier
                        .padding(vertical = 10.dp)
                        .width(32.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(scheme.surfaceContainerHighest)
                )

                // Below Divider: Real Installed Quick Launch Apps
                Text(
                    text = stringResource(R.string.nav_applist),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 6.dp)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.quickApps.forEach { pkgName ->
                        val app = state.installedApps.find { it.packageName == pkgName } ?: return@forEach
                        val shape = RoundedCornerShape(16.dp)

                        Box(
                            modifier = Modifier.size(46.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = shape,
                                color = scheme.surfaceContainerHigh,
                                contentColor = scheme.onSurface,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(shape)
                                    .clickable {
                                        if (state.editMode) {
                                            state.toggleQuickApp(app.packageName)
                                        } else {
                                            state.launchQuickApp(app.packageName)
                                        }
                                    }
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (app.iconBitmap != null) {
                                        Image(
                                            bitmap = app.iconBitmap,
                                            contentDescription = app.name,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    } else {
                                        Icon(
                                            imageVector = ZXSidePanelIcons.get("grid_view"),
                                            contentDescription = app.name,
                                            tint = scheme.onSurface,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            // Top-Right '-' remove badge when sidepanel is in edit mode
                            if (state.editMode) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-3).dp)
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(scheme.error)
                                        .clickable { state.toggleQuickApp(app.packageName) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = ZXSidePanelIcons.get("remove"),
                                        contentDescription = stringResource(R.string.sidepanel_remove_shortcut),
                                        tint = scheme.onError,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Add App (+) Button
                    val addShape = RoundedCornerShape(16.dp)
                    Surface(
                        shape = addShape,
                        color = if (state.editMode) scheme.primaryContainer else scheme.surfaceContainerHigh,
                        contentColor = if (state.editMode) scheme.onPrimaryContainer else scheme.onSurface,
                        modifier = Modifier
                            .size(46.dp)
                            .graphicsLayer { alpha = if (state.editMode) 1f else 0.85f }
                            .clip(addShape)
                            .clickable { state.openSubscreen("appsManager") }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("add"),
                                contentDescription = if (state.editMode) stringResource(R.string.sidepanel_edit_shortcuts) else stringResource(R.string.sidepanel_more_floating_apps),
                                tint = if (state.editMode) scheme.onPrimaryContainer else scheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private sealed interface EditFeedRenderEntry {
    val key: String

    data class ActiveCard(
        val widgetId: String,
        val originalIndex: Int
    ) : EditFeedRenderEntry {
        override val key: String = "edit_card_$widgetId"
    }

    data class DropPlaceholder(
        val widgetId: String
    ) : EditFeedRenderEntry {
        override val key: String = "edit_drop_placeholder_$widgetId"
    }
}

@Composable
private fun MergedSidePanelWidgetContent(
    groupIds: List<String>,
    mergeGroup: String,
    state: ZXSidePanelStateHolder,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    M3WidgetCard(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            groupIds.forEachIndexed { index, wId ->
                if (index > 0) {
                    HorizontalDivider(
                        color = scheme.outlineVariant.copy(alpha = 0.25f),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
                SidePanelWidgetContent(
                    widgetId = wId,
                    state = state,
                    isMerged = true
                )
            }
        }
    }
}

@Composable
private fun EditModeActivePanel(
    state: ZXSidePanelStateHolder,
    editListState: androidx.compose.foundation.lazy.LazyListState,
    onFeedBoundsChanged: (Rect) -> Unit,
    onReportActiveCardBounds: (widgetId: String, cardBoundsInRoot: Rect, removeBtnBoundsInRoot: Rect) -> Unit,
    onClearActiveCardBounds: (widgetId: String) -> Unit,
    onPlaceholderBoundsChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val editEntries by remember {
        derivedStateOf {
            val dragId = state.draggingWidgetId
            if (dragId == null) {
                state.activeWidgets.mapIndexed { idx, wId ->
                    EditFeedRenderEntry.ActiveCard(wId, idx)
                }
            } else if (state.draggingFromLibrary) {
                val base = state.activeWidgets.mapIndexed { idx, wId ->
                    EditFeedRenderEntry.ActiveCard(wId, idx)
                }.toMutableList<EditFeedRenderEntry>()
                if (!state.isHoveringLibraryDropZone) {
                    val targetIdx = state.dropTargetIndex.coerceIn(0, base.size)
                    base.add(targetIdx, EditFeedRenderEntry.DropPlaceholder(dragId))
                }
                base
            } else {
                val remaining = mutableListOf<EditFeedRenderEntry.ActiveCard>()
                state.activeWidgets.forEachIndexed { idx, wId ->
                    if (wId != dragId) {
                        remaining.add(EditFeedRenderEntry.ActiveCard(wId, idx))
                    }
                }
                val result = remaining.toMutableList<EditFeedRenderEntry>()
                if (!state.isHoveringLibraryDropZone) {
                    val targetIdx = state.dropTargetIndex.coerceIn(0, result.size)
                    result.add(targetIdx, EditFeedRenderEntry.DropPlaceholder(dragId))
                }
                result
            }
        }
    }

    val panelShape = if (state.panelStyle == 0) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.small
    val panelBg = scheme.surfaceContainerLow.copy(alpha = (state.panelOpacity / 100f).coerceIn(0.1f, 1f))

    Surface(
        shape = panelShape,
        color = Color.Transparent,
        shadowElevation = 12.dp,
        modifier = modifier.onGloballyPositioned { coords ->
            onFeedBoundsChanged(coords.boundsInRoot())
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(panelBg)
        ) {
            if (editEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SidePanelPolygonBadge(
                            shape = SidePanelExpressiveShapes.SoftBurst,
                            containerColor = scheme.secondaryContainer,
                            size = 44.dp
                        ) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("widgets"),
                                contentDescription = null,
                                tint = scheme.onSecondaryContainer,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.sidepanel_drop_here),
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(R.string.sidepanel_drag_or_tap_add),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = editListState,
                    userScrollEnabled = state.draggingWidgetId == null,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = editEntries,
                        key = { it.key }
                    ) { entry ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    placementSpec = spring(
                                        dampingRatio = 0.78f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                        ) {
                            when (entry) {
                                is EditFeedRenderEntry.DropPlaceholder -> {
                                    Box(
                                        modifier = Modifier.onGloballyPositioned { coords ->
                                            onPlaceholderBoundsChanged(coords.boundsInRoot())
                                        }
                                    ) {
                                        WidgetDropLandingPlaceholder(
                                            widgetId = entry.widgetId,
                                            state = state
                                        )
                                    }
                                }
                                is EditFeedRenderEntry.ActiveCard -> {
                                    DisposableEffect(entry.widgetId) {
                                        onDispose {
                                            onClearActiveCardBounds(entry.widgetId)
                                        }
                                    }
                                    EditModeWidgetCard(
                                        widgetId = entry.widgetId,
                                        index = entry.originalIndex,
                                        state = state,
                                        onReportBounds = { cardBounds, removeBtnBounds ->
                                            onReportActiveCardBounds(
                                                entry.widgetId,
                                                cardBounds,
                                                removeBtnBounds
                                            )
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

@Composable
private fun MainSidepanelContent(
    state: ZXSidePanelStateHolder,
    clockTime: String,
    panelWidth: Dp,
    dashboardBlocks: List<SidePanelFeedBlock>,
    feedListState: androidx.compose.foundation.lazy.LazyListState,
    onFeedBoundsChanged: (Rect) -> Unit,
    onReportActiveCardBounds: (widgetId: String, cardBoundsInRoot: Rect, removeBtnBoundsInRoot: Rect) -> Unit,
    onClearActiveCardBounds: (widgetId: String) -> Unit = {},
    onPlaceholderBoundsChanged: (Rect) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme

    val mainPanelWidth by animateDpAsState(
        targetValue = panelWidth,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "MainSidepanelWidth"
    )

    val panelShape = if (state.panelStyle == 0) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.small

    Surface(
        shape = panelShape,
        color = Color.Transparent,
        shadowElevation = 24.dp,
        modifier = modifier.then(if (state.editMode) Modifier else Modifier.width(mainPanelWidth))
    ) {
        val panelBg = scheme.surfaceContainerLow.copy(alpha = (state.panelOpacity / 100f).coerceIn(0.1f, 1f))
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(panelBg)
            )

            // Keep HorizontalPager mounted behind subscreens so scroll positions,
            // pagerState, and Home's video banner stay warm across subscreen trips.
            val destinationOrder = remember { listOf("dashboard", "quickSettings", "settings") }
            val quickSettingsListState = rememberLazyListState()
            val pagerState = rememberPagerState(
                initialPage = destinationOrder.indexOf(state.activeDestination).coerceAtLeast(0)
            ) { destinationOrder.size }
            var pagerLockedBySlider by remember { mutableStateOf(false) }
            var programmaticTargetPage by remember { mutableStateOf<Int?>(null) }
            val pagerJumpAlpha = remember { Animatable(1f) }
            val subscreenOpen = state.activeSubscreen != null
            val pagerParallax by animateFloatAsState(
                targetValue = if (subscreenOpen) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
                label = "SidePanelPagerParallax"
            )

            LaunchedEffect(state.activeDestination) {
                val targetPage = destinationOrder.indexOf(state.activeDestination).coerceAtLeast(0)
                if (pagerState.currentPage != targetPage) {
                    programmaticTargetPage = targetPage
                    try {
                        if (abs(targetPage - pagerState.currentPage) > 1) {
                            pagerJumpAlpha.animateTo(0.35f, tween(65))
                            pagerState.scrollToPage(targetPage)
                            pagerJumpAlpha.animateTo(1f, tween(140))
                        } else {
                            pagerJumpAlpha.snapTo(1f)
                            pagerState.animateScrollToPage(targetPage)
                        }
                    } finally {
                        if (programmaticTargetPage == targetPage) {
                            programmaticTargetPage = null
                        }
                        if (pagerJumpAlpha.value < 1f) {
                            pagerJumpAlpha.snapTo(1f)
                        }
                    }
                }
            }

            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage to pagerState.isScrollInProgress }
                    .collect { (settled, scrolling) ->
                        if (!scrolling && programmaticTargetPage == null) {
                            val targetDest = destinationOrder.getOrElse(settled) { "dashboard" }
                            if (state.activeDestination != targetDest) {
                                state.activeDestination = targetDest
                            }
                        }
                    }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        onFeedBoundsChanged(coords.boundsInRoot())
                    }
            ) {
                CompositionLocalProvider(
                    LocalSidePanelPagerLock provides { locked -> pagerLockedBySlider = locked }
                ) {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = !pagerLockedBySlider && !subscreenOpen && !state.editMode,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = -pagerParallax * (size.width * 0.06f)
                                alpha = if (state.editMode) 0f else (1f - pagerParallax * 0.55f) * pagerJumpAlpha.value
                            },
                        beyondViewportPageCount = 2
                    ) { page ->
                        when (page) {
                            0 -> {
                                SidePanelNormalFeedList(
                                    blocks = dashboardBlocks,
                                    state = state,
                                    listState = feedListState,
                                    emptyTitle = "No widgets on home screen",
                                    emptySubtitle = "Drag or add widgets from the widget library"
                                )
                            }
                            1 -> {
                                SidePanelQuickSettingsGrid(
                                    state = state,
                                    listState = quickSettingsListState
                                )
                            }
                            2 -> {
                                PanelCustomizationContent(
                                    state = state,
                                    blurSupported = state.blurSupported,
                                    onConfigureWidgets = { state.toggleEditMode(true) }
                                )
                            }
                        }
                    }
                }

                // Subscreen overlay with symmetric M3 Shared Axis X slide + fade
                AnimatedContent(
                    targetState = state.activeSubscreen,
                    transitionSpec = {
                        when {
                            targetState != null && initialState == null -> {
                                (slideInHorizontally(
                                    initialOffsetX = { (it * 0.18f).roundToInt() },
                                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f)
                                ) + fadeIn(tween(180))) togetherWith ExitTransition.None
                            }
                            targetState == null && initialState != null -> {
                                EnterTransition.None togetherWith (slideOutHorizontally(
                                    targetOffsetX = { (it * 0.18f).roundToInt() },
                                    animationSpec = spring(dampingRatio = 0.92f, stiffness = 460f)
                                ) + fadeOut(tween(140)))
                            }
                            else -> {
                                val isBack = targetState == "touchRecord" && initialState == "touchMacroEdit"
                                (slideInHorizontally(
                                    initialOffsetX = { if (isBack) -(it * 0.18f).roundToInt() else (it * 0.18f).roundToInt() },
                                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f)
                                ) + fadeIn(tween(180))) togetherWith (slideOutHorizontally(
                                    targetOffsetX = { if (isBack) (it * 0.18f).roundToInt() else -(it * 0.18f).roundToInt() },
                                    animationSpec = spring(dampingRatio = 0.92f, stiffness = 460f)
                                ) + fadeOut(tween(140)))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "MainFeedSubscreenTransition"
                ) { currentSubscreen ->
                    if (currentSubscreen != null) {
                        val subscreenTitle = when (currentSubscreen) {
                            "quickTools" -> stringResource(R.string.sidepanel_quick_tools_section)
                            "antiInterference" -> stringResource(R.string.sidepanel_tool_dnd)
                            "networkPing" -> stringResource(R.string.quick_settings_network)
                            "thermalBattery" -> stringResource(R.string.sidepanel_widget_thermal_title)
                            "liveMonitor" -> stringResource(R.string.livemonitor_title)
                            "screenRecord" -> stringResource(R.string.sidepanel_screen_record_title)
                            "crosshair" -> stringResource(R.string.crosshair_title)
                            "display" -> stringResource(R.string.color_scheme)
                            "touchRecord" -> stringResource(R.string.touchmacro_title)
                            "touchMacroEdit" -> state.touchRecords.firstOrNull { it.id == state.editingTouchRecordId }?.name ?: stringResource(R.string.touchmacro_title)
                            "panelCustomization" -> stringResource(R.string.appearance)
                            "appsManager" -> if (state.appsPickMode) stringResource(R.string.sidepanel_edit_apps) else stringResource(R.string.sidepanel_apps_more)
                            else -> stringResource(R.string.nav_settings)
                        }
                        val scrollState = rememberScrollState()
                        val subscreenHazeState = rememberHazeState()
                        val useBlur = state.blurSupported && state.panelBlur > 0
                        val topOverlap by remember(scrollState) {
                            derivedStateOf { (scrollState.value / 72f).coerceIn(0f, 1f) }
                        }
                        val showBottomFade by remember(scrollState) {
                            derivedStateOf { scrollState.maxValue > 0 && scrollState.value < scrollState.maxValue }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(panelBg)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {}
                        ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (useBlur) Modifier.hazeSource(subscreenHazeState) else Modifier)
                                .verticalScroll(scrollState)
                                .padding(start = 10.dp, end = 10.dp, top = 60.dp, bottom = 14.dp)
                        ) {
                            when (currentSubscreen) {
                                "quickTools", "antiInterference", "networkPing", "thermalBattery" -> {
                                    SidePanelWidgetContent(widgetId = currentSubscreen, state = state)
                                }
                                "liveMonitor" -> LiveMonitorSubscreen(state = state)
                                "screenRecord" -> ScreenRecordSubscreen(state = state)
                                "crosshair" -> CrosshairSubscreen(state = state)
                                "display" -> DisplaySubscreen(state = state)
                                "touchRecord" -> TouchRecordSubscreen(state = state)
                                "touchMacroEdit" -> TouchMacroEditSubscreen(state = state)
                                "appsManager" -> AppsManagerSubscreen(state = state)
                                "panelCustomization" -> {
                                    PanelCustomizationCards(
                                        state = state,
                                        blurSupported = state.blurSupported,
                                        onConfigureWidgets = { state.toggleEditMode(true) }
                                    )
                                }
                            }
                        }

                        // Full-width Manager-style Top Bar with progressive blur / gradient fade
                        CompositionLocalProvider(
                            LocalAppHazeState provides subscreenHazeState,
                            LocalAppBlurEnabled provides useBlur
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .appBarFade(panelBg, topOverlap)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {}
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = scheme.surfaceContainerHigh,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    if (currentSubscreen == "touchMacroEdit") {
                                                        state.editingTouchRecordId = null
                                                        state.openSubscreen("touchRecord")
                                                    } else {
                                                        state.closeSubscreen()
                                                    }
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = ZXSidePanelIcons.get("arrow_back"),
                                                    contentDescription = stringResource(R.string.sidepanel_back_to_gamespace),
                                                    tint = scheme.onSurface,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        Text(
                                            text = subscreenTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = scheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (currentSubscreen == "appsManager") {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (state.appsPickMode) scheme.primary else scheme.surfaceContainerHigh,
                                            modifier = Modifier
                                                .padding(end = 6.dp)
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .clickable { state.appsPickMode = !state.appsPickMode }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = ZXSidePanelIcons.get(if (state.appsPickMode) "check" else "edit"),
                                                    contentDescription = stringResource(R.string.sidepanel_edit_apps),
                                                    tint = if (state.appsPickMode) scheme.onPrimary else scheme.onSurface,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }

                                    Surface(
                                        shape = CircleShape,
                                        color = scheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                state.requestResetConfirm { state.resetCurrentSubscreen() }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = ZXSidePanelIcons.get("restart_alt"),
                                                contentDescription = stringResource(R.string.gamespace_reset_to_default),
                                                tint = scheme.onSurface,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.common_reset),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = scheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Full-width Bottom Edge Fade matching Home
                        SidePanelScrollEdgeFades(
                            fadeColor = panelBg,
                            showTop = false,
                            showBottom = showBottomFade
                        )
                    }
                }
            }
        }
    }
}
}

@Composable
private fun SidePanelNormalFeedList(
    blocks: List<SidePanelFeedBlock>,
    state: ZXSidePanelStateHolder,
    listState: androidx.compose.foundation.lazy.LazyListState,
    emptyTitle: String,
    emptySubtitle: String
) {
    val scheme = MaterialTheme.colorScheme
    if (blocks.isEmpty() && state.draggingWidgetId == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            M3WidgetCard(
                contentPadding = PaddingValues(28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SidePanelPolygonBadge(
                        shape = SidePanelExpressiveShapes.SoftBurst,
                        containerColor = scheme.secondaryContainer,
                        size = 44.dp
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("widgets"),
                            contentDescription = null,
                            tint = scheme.onSecondaryContainer,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Text(
                        text = emptyTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = emptySubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    } else {
        val fadeColor = scheme.surfaceContainerLow.copy(alpha = (state.panelOpacity / 100f).coerceIn(0.1f, 1f))
        val showTopFade by remember(listState) { derivedStateOf { listState.canScrollBackward } }
        val showBottomFade by remember(listState) { derivedStateOf { listState.canScrollForward } }
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                contentPadding = PaddingValues(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = blocks,
                    key = { block ->
                        when (block) {
                            is SidePanelFeedBlock.Single -> block.widgetId
                            is SidePanelFeedBlock.Merged -> block.groupIds.joinToString("_")
                        }
                    }
                ) { block ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                placementSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                    ) {
                        when (block) {
                            is SidePanelFeedBlock.Single -> {
                                SidePanelWidgetContent(
                                    widgetId = block.widgetId,
                                    state = state,
                                    isMerged = false
                                )
                            }
                            is SidePanelFeedBlock.Merged -> {
                                MergedSidePanelWidgetContent(
                                    groupIds = block.groupIds,
                                    mergeGroup = block.mergeGroup,
                                    state = state
                                )
                            }
                        }
                    }
                }
            }
            SidePanelScrollEdgeFades(
                fadeColor = fadeColor,
                showTop = showTopFade,
                showBottom = showBottomFade
            )
        }
    }
}

@Composable
private fun BoxScope.SidePanelScrollEdgeFades(
    fadeColor: Color,
    showTop: Boolean,
    showBottom: Boolean
) {
    val topAlpha by animateFloatAsState(
        targetValue = if (showTop) 1f else 0f,
        animationSpec = tween(180),
        label = "SidePanelTopFade"
    )
    val bottomAlpha by animateFloatAsState(
        targetValue = if (showBottom) 1f else 0f,
        animationSpec = tween(180),
        label = "SidePanelBottomFade"
    )
    if (topAlpha > 0.01f) {
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(22.dp)
                .graphicsLayer { alpha = topAlpha }
                .background(
                    Brush.verticalGradient(
                        0f to fadeColor,
                        0.6f to fadeColor.copy(alpha = fadeColor.alpha * 0.55f),
                        1f to Color.Transparent
                    )
                )
        )
    }
    if (bottomAlpha > 0.01f) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(24.dp)
                .graphicsLayer { alpha = bottomAlpha }
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.45f to fadeColor.copy(alpha = fadeColor.alpha * 0.55f),
                        1f to fadeColor
                    )
                )
        )
    }
}

private data class QuickSettingTileSpec(
    val key: String,
    val label: String,
    val icon: String,
    val active: Boolean,
    val opensSettings: Boolean = false,
    val onClick: () -> Unit
)

@Composable
private fun SidePanelQuickSettingsGrid(
    state: ZXSidePanelStateHolder,
    listState: androidx.compose.foundation.lazy.LazyListState
) {
    val scheme = MaterialTheme.colorScheme
    val overlayTiles = listOf(
        QuickSettingTileSpec(
            key = "addon_liveMonitor",
            label = stringResource(R.string.sidepanel_tile_monitor),
            icon = "monitoring",
            active = state.liveMonitor.enabled,
            opensSettings = true,
            onClick = { state.openSubscreen("liveMonitor") }
        ),
        QuickSettingTileSpec(
            key = "addon_crosshair",
            label = stringResource(R.string.crosshair_title),
            icon = "my_location",
            active = state.crosshair.enabled,
            opensSettings = true,
            onClick = { state.openSubscreen("crosshair") }
        ),
        QuickSettingTileSpec(
            key = "addon_displayTouch",
            label = stringResource(R.string.str_color_specification),
            icon = "display_settings",
            active = state.isDisplayFilterModified,
            opensSettings = true,
            onClick = { state.openSubscreen("display") }
        ),
        QuickSettingTileSpec(
            key = "addon_touchRecord",
            label = stringResource(R.string.touchmacro_title),
            icon = "touch_app",
            active = state.touchRecPhase != TouchRecPhase.IDLE ||
                state.playingTouchRecordId != null ||
                state.touchRecords.any { it.overlayVisible },
            opensSettings = true,
            onClick = { state.openSubscreen("touchRecord") }
        )
    )

    val toolTiles = state.visibleQuickTools.map { tool ->
        val shortLabel = when (tool.id) {
            "screenshot" -> stringResource(R.string.sidepanel_tool_screenshot)
            "record" -> stringResource(R.string.common_record)
            "bypass_charging" -> stringResource(R.string.sidepanel_tile_standby)
            "cleanup" -> stringResource(R.string.sidepanel_tile_cleanup)
            else -> tool.name
        }
        QuickSettingTileSpec(
            key = "qt_${tool.id}",
            label = shortLabel,
            icon = tool.icon,
            active = if (tool.id == "record") state.isScreenRecording else tool.active,
            opensSettings = tool.id == "record",
            onClick = {
                if (tool.id == "record") {
                    state.openSubscreen("screenRecord")
                } else {
                    state.triggerQuickTool(tool.id)
                }
            }
        )
    }

    val antiTiles = state.visibleAntiInterference.map { item ->
        val shortLabel = when (item.id) {
            "dnd" -> stringResource(R.string.sidepanel_tool_dnd)
            "gesture_lock" -> "Lock Gesture"
            "calls" -> stringResource(R.string.sidepanel_tile_no_calls)
            "autobright" -> stringResource(R.string.sidepanel_tile_lock_bright)
            else -> item.name
        }
        QuickSettingTileSpec(
            key = "ai_${item.id}",
            label = shortLabel,
            icon = item.icon,
            active = item.active,
            onClick = { state.toggleAntiInterference(item.id) }
        )
    }

    val sections = listOf(
        Triple("overlays", stringResource(R.string.sidepanel_overlays_section), overlayTiles),
        Triple("quickTools", stringResource(R.string.sidepanel_quick_tools_section), toolTiles),
        Triple("antiInterference", stringResource(R.string.sidepanel_anti_interference), antiTiles)
    ).filter { it.third.isNotEmpty() }

    val fadeColor = scheme.surfaceContainerLow.copy(alpha = (state.panelOpacity / 100f).coerceIn(0.1f, 1f))
    val showTopFade by remember(listState) { derivedStateOf { listState.canScrollBackward } }
    val showBottomFade by remember(listState) { derivedStateOf { listState.canScrollForward } }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            contentPadding = PaddingValues(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            sections.forEach { (sectionKey, sectionTitle, sectionTiles) ->
                item(key = "section_$sectionKey") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = sectionTitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                        )
                        sectionTiles.chunked(3).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.forEach { tile ->
                                    CompactQuickSettingTile(
                                        tile = tile,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(3 - row.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
        SidePanelScrollEdgeFades(
            fadeColor = fadeColor,
            showTop = showTopFade,
            showBottom = showBottomFade
        )
    }
}

@Composable
private fun CompactQuickSettingTile(
    tile: QuickSettingTileSpec,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "QuickTilePressScale"
    )
    val tileTransition = updateTransition(targetState = tile.active, label = "QuickTileState")
    val bgColor by tileTransition.animateColor(
        transitionSpec = { tween(200) },
        label = "QuickTileBg"
    ) { active -> if (active) scheme.primaryContainer else scheme.surfaceContainerHigh }
    val contentColor by tileTransition.animateColor(
        transitionSpec = { tween(200) },
        label = "QuickTileFg"
    ) { active -> if (active) scheme.onPrimaryContainer else scheme.onSurface }
    val iconBadgeColor by tileTransition.animateColor(
        transitionSpec = { tween(200) },
        label = "QuickTileBadgeBg"
    ) { active -> if (active) scheme.primary else scheme.surfaceContainerHighest }
    val iconColor by tileTransition.animateColor(
        transitionSpec = { tween(200) },
        label = "QuickTileIcon"
    ) { active -> if (active) scheme.onPrimary else scheme.primary }
    val cornerRadius by tileTransition.animateDp(
        transitionSpec = { spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium) },
        label = "QuickTileCorner"
    ) { active -> if (active) 24.dp else 18.dp }
    val shape = RoundedCornerShape(cornerRadius)

    Surface(
        shape = shape,
        color = bgColor,
        contentColor = contentColor,
        modifier = modifier
            .height(68.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = tile.onClick
            )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (tile.opensSettings) {
                Icon(
                    imageVector = ZXSidePanelIcons.get("chevron_right"),
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.45f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp)
                        .size(11.dp)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                SidePanelMorphBadge(
                    active = tile.active,
                    inactiveShape = SidePanelExpressiveShapes.Circle,
                    activeShape = SidePanelExpressiveShapes.Cookie9,
                    containerColor = iconBadgeColor,
                    size = 30.dp
                ) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get(tile.icon),
                        contentDescription = tile.label,
                        tint = iconColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = tile.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun PanelCustomizationContent(
    state: ZXSidePanelStateHolder,
    blurSupported: Boolean,
    onConfigureWidgets: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    val fadeColor = scheme.surfaceContainerLow.copy(alpha = (state.panelOpacity / 100f).coerceIn(0.1f, 1f))
    val showTopFade by remember(scrollState) { derivedStateOf { scrollState.value > 0 } }
    val showBottomFade by remember(scrollState) {
        derivedStateOf { scrollState.maxValue > 0 && scrollState.value < scrollState.maxValue }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PanelCustomizationCards(
                state = state,
                blurSupported = blurSupported,
                onConfigureWidgets = onConfigureWidgets
            )
        }
        SidePanelScrollEdgeFades(
            fadeColor = fadeColor,
            showTop = showTopFade,
            showBottom = showBottomFade
        )
    }
}

@Composable
private fun PanelCustomizationCards(
    state: ZXSidePanelStateHolder,
    blurSupported: Boolean,
    onConfigureWidgets: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val heroShape = RoundedCornerShape(20.dp)
        Surface(
            shape = heroShape,
            color = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
            modifier = Modifier
                .fillMaxWidth()
                .clip(heroShape)
                .clickable(onClick = onConfigureWidgets)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SidePanelPolygonBadge(
                        shape = SidePanelExpressiveShapes.Cookie9,
                        containerColor = scheme.primary,
                        size = 38.dp
                    ) {
                        Icon(
                            imageVector = ZXSidePanelIcons.get("widgets"),
                            contentDescription = null,
                            tint = scheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.sidepanel_configure_widgets),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onPrimaryContainer
                        )
                        Text(
                            text = stringResource(R.string.sidepanel_configure_widgets_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = ZXSidePanelIcons.get("chevron_right"),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = scheme.onPrimaryContainer
                )
            }
        }

        // Layout Card: Panel position & Corner style
        M3WidgetCard {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.sidepanel_panel_position),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "left" to stringResource(R.string.sidepanel_position_left),
                            "right" to stringResource(R.string.sidepanel_position_right)
                        ).forEach { (value, label) ->
                            val isSelected = state.panelSide == value
                            val pillShape = RoundedCornerShape(12.dp)
                            Surface(
                                shape = pillShape,
                                color = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                                contentColor = if (isSelected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(pillShape)
                                    .clickable { state.updatePanelSide(value) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.sidepanel_corner_style),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            0 to stringResource(R.string.pers_corner_rounded),
                            1 to stringResource(R.string.sidepanel_length_compact)
                        ).forEach { (value, label) ->
                            val isSelected = state.panelStyle == value
                            val pillShape = RoundedCornerShape(12.dp)
                            Surface(
                                shape = pillShape,
                                color = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                                contentColor = if (isSelected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(pillShape)
                                    .clickable { state.updatePanelPreference("gamespace_sidepanel_style", value) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Appearance Card: Opacity, Background blur (connected filled sliders) & Collapsed bar length
        M3WidgetCard {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.appearance),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 2.dp)
                )
                PanelSettingSlider(stringResource(R.string.livemonitor_opacity), state.panelOpacity, 55..100, "%") {
                    state.updatePanelPreference("gamespace_sidepanel_opacity", it)
                }
                PanelSettingSlider(stringResource(R.string.sidepanel_background_blur), state.panelBlur, 0..60, "dp", enabled = blurSupported) {
                    state.updatePanelPreference("gamespace_sidepanel_blur", it)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.sidepanel_collapsed_bar_length),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 2.dp, top = 2.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            30 to stringResource(R.string.sidepanel_length_compact),
                            50 to stringResource(R.string.sidepanel_length_balanced),
                            80 to stringResource(R.string.sidepanel_length_long)
                        ).forEach { (value, label) ->
                            val isSelected = state.panelBarLength == value
                            val pillShape = RoundedCornerShape(12.dp)
                            Surface(
                                shape = pillShape,
                                color = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                                contentColor = if (isSelected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(pillShape)
                                    .clickable { state.updatePanelPreference("gamespace_sidepanel_length", value) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        textAlign = TextAlign.Center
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
private fun PanelSettingSlider(
    label: String,
    value: Int,
    range: IntRange,
    unit: String = "",
    enabled: Boolean = true,
    onValueChanged: (Int) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val pagerLock = LocalSidePanelPagerLock.current
    val span = (range.last - range.first).coerceAtLeast(1)
    val clamped = ((value - range.first).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    var lastHapticVal by remember { mutableIntStateOf(value) }

    val labelTint by animateColorAsState(
        targetValue = if (!enabled) scheme.onSurfaceVariant.copy(alpha = 0.5f)
        else if (clamped >= 0.34f) scheme.onPrimary else scheme.onSurface,
        animationSpec = tween(150),
        label = "PanelSliderLabelTint"
    )
    val valueTint by animateColorAsState(
        targetValue = if (!enabled) scheme.onSurfaceVariant.copy(alpha = 0.5f)
        else if (clamped >= 0.84f) scheme.onPrimary else scheme.onSurfaceVariant,
        animationSpec = tween(150),
        label = "PanelSliderValueTint"
    )

    fun emitFromX(x: Float, widthPx: Float) {
        if (!enabled || widthPx <= 0f) return
        val frac = (x / widthPx).coerceIn(0f, 1f)
        val next = (range.first + (frac * span).roundToInt()).coerceIn(range.first, range.last)
        if (next != lastHapticVal) {
            lastHapticVal = next
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onValueChanged(next)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(CircleShape)
            .background(scheme.surfaceContainerHighest.copy(alpha = if (enabled) 1f else 0.5f))
            .sidePanelSliderDrag(
                range,
                enabled = enabled,
                onPagerLock = pagerLock,
                onDragAt = { x, w -> emitFromX(x, w) }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        val fillWidth = maxWidth * clamped
        if (fillWidth > 0.dp) {
            Box(
                modifier = Modifier
                    .width(fillWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(if (enabled) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.25f))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = labelTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (unit.isEmpty()) "$value" else "$value$unit",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = valueTint,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RightWidgetDrawer(
    state: ZXSidePanelStateHolder,
    drawerWidth: Dp,
    onDrawerBoundsChanged: (Rect) -> Unit,
    onReportLibraryCardBounds: (widgetId: String, cardBoundsInRoot: Rect, addBtnBoundsInRoot: Rect) -> Unit,
    onClearLibraryCardBounds: (widgetId: String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val isDropTargetHighlighted = state.draggingWidgetId != null &&
        !state.draggingFromLibrary &&
        state.isHoveringLibraryDropZone

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = if (isDropTargetHighlighted) {
            BorderStroke(2.dp, scheme.primary)
        } else {
            null
        },
        shadowElevation = 12.dp,
        modifier = modifier
            .then(if (state.editMode) Modifier else Modifier.width(drawerWidth))
            .onGloballyPositioned { coords ->
                onDrawerBoundsChanged(coords.boundsInRoot())
            }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        if (isDropTargetHighlighted) {
                            scheme.secondaryContainer.copy(alpha = 0.35f)
                        } else {
                            scheme.surfaceContainerLow.copy(alpha = (state.panelOpacity / 100f).coerceIn(0.1f, 1f))
                        }
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
            ) {
            // Drawer Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sidepanel_widget_library),
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isDropTargetHighlighted) {
                            "Release finger to store widget here"
                        } else {
                            "Drag into panel or tap + to add"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isDropTargetHighlighted) scheme.primary else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val resetLayoutTitle = stringResource(R.string.sidepanel_reset_widget_layout_title)
                val resetLayoutDesc = stringResource(R.string.sidepanel_reset_widget_layout_desc)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable {
                                state.requestResetConfirm(
                                    title = resetLayoutTitle,
                                    message = resetLayoutDesc
                                ) { state.resetDefaultWidgets() }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("restart_alt"),
                                contentDescription = stringResource(R.string.sidepanel_reset_default_layout),
                                tint = scheme.onSurface,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                }
            }

            // Library Widgets Container
            if (state.libraryWidgets.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = scheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SidePanelPolygonBadge(
                            shape = SidePanelExpressiveShapes.SoftBurst,
                            containerColor = scheme.primaryContainer,
                            size = 44.dp
                        ) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("check_circle"),
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.sidepanel_all_widgets_active),
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(R.string.sidepanel_all_widgets_active_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    userScrollEnabled = state.draggingWidgetId == null,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = state.libraryWidgets,
                        key = { it }
                    ) { widgetId ->
                        DisposableEffect(widgetId) {
                            onDispose {
                                onClearLibraryCardBounds(widgetId)
                            }
                        }
                        val meta = state.widgetCatalog[widgetId] ?: return@items
                        val cardShape = RoundedCornerShape(20.dp)
                        var cardBounds by remember { mutableStateOf(Rect.Zero) }
                        var addBtnBounds by remember { mutableStateOf(Rect.Zero) }
                        val isBeingDragged = state.draggingWidgetId == widgetId && state.draggingFromLibrary

                        Surface(
                            shape = cardShape,
                            color = scheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    cardBounds = coords.boundsInRoot()
                                    onReportLibraryCardBounds(widgetId, cardBounds, addBtnBounds)
                                }
                                .graphicsLayer {
                                    alpha = if (isBeingDragged) 0.3f else 1f
                                    scaleX = if (isBeingDragged) 0.95f else 1f
                                    scaleY = if (isBeingDragged) 0.95f else 1f
                                }
                                .clip(cardShape)
                                .clickable { state.addWidgetFromLibrary(widgetId) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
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
                                        color = scheme.primaryContainer,
                                        modifier = Modifier.size(40.dp)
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
                                            text = meta.localizedTitle(),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = scheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = stringResource(R.string.sidepanel_drag_or_tap_add),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = scheme.primary,
                                    contentColor = scheme.onPrimary,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .onGloballyPositioned { coords ->
                                            addBtnBounds = coords.boundsInRoot()
                                            if (cardBounds != Rect.Zero) {
                                                onReportLibraryCardBounds(widgetId, cardBounds, addBtnBounds)
                                            }
                                        }
                                        .clip(CircleShape)
                                        .clickable { state.addWidgetFromLibrary(widgetId) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = ZXSidePanelIcons.get("add"),
                                            contentDescription = stringResource(R.string.sidepanel_add_to_gamespace),
                                            tint = scheme.onPrimary,
                                            modifier = Modifier.size(18.dp)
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
}
}
