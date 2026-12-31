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

package zx.azenith.ui.gamespace

import android.net.Uri
import android.os.Build
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ripple
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.EnergySavingsLeaf
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OfflineBolt
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Token
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Water
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zx.azenith.ui.component.BlurCrossfadeText
import zx.azenith.ui.util.getGameWallpaperMode
import zx.azenith.ui.util.setGameWallpaperMode
import zx.azenith.ui.util.getGameWallpaperUri
import zx.azenith.ui.util.setGameWallpaperUri
import zx.azenith.ui.util.saveMediaDirectly
import zx.azenith.ui.util.TapHapticState
import zx.azenith.ui.util.AudioUtil
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import kotlin.math.absoluteValue
import kotlin.math.roundToInt
import zx.azenith.R
import zx.azenith.ipc.AZenithIpcClient
import zx.azenith.ui.component.AppIconImage
import zx.azenith.ui.component.MediaBannerRenderer
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.ZXDropDownMenu
import zx.azenith.ui.component.rememberZXDropDownState
import zx.azenith.ui.component.zxDropDownAnchor
import zx.azenith.ui.util.ConfigUtils
import zx.azenith.ui.util.RebootManager
import zx.azenith.ui.util.RootUtils
import zx.azenith.ui.viewmodel.AutoModeBus
import zx.azenith.ui.viewmodel.ApplistViewmodel
import zx.azenith.ui.util.getGameSpaceHomeWallpaper

internal const val HOME_EXPAND_AT = 90

/**
 * Top horizontal ribbon of app and section tiles.
 * - Unselected tiles are compact 54dp rounded squares aligned to the top of the ribbon.
 * - Selected/focused tile expands smoothly to 88dp with a crisp outer focus ring.
 * - The selected item's badge + title sits immediately to the right of the expanded tile,
 *   directly underneath the adjacent compact tiles, matching the ZXGameSpace home layout.
 */
