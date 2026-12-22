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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package zx.azenith.ui.gamespace

import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import zx.azenith.R
import zx.azenith.ui.component.gamepadNotFocusable

internal data class GameSpaceHintItem(
    @param:DrawableRes val glyphRes: Int,
    @param:StringRes val labelRes: Int,
)

/**
 * Maps the active GameSpace screen + focused control to the buttons that are
 * genuinely handled on that screen. L1/R1, Select, L2, and R2 are omitted
 * because `ZXGameSpaceTopBar` already renders badges for them.
 */
internal fun resolveGameSpaceHints(
    screen: GameSpaceScreenId,
    focusKind: GameSpaceFocusKind,
    @StringRes customConfirmLabelRes: Int?,
): List<GameSpaceHintItem> = when (screen) {
    GameSpaceScreenId.Game -> listOf(
        GameSpaceHintItem(R.drawable.ic_gp_start, R.string.gamespace_hint_play),
        GameSpaceHintItem(R.drawable.ic_gp_triangle, R.string.gamespace_hint_tuning),
        GameSpaceHintItem(R.drawable.ic_gp_square, R.string.gamespace_hint_wallpaper),
        GameSpaceHintItem(R.drawable.ic_gp_circle, R.string.gamespace_hint_back),
    )

    GameSpaceScreenId.WrapToFirst -> listOf(
        GameSpaceHintItem(R.drawable.ic_gp_cross, customConfirmLabelRes ?: R.string.gamespace_hint_home),
        GameSpaceHintItem(R.drawable.ic_gp_circle, R.string.gamespace_hint_back),
    )

    GameSpaceScreenId.Welcome -> listOf(
        GameSpaceHintItem(R.drawable.ic_gp_cross, R.string.gamespace_hint_open),
        GameSpaceHintItem(R.drawable.ic_gp_square, R.string.gamespace_hint_wallpaper),
        GameSpaceHintItem(R.drawable.ic_gp_circle, R.string.gamespace_hint_exit),
    )

    GameSpaceScreenId.WelcomeExpanded -> listOf(
        GameSpaceHintItem(R.drawable.ic_gp_cross, customConfirmLabelRes ?: R.string.gamespace_hint_select),
        GameSpaceHintItem(R.drawable.ic_gp_circle, R.string.gamespace_hint_back),
    )

    GameSpaceScreenId.Library -> listOf(
        GameSpaceHintItem(R.drawable.ic_gp_cross, R.string.gamespace_hint_open),
        GameSpaceHintItem(R.drawable.ic_gp_square, R.string.gamespace_hint_wallpaper),
        GameSpaceHintItem(R.drawable.ic_gp_circle, R.string.gamespace_hint_back),
    )

    GameSpaceScreenId.LibraryExpanded -> listOf(
        GameSpaceHintItem(
            R.drawable.ic_gp_cross,
            customConfirmLabelRes ?: if (focusKind == GameSpaceFocusKind.LibraryTile) {
                R.string.gamespace_hint_open
            } else {
                R.string.gamespace_hint_select
            }
        ),
        GameSpaceHintItem(R.drawable.ic_gp_circle, R.string.gamespace_hint_back),
    )

    GameSpaceScreenId.Settings -> buildList {
        if (focusKind != GameSpaceFocusKind.Slider) {
            add(GameSpaceHintItem(R.drawable.ic_gp_cross, customConfirmLabelRes ?: R.string.gamespace_hint_select))
        }
        add(GameSpaceHintItem(R.drawable.ic_gp_circle, R.string.gamespace_hint_back))
    }
}

/**
 * SteamOS / Steam Deck style full-width bottom legend bar anchored flush at
 * the bottom edge of `ZXGameSpaceHub`. Purely decorative: never takes focus
 * and never consumes touches.
 */
@Composable
internal fun GameSpaceHintBar(
    modifier: Modifier = Modifier,
    startPadding: Dp = 32.dp,
    endPadding: Dp = 32.dp,
    inPopup: Boolean = false,
    onHeightMeasured: ((Int) -> Unit)? = null,
) {
    val screen = GameSpaceHintState.screen
    val focusKind = GameSpaceHintState.focusKind
    val customConfirm = GameSpaceHintState.customConfirmLabelRes
    val visible = GameSpaceHintState.isVisible
    val hints = if (inPopup) {
        listOf(
            GameSpaceHintItem(R.drawable.ic_gp_cross, customConfirm ?: R.string.gamespace_hint_select),
            GameSpaceHintItem(R.drawable.ic_gp_circle, R.string.gamespace_hint_back),
        )
    } else {
        resolveGameSpaceHints(screen, focusKind, customConfirm)
    }
    val context = LocalContext.current
    val motion = MaterialTheme.motionScheme

    LaunchedEffect(screen, focusKind, customConfirm, visible, inPopup) {
        val labels = hints.joinToString(" | ") { context.getString(it.labelRes) }
        Log.d("PAD", "gshint screen=$screen focus=$focusKind visible=$visible popup=$inPopup items=[$labels]")
    }

    AnimatedVisibility(
        visible = visible && hints.isNotEmpty(),
        enter = fadeIn(animationSpec = motion.defaultEffectsSpec()) +
            slideInVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                initialOffsetY = { it },
            ) +
            expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                expandFrom = Alignment.Bottom,
            ),
        exit = fadeOut(animationSpec = motion.defaultEffectsSpec()) +
            slideOutVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                targetOffsetY = { it },
            ) +
            shrinkVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                shrinkTowards = Alignment.Bottom,
            ),
        modifier = modifier
            .fillMaxWidth()
            .gamepadNotFocusable(),
    ) {
        val scheme = MaterialTheme.colorScheme
        val contentTint = scheme.onSurface
        val navBottomPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Surface(
            color = scheme.surfaceContainerLowest.copy(alpha = 0.94f),
            contentColor = contentTint,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onHeightMeasured != null) {
                        Modifier.onSizeChanged { size ->
                            if (size.height > 0) onHeightMeasured(size.height)
                        }
                    } else {
                        Modifier
                    }
                ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(scheme.outlineVariant.copy(alpha = 0.25f)),
                )
                AnimatedContent(
                    targetState = hints,
                    transitionSpec = {
                        fadeIn(animationSpec = motion.defaultEffectsSpec())
                            .togetherWith(fadeOut(animationSpec = motion.defaultEffectsSpec()))
                    },
                    label = "GameSpaceHintItems",
                    modifier = Modifier.fillMaxWidth(),
                ) { currentHints ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 32.dp)
                            .padding(
                                start = startPadding,
                                end = endPadding,
                                top = 5.dp,
                                bottom = 5.dp + navBottomPad,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.End),
                    ) {
                        currentHints.forEach { item ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Icon(
                                    painter = painterResource(item.glyphRes),
                                    contentDescription = null,
                                    tint = contentTint,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(item.labelRes).uppercase(),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.6.sp,
                                    ),
                                    color = contentTint.copy(alpha = 0.92f),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
