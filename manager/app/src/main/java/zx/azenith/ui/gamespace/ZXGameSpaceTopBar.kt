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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package zx.azenith.ui.gamespace

import android.util.Log
import android.view.KeyEvent
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import zx.azenith.ui.component.RegisterGamepadActions
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import zx.azenith.ui.util.AudioUtil
import zx.azenith.ui.util.tapHaptic
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import zx.azenith.R
import zx.azenith.ui.component.Android16BatteryIcon
import zx.azenith.ui.component.AppIconImage
import zx.azenith.ui.component.GamepadL2Badge
import zx.azenith.ui.component.GamepadR2Badge
import zx.azenith.ui.component.GamepadSelectBadge
import zx.azenith.ui.component.GamepadShoulderHint
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.component.gamepadKeyWatch
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import zx.azenith.ui.viewmodel.ApplistViewmodel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import zx.azenith.ui.util.BgmManager

private const val SEARCH_RESULT_CAP = 6

/**
 * ZXGameSpace top navigation bar: "Games | System" on the left; Search, Settings, Profile Avatar with live
 * status dot, Exit, and Clock on the right.
 */
@Composable
internal fun ZXGameSpaceTopBar(
    selectedCategory: TopCategory,
    clock: String,
    battery: BatteryState,
    isHomeLogoGone: Boolean = false,
    onSelectCategory: (TopCategory) -> Unit,
    searchOpen: Boolean = false,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    onSearchClose: () -> Unit = {},
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onAvatarClick: () -> Unit,
    onStatusClick: () -> Unit = {},
    isNowPlayingOpen: Boolean = false,
    onNowPlayingClick: () -> Unit = {},
    onNowPlayingAnchor: (Rect) -> Unit = {},
    onLogoClick: (() -> Unit)? = null,
    onExit: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val bgmEnabled by BgmManager.isEnabled.collectAsStateWithLifecycle()
    val bgmNowPlayingEnabled by BgmManager.isNowPlayingEnabled.collectAsStateWithLifecycle()
    val bgmCurrentTrack by BgmManager.currentTrack.collectAsStateWithLifecycle()
    val hasNowPlaying = bgmEnabled && bgmNowPlayingEnabled && bgmCurrentTrack != null

    var tabsWidthPx by remember { mutableFloatStateOf(0f) }
    var cachedLogoWidthPx by remember { mutableFloatStateOf(0f) }
    var cachedHintWidthPx by remember { mutableFloatStateOf(0f) }
    var cachedCapsuleWidthPx by remember { mutableFloatStateOf(0f) }

    var searchMorphedBack by remember { mutableStateOf(!searchOpen) }

    val searchWidth by animateDpAsState(
        targetValue = if (searchOpen) 268.dp else 38.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "SearchBarWidth",
        finishedListener = { finalWidth ->
            if (finalWidth <= 40.dp && !searchOpen) {
                searchMorphedBack = true
            }
        }
    )

    LaunchedEffect(searchOpen) {
        if (searchOpen) {
            searchMorphedBack = false
        }
    }

    val searchBg by animateColorAsState(
        targetValue = if (searchOpen) {
            scheme.surfaceContainerHighest
        } else {
            scheme.surfaceContainerHigh
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "SearchBarBg"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        val totalBarWidthDp = maxWidth
        val tabsWidthDp = if (tabsWidthPx > 0f) with(density) { tabsWidthPx.toDp() } else 168.dp
        val logoWidthDp = if (cachedLogoWidthPx > 0f) with(density) { cachedLogoWidthPx.toDp() } else 144.dp
        val hintWidthDp = if (cachedHintWidthPx > 0f) with(density) { cachedHintWidthPx.toDp() } else 184.dp
        val capsuleWidthDp = if (cachedCapsuleWidthPx > 0f) with(density) { cachedCapsuleWidthPx.toDp() } else 132.dp

        val leftSegmentFullWidthDp = tabsWidthDp + 12.dp + logoWidthDp
        val rightSegmentExpandedWidthDp = 268.dp + 8.dp + 38.dp + 8.dp + capsuleWidthDp
        val totalNeededWidthDp = leftSegmentFullWidthDp + 20.dp + rightSegmentExpandedWidthDp
        val wouldOverlap = totalBarWidthDp < totalNeededWidthDp

        val isSearchExpandingOrOpen = searchOpen || (!searchMorphedBack && searchWidth > 38.5.dp)
        val shouldCollapseForSearch = wouldOverlap && isSearchExpandingOrOpen
        val showLogo = isHomeLogoGone && !shouldCollapseForSearch

        val baseLeftWidthDp = tabsWidthDp + (if (showLogo) 12.dp + logoWidthDp else 0.dp)
        val rightSegmentCurrentWidthDp = searchWidth + 8.dp + 38.dp + 8.dp + capsuleWidthDp + (if (hasNowPlaying) 46.dp else 0.dp)
        val availableForHintDp = totalBarWidthDp - (baseLeftWidthDp + 12.dp + 16.dp + rightSegmentCurrentWidthDp)
        val canFitHintBar = !isSearchExpandingOrOpen && (availableForHintDp >= hintWidthDp)
        val isHintShowing = GameSpaceHintState.isVisible && canFitHintBar

        val activeLeftWidthDp = baseLeftWidthDp + (if (isHintShowing) 12.dp + hintWidthDp else 0.dp)
        val availableForNowPlaying = totalBarWidthDp - (activeLeftWidthDp + 24.dp + searchWidth + 8.dp + 38.dp + 8.dp + capsuleWidthDp + 8.dp)
        val canExpandNowPlaying = hasNowPlaying && !searchOpen && (availableForNowPlaying >= 120.dp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Segment: Category Navigation Tabs, Scrolled Wordmark & Gamepad Hint Bar
            // Spacing is owned by each animated child so showing/hiding the wordmark
            // glides the hint bar continuously without a 12.dp layout-gap snap.
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                var tabBounds by remember { mutableStateOf(mapOf<TopCategory, Pair<Float, Float>>()) }
                val currentBounds = tabBounds[selectedCategory] ?: (0f to 0f)

                val animatedPillX by animateFloatAsState(
                    targetValue = currentBounds.first,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "TopBarPillX"
                )
                val animatedPillWidth by animateFloatAsState(
                    targetValue = currentBounds.second,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "TopBarPillWidth"
                )

                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.onGloballyPositioned { coords ->
                        if (coords.size.width > 0) tabsWidthPx = coords.size.width.toFloat()
                    }
                ) {
                if (animatedPillWidth > 0f) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.primaryContainer,
                        modifier = Modifier
                            .offset { IntOffset(animatedPillX.roundToInt(), 0) }
                            .width(with(density) { animatedPillWidth.toDp() })
                            .height(36.dp)
                    ) {}
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GamepadShoulderHint(left = true, size = 24.dp)
                    TopCategory.entries.forEach { tab ->
                        val selected = tab == selectedCategory
                        val shape = RoundedCornerShape(14.dp)
                        Surface(
                            shape = shape,
                            color = Color.Transparent,
                            contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier
                                .clip(shape)
                                .onGloballyPositioned { coordinates ->
                                    val parentX = coordinates.positionInParent().x
                                    val width = coordinates.size.width.toFloat()
                                    if (tabBounds[tab]?.first != parentX || tabBounds[tab]?.second != width) {
                                        tabBounds = tabBounds + (tab to (parentX to width))
                                    }
                                }
                                // Top bar is 100% touch-only. Use a raw tap detector instead
                                // of clickable so Compose never creates a focusable node here
                                // at all — category switching is L1/R1 on the pad.
                                .pointerInput(tab) {
                                    detectTapGestures {
                                        if (searchOpen) onSearchClose()
                                        AudioUtil.playOk(context)
                                        onSelectCategory(tab)
                                    }
                                }
                                .focusProperties { canFocus = false }
                        ) {
                            Text(
                                text = stringResource(tab.labelRes),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    letterSpacing = 0.3.sp
                                ),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                            )
                        }
                    }
                    GamepadShoulderHint(left = false, size = 24.dp)
                }
            }

            AnimatedVisibility(
                visible = showLogo,
                enter = fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()) +
                        slideInHorizontally(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            initialOffsetX = { -it / 3 }
                        ) +
                        expandHorizontally(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            expandFrom = Alignment.Start
                        ),
                exit = fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()) +
                       slideOutHorizontally(
                           animationSpec = spring(
                               dampingRatio = Spring.DampingRatioNoBouncy,
                               stiffness = Spring.StiffnessMedium
                           ),
                           targetOffsetX = { -it / 3 }
                       ) +
                       shrinkHorizontally(
                           animationSpec = spring(
                               dampingRatio = Spring.DampingRatioNoBouncy,
                               stiffness = Spring.StiffnessMedium
                           ),
                           shrinkTowards = Alignment.Start
                       )
            ) {
                Row(
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            if (coords.size.width > 0) cachedLogoWidthPx = coords.size.width.toFloat()
                        }
                        .clip(RoundedCornerShape(12.dp))
                        .then(
                            if (onLogoClick != null) {
                                // Tap via pointerInput so no focusable node is created.
                                Modifier.pointerInput(onLogoClick) {
                                    detectTapGestures { onLogoClick() }
                                }
                            } else {
                                Modifier
                            }
                        )
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .height(16.dp)
                            .clip(CircleShape)
                            .background(scheme.outlineVariant.copy(alpha = 0.45f))
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.3).sp
                        ),
                        color = scheme.onSurface,
                        maxLines = 1
                    )
                    Surface(
                        shape = CircleShape,
                        color = scheme.primaryContainer
                    ) {
                        Text(
                            text = "GAME SPACE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = scheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            GameSpaceHintBar(
                isLogoVisible = showLogo,
                canFitInTopBar = canFitHintBar,
                onWidthMeasured = { widthPx ->
                    cachedHintWidthPx = widthPx.toFloat()
                }
            )
        }

        Spacer(Modifier.weight(1f))

        // Right Segment: Morphing Search Bar, Control Actions & Unified Status Capsule
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val searchRequester = remember { FocusRequester() }
            val keyboardController = LocalSoftwareKeyboardController.current
            val isGamepadLast = GameSpaceInputSource.isGamepadLast

            LaunchedEffect(searchOpen, isGamepadLast) {
                if (searchOpen) {
                    if (!isGamepadLast) {
                        var focused = false
                        repeat(10) {
                            withFrameNanos { }
                            if (runCatching { searchRequester.requestFocus() }.getOrDefault(false)) {
                                focused = true
                                return@repeat
                            }
                        }
                        keyboardController?.show()
                        Log.d("PAD", "gs search ime=show source=${GameSpaceInputSource.lastSource} focused=$focused")
                    } else {
                        keyboardController?.hide()
                        Log.d("PAD", "gs search ime=hide source=${GameSpaceInputSource.lastSource}")
                    }
                } else {
                    keyboardController?.hide()
                }
            }

            GamepadSelectBadge(size = 22.dp) {
            Surface(
                shape = CircleShape,
                color = searchBg,
                contentColor = scheme.onSurfaceVariant,
                modifier = Modifier
                    .width(searchWidth)
                    .height(38.dp)
                    .clip(CircleShape)
                    .then(
                        if (!searchOpen) {
                            // Collapsed search pill: tap via pointerInput so it never
                            // becomes a focus target at all.
                            Modifier.pointerInput(onSearchClick) {
                                detectTapGestures { onSearchClick() }
                            }
                        } else {
                            // Open search keeps its TextField focusable for typing.
                            Modifier
                        }
                    )
            ) {
                if (searchOpen) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 12.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        val searchFieldState = rememberTextFieldState(initialText = searchQuery)
                        val latestSearchQuery by rememberUpdatedState(searchQuery)
                        val latestOnSearchQueryChange by rememberUpdatedState(onSearchQueryChange)
                        LaunchedEffect(searchQuery) {
                            if (searchFieldState.text.toString() != searchQuery) {
                                searchFieldState.setTextAndPlaceCursorAtEnd(searchQuery)
                            }
                        }
                        LaunchedEffect(searchFieldState) {
                            snapshotFlow { searchFieldState.text.toString() }.collect { text ->
                                if (text != latestSearchQuery) latestOnSearchQueryChange(text)
                            }
                        }
                        BasicTextField(
                            state = searchFieldState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = scheme.onSurface,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(scheme.primary),
                            modifier = Modifier
                                .weight(1f)
                                .focusProperties {
                                    // Keep the text field out of gamepad D-pad focus search while
                                    // the gamepad is active so D-pad stays on the result cards,
                                    // but allow focus whenever touch/keyboard is the active source.
                                    canFocus = !isGamepadLast
                                }
                                .focusRequester(searchRequester)
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused && !GameSpaceInputSource.isGamepadLast) {
                                        keyboardController?.show()
                                    }
                                },
                            decorator = { innerTextField ->
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.search_apps),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    innerTextField()
                                }
                            }
                        )
                        if (searchQuery.isNotEmpty()) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Transparent,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .pointerInput(Unit) {
                                        detectTapGestures { onSearchQueryChange("") }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear",
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .pointerInput(Unit) {
                                    detectTapGestures {
                                        AudioUtil.playCancel(context)
                                        onSearchClose()
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.gamespace_search_close),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.search_apps),
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            }

            TopBarIconButton(
                icon = Icons.Rounded.PowerSettingsNew,
                contentDescription = stringResource(R.string.gamespace_exit_title),
                tint = scheme.error,
                onClick = {
                    if (searchOpen) onSearchClose()
                    onExit()
                },
                gamepadFocusable = false
            )

            // Material 3 Expressive Unified System Status Capsule (Clock & Battery) and Now Playing
            val capsuleNudgeX = remember { Animatable(0f) }

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                GamepadR2Badge(size = 22.dp) {
                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = capsuleNudgeX.value
                        }
                        .onGloballyPositioned { coords ->
                            if (coords.size.width > 0) cachedCapsuleWidthPx = coords.size.width.toFloat()
                        }
                        .height(38.dp)
                        .clip(CircleShape)
                        // Clock/battery chip: tap via pointerInput so it never
                        // becomes a focus target at all.
                        .pointerInput(onStatusClick) {
                            detectTapGestures {
                                if (searchOpen) onSearchClose()
                                onStatusClick()
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = clock,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.2.sp
                            ),
                            color = scheme.onSurface
                        )

                        Box(
                            modifier = Modifier
                                .size(3.5.dp)
                                .clip(CircleShape)
                                .background(scheme.outlineVariant.copy(alpha = 0.7f))
                        )

                        Android16BatteryIcon(
                            level = battery.level,
                            isCharging = battery.isCharging,
                            modifier = Modifier.semantics {
                                contentDescription = "Battery ${battery.level}%${if (battery.isCharging) ", Charging" else ""}"
                            }
                        )

                        val tempC = battery.temperatureC
                        if (tempC != null) {
                            Box(
                                modifier = Modifier
                                    .size(3.5.dp)
                                    .clip(CircleShape)
                                    .background(scheme.outlineVariant.copy(alpha = 0.7f))
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                val tempColor = when {
                                    tempC >= 45f -> scheme.error
                                    tempC >= 39f -> Color(0xFFFF9800)
                                    else -> scheme.onSurfaceVariant
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Thermostat,
                                    contentDescription = "Battery Temperature",
                                    tint = tempColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "${tempC.roundToInt()}°C",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = tempColor
                                )
                            }
                        }
                    }
                }
                }

                GamepadL2Badge(size = 22.dp) {
                NowPlayingDot(
                    visible = hasNowPlaying,
                    isPanelOpen = isNowPlayingOpen,
                    canExpand = canExpandNowPlaying,
                    onOpenPanel = onNowPlayingClick,
                    gamepadFocusable = false,
                    onPositioned = onNowPlayingAnchor,
                    onEmergenceImpulse = {
                        coroutineScope.launch {
                            capsuleNudgeX.snapTo(0f)
                            capsuleNudgeX.animateTo(
                                targetValue = 0f,
                                initialVelocity = with(density) { -160.dp.toPx() },
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        }
                    },
                    onMergeImpact = {
                        coroutineScope.launch {
                            capsuleNudgeX.snapTo(0f)
                            capsuleNudgeX.animateTo(
                                targetValue = 0f,
                                initialVelocity = with(density) { -130.dp.toPx() },
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        }
                    },
                    onCollapseImpulse = {
                        coroutineScope.launch {
                            capsuleNudgeX.snapTo(0f)
                            capsuleNudgeX.animateTo(
                                targetValue = 0f,
                                initialVelocity = with(density) { 130.dp.toPx() },
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        }
                    }
                )
                }
            }
        }
    }
}
}

