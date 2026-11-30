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

package zx.azenith.ui.gamespace

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import zx.azenith.R

/** Total pre-morph intro duration (5000ms). */
const val GAME_SPACE_INTRO_MS = 5000

private const val WORDMARK_FADE_MS = 4000
private const val GLOW_RAMP_MS = 5000
private const val DARK_BG_FADE_OUT_MS = 320
private const val WORDMARK_MORPH_MS = 520
private const val RIBBON_DELAY_MS = 120L
private const val CHROME_DELAY_MS = 340L
private const val CHROME_REVEAL_MS = 380

/**
 * Shared choreography state between [ZXGameSpaceIntro] and the Hub underneath.
 *
 * All animated channels are [Animatable]s read inside `graphicsLayer` lambdas so the
 * layered reveal runs at full frame rate with zero per-frame recomposition.
 */
@Stable
internal class IntroRevealState {
    /** Exact window bounds of `HomeWordmark`'s "AZenith" text for pixel-accurate morphing. */
    var homeWordmarkBounds: Rect? by mutableStateOf(null)

    /** Hides `HomeWordmark`'s text while the intro overlay owns the morphing wordmark. */
    var hideHomeWordmarkText: Boolean by mutableStateOf(true)

    /** 0f = hidden at screen center (scaled down), 1f = settled at normal resting ribbon position. */
    val ribbonProgress = Animatable(0f)

    /** 0f = hidden (scale 0.9, alpha 0), 1f = fully visible (scale 1.0, alpha 1.0). */
    val chromeProgress = Animatable(0f)

    suspend fun snapCompleted() {
        hideHomeWordmarkText = false
        ribbonProgress.snapTo(1f)
        chromeProgress.snapTo(1f)
    }
}

internal val LocalIntroRevealState = staticCompositionLocalOf<IntroRevealState?> { null }

/**
 * Revamped Game Space Intro:
 * 1. `0s..4s`: "AZenith" wordmark fades in slowly at center on a pitch-black screen.
 * 2. `0s..5s`: Thin ambient Material You glows drift slowly across the background and
 *    gradually grow brighter.
 * 3. `5s`: The wordmark morphs directly into `HomeWordmark`'s exact position/size while
 *    the dark backdrop fades out quickly, then the Game Ribbon rises/expands from center
 *    followed shortly by the rest of the Hub UI scaling up from 0.9 + fading in.
 */
