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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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

private const val PRIMARY_COLS = 96
private const val PRIMARY_ROWS = 40
private const val VEIL_COLS = 72
private const val VEIL_ROWS = 28

/**
 * Single high-resolution zero-allocation 3D translucent Fresnel silk sheet evaluated in one
 * cache-friendly pass using exact analytic surface derivatives `dP/dx x dP/dz0` (no discrete
 * neighbor faceting). Submitted in one GPU `drawVertices(TRIANGLES)` call.
 */
private class SilkSheetLayer(
    private val cols: Int,
    private val rows: Int
) {
    private val vertCount = cols * rows
    private val indexCount = (cols - 1) * (rows - 1) * 6
    private val uTable = FloatArray(cols)
    private val axTable = FloatArray(cols)
    private val azTable = FloatArray(rows)
    private val envTable = FloatArray(rows)
    private val envDerivTable = FloatArray(rows)
    private val edgeFadeTable = FloatArray(rows)
    private val screenVerts = FloatArray(vertCount * 2)
    private val vertColors = IntArray(vertCount)
    private val indices = ShortArray(indexCount)

    init {
        for (c in 0 until cols) {
            val u = c / (cols - 1f)
            uTable[c] = u
            axTable[c] = u * 2f - 1f
        }
        for (r in 0 until rows) {
            val v = r / (rows - 1f)
            val az = v * 2f - 1f
            azTable[r] = az
            envTable[r] = 0.38f + 0.62f * cos(az * 1.15f)
            envDerivTable[r] = -0.62f * 1.15f * sin(az * 1.15f)
            edgeFadeTable[r] = sin(v * PI.toFloat()).coerceAtLeast(0f).pow(1.35f)
        }
        var idx = 0
        for (r in 0 until rows - 1) {
            val row0 = r * cols
            val row1 = (r + 1) * cols
            for (c in 0 until cols - 1) {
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
        paint: AndroidPaint,
        w: Float,
        h: Float,
        flowT: Float,
        opacity: Float,
        hm: Float,
        primary: Color,
        tertiary: Color,
        phaseOffset: Float,
        speedMul: Float,
        verticalShift: Float,
        widthScale: Float,
        opacityScale: Float
    ) {
        val t = flowT * speedMul
        val tiltSlope = 0.058f + (0.030f - 0.058f) * hm
        val k1 = 5.67726f * 0.306001f // LINE1.mnu FFD_SCALE1_X * LENGTH (~1.737)
        val k2 = (2.82755f + (3.20f - 2.82755f) * hm) * 1.05f
        val g1 = k1 * 1.4f
        val g2 = 2.82755f + (3.20f - 2.82755f) * hm
        val gz = 2.88782f
        val fx = 1.60f
        val fz = 1.50f
        val af = 0.145f * widthScale
        val azAmp = 0.18f * widthScale
        val perturb = 0.022f + 0.050f * hm
        val fresnelPower = 2.55f + (1.95f - 2.55f) * hm
        val baseVeil = (0.028f + 0.026f * hm) * opacityScale
        val brightness = (0.80f + 0.18f * hm) * opacityScale

        val phi1 = t * 0.44f + phaseOffset
        val phi2 = -t * 0.30f - phaseOffset * 0.7f
        val phiF = t * 0.40f + phaseOffset * 1.3f
        val psi1 = t * 0.52f + phaseOffset
        val psi2 = -t * 0.36f + phaseOffset * 0.5f
        val psiZ = t * 0.42f - phaseOffset

        val camZ = 2.85f
        val halfW = w * 0.5f
        val centerY = h * (0.58f + verticalShift)
        val scaleX = w * 0.62f
        val scaleY = h * 0.38f

        val pR = primary.red
        val pG = primary.green
        val pB = primary.blue
        val tR = tertiary.red
        val tG = tertiary.green
        val tB = tertiary.blue

        for (r in 0 until rows) {
            val az = azTable[r]
            val env = envTable[r]
            val envD = envDerivTable[r]
            val edgeFade = edgeFadeTable[r]
            val zCos = cos(az * gz + psiZ)
            val zSin = sin(az * gz + psiZ)
            val ffdZ = 0.055f * zCos
            val ffdZDerivZ = -0.055f * gz * zSin
            val rowOff = r * cols

            for (c in 0 until cols) {
                val u = uTable[c]
                val ax = axTable[c]

                val s1 = sin(ax * k1 + phi1)
                val c1 = cos(ax * k1 + phi1)
                val s2 = sin(ax * k2 + phi2)
                val c2 = cos(ax * k2 + phi2)

                val spine = 0.185f * s1 + 0.048f * c2
                val spineX = 0.185f * k1 * c1 - 0.048f * k2 * s2

                val fold = ax * fx + az * fz + phiF
                val sinF = sin(fold)
                val cosF = cos(fold)

                val ffd1Arg = ax * g1 + psi1
                val ffd2Arg = ax * g2 + az * gz + psi2
                val sinFfd2 = sin(ffd2Arg)

                val ffdY = 0.044f * sin(ffd1Arg) + perturb * cos(ffd2Arg)
                val ffdYX = 0.044f * g1 * cos(ffd1Arg) - perturb * g2 * sinFfd2
                val ffdYZ = -perturb * gz * sinFfd2

                val py = spine + af * sinF * env + ffdY
                val pz = az * 0.56f + azAmp * cosF + ffdZ

                // Exact analytic derivatives dP/dx = (1, pyX, pzX) and dP/dz0 = (0, pyZ, pzZ)
                val pyX = spineX + af * fx * cosF * env + ffdYX
                val pyZ = af * fz * cosF * env + af * sinF * envD + ffdYZ
                val pzX = -azAmp * fx * sinF
                val pzZ = 0.56f - azAmp * fz * sinF + ffdZDerivZ

                // Exact analytic normal N = dP/dx x dP/dz0
                val nx = pyX * pzZ - pzX * pyZ
                val ny = -pzZ
                val nz = pyZ
                val invLen = 1f / sqrt((nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-12f))
                val ndotv = abs(nz * invLen).coerceIn(0f, 1f)
                val fresnel = (1f - ndotv).pow(fresnelPower)

                val persp = camZ / (camZ + pz)
                val i = rowOff + c
                screenVerts[i * 2] = halfW + ax * scaleX * persp
                screenVerts[i * 2 + 1] = centerY + (py * persp + ax * tiltSlope) * scaleY

                val alphaF = ((fresnel * 0.56f + baseVeil) * edgeFade * opacity * brightness)
                    .coerceIn(0f, 0.88f)
                val tintR = pR + (tR - pR) * u
                val tintG = pG + (tG - pG) * u
                val tintB = pB + (tB - pB) * u
                val whiteMix = (0.48f + 0.50f * fresnel).coerceIn(0f, 1f)

                val aByte = (alphaF * 255f + 0.5f).toInt().coerceIn(0, 255)
                val rByte = ((tintR + (1f - tintR) * whiteMix) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val gByte = ((tintG + (1f - tintG) * whiteMix) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val bByte = ((tintB + (1f - tintB) * whiteMix) * 255f + 0.5f).toInt().coerceIn(0, 255)
                vertColors[i] = (aByte shl 24) or (rByte shl 16) or (gByte shl 8) or bByte
            }
        }

        canvas.drawVertices(
            AndroidCanvas.VertexMode.TRIANGLES,
            vertCount * 2,
            screenVerts,
            0,
            null,
            0,
            vertColors,
            0,
            indices,
            0,
            indexCount,
            paint
        )
    }
}

/**
 * Dual-layer HD 3D Fresnel silk renderer (96x40 primary sheet + 72x28 counter-phase gossamer veil)
 * with anti-aliased dithering and exact analytic normals.
 */
private class Ps3SilkWaveMesh {
    private val primaryLayer = SilkSheetLayer(PRIMARY_COLS, PRIMARY_ROWS)
    private val veilLayer = SilkSheetLayer(VEIL_COLS, VEIL_ROWS)
    private val paint = AndroidPaint().apply {
        isAntiAlias = true
        isDither = true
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
        val flowT = timeSec * 0.52f

        // Secondary gossamer veil slightly offset in phase & depth for lush liquid-silk layering
        veilLayer.updateAndDraw(
            canvas = canvas,
            paint = paint,
            w = w,
            h = h,
            flowT = flowT,
            opacity = opacity,
            hm = hm,
            primary = tertiary,
            tertiary = primary,
            phaseOffset = 1.85f,
            speedMul = 0.82f,
            verticalShift = 0.03f,
            widthScale = 1.18f,
            opacityScale = 0.52f
        )

        // Primary HD 96x40 silk sheet
        primaryLayer.updateAndDraw(
            canvas = canvas,
            paint = paint,
            w = w,
            h = h,
            flowT = flowT,
            opacity = opacity,
            hm = hm,
            primary = primary,
            tertiary = tertiary,
            phaseOffset = 0f,
            speedMul = 1.0f,
            verticalShift = 0f,
            widthScale = 1.0f,
            opacityScale = 1.0f
        )
    }
}

/**
 * Hardware-safe 2D `Path` PS3 XMB silk ribbon fallback for Android 13 and below (API <= 33).
 * Uses the exact same 3D silk projection & Fresnel math as [SilkSheetLayer], rendered as
 * thin overlapping translucent `Path` ribbons instead of `Canvas.drawVertices(TRIANGLES)` so
 * it matches the 3D mesh silhouette & silky folds without triggering native Skia/Mali crashes.
 */
private class LegacySilkWave2D {
    private val cols = 56
    private val strips = 9
    private val stripPath = Path()
    private val ridgePath = Path()
    private val xRows = Array(strips + 1) { FloatArray(cols) }
    private val yRows = Array(strips + 1) { FloatArray(cols) }
    private val rowAlpha = FloatArray(strips + 1)

    private fun drawSheet(
        scope: DrawScope,
        w: Float,
        h: Float,
        flowT: Float,
        opacity: Float,
        hm: Float,
        primary: Color,
        tertiary: Color,
        phaseOffset: Float,
        speedMul: Float,
        verticalShift: Float,
        widthScale: Float,
        opacityScale: Float
    ) {
        val t = flowT * speedMul
        val tiltSlope = 0.058f + (0.030f - 0.058f) * hm
        val k1 = 5.67726f * 0.306001f
        val k2 = (2.82755f + (3.20f - 2.82755f) * hm) * 1.05f
        val g1 = k1 * 1.4f
        val g2 = 2.82755f + (3.20f - 2.82755f) * hm
        val gz = 2.88782f
        val fx = 1.60f
        val fz = 1.50f
        val af = 0.145f * widthScale
        val azAmp = 0.18f * widthScale
        val perturb = 0.022f + 0.050f * hm
        val baseVeil = (0.028f + 0.026f * hm) * opacityScale
        val brightness = (0.80f + 0.18f * hm) * opacityScale

        val phi1 = t * 0.44f + phaseOffset
        val phi2 = -t * 0.30f - phaseOffset * 0.7f
        val phiF = t * 0.40f + phaseOffset * 1.3f
        val psi1 = t * 0.52f + phaseOffset
        val psi2 = -t * 0.36f + phaseOffset * 0.5f
        val psiZ = t * 0.42f - phaseOffset

        val camZ = 2.85f
        val halfW = w * 0.5f
        val centerY = h * (0.58f + verticalShift)
        val scaleX = w * 0.62f
        val scaleY = h * 0.38f

        for (r in 0..strips) {
            val v = r / strips.toFloat()
            val az = v * 2f - 1f
            val env = sin(v * PI.toFloat()).coerceIn(0f, 1f)
            val edgeFade = (env / 0.16f).coerceIn(0f, 1f)
            val zCos = cos(az * gz + psiZ)
            val ffdZ = 0.055f * zCos
            val xs = xRows[r]
            val ys = yRows[r]
            var fresnelSum = 0f

            for (c in 0 until cols) {
                val u = c / (cols - 1f)
                val ax = u * 2f - 1f
                val s1 = sin(ax * k1 + phi1)
                val s2 = sin(ax * k2 + phi2)
                val sf = sin(ax * fx + az * fz + phiF)
                val p1 = sin(ax * g1 + psi1)
                val p2 = cos(ax * g2 + psi2)

                val spineY = 0.14f * s1 + 0.07f * s2 + tiltSlope * ax
                val foldY = af * env * sf
                val ffdY = perturb * (p1 * 0.6f + p2 * 0.4f) + ffdZ
                val py = spineY + foldY + ffdY

                val pz = azAmp * az + 0.075f * env * cos(ax * fx + az * fz + phiF)
                val invD = 1f / (camZ - pz)
                xs[c] = halfW + ax * scaleX * invD * camZ
                ys[c] = centerY - py * scaleY * invD * camZ

                // Soft Fresnel emphasis near the fold edges (matches 3D normal grazing)
                val tiltApprox = abs(cos(ax * fx + az * fz + phiF))
                fresnelSum += (0.28f + 0.72f * tiltApprox)
            }
            val avgF = (fresnelSum / cols).coerceIn(0f, 1f)
            // Higher density near fold edges, softer veil in center (authentic PS3 silk look)
            val edgeBoost = 0.55f + 0.45f * (1f - env)
            rowAlpha[r] = ((avgF * 0.34f * edgeBoost + baseVeil) * edgeFade * opacity * brightness)
                .coerceIn(0f, 0.42f)
        }

        val leftTint = lerp(primary, Color.White, 0.58f)
        val rightTint = lerp(tertiary, Color.White, 0.58f)

        // Draw thin horizontal silk strips across the projected 3D sheet (zero hard ribbon edges)
        for (r in 0 until strips) {
            val a = ((rowAlpha[r] + rowAlpha[r + 1]) * 0.5f).coerceIn(0f, 0.38f)
            if (a <= 0.004f) continue
            val xTop = xRows[r]
            val yTop = yRows[r]
            val xBot = xRows[r + 1]
            val yBot = yRows[r + 1]

            stripPath.reset()
            stripPath.moveTo(xTop[0], yTop[0])
            for (c in 1 until cols) {
                stripPath.lineTo(xTop[c], yTop[c])
            }
            for (c in cols - 1 downTo 0) {
                stripPath.lineTo(xBot[c], yBot[c])
            }
            stripPath.close()

            scope.drawPath(
                path = stripPath,
                brush = Brush.horizontalGradient(
                    0.0f to leftTint.copy(alpha = a),
                    1.0f to rightTint.copy(alpha = a),
                    startX = 0f,
                    endX = w
                )
            )
        }

        // Subtle luminous silk fold crests along the upper & lower grazing edges
        val ridgeRows = intArrayOf(1, strips - 1)
        for (rr in ridgeRows) {
            val xs = xRows[rr]
            val ys = yRows[rr]
            val a = (opacity * 0.32f * opacityScale).coerceIn(0f, 0.45f)
            ridgePath.reset()
            ridgePath.moveTo(xs[0], ys[0])
            for (c in 1 until cols) {
                ridgePath.lineTo(xs[c], ys[c])
            }
            scope.drawPath(
                path = ridgePath,
                brush = Brush.horizontalGradient(
                    0.0f to leftTint.copy(alpha = a * 0.7f),
                    0.5f to Color.White.copy(alpha = a),
                    1.0f to rightTint.copy(alpha = a * 0.7f),
                    startX = 0f,
                    endX = w
                ),
                style = Stroke(width = 1.6f * scope.density, cap = StrokeCap.Round)
            )
        }
    }

    fun draw(
        scope: DrawScope,
        w: Float,
        h: Float,
        timeSec: Float,
        opacity: Float,
        hubMorph: Float,
        primary: Color,
        tertiary: Color
    ) {
        val hm = hubMorph.coerceIn(0f, 1f)
        val flowT = timeSec * 0.52f

        // Counter-phase gossamer veil
        drawSheet(
            scope = scope,
            w = w,
            h = h,
            flowT = flowT,
            opacity = opacity,
            hm = hm,
            primary = tertiary,
            tertiary = primary,
            phaseOffset = 1.85f,
            speedMul = 0.82f,
            verticalShift = 0.03f,
            widthScale = 1.18f,
            opacityScale = 0.55f
        )

        // Primary silk sheet
        drawSheet(
            scope = scope,
            w = w,
            h = h,
            flowT = flowT,
            opacity = opacity,
            hm = hm,
            primary = primary,
            tertiary = tertiary,
            phaseOffset = 0f,
            speedMul = 1.0f,
            verticalShift = 0f,
            widthScale = 1.0f,
            opacityScale = 1.0f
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
    val useLegacy2dWaves = Build.VERSION.SDK_INT <= Build.VERSION_CODES.TIRAMISU
    val mesh = remember(useLegacy2dWaves) { if (useLegacy2dWaves) null else Ps3SilkWaveMesh() }
    val legacyWave = remember(useLegacy2dWaves) { if (useLegacy2dWaves) LegacySilkWave2D() else null }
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
            if (legacyWave != null) {
                legacyWave.draw(
                    scope = this,
                    w = w,
                    h = h,
                    timeSec = t,
                    opacity = wAlpha,
                    hubMorph = hubMorph(),
                    primary = primaryColor,
                    tertiary = tertiaryColor
                )
            } else {
                mesh?.updateAndDraw(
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
