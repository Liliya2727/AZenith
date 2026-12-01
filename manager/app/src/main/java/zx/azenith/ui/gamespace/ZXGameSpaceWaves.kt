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

package zx.azenith.ui.gamespace

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

internal const val DYNAMIC_WAVES_ONLY_PREF = "gamespace_dynamic_waves_only"

private const val DEFAULT_WAVE_MAX_OPACITY = 0.85f
internal const val WAVE_PARTICLE_DEFAULT_COUNT = 360
private const val PARTICLE_FLOW_SPEED = 0.22f
private const val PARTICLE_OPACITY = 0.75f
private const val PARTICLE_SPINE_Y = 0.56f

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

private fun fract(v: Float): Float = v - floor(v)

/**
 * Per-particle seed matching PlayStation 3 XMB (`ps3xmbwave/particles.js`):
 * - [seedX], [seedY] in `(0, 1)` drive bidirectional horizontal flow, sinusoidal vertical
 *   confinement around the wave spine, and dual-frequency quadratic shimmer.
 * - [seedZ] follows `pow(rand, 8) + 0.1` so most particles are crisp micro-specks with rare
 *   larger bokeh glints.
 */
private data class WaveParticle(
    val seedX: Float,
    val seedY: Float,
    val seedZ: Float,
    val scatterCosJitter: Float,
    val scatterSinJitter: Float,
    val scatterDistance: Float,
    val useTertiary: Boolean
)