@Composable
internal fun TopBarIconButton(
    icon: ImageVector,
    contentDescription: String?,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
    gamepadFocusable: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = scheme.surfaceContainerHigh,
        contentColor = tint,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .then(
                if (gamepadFocusable) {
                    Modifier
                        .gamepadFocusOutline(
                            shape = CircleShape,
                            register = true,
                            onActivate = onClick
                        )
                        .clickable(onClick = onClick)
                } else {
                    // Top-bar chrome: tap via pointerInput so it never becomes
                    // a focus target at all.
                    Modifier.pointerInput(onClick) {
                        detectTapGestures { onClick() }
                    }
                }
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Leave prompt for the power button: close the shell and stay on AZenith, or close both. Backing
 * out of the dialog leaves the two alone.
 *
 * A dialog is its own window, so it carries [gamepadKeyWatch] — the activity never sees its keys.
 */
@Composable
internal fun ZXGameSpaceExitDialog(
    onDismiss: () -> Unit,
    onExitShell: () -> Unit,
    onExitApp: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val defaultRequester = remember { FocusRequester() }
    val overlayToken = remember { Any() }

    androidx.compose.runtime.DisposableEffect(overlayToken) {
        GameSpaceOverlayState.acquire(overlayToken, "ExitDialog")
        onDispose {
            GameSpaceOverlayState.release(overlayToken)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BindGameSpaceDialogGamepad()
        LaunchedEffect(Unit) {
            for (attempt in 1..10) {
                withFrameNanos { }
                if (runCatching { defaultRequester.requestFocus() }.getOrDefault(false)) break
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(zx.azenith.ui.component.LocalGamepadFocusEnabled provides true) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            shadowElevation = 24.dp,
            modifier = Modifier
                .widthIn(min = 460.dp, max = 520.dp)
                .padding(20.dp)
                .tapHaptic()
                .gamepadKeyWatch()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BUTTON_B ||
                         event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ESCAPE)
                    ) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header Disc & Title
                Surface(
                    shape = CircleShape,
                    color = scheme.secondaryContainer,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = null,
                            tint = scheme.onSecondaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.gamespace_exit_title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(20.dp))

                // Action Cards Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Option 1: Return to AZenith
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = scheme.surfaceContainerHighest,
                        modifier = Modifier
                            .weight(1f)
                            .height(130.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .focusRequester(defaultRequester)
                            .gamepadFocusOutline(
                                shape = RoundedCornerShape(20.dp),
                                register = true,
                                onActivate = {
                                    AudioUtil.playOk(context)
                                    onExitShell()
                                }
                            )
                            .clickable(onClick = {
                                AudioUtil.playOk(context)
                                onExitShell()
                            })
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.Start
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = scheme.primaryContainer,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = null,
                                        tint = scheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = stringResource(R.string.gamespace_exit_shell),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.gamespace_exit_shell_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Option 2: Quit AZenith Completely
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = scheme.errorContainer,
                        modifier = Modifier
                            .weight(1f)
                            .height(130.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .gamepadFocusOutline(
                                shape = RoundedCornerShape(20.dp),
                                register = true,
                                onActivate = {
                                    AudioUtil.playOk(context)
                                    onExitApp()
                                }
                            )
                            .clickable(onClick = {
                                AudioUtil.playOk(context)
                                onExitApp()
                            })
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.Start
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = scheme.errorContainer,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.PowerSettingsNew,
                                        contentDescription = null,
                                        tint = scheme.onErrorContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = stringResource(R.string.gamespace_exit_app),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.error
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.gamespace_exit_app_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onErrorContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                // Cancel Pill Button
                TextButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(percent = 50),
                    modifier = Modifier
                        .gamepadFocusOutline(
                            shape = RoundedCornerShape(percent = 50),
                            register = true,
                            onActivate = onDismiss
                        )
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.dialog_cancel),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        }
        }
    }
}

@Composable
internal fun ZXGameSpaceSearchOverlay(
    visible: Boolean,
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val motion = MaterialTheme.motionScheme

    GameSpacePopupContainer(
        visible = visible,
        name = "Search",
        modifier = modifier,
        seedFocusOnOpen = GameSpaceInputSource.isGamepadLast
    ) {
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.fillMaxSize(),
            enter = expandVertically(
                expandFrom = Alignment.Top,
                animationSpec = motion.defaultSpatialSpec()
            ) + scaleIn(
                initialScale = 0.90f,
                transformOrigin = TransformOrigin(0.85f, 0f),
                animationSpec = motion.defaultSpatialSpec()
            ) + fadeIn(animationSpec = motion.defaultEffectsSpec()),
            exit = shrinkVertically(
                shrinkTowards = Alignment.Top,
                animationSpec = motion.fastSpatialSpec()
            ) + scaleOut(
                targetScale = 0.92f,
                transformOrigin = TransformOrigin(0.85f, 0f),
                animationSpec = motion.fastSpatialSpec()
            ) + fadeOut(animationSpec = motion.fastEffectsSpec())
        ) {
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                content()
            }
        }
    }
}

