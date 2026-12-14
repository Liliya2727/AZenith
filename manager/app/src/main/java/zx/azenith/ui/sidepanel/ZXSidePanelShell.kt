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

import zx.azenith.ui.gamespace.ZXFloatingAppManager
import zx.azenith.ui.livemonitor.FloatingMonitorPill
import zx.azenith.ui.livemonitor.LiveMonitorSubscreen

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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.MotionDurationScale
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.Alignment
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
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.io.SuFile
import com.topjohnwu.superuser.io.SuFileInputStream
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
    LaunchedEffect(isHandleVisible, state.floatingHudVisible) {
        onHudVisibilityChanged(isHandleVisible && state.floatingHudVisible)
    }

    LaunchedEffect(isHandleVisible, state.crosshair.enabled) {
        onCrosshairVisibilityChanged(isHandleVisible && state.crosshair.enabled)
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

    // Auto-hide toast after 2200ms
    LaunchedEffect(state.toastSequence) {
        if (state.toastVisible) {
            delay(2200L)
            state.toastVisible = false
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
                barHeightDp = barHeightDp,
                barWidthDp = state.panelBarThickness.toFloat(),
                morphProgress = 0f,
                modifier = Modifier
                    .align(if (isLeft) Alignment.TopStart else Alignment.TopEnd)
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
                    .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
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

        // 4. Snackbar (#m3Toast)
        M3ToastSnackbar(
            visible = isExpanded && state.toastVisible,
            message = state.toastMessage,
            iconName = state.toastIcon,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 20.dp)
        )

        // 5. Reset confirmation modal — hosted at the root so the scrim covers the whole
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
    barHeightDp: Float,
    barWidthDp: Float,
    morphProgress: Float,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme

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

    Box(
        modifier = modifier
            .width(24.dp)
            .height((barHeightDp + 16f).dp)
            .systemGestureExclusion(),
        contentAlignment = if (isLeft) Alignment.CenterStart else Alignment.CenterEnd
    ) {
        val pillShape = if (isLeft) {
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
    val coroutineScope = rememberCoroutineScope()
    val dashboardBlocks by remember {
        derivedStateOf {
            state.buildFeedBlocks().filter { it.category == "overview" }
        }
    }
    val quickSettingsBlocks by remember {
        derivedStateOf {
            val quickCategories = setOf("quickTools", "antiInterference", "addons")
            state.buildFeedBlocks().filter { it.category in quickCategories }
        }
    }

    var workspaceRootOrigin by remember { mutableStateOf(Offset.Zero) }
    var mainFeedRootBounds by remember { mutableStateOf(Rect.Zero) }
    var rightDrawerRootBounds by remember { mutableStateOf(Rect.Zero) }

    val editCardBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    val editRemoveBtnBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    val editResizeGripBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    val libraryCardBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    val libraryAddBtnBoundsMap = remember { mutableStateMapOf<String, Rect>() }

    val updateDragFromRootPointer: (Offset) -> Unit = { pointerInRoot ->
        val pointerInWorkspace = pointerInRoot - workspaceRootOrigin
        val overLibrary = state.editMode &&
            rightDrawerRootBounds.width > 0f &&
            rightDrawerRootBounds.contains(pointerInRoot)

        val edgeZonePx = 72f * density.density
        val topZone = mainFeedRootBounds.top + edgeZonePx
        val bottomZone = mainFeedRootBounds.bottom - edgeZonePx
        val inTopScrollZone = pointerInRoot.y < topZone && feedListState.canScrollBackward
        val inBottomScrollZone = pointerInRoot.y > bottomZone && feedListState.canScrollForward

        val maxIdx = if (state.draggingFromLibrary) {
            state.activeWidgets.size
        } else {
            (state.activeWidgets.size - 1).coerceAtLeast(0)
        }

        val computedIndex = when {
            overLibrary -> -1
            inTopScrollZone -> 0
            inBottomScrollZone -> maxIdx
            else -> {
                val candidates = state.activeWidgets.mapNotNull { wId ->
                    val rect = editCardBoundsMap[wId]
                    if (rect != null && rect.width > 0f) wId to rect else null
                }
                if (candidates.isEmpty()) {
                    0
                } else {
                    val matching = candidates.firstOrNull { (_, rect) ->
                        pointerInRoot.y >= rect.top && pointerInRoot.y <= rect.bottom
                    } ?: candidates.minByOrNull { (_, rect) ->
                        if (pointerInRoot.y < rect.top) rect.top - pointerInRoot.y
                        else pointerInRoot.y - rect.bottom
                    }
                    if (matching != null) {
                        val (wId, rect) = matching
                        val itemIdx = state.activeWidgets.indexOf(wId)
                        if (itemIdx >= 0) {
                            if (pointerInRoot.x > rect.center.x) {
                                (itemIdx + 1).coerceIn(0, maxIdx)
                            } else {
                                itemIdx.coerceIn(0, maxIdx)
                            }
                        } else {
                            0
                        }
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
                val edgeZonePx = 72f * density.density
                val topZone = mainFeedRootBounds.top + edgeZonePx
                val bottomZone = mainFeedRootBounds.bottom - edgeZonePx
                val maxStepPx = 18f * density.density

                val scrollDelta = when {
                    pointerRootY < topZone && feedListState.canScrollBackward -> {
                        val intensity = ((topZone - pointerRootY) / edgeZonePx).coerceIn(0.15f, 1.35f)
                        -maxStepPx * intensity
                    }
                    pointerRootY > bottomZone && feedListState.canScrollForward -> {
                        val intensity = ((pointerRootY - bottomZone) / edgeZonePx).coerceIn(0.15f, 1.35f)
                        maxStepPx * intensity
                    }
                    else -> 0f
                }

                if (abs(scrollDelta) > 0.5f) {
                    feedListState.scrollBy(scrollDelta)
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
        (availableWidthDp - railWidth - rowSpacing).coerceAtMost(354.dp)
    } else {
        if (state.editMode) 332.dp else 340.dp
    }

    val targetHeight = if (isCompactPortrait) {
        (availableHeightDp * 0.60f).coerceAtMost(520.dp).coerceAtLeast(360.dp.coerceAtMost(availableHeightDp))
    } else {
        (availableHeightDp * 0.86f).coerceAtMost(740.dp)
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
                            val gripRect = editResizeGripBoundsMap[wId]
                            cardRect != null &&
                                cardRect.width > 0f &&
                                cardRect.contains(downInRoot) &&
                                (removeRect == null || !removeRect.inflate(4f).contains(downInRoot)) &&
                                (gripRect == null || !gripRect.inflate(6f).contains(downInRoot))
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
                    val holdDurationMs = 1000L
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
        val reportActiveCardBounds: (String, Rect, Rect, Rect) -> Unit = { wId, cardRect, removeBtnRect, gripRect ->
            editCardBoundsMap[wId] = cardRect
            editRemoveBtnBoundsMap[wId] = removeBtnRect
            editResizeGripBoundsMap[wId] = gripRect
        }
        val reportLibraryCardBounds: (String, Rect, Rect) -> Unit = { wId, cardRect, addBtnRect ->
            libraryCardBoundsMap[wId] = cardRect
            libraryAddBtnBoundsMap[wId] = addBtnRect
        }

        if (state.editMode) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = MaterialTheme.shapes.extraLarge,
                color = scheme.surfaceContainerLowest.copy(alpha = 0.98f),
                shadowElevation = 24.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 18.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Configure widgets",
                                style = MaterialTheme.typography.titleLarge,
                                color = scheme.onSurface
                            )
                            Text(
                                text = "Drag to reorder placed widgets or add from library",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { state.toggleEditMode(false) },
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("check"),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Done", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        MainSidepanelContent(
                            state = state,
                            clockTime = clockTime,
                            panelWidth = availableWidthDp * 0.55f,
                            dashboardBlocks = dashboardBlocks,
                            quickSettingsBlocks = quickSettingsBlocks,
                            feedListState = feedListState,
                            onFeedBoundsChanged = { mainFeedRootBounds = it },
                            onReportActiveCardBounds = reportActiveCardBounds,
                            modifier = Modifier
                                .weight(1.15f)
                                .fillMaxHeight()
                        )
                        RightWidgetDrawer(
                            state = state,
                            drawerWidth = availableWidthDp * 0.45f,
                            onDrawerBoundsChanged = { rightDrawerRootBounds = it },
                            onReportLibraryCardBounds = reportLibraryCardBounds,
                            modifier = Modifier
                                .weight(0.85f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        } else Row(
            modifier = Modifier.fillMaxHeight(),
            horizontalArrangement = Arrangement.spacedBy(rowSpacing),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isLeft) {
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
                    quickSettingsBlocks = quickSettingsBlocks,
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
                    quickSettingsBlocks = quickSettingsBlocks,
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
    val navItems = remember {
        listOf(
            Triple("dashboard", "Dashboard", "space_dashboard"),
            Triple("quickSettings", "Quick", "grid_view"),
            Triple("widgets", "Widgets", "widgets")
        )
    }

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
                    .padding(vertical = 8.dp, horizontal = 4.dp),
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
                        val pillScale by animateFloatAsState(
                            targetValue = if (isActive) 1.08f else 1f,
                            animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                            label = "NavRailPillScale"
                        )
                        val pillColor by animateColorAsState(
                            targetValue = if (isActive) scheme.secondaryContainer else scheme.surfaceContainerLow.copy(alpha = 0f),
                            animationSpec = tween(durationMillis = 250),
                            label = "NavRailPillColor"
                        )
                        val iconColor by animateColorAsState(
                            targetValue = if (isActive) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                            animationSpec = tween(durationMillis = 250),
                            label = "NavRailIconColor"
                        )
                        val labelColor by animateColorAsState(
                            targetValue = if (isActive) scheme.onSurface else scheme.onSurfaceVariant,
                            animationSpec = tween(durationMillis = 250),
                            label = "NavRailLabelColor"
                        )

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
                    text = "Apps",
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
                                        contentDescription = "Remove shortcut",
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
                                contentDescription = if (state.editMode) "Edit sidepanel shortcuts" else "More floating apps",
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

private data class EditFeedRow(
    val key: String,
    val items: List<EditFeedRenderEntry>
)

private sealed interface NormalFeedItem {
    val key: String
    val span: Int

    data class Single(
        val widgetId: String,
        override val span: Int
    ) : NormalFeedItem {
        override val key: String get() = widgetId
    }

    data class Merged(
        val groupIds: List<String>,
        val mergeGroup: String,
        override val span: Int
    ) : NormalFeedItem {
        override val key: String get() = groupIds.joinToString("_")
    }
}

private data class NormalFeedRow(
    val key: String,
    val items: List<NormalFeedItem>
)

@Composable
private fun MergedSidePanelWidgetContent(
    groupIds: List<String>,
    mergeGroup: String,
    state: ZXSidePanelStateHolder,
    span: Int,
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
                    isMerged = true,
                    span = span
                )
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
    quickSettingsBlocks: List<SidePanelFeedBlock>,
    feedListState: androidx.compose.foundation.lazy.LazyListState,
    onFeedBoundsChanged: (Rect) -> Unit,
    onReportActiveCardBounds: (widgetId: String, cardBoundsInRoot: Rect, removeBtnBoundsInRoot: Rect, resizeGripBoundsInRoot: Rect) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme

    // Build dynamic Edit Mode entries that visualize the live drop landing slot while dragging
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
                // Reordering an existing active widget: remove from sourceIndex and show landing placeholder at dropTargetIndex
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

    val editRows by remember {
        derivedStateOf {
            val rows = mutableListOf<EditFeedRow>()
            var currentRow = mutableListOf<EditFeedRenderEntry>()
            var currentSpan = 0

            for (entry in editEntries) {
                val wId = when (entry) {
                    is EditFeedRenderEntry.ActiveCard -> entry.widgetId
                    is EditFeedRenderEntry.DropPlaceholder -> entry.widgetId
                }
                val span = state.getWidgetSpan(wId)
                if (currentSpan + span <= 3) {
                    currentRow.add(entry)
                    currentSpan += span
                } else {
                    if (currentRow.isNotEmpty()) {
                        rows.add(EditFeedRow(currentRow.joinToString("_") { it.key }, currentRow))
                    }
                    currentRow = mutableListOf(entry)
                    currentSpan = span
                }
            }
            if (currentRow.isNotEmpty()) {
                rows.add(EditFeedRow(currentRow.joinToString("_") { it.key }, currentRow))
            }
            rows
        }
    }

    val dashboardRows by remember(dashboardBlocks) {
        derivedStateOf {
            buildNormalFeedRows(dashboardBlocks) { widgetId -> state.getWidgetSpan(widgetId) }
        }
    }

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
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(scheme.surfaceContainerLow.copy(alpha = (state.panelOpacity / 100f).coerceIn(0.1f, 1f)))
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
            ) {
            if (state.activeSubscreen != null) {
                val subscreenTitle = when (state.activeSubscreen) {
                    "quickTools" -> "Tools"
                    "antiInterference" -> "Do not disturb"
                    "networkPing" -> "Network"
                    "thermalBattery" -> "Thermal & battery"
                    "liveMonitor" -> "Live Monitor"
                    "screenRecord" -> "Screen Record"
                    "crosshair" -> "Crosshair settings"
                    "display" -> "Color Scheme"
                    "customImage" -> "Image Widget"
                    "panelCustomization" -> "Panel Customization"
                    "appsManager" -> if (state.appsPickMode) "Edit Sidepanel Apps" else "More Apps"
                    else -> "Settings"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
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
                                .clickable { state.closeSubscreen() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get("arrow_back"),
                                    contentDescription = "Back to Game Space",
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

                    if (state.activeSubscreen == "appsManager") {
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
                                    contentDescription = "Edit sidepanel apps",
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
                                contentDescription = "Reset to default",
                                tint = scheme.onSurface,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Reset",
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurface
                            )
                        }
                    }
                }
            }

            // Scrollable Widgets Feed / Subscreens
            AnimatedContent(
                targetState = state.activeSubscreen,
                transitionSpec = {
                    if (targetState != null) {
                        (slideInHorizontally(
                            initialOffsetX = { 48 },
                            animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)
                        ) + fadeIn(tween(200))) togetherWith fadeOut(tween(150))
                    } else {
                        fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        onFeedBoundsChanged(coords.boundsInRoot())
                    },
                label = "MainFeedSubscreenTransition"
            ) { currentSubscreen ->
                when (currentSubscreen) {
                    "quickTools", "antiInterference", "networkPing", "thermalBattery", "customImage" -> {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            SidePanelWidgetContent(widgetId = currentSubscreen, state = state, span = 3)
                        }
                    }
                    "liveMonitor" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 4.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            LiveMonitorSubscreen(state = state)
                        }
                    }
                    "screenRecord" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 4.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            ScreenRecordSubscreen(state = state)
                        }
                    }
                    "crosshair" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 4.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            CrosshairSubscreen(state = state)
                        }
                    }
                    "display" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 4.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            DisplaySubscreen(state = state)
                        }
                    }
                    "appsManager" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 4.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            AppsManagerSubscreen(state = state)
                        }
                    }
                    "panelCustomization" -> {
                        PanelCustomizationContent(
                            state = state,
                            blurSupported = state.blurSupported,
                            onConfigureWidgets = { state.toggleEditMode(true) }
                        )
                    }
                    else -> {
                        if (state.editMode) {
                            LazyColumn(
                                state = feedListState,
                                userScrollEnabled = state.draggingWidgetId == null,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 4.dp),
                                contentPadding = PaddingValues(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(
                                    items = editRows,
                                    key = { it.key }
                                ) { row ->
                                    val rowSpanSum = row.items.sumOf { entry ->
                                        val wId = when (entry) {
                                            is EditFeedRenderEntry.ActiveCard -> entry.widgetId
                                            is EditFeedRenderEntry.DropPlaceholder -> entry.widgetId
                                        }
                                        state.getWidgetSpan(wId)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateItem(
                                                placementSpec = spring(
                                                    dampingRatio = 0.78f,
                                                    stiffness = Spring.StiffnessMediumLow
                                                )
                                            ),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        row.items.forEach { entry ->
                                            val wId = when (entry) {
                                                is EditFeedRenderEntry.ActiveCard -> entry.widgetId
                                                is EditFeedRenderEntry.DropPlaceholder -> entry.widgetId
                                            }
                                            val span = state.getWidgetSpan(wId)
                                            Box(
                                                modifier = Modifier.weight(span.toFloat())
                                            ) {
                                                when (entry) {
                                                    is EditFeedRenderEntry.DropPlaceholder -> {
                                                        WidgetDropLandingPlaceholder(
                                                            widgetId = entry.widgetId,
                                                            state = state,
                                                            span = span
                                                        )
                                                    }
                                                    is EditFeedRenderEntry.ActiveCard -> {
                                                        EditModeWidgetCard(
                                                            widgetId = entry.widgetId,
                                                            index = entry.originalIndex,
                                                            state = state,
                                                            span = span,
                                                            onReportBounds = { cardBounds, removeBtnBounds, resizeGripBounds ->
                                                                onReportActiveCardBounds(
                                                                    entry.widgetId,
                                                                    cardBounds,
                                                                    removeBtnBounds,
                                                                    resizeGripBounds
                                                                )
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        if (rowSpanSum < 3) {
                                            Spacer(modifier = Modifier.weight((3 - rowSpanSum).toFloat()))
                                        }
                                    }
                                }
                            }
                        } else {
                            val destinationOrder = remember { listOf("dashboard", "quickSettings", "widgets") }
                            val quickSettingsListState = rememberLazyListState()
                            val pagerState = rememberPagerState(
                                initialPage = destinationOrder.indexOf(state.activeDestination).coerceAtLeast(0)
                            ) { destinationOrder.size }

                            LaunchedEffect(state.activeDestination) {
                                val targetPage = destinationOrder.indexOf(state.activeDestination).coerceAtLeast(0)
                                if (pagerState.currentPage != targetPage) {
                                    pagerState.animateScrollToPage(targetPage)
                                }
                            }

                            LaunchedEffect(pagerState.settledPage) {
                                val targetDest = destinationOrder.getOrElse(pagerState.settledPage) { "dashboard" }
                                if (state.activeDestination != targetDest) {
                                    state.activeDestination = targetDest
                                }
                            }

                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize(),
                                beyondViewportPageCount = 1
                            ) { page ->
                                when (page) {
                                    0 -> {
                                        SidePanelNormalFeedList(
                                            rows = dashboardRows,
                                            state = state,
                                            listState = feedListState,
                                            emptyTitle = "No widgets on home screen",
                                            emptySubtitle = "Drag or add widgets from the widget library"
                                        )
                                    }
                                    1 -> {
                                        SidePanelQuickSettingsGrid(
                                            blocks = quickSettingsBlocks,
                                            state = state,
                                            listState = quickSettingsListState
                                        )
                                    }
                                    2 -> {
                                        CompactPanelWidgets(
                                            state = state,
                                            onOpenCustomization = {
                                                state.openSubscreen("panelCustomization")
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
}
}

private fun buildNormalFeedRows(
    blocks: List<SidePanelFeedBlock>,
    spanFor: (String) -> Int
): List<NormalFeedRow> {
    val rows = mutableListOf<NormalFeedRow>()
    var currentRow = mutableListOf<NormalFeedItem>()
    var currentSpan = 0

    for (block in blocks) {
        val item: NormalFeedItem = when (block) {
            is SidePanelFeedBlock.Single -> NormalFeedItem.Single(
                widgetId = block.widgetId,
                span = spanFor(block.widgetId)
            )
            is SidePanelFeedBlock.Merged -> NormalFeedItem.Merged(
                groupIds = block.groupIds,
                mergeGroup = block.mergeGroup,
                span = spanFor(block.groupIds.first())
            )
        }

        if (currentSpan + item.span <= 3) {
            currentRow.add(item)
            currentSpan += item.span
        } else {
            if (currentRow.isNotEmpty()) {
                rows.add(NormalFeedRow(currentRow.joinToString("_") { it.key }, currentRow))
            }
            currentRow = mutableListOf(item)
            currentSpan = item.span
        }
    }
    if (currentRow.isNotEmpty()) {
        rows.add(NormalFeedRow(currentRow.joinToString("_") { it.key }, currentRow))
    }
    return rows
}

@Composable
private fun SidePanelNormalFeedList(
    rows: List<NormalFeedRow>,
    state: ZXSidePanelStateHolder,
    listState: androidx.compose.foundation.lazy.LazyListState,
    emptyTitle: String,
    emptySubtitle: String
) {
    val scheme = MaterialTheme.colorScheme
    if (rows.isEmpty() && state.draggingWidgetId == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            M3WidgetCard(
                contentPadding = PaddingValues(32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("widgets"),
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(30.dp)
                    )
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
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 2.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(
                items = rows,
                key = { it.key }
            ) { row ->
                val rowSpanSum = row.items.sumOf { it.span }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(
                            placementSpec = spring(
                                dampingRatio = 0.78f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.items.forEach { item ->
                        Box(
                            modifier = Modifier.weight(item.span.toFloat())
                        ) {
                            when (item) {
                                is NormalFeedItem.Single -> {
                                    SidePanelWidgetContent(
                                        widgetId = item.widgetId,
                                        state = state,
                                        isMerged = false,
                                        span = item.span
                                    )
                                }
                                is NormalFeedItem.Merged -> {
                                    MergedSidePanelWidgetContent(
                                        groupIds = item.groupIds,
                                        mergeGroup = item.mergeGroup,
                                        state = state,
                                        span = item.span
                                    )
                                }
                            }
                        }
                    }
                    if (rowSpanSum < 3) {
                        Spacer(modifier = Modifier.weight((3 - rowSpanSum).toFloat()))
                    }
                }
            }
        }
    }
}

private data class QuickSettingTileSpec(
    val key: String,
    val label: String,
    val icon: String,
    val active: Boolean,
    val onClick: () -> Unit
)

@Composable
private fun SidePanelQuickSettingsGrid(
    blocks: List<SidePanelFeedBlock>,
    state: ZXSidePanelStateHolder,
    listState: androidx.compose.foundation.lazy.LazyListState
) {
    val scheme = MaterialTheme.colorScheme
    val widgetIds = blocks.flatMap { block ->
        when (block) {
            is SidePanelFeedBlock.Single -> listOf(block.widgetId)
            is SidePanelFeedBlock.Merged -> block.groupIds
        }
    }

    val tiles = buildList {
        for (widgetId in widgetIds) {
            when (widgetId) {
                "quickTools" -> {
                    state.quickTools.forEach { tool ->
                        val shortLabel = when (tool.id) {
                            "screenshot" -> "Screenshot"
                            "record" -> "Record"
                            "bypass_charging" -> "Standby"
                            "cleanup" -> "Cleanup"
                            else -> tool.name
                        }
                        add(
                            QuickSettingTileSpec(
                                key = "qt_${tool.id}",
                                label = shortLabel,
                                icon = tool.icon,
                                active = tool.active,
                                onClick = { state.triggerQuickTool(tool.id) }
                            )
                        )
                    }
                }
                "antiInterference" -> {
                    state.antiInterference.forEach { item ->
                        val shortLabel = when (item.id) {
                            "dnd" -> "Mute Notif"
                            "calls" -> "No Calls"
                            "gestures" -> "Lock Swipe"
                            "autobright" -> "Lock Bright"
                            else -> item.name
                        }
                        add(
                            QuickSettingTileSpec(
                                key = "ai_${item.id}",
                                label = shortLabel,
                                icon = item.icon,
                                active = item.active,
                                onClick = { state.toggleAntiInterference(item.id) }
                            )
                        )
                    }
                }
                "liveMonitor" -> add(
                    QuickSettingTileSpec(
                        key = "addon_liveMonitor",
                        label = "Monitor",
                        icon = "monitoring",
                        active = state.liveMonitor.enabled,
                        onClick = { state.toggleFloatingHud() }
                    )
                )
                "crosshair" -> add(
                    QuickSettingTileSpec(
                        key = "addon_crosshair",
                        label = "Crosshair",
                        icon = "my_location",
                        active = state.crosshair.enabled,
                        onClick = { state.toggleCrosshairQuick() }
                    )
                )
                "displayTouch" -> add(
                    QuickSettingTileSpec(
                        key = "addon_displayTouch",
                        label = "Color",
                        icon = "display_settings",
                        active = state.visualFilter != "standard",
                        onClick = { state.openSubscreen("display") }
                    )
                )
                "networkPing" -> add(
                    QuickSettingTileSpec(
                        key = "addon_networkPing",
                        label = "${state.pingMs}ms",
                        icon = "wifi_tethering",
                        active = false,
                        onClick = { state.openSubscreen("networkPing") }
                    )
                )
                "thermalBattery" -> add(
                    QuickSettingTileSpec(
                        key = "addon_thermalBattery",
                        label = "${state.tempCelsius}°C",
                        icon = "thermostat",
                        active = state.isBypassChargingActive,
                        onClick = { state.openSubscreen("thermalBattery") }
                    )
                )
                "customImage" -> add(
                    QuickSettingTileSpec(
                        key = "addon_customImage",
                        label = "Image",
                        icon = "image",
                        active = !state.customImageUri.isNullOrBlank(),
                        onClick = { state.openSubscreen("customImage") }
                    )
                )
            }
        }
    }

    if (tiles.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 2.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            M3WidgetCard(
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("grid_view"),
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = "No quick settings",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Add quick tools or add-ons from the widget library",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        return
    }

    val tileRows = tiles.chunked(3)
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 2.dp),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(
            items = tileRows,
            key = { row -> row.joinToString("_") { it.key } }
        ) { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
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

@Composable
private fun CompactQuickSettingTile(
    tile: QuickSettingTileSpec,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val bgColor = if (tile.active) scheme.primaryContainer else scheme.surfaceContainer
    val contentColor = if (tile.active) scheme.onPrimaryContainer else scheme.onSurface

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        contentColor = contentColor,
        modifier = modifier
            .height(60.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = tile.onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = ZXSidePanelIcons.get(tile.icon),
                contentDescription = tile.label,
                tint = if (tile.active) scheme.onPrimaryContainer else scheme.primary,
                modifier = Modifier.size(18.dp)
            )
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

@Composable
private fun CompactPanelWidgets(
    state: ZXSidePanelStateHolder,
    onOpenCustomization: () -> Unit
) {
    val widgets = state.activeWidgets.filter {
        val cat = state.widgetCatalog[it]?.category
        (cat != "overview" || (it == "screenRecord" && ZXSidePanelStateHolder.isScreenRecordSupported))
    }
    val scheme = MaterialTheme.colorScheme

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        items(widgets, key = { it }) { id ->
            val meta = state.widgetCatalog[id] ?: return@items
            Surface(
                onClick = { state.openSubscreen(if (id == "displayTouch") "display" else id) },
                shape = MaterialTheme.shapes.large,
                color = scheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = scheme.surfaceContainerHighest,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get(meta.icon),
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = meta.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = meta.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        imageVector = ZXSidePanelIcons.get("chevron_right"),
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Permanent, pinned Customize Widget at the bottom that cannot be removed
        item(key = "customize_permanent_widget") {
            Surface(
                onClick = onOpenCustomization,
                shape = MaterialTheme.shapes.large,
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = scheme.primary,
                            contentColor = scheme.onPrimary,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get("tune"),
                                    contentDescription = null,
                                    tint = scheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Customize",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = scheme.onPrimaryContainer
                            )
                            Text(
                                text = "Styles, blur, sliders & configure widgets",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                    Icon(
                        imageVector = ZXSidePanelIcons.get("chevron_right"),
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .clickable(onClick = onConfigureWidgets)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = scheme.primary,
                        contentColor = scheme.onPrimary,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("widgets"),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Configure widgets",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onPrimaryContainer
                        )
                        Text(
                            text = "Rearrange, add, or remove widgets",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
                Icon(
                    imageVector = ZXSidePanelIcons.get("chevron_right"),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = scheme.onPrimaryContainer
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Panel position", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("left" to "Left", "right" to "Right").forEach { (value, label) ->
                    val isSelected = state.panelSide == value
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (isSelected) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                        contentColor = if (isSelected) scheme.onSecondaryContainer else scheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(MaterialTheme.shapes.small)
                            .clickable { state.updatePanelSide(value) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Corner style", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Rounded", 1 to "Compact").forEach { (value, label) ->
                    val isSelected = state.panelStyle == value
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (isSelected) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                        contentColor = if (isSelected) scheme.onSecondaryContainer else scheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(MaterialTheme.shapes.small)
                            .clickable { state.updatePanelPreference("gamespace_sidepanel_style", value) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Appearance", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            PanelSettingSlider("Opacity", state.panelOpacity, 55..100, "%") {
                state.updatePanelPreference("gamespace_sidepanel_opacity", it)
            }
            PanelSettingSlider("Background blur", state.panelBlur, 0..60, "dp", enabled = blurSupported) {
                state.updatePanelPreference("gamespace_sidepanel_blur", it)
            }
            PanelSettingSlider("Collapsed bar thickness", state.panelBarThickness, 3..10, "dp") {
                state.updatePanelPreference("gamespace_sidepanel_thickness", it)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Collapsed bar length",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30 to "Compact", 50 to "Balance", 80 to "Long").forEach { (value, label) ->
                        val isSelected = state.panelBarLength == value
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (isSelected) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                            contentColor = if (isSelected) scheme.onSecondaryContainer else scheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(MaterialTheme.shapes.small)
                                .clickable { state.updatePanelPreference("gamespace_sidepanel_length", value) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Theme mode", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3 to "System", 4 to "Light", 5 to "Dark", 6 to "AMOLED").forEach { (value, label) ->
                    val isSelected = state.colorMode == value
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (isSelected) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                        contentColor = if (isSelected) scheme.onSecondaryContainer else scheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(MaterialTheme.shapes.small)
                            .clickable { state.updatePanelPreference("color_mode", value) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Accent color", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val colorOptions = listOf(
                    0 to "Dynamic",
                    0xFF3F51B5.toInt() to "Indigo",
                    0xFF009688.toInt() to "Teal",
                    0xFFFFC107.toInt() to "Amber",
                    0xFFF44336.toInt() to "Crimson",
                    0xFF2196F3.toInt() to "Azure",
                    0xFF4FAF50.toInt() to "Emerald",
                    0xFFFF9CA8.toInt() to "Blossom"
                )
                colorOptions.forEach { (value, label) ->
                    val isSelected = state.keyColor == value
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHigh,
                        contentColor = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                        modifier = Modifier
                            .height(42.dp)
                            .clip(MaterialTheme.shapes.small)
                            .clickable { state.updatePanelPreference("key_color", value) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (value != 0) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(Color(value))
                                )
                            } else {
                                Icon(
                                    imageVector = ZXSidePanelIcons.get("palette"),
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = if (isSelected) scheme.primary else scheme.onSurfaceVariant
                                )
                            }
                            Text(label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Image widget photo", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            val hasCustomImage = !state.customImageUri.isNullOrEmpty()
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (hasCustomImage) scheme.secondaryContainer else scheme.surfaceContainerHigh,
                contentColor = if (hasCustomImage) scheme.onSecondaryContainer else scheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(MaterialTheme.shapes.small)
                    .clickable {
                        if (hasCustomImage) {
                            state.updateCustomImage(null)
                        } else {
                            state.updateCustomImage("android.resource://zx.azenith/drawable/ic_launcher_monochrome")
                        }
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (hasCustomImage) "Remove Image (Use Default)" else "Load Sample Art",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Crop", 1 to "Fit", 2 to "Fill").forEach { (scale, label) ->
                    val isSelected = state.customImageScaleType == scale
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerHigh,
                        contentColor = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(MaterialTheme.shapes.small)
                            .clickable { state.updateCustomImageScale(scale) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(label, style = MaterialTheme.typography.labelSmall)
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
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
            Text(
                text = if (unit.isEmpty()) "$value" else "$value$unit",
                style = MaterialTheme.typography.labelMedium,
                color = if (enabled) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
        val sliderState = rememberSliderState(
            value = value.toFloat(),
            trackRange = range.first.toFloat()..range.last.toFloat()
        )
        LaunchedEffect(value) {
            val target = value.toFloat()
            if (sliderState.value != target) sliderState.value = target
        }
        Slider(
            state = sliderState,
            onValueChange = {
                sliderState.value = it
                onValueChanged(it.roundToInt())
            },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun RightWidgetDrawer(
    state: ZXSidePanelStateHolder,
    drawerWidth: Dp,
    onDrawerBoundsChanged: (Rect) -> Unit,
    onReportLibraryCardBounds: (widgetId: String, cardBoundsInRoot: Rect, addBtnBoundsInRoot: Rect) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val isDropTargetHighlighted = state.draggingWidgetId != null &&
        !state.draggingFromLibrary &&
        state.isHoveringLibraryDropZone

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = Color.Transparent,
        border = if (isDropTargetHighlighted) {
            BorderStroke(2.dp, scheme.primary)
        } else {
            null
        },
        shadowElevation = 24.dp,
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
                    .padding(14.dp)
            ) {
            // Drawer Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Widget library",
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
                                    title = "Reset widget layout?",
                                    message = "This restores the default widget order and library."
                                ) { state.resetDefaultWidgets() }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = ZXSidePanelIcons.get("restart_alt"),
                                contentDescription = "Reset default layout",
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
                    shape = RoundedCornerShape(24.dp),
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
                        Icon(
                            imageVector = ZXSidePanelIcons.get("check_circle"),
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "All widgets active",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Drag any active widget here to store it.",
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = state.libraryWidgets,
                        key = { it }
                    ) { widgetId ->
                        val meta = state.widgetCatalog[widgetId] ?: return@items
                        val cardShape = RoundedCornerShape(24.dp)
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
                                            text = meta.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = scheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Drag to place or tap +",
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
                                            contentDescription = "Add to Game Space",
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
