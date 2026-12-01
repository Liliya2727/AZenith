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

import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

internal const val DYNAMIC_WAVES_ONLY_PREF = "gamespace_dynamic_waves_only"

private const val DEFAULT_WAVE_MAX_OPACITY = 0.85f
internal const val WAVE_PARTICLE_DEFAULT_COUNT = 360
private const val PARTICLE_FLOW_SPEED = 0.22f
private const val PARTICLE_OPACITY = 0.75f
private const val PARTICLE_SPINE_Y = 0.56f

private const val MESH_COLS = 56
private const val MESH_ROWS = 22
private const val MESH_VERTS = MESH_COLS * MESH_ROWS
private const val MESH_INDICES = (MESH_COLS - 1) * (MESH_ROWS - 1) * 6

/**
 * Zero-allocation 3D translucent Fresnel silk mesh matching the PlayStation 3 XMB
 * (`spline.elf` + `lines1.fpo` / `PlayStation-3-XMB/ps3xmbwave/spline.js`):
 *
 * Evaluates a continuous `56 x 22` 3D deformed silk sheet with perspective projection and
 * analytic per-vertex surface normals `N = normalize(dP/du x dP/dv)`. Flat camera-facing
 * regions remain nearly transparent while grazing 3D folds accumulate silky caustic white
 * highlights via `F = pow(1 - |N.z|, fresnelPower)`, submitted in a single GPU `drawVertices`
 * call across all Android API levels (10-16).
 */
private class Ps3SilkWaveMesh {
    val worldX = FloatArray(MESH_VERTS)
    val worldY = FloatArray(MESH_VERTS)
    val worldZ = FloatArray(MESH_VERTS)
    val edgeFade = FloatArray(MESH_VERTS)
    val screenVerts = FloatArray(MESH_VERTS * 2)
    val vertColors = IntArray(MESH_VERTS)
    val indices = ShortArray(MESH_INDICES)
    val paint = AndroidPaint().apply {
        isAntiAlias = false
        isDither = true
    }

    init {
        for (r in 0 until MESH_ROWS) {
            val v = r / (MESH_ROWS - 1f)
            val fade = sin(v * PI.toFloat()).coerceAtLeast(0f).pow(0.70f)
            val rowOff = r * MESH_COLS
            for (c in 0 until MESH_COLS) {
                edgeFade[rowOff + c] = fade
            }
        }
        var idx = 0
        for (r in 0 until MESH_ROWS - 1) {
            val row0 = r * MESH_COLS
            val row1 = (r + 1) * MESH_COLS
            for (c in 0 until MESH_COLS - 1) {
                val i00 = (row0 + c).toShort()
                val i10 = (row0 + c + 1).toShort()
                val i01 = (row1 + c).toShort()
                val i11 = (row1 + c + 1).toShort()
                indices[idx++] = i00
                indices[idx++] = i10
                indices[idx++] = i01
                indices[idx++] = i10
                indices[idx++] = i11
                indices[idx++] = i01
            }
        }
    }