@Composable
internal fun ZXGameSpaceTileRibbon(
    entries: List<RibbonEntry>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onActivate: (RibbonEntry) -> Unit,
    focusRequester: FocusRequester? = null
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val itemPitchPx = with(density) { 62.dp.toPx() }
    val expandedRightBasePx = with(density) { (88.dp + 12.dp).toPx() }

    val carouselPos = remember { Animatable(selectedIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)

    LaunchedEffect(selectedIndex, isDragging) {
        if (!isDragging) {
            carouselPos.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    // Haptic and audio feedback on each game scrolled/passed
    var lastHapticIndex by remember { mutableIntStateOf(selectedIndex) }
    LaunchedEffect(carouselPos.value) {
        val currentNearest = carouselPos.value.roundToInt().coerceIn(0, entries.lastIndex.coerceAtLeast(0))
        if (currentNearest != lastHapticIndex) {
            lastHapticIndex = currentNearest
            if (TapHapticState.enabled.value) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            AudioUtil.playScroll(context)
        }
    }

    val visualIndex = carouselPos.value.roundToInt().coerceIn(0, entries.lastIndex.coerceAtLeast(0))
    val activeEntry = entries.getOrElse(visualIndex) { RibbonEntry.Welcome }

    val libraryIndex = entries.indexOf(RibbonEntry.Library)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .clipToBounds()
            .pointerInput(entries.size) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                    },
                    onDragEnd = {
                        isDragging = false
                        val effectiveMaxIdx = if (currentSelectedIndex >= libraryIndex && libraryIndex >= 0) {
                            entries.lastIndex.coerceAtLeast(0)
                        } else if (libraryIndex >= 0) {
                            libraryIndex
                        } else {
                            entries.lastIndex.coerceAtLeast(0)
                        }
                        val target = carouselPos.value.roundToInt().coerceIn(0, effectiveMaxIdx)
                        if (target != currentSelectedIndex) {
                            currentOnSelect(target)
                        }
                        scope.launch {
                            carouselPos.animateTo(
                                targetValue = target.toFloat(),
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val effectiveMaxIdx = if (currentSelectedIndex >= libraryIndex && libraryIndex >= 0) {
                            entries.lastIndex.coerceAtLeast(0)
                        } else if (libraryIndex >= 0) {
                            libraryIndex
                        } else {
                            entries.lastIndex.coerceAtLeast(0)
                        }
                        val nextPos = (carouselPos.value - (dragAmount / itemPitchPx))
                            .coerceIn(0f, effectiveMaxIdx.toFloat())
                        scope.launch {
                            carouselPos.snapTo(nextPos)
                        }
                        val nearest = nextPos.roundToInt().coerceIn(0, effectiveMaxIdx)
                        if (nearest != currentSelectedIndex) {
                            currentOnSelect(nearest)
                        }
                    }
                )
            }
    ) {
        val scrollItems = (carouselPos.value - 2f).coerceAtLeast(0f)
        val totalOffsetPx = -scrollItems * itemPitchPx

        Row(
            modifier = Modifier
                .fillMaxHeight()
                // Unbounded width: a Row clamped to the screen hands the tiles past the
                // right edge only the leftover width, which squashes or collapses them
                // (worse at large UI scale). Measure every tile at full size and let the
                // offset below decide which part is visible.
                .wrapContentWidth(align = Alignment.Start, unbounded = true)
                .offset { IntOffset(x = totalOffsetPx.roundToInt(), y = 0) }
                .then(
                    if (focusRequester != null) {
                        Modifier
                            .focusRequester(focusRequester)
                            .onFocusChanged {
                                if (it.isFocused) {
                                    GameSpaceOverlayState.recordBaseFocus(focusRequester)
                                }
                            }
                    } else {
                        Modifier
                    }
                )
                .focusable(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            val introReveal = LocalIntroRevealState.current
            val showWrapTile = selectedIndex >= libraryIndex && libraryIndex >= 0
            entries.forEachIndexed { index, item ->
                val dist = (carouselPos.value - index).absoluteValue
                val selectionFraction = (1f - dist).coerceIn(0f, 1f)
                val isSelected = index == selectedIndex
                val staggerSlot = index.coerceAtMost(8)
                val tileEntranceModifier = Modifier.graphicsLayer {
                    val p = introReveal?.ribbonProgress?.value ?: 1f
                    if (p < 1f) {
                        val start = staggerSlot * 0.055f
                        val span = 0.56f
                        val rawT = ((p - start) / span).coerceIn(0f, 1f)
                        val eased = Ps5EntranceEasing.transform(rawT)
                        alpha = (rawT * 2.2f).coerceIn(0f, 1f)
                        val s = 0.48f + 0.52f * eased
                        scaleX = s
                        scaleY = s
                        translationX = (1f - eased) * (72.dp.toPx() + staggerSlot * 18.dp.toPx())
                        translationY = (1f - eased) * (-8.dp.toPx())
                        transformOrigin = TransformOrigin(0.2f, 0.5f)
                    }
                }
                if (item is RibbonEntry.WrapToFirst) {
                    AnimatedVisibility(
                        visible = showWrapTile,
                        enter = fadeIn(motion.defaultEffectsSpec()) + expandHorizontally(motion.defaultSpatialSpec()),
                        exit = fadeOut(motion.defaultEffectsSpec()) + shrinkHorizontally(motion.defaultSpatialSpec())
                    ) {
                        ZXGameSpaceRibbonTile(
                            entry = item,
                            selectionFraction = selectionFraction,
                            selected = isSelected,
                            onFocus = {},
                            onClick = {
                                if (isSelected) {
                                    onActivate(item)
                                } else {
                                    onSelect(index)
                                }
                            },
                            modifier = tileEntranceModifier
                        )
                    }
                } else {
                    ZXGameSpaceRibbonTile(
                        entry = item,
                        selectionFraction = selectionFraction,
                        selected = isSelected,
                        onFocus = {},
                        onClick = {
                            if (isSelected) {
                                onActivate(item)
                            } else {
                                onSelect(index)
                            }
                        },
                        modifier = tileEntranceModifier
                    )
                }
            }
        }

        // Adjacent label sits just right of the expanded tile's lower edge and stays anchored at slot 3.
        val visualSlot = carouselPos.value.coerceIn(0f, 2f)
        val labelOffsetPx = ((visualSlot * itemPitchPx) + expandedRightBasePx).roundToInt()
        val labelIntroReveal = LocalIntroRevealState.current

        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset { IntOffset(x = labelOffsetPx, y = 0) }
                .padding(bottom = 4.dp)
                .graphicsLayer {
                    val p = labelIntroReveal?.ribbonProgress?.value ?: 1f
                    if (p < 1f) {
                        val eased = staggeredReveal(p, start = 0.28f, span = 0.45f)
                        alpha = eased
                        translationX = (1f - eased) * 16.dp.toPx()
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (activeEntry) {
                RibbonEntry.Welcome -> {
                    Text(
                        text = stringResource(R.string.gamespace_welcome),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Normal
                        ),
                        color = scheme.onSurface,
                        maxLines = 1
                    )
                }

                is RibbonEntry.Game -> {
                    // No ENABLED label
                }

                RibbonEntry.Library -> {
                    Text(
                        text = stringResource(R.string.gamespace_library_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Normal
                        ),
                        color = scheme.onSurface,
                        maxLines = 1
                    )
                }

                RibbonEntry.WrapToFirst -> {
                    Text(
                        text = stringResource(R.string.gamespace_back_to_start),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Normal
                        ),
                        color = scheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun ZXGameSpaceRibbonTile(
    entry: RibbonEntry,
    selectionFraction: Float,
    selected: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme

    val tileSize = lerp(54.dp, 88.dp, selectionFraction)
    val outerRadius = lerp(16.dp, 24.dp, selectionFraction)
    val innerRadius = lerp(12.dp, 18.dp, selectionFraction)
    val outerShape = RoundedCornerShape(outerRadius)
    val innerShape = RoundedCornerShape(innerRadius)

    val borderColor = scheme.onSurface.copy(alpha = (0.85f * selectionFraction).coerceIn(0f, 1f))
    val borderWidth = lerp(0.dp, 1.5.dp, selectionFraction)
    val tilePadding = lerp(0.dp, 3.dp, selectionFraction)

    val tileHintOwner = remember { Any() }
    DisposableEffect(tileHintOwner) {
        onDispose { GameSpaceHintState.clearFocus(tileHintOwner) }
    }

    Box(
        modifier = modifier
            .size(tileSize)
            .clip(outerShape)
            .then(
                if (borderWidth > 0.2.dp) {
                    Modifier.border(width = borderWidth, color = borderColor, shape = outerShape)
                } else Modifier
            )
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick)
            .padding(tilePadding)
    ) {
        Surface(
            shape = innerShape,
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxSize()
        ) {
            when (entry) {
                RibbonEntry.Welcome -> WelcomeGlyphTileContent(selectedFraction = selectionFraction)
                is RibbonEntry.Game -> GameTileContent(app = entry.app, selectedFraction = selectionFraction)
                RibbonEntry.Library -> LibraryTileContent(selectedFraction = selectionFraction)
                RibbonEntry.WrapToFirst -> WrapToFirstTileContent(selectedFraction = selectionFraction)
            }
        }
    }
}

/**
 * The signature 2x2 controller symbol quad (Triangle, Circle, Cross, Square) on the Welcome tile.
 */
@Composable
internal fun WelcomeGlyphTileContent(selectedFraction: Float) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        scheme.surfaceContainerHighest,
                        scheme.surfaceContainerLow
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        val glyphSpan = lerp(22.dp, 34.dp, selectedFraction)
        Canvas(modifier = Modifier.size(glyphSpan)) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = 3f + (1.2f * selectedFraction), cap = StrokeCap.Round)
            val color = scheme.onSurface

            // Top-Left: Square
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.08f, h * 0.08f),
                size = Size(w * 0.34f, h * 0.34f),
                cornerRadius = CornerRadius(3f, 3f),
                style = stroke
            )
            // Top-Right: Triangle
            val tri = Path().apply {
                moveTo(w * 0.75f, h * 0.08f)
                lineTo(w * 0.93f, h * 0.42f)
                lineTo(w * 0.57f, h * 0.42f)
                close()
            }
            drawPath(path = tri, color = color, style = stroke)

            // Bottom-Left: Cross (X)
            drawLine(
                color = color,
                start = Offset(w * 0.08f, h * 0.58f),
                end = Offset(w * 0.42f, h * 0.92f),
                strokeWidth = stroke.width,
                cap = StrokeCap.Round
            )
            drawLine(
                color = color,
                start = Offset(w * 0.42f, h * 0.58f),
                end = Offset(w * 0.08f, h * 0.92f),
                strokeWidth = stroke.width,
                cap = StrokeCap.Round
            )

            // Bottom-Right: Circle
            drawCircle(
                color = color,
                radius = w * 0.17f,
                center = Offset(w * 0.75f, h * 0.75f),
                style = stroke
            )
        }
    }
}

