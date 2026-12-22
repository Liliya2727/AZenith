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

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material.icons.rounded.RestartAlt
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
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
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.sidepanel.ZXSidePanelIcons
import zx.azenith.ui.util.KEY_SIDEPANEL_BANNER_IMAGE
import zx.azenith.ui.util.clearSidepanelBannerImage
import zx.azenith.ui.util.getBannerGradientAlpha
import zx.azenith.ui.util.getSidepanelBannerImage
import zx.azenith.ui.util.saveSidepanelBannerImage
import kotlin.math.abs

@Composable
fun SidepanelWidgetsScreen(navController: NavController) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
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

    // Drag-to-reorder & press-down animation state
    var pressingWidgetId by remember { mutableStateOf<String?>(null) }
    var draggingWidgetId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var openMenuWidgetId by remember { mutableStateOf<String?>(null) }
    var hidingWidgetId by remember { mutableStateOf<String?>(null) }
    var addingWidgetId by remember { mutableStateOf<String?>(null) }
    val rowHeights = remember { mutableStateMapOf<String, Float>() }
    val settleOffsets = remember { mutableStateMapOf<String, Animatable<Float, AnimationVector1D>>() }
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

    val latestActive by rememberUpdatedState(activeWidgets)
    val latestLibrary by rememberUpdatedState(libraryWidgets)

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (draggingWidgetId != null) return@OnSharedPreferenceChangeListener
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
                    snackbarHostState.showSnackbar("Sidepanel banner updated")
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

    fun hideWidget(widgetId: String) {
        if (!latestActive.contains(widgetId) || hidingWidgetId != null) return
        hidingWidgetId = widgetId
        scope.launch {
            delay(200L)
            val nextActive = latestActive.filter { it != widgetId }
            val nextLibrary = if (latestLibrary.contains(widgetId)) latestLibrary else latestLibrary + widgetId
            updateLayout(nextActive, nextLibrary)
            hidingWidgetId = null
        }
    }

    fun addWidget(widgetId: String) {
        if (latestActive.contains(widgetId) || addingWidgetId != null) return
        addingWidgetId = widgetId
        scope.launch {
            delay(190L)
            val nextActive = latestActive + widgetId
            val nextLibrary = latestLibrary.filter { it != widgetId }
            updateLayout(nextActive, nextLibrary)
            addingWidgetId = null
        }
    }

    RegisterGamepadActions(
        enabled = !showResetDialog && pendingEditorUri == null && openMenuWidgetId == null,
        onBack = { navController.safePopBackStack(); true },
        scrollState = listState
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AboutTopAppBar(
                title = "Widgets & Banner",
                onBack = { navController.safePopBackStack() },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentColor = ScaffoldContentColor(),
        containerColor = ScaffoldContainerColor(scheme.surface)
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            userScrollEnabled = draggingWidgetId == null,
            modifier = Modifier
                .fillMaxSize()
                .hazePageSource()
                .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_widgets"),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "banner_section") {
                ExpressiveList(
                    title = "Network & Clock Banner",
                    content = listOf(
                        {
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
                                    text = "Custom sidepanel banner is stored separately from the Manager header banner.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        },
                        {
                            ExpressiveListItem(
                                onClick = {
                                    mediaPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                },
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.PhotoLibrary,
                                        contentDescription = "Choose Custom Banner"
                                    )
                                },
                                headlineContent = { Text("Choose Custom Banner") },
                                supportingContent = {
                                    Text(
                                        if (customBannerUri != null) "Replace custom image, GIF or video"
                                        else "Pick an image, GIF or video"
                                    )
                                }
                            )
                        },
                        {
                            ExpressiveListItem(
                                onClick = {
                                    context.clearSidepanelBannerImage()
                                    customBannerUri = null
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Sidepanel banner reset to default")
                                    }
                                },
                                enabled = customBannerUri != null,
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.RestartAlt,
                                        contentDescription = "Reset Banner",
                                        contentColor = if (customBannerUri != null) scheme.error else scheme.onSurfaceVariant
                                    )
                                },
                                headlineContent = {
                                    Text(
                                        text = "Reset Banner to Default",
                                        color = if (customBannerUri != null) scheme.error else scheme.onSurfaceVariant
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        if (customBannerUri != null) "Revert to the built-in default banner"
                                        else "Already using the default banner"
                                    )
                                }
                            )
                        }
                    )
                )
            }

            item(key = "active_widgets_section") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Column(modifier = Modifier.padding(start = 16.dp, bottom = 4.dp)) {
                        Text(
                            text = "Active Widgets (${activeWidgets.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.primary
                        )
                        Text(
                            text = "Hold the 3-bar handle to drag & reorder, or tap to hide",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }

                    if (activeWidgets.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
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
                                    text = "No active widgets",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface
                                )
                                Text(
                                    text = "Add widgets from the hidden list below or reset to defaults.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            activeWidgets.forEachIndexed { index, widgetId ->
                                val meta = catalog[widgetId] ?: return@forEachIndexed
                                key(widgetId) {
                                    AnimatedVisibility(
                                        visible = hidingWidgetId != widgetId,
                                        exit = fadeOut(tween(180)) +
                                            shrinkVertically(
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMediumLow
                                                )
                                            ) +
                                            scaleOut(targetScale = 0.94f, animationSpec = tween(180))
                                    ) {
                                    val isDragging = draggingWidgetId == widgetId
                                    val isPressing = pressingWidgetId == widgetId && !isDragging

                                    val itemScale by animateFloatAsState(
                                        targetValue = when {
                                            isPressing -> 0.965f
                                            isDragging -> 1.02f
                                            else -> 1f
                                        },
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        ),
                                        label = "M3WidgetDragScale"
                                    )
                                    val itemElevation by animateDpAsState(
                                        targetValue = if (isDragging) 10.dp else 0.dp,
                                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        label = "M3WidgetDragElevation"
                                    )
                                    val containerColor by animateColorAsState(
                                        targetValue = when {
                                            isDragging -> scheme.surfaceContainerHighest
                                            isPressing -> scheme.surfaceContainer
                                            else -> scheme.surfaceContainerLow
                                        },
                                        animationSpec = tween(180),
                                        label = "M3WidgetDragBg"
                                    )
                                    val borderColor by animateColorAsState(
                                        targetValue = when {
                                            isDragging -> scheme.primary.copy(alpha = 0.65f)
                                            isPressing -> scheme.outlineVariant.copy(alpha = 0.55f)
                                            else -> Color.Transparent
                                        },
                                        animationSpec = tween(180),
                                        label = "M3WidgetDragBorder"
                                    )

                                    val isFirst = index == 0
                                    val isLast = index == activeWidgets.lastIndex
                                    val topCorner by animateDpAsState(
                                        targetValue = when {
                                            isDragging -> 18.dp
                                            isFirst -> 22.dp
                                            else -> 6.dp
                                        },
                                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        label = "M3WidgetTopCorner"
                                    )
                                    val bottomCorner by animateDpAsState(
                                        targetValue = when {
                                            isDragging -> 18.dp
                                            isLast -> 22.dp
                                            else -> 6.dp
                                        },
                                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        label = "M3WidgetBottomCorner"
                                    )
                                    val cardShape = RoundedCornerShape(
                                        topStart = topCorner,
                                        topEnd = topCorner,
                                        bottomStart = bottomCorner,
                                        bottomEnd = bottomCorner
                                    )
                                    val settleY = settleOffsets[widgetId]?.value ?: 0f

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
                                                scaleX = itemScale
                                                scaleY = itemScale
                                                translationY = if (isDragging) dragOffsetY else settleY
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (isDragging) scheme.primary else scheme.primaryContainer,
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = ZXSidePanelIcons.get(meta.icon),
                                                        contentDescription = meta.title,
                                                        tint = if (isDragging) scheme.onPrimary else scheme.onPrimaryContainer,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }

                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = meta.title,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = scheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = scheme.surfaceContainerHighest
                                                    ) {
                                                        Text(
                                                            text = "#${index + 1}",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                            color = scheme.onSurfaceVariant,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = meta.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = scheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            Box(contentAlignment = Alignment.Center) {
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (isDragging || isPressing) {
                                                        scheme.primaryContainer.copy(alpha = 0.85f)
                                                    } else {
                                                        Color.Transparent
                                                    },
                                                    modifier = Modifier
                                                        .size(42.dp)
                                                        .clip(RoundedCornerShape(12.dp))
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
                                                                                openMenuWidgetId = widgetId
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
                                                            imageVector = Icons.Rounded.Reorder,
                                                            contentDescription = "Hold to reorder, tap to hide",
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
                                                        text = { Text("Hide widget") },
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
            }

            item(key = "library_widgets_section") {
                AnimatedVisibility(
                    visible = libraryWidgets.isNotEmpty(),
                    enter = fadeIn(tween(220)) + expandVertically(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ),
                    exit = fadeOut(tween(180)) + shrinkVertically(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                ) {
                    ExpressiveList(
                        title = "Hidden Widgets (${libraryWidgets.size})",
                        content = libraryWidgets.map { widgetId ->
                            {
                                val meta = catalog[widgetId]
                                if (meta != null) {
                                    AnimatedVisibility(
                                        visible = addingWidgetId != widgetId,
                                        exit = fadeOut(tween(170)) +
                                            shrinkVertically(
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMediumLow
                                                )
                                            ) +
                                            scaleOut(targetScale = 0.94f, animationSpec = tween(170))
                                    ) {
                                    ExpressiveListItem(
                                        onClick = { addWidget(widgetId) },
                                        leadingContent = {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = scheme.surfaceContainerHighest,
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = ZXSidePanelIcons.get(meta.icon),
                                                        contentDescription = meta.title,
                                                        tint = scheme.onSurfaceVariant,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        },
                                        headlineContent = { Text(meta.title) },
                                        supportingContent = {
                                            Text(
                                                text = meta.subtitle,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingContent = {
                                            IconButton(
                                                onClick = { addWidget(widgetId) },
                                                modifier = Modifier.size(34.dp),
                                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                    containerColor = scheme.primaryContainer,
                                                    contentColor = scheme.onPrimaryContainer
                                                )
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = "Add widget",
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
                                    contentDescription = "Reset Widget Order",
                                    contentColor = scheme.error
                                )
                            },
                            headlineContent = {
                                Text(
                                    text = "Reset Widget Order",
                                    color = scheme.error
                                )
                            },
                            supportingContent = {
                                Text("Restore all widgets to their default order and visibility")
                            }
                        )
                    }
                )
            }
        }
    }

    AZenithDialog(
        visible = showResetDialog,
        onDismiss = { showResetDialog = false },
        spec = DialogSpec.Confirm
    ) {
        Text(
            text = "Reset Widget Order?",
            style = MaterialTheme.typography.titleLarge,
            color = scheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "All sidepanel widgets will be restored to their default order and visibility. Your custom banner will be kept.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = { showResetDialog = false }) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    layoutPair = ZXSidePanelConfigStore.resetWidgetLayout(prefs)
                    showResetDialog = false
                    scope.launch {
                        snackbarHostState.showSnackbar("Widget order restored to default")
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.error,
                    contentColor = scheme.onError
                )
            ) {
                Text("Reset")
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
            .clip(RoundedCornerShape(18.dp))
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
                    text = "Wi-Fi • Battery 85%",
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
