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

import android.content.Context
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zx.azenith.R
import zx.azenith.ui.util.FixedMotionDurationScale
import zx.azenith.ui.util.SoundEffectsState
import zx.azenith.ui.util.TapHapticState

/** Total pre-morph intro duration (7000ms). */
const val GAME_SPACE_INTRO_MS = 7000

/** Bundled Roboto Bold font so the AZenith wordmark looks identical across all ROMs and devices. */
internal val WordmarkRobotoBold = FontFamily(
    Font(R.font.roboto_bold, FontWeight.Bold)
)

internal const val WAVE_RESTING_OPACITY = 0.72f
private const val INITIAL_BLACK_HOLD_MS = 700L
private const val WAVE_FADE_IN_MS = 500
private const val WAVE_MAX_OPACITY = 0.85f
private const val WAVE_FADE_OUT_MS = 420
private const val DARK_VEIL_START_DELAY_MS = 2000L
private const val DARK_VEIL_FADE_END_MS = 6500L
private const val DARK_VEIL_FADE_MS = (DARK_VEIL_FADE_END_MS - DARK_VEIL_START_DELAY_MS).toInt()
private const val DARK_VEIL_HOLD_OPACITY = 0.30f
private const val SCRIM_REVEAL_START_MS = 6800L
private const val SCRIM_REVEAL_MS = 880
private const val DARK_VEIL_HANDOFF_MS = 400
private const val WORDMARK_START_DELAY_MS = 2000L
private const val WORDMARK_REVEAL_MS = 2200
private const val WORDMARK_FOCUS_BLUR_DP = 7f
private const val WORDMARK_BLOOM_BLUR_DP = 12f
private val WordmarkFluidEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private const val WORDMARK_MORPH_MS = 520
private const val BACKDROP_REVEAL_MS = 680
private const val PARTICLE_SCATTER_MS = 760
private const val RIBBON_DELAY_MS = 100L
private const val RIBBON_REVEAL_MS = 780
private const val CHROME_DELAY_MS = 260L
private const val CHROME_REVEAL_MS = 620

/** Expressive PS5-style deceleration curve for staggered hub element entrances. */
internal val Ps5EntranceEasing = CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f)

/**
 * Evaluates a staggered sub-window `[start, start + span]` inside a normalized `[0f, 1f]`
 * linear master timeline, applying [Ps5EntranceEasing] to the clamped local progress.
 */