@Composable
internal fun GameTileContent(app: ApplistViewmodel.AppInfo, selectedFraction: Float) {
    val iconSize = lerp(44.dp, 82.dp, selectedFraction)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AppIconImage(app = app, size = iconSize)
    }
}

@Composable
internal fun LibraryTileContent(selectedFraction: Float = 0f) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        val iconSize = lerp(24.dp, 34.dp, selectedFraction)
        Icon(
            imageVector = Icons.Rounded.GridView,
            contentDescription = stringResource(R.string.gamespace_library_title),
            tint = scheme.onSurface,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
internal fun WrapToFirstTileContent(selectedFraction: Float = 0f) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        scheme.surfaceContainerHighest,
                        scheme.surfaceContainerLow
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        val iconSize = lerp(26.dp, 38.dp, selectedFraction)
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = stringResource(R.string.gamespace_back_to_start),
            tint = if (selectedFraction > 0.5f) scheme.primary else scheme.onSurface,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Terminal wrap-around stage that returns the user directly to the home screen.
 */
@Composable
internal fun WrapToFirstStage(
    onReturnToFirst: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    var buttonFocused by remember { mutableStateOf(false) }
    val buttonScale by animateFloatAsState(
        targetValue = if (buttonFocused) 1.05f else 1f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "ReturnBtnScale"
    )

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Bottom
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 16.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = scheme.primaryContainer,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.gamespace_back_to_start),
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp
                            ),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.gamespace_back_to_start_desc),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium
                            ),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = scheme.primary,
                contentColor = scheme.onPrimary,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .height(64.dp)
                    .graphicsLayer {
                        scaleX = buttonScale
                        scaleY = buttonScale
                    }
                    .onFocusChanged { buttonFocused = it.isFocused }
                    .gamepadFocusOutline(shape = CircleShape, width = 3.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onReturnToFirst)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 30.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Home,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = stringResource(R.string.gamespace_back_to_start),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.5.sp
                        )
                    )
                }
            }
        }
    }
}

/**
 * Stage 1: the home sheet. The bento wall used to sit in the stage's leftover height and clipped
 * at its edge, so what the normal-mode home reports is carried here instead -- one widget per
 * reading, and the sheet scrolls rather than cutting anything off.
 */