@Composable
fun ZXGameSpaceIntro(
    onTransitionStart: () -> Unit = {},
    onFinished: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val reveal = LocalIntroRevealState.current

    var skipRequested by remember { mutableStateOf(false) }
    var introWordmarkBounds by remember { mutableStateOf<Rect?>(null) }

    val wordmarkAlpha = remember { Animatable(0f) }
    val wordmarkBreathScale = remember { Animatable(0.95f) }
    val glowBrightness = remember { Animatable(0f) }
    val glowPhase = remember { Animatable(0f) }

    val darkBgAlpha = remember { Animatable(1f) }
    val morphProgress = remember { Animatable(0f) }

    LaunchedEffect(skipRequested) {
        if (!skipRequested) {
            // Phase 1 (0s..5s): 4s slow wordmark fade-in + 5s drifting/brightening ambient glow.
            coroutineScope {
                launch {
                    wordmarkAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = WORDMARK_FADE_MS, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    wordmarkBreathScale.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = WORDMARK_FADE_MS, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    glowBrightness.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = GLOW_RAMP_MS, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    glowPhase.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = GLOW_RAMP_MS, easing = LinearEasing)
                    )
                }
            }
        } else {
            // Tap skip: bring wordmark to full opacity immediately before morphing.
            wordmarkAlpha.animateTo(1f, tween(140, easing = FastOutSlowInEasing))
            wordmarkBreathScale.snapTo(1f)
        }

        // Phase 2 (t = 5s): morph wordmark to HomeWordmark + fast dark backdrop fade-out
        // + staggered Hub reveal (Ribbon from center, then other UI elements from scale 0.9).
        onTransitionStart()
        coroutineScope {
            launch {
                darkBgAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = DARK_BG_FADE_OUT_MS, easing = FastOutSlowInEasing)
                )
            }
            launch {
                morphProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = WORDMARK_MORPH_MS, easing = FastOutSlowInEasing)
                )
                reveal?.hideHomeWordmarkText = false
                wordmarkAlpha.snapTo(0f)
            }
            if (reveal != null) {
                launch {
                    delay(RIBBON_DELAY_MS)
                    reveal.ribbonProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = 0.78f,
                            stiffness = 240f
                        )
                    )
                }
                launch {
                    delay(CHROME_DELAY_MS)
                    reveal.chromeProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = CHROME_REVEAL_MS, easing = FastOutSlowInEasing)
                    )
                }
            }
        }

        reveal?.snapCompleted()
        onFinished()
    }

    val primaryGlow = scheme.primary
    val tertiaryGlow = scheme.tertiary
    val wordmark = stringResource(R.string.app_name)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures {
                    if (!skipRequested) {
                        skipRequested = true
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Pitch-black backdrop + slowly drifting ambient glows that brighten over 5s,
        // then fade out quickly at second 5.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = darkBgAlpha.value }
                .background(Color.Black)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val intensity = glowBrightness.value
                if (intensity <= 0.002f) return@Canvas

                val t = glowPhase.value * (2f * PI.toFloat())
                val w = size.width
                val h = size.height
                val minDim = minOf(w, h)

                // Primary glow drifting smoothly across the upper-left / center-top arc
                val c1 = Offset(
                    x = w * (0.36f + 0.16f * sin(t * 0.65f)),
                    y = h * (0.38f + 0.14f * cos(t * 0.50f))
                )
                val r1 = minDim * (0.62f + 0.22f * intensity)
                val a1 = 0.04f + 0.28f * intensity
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to primaryGlow.copy(alpha = a1),
                            0.45f to primaryGlow.copy(alpha = a1 * 0.36f),
                            1.0f to Color.Transparent
                        ),
                        center = c1,
                        radius = r1
                    ),
                    radius = r1,
                    center = c1
                )

                // Secondary/tertiary glow drifting counter-phase in the lower-right
                val c2 = Offset(
                    x = w * (0.66f - 0.15f * cos(t * 0.55f)),
                    y = h * (0.64f - 0.14f * sin(t * 0.70f))
                )
                val r2 = minDim * (0.58f + 0.20f * intensity)
                val a2 = 0.03f + 0.22f * intensity
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to tertiaryGlow.copy(alpha = a2),
                            0.45f to tertiaryGlow.copy(alpha = a2 * 0.34f),
                            1.0f to Color.Transparent
                        ),
                        center = c2,
                        radius = r2
                    ),
                    radius = r2,
                    center = c2
                )
            }
        }

        // Centered "AZenith" wordmark that fades in over 4s and morphs at 5s directly
        // into HomeWordmark's exact measured window bounds.
        val m = morphProgress.value
        val textColor = lerp(Color.White, scheme.onSurface, m)
        Text(
            text = wordmark,
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 64.sp,
                lineHeight = 66.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-1.0).sp
            ),
            color = textColor,
            maxLines = 1,
            modifier = Modifier
                .onGloballyPositioned { coords ->
                    if (morphProgress.value < 0.001f) {
                        introWordmarkBounds = coords.boundsInWindow()
                    }
                }
                .graphicsLayer {
                    val progress = morphProgress.value
                    val start = introWordmarkBounds
                    val target = reveal?.homeWordmarkBounds
                    var tx = 0f
                    var ty = 0f
                    var morphScale = 1f
                    if (start != null && target != null && start.width > 1f && start.height > 1f) {
                        val scaleXRatio = target.width / start.width
                        val scaleYRatio = target.height / start.height
                        val targetScale = ((scaleXRatio + scaleYRatio) * 0.5f).coerceIn(0.35f, 1.5f)
                        morphScale = 1f + (targetScale - 1f) * progress
                        tx = (target.center.x - start.center.x) * progress
                        ty = (target.center.y - start.center.y) * progress
                    } else if (progress > 0f) {
                        // Graceful fallback if target bounds aren't measured yet.
                        morphScale = 1f - 0.22f * progress
                        alpha = wordmarkAlpha.value * (1f - progress)
                    }
                    val totalScale = morphScale * wordmarkBreathScale.value
                    scaleX = totalScale
                    scaleY = totalScale
                    translationX = tx
                    translationY = ty
                    if (start != null && target != null) {
                        alpha = wordmarkAlpha.value
                    }
                }
        )
    }
}
