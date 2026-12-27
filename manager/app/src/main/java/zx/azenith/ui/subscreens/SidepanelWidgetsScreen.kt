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

package zx.azenith.ui.subscreens

import androidx.compose.ui.res.stringResource
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.net.Uri
import android.provider.OpenableColumns
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.navigation.NavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import zx.azenith.R
import zx.azenith.ui.component.AZenithDialog
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.LeadingIcon
import zx.azenith.ui.component.MediaBannerEditorDialog
import zx.azenith.ui.component.MediaBannerRenderer
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.RootAppDialog
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.sidepanel.ZXSidePanelIcons
import zx.azenith.ui.theme.azShape
import zx.azenith.ui.util.KEY_SIDEPANEL_BANNER_IMAGE
import zx.azenith.ui.util.clearSidepanelBannerImage
import zx.azenith.ui.util.getBannerGradientAlpha
import zx.azenith.ui.util.getSidepanelBannerImage
import zx.azenith.ui.util.saveSidepanelBannerImage
import kotlin.math.abs

private enum class WidgetDragRowState { Idle, Pressing, Dragging }

@Composable
fun SidepanelWidgetsScreen(navController: NavController) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val rightListState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }

    val catalog = remember { ZXSidePanelConfigStore.overviewWidgetCatalog() }
    var layoutPair by remember { mutableStateOf(ZXSidePanelConfigStore.loadWidgetLayout(prefs)) }
    val activeWidgets = layoutPair.first
    val libraryWidgets = layoutPair.second

    var customBannerUri by remember { mutableStateOf(context.getSidepanelBannerImage()) }
    val gradientAlpha = remember { context.getBannerGradientAlpha() }
    var pendingEditorUri by remember { mutableStateOf<Uri?>(null) }
    var showResetDialog by remember { mutableStateOf(false) }

    // Drag-to-reorder & gamepad reorder state
    var pressingWidgetId by remember { mutableStateOf<String?>(null) }
    var draggingWidgetId by remember { mutableStateOf<String?>(null) }
    var reorderingWidgetId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var openMenuWidgetId by remember { mutableStateOf<String?>(null) }
    val rowHeights = remember { mutableStateMapOf<String, Float>() }
    val settleOffsets = remember { mutableStateMapOf<String, Animatable<Float, AnimationVector1D>>() }
    val enterAnims = remember { mutableStateMapOf<String, Animatable<Float, AnimationVector1D>>() }
    val itemGapPx = with(density) { 4.dp.toPx() }

    fun animateShift(targetId: String, initialOffsetPx: Float) {
        val anim = settleOffsets.getOrPut(targetId) { Animatable(0f) }
        scope.launch {
            anim.snapTo(anim.value + initialOffsetPx)
            anim.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    fun animateEnter(targetId: String) {
        val anim = enterAnims.getOrPut(targetId) { Animatable(1f) }
        scope.launch {
            anim.snapTo(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    val latestActive by rememberUpdatedState(activeWidgets)
    val latestLibrary by rememberUpdatedState(libraryWidgets)

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (draggingWidgetId != null || reorderingWidgetId != null) return@OnSharedPreferenceChangeListener
            when (key) {
                ZXSidePanelConfigStore.PREF_ACTIVE_WIDGETS,
                ZXSidePanelConfigStore.PREF_LIBRARY_WIDGETS -> {
                    layoutPair = ZXSidePanelConfigStore.loadWidgetLayout(sp)
                }
                KEY_SIDEPANEL_BANNER_IMAGE -> {
                    customBannerUri = context.getSidepanelBannerImage()
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val mediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { sourceUri ->
            var sizeBytes = 0L
            context.contentResolver.query(sourceUri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex != -1) sizeBytes = cursor.getLong(sizeIndex)
                }
            }
            val maxSize = 150 * 1024 * 1024L
            if (sizeBytes > maxSize) {
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.str_max_video_size))
                }
                return@let
            }
            pendingEditorUri = sourceUri
        }
    }

    pendingEditorUri?.let { editUri ->
        MediaBannerEditorDialog(
            sourceUri = editUri,
            cropAspectRatio = 3f,
            onDismiss = { pendingEditorUri = null },
            onSaved = { savedUri ->
                context.saveSidepanelBannerImage(savedUri)
                customBannerUri = savedUri
                pendingEditorUri = null
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.sidepanel_banner_updated_toast))
                }
            }
        )
    }

    fun updateLayout(newActive: List<String>, newLibrary: List<String>, persist: Boolean = true) {
        layoutPair = newActive to newLibrary
        if (persist) {
            ZXSidePanelConfigStore.saveWidgetLayout(prefs, newActive, newLibrary)
        }
    }

    fun moveWidget(widgetId: String, delta: Int, persist: Boolean = true): Boolean {
        val list = latestActive
        val curIdx = list.indexOf(widgetId)
        val newIdx = curIdx + delta
        if (curIdx == -1 || newIdx !in list.indices || delta == 0) return false
        val displacedId = list[newIdx]
        val step = (rowHeights[displacedId] ?: 160f) + itemGapPx
        val mutable = list.toMutableList()
        mutable.add(newIdx, mutable.removeAt(curIdx))
        updateLayout(mutable, latestLibrary, persist = persist)
        animateShift(displacedId, if (delta > 0) step else -step)
        animateShift(widgetId, if (delta > 0) -step else step)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        return true
    }

    fun startGamepadReorder(widgetId: String) {
        if (!latestActive.contains(widgetId)) return
        openMenuWidgetId = null
        reorderingWidgetId = widgetId
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun finishGamepadReorder() {
        if (reorderingWidgetId == null) return
        ZXSidePanelConfigStore.saveWidgetLayout(prefs, latestActive, latestLibrary)
        reorderingWidgetId = null
    }

    fun hideWidget(widgetId: String) {
        if (reorderingWidgetId == widgetId) reorderingWidgetId = null
        val removedIdx = latestActive.indexOf(widgetId)
        if (removedIdx == -1) return
        val step = (rowHeights[widgetId] ?: 160f) + itemGapPx
        val belowIds = latestActive.drop(removedIdx + 1)
        val nextActive = latestActive.filter { it != widgetId }
        val nextLibrary = if (latestLibrary.contains(widgetId)) latestLibrary else latestLibrary + widgetId
        updateLayout(nextActive, nextLibrary)
        belowIds.forEach { animateShift(it, step) }
        animateEnter(widgetId)
    }

    fun addWidget(widgetId: String) {
        if (latestActive.contains(widgetId)) return
        val nextActive = latestActive + widgetId
        val nextLibrary = latestLibrary.filter { it != widgetId }
        updateLayout(nextActive, nextLibrary)
        animateEnter(widgetId)
    }

    RegisterGamepadActions(
        enabled = !showResetDialog && pendingEditorUri == null && openMenuWidgetId == null,
        onBack = {
            if (reorderingWidgetId != null) {
                finishGamepadReorder()
                true
            } else {
                navController.safePopBackStack()
                true
            }
        },
        scrollState = if (isLandscape) rightListState else listState
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AboutTopAppBar(
                title = stringResource(R.string.sidepanel_widgets_banner_title),
                onBack = { navController.safePopBackStack() },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentColor = ScaffoldContentColor(),
        containerColor = ScaffoldContainerColor(scheme.surface)
    ) { innerPadding ->
        val topPad = innerPadding.calculateTopPadding() + 8.dp
        val bottomPad = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        val bannerItem: LazyListScope.() -> Unit = {
            item(key = "banner_section") {
                ExpressiveList(
                    title = stringResource(R.string.sidepanel_network_clock_banner),
                    content = buildList {
                        add {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                NetworkClockBannerPreviewCard(
                                    bannerUri = customBannerUri,
                                    gradientAlpha = gradientAlpha
                                )
                                Text(
                                    text = stringResource(R.string.sidepanel_banner_separate_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                        add {
                            ExpressiveListItem(
                                onClick = {
                                    mediaPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                },
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.PhotoLibrary,
                                        contentDescription = stringResource(R.string.sidepanel_choose_custom_banner)
                                    )
                                },
                                headlineContent = { Text(stringResource(R.string.sidepanel_choose_custom_banner)) },
                                supportingContent = {
                                    Text(
                                        if (customBannerUri != null) stringResource(R.string.sidepanel_replace_banner_desc)
                                        else "Pick an image, GIF or video"
                                    )
                                }
                            )
                        }
                        if (customBannerUri != null) {
                            add {
                                ExpressiveListItem(
                                    onClick = {
                                        context.clearSidepanelBannerImage()
                                        customBannerUri = null
                                        scope.launch {
                                            snackbarHostState.showSnackbar(context.getString(R.string.sidepanel_banner_reset_toast))
                                        }
                                    },
                                    leadingContent = {
                                        LeadingIcon(
                                            icon = Icons.Rounded.RestartAlt,
                                            contentDescription = stringResource(R.string.sidepanel_reset_banner)
                                        )
                                    },
                                    headlineContent = { Text(stringResource(R.string.sidepanel_reset_banner_title)) },
                                    supportingContent = { Text(stringResource(R.string.sidepanel_reset_banner_desc)) }
                                )
                            }
                        }
                    }
                )
            }
        }

        val widgetsItems: LazyListScope.() -> Unit = {
            item(key = "active_widgets_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.sidepanel_active_widgets),
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.primary
                            )
                            AnimatedContent(
                                targetState = activeWidgets.size,
                                transitionSpec = {
                                    fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
                                },
                                label = "activeWidgetCount"
                            ) { count ->
                                Text(
                                    text = "($count)",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    color = scheme.primary
                                )
                            }
                        }
                        Text(
                            text = if (reorderingWidgetId != null) {
                                "Reordering — D-Pad Up/Down to move, A/B to done"
                            } else {
                                "Hold handle to drag, press X or tap handle to reorder/hide"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (reorderingWidgetId != null) scheme.primary else scheme.onSurfaceVariant
                        )
                    }

                    if (activeWidgets.isEmpty()) {
                        Surface(
                            shape = azShape(22.dp),
                            color = scheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.sidepanel_no_active_widgets),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.sidepanel_no_active_widgets_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            activeWidgets.forEachIndexed { index, widgetId ->
                                val meta = catalog[widgetId] ?: return@forEachIndexed
                                key(widgetId) {
                                    val isDragging = draggingWidgetId == widgetId || reorderingWidgetId == widgetId
                                    val isGamepadReordering = reorderingWidgetId == widgetId
                                    val isPressing = pressingWidgetId == widgetId && !isDragging
                                    val rowState = when {
                                        isDragging -> WidgetDragRowState.Dragging
                                        isPressing -> WidgetDragRowState.Pressing
                                        else -> WidgetDragRowState.Idle
                                    }

                                    // Single synchronized transition across scale, elevation, colors, and corners.
                                    val transition = updateTransition(
                                        targetState = rowState,
                                        label = "widgetRowState"
                                    )
                                    val itemScale by transition.animateFloat(
                                        transitionSpec = { motion.fastSpatialSpec() },
                                        label = "scale"
                                    ) { state ->
                                        when (state) {
                                            WidgetDragRowState.Pressing -> 0.97f
                                            WidgetDragRowState.Dragging -> 1.02f
                                            WidgetDragRowState.Idle -> 1f
                                        }
                                    }
                                    val itemElevation by transition.animateDp(
                                        transitionSpec = { motion.fastSpatialSpec() },
                                        label = "elevation"
                                    ) { state ->
                                        if (state == WidgetDragRowState.Dragging) 8.dp else 0.dp
                                    }
                                    val containerColor by transition.animateColor(
                                        transitionSpec = { motion.defaultEffectsSpec() },
                                        label = "containerColor"
                                    ) { state ->
                                        when (state) {
                                            WidgetDragRowState.Dragging -> scheme.surfaceContainerHighest
                                            WidgetDragRowState.Pressing -> scheme.surfaceContainer
                                            WidgetDragRowState.Idle -> scheme.surfaceContainerLow
                                        }
                                    }
                                    val borderColor by transition.animateColor(
                                        transitionSpec = { motion.defaultEffectsSpec() },
                                        label = "borderColor"
                                    ) { state ->
                                        when (state) {
                                            WidgetDragRowState.Dragging -> scheme.primary.copy(alpha = 0.72f)
                                            WidgetDragRowState.Pressing -> scheme.outlineVariant.copy(alpha = 0.55f)
                                            WidgetDragRowState.Idle -> Color.Transparent
                                        }
                                    }

                                    val isFirst = index == 0
                                    val isLast = index == activeWidgets.lastIndex
                                    val topCorner by transition.animateDp(
                                        transitionSpec = { motion.fastSpatialSpec() },
                                        label = "topCorner"
                                    ) { state ->
                                        when {
                                            state == WidgetDragRowState.Dragging -> 18.dp
                                            isFirst -> 22.dp
                                            else -> 6.dp
                                        }
                                    }
                                    val bottomCorner by transition.animateDp(
                                        transitionSpec = { motion.fastSpatialSpec() },
                                        label = "bottomCorner"
                                    ) { state ->
                                        when {
                                            state == WidgetDragRowState.Dragging -> 18.dp
                                            isLast -> 22.dp
                                            else -> 6.dp
                                        }
                                    }
                                    val cardShape = RoundedCornerShape(
                                        topStart = topCorner,
                                        topEnd = topCorner,
                                        bottomStart = bottomCorner,
                                        bottomEnd = bottomCorner
                                    )
                                    val settleY = settleOffsets[widgetId]?.value ?: 0f
                                    val enter = enterAnims[widgetId]?.value ?: 1f

                                    Surface(
                                        shape = cardShape,
                                        color = containerColor,
                                        shadowElevation = itemElevation,
                                        border = if (borderColor != Color.Transparent) BorderStroke(1.2.dp, borderColor) else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .zIndex(if (isDragging) 10f else if (abs(settleY) > 0.5f) 2f else 0f)
                                            .onGloballyPositioned { coords ->
                                                rowHeights[widgetId] = coords.size.height.toFloat()
                                            }
                                            .graphicsLayer {
                                                alpha = enter
                                                val s = itemScale * (0.94f + 0.06f * enter)
                                                scaleX = s
                                                scaleY = s
                                                translationY = (if (draggingWidgetId == widgetId) dragOffsetY else settleY) + (1f - enter) * 16f
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            LeadingIcon(
                                                icon = ZXSidePanelIcons.get(meta.icon),
                                                contentDescription = meta.localizedTitle(),
                                                containerColor = if (isDragging) scheme.primary else scheme.primaryContainer,
                                                contentColor = if (isDragging) scheme.onPrimary else scheme.onPrimaryContainer
                                            )

                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = meta.localizedTitle(),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = scheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "#${index + 1} · ${meta.localizedSubtitle()}",
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                                    color = scheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            Box(contentAlignment = Alignment.Center) {
                                                val handleShape = RoundedCornerShape(14.dp)
                                                Surface(
                                                    shape = handleShape,
                                                    color = if (isDragging || isPressing) {
                                                        scheme.primaryContainer.copy(alpha = 0.85f)
                                                    } else {
                                                        Color.Transparent
                                                    },
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .onPreviewKeyEvent { keyEvent ->
                                                            if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                            val code = keyEvent.nativeKeyEvent.keyCode
                                                            if (isGamepadReordering) {
                                                                when (code) {
                                                                    KeyEvent.KEYCODE_DPAD_UP -> {
                                                                        moveWidget(widgetId, -1, persist = false)
                                                                        true
                                                                    }
                                                                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                                        moveWidget(widgetId, 1, persist = false)
                                                                        true
                                                                    }
                                                                    KeyEvent.KEYCODE_BUTTON_A,
                                                                    KeyEvent.KEYCODE_DPAD_CENTER,
                                                                    KeyEvent.KEYCODE_ENTER,
                                                                    KeyEvent.KEYCODE_BUTTON_B,
                                                                    KeyEvent.KEYCODE_BACK -> {
                                                                        finishGamepadReorder()
                                                                        true
                                                                    }
                                                                    else -> false
                                                                }
                                                            } else if (code == KeyEvent.KEYCODE_BUTTON_X) {
                                                                startGamepadReorder(widgetId)
                                                                true
                                                            } else {
                                                                false
                                                            }
                                                        }
                                                        .gamepadFocusOutline(
                                                            shape = handleShape,
                                                            onActivate = {
                                                                if (isGamepadReordering) {
                                                                    finishGamepadReorder()
                                                                } else {
                                                                    openMenuWidgetId = widgetId
                                                                }
                                                            },
                                                            onHoldActivate = {
                                                                startGamepadReorder(widgetId)
                                                            }
                                                        )
                                                        .clip(handleShape)
                                                        .pointerInput(widgetId) {
                                                            awaitEachGesture {
                                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                                pressingWidgetId = widgetId
                                                                var dragStarted = false
                                                                var cancelledByScroll = false
                                                                val holdJob = scope.launch {
                                                                    delay(220L)
                                                                    if (pressingWidgetId == widgetId && !cancelledByScroll) {
                                                                        dragStarted = true
                                                                        reorderingWidgetId = null
                                                                        draggingWidgetId = widgetId
                                                                        dragOffsetY = 0f
                                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    }
                                                                }
                                                                try {
                                                                    while (true) {
                                                                        val event = awaitPointerEvent()
                                                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                                        if (!change.pressed) {
                                                                            if (!dragStarted && !cancelledByScroll) {
                                                                                if (reorderingWidgetId == widgetId) {
                                                                                    finishGamepadReorder()
                                                                                } else {
                                                                                    openMenuWidgetId = widgetId
                                                                                }
                                                                            }
                                                                            break
                                                                        }
                                                                        if (dragStarted) {
                                                                            val deltaY = change.positionChange().y
                                                                            if (deltaY != 0f) {
                                                                                change.consume()
                                                                                dragOffsetY += deltaY
                                                                                val list = latestActive
                                                                                val curIdx = list.indexOf(widgetId)
                                                                                if (curIdx != -1) {
                                                                                    if (dragOffsetY > 0f && curIdx < list.lastIndex) {
                                                                                        val nextId = list[curIdx + 1]
                                                                                        val step = (rowHeights[nextId] ?: 160f) + itemGapPx
                                                                                        if (dragOffsetY > step * 0.52f) {
                                                                                            val mutable = list.toMutableList()
                                                                                            mutable.add(curIdx + 1, mutable.removeAt(curIdx))
                                                                                            dragOffsetY -= step
                                                                                            updateLayout(mutable, latestLibrary, persist = false)
                                                                                            animateShift(nextId, step)
                                                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                                        }
                                                                                    } else if (dragOffsetY < 0f && curIdx > 0) {
                                                                                        val prevId = list[curIdx - 1]
                                                                                        val step = (rowHeights[prevId] ?: 160f) + itemGapPx
                                                                                        if (dragOffsetY < -step * 0.52f) {
                                                                                            val mutable = list.toMutableList()
                                                                                            mutable.add(curIdx - 1, mutable.removeAt(curIdx))
                                                                                            dragOffsetY += step
                                                                                            updateLayout(mutable, latestLibrary, persist = false)
                                                                                            animateShift(prevId, -step)
                                                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                                        }
                                                                                    }
                                                                                }
                                                                            }
                                                                        } else {
                                                                            val moved = abs(change.position.y - down.position.y) +
                                                                                abs(change.position.x - down.position.x)
                                                                            if (moved > viewConfiguration.touchSlop) {
                                                                                cancelledByScroll = true
                                                                                holdJob.cancel()
                                                                                if (pressingWidgetId == widgetId) pressingWidgetId = null
                                                                                break
                                                                            }
                                                                        }
                                                                    }
                                                                } finally {
                                                                    holdJob.cancel()
                                                                    val residual = dragOffsetY
                                                                    if (dragStarted) {
                                                                        ZXSidePanelConfigStore.saveWidgetLayout(prefs, latestActive, latestLibrary)
                                                                    }
                                                                    if (pressingWidgetId == widgetId) pressingWidgetId = null
                                                                    if (draggingWidgetId == widgetId) {
                                                                        draggingWidgetId = null
                                                                        dragOffsetY = 0f
                                                                    }
                                                                    if (dragStarted && abs(residual) > 0.5f) {
                                                                        animateShift(widgetId, residual)
                                                                    }
                                                                }
                                                            }
                                                        }
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = if (isGamepadReordering) Icons.Rounded.Check else Icons.Rounded.Reorder,
                                                            contentDescription = if (isGamepadReordering) stringResource(R.string.sidepanel_done_reordering) else stringResource(R.string.sidepanel_hold_to_reorder),
                                                            tint = if (isDragging) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                                            modifier = Modifier.size(22.dp)
                                                        )
                                                    }
                                                }

                                                DropdownMenu(
                                                    expanded = openMenuWidgetId == widgetId,
                                                    onDismissRequest = { openMenuWidgetId = null },
                                                    shape = RoundedCornerShape(16.dp),
                                                    containerColor = scheme.surfaceContainerHigh
                                                ) {
                                                    DropdownMenuItem(
                                                        text = { Text(stringResource(R.string.sidepanel_reorder)) },
                                                        leadingIcon = {
                                                            Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                                                        },
                                                        onClick = { startGamepadReorder(widgetId) }
                                                    )
                                                    if (index > 0) {
                                                        DropdownMenuItem(
                                                            text = { Text(stringResource(R.string.bgm_move_up)) },
                                                            leadingIcon = {
                                                                Icon(Icons.Rounded.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp))
                                                            },
                                                            onClick = {
                                                                openMenuWidgetId = null
                                                                moveWidget(widgetId, -1)
                                                            }
                                                        )
                                                    }
                                                    if (index < activeWidgets.lastIndex) {
                                                        DropdownMenuItem(
                                                            text = { Text(stringResource(R.string.bgm_move_down)) },
                                                            leadingIcon = {
                                                                Icon(Icons.Rounded.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp))
                                                            },
                                                            onClick = {
                                                                openMenuWidgetId = null
                                                                moveWidget(widgetId, 1)
                                                            }
                                                        )
                                                    }
                                                    DropdownMenuItem(
                                                        text = { Text(stringResource(R.string.sidepanel_hide_widget)) },
                                                        leadingIcon = {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Close,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        },
                                                        colors = MenuDefaults.itemColors(
                                                            textColor = scheme.error,
                                                            leadingIconColor = scheme.error
                                                        ),
                                                        onClick = {
                                                            openMenuWidgetId = null
                                                            hideWidget(widgetId)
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

            item(key = "library_widgets_section") {
                AnimatedVisibility(
                    visible = libraryWidgets.isNotEmpty(),
                    enter = fadeIn(tween(180)) + expandVertically(
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        clip = true
                    ),
                    exit = fadeOut(tween(150)) + shrinkVertically(
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                        clip = true
                    )
                ) {
                    ExpressiveList(
                        title = stringResource(R.string.sidepanel_hidden_widgets_count, libraryWidgets.size),
                        content = libraryWidgets.map { widgetId ->
                            {
                                val meta = catalog[widgetId]
                                if (meta != null) {
                                    val enter = enterAnims[widgetId]?.value ?: 1f
                                    Box(
                                        modifier = Modifier.graphicsLayer {
                                            alpha = enter
                                            val s = 0.94f + 0.06f * enter
                                            scaleX = s
                                            scaleY = s
                                            translationY = -(1f - enter) * 14f
                                        }
                                    ) {
                                        ExpressiveListItem(
                                            onClick = { addWidget(widgetId) },
                                            leadingContent = {
                                                LeadingIcon(
                                                    icon = ZXSidePanelIcons.get(meta.icon),
                                                    contentDescription = meta.localizedTitle(),
                                                    containerColor = scheme.surfaceContainerHighest,
                                                    contentColor = scheme.onSurfaceVariant
                                                )
                                            },
                                            headlineContent = { Text(meta.localizedTitle()) },
                                            supportingContent = {
                                                Text(
                                                    text = meta.localizedSubtitle(),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            trailingContent = {
                                                IconButton(
                                                    onClick = { addWidget(widgetId) },
                                                    modifier = Modifier.size(40.dp),
                                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                        containerColor = scheme.primaryContainer,
                                                        contentColor = scheme.onPrimaryContainer
                                                    )
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Add,
                                                        contentDescription = stringResource(R.string.sidepanel_add_widget),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
            }

            item(key = "reset_layout_section") {
                ExpressiveList(
                    content = listOf {
                        ExpressiveListItem(
                            onClick = { showResetDialog = true },
                            leadingContent = {
                                LeadingIcon(
                                    icon = Icons.Rounded.RestartAlt,
                                    contentDescription = stringResource(R.string.sidepanel_reset_widget_order)
                                )
                            },
                            headlineContent = { Text(stringResource(R.string.sidepanel_reset_widget_order)) },
                            supportingContent = {
                                Text(stringResource(R.string.sidepanel_reset_widget_order_desc))
                            }
                        )
                    }
                )
            }
        }

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxHeight()
                        .hazePageSource()
                        .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_widgets"),
                    contentPadding = PaddingValues(top = topPad, bottom = bottomPad),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    content = bannerItem
                )
                LazyColumn(
                    state = rightListState,
                    userScrollEnabled = draggingWidgetId == null && reorderingWidgetId == null,
                    modifier = Modifier
                        .weight(0.56f)
                        .fillMaxHeight()
                        .hazePageSource(),
                    contentPadding = PaddingValues(top = topPad, bottom = bottomPad),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    content = widgetsItems
                )
            }
        } else {
            LazyColumn(
                state = listState,
                userScrollEnabled = draggingWidgetId == null && reorderingWidgetId == null,
                modifier = Modifier
                    .fillMaxSize()
                    .hazePageSource()
                    .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_widgets"),
                contentPadding = PaddingValues(
                    top = topPad,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottomPad
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                bannerItem()
                widgetsItems()
            }
        }
    }

    RootAppDialog {
        AZenithDialog(
            visible = showResetDialog,
            onDismiss = { showResetDialog = false },
            spec = DialogSpec.Confirm
        ) {
            Text(
                text = stringResource(R.string.sidepanel_reset_widget_order_title),
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.sidepanel_reset_widget_order_dialog_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
            Spacer(Modifier.height(18.dp))
            val widgetOrderRestoredMsg = stringResource(R.string.sidepanel_widget_order_restored)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
                Button(
                    onClick = {
                        reorderingWidgetId = null
                        layoutPair = ZXSidePanelConfigStore.resetWidgetLayout(prefs)
                        showResetDialog = false
                        scope.launch {
                            snackbarHostState.showSnackbar(widgetOrderRestoredMsg)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.error,
                        contentColor = scheme.onError
                    )
                ) {
                    Text(stringResource(R.string.common_reset))
                }
            }
        }
    }
}

@Composable
internal fun NetworkClockBannerPreviewCard(
    bannerUri: String?,
    gradientAlpha: Float,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(3f)
            .clip(azShape(18.dp))
            .background(scheme.surfaceContainerLow)
    ) {
        val uiScale = (maxWidth.value / 280f).coerceIn(1f, 1.75f)

        Crossfade(
            targetState = bannerUri,
            animationSpec = tween(durationMillis = 400),
            label = "SidepanelPreviewBannerFade"
        ) { currentUri ->
            MediaBannerRenderer(
                uriString = currentUri,
                modifier = Modifier.fillMaxSize()
            )
        }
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
                .padding(
                    horizontal = (12f * uiScale).dp,
                    vertical = (9f * uiScale).dp
                ),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy((8f * uiScale).dp)
        ) {
            Surface(
                shape = RoundedCornerShape((11f * uiScale).dp),
                color = scheme.primaryContainer.copy(alpha = 0.92f),
                modifier = Modifier.size((32f * uiScale).dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("wifi"),
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size((16f * uiScale).dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((5f * uiScale).dp)
                ) {
                    Text(
                        text = "12:00",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = (14.5f * uiScale).sp,
                            lineHeight = (18f * uiScale).sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = scheme.onSurface
                    )
                    Surface(
                        shape = CircleShape,
                        color = scheme.primary.copy(alpha = 0.88f)
                    ) {
                        Text(
                            text = "18 ms",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = (9f * uiScale).sp,
                                lineHeight = (11f * uiScale).sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = scheme.onPrimary,
                            modifier = Modifier.padding(
                                horizontal = (5.5f * uiScale).dp,
                                vertical = (1.5f * uiScale).dp
                            )
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.sidepanel_preview_wifi_battery),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = (10f * uiScale).sp,
                        lineHeight = (13f * uiScale).sp
                    ),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy((2.5f * uiScale).dp)
            ) {
                Text(
                    text = "120",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = (22f * uiScale).sp,
                        lineHeight = (25f * uiScale).sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = scheme.primary,
                    maxLines = 1
                )
                Text(
                    text = "FPS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = (10.5f * uiScale).sp,
                        lineHeight = (13f * uiScale).sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = (3f * uiScale).dp)
                )
            }
        }
    }
}