@Composable
internal fun WelcomeHubStage(
    scroll: ScrollState,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    appScalePercent: Int = 85,
    profile: String,
    profileValue: String,
    games: List<ApplistViewmodel.AppInfo>,
    allAppsCount: Int,
    refreshHz: Int,
    deviceName: String,
    chipsetName: String,
    onApplyProfile: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onSelectGame: (ApplistViewmodel.AppInfo) -> Unit,
    onLaunchGame: (ApplistViewmodel.AppInfo) -> Unit,
    onOpenLibrary: () -> Unit = {},
    onOpenHomeWallpaper: () -> Unit = {},
    onOpenPendingRebootDialog: () -> Unit = {},
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp
) {
    val uriHandler = LocalUriHandler.current
    val scheme = MaterialTheme.colorScheme
    val wordmark = stringResource(R.string.app_name)
    val scope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    val expandedNow = rememberUpdatedState(expanded)
    val notifyExpanded = rememberUpdatedState(onExpandedChange)
    var dragExpandDistance by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    val scaleRatio = (100f / appScalePercent.coerceIn(60, 150))
    val expandThresholdPx = with(density) { (32.dp * scaleRatio).coerceIn(28.dp, 54.dp).toPx() }

    LaunchedEffect(expanded) {
        dragExpandDistance = 0f
        if (!expanded && scroll.value != 0) {
            scroll.scrollTo(0)
        }
    }

    val stageGate = remember(scroll) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val fromDrag = source == NestedScrollSource.UserInput
                if (!expandedNow.value) {
                    if (fromDrag && available.y < 0f) {
                        dragExpandDistance = (dragExpandDistance - available.y).coerceAtLeast(0f)
                        if (dragExpandDistance >= expandThresholdPx) {
                            notifyExpanded.value(true)
                            dragExpandDistance = 0f
                        }
                        return Offset(0f, available.y)
                    }
                    if (fromDrag && available.y > 0f && dragExpandDistance > 0f) {
                        dragExpandDistance = (dragExpandDistance - available.y).coerceAtLeast(0f)
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }
                // Touch drag down at the top closes the wall, but a focus-driven
                // scroll does not: Compose reports focus scrolls as SideEffect, so
                // the UserInput guard keeps gamepad Up from closing it. A fling is
                // never allowed to close it (see onPreFling below).
                if (fromDrag && available.y > 0f && scroll.value <= 0) {
                    dragExpandDistance = (dragExpandDistance + available.y).coerceAtLeast(0f)
                    if (dragExpandDistance >= expandThresholdPx) {
                        notifyExpanded.value(false)
                        dragExpandDistance = 0f
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // No gesture collapse here; onPreScroll's threshold handles drags.
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val draggedUp = dragExpandDistance > 0f
                dragExpandDistance = 0f
                // Expanding by an upward fling is fine, but only when the user
                // actually dragged up. A collapse from Circle runs scrollTo(0),
                // and the resulting programmatic/focus scroll can surface here as
                // an upward fling — with focus on a lower tile (library, support,
                // learn more) that would immediately reopen the wall. Requiring a
                // real drag keeps those closes closed.
                if (!expandedNow.value && draggedUp && available.y < -200f) {
                    notifyExpanded.value(true)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                dragExpandDistance = 0f
                return Velocity.Zero
            }
        }
    }

    val daemonConnected by zx.azenith.ipc.AZenithIpcClient.daemonConnected.collectAsState()
    val rootGranted by produceState<Boolean?>(initialValue = null, key1 = daemonConnected) {
        value = if (daemonConnected) true else withContext(Dispatchers.IO) { RootUtils.isRootGranted() }
    }
    val moduleInstalled by produceState<Boolean?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { RootUtils.isModuleInstalled() }
    }
    val service by RootUtils.observeServiceStatusRes()
        .collectAsState(initial = R.string.status_initializing to "")

    var autoMode by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            autoMode = if (ConfigUtils.load().autoMode) "1" else "0"
        }
    }
    LaunchedEffect(Unit) {
        RootUtils.observeAutoMode().collect { mode ->
            autoMode = mode
        }
    }
    LaunchedEffect(Unit) {
        AutoModeBus.changes.collect { mode ->
            autoMode = mode
        }
    }

    val isManualMode = autoMode == "0"
    val profileDropDown = rememberZXDropDownState()
    LaunchedEffect(isManualMode) {
        if (!isManualMode) profileDropDown.dismiss()
    }

    var pendingProfileValue by remember { mutableStateOf<String?>(null) }
    var isProfileApplying by remember { mutableStateOf(false) }

    LaunchedEffect(profileValue) {
        if (pendingProfileValue != null && profileValue == pendingProfileValue) {
            kotlinx.coroutines.delay(180)
            isProfileApplying = false
            pendingProfileValue = null
        }
    }

    LaunchedEffect(isProfileApplying) {
        if (isProfileApplying) {
            kotlinx.coroutines.delay(4000)
            isProfileApplying = false
            pendingProfileValue = null
        }
    }

    val rootValue = when (rootGranted) {
        true -> stringResource(R.string.ipc_connected)
        false -> stringResource(R.string.ipc_disconnected)
        else -> stringResource(R.string.status_checking)
    }
    val moduleValue = when (moduleInstalled) {
        true -> stringResource(service.first)
        false -> stringResource(R.string.module_not_installed)
        else -> stringResource(R.string.status_checking)
    }
    val suspended = stringResource(R.string.status_suspended)
    val isServiceSuspended = moduleInstalled == true && service.first == R.string.status_suspended
    val displayedProfile = if (isServiceSuspended) stringResource(R.string.status_unknown) else profile
    val displayedProfileValue = if (isServiceSuspended) "unknown" else profileValue
    val pidBadge = if (service.second.isNotBlank()) {
        stringResource(R.string.pid_format, service.second)
    } else {
        suspended
    }

    // The menu's overlay must sit in a plain full-size Box. As a direct child of the
    // AnimatedContent stage it inherited the stage's measured bounds, which are the content's
    // size rather than the stage's, and the panel was clipped to them. The settings panes
    // already wrap their content this way and render full height.
    Box(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(stageGate)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            try {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                } while (event.changes.any { it.pressed })
                            } finally {
                                dragExpandDistance = 0f
                            }
                        }
                    }
            ) {
            val stageH = maxHeight
            val dynamicCompactH = (stageH * 0.22f).coerceIn(52.dp, 72.dp)
            val restBottomSpacer = (14.dp + 4.dp * (scaleRatio - 0.8f)).coerceIn(12.dp, 20.dp) + bottomInset
            val dynamicGap = (stageH * 0.04f).coerceIn(4.dp, 12.dp)
            val dynamicRestTopRoom = (stageH - dynamicCompactH - dynamicGap - restBottomSpacer)
                .coerceAtLeast(32.dp)

            val topRoom by animateDpAsState(
                targetValue = if (expanded) 12.dp else dynamicRestTopRoom,
                animationSpec = spring(
                    dampingRatio = 0.52f,
                    stiffness = 240f
                ),
                label = "WelcomeTopRoom"
            )

            val targetProgress = if (expanded) 1f else 0f
            val expandProgress by animateFloatAsState(
                targetValue = targetProgress,
                animationSpec = spring(
                    dampingRatio = 0.52f,
                    stiffness = 240f
                ),
                label = "BentoMorphProgress"
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topRoom)
                        .clipToBounds(),
                    contentAlignment = Alignment.BottomStart
                ) {
                    HomeWordmark(
                        scroll = scroll,
                        held = expanded,
                        text = wordmark,
                        deviceName = deviceName,
                        chipsetName = chipsetName,
                        scaleRatio = scaleRatio,
                        onOpenHomeWallpaper = onOpenHomeWallpaper,
                        onOpenPendingRebootDialog = onOpenPendingRebootDialog
                    )
                }

                val wordmarkToBentoGap = lerp(dynamicGap, 0.dp, expandProgress)
                if (wordmarkToBentoGap > 0.dp) {
                    Spacer(Modifier.height(wordmarkToBentoGap))
                }

                Box {
                    HubBentoGrid(
                        expandProgress = expandProgress,
                        compactHeight = dynamicCompactH,
                        onExpandRequest = {
                            notifyExpanded.value(true)
                        },
                        moduleInstalled = moduleInstalled,
                        moduleValue = moduleValue,
                        servicePid = service.second.takeIf { moduleInstalled == true && it.isNotBlank() },
                        rootGranted = rootGranted,
                        rootValue = rootValue,
                        profile = displayedProfile,
                        profileValue = displayedProfileValue,
                        isManualMode = isManualMode,
                        isProfileApplying = isProfileApplying,
                        onProfileClick = if (isManualMode && !isProfileApplying) {
                            { profileDropDown.show() }
                        } else null,
                        onProfileLongClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            scope.launch(Dispatchers.IO) {
                                val nextAuto = !ConfigUtils.load().autoMode
                                val state = if (nextAuto) "1" else "0"
                                ConfigUtils.setBool("auto_mode", nextAuto)
                                AutoModeBus.notify(state)
                                if (!AZenithIpcClient.setAutoMode(if (nextAuto) 1 else 0)) {
                                    RootUtils.writeRootFile(
                                        "/data/adb/.config/AZenith/API/current_modes",
                                        "$state\n"
                                    )
                                }
                            }
                        },
                        profileDropDownState = profileDropDown,
                        deviceName = deviceName,
                        chipsetName = chipsetName,
                        refreshHz = refreshHz,
                        gamesCount = games.size,
                        allAppsCount = allAppsCount,
                        onOpenSettings = onOpenSettings,
                        onOpenLibrary = onOpenLibrary,
                        onSupport = { uriHandler.openUri("https://t.me/ZeshArch") },
                        onLearnMore = { uriHandler.openUri("https://github.com/Liliya2727/AZenith") }
                    )
                }

                val bottomSpacer = lerp(restBottomSpacer, 32.dp + bottomInset, expandProgress.coerceIn(0f, 1f))
                Spacer(Modifier.height(bottomSpacer))
            }
        }
    }

    val profileModes = listOf(
        ProfileMode(
            value = "1",
            label = stringResource(R.string.Profile_Performance),
            summary = stringResource(R.string.gamespace_profile_perf_summary),
            icon = Icons.Rounded.OfflineBolt
        ),
        ProfileMode(
            value = "2",
            label = stringResource(R.string.Profile_Balanced),
            summary = stringResource(R.string.gamespace_profile_balanced_summary),
            icon = Icons.Rounded.Water
        ),
        ProfileMode(
            value = "3",
            label = stringResource(R.string.Profile_ECO_mode),
            summary = stringResource(R.string.gamespace_profile_eco_summary),
            icon = Icons.Rounded.EnergySavingsLeaf
        )
    )

    // Rendered outside the scrolling Column: the menu has to overlay the whole stage, and a
    // child of a verticalScroll is clipped to the scroll viewport.
    ZXDropDownMenu(
        state = profileDropDown,
        options = profileModes,
        selectedOption = profileModes.firstOrNull {
            it.value == profileValue || (it.value == "2" && profileValue.isBlank())
        },
        onOptionSelected = { mode ->
            if (mode.value != profileValue) {
                pendingProfileValue = mode.value
                isProfileApplying = true
            }
            onApplyProfile(mode.value)
        },
        optionLabel = { it.label },
        optionSupporting = { it.summary },
        optionIcon = { it.icon },
        minWidth = 300.dp,
        maxWidth = 460.dp
    )
}