internal fun staggeredReveal(progress: Float, start: Float, span: Float): Float {
    if (progress <= start) return 0f
    if (progress >= start + span) return 1f
    val raw = ((progress - start) / span).coerceIn(0f, 1f)
    return Ps5EntranceEasing.transform(raw)
}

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

    /** 1f = full-black intro veil over Dynamic Waves Only gradient, 0f = clear. */
    val darkVeilAlpha = Animatable(1f)

    /** Opacity of the continuous backdrop wave in Dynamic Waves Only mode (0f -> 0.85f -> 0.72f). */
    val sharedWaveAlpha = Animatable(0f)

    /** 0f = zoomed 1.03x + subtly blurred (or wave close in Dynamic Waves Only), 1f = resting. */
    val backdropProgress = Animatable(0f)

    /** 0f = hidden at screen center (scaled down), 1f = settled at normal resting ribbon position. */
    val ribbonProgress = Animatable(0f)

    /** 0f = hidden (scale 0.9, alpha 0), 1f = fully visible (scale 1.0, alpha 1.0). */
    val chromeProgress = Animatable(0f)

    suspend fun snapCompleted() {
        hideHomeWordmarkText = false
        scrimProgress.snapTo(1f)
        darkVeilAlpha.snapTo(0f)
        sharedWaveAlpha.snapTo(WAVE_RESTING_OPACITY)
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
    val dynamicWavesOnly = remember {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getBoolean(DYNAMIC_WAVES_ONLY_PREF, false)
    }

    var introWordmarkBounds by remember { mutableStateOf<Rect?>(null) }
    val introCompletedNormally = remember { BooleanArray(1) }

    // Start startup.ogg immediately at 0ms and let it play through its full 9s duration
    // even after ZXGameSpaceIntro unmounts at ~5.76s; onDispose only stops it on early exit.
    val startupPlayer = remember {
        if (SoundEffectsState.enabled.value) {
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
                    setOnErrorListener { mp, _, _ ->
                        runCatching { mp.release() }
                        true
                    }
                    prepare()
                    start()
                }
            }.getOrNull()
        } else {
            null
        }
    }

    DisposableEffect(startupPlayer) {
        onDispose {
            val player = startupPlayer ?: return@onDispose
            if (!introCompletedNormally[0] || !runCatching { player.isPlaying }.getOrDefault(false)) {
                runCatching {
                    if (player.isPlaying) player.stop()
                    player.release()
                }
            }
        }
    }

    val wordmark = stringResource(R.string.app_name)

    val wordmarkAlpha = remember { Animatable(1f) }
    val wordmarkReveal = remember { Animatable(0f) }
    val waveAlpha = remember { Animatable(0f) }
    val waveTime = remember { Animatable(0f) }
    val particleScatter = remember { Animatable(0f) }

    val darkBgAlpha = remember { Animatable(1f) }
    val morphProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // FixedMotionDurationScale pins every tween/spring below (incl. reveal.*) to 1x:
        // without it the Recomposer's system MotionDurationScale stretches/shrinks them
        // with "Animator duration scale" while delay()s stay real-time, desyncing phases.
        withContext(FixedMotionDurationScale) {
            val activeDarkVeil = if (dynamicWavesOnly && reveal != null) reveal.darkVeilAlpha else darkBgAlpha
            val activeWaveAlpha = if (dynamicWavesOnly && reveal != null) reveal.sharedWaveAlpha else waveAlpha

            // Schedule the UI scrim fade-in + final veil handoff at t = 4800ms so it begins
            // smoothly 200ms before Phase 2 without delaying Phase 2's 5000ms start.
            launch {
                delay(SCRIM_REVEAL_START_MS)
                launch {
                    activeDarkVeil.animateTo(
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
            // - 0..700ms: full pitch-black hold before any animation starts
            // - 700..1200ms: wave fades in smoothly (500ms) while black screen holds at 100% until 1100ms
            // - 1100ms: dark veil begins fading 100% -> 30% (until 4500ms) and wordmark starts
            //   overlapping staggered typewriter reveal (next char begins at 50% of previous fade)
            // - 4800ms: UI scrim starts fading in smoothly (scheduled above)
            coroutineScope {
                launch {
                    delay(INITIAL_BLACK_HOLD_MS)
                    launch {
                        activeWaveAlpha.animateTo(
                            targetValue = WAVE_MAX_OPACITY,
                            animationSpec = tween(durationMillis = WAVE_FADE_IN_MS, easing = FastOutSlowInEasing)
                        )
                    }
                    if (!dynamicWavesOnly) {
                        launch {
                            val activeMs = (GAME_SPACE_INTRO_MS - INITIAL_BLACK_HOLD_MS).toInt()
                            waveTime.animateTo(
                                targetValue = activeMs / 1000f,
                                animationSpec = tween(durationMillis = activeMs, easing = LinearEasing)
                            )
                        }
                    }
                }
                launch {
                    delay(DARK_VEIL_START_DELAY_MS)
                    activeDarkVeil.animateTo(
                        targetValue = DARK_VEIL_HOLD_OPACITY,
                        animationSpec = tween(durationMillis = DARK_VEIL_FADE_MS, easing = LinearEasing)
                    )
                }
                // Single fluid wordmark reveal (2000..4200ms): unified light-glide, focus-pull,
                // and sine-bell bloom halo moving together as one continuous breath.
                launch {
                    delay(WORDMARK_START_DELAY_MS)
                    wordmarkReveal.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = WORDMARK_REVEAL_MS, easing = WordmarkFluidEasing)
                    )
                }
                if (dynamicWavesOnly) {
                    // Keep Phase 1 anchored to exactly GAME_SPACE_INTRO_MS when backdrop drives waveTime
                    launch { delay(GAME_SPACE_INTRO_MS.toLong()) }
                }
            }

            // Phase 2 (t = 5s):
            // - Normal mode: morph wordmark + scatter particles + fade wave out + un-zoom/un-blur wallpaper
            // - Dynamic Waves Only mode: keep the single continuous wave alive and gently pull it back
            //   via backdropProgress while settling its opacity from 0.85 -> 0.72.
            onTransitionStart()
            coroutineScope {
                if (dynamicWavesOnly) {
                    launch {
                        activeWaveAlpha.animateTo(
                            targetValue = WAVE_RESTING_OPACITY,
                            animationSpec = tween(durationMillis = BACKDROP_REVEAL_MS, easing = FastOutSlowInEasing)
                        )
                    }
                } else {
                    launch {
                        waveTime.animateTo(
                            targetValue = waveTime.value + 0.8f,
                            animationSpec = tween(durationMillis = PARTICLE_SCATTER_MS, easing = LinearEasing)
                        )
                    }
                    launch {
                        activeWaveAlpha.animateTo(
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
                            animationSpec = tween(
                                durationMillis = RIBBON_REVEAL_MS,
                                easing = LinearEasing
                            )
                        )
                    }
                    launch {
                        delay(CHROME_DELAY_MS)
                        reveal.chromeProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = CHROME_REVEAL_MS,
                                easing = LinearEasing
                            )
                        )
                    }
                }
            }

            reveal?.snapCompleted()
            introCompletedNormally[0] = true
            onFinished()
        }
    }

    val primaryGlow = scheme.primary
    val tertiaryGlow = scheme.tertiary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Consume all touches while the intro runs and suppress global tap haptic/sound.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        TapHapticState.suppressTap = true
                        TapHapticState.suppressSound = true
                        event.changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (!dynamicWavesOnly) {
            // Dark veil: eases from 100% down to 30% during intro, then hands off to UI scrim at 4800ms.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = darkBgAlpha.value }
                    .background(Color.Black)
            )

            // PS3 XMB silky wave ribbon (`coldboot1` preset) + additive sparkle particles that scatter at 7s.
            ZXGameSpaceWaves(
                waveTime = { waveTime.value },
                modifier = Modifier.fillMaxSize(),
                primaryColor = primaryGlow,
                tertiaryColor = tertiaryGlow,
                waveAlpha = { waveAlpha.value },
                particleScatter = { particleScatter.value },
                hubMorph = { 0f },
                maxWaveOpacity = WAVE_MAX_OPACITY
            )
        }

        // Centered "AZenith" wordmark: single continuous fluid reveal (2000..4200ms) combining
        // soft focus-pull (1.06x -> 1.00x, 7dp -> 0dp blur, +6dp -> 0dp drift), wide left-to-right
        // light glide, and gentle sine-bell bloom halo; then morphs at 7s into HomeWordmark.
        val m = morphProgress.value
        val textColor = lerp(Color.White, scheme.onSurface, m)
        val wordmarkStyle = MaterialTheme.typography.displayLarge.copy(
            fontFamily = WordmarkRobotoBold,
            fontSize = 46.sp,
            lineHeight = 48.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1.0).sp
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .onGloballyPositioned { coords ->
                    if (morphProgress.value < 0.001f) {
                        introWordmarkBounds = coords.boundsInWindow()
                    }
                }
                .graphicsLayer {
                    val rev = wordmarkReveal.value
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
                    // Organic focus-pull settle (1.06x -> 1.00x) + gentle 6dp upward float
                    val focusScale = 1f + 0.06f * (1f - rev)
                    val driftY = 6.dp.toPx() * (1f - rev) * (1f - progress)
                    val totalScale = morphScale * focusScale
                    scaleX = totalScale
                    scaleY = totalScale
                    translationX = tx
                    translationY = ty + driftY
                    if (start != null && target != null) {
                        alpha = wordmarkAlpha.value
                    }
                }
        ) {
            // Primary wordmark: focus-pull blur (7dp -> 0dp) + wide smooth left-to-right light glide
            Text(
                text = wordmark,
                style = wordmarkStyle,
                color = textColor,
                maxLines = 1,
                modifier = Modifier
                    .graphicsLayer {
                        val rev = wordmarkReveal.value
                        compositingStrategy = if (rev < 0.999f) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                        val focusBlurDp = (1f - rev) * (1f - rev) * WORDMARK_FOCUS_BLUR_DP
                        renderEffect = if (focusBlurDp > 0.1f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val blurPx = focusBlurDp * density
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
                        val rev = wordmarkReveal.value
                        if (rev <= 0.001f) return@drawWithContent
                        drawContent()
                        if (rev < 0.999f) {
                            val cx = size.width * (-0.20f + 0.75f * rev)
                            val cy = size.height * 0.45f
                            val radius = (size.width * (0.45f + 1.45f * rev)).coerceAtLeast(1f)
                            val peakAlpha = (rev * 1.35f).coerceIn(0f, 1f)
                            val midAlpha = (rev * rev * 1.15f).coerceIn(0f, 1f)
                            val edgeAlpha = (rev * rev * rev).coerceIn(0f, 1f)
                            drawRect(
                                brush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color.Black.copy(alpha = peakAlpha),
                                        0.52f to Color.Black.copy(alpha = midAlpha),
                                        1.00f to Color.Black.copy(alpha = edgeAlpha)
                                    ),
                                    center = Offset(cx, cy),
                                    radius = radius
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                    }
            )

            // Gentle sine-bell bloom halo rising & dissolving smoothly with the focus-pull
            Text(
                text = wordmark,
                style = wordmarkStyle,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    val rev = wordmarkReveal.value
                    val bell = if (rev in 0.001f..0.999f) sin(rev * PI.toFloat()).coerceAtLeast(0f) else 0f
                    alpha = bell * 0.38f
                    if (bell > 0.005f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val blurPx = WORDMARK_BLOOM_BLUR_DP * density
                        renderEffect = AndroidRenderEffect.createBlurEffect(
                            blurPx,
                            blurPx,
                            Shader.TileMode.DECAL
                        ).asComposeRenderEffect()
                    } else {
                        renderEffect = null
                    }
                }
            )
        }
    }
}
