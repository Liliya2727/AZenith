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

import android.graphics.RuntimeShader
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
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
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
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

private const val WORDMARK_FADE_MS = 3000
private const val WAVE_FADE_IN_MS = 4200
private const val WAVE_MAX_OPACITY = 0.85f
private const val DARK_VEIL_MIN_OPACITY = 0.85f
private const val DARK_BG_FADE_OUT_MS = 320
private const val WORDMARK_MORPH_MS = 520
private const val BACKDROP_REVEAL_MS = 680
private const val PARTICLE_SCATTER_MS = 760
private const val RIBBON_DELAY_MS = 120L
private const val CHROME_DELAY_MS = 340L
private const val CHROME_REVEAL_MS = 380

/**
 * AGSL fragment shader inspired by the PlayStation 3 XMB (`spline.elf`) 3D-folded silk wave.
 * Projects 14 layered translucent silk strands edge-to-edge across the screen using
 * screen-pixel-accurate distance (`iResolution.y`) for razor-sharp HD filaments, natural
 * caustic folds where strands cross in perspective, and subtle 8-bit dithering to prevent
 * banding. Outputs premultiplied alpha.
 */
private const val PS3_XMB_WAVE_AGSL = """
    uniform float2 iResolution;
    uniform float iTime;
    uniform float iOpacity;
    uniform float3 iPrimary;
    uniform float3 iTertiary;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / iResolution;
        float x = uv.x;
        float t = iTime * 0.62;

        // Primary spine undulating continuously edge-to-edge across the lower-mid screen
        float spine = 0.64
            + 0.055 * sin(x * 2.8 + t * 0.85)
            + 0.028 * cos(x * 5.2 - t * 0.60);

        float silkAccum = 0.0;
        float crestAccum = 0.0;
        float tintMixAccum = 0.0;

        // 14 twisted ribbon cross-sections produce authentic PS3 XMB caustic silk folds
        for (int i = 0; i < 14; i++) {
            float fi = float(i) / 13.0;
            float centered = (fi - 0.5) * 2.0; // -1.0 .. +1.0

            // 3D ribbon twist along X + time so top/bottom edges fold across each other
            float twistAngle = x * 2.6 + t * 0.55 + fi * 0.45;
            float ribbonHalfWidth = 0.085 + 0.032 * sin(x * 1.9 - t * 0.40);
            float yOffset = centered * ribbonHalfWidth * sin(twistAngle)
                + 0.024 * cos(x * 4.1 + t * 0.72 + fi * 2.2) * (1.0 - abs(centered) * 0.4);

            float strandY = spine + yOffset;
            float dPx = abs(uv.y - strandY) * iResolution.y;

            // Sub-pixel HD silk filament + soft translucent veil
            float filament = exp(-dPx * 0.48) * (0.28 + 0.72 * abs(centered));
            float veil = exp(-dPx * 0.038) * 0.11;

            // Outer edges of the folded ribbon carry the signature crisp specular highlight
            float isEdge = smoothstep(0.65, 1.0, abs(centered));
            float edgeCrest = exp(-dPx * 0.68) * isEdge * 0.55;

            silkAccum += (filament * 0.14 + veil);
            crestAccum += edgeCrest;
            tintMixAccum += (filament + veil) * fi;
        }

        float totalEnergy = silkAccum + crestAccum;
        float localMix = clamp((tintMixAccum / max(silkAccum, 0.0001)) * 0.75 + x * 0.25, 0.0, 1.0);

        float3 baseTint = mix(iPrimary, iTertiary, localMix);
        float3 silkWhite = float3(0.96, 0.98, 1.0);

        // Caustic fold brightening where translucent strands overlap
        float foldBright = pow(clamp(totalEnergy * 0.72, 0.0, 1.4), 1.65);
        float3 col = mix(baseTint, silkWhite, clamp(crestAccum * 0.65 + foldBright * 0.28, 0.0, 0.85));

        // Subtle screen-space dithering to eliminate 8-bit gradient banding
        float dither = (fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5) / 255.0;

        float alpha = clamp((totalEnergy * 0.46 + foldBright * 0.18) * iOpacity + dither, 0.0, iOpacity);
        return half4(clamp(col, 0.0, 1.0) * alpha, alpha);
    }
"""