/** One entry in the home profile picker. */
private data class ProfileMode(
    val value: String,
    val label: String,
    val summary: String,
    val icon: ImageVector
)

/** The wordmark at rest: hero size while the sheet is whole. */
@Composable
internal fun HomeWordmark(
    scroll: ScrollState,
    held: Boolean,
    text: String,
    deviceName: String,
    chipsetName: String,
    scaleRatio: Float = 1f,
    onOpenHomeWallpaper: () -> Unit = {},
    onOpenPendingRebootDialog: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val introReveal = LocalIntroRevealState.current
    val hold by animateFloatAsState(
        targetValue = if (held) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.52f,
            stiffness = 240f
        ),
        label = "HomeWordmarkHold"
    )

    val wordmarkSizeSp = (36f + 14f * (scaleRatio - 0.7f)).coerceIn(40f, 60f)
    val wordmarkFontSize = wordmarkSizeSp.sp
    val wordmarkLineHeight = (wordmarkSizeSp + 2f).sp
    val badgeTopPad = (2.dp + 4.dp * (scaleRatio - 0.8f)).coerceIn(2.dp, 8.dp)
    val penSize = (28.dp + 6.dp * (scaleRatio - 0.8f)).coerceIn(28.dp, 36.dp)

    val progress = hold.coerceIn(0f, 1f)
    val headerAlpha = (1f - progress * 1.35f).coerceIn(0f, 1f)
    val headerScale = 1f - 0.25f * progress
    val headerTranslationY = -progress * 20f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.graphicsLayer {
                alpha = headerAlpha
                scaleX = headerScale
                scaleY = headerScale
                translationY = headerTranslationY
                transformOrigin = TransformOrigin(0f, 1f)
            }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontFamily = WordmarkRobotoBold,
                        fontSize = wordmarkFontSize,
                        lineHeight = wordmarkLineHeight,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.0).sp
                    ),
                    color = scheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            introReveal?.homeWordmarkBounds = coords.boundsInWindow()
                        }
                        .graphicsLayer {
                            alpha = if (introReveal?.hideHomeWordmarkText == true) 0f else 1f
                        }
                )
                Surface(
                    shape = CircleShape,
                    color = scheme.primaryContainer,
                    modifier = Modifier
                        .padding(top = badgeTopPad)
                        .graphicsLayer {
                            val p = introReveal?.chromeProgress?.value ?: 1f
                            if (p < 1f) {
                                val eased = staggeredReveal(p, start = 0.12f, span = 0.56f)
                                alpha = eased
                                translationY = (1f - eased) * 10.dp.toPx()
                            }
                        }
                ) {
                    Text(
                        text = "GAME SPACE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.0.sp
                        ),
                        color = scheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = "$deviceName \u00b7 $chipsetName",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = (11f + 2f * scaleRatio).coerceIn(12f, 15f).sp
                ),
                color = scheme.onSurfaceVariant.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 2.dp, top = 2.dp)
                    .graphicsLayer {
                        val p = introReveal?.chromeProgress?.value ?: 1f
                        if (p < 1f) {
                            val eased = staggeredReveal(p, start = 0.20f, span = 0.56f)
                            alpha = eased
                            translationY = (1f - eased) * 10.dp.toPx()
                        }
                    }
            )
        }

        val pendingReboot by RebootManager.pendingReboot.collectAsState()
        val dirtyRebootKeys by RebootManager.dirtyKeys.collectAsState()
        val penShape = CircleShape
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.graphicsLayer {
                val p = introReveal?.chromeProgress?.value ?: 1f
                val eased = if (p < 1f) staggeredReveal(p, start = 0.24f, span = 0.56f) else 1f
                alpha = headerAlpha * eased
                val s = headerScale * (0.88f + 0.12f * eased)
                scaleX = s
                scaleY = s
                translationY = headerTranslationY
                transformOrigin = TransformOrigin(1f, 1f)
            }
        ) {
            AnimatedVisibility(
                visible = pendingReboot,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally()
            ) {
                Box {
                    Surface(
                        shape = penShape,
                        color = scheme.errorContainer,
                        contentColor = scheme.onErrorContainer,
                        modifier = Modifier
                            .size(penSize)
                            .clip(penShape)
                            .pointerInput(onOpenPendingRebootDialog) {
                                detectTapGestures { onOpenPendingRebootDialog() }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = stringResource(R.string.reboot),
                                modifier = Modifier.size(penSize * 0.56f)
                            )
                        }
                    }
                    if (dirtyRebootKeys.isNotEmpty()) {
                        Surface(
                            shape = CircleShape,
                            color = scheme.error,
                            contentColor = scheme.onError,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 2.dp, y = (-2).dp)
                                .size(15.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = dirtyRebootKeys.size.coerceAtMost(9).toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = penShape,
                color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
                contentColor = scheme.onSurfaceVariant,
                modifier = Modifier
                    .size(penSize)
                    .clip(penShape)
                    // The wordmark pen sits above the Bento grid. A focusable node here
                    // is where Up from the top card escapes, so keep it touch-only.
                    .pointerInput(onOpenHomeWallpaper) {
                        detectTapGestures { onOpenHomeWallpaper() }
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.cd_edit_home_wallpaper),
                        modifier = Modifier.size(penSize * 0.54f)
                    )
                }
            }
        }
    }
}