private fun buildWaveParticles(count: Int): List<WaveParticle> {
    val rng = Random(20261130)
    return List(count.coerceAtLeast(0)) {
        val sx = rng.nextFloat()
        val sy = rng.nextFloat().coerceAtLeast(0.001f)
        val sz = rng.nextDouble().pow(8.0).toFloat() + 0.1f
        val angleJitter = (rng.nextFloat() - 0.5f) * 0.45f
        WaveParticle(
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
 * Reusable PS3 XMB-inspired 3D-folded silk wave ribbon (AGSL RuntimeShader on Android 13+,
 * multi-ribbon Canvas fallback on Android 10-12) with additive sparkle particles.
 *
 * State channels ([waveTime], [waveAlpha], [particleScatter]) are read inside the `Canvas` draw
 * lambda so callers can animate at full frame rate with zero per-frame recomposition.
 */
@Composable
fun ZXGameSpaceWaves(
    waveTime: () -> Float,
    modifier: Modifier = Modifier,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    tertiaryColor: Color = MaterialTheme.colorScheme.tertiary,
    waveAlpha: () -> Float = { DEFAULT_WAVE_MAX_OPACITY },
    particleScatter: () -> Float = { 0f },
    maxWaveOpacity: Float = DEFAULT_WAVE_MAX_OPACITY,
    showParticles: Boolean = true,
    particleCount: Int = WAVE_PARTICLE_DEFAULT_COUNT
) {
    val particles = remember(showParticles, particleCount) {
        if (showParticles) buildWaveParticles(particleCount) else emptyList()
    }

    val agslShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(PS3_XMB_WAVE_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val agslBrush = remember(agslShader) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader != null) {
            ShaderBrush(agslShader)
        } else {
            null
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val safeMaxOpacity = maxWaveOpacity.coerceAtLeast(0.001f)
        val wAlpha = waveAlpha().coerceIn(0f, safeMaxOpacity)
        val t = waveTime()

        if (wAlpha > 0.002f) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader != null && agslBrush != null) {
                agslShader.setFloatUniform("iResolution", w, h)
                agslShader.setFloatUniform("iTime", t)
                agslShader.setFloatUniform("iOpacity", wAlpha)
                agslShader.setFloatUniform("iPrimary", primaryColor.red, primaryColor.green, primaryColor.blue)
                agslShader.setFloatUniform("iTertiary", tertiaryColor.red, tertiaryColor.green, tertiaryColor.blue)
                drawRect(brush = agslBrush)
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
                    val tint = if (idx == 1) tertiaryColor else primaryColor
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

        if (!showParticles || particles.isEmpty()) return@Canvas

        // PS3 XMB sparkle particles (ported from PlayStation-3-XMB `particles.js`):
        // bidirectional horizontal flow with wrap, vertical sine spread around the wave spine,
        // dual-frequency quadratic shimmer, power-law sizes, and additive glow; optionally
        // scatters radially outward when particleScatter > 0.
        val scatter = particleScatter().coerceIn(0f, 1f)
        val scatterFade = (1f - scatter).coerceIn(0f, 1f)
        val baseVis = if (scatter > 0.001f) {
            scatterFade
        } else {
            (wAlpha / safeMaxOpacity).coerceIn(0f, 1f)
        }
        if (baseVis > 0.005f) {
            val pTime = t * PARTICLE_FLOW_SPEED
            val aspect = w / h
            val ratio = aspect.coerceIn(1.25f, 2.0f) * 0.68f
            val spreadScale = scatter * scatter * 0.35f + scatter * 0.65f
            val sizeShrink = 1f - 0.30f * scatter
            val primaryMid = lerp(primaryColor, Color.White, 0.65f)
            val tertiaryMid = lerp(tertiaryColor, Color.White, 0.65f)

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
                val haloColor = if (p.useTertiary) tertiaryColor else primaryColor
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
}

/**
 * PlayStation 3 XMB-inspired smoothstep angled Material color gradient background.
 * Mirrors `ps3xmbwave/spline.js` (`g = u * u * (3 - 2 * u)` along an angled axis) using
 * the active Material 3 color scheme so it adapts automatically to Dynamic Color, Light,
 * Dark, and AMOLED themes.
 */
@Composable
fun ZXGameSpaceWavesGradientBackground(
    modifier: Modifier = Modifier,
    isAmoled: Boolean = false,
    angleDeg: Float = 102f
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f

    val startColor = when {
        isDark && isAmoled -> lerp(scheme.primaryContainer, scheme.primary, 0.25f)
        isDark -> lerp(scheme.primaryContainer, scheme.primary, 0.35f)
        else -> lerp(scheme.primaryContainer, scheme.primary, 0.22f)
    }
    val midColor = when {
        isDark && isAmoled -> lerp(Color.Black, scheme.tertiaryContainer, 0.28f)
        isDark -> lerp(scheme.surfaceContainerLow, scheme.tertiaryContainer, 0.35f)
        else -> lerp(scheme.surfaceContainerLow, scheme.tertiaryContainer, 0.30f)
    }
    val endColor = if (isDark && isAmoled) Color.Black else scheme.surfaceContainerLowest

    // Precompute 9 smoothstep-eased stops matching `mix(start, end, u*u*(3 - 2*u))`
    val stops = remember(startColor, midColor, endColor) {
        Array(9) { i ->
            val u = i / 8f
            val g = u * u * (3f - 2f * u)
            val color = if (g < 0.5f) {
                lerp(startColor, midColor, g * 2f)
            } else {
                lerp(midColor, endColor, (g - 0.5f) * 2f)
            }
            u to color
        }
    }

    val rad = angleDeg * (PI.toFloat() / 180f)
    val dirX = cos(rad)
    val dirY = sin(rad)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        // Project viewport center along the gradient angle so the gradient covers all 4 corners
        val cx = w * 0.5f
        val cy = h * 0.5f
        val halfSpan = (kotlin.math.abs(dirX) * w + kotlin.math.abs(dirY) * h) * 0.5f
        val start = Offset(cx - dirX * halfSpan, cy - dirY * halfSpan)
        val end = Offset(cx + dirX * halfSpan, cy + dirY * halfSpan)

        drawRect(
            brush = Brush.linearGradient(
                colorStops = stops,
                start = start,
                end = end
            )
        )
    }
}

/**
 * Self-animated continuous PS3 XMB Waves stage suitable for use as a live wallpaper option
 * in `ZXGameSpaceBackdrop`.
 */
@Composable
fun ZXGameSpaceWavesWallpaper(
    modifier: Modifier = Modifier,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    tertiaryColor: Color = MaterialTheme.colorScheme.tertiary,
    opacity: () -> Float = { DEFAULT_WAVE_MAX_OPACITY },
    maxWaveOpacity: Float = DEFAULT_WAVE_MAX_OPACITY,
    speed: Float = 1f,
    running: Boolean = true,
    showParticles: Boolean = true,
    particleCount: Int = WAVE_PARTICLE_DEFAULT_COUNT
) {
    var elapsedSeconds by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(running, speed) {
        if (!running) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    elapsedSeconds += dt * speed
                }
                lastNanos = frameNanos
            }
        }
    }

    ZXGameSpaceWaves(
        waveTime = { elapsedSeconds },
        modifier = modifier,
        primaryColor = primaryColor,
        tertiaryColor = tertiaryColor,
        waveAlpha = opacity,
        maxWaveOpacity = maxWaveOpacity,
        showParticles = showParticles,
        particleCount = particleCount
    )
}
