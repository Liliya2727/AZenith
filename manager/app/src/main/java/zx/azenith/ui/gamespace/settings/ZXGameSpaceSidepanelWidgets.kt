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

package zx.azenith.ui.gamespace.settings

import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import zx.azenith.R
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.MediaBannerEditorDialog
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.gamespace.GameSpaceDialog
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.sidepanel.ZXSidePanelIcons
import zx.azenith.ui.subscreens.NetworkClockBannerPreviewCard
import zx.azenith.ui.util.AudioUtil
import zx.azenith.ui.util.KEY_SIDEPANEL_BANNER_IMAGE
import zx.azenith.ui.util.clearSidepanelBannerImage
import zx.azenith.ui.util.getBannerGradientAlpha
import zx.azenith.ui.util.getSidepanelBannerImage
import zx.azenith.ui.util.saveSidepanelBannerImage
import kotlin.math.abs

@Composable
internal fun SidepanelWidgetsSubPane(
    prefs: SharedPreferences,
    firstFocusRequester: FocusRequester,
    onFirstPositioned: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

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
    val itemGapPx = with(density) { 10.dp.toPx() }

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
        contract = ActivityResultContracts.PickVisualMedia()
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
                Toast.makeText(context, context.getString(R.string.str_max_video_size), Toast.LENGTH_SHORT).show()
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
                Toast.makeText(context, "Sidepanel banner updated", Toast.LENGTH_SHORT).show()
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
        AudioUtil.playOk(context)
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
        AudioUtil.playOk(context)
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
        columnScrollState = scrollState,
        onBack = { onBackClick(); true }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState, enabled = draggingWidgetId == null)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SidepanelSubTabHeader(
            title = "Widgets & Banner",
            subtitle = "${activeWidgets.size} active • ${if (customBannerUri != null) "Custom banner" else "Default banner"}",
            onBackClick = onBackClick
        )

        // Bento Card 1: Network & Clock Banner (3:1)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = scheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Network & Clock Banner",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "Separate from Manager banner",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }

                NetworkClockBannerPreviewCard(
                    bannerUri = customBannerUri,
                    gradientAlpha = gradientAlpha
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BentoPillActionButton(
                        icon = Icons.Rounded.PhotoLibrary,
                        label = if (customBannerUri != null) "Change Banner" else "Choose Banner",
                        containerColor = scheme.primaryContainer,
                        contentColor = scheme.onPrimaryContainer,
                        enabled = true,
                        onClick = {
                            AudioUtil.playOk(context)
                            mediaPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(firstFocusRequester)
                            .onGloballyPositioned { onFirstPositioned() }
                    )

                    BentoPillActionButton(
                        icon = Icons.Rounded.RestartAlt,
                        label = "Reset Banner",
                        containerColor = if (customBannerUri != null) scheme.errorContainer else scheme.surfaceContainerHigh,
                        contentColor = if (customBannerUri != null) scheme.onErrorContainer else scheme.onSurfaceVariant,
                        enabled = customBannerUri != null,
                        onClick = {
                            AudioUtil.playOk(context)
                            context.clearSidepanelBannerImage()
                            customBannerUri = null
                            Toast.makeText(context, "Sidepanel banner reset to default", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Bento Card 2: Active Widgets Order (Hold 3-bar handle to drag, tap to hide)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = scheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Active Widgets (${activeWidgets.size})",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "Hold the 3-bar handle to drag & reorder, or tap to hide",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.errorContainer.copy(alpha = 0.85f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .gamepadFocusOutline(RoundedCornerShape(12.dp))
                            .clickable {
                                AudioUtil.playOk(context)
                                showResetDialog = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = "Reset order",
                                tint = scheme.onErrorContainer,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Reset",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onErrorContainer
                            )
                        }
                    }
                }

                if (activeWidgets.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainerHigh.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No active widgets. Add widgets from the hidden list below or tap Reset.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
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
                                label = "BentoWidgetDragScale"
                            )
                            val itemElevation by animateDpAsState(
                                targetValue = if (isDragging) 10.dp else 0.dp,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                label = "BentoWidgetDragElevation"
                            )
                            val rowBg by animateColorAsState(
                                targetValue = when {
                                    isDragging -> scheme.surfaceContainerHighest
                                    isPressing -> scheme.surfaceContainerHigh
                                    else -> scheme.surfaceContainerHigh.copy(alpha = 0.72f)
                                },
                                animationSpec = tween(180),
                                label = "BentoWidgetDragBg"
                            )
                            val borderColor by animateColorAsState(
                                targetValue = when {
                                    isDragging -> scheme.primary.copy(alpha = 0.7f)
                                    isPressing -> scheme.outlineVariant.copy(alpha = 0.6f)
                                    else -> Color.Transparent
                                },
                                animationSpec = tween(180),
                                label = "BentoWidgetDragBorder"
                            )

                            val settleY = settleOffsets[widgetId]?.value ?: 0f

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = rowBg,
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
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(11.dp),
                                        color = if (isDragging) scheme.primary else scheme.primaryContainer,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = ZXSidePanelIcons.get(meta.icon),
                                                contentDescription = meta.title,
                                                tint = if (isDragging) scheme.onPrimary else scheme.onPrimaryContainer,
                                                modifier = Modifier.size(18.dp)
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
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = scheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = scheme.surfaceContainerLowest
                                            ) {
                                                Text(
                                                    text = "#${index + 1}",
                                                    style = MaterialTheme.typography.labelSmall,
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
                                        val handleShape = RoundedCornerShape(12.dp)
                                        Surface(
                                            shape = handleShape,
                                            color = if (isDragging || isPressing) {
                                                scheme.primaryContainer.copy(alpha = 0.85f)
                                            } else {
                                                scheme.surfaceContainerHighest.copy(alpha = 0.7f)
                                            },
                                            modifier = Modifier
                                                .size(38.dp)
                                                .gamepadFocusOutline(
                                                    shape = handleShape,
                                                    onActivate = {
                                                        AudioUtil.playOk(context)
                                                        openMenuWidgetId = widgetId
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
                                                                        AudioUtil.playOk(context)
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
                                                                                val step = (rowHeights[nextId] ?: 140f) + itemGapPx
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
                                                                                val step = (rowHeights[prevId] ?: 140f) + itemGapPx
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
                                                    modifier = Modifier.size(20.dp)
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

        // Bento Card 3: Hidden Widgets (Library)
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
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = scheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column {
                        Text(
                            text = "Hidden Widgets (${libraryWidgets.size})",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "Add widgets back to the sidepanel dashboard",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }

                    libraryWidgets.forEach { widgetId ->
                        val meta = catalog[widgetId] ?: return@forEach
                        key(widgetId) {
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
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = scheme.surfaceContainerHigh.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(11.dp),
                                            color = scheme.surfaceContainerHighest,
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = ZXSidePanelIcons.get(meta.icon),
                                                    contentDescription = meta.title,
                                                    tint = scheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = meta.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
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

                                        BentoIconCircleButton(
                                            icon = Icons.Rounded.Add,
                                            contentDescription = "Add widget",
                                            enabled = true,
                                            containerColor = scheme.primaryContainer,
                                            contentColor = scheme.onPrimaryContainer,
                                            onClick = { addWidget(widgetId) }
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

    GameSpaceDialog(
        visible = showResetDialog,
        overlayTag = "SidepanelWidgetsReset",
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
                    Toast.makeText(context, "Widget order restored to default", Toast.LENGTH_SHORT).show()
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
private fun BentoPillActionButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = modifier
            .height(42.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(14.dp))
            .then(if (enabled) Modifier.gamepadFocusOutline(RoundedCornerShape(14.dp)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BentoIconCircleButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier
            .size(32.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(CircleShape)
            .then(if (enabled) Modifier.gamepadFocusOutline(CircleShape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}