@Composable
internal fun ActiveProfilesBentoCard(
    profile: String,
    profileValue: String,
    tunedCount: Int,
    chipsetName: String,
    deviceName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large

    Surface(
        shape = shape,
        color = scheme.surfaceContainerHigh,
        modifier = modifier
            .gamepadFocusOutline(shape = shape)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.SportsEsports,
                    contentDescription = null,
                    tint = scheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.gamespace_active_profiles),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    maxLines = 1
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(scheme.primary)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = tunedCount.toString(),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProfileCircleMedallion(
                    iconRes = R.drawable.ic_performance,
                    active = profileValue == "1",
                    containerColor = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer
                )
                ProfileCircleMedallion(
                    iconRes = R.drawable.ic_balanced,
                    active = profileValue == "2" || profileValue.isBlank(),
                    containerColor = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer
                )
                ProfileCircleMedallion(
                    iconRes = R.drawable.ic_eco,
                    active = profileValue == "3",
                    containerColor = scheme.tertiaryContainer,
                    contentColor = scheme.onTertiaryContainer
                )
                Image(
                    painter = painterResource(R.drawable.avatar),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                )
            }

            BlurCrossfadeText(
                text = "$profile · $chipsetName\n$deviceName",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 15.sp),
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                blurRadius = 4.dp,
                durationMillis = 380
            )
        }
    }
}