@Composable
internal fun ZXGameSpaceSearchPane(
    query: String,
    apps: List<ApplistViewmodel.AppInfo>,
    onLaunch: (ApplistViewmodel.AppInfo) -> Unit,
    onOpenSettings: (ApplistViewmodel.AppInfo) -> Unit,
    onNavigateToSettingsTab: (SettingsSidebarTab) -> Unit,
    onClose: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val context = LocalContext.current
    var scopeFilter by remember { mutableStateOf(SearchScopeFilter.All) }
    var showAllApps by remember(query, scopeFilter) { mutableStateOf(false) }
    var showAllSettings by remember(query, scopeFilter) { mutableStateOf(false) }

    val resolvedSettings = remember(context) {
        SETTINGS_SEARCH_ITEMS.map { item ->
            val title = context.getString(item.titleRes)
            val summary = item.summaryRes?.let { context.getString(it) } ?: item.summaryText ?: ""
            ResolvedSettingItem(
                title = title,
                summary = summary,
                tab = item.tab,
                icon = item.icon
            )
        }
    }

    val matchedApps = remember(query, apps, scopeFilter) {
        val base = when (scopeFilter) {
            SearchScopeFilter.Games -> apps.filter { it.isRecommended || it.isEnabledInConfig }
            SearchScopeFilter.Tuned -> apps.filter { it.isEnabledInConfig }
            SearchScopeFilter.Settings -> emptyList()
            SearchScopeFilter.All -> apps
        }
        if (query.isBlank()) {
            base.sortedWith(
                compareByDescending<ApplistViewmodel.AppInfo> { it.isEnabledInConfig }
                    .thenByDescending { it.isRecommended }
                    .thenBy { it.label.lowercase() }
            )
        } else {
            base.filter {
                it.label.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }.sortedWith(
                compareByDescending<ApplistViewmodel.AppInfo> {
                    it.label.equals(query, ignoreCase = true)
                }.thenByDescending { it.label.startsWith(query, ignoreCase = true) }
                    .thenByDescending { it.isEnabledInConfig }
                    .thenBy { it.label.lowercase() }
            )
        }
    }

    val matchedSettings = remember(query, resolvedSettings, scopeFilter) {
        if (scopeFilter == SearchScopeFilter.Games || scopeFilter == SearchScopeFilter.Tuned) {
            emptyList()
        } else if (query.isBlank()) {
            resolvedSettings
        } else {
            resolvedSettings.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.summary.contains(query, ignoreCase = true)
            }
        }
    }

    val initialAppLimit = 4
    val initialSettingLimit = 4

    val displayedApps = remember(matchedApps, showAllApps, query) {
        if (query.isBlank() && !showAllApps) {
            matchedApps.take(initialAppLimit)
        } else {
            matchedApps
        }
    }

    val displayedSettings = remember(matchedSettings, showAllSettings, query) {
        if (query.isBlank() && !showAllSettings) {
            matchedSettings.take(initialSettingLimit)
        } else {
            matchedSettings
        }
    }

    val searchListState = rememberLazyListState()
    RegisterGamepadActions(
        enabled = true,
        scrollState = searchListState
    )

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainer,
        shadowElevation = 8.dp,
        tonalElevation = 4.dp,
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 4.dp, bottom = 14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header with Scope Filter Pills and Close Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp)
                ) {
                    items(SearchScopeFilter.entries) { filter ->
                        val selected = scopeFilter == filter
                        val selectFilter = {
                            Log.d("PAD", "gs search scopeFilter=$filter")
                            AudioUtil.playOk(context)
                            scopeFilter = filter
                        }
                        FilterChip(
                            selected = selected,
                            onClick = selectFilter,
                            label = {
                                Text(
                                    text = filter.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                )
                            },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = scheme.surfaceContainerHigh,
                                selectedContainerColor = scheme.secondaryContainer,
                                labelColor = scheme.onSurfaceVariant,
                                selectedLabelColor = scheme.onSecondaryContainer
                            ),
                            border = null,
                            modifier = Modifier.gamepadFocusOutline(
                                shape = CircleShape,
                                register = true,
                                onActivate = selectFilter
                            )
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHighest,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .focusProperties { canFocus = false }
                        .clickable(onClick = {
                            AudioUtil.playCancel(context)
                            onClose()
                        })
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.gamespace_search_close),
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Results Container
            LazyColumn(
                state = searchListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                // Empty search query state
                if (query.isNotBlank() && matchedApps.isEmpty() && matchedSettings.isEmpty()) {
                    item(key = "empty_search_state") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp)
                                .animateItem(
                                    fadeInSpec = motion.defaultEffectsSpec(),
                                    fadeOutSpec = motion.fastEffectsSpec(),
                                    placementSpec = motion.defaultSpatialSpec()
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = scheme.surfaceContainerHigh,
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.SearchOff,
                                        contentDescription = null,
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.gamespace_search_empty),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface
                            )
                            Text(
                                text = "\"$query\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Section 1: Games / Apps
                if (displayedApps.isNotEmpty()) {
                    item(key = "header_apps") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .animateItem(
                                    fadeInSpec = motion.defaultEffectsSpec(),
                                    fadeOutSpec = motion.fastEffectsSpec(),
                                    placementSpec = motion.defaultSpatialSpec()
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (query.isBlank()) "Recent & Tuned Apps" else "Apps & Games (${matchedApps.size})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = scheme.primary
                            )
                            if (query.isBlank() && matchedApps.size > initialAppLimit) {
                                Text(
                                    text = if (showAllApps) "Showing all ${matchedApps.size}" else "Showing $initialAppLimit of ${matchedApps.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    val appChunks = displayedApps.chunked(2)
                    items(appChunks, key = { chunk -> "apps_" + chunk.joinToString { it.packageName } }) { rowApps ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = motion.defaultEffectsSpec(),
                                    fadeOutSpec = motion.fastEffectsSpec(),
                                    placementSpec = motion.defaultSpatialSpec()
                                ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowApps.forEach { app ->
                                val shape = RoundedCornerShape(18.dp)
                                val activateApp = {
                                    Log.d("PAD", "gs search launchApp=${app.packageName}")
                                    AudioUtil.playOk(context)
                                    onClose()
                                    onLaunch(app)
                                }
                                val tuneApp = {
                                    Log.d("PAD", "gs search tuneApp=${app.packageName}")
                                    AudioUtil.playOk(context)
                                    onClose()
                                    onOpenSettings(app)
                                }
                                Surface(
                                    shape = shape,
                                    color = scheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(72.dp)
                                        .gamepadFocusOutline(
                                            shape = shape,
                                            register = true,
                                            onActivate = activateApp
                                        )
                                        .clip(shape)
                                        .focusProperties { canFocus = false }
                                        .clickable(onClick = activateApp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        AppIconImage(
                                            app = app,
                                            size = 46.dp
                                        )

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = app.label,
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                                color = scheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (app.isEnabledInConfig) "Tuned by AZenith" else app.packageName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (app.isEnabledInConfig) scheme.primary else scheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Surface(
                                            shape = CircleShape,
                                            color = scheme.surfaceContainerHighest,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .gamepadFocusOutline(
                                                    shape = CircleShape,
                                                    register = true,
                                                    onActivate = tuneApp
                                                )
                                                .clip(CircleShape)
                                                .focusProperties { canFocus = false }
                                                .clickable(onClick = tuneApp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Tune,
                                                    contentDescription = "Tune",
                                                    tint = scheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (rowApps.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    // Show all / Show less toggle button for Apps when query is blank
                    if (query.isBlank() && matchedApps.size > initialAppLimit) {
                        item(key = "toggle_show_all_apps") {
                            val toggleAppsShape = RoundedCornerShape(16.dp)
                            val toggleApps = {
                                val next = !showAllApps
                                Log.d("PAD", "gs search showAllApps=$next")
                                AudioUtil.playOk(context)
                                showAllApps = next
                            }
                            Surface(
                                shape = toggleAppsShape,
                                color = scheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .animateItem(
                                        fadeInSpec = motion.defaultEffectsSpec(),
                                        fadeOutSpec = motion.fastEffectsSpec(),
                                        placementSpec = motion.defaultSpatialSpec()
                                    )
                                    .gamepadFocusOutline(
                                        shape = toggleAppsShape,
                                        register = true,
                                        onActivate = toggleApps
                                    )
                                    .clip(toggleAppsShape)
                                    .focusProperties { canFocus = false }
                                    .clickable(onClick = toggleApps)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (showAllApps) stringResource(R.string.gamespace_show_less)
                                               else "${stringResource(R.string.gamespace_show_all)} (${matchedApps.size})",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = scheme.primary
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        imageVector = if (showAllApps) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = scheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 2: Settings & Tweak Shortcuts
                if (displayedSettings.isNotEmpty()) {
                    item(key = "header_settings") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .animateItem(
                                    fadeInSpec = motion.defaultEffectsSpec(),
                                    fadeOutSpec = motion.fastEffectsSpec(),
                                    placementSpec = motion.defaultSpatialSpec()
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (query.isBlank()) "Quick Settings & Tweaks" else "Settings & Tweaks (${matchedSettings.size})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = scheme.secondary
                            )
                            if (query.isBlank() && matchedSettings.size > initialSettingLimit) {
                                Text(
                                    text = if (showAllSettings) "Showing all ${matchedSettings.size}" else "Showing $initialSettingLimit of ${matchedSettings.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    val settingChunks = displayedSettings.chunked(2)
                    items(settingChunks, key = { chunk -> "settings_" + chunk.joinToString { it.title } }) { rowSettings ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = motion.defaultEffectsSpec(),
                                    fadeOutSpec = motion.fastEffectsSpec(),
                                    placementSpec = motion.defaultSpatialSpec()
                                ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowSettings.forEach { setting ->
                                val shape = RoundedCornerShape(18.dp)
                                val activateSetting = {
                                    Log.d("PAD", "gs search openSetting=${setting.title} tab=${setting.tab}")
                                    AudioUtil.playOk(context)
                                    onNavigateToSettingsTab(setting.tab)
                                }
                                Surface(
                                    shape = shape,
                                    color = scheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(68.dp)
                                        .gamepadFocusOutline(
                                            shape = shape,
                                            register = true,
                                            onActivate = activateSetting
                                        )
                                        .clip(shape)
                                        .focusProperties { canFocus = false }
                                        .clickable(onClick = activateSetting)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = scheme.secondaryContainer,
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = setting.icon,
                                                    contentDescription = null,
                                                    tint = scheme.onSecondaryContainer,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = setting.title,
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = scheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (setting.summary.isNotBlank()) {
                                                Text(
                                                    text = setting.summary,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = scheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = scheme.primaryContainer
                                        ) {
                                            Text(
                                                text = stringResource(setting.tab.labelRes),
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = scheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            if (rowSettings.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    // Show all / Show less toggle button for Settings when query is blank
                    if (query.isBlank() && matchedSettings.size > initialSettingLimit) {
                        item(key = "toggle_show_all_settings") {
                            val toggleSettingsShape = RoundedCornerShape(16.dp)
                            val toggleSettings = {
                                val next = !showAllSettings
                                Log.d("PAD", "gs search showAllSettings=$next")
                                AudioUtil.playOk(context)
                                showAllSettings = next
                            }
                            Surface(
                                shape = toggleSettingsShape,
                                color = scheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .animateItem(
                                        fadeInSpec = motion.defaultEffectsSpec(),
                                        fadeOutSpec = motion.fastEffectsSpec(),
                                        placementSpec = motion.defaultSpatialSpec()
                                    )
                                    .gamepadFocusOutline(
                                        shape = toggleSettingsShape,
                                        register = true,
                                        onActivate = toggleSettings
                                    )
                                    .clip(toggleSettingsShape)
                                    .focusProperties { canFocus = false }
                                    .clickable(onClick = toggleSettings)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (showAllSettings) stringResource(R.string.gamespace_show_less)
                                               else "${stringResource(R.string.gamespace_show_all)} (${matchedSettings.size})",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = scheme.secondary
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        imageVector = if (showAllSettings) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = scheme.secondary,
                                        modifier = Modifier.size(20.dp)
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
