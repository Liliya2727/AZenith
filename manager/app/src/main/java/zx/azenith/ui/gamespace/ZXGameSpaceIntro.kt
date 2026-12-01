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

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import zx.azenith.R
import zx.azenith.ui.util.SoundEffectsState

/** Total pre-morph intro duration (5000ms). */
const val GAME_SPACE_INTRO_MS = 5000

/** Bundled Roboto Bold font so the AZenith wordmark looks identical across all ROMs and devices. */
internal val WordmarkRobotoBold = FontFamily(
    Font(R.font.roboto_bold, FontWeight.Bold)
)

private const val INITIAL_BLACK_HOLD_MS = 400L
private const val DARK_VEIL_START_DELAY_MS = INITIAL_BLACK_HOLD_MS + 100L
private const val DARK_VEIL_FADE_END_MS = 4500L
private const val DARK_VEIL_FADE_MS = (DARK_VEIL_FADE_END_MS - DARK_VEIL_START_DELAY_MS).toInt()
private const val DARK_VEIL_HOLD_OPACITY = 0.10f
private const val SCRIM_REVEAL_START_MS = 4800L
private const val SCRIM_REVEAL_MS = 880
private const val DARK_VEIL_HANDOFF_MS = 400
private const val WORDMARK_WIPE_MS = 1600
private const val WORDMARK_WIPE_BLUR_DP = 6f
private const val WAVE_FADE_IN_MS = 3800
private const val WAVE_MAX_OPACITY = 0.85f
private const val WAVE_FADE_OUT_MS = 420
private const val WORDMARK_MORPH_MS = 520
private const val BACKDROP_REVEAL_MS = 680
private const val PARTICLE_SCATTER_MS = 760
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

    /** 0f = full-bright intro wallpaper (UI scrim hidden), 1f = Hub UI dimming scrim active. */
    val scrimProgress = Animatable(0f)

    /** 0f = zoomed 1.03x + subtly blurred, 1f = crisp 1.00x resting wallpaper. */
    val backdropProgress = Animatable(0f)

    /** 0f = hidden at screen center (scaled down), 1f = settled at normal resting ribbon position. */
    val ribbonProgress = Animatable(0f)

    /** 0f = hidden (scale 0.9, alpha 0), 1f = fully visible (scale 1.0, alpha 1.0). */
    val chromeProgress = Animatable(0f)

    suspend fun snapCompleted() {
        hideHomeWordmarkText = false
        scrimProgress.snapTo(1f)
        backdropProgress.snapTo(1f)
        ribbonProgress.snapTo(1f)
        chromeProgress.snapTo(1f)
    }
}

internal val LocalIntroRevealState = staticCompositionLocalOf<IntroRevealState?> { null }

/**
 * Revamped PS3-XMB-inspired Game Space Intro:
 * 1. `0s..3s`: "AZenith" wordmark fades in slowly at center on a pitch-black screen while
 *    `R.raw.startup` plays.
 * 2. `0s..5s`: Silky PS3 XMB wave ribbon fades in slowly up to 85% opacity with gentle drifting
 *    particles, while the dark backdrop slowly eases from 100% down to 85% opacity.
 * 3. `5s`: The wordmark morphs directly into `HomeWordmark`'s exact position/size, the dark
 *    backdrop & wave fade out quickly, the particles scatter outward, the wallpaper un-zooms
 *    from blur (`1.03x -> 1.00x`), the Game Ribbon rises from center, and the Hub UI spawns.
 */