@Composable
internal fun ProfileCircleMedallion(
    iconRes: Int,
    active: Boolean,
    containerColor: Color,
    contentColor: Color
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .size(40.dp)
            .then(
                if (active) Modifier.border(2.dp, scheme.primary, CircleShape)
                else Modifier
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun EngineBannerBentoCard(
    featuredGame: ApplistViewmodel.AppInfo?,
    deviceName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large

    val context = LocalContext.current
    val customWallpaperUri = remember { context.getGameSpaceHomeWallpaper() }

    Surface(
        shape = shape,
        color = scheme.surfaceContainerHigh,
        modifier = modifier
            .gamepadFocusOutline(shape = shape)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (customWallpaperUri != null) {
                MediaBannerRenderer(
                    uriString = customWallpaperUri,
                    modifier = Modifier.fillMaxSize().alpha(0.70f)
                )
            } else {
                Image(
                    painter = painterResource(R.drawable.banner_bg),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().alpha(0.55f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                scheme.surfaceContainerLowest.copy(alpha = 0.82f),
                                scheme.surfaceContainerLowest.copy(alpha = 0.20f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_launcher_monochrome),
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.gamespace_engine_store),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface
                    )
                }

                Text(
                    text = featuredGame?.label ?: deviceName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                ZXGameSpaceDualBadge(left = "AZENITH", right = "M3")
            }
        }
    }
}

@Composable
internal fun PerfThermalBentoCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large

    Surface(
        shape = shape,
        color = scheme.surfaceContainerHigh,
        modifier = modifier
            .gamepadFocusOutline(shape = shape)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = scheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.gamespace_perf_thermal),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1
                    )
                }

                Text(
                    text = stringResource(R.string.gamespace_perf_thermal_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(10.dp))

            Surface(
                shape = CircleShape,
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                modifier = Modifier
                    .size(44.dp)
                    .graphicsLayer { rotationZ = -14f }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun OptimizationTrophiesBentoCard(
    profile: String,
    profileValue: String,
    tunedCount: Int,
    gamesCount: Int,
    allAppsCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val ratio = remember(tunedCount, gamesCount) {
        if (gamesCount > 0) (tunedCount.toFloat() / gamesCount.toFloat()).coerceIn(0.08f, 1f)
        else 0.33f
    }
    val percent = (ratio * 100f).roundToInt()
    val profileLevel = when (profileValue) {
        "1" -> 3
        "2" -> 2
        "3" -> 1
        "unknown" -> 0
        else -> 2
    }

    Surface(
        shape = shape,
        color = scheme.surfaceContainerHigh,
        modifier = modifier
            .gamepadFocusOutline(shape = shape)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = scheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.gamespace_trophies_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    maxLines = 1
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.gamespace_total_format, allAppsCount),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface
                )
            }

            // 4 Trophy-style stat columns
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrophyStatColumn(
                    icon = Icons.Rounded.EmojiEvents,
                    tint = scheme.primary,
                    count = tunedCount
                )
                TrophyStatColumn(
                    icon = Icons.Rounded.WorkspacePremium,
                    tint = scheme.tertiary,
                    count = gamesCount
                )
                TrophyStatColumn(
                    icon = Icons.Rounded.Speed,
                    tint = scheme.secondary,
                    count = profileLevel
                )
                TrophyStatColumn(
                    icon = Icons.Rounded.Apps,
                    tint = scheme.onSurfaceVariant,
                    count = allAppsCount
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WorkspacePremium,
                        contentDescription = null,
                        tint = scheme.tertiary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = profile.ifBlank { "—" },
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(scheme.surfaceContainerHighest)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(ratio)
                            .clip(CircleShape)
                            .background(scheme.onSurface)
                    )
                }
            }
        }
    }
}

@Composable
internal fun TrophyStatColumn(
    icon: ImageVector,
    tint: Color,
    count: Int
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = tint.copy(alpha = 0.16f),
            modifier = Modifier.size(32.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = scheme.onSurface
        )
    }
}

@Composable
internal fun HardwareRingsBentoCard(
    battery: BatteryState,
    ramState: Pair<Float, String>,
    refreshHz: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large

    Surface(
        shape = shape,
        color = scheme.surfaceContainerHigh,
        modifier = modifier
            .gamepadFocusOutline(shape = shape)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularTelemetryGauge(
                progress = (battery.first / 100f).coerceIn(0.05f, 1f),
                arcColor = scheme.primary,
                icon = Icons.Rounded.SportsEsports,
                subLabel = "${battery.first}%"
            )
            CircularTelemetryGauge(
                progress = ramState.first.coerceIn(0.05f, 1f),
                arcColor = scheme.tertiary,
                icon = Icons.Rounded.Memory,
                subLabel = ramState.second
            )
            CircularTelemetryGauge(
                progress = (refreshHz / 144f).coerceIn(0.25f, 1f),
                arcColor = scheme.secondary,
                icon = Icons.Rounded.Speed,
                subLabel = "${refreshHz}Hz"
            )
        }
    }
}

