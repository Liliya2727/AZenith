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
 * AGSL fragment shader combining the PS3 XMB `spline.elf` uniform cubic B-spline surface
 * math (19x19 control grid / FFD scale ratios / analytic Fresnel normal) with real Sony
 * `lines.qrc` `LINE1.mnu` presets (`iHubMorph = 0`: `coldboot1` crisp calm silk,
 * `iHubMorph = 1`: `night` lush wide-falloff XMB silk). Outputs premultiplied alpha.
 */
private const val PS3_XMB_WAVE_AGSL = """
    uniform float2 iResolution;
    uniform float iTime;
    uniform float iOpacity;
    uniform float iHubMorph;
    uniform float3 iPrimary;
    uniform float3 iTertiary;

    // Uniform cubic B-spline basis (matching spline.elf .rodata 0x8a10..0x920f)
    float evalBSpline(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t;
        float t3 = t2 * t;
        float b0 = (1.0 - 3.0 * t + 3.0 * t2 - t3) * 0.16666667;
        float b1 = (4.0 - 6.0 * t2 + 3.0 * t3) * 0.16666667;
        float b2 = (1.0 + 3.0 * t + 3.0 * t2 - 3.0 * t3) * 0.16666667;
        float b3 = t3 * 0.16666667;
        return p0 * b0 + p1 * b1 + p2 * b2 + p3 * b3;
    }

    // Uniform cubic B-spline derivative (matching spline.elf .rodata 0x9210..0x9a0f)
    float evalBSplineDeriv(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t;
        float d0 = (-3.0 + 6.0 * t - 3.0 * t2) * 0.16666667;
        float d1 = (-12.0 * t + 9.0 * t2) * 0.16666667;
        float d2 = (3.0 + 6.0 * t - 9.0 * t2) * 0.16666667;
        float d3 = (3.0 * t2) * 0.16666667;
        return p0 * d0 + p1 * d1 + p2 * d2 + p3 * d3;
    }

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / iResolution;
        float h = clamp(iHubMorph, 0.0, 1.0);

        // Real LINE1.mnu preset morph: coldboot1 (h=0) -> night (h=1)
        // ANG ROT: 18.12 deg (coldboot1) -> 10.0 deg (night)
        float tiltSlope = mix(0.068, 0.036, h);
        float x = uv.x;
        float tiltedY = uv.y - (x - 0.5) * tiltSlope;

        // TIMESTEP = 2 calm flow
        float t = iTime * 0.56;

        // Real LINE1.mnu FFD SCALE1 (5.677) & FFD SCALE2 (2.83 -> 3.20) + PERTURBATION (0.0 -> 0.10)
        float ffd1X = 5.67726 * 0.306001; // FFD_SCALE1_X * LENGTH (~1.737)
        float ffd2X = mix(2.82755, 3.20, h);
        float perturb = mix(0.0, 0.10, h);
        float brightness = mix(0.76, 0.96, h);
        float fresnelExp = mix(2.0, 0.72, h);
        float veilDecay = mix(0.046, 0.030, h); // night has wider, softer silk falloff

        // Evaluate 4-control-point cubic B-spline spine along X
        float sPos = x * 3.0;
        float seg = floor(sPos);
        float fracX = fract(sPos);
        float c0 = 0.056 * sin((seg - 1.0) * ffd1X + t * 0.78) + perturb * 0.18 * cos((seg - 1.0) * ffd2X - t * 0.52);
        float c1 = 0.056 * sin((seg + 0.0) * ffd1X + t * 0.78) + perturb * 0.18 * cos((seg + 0.0) * ffd2X - t * 0.52);
        float c2 = 0.056 * sin((seg + 1.0) * ffd1X + t * 0.78) + perturb * 0.18 * cos((seg + 1.0) * ffd2X - t * 0.52);
        float c3 = 0.056 * sin((seg + 2.0) * ffd1X + t * 0.78) + perturb * 0.18 * cos((seg + 2.0) * ffd2X - t * 0.52);

        float spine = 0.63 + evalBSpline(c0, c1, c2, c3, fracX);
        float spineSlope = evalBSplineDeriv(c0, c1, c2, c3, fracX);

        float silkAccum = 0.0;
        float crestAccum = 0.0;
        float tintMixAccum = 0.0;

        // 14 bicubic ribbon cross-sections with analytic Fresnel normal shading
        for (int i = 0; i < 14; i++) {
            float fi = float(i) / 13.0;
            float centered = (fi - 0.5) * 2.0; // -1.0 .. +1.0

            // FFD2 3D ribbon twist along X + cross-section
            float twistAngle = x * ffd2X * 0.85 + t * 0.52 + fi * 0.45;
            float ribbonHalfWidth = 0.088 + 0.030 * sin(x * ffd1X * 1.1 - t * 0.38);
            float yOffset = centered * ribbonHalfWidth * sin(twistAngle)
                + (0.016 + perturb * 0.10) * cos(x * ffd2X * 1.35 + t * 0.68 + fi * 2.1) * (1.0 - abs(centered) * 0.38);

            float strandY = spine + yOffset;
            float dPx = abs(tiltedY - strandY) * iResolution.y;

            // Analytic grazing-angle Fresnel from cross-section twist + spine derivative
            float nz = clamp(abs(cos(twistAngle)) * (1.0 - 0.35 * abs(centered)) / sqrt(1.0 + spineSlope * spineSlope), 0.02, 1.0);
            float fresnel = pow(1.0 - nz, fresnelExp);

            float filament = exp(-dPx * 0.46) * (0.24 + 0.76 * fresnel);
            float veil = exp(-dPx * veilDecay) * (0.095 + 0.035 * h);

            float isEdge = smoothstep(0.62, 1.0, abs(centered));
            float edgeCrest = exp(-dPx * 0.66) * isEdge * (0.48 + 0.22 * fresnel);

            silkAccum += (filament * 0.14 + veil);
            crestAccum += edgeCrest;
            tintMixAccum += (filament + veil) * fi;
        }

        float totalEnergy = (silkAccum + crestAccum) * brightness;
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
 * Per-particle seed combining `PlayStation-3-XMB` (`particles.js`) with real `lines.qrc`
 * `PARTICLES.mnu` physics:
 * - [flowDir]: ~17.4% counter-flow (`emit neg prob = 0.1739`) vs forward drift.
 * - [isFarBokeh]: rare soft far-plane bokeh orbs (`size far = 0.874`) vs sharp micro-sparks (`size middle`).
 * - [seedZ]: `pow(rand, 8) + 0.1` power-law size distribution.
 */
private data class WaveParticle(
    val seedX: Float,
    val seedY: Float,
    val seedZ: Float,
    val flowDir: Float,
    val isFarBokeh: Boolean,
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
        val counterFlow = rng.nextFloat() < 0.1739f // PARTICLES.mnu `emit neg prob`
        val farBokeh = rng.nextFloat() < 0.06f      // PARTICLES.mnu `size far` DoF bokeh
        val angleJitter = (rng.nextFloat() - 0.5f) * 0.45f
        WaveParticle(
            seedX = sx,
            seedY = sy,
            seedZ = sz,
            flowDir = if (counterFlow) -1f else 1f,
            isFarBokeh = farBokeh,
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
 * State channels ([waveTime], [waveAlpha], [particleScatter], [hubMorph]) are read inside the
 * `Canvas` draw lambda so callers can animate at full frame rate with zero per-frame recomposition.
 */
@Composable
fun ZXGameSpaceWaves(
    waveTime: () -> Float,
    modifier: Modifier = Modifier,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    tertiaryColor: Color = MaterialTheme.colorScheme.tertiary,
    waveAlpha: () -> Float = { DEFAULT_WAVE_MAX_OPACITY },
    particleScatter: () -> Float = { 0f },
    hubMorph: () -> Float = { 1f },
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
                agslShader.setFloatUniform("iHubMorph", hubMorph().coerceIn(0f, 1f))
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

                // Horizontal flow with seamless [0, 1) wrap (17.4% counter-flow per PARTICLES.mnu)
                val speedMag = (0.15f + sx * 0.35f) * p.flowDir
                val xUv = fract(pTime * speedMag / 15.0f + sy * 50.0f)
                // Vertical sine oscillation + subtle upward buoyancy (`gravity = -6.8e-5`)
                val yNdc = sin(pTime * (sy + 1.5f) / 4.0f + sx * 100.0f) /
                    ((5.2f - sx * 3.8f * sy) / ratio)
                val buoyancyOffset = fract(sy + pTime * 0.0045f) * 0.035f
                val yUv = PARTICLE_SPINE_Y + yNdc * 0.5f - buoyancyOffset

                // Dual-frequency shimmer mixed by vertical position, squared for crisp glints
                val opA = sin(pTime * (sx + 0.5f) * 12.0f + sy * 10.0f)
                val opB = sin(pTime * (sy + 1.5f) * 6.0f + sx * 4.0f)
                val mixT = (yNdc * 0.5f + 0.5f).coerceIn(0f, 1f)
                val opVar = (opA + (opB - opA) * mixT) * sx + sy
                val vAlpha = opVar * opVar * (1.0f - fract(sx + pTime * 0.00285223f))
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
                val haloColor = if (p.useTertiary) tertiaryColor else primaryColor
                val midColor = if (p.useTertiary) tertiaryMid else primaryMid

                if (p.isFarBokeh) {
                    // PARTICLES.mnu far-plane DoF bokeh orb: larger, soft defocused glow
                    val bokehRadius = (p.seedZ * 3.2f + 2.6f).dp.toPx() * sizeShrink
                    drawCircle(
                        color = haloColor.copy(alpha = (energy * 0.11f).coerceIn(0f, 0.28f)),
                        radius = bokehRadius,
                        center = center,
                        blendMode = BlendMode.Plus
                    )
                    drawCircle(
                        color = midColor.copy(alpha = (energy * 0.22f).coerceIn(0f, 0.42f)),
                        radius = bokehRadius * 0.62f,
                        center = center,
                        blendMode = BlendMode.Plus
                    )
                } else {
                    val outerRadius = (p.seedZ * 1.45f + 1.35f).dp.toPx() * sizeShrink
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
    hubMorph: () -> Float = { 1f },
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
        hubMorph = hubMorph,
        maxWaveOpacity = maxWaveOpacity,
        showParticles = showParticles,
        particleCount = particleCount
    )
}