private const val PARTICLE_COUNT = 360
private const val PARTICLE_FLOW_SPEED = 0.22f
private const val PARTICLE_OPACITY = 0.75f
private const val PARTICLE_SPINE_Y = 0.56f

private fun fract(v: Float): Float = v - floor(v)

/**
 * Per-particle seed matching PlayStation 3 XMB (`ps3xmbwave/particles.js`):
 * - [seedX], [seedY] in `(0, 1)` drive bidirectional horizontal flow, sinusoidal vertical
 *   confinement around the wave spine, and dual-frequency quadratic shimmer.
 * - [seedZ] follows `pow(rand, 8) + 0.1` so most particles are crisp micro-specks with rare
 *   larger bokeh glints.
 */
private data class IntroParticle(
    val seedX: Float,
    val seedY: Float,
    val seedZ: Float,
    val scatterCosJitter: Float,
    val scatterSinJitter: Float,
    val scatterDistance: Float,
    val useTertiary: Boolean
)

private fun buildIntroParticles(count: Int = PARTICLE_COUNT): List<IntroParticle> {
    val rng = Random(20261130)
    return List(count) {
        val sx = rng.nextFloat()
        val sy = rng.nextFloat().coerceAtLeast(0.001f)
        val sz = rng.nextDouble().pow(8.0).toFloat() + 0.1f
        val angleJitter = (rng.nextFloat() - 0.5f) * 0.45f
        IntroParticle(
            seedX = sx,
            seedY = sy,
            seedZ = sz,
            scatterCosJitter = cos(angleJitter),
            scatterSinJitter = sin(angleJitter),
            scatterDistance = 0.38f + rng.nextFloat() * 0.55f,
            useTertiary = rng.nextBoolean()
        )
    }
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

    /** 0f = zoomed 1.03x + subtly blurred, 1f = crisp 1.00x resting wallpaper. */
    val backdropProgress = Animatable(0f)

    /** 0f = hidden at screen center (scaled down), 1f = settled at normal resting ribbon position. */
    val ribbonProgress = Animatable(0f)

    /** 0f = hidden (scale 0.9, alpha 0), 1f = fully visible (scale 1.0, alpha 1.0). */
    val chromeProgress = Animatable(0f)

    suspend fun snapCompleted() {
        hideHomeWordmarkText = false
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
    val particles = remember { buildIntroParticles() }

    val agslShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(PS3_XMB_WAVE_AGSL) }.getOrNull()
        } else {
            null
        }
    }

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

    val wordmarkAlpha = remember { Animatable(0f) }
    val wordmarkBreathScale = remember { Animatable(0.95f) }
    val waveAlpha = remember { Animatable(0f) }
    val waveTime = remember { Animatable(0f) }
    val particleScatter = remember { Animatable(0f) }

    val darkBgAlpha = remember { Animatable(1f) }
    val morphProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // Phase 1 (0s..5s): 3s slow wordmark fade-in, PS3 XMB wave fades in slowly to 85%
        // opacity, and dark veil slowly eases from 100% down to 85% opacity.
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
                waveAlpha.animateTo(
                    targetValue = WAVE_MAX_OPACITY,
                    animationSpec = tween(durationMillis = WAVE_FADE_IN_MS, easing = FastOutSlowInEasing)
                )
            }
            launch {
                darkBgAlpha.animateTo(
                    targetValue = DARK_VEIL_MIN_OPACITY,
                    animationSpec = tween(durationMillis = GAME_SPACE_INTRO_MS, easing = FastOutSlowInEasing)
                )
            }
            launch {
                waveTime.animateTo(
                    targetValue = 5.0f,
                    animationSpec = tween(durationMillis = GAME_SPACE_INTRO_MS, easing = LinearEasing)
                )
            }
        }

        // Phase 2 (t = 5s): morph wordmark to HomeWordmark + scatter particles outward +
        // fast dark backdrop & wave fade-out + wallpaper zoom-from-blur + staggered Hub reveal.
        onTransitionStart()
        coroutineScope {
            launch {
                waveTime.animateTo(
                    targetValue = 5.8f,
                    animationSpec = tween(durationMillis = PARTICLE_SCATTER_MS, easing = LinearEasing)
                )
            }
            launch {
                darkBgAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = DARK_BG_FADE_OUT_MS, easing = FastOutSlowInEasing)
                )
            }
            launch {
                waveAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = DARK_BG_FADE_OUT_MS + 100, easing = FastOutSlowInEasing)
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

        // PS3 XMB silky wave ribbon (AGSL RuntimeShader on Android 13+, Canvas fallback on Android 10-12)
        // + gently drifting sparkle particles that scatter outward when the UI reveals.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            val wAlpha = waveAlpha.value.coerceIn(0f, WAVE_MAX_OPACITY)
            val t = waveTime.value

            if (wAlpha > 0.002f) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader != null) {
                    agslShader.setFloatUniform("iResolution", w, h)
                    agslShader.setFloatUniform("iTime", t)
                    agslShader.setFloatUniform("iOpacity", wAlpha)
                    agslShader.setFloatUniform("iPrimary", primaryGlow.red, primaryGlow.green, primaryGlow.blue)
                    agslShader.setFloatUniform("iTertiary", tertiaryGlow.red, tertiaryGlow.green, tertiaryGlow.blue)
                    drawRect(brush = ShaderBrush(agslShader))
                } else {
                    // Android 10-12 smooth multi-ribbon Canvas fallback
                    val steps = 40
                    val specs = arrayOf(
                        floatArrayOf(0.66f, 3.2f, 5.8f, 0.055f, 0.022f, 0.75f, 0.0f),
                        floatArrayOf(0.71f, 2.7f, 4.9f, 0.062f, 0.026f, 0.62f, 2.1f),
                        floatArrayOf(0.62f, 3.8f, 6.4f, 0.044f, 0.018f, 0.88f, 4.3f)
                    )
                    specs.forEachIndexed { idx, s ->
                        val path = Path()
                        val startY = h * (s[0] + s[3] * sin(t * s[5] + s[6]) + s[4] * cos(-t * s[5] * 0.72f + s[6] * 1.4f))
                        path.moveTo(0f, startY)
                        for (i in 1..steps) {
                            val fx = i.toFloat() / steps
                            val y = h * (
                                s[0] +
                                    s[3] * sin(fx * s[1] + t * s[5] + s[6]) +
                                    s[4] * cos(fx * s[2] - t * s[5] * 0.72f + s[6] * 1.4f)
                                )
                            path.lineTo(w * fx, y)
                        }
                        path.lineTo(w, h)
                        path.lineTo(0f, h)
                        path.close()
                        val tint = if (idx == 1) tertiaryGlow else primaryGlow
                        drawPath(
                            path = path,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    tint.copy(alpha = 0.24f * wAlpha),
                                    tint.copy(alpha = 0.06f * wAlpha),
                                    Color.Transparent
                                ),
                                startY = h * (s[0] - 0.08f),
                                endY = h * (s[0] + 0.30f)
                            )
                        )
                    }
                }
            }

            // PS3 XMB sparkle particles (ported from PlayStation-3-XMB `particles.js`):
            // bidirectional horizontal flow with wrap, vertical sine confinement along the
            // wave spine, dual-frequency quadratic shimmer, power-law sizes, and additive glow;
            // scatters outward radially at t = 5s when the Hub reveals.
            val scatter = particleScatter.value
            val scatterFade = (1f - scatter).coerceIn(0f, 1f)
            val baseVis = if (scatter > 0.001f) {
                scatterFade
            } else {
                (wAlpha / WAVE_MAX_OPACITY).coerceIn(0f, 1f)
            }
            if (baseVis > 0.005f) {
                val pTime = t * PARTICLE_FLOW_SPEED
                val aspect = w / h
                val ratio = aspect.coerceIn(1.25f, 2.0f) * 0.68f
                val spreadScale = scatter * scatter * 0.35f + scatter * 0.65f
                val sizeShrink = 1f - 0.30f * scatter
                val primaryMid = lerp(primaryGlow, Color.White, 0.65f)
                val tertiaryMid = lerp(tertiaryGlow, Color.White, 0.65f)

                particles.forEach { p ->
                    val sx = p.seedX
                    val sy = p.seedY

                    // Horizontal bidirectional flow with seamless [0, 1) wrap
                    val xUv = fract(pTime * (sx - 0.5f) / 15.0f + sy * 50.0f)
                    // Vertical sine oscillation denser near the wave spine while reaching top/bottom edges
                    val yNdc = sin(pTime * (sy + 1.5f) / 4.0f + sx * 100.0f) /
                        ((5.2f - sx * 3.8f * sy) / ratio)
                    val yUv = PARTICLE_SPINE_Y + yNdc * 0.5f

                    // Dual-frequency shimmer mixed by vertical position, squared for crisp glints
                    val opA = sin(pTime * (sx + 0.5f) * 12.0f + sy * 10.0f)
                    val opB = sin(pTime * (sy + 1.5f) * 6.0f + sx * 4.0f)
                    val mixT = (yNdc * 0.5f + 0.5f).coerceIn(0f, 1f)
                    val opVar = (opA + (opB - opA) * mixT) * sx + sy
                    val vAlpha = opVar * opVar * (1.0f - fract(sx + pTime * 0.00285f))
                    val energy = vAlpha * PARTICLE_OPACITY * baseVis
                    if (energy <= 0.008f) return@forEach

                    var fx = xUv
                    var fy = yUv
                    if (spreadScale > 0.0001f) {
                        val dx = xUv - 0.5f
                        val dy = yUv - 0.5f
                        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(0.06f)
                        val nx = dx / len
                        val ny = dy / len
                        val dirX = nx * p.scatterCosJitter - ny * p.scatterSinJitter
                        val dirY = nx * p.scatterSinJitter + ny * p.scatterCosJitter
                        fx += dirX * p.scatterDistance * spreadScale
                        fy += dirY * p.scatterDistance * spreadScale
                    }

                    val px = w * fx
                    val py = h * fy
                    if (px < -40f || px > w + 40f || py < -40f || py > h + 40f) return@forEach

                    val center = Offset(px, py)
                    val outerRadius = (p.seedZ * 1.45f + 1.35f).dp.toPx() * sizeShrink
                    val haloColor = if (p.useTertiary) tertiaryGlow else primaryGlow
                    val midColor = if (p.useTertiary) tertiaryMid else primaryMid

                    // 3-layer additive concentric falloff approximating WebGL (1 - d)^2 sparkle
                    drawCircle(
                        color = haloColor.copy(alpha = (energy * 0.16f).coerceIn(0f, 0.45f)),
                        radius = outerRadius,
                        center = center,
                        blendMode = BlendMode.Plus
                    )
                    drawCircle(
                        color = midColor.copy(alpha = (energy * 0.42f).coerceIn(0f, 0.78f)),
                        radius = outerRadius * 0.58f,
                        center = center,
                        blendMode = BlendMode.Plus
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = (energy * 0.90f).coerceIn(0f, 1.0f)),
                        radius = outerRadius * 0.28f,
                        center = center,
                        blendMode = BlendMode.Plus
                    )
                }
            }
        }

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