@Composable
internal fun CircularTelemetryGauge(
    progress: Float,
    arcColor: Color,
    icon: ImageVector,
    subLabel: String
) {
    val scheme = MaterialTheme.colorScheme
    val trackColor = scheme.surfaceContainerHighest

    Box(
        modifier = Modifier.size(58.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke
            )
            drawArc(
                color = arcColor,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                style = stroke
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = scheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = scheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun SpotlightBentoCard(
    game: ApplistViewmodel.AppInfo?,
    chipsetName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large

    Surface(
        shape = shape,
        color = scheme.surfaceContainerHigh,
        modifier = modifier
            .gamepadFocusOutline(shape = shape)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(R.drawable.schemeillust),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(0.65f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                scheme.surfaceContainerLowest.copy(alpha = 0.72f),
                                Color.Transparent,
                                scheme.surfaceContainerLowest.copy(alpha = 0.92f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = scheme.onSurface,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.gamespace_spotlight),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = game?.label ?: chipsetName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    ZXGameSpaceDualBadge(
                        left = "AZENITH",
                        right = stringResource(
                            if (game?.isEnabledInConfig == true) R.string.gamespace_tuned
                            else R.string.gamespace_untuned
                        ).uppercase()
                    )
                }
            }
        }
    }
}

/**
 * Stage 2: ZXGameSpace game hero stage.
 * - Left hero column: icon, title, tuned/untuned line with the package name
 * - Far right corner: Play and App Settings
 */
@Composable
internal fun GameHeroStage(
    app: ApplistViewmodel.AppInfo,
    movingForward: Boolean = true,
    onLaunch: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenWallpaperSettings: () -> Unit = {},
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    // In-place bounce animatables for action buttons (Play, Pen, Gear)
    val playPageBounce = remember { Animatable(1f) }
    val penPageBounce = remember { Animatable(1f) }
    val gearPageBounce = remember { Animatable(1f) }
    val gearRotation = remember { Animatable(0f) }

    LaunchedEffect(app.packageName) {
        // Action buttons: stay in place (no translation), subtle quick pop!
        launch {
            playPageBounce.animateTo(
                targetValue = 1.05f,
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = 1500f
                )
            )
            playPageBounce.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = 1300f
                )
            )
        }

        launch {
            kotlinx.coroutines.delay(20)
            penPageBounce.snapTo(0.92f)
            penPageBounce.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.65f,
                    stiffness = 1000f
                )
            )
        }

        launch {
            kotlinx.coroutines.delay(35)
            gearPageBounce.snapTo(0.92f)
            val gearSign = if (movingForward) -1f else 1f
            gearRotation.snapTo(gearSign * 30f)
            launch {
                gearRotation.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 0.65f,
                        stiffness = 1000f
                    )
                )
            }
            gearPageBounce.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.65f,
                    stiffness = 1000f
                )
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Bottom
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(bottom = 12.dp + bottomInset, end = 12.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            AnimatedContent(
                targetState = app,
                transitionSpec = {
                    val sign = if (movingForward) 1 else -1
                    val springSpatial = spring<IntOffset>(
                        dampingRatio = 0.70f,
                        stiffness = 450f
                    )
                    val springFade = spring<Float>(
                        dampingRatio = 0.85f,
                        stiffness = 550f
                    )
                    (slideInHorizontally(
                        animationSpec = springSpatial,
                        initialOffsetX = { fullWidth -> (fullWidth * 0.30f * sign).roundToInt() }
                    ) + fadeIn(
                        animationSpec = springFade
                    )).togetherWith(
                        slideOutHorizontally(
                            animationSpec = springSpatial,
                            targetOffsetX = { fullWidth -> (-fullWidth * 0.30f * sign).roundToInt() }
                        ) + fadeOut(
                            animationSpec = springFade
                        )
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 16.dp),
                contentAlignment = Alignment.BottomStart,
                label = "GameHeroInfoTransition"
            ) { currentApp ->
                val versionName = currentApp.packageInfo.versionName?.takeIf { it.isNotBlank() }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AppIconImage(app = currentApp, size = 56.dp)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = currentApp.label,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp
                            ),
                            color = scheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (versionName != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = scheme.secondaryContainer,
                                    contentColor = scheme.onSecondaryContainer
                                ) {
                                    Text(
                                        text = "v$versionName",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = currentApp.packageName,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            val haptic = LocalHapticFeedback.current
            val playInteractionSource = remember { MutableInteractionSource() }
            val isPlayPressed by playInteractionSource.collectIsPressedAsState()
            val playHoldScale = remember { Animatable(1f) }

            LaunchedEffect(isPlayPressed) {
                if (isPlayPressed) {
                    if (TapHapticState.enabled.value) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    playHoldScale.animateTo(
                        targetValue = 1.04f,
                        animationSpec = spring(
                            dampingRatio = 0.65f,
                            stiffness = 1200f
                        )
                    )
                } else {
                    playHoldScale.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = 0.65f,
                            stiffness = 1200f
                        )
                    )
                }
            }

            val playShadowElevation by animateDpAsState(
                targetValue = if (isPlayPressed) 14.dp else 8.dp,
                animationSpec = motion.defaultSpatialSpec(),
                label = "PlayBtnShadow"
            )
            val playTonalElevation by animateDpAsState(
                targetValue = if (isPlayPressed) 10.dp else 6.dp,
                animationSpec = motion.defaultSpatialSpec(),
                label = "PlayBtnTonal"
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Two-stack of circular action buttons: Pen (wallpaper) & Gear (settings).
                // On a gamepad these actions are bound to X (Square), Y (Triangle) and Start,
                // so keep the buttons touch-only to prevent stray focus landing on Pen after
                // closing an overlay.
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Top: Pen icon (Personalize game wallpaper)
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(34.dp)
                            .graphicsLayer {
                                scaleX = penPageBounce.value
                                scaleY = penPageBounce.value
                            }
                            .clip(CircleShape)
                            .focusProperties { canFocus = false }
                            .clickable(onClick = onOpenWallpaperSettings)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.cd_personalize_wallpaper),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Bottom: Original app settings gear icon
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(34.dp)
                            .graphicsLayer {
                                scaleX = gearPageBounce.value
                                scaleY = gearPageBounce.value
                                rotationZ = gearRotation.value
                            }
                            .clip(CircleShape)
                            .focusProperties { canFocus = false }
                            .clickable(onClick = onOpenAppSettings)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.gamespace_app_settings),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                val playButtonShape = RoundedCornerShape(22.dp)

                // Expressive colorful Play button with rounded corner square shape (reduced by 25%)
                Surface(
                    shape = playButtonShape,
                    color = scheme.primary,
                    contentColor = scheme.onPrimary,
                    tonalElevation = playTonalElevation,
                    shadowElevation = playShadowElevation,
                    modifier = Modifier
                        .height(81.dp)
                        .graphicsLayer {
                            val combinedScale = playPageBounce.value * playHoldScale.value
                            scaleX = combinedScale
                            scaleY = combinedScale
                            transformOrigin = TransformOrigin.Center
                        }
                        .clip(playButtonShape)
                        .focusProperties { canFocus = false }
                        .clickable(
                            interactionSource = playInteractionSource,
                            indication = ripple(),
                            onClick = onLaunch
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = stringResource(R.string.common_play),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp
                            )
                        )
                    }
                }
            }
        }
    }
}

