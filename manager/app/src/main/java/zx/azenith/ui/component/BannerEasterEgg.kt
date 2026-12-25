/*
 * Copyright 2025 AZenith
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

@file:OptIn(ExperimentalSharedTransitionApi::class)

package zx.azenith.ui.component

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import zx.azenith.ui.theme.currentPersonalization
import zx.azenith.ui.util.FixedMotion

private const val SPACE_SHOOTER_SHARED_KEY = "banner_easter_egg_space_shooter"

/**
 * Wraps [BannerCard] with a hold-to-launch easter egg: long-pressing the banner buzzes and
 * morphs the banner via shared element transition (`sharedBounds`) into the full-screen 2D
 * [ZenithSpaceShooterContent] minigame, morphing back into the banner when closed.
 */
@Composable
fun BannerWithEasterEgg(
    status: String,
    pid: String,
    isBannerEnabled: Boolean,
    isBlurEnabled: Boolean = false,
    modifier: Modifier = Modifier,
    tone: BannerTone = BannerTone.Neutral,
    horizontalNav: HorizontalNav = HorizontalNav.BLOCK_BOTH,
    shape: androidx.compose.ui.graphics.Shape = currentPersonalization().bannerCorner(),
    trailingPill: (@Composable (HazeState) -> Unit)? = null,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sharedScope = LocalSharedTransitionScope.current
    var showGame by remember { mutableStateOf(false) }

    // Hold-only: scale down while the finger is down and spring back on release.
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pressScale"
    )

    val launchEasterEgg: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        buzz(context)
        showGame = true
    }
    val bannerShape = shape

    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = !showGame,
            enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 200))),
            exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 120))),
            modifier = Modifier.fillMaxSize()
        ) {
            val sharedBannerModifier = if (sharedScope != null) {
                with(sharedScope) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = SPACE_SHOOTER_SHARED_KEY),
                        animatedVisibilityScope = this@AnimatedVisibility,
                        enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 200))),
                        exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 120))),
                        boundsTransform = FixedMotion.fixedBoundsTransform(context),
                        resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                        clipInOverlayDuringTransition = OverlayClip(bannerShape),
                        zIndexInOverlay = if (showGame) 0f else 2f
                    )
                }
            } else {
                Modifier
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(sharedBannerModifier)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .clip(bannerShape)
                    .gamepadFocusOutline(
                        shape = bannerShape,
                        register = true,
                        horizontalNav = horizontalNav,
                        onActivate = onClick,
                        onHoldActivate = launchEasterEgg
                    )
                    .combinedClickable(
                        interactionSource = interactionSource,
                        indication = androidx.compose.foundation.LocalIndication.current,
                        onClick = { onClick() },
                        onLongClick = launchEasterEgg
                    )
            ) {
                BannerCard(
                    status = status,
                    pid = pid,
                    isBannerEnabled = isBannerEnabled,
                    isBlurEnabled = isBlurEnabled,
                    modifier = Modifier.fillMaxSize(),
                    clickable = false,
                    tone = tone,
                    shape = bannerShape,
                    trailingPill = trailingPill,
                    onClick = {}
                )
            }
        }
    }

    // Hosted in RootAppDialog so both Banner and Space Shooter live inside the same
    // RootDialogsProvider SharedTransitionLayout for seamless open/close morphing.
    RootAppDialog {
        AnimatedVisibility(
            visible = showGame,
            enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 220))),
            exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 200))),
            modifier = Modifier.fillMaxSize()
        ) {
            val sharedGameModifier = if (sharedScope != null) {
                with(sharedScope) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = SPACE_SHOOTER_SHARED_KEY),
                        animatedVisibilityScope = this@AnimatedVisibility,
                        enter = fadeIn(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 220))),
                        exit = fadeOut(animationSpec = tween(FixedMotion.fixedTweenDurationMs(context, 200))),
                        boundsTransform = FixedMotion.fixedBoundsTransform(context),
                        resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                        clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(0.dp)),
                        zIndexInOverlay = if (showGame) 2f else 0f
                    )
                }
            } else {
                Modifier
            }

            ZenithSpaceShooterContent(
                onClose = { showGame = false },
                modifier = Modifier
                    .fillMaxSize()
                    .then(sharedGameModifier)
            )
        }
    }
}

private fun buzz(context: Context) {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    } ?: return
    if (!vibrator.hasVibrator()) return
    vibrator.vibrate(VibrationEffect.createOneShot(40L, VibrationEffect.DEFAULT_AMPLITUDE))
}