@Composable
fun ZXGameSpaceIntro(
    onTransitionStart: () -> Unit = {},
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val reveal = LocalIntroRevealState.current

    var introWordmarkBounds by remember { mutableStateOf<Rect?>(null) }

    DisposableEffect(Unit) {
        val player = if (SoundEffectsState.enabled.value) {
            runCatching {
                val vol = (SoundEffectsState.volume.intValue / 100f).coerceIn(0f, 1f)
                if (vol <= 0f) return@runCatching null
                val afd = context.resources.openRawResourceFd(R.raw.startup)
                MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    afd.close()
                    setVolume(vol, vol)
                    setOnCompletionListener { mp ->
                        runCatching { mp.release() }
                    }
                    prepare()
                    start()
                }
            }.getOrNull()
        } else {
            null
        }
        onDispose {
            runCatching {
                if (player?.isPlaying == true) player.stop()
                player?.release()
            }
        }
    }

    val wordmarkAlpha = remember { Animatable(1f) }
    val wordmarkWipe = remember { Animatable(0f) }
    val wordmarkBreathScale = remember { Animatable(0.97f) }
    val waveAlpha = remember { Animatable(0f) }
    val waveTime = remember { Animatable(0f) }
    val particleScatter = remember { Animatable(0f) }

    val darkBgAlpha = remember { Animatable(1f) }
    val morphProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // Schedule the UI scrim fade-in + final veil handoff at t = 4800ms so it begins
        // smoothly 200ms before Phase 2 without delaying Phase 2's 5000ms start.
        launch {
            delay(SCRIM_REVEAL_START_MS)
            launch {
                darkBgAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = DARK_VEIL_HANDOFF_MS, easing = FastOutSlowInEasing)
                )
            }
            if (reveal != null) {
                launch {
                    reveal.scrimProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = SCRIM_REVEAL_MS, easing = FastOutSlowInEasing)
                    )
                }
            }
        }

        // Phase 1 (0ms..5000ms):
        // - 0..400ms: full pitch-black hold before any animation starts
        // - 400ms: wave time/fade-in + wordmark full-opacity blurred wipe start
        // - 500..4500ms (100ms after wave starts): dark veil slowly lowers 100% -> 10%
        // - 4800ms: UI scrim starts fading in smoothly (scheduled above)
        coroutineScope {
            launch {
                delay(INITIAL_BLACK_HOLD_MS)
                launch {
                    waveAlpha.animateTo(
                        targetValue = WAVE_MAX_OPACITY,
                        animationSpec = tween(durationMillis = WAVE_FADE_IN_MS, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    wordmarkWipe.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = WORDMARK_WIPE_MS, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    wordmarkBreathScale.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = WORDMARK_WIPE_MS, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    val activeMs = (GAME_SPACE_INTRO_MS - INITIAL_BLACK_HOLD_MS).toInt()
                    waveTime.animateTo(
                        targetValue = activeMs / 1000f,
                        animationSpec = tween(durationMillis = activeMs, easing = LinearEasing)
                    )
                }
            }
            launch {
                delay(DARK_VEIL_START_DELAY_MS)
                darkBgAlpha.animateTo(
                    targetValue = DARK_VEIL_HOLD_OPACITY,
                    animationSpec = tween(durationMillis = DARK_VEIL_FADE_MS, easing = LinearEasing)
                )
            }
        }

        // Phase 2 (t = 5s): morph wordmark to HomeWordmark + scatter particles outward +
        // fast wave fade-out + wallpaper zoom-from-blur & UI scrim fade-in + staggered Hub reveal.
        onTransitionStart()
        coroutineScope {
            launch {
                waveTime.animateTo(
                    targetValue = waveTime.value + 0.8f,
                    animationSpec = tween(durationMillis = PARTICLE_SCATTER_MS, easing = LinearEasing)
                )
            }
            launch {
                waveAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = WAVE_FADE_OUT_MS, easing = FastOutSlowInEasing)
                )
            }
            launch {
                particleScatter.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = PARTICLE_SCATTER_MS, easing = FastOutSlowInEasing)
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
                    reveal.backdropProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = BACKDROP_REVEAL_MS, easing = FastOutSlowInEasing)
                    )
                }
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
                // Consume all touches while the intro runs so tapping cannot skip or leak through.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Dark veil: eases from 100% down to 85% opacity during the intro, then fades out quickly at 5s.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = darkBgAlpha.value }
                .background(Color.Black)
        )

        // PS3 XMB silky wave ribbon + additive sparkle particles that scatter outward at 5s.
        ZXGameSpaceWaves(
            waveTime = { waveTime.value },
            modifier = Modifier.fillMaxSize(),
            primaryColor = primaryGlow,
            tertiaryColor = tertiaryGlow,
            waveAlpha = { waveAlpha.value },
            particleScatter = { particleScatter.value },
            maxWaveOpacity = WAVE_MAX_OPACITY
        )

        // Centered "AZenith" wordmark that fades in over 3s and morphs at 5s directly
        // into HomeWordmark's exact measured window bounds.
        val m = morphProgress.value
        val textColor = lerp(Color.White, scheme.onSurface, m)
        Text(
            text = wordmark,
            style = MaterialTheme.typography.displayLarge.copy(
                fontFamily = WordmarkRobotoBold,
                fontSize = 46.sp,
                lineHeight = 48.sp,
                fontWeight = FontWeight.Bold,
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
                    val wipe = wordmarkWipe.value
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
                    // Offscreen compositing only during the soft-edge wipe mask reveal
                    compositingStrategy = if (wipe < 0.999f) {
                        CompositingStrategy.Offscreen
                    } else {
                        CompositingStrategy.Auto
                    }
                    // Subtle transition blur that clears smoothly as the wipe completes
                    val blurDp = (1f - wipe) * WORDMARK_WIPE_BLUR_DP
                    renderEffect = if (blurDp > 0.1f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val blurPx = blurDp * density
                        AndroidRenderEffect.createBlurEffect(
                            blurPx,
                            blurPx,
                            Shader.TileMode.DECAL
                        ).asComposeRenderEffect()
                    } else {
                        null
                    }
                }
                .drawWithContent {
                    val wipe = wordmarkWipe.value
                    if (wipe <= 0.001f) return@drawWithContent
                    drawContent()
                    if (wipe < 0.999f) {
                        val feather = 0.22f
                        val edge = wipe * (1f + feather)
                        val solidEnd = (edge - feather).coerceIn(0f, 0.999f)
                        val fadeEnd = edge.coerceIn(solidEnd + 0.0001f, 1f)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0f to Color.Black,
                                    solidEnd to Color.Black,
                                    fadeEnd to Color.Transparent,
                                    1f to Color.Transparent
                                )
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    }
                }
        )
    }
}