    fun updateAndDraw(
        canvas: AndroidCanvas,
        w: Float,
        h: Float,
        timeSec: Float,
        opacity: Float,
        hubMorph: Float,
        primary: Color,
        tertiary: Color
    ) {
        val hm = hubMorph.coerceIn(0f, 1f)
        // Real LINE1.mnu preset morph: coldboot1 (hm=0) -> night (hm=1)
        val flowT = timeSec * 0.52f
        val tiltSlope = 0.062f + (0.032f - 0.062f) * hm
        val ffd1Freq = 5.67726f * 0.306001f // FFD_SCALE1_X * LENGTH (~1.737)
        val ffd2Freq = 2.82755f + (3.20f - 2.82755f) * hm
        val perturb = 0.025f + 0.055f * hm
        val fresnelPower = 3.6f + (2.7f - 3.6f) * hm
        val baseVeil = 0.032f + 0.028f * hm
        val brightness = 0.78f + 0.20f * hm

        val camZ = 2.35f
        val halfW = w * 0.5f
        val centerY = h * 0.58f
        val scaleX = w * 0.57f // slight horizontal overscan keeps ribbon edge-to-edge
        val scaleY = h * 0.54f

        // Pass 1: 3D deformed silk sheet vertices + perspective projection
        for (r in 0 until MESH_ROWS) {
            val v = r / (MESH_ROWS - 1f)
            val az = v * 2f - 1f
            val azEnv = 0.42f + 0.58f * cos(az * 1.15f)
            val rowOff = r * MESH_COLS
            for (c in 0 until MESH_COLS) {
                val u = c / (MESH_COLS - 1f)
                val ax = u * 2f - 1f

                // Primary B-spline-like undulating spine + FFD1/FFD2 3D fold twist
                val spine = 0.19f * sin(ax * ffd1Freq + flowT * 0.44f) +
                    0.052f * cos(ax * ffd2Freq * 1.05f - flowT * 0.30f)

                val foldPhase = ax * 1.65f + az * 1.55f + flowT * 0.40f
                val ffdY = 0.048f * sin(ax * ffd1Freq * 1.4f + flowT * 0.52f) +
                    perturb * cos(ax * ffd2Freq + az * 2.88782f - flowT * 0.36f)
                val ffdZ = 0.060f * cos(az * 2.88782f + flowT * 0.42f)

                val py = spine + 0.19f * sin(foldPhase) * azEnv + ffdY
                val pz = az * 0.58f + 0.22f * cos(foldPhase) + ffdZ

                val i = rowOff + c
                worldX[i] = ax
                worldY[i] = py
                worldZ[i] = pz

                val persp = camZ / (camZ + pz)
                val tilt = ax * tiltSlope
                screenVerts[i * 2] = halfW + ax * scaleX * persp
                screenVerts[i * 2 + 1] = centerY + (py * persp + tilt) * scaleY
            }
        }

        val pR = primary.red
        val pG = primary.green
        val pB = primary.blue
        val tR = tertiary.red
        val tG = tertiary.green
        val tB = tertiary.blue

        // Pass 2: Analytic 3D surface normals (dP/du x dP/dv) -> PS3 XMB Fresnel silk color
        for (r in 0 until MESH_ROWS) {
            val rPrev = (r - 1).coerceAtLeast(0) * MESH_COLS
            val rNext = (r + 1).coerceAtMost(MESH_ROWS - 1) * MESH_COLS
            val rowOff = r * MESH_COLS
            for (c in 0 until MESH_COLS) {
                val cPrev = (c - 1).coerceAtLeast(0)
                val cNext = (c + 1).coerceAtMost(MESH_COLS - 1)
                val i = rowOff + c
                val iL = rowOff + cPrev
                val iR = rowOff + cNext
                val iU = rPrev + c
                val iD = rNext + c

                val dux = worldX[iR] - worldX[iL]
                val duy = worldY[iR] - worldY[iL]
                val duz = worldZ[iR] - worldZ[iL]

                val dvx = worldX[iD] - worldX[iU]
                val dvy = worldY[iD] - worldY[iU]
                val dvz = worldZ[iD] - worldZ[iU]

                val nx = duy * dvz - duz * dvy
                val ny = duz * dvx - dux * dvz
                val nz = dux * dvy - duy * dvx
                val invLen = 1f / sqrt((nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-12f))

                val ndotv = abs(nz * invLen).coerceIn(0f, 1f)
                val fresnel = (1f - ndotv).pow(fresnelPower)

                val alphaF = ((fresnel * 0.64f + baseVeil) * edgeFade[i] * opacity * brightness)
                    .coerceIn(0f, 0.90f)

                // Grazing folds gleam crisp silk-white; mid-sheet carries soft Material theme tint
                val u = c / (MESH_COLS - 1f)
                val tintR = pR + (tR - pR) * u
                val tintG = pG + (tG - pG) * u
                val tintB = pB + (tB - pB) * u
                val whiteMix = (0.42f + 0.56f * fresnel).coerceIn(0f, 1f)

                val aByte = (alphaF * 255f + 0.5f).toInt().coerceIn(0, 255)
                val rByte = ((tintR + (1f - tintR) * whiteMix) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val gByte = ((tintG + (1f - tintG) * whiteMix) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val bByte = ((tintB + (1f - tintB) * whiteMix) * 255f + 0.5f).toInt().coerceIn(0, 255)
                vertColors[i] = (aByte shl 24) or (rByte shl 16) or (gByte shl 8) or bByte
            }
        }

        // Pass 3: Single GPU draw call for the entire 3D translucent silk sheet
        canvas.drawVertices(
            AndroidCanvas.VertexMode.TRIANGLES,
            MESH_VERTS * 2,
            screenVerts,
            0,
            null,
            0,
            vertColors,
            0,
            indices,
            0,
            MESH_INDICES,
            paint
        )
    }
}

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
 * Reusable PS3 XMB-inspired true 3D Fresnel silk mesh ribbon (`drawVertices`) with additive
 * sparkle particles.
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
    val mesh = remember { Ps3SilkWaveMesh() }
    val particles = remember(showParticles, particleCount) {
        if (showParticles) buildWaveParticles(particleCount) else emptyList()
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val safeMaxOpacity = maxWaveOpacity.coerceAtLeast(0.001f)
        val wAlpha = waveAlpha().coerceIn(0f, safeMaxOpacity)
        val t = waveTime()

        if (wAlpha > 0.002f) {
            mesh.updateAndDraw(
                canvas = drawContext.canvas.nativeCanvas,
                w = w,
                h = h,
                timeSec = t,
                opacity = wAlpha,
                hubMorph = hubMorph(),
                primary = primaryColor,
                tertiary = tertiaryColor
            )
        }

        if (!showParticles || particles.isEmpty()) return@Canvas

        // PS3 XMB sparkle particles (`particles.js` + `PARTICLES.mnu`):
        // bidirectional wrap flow (17.4% counter-flow), vertical sine spread + subtle buoyancy,
        // dual-frequency quadratic shimmer, DoF bokeh mix, and additive glow.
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

                val speedMag = (0.15f + sx * 0.35f) * p.flowDir
                val xUv = fract(pTime * speedMag / 15.0f + sy * 50.0f)
                val yNdc = sin(pTime * (sy + 1.5f) / 4.0f + sx * 100.0f) /
                    ((5.2f - sx * 3.8f * sy) / ratio)
                val buoyancyOffset = fract(sy + pTime * 0.0045f) * 0.035f
                val yUv = PARTICLE_SPINE_Y + yNdc * 0.5f - buoyancyOffset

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

        val cx = w * 0.5f
        val cy = h * 0.5f
        val halfSpan = (abs(dirX) * w + abs(dirY) * h) * 0.5f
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
