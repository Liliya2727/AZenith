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

package zx.azenith.ui.component

import androidx.compose.ui.res.stringResource
import zx.azenith.R
import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import zx.azenith.ui.theme.azShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private const val SPACE_SHOOTER_PREFS = "settings"
private const val KEY_HIGH_SCORE = "zenith_space_shooter_high_score"

private enum class BgMaterialShape {
    ROUNDED_SQUARE,
    DIAMOND,
    PILL,
    HEXAGON,
    FOUR_STAR
}

private enum class EnemyType {
    SCOUT,
    STRIKER,
    HEAVY
}

private enum class PowerUpKind(val label: String, val color: Color) {
    SPREAD("SPREAD +1", Color(0xFF4DD0E1)),
    RAPID("RAPID FIRE", Color(0xFFFFD54F)),
    SHIELD("SHIELD ON", Color(0xFF69F0AE))
}

private class BgShapeParticle(
    var x: Float,
    var y: Float,
    var size: Float,
    var speedFactor: Float,
    var angle: Float,
    var rotSpeed: Float,
    var alpha: Float,
    var shape: BgMaterialShape,
    var useTertiary: Boolean
)

private class SpeedLine(
    var x: Float,
    var y: Float,
    var baseLen: Float,
    var speedFactor: Float,
    var alpha: Float
)

private class Bullet(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float
)

private class EnemyBullet(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float
)

private class Enemy(
    var x: Float,
    var y: Float,
    var baseX: Float,
    var radius: Float,
    var hp: Int,
    var maxHp: Int,
    var speed: Float,
    var phase: Float,
    var shootCooldown: Float,
    var type: EnemyType
)

private class PowerUpBubble(
    var x: Float,
    var y: Float,
    var vy: Float,
    var phase: Float,
    var kind: PowerUpKind
)

private class Spark(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    var maxLife: Float,
    var color: Color
)

private class SpaceShooterEngine(
    initialBest: Int,
    private val onSaveBest: (Int) -> Unit,
    private val onHaptic: (Boolean) -> Unit
) {
    var width: Float = 0f
    var height: Float = 0f
    var density: Float = 2.5f

    var shipX: Float = 0f
    var shipY: Float = 0f
    var shipInitialized: Boolean = false
    var hasPlayerMoved: Boolean = false

    var elapsedSec: Float = 0f
    var fireCooldown: Float = 0f
    var spawnCooldown: Float = 0.6f
    var bubbleSafetyTimer: Float = 0f
    var invulnTimer: Float = 0f
    var thrusterPhase: Float = 0f

    var spreadLevel: Int = 1
    var rapidTimer: Float = 0f
    var hasShield: Boolean = false

    var score: Int = 0
    var bestScore: Int = initialBest
    var isGameOver: Boolean = false
    var isNewBest: Boolean = false

    var pickupBannerText: String? = null
    var pickupBannerColor: Color = Color.White
    var pickupBannerTimer: Float = 0f

    val bgShapes = mutableListOf<BgShapeParticle>()
    val speedLines = mutableListOf<SpeedLine>()
    val bullets = mutableListOf<Bullet>()
    val enemyBullets = mutableListOf<EnemyBullet>()
    val enemies = mutableListOf<Enemy>()
    val bubbles = mutableListOf<PowerUpBubble>()
    val sparks = mutableListOf<Spark>()

    // Reactive HUD snapshots — updated only on discrete events (score/powerup/game over).
    var hudScore by mutableIntStateOf(0)
    var hudBest by mutableIntStateOf(initialBest)
    var hudGameOver by mutableStateOf(false)
    var hudNewBest by mutableStateOf(false)
    var hudSpread by mutableIntStateOf(1)
    var hudRapidActive by mutableStateOf(false)
    var hudShieldActive by mutableStateOf(false)
    var hudPickupText by mutableStateOf<String?>(null)
    var hudPickupColor by mutableStateOf(Color.White)

    val speedMultiplier: Float
        get() = 1f + min(elapsedSec * 0.032f, 2.6f) + min(score / 1400f, 1.8f)

    fun onViewportSized(w: Float, h: Float, dens: Float) {
        val prevW = width
        val prevH = height
        width = w
        height = h
        density = dens
        if (w <= 0f || h <= 0f) return
        if (!shipInitialized || !hasPlayerMoved) {
            shipX = w * 0.5f
            shipY = h * 0.80f
            shipInitialized = true
        } else {
            shipX = shipX.coerceIn(24f * dens, (w - 24f * dens).coerceAtLeast(24f * dens))
            shipY = shipY.coerceIn(80f * dens, (h - 40f * dens).coerceAtLeast(80f * dens))
        }
        val sizeChangedSignificantly = abs(w - prevW) > 64f * dens || abs(h - prevH) > 64f * dens
        if (bgShapes.isEmpty() || (!hasPlayerMoved && sizeChangedSignificantly)) {
            seedBackground()
        }
    }

    private fun seedBackground() {
        bgShapes.clear()
        speedLines.clear()
        val shapes = BgMaterialShape.entries
        repeat(14) {
            bgShapes.add(
                BgShapeParticle(
                    x = Random.nextFloat() * width,
                    y = Random.nextFloat() * height,
                    size = (26f + Random.nextFloat() * 44f) * density,
                    speedFactor = 0.55f + Random.nextFloat() * 0.75f,
                    angle = Random.nextFloat() * 360f,
                    rotSpeed = (Random.nextFloat() - 0.5f) * 38f,
                    alpha = 0.06f + Random.nextFloat() * 0.08f,
                    shape = shapes[Random.nextInt(shapes.size)],
                    useTertiary = Random.nextBoolean()
                )
            )
        }
        repeat(36) {
            speedLines.add(
                SpeedLine(
                    x = Random.nextFloat() * width,
                    y = Random.nextFloat() * height,
                    baseLen = (14f + Random.nextFloat() * 28f) * density,
                    speedFactor = 0.7f + Random.nextFloat() * 1.1f,
                    alpha = 0.14f + Random.nextFloat() * 0.36f
                )
            )
        }
    }

    fun restart() {
        elapsedSec = 0f
        fireCooldown = 0.1f
        spawnCooldown = 0.55f
        bubbleSafetyTimer = 0f
        invulnTimer = 0f
        spreadLevel = 1
        rapidTimer = 0f
        hasShield = false
        score = 0
        isGameOver = false
        isNewBest = false
        pickupBannerText = null
        pickupBannerTimer = 0f
        bullets.clear()
        enemyBullets.clear()
        enemies.clear()
        bubbles.clear()
        sparks.clear()
        if (width > 0f && height > 0f) {
            shipX = width * 0.5f
            shipY = height * 0.80f
            shipInitialized = true
            hasPlayerMoved = false
        }
        syncHud()
    }

    fun moveShipBy(dx: Float, dy: Float) {
        if (isGameOver || width <= 0f || height <= 0f) return
        hasPlayerMoved = true
        val marginX = 22f * density
        val minY = 90f * density
        val maxY = height - 42f * density
        shipX = (shipX + dx).coerceIn(marginX, (width - marginX).coerceAtLeast(marginX))
        shipY = (shipY + dy).coerceIn(minY, maxY.coerceAtLeast(minY))
    }

    fun step(dtRaw: Float) {
        if (width <= 0f || height <= 0f) return
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        thrusterPhase += dt * 28f

        val spd = if (isGameOver) 0.45f else speedMultiplier
        updateBackground(dt, spd)
        updateSparks(dt)

        if (isGameOver) return

        elapsedSec += dt
        if (invulnTimer > 0f) invulnTimer = (invulnTimer - dt).coerceAtLeast(0f)

        var hudDirty = false
        if (rapidTimer > 0f) {
            rapidTimer = (rapidTimer - dt).coerceAtLeast(0f)
            if (rapidTimer == 0f) hudDirty = true
        }
        if (pickupBannerTimer > 0f) {
            pickupBannerTimer = (pickupBannerTimer - dt).coerceAtLeast(0f)
            if (pickupBannerTimer == 0f) {
                pickupBannerText = null
                hudDirty = true
            }
        }

        // Auto-fire
        fireCooldown -= dt
        if (fireCooldown <= 0f) {
            spawnBullets()
            fireCooldown = if (rapidTimer > 0f) 0.105f else 0.21f
        }

        // Enemy spawning (no boss; density & speed scale continuously)
        spawnCooldown -= dt
        if (spawnCooldown <= 0f) {
            spawnWave()
            val baseInterval = (0.98f - elapsedSec * 0.010f).coerceAtLeast(0.26f)
            spawnCooldown = baseInterval * (0.80f + Random.nextFloat() * 0.42f)
        }

        // Safety bubble timer so player regularly gets upgrades (reduced frequency)
        bubbleSafetyTimer += dt
        if (bubbleSafetyTimer >= 18f) {
            bubbleSafetyTimer = 0f
            spawnBubble(
                x = (36f * density) + Random.nextFloat() * (width - 72f * density).coerceAtLeast(1f),
                y = -24f * density
            )
        }

        // Update player bullets
        val bIter = bullets.iterator()
        while (bIter.hasNext()) {
            val b = bIter.next()
            b.x += b.vx * dt
            b.y += b.vy * dt
            if (b.y < -30f * density || b.x < -30f * density || b.x > width + 30f * density) {
                bIter.remove()
            }
        }

        val shipRadius = 18f * density

        // Update enemy bullets (red projectiles) & check player hit
        val ebIter = enemyBullets.iterator()
        while (ebIter.hasNext()) {
            val eb = ebIter.next()
            eb.x += eb.vx * dt
            eb.y += eb.vy * dt
            if (eb.y > height + 30f * density || eb.x < -30f * density || eb.x > width + 30f * density) {
                ebIter.remove()
                continue
            }
            val distShip = hypot(eb.x - shipX, eb.y - shipY)
            if (distShip <= shipRadius * 0.78f + 5f * density && invulnTimer <= 0f) {
                ebIter.remove()
                if (hasShield) {
                    hasShield = false
                    invulnTimer = 1.25f
                    emitSparks(shipX, shipY, PowerUpKind.SHIELD.color, 18)
                    onHaptic(true)
                    hudDirty = true
                } else {
                    isGameOver = true
                    emitSparks(shipX, shipY, Color(0xFFFF3B30), 28)
                    onHaptic(true)
                    hudDirty = true
                    break
                }
            }
        }
        if (isGameOver) {
            syncHud()
            return
        }

        // Update power-up bubbles & pickup check
        val bubIter = bubbles.iterator()
        while (bubIter.hasNext()) {
            val bub = bubIter.next()
            bub.phase += dt * 3.5f
            bub.y += bub.vy * dt
            bub.x = (bub.x + sin(bub.phase) * 28f * density * dt).coerceIn(22f * density, width - 22f * density)
            val dist = hypot(bub.x - shipX, bub.y - shipY)
            if (dist <= shipRadius + 18f * density) {
                applyPowerUp(bub.kind)
                emitSparks(bub.x, bub.y, bub.kind.color, 12)
                onHaptic(false)
                bubIter.remove()
                hudDirty = true
            } else if (bub.y > height + 36f * density) {
                bubIter.remove()
            }
        }

        // Update enemies & collisions
        val eIter = enemies.iterator()
        while (eIter.hasNext()) {
            val e = eIter.next()
            e.y += e.speed * dt
            if (e.type == EnemyType.STRIKER) {
                e.phase += dt * 2.4f
                e.x = (e.baseX + sin(e.phase) * 42f * density).coerceIn(e.radius, width - e.radius)
            }

            // Enemy firing (red bullets) while safely in upper/mid screen
            if (e.y in (28f * density)..(height * 0.65f)) {
                e.shootCooldown -= dt
                if (e.shootCooldown <= 0f) {
                    spawnEnemyShot(e)
                    e.shootCooldown = when (e.type) {
                        EnemyType.SCOUT -> 2.6f + Random.nextFloat() * 1.4f
                        EnemyType.STRIKER -> 2.0f + Random.nextFloat() * 1.1f
                        EnemyType.HEAVY -> 2.2f + Random.nextFloat() * 1.1f
                    }
                }
            }

            // Bullet hits
            var destroyed = false
            val hitIter = bullets.iterator()
            while (hitIter.hasNext()) {
                val b = hitIter.next()
                val dx = b.x - e.x
                val dy = b.y - e.y
                val hitR = e.radius + 6f * density
                if (dx * dx + dy * dy <= hitR * hitR) {
                    e.hp -= 1
                    hitIter.remove()
                    emitSparks(b.x, b.y, Color.White, 4)
                    if (e.hp <= 0) {
                        destroyed = true
                        break
                    }
                }
            }

            if (destroyed) {
                val pts = when (e.type) {
                    EnemyType.SCOUT -> 10
                    EnemyType.STRIKER -> 25
                    EnemyType.HEAVY -> 55
                }
                score += pts
                if (score > bestScore) {
                    bestScore = score
                    isNewBest = true
                    onSaveBest(bestScore)
                }
                val burstColor = when (e.type) {
                    EnemyType.SCOUT -> Color(0xFFFF6E6E)
                    EnemyType.STRIKER -> Color(0xFFFFB74D)
                    EnemyType.HEAVY -> Color(0xFFEA80FC)
                }
                emitSparks(e.x, e.y, burstColor, if (e.type == EnemyType.HEAVY) 16 else 9)
                if (Random.nextFloat() < if (e.type == EnemyType.HEAVY) 0.26f else 0.10f) {
                    bubbleSafetyTimer = 0f
                    spawnBubble(e.x, e.y)
                }
                eIter.remove()
                hudDirty = true
                continue
            }

            // Ship collision
            val distShip = hypot(e.x - shipX, e.y - shipY)
            if (distShip <= e.radius + shipRadius * 0.78f && invulnTimer <= 0f) {
                if (hasShield) {
                    hasShield = false
                    invulnTimer = 1.25f
                    emitSparks(shipX, shipY, PowerUpKind.SHIELD.color, 18)
                    emitSparks(e.x, e.y, Color.White, 10)
                    onHaptic(true)
                    eIter.remove()
                    hudDirty = true
                    continue
                } else {
                    isGameOver = true
                    emitSparks(shipX, shipY, Color.White, 28)
                    onHaptic(true)
                    hudDirty = true
                    break
                }
            }

            if (e.y > height + e.radius + 20f * density) {
                eIter.remove()
            }
        }

        if (hudDirty) {
            syncHud()
        }
    }

    private fun updateBackground(dt: Float, spd: Float) {
        val baseShapeSpeed = 75f * density * spd
        for (p in bgShapes) {
            p.y += baseShapeSpeed * p.speedFactor * dt
            p.angle = (p.angle + p.rotSpeed * dt) % 360f
            if (p.y > height + p.size) {
                p.y = -p.size
                p.x = Random.nextFloat() * width
            }
        }
        val baseLineSpeed = 340f * density * spd
        for (l in speedLines) {
            l.y += baseLineSpeed * l.speedFactor * dt
            val streakLen = l.baseLen * (0.75f + spd * 0.55f)
            if (l.y > height + streakLen) {
                l.y = -streakLen
                l.x = Random.nextFloat() * width
            }
        }
    }

    private fun updateSparks(dt: Float) {
        val iter = sparks.iterator()
        while (iter.hasNext()) {
            val s = iter.next()
            s.x += s.vx * dt
            s.y += s.vy * dt
            s.vx *= 0.96f
            s.vy *= 0.96f
            s.life -= dt
            if (s.life <= 0f) iter.remove()
        }
    }

    private fun spawnBullets() {
        val bulletSpeed = -680f * density
        val noseY = shipY - 22f * density
        when (spreadLevel) {
            1 -> {
                bullets.add(Bullet(shipX, noseY, 0f, bulletSpeed))
            }
            2 -> {
                val off = 9f * density
                bullets.add(Bullet(shipX - off, noseY + 4f * density, -22f * density, bulletSpeed))
                bullets.add(Bullet(shipX + off, noseY + 4f * density, 22f * density, bulletSpeed))
            }
            3 -> {
                bullets.add(Bullet(shipX, noseY, 0f, bulletSpeed))
                bullets.add(Bullet(shipX - 8f * density, noseY + 4f * density, -95f * density, bulletSpeed * 0.97f))
                bullets.add(Bullet(shipX + 8f * density, noseY + 4f * density, 95f * density, bulletSpeed * 0.97f))
            }
            else -> {
                val off = 7f * density
                bullets.add(Bullet(shipX - off, noseY, -36f * density, bulletSpeed))
                bullets.add(Bullet(shipX + off, noseY, 36f * density, bulletSpeed))
                bullets.add(Bullet(shipX - off * 1.8f, noseY + 5f * density, -130f * density, bulletSpeed * 0.95f))
                bullets.add(Bullet(shipX + off * 1.8f, noseY + 5f * density, 130f * density, bulletSpeed * 0.95f))
            }
        }
    }

    private fun spawnEnemyShot(e: Enemy) {
        val baseVy = (240f + min(elapsedSec * 2.2f, 110f)) * density
        val muzzleY = e.y + e.radius * 0.85f
        when (e.type) {
            EnemyType.SCOUT -> {
                if (elapsedSec >= 6f) {
                    enemyBullets.add(EnemyBullet(e.x, muzzleY, 0f, baseVy))
                }
            }
            EnemyType.STRIKER -> {
                val dx = shipX - e.x
                val dy = (shipY - muzzleY).coerceAtLeast(60f * density)
                val aimVx = ((dx / dy) * baseVy * 0.55f).coerceIn(-130f * density, 130f * density)
                enemyBullets.add(EnemyBullet(e.x, muzzleY, aimVx, baseVy * 1.05f))
            }
            EnemyType.HEAVY -> {
                val spreadVx = 70f * density
                enemyBullets.add(EnemyBullet(e.x - 8f * density, muzzleY, -spreadVx, baseVy * 0.95f))
                enemyBullets.add(EnemyBullet(e.x + 8f * density, muzzleY, spreadVx, baseVy * 0.95f))
            }
        }
    }

    private fun spawnWave() {
        val count = when {
            elapsedSec > 45f && Random.nextFloat() < 0.45f -> 3
            elapsedSec > 18f && Random.nextFloat() < 0.4f -> 2
            else -> 1
        }
        val spdScale = 1f + min(elapsedSec * 0.013f, 0.95f)
        repeat(count) { idx ->
            val roll = Random.nextFloat()
            val type = when {
                elapsedSec > 16f && roll < 0.18f -> EnemyType.HEAVY
                elapsedSec > 6f && roll < 0.48f -> EnemyType.STRIKER
                else -> EnemyType.SCOUT
            }
            val radius = when (type) {
                EnemyType.SCOUT -> 14f * density
                EnemyType.STRIKER -> 17f * density
                EnemyType.HEAVY -> 23f * density
            }
            val hp = when (type) {
                EnemyType.SCOUT -> 1
                EnemyType.STRIKER -> 2 + (elapsedSec / 45f).toInt()
                EnemyType.HEAVY -> 3 + (elapsedSec / 22f).toInt()
            }
            val speed = when (type) {
                EnemyType.SCOUT -> (125f + Random.nextFloat() * 50f) * density * spdScale
                EnemyType.STRIKER -> (100f + Random.nextFloat() * 40f) * density * spdScale
                EnemyType.HEAVY -> (70f + Random.nextFloat() * 25f) * density * spdScale
            }
            val initShootCd = when (type) {
                EnemyType.SCOUT -> 1.4f + Random.nextFloat() * 1.4f
                EnemyType.STRIKER -> 1.1f + Random.nextFloat() * 1.0f
                EnemyType.HEAVY -> 1.2f + Random.nextFloat() * 1.0f
            }
            val x = radius + Random.nextFloat() * (width - radius * 2f).coerceAtLeast(1f)
            val y = -radius - idx * 28f * density
            enemies.add(
                Enemy(
                    x = x,
                    y = y,
                    baseX = x,
                    radius = radius,
                    hp = hp,
                    maxHp = hp,
                    speed = speed,
                    phase = Random.nextFloat() * (2f * PI.toFloat()),
                    shootCooldown = initShootCd,
                    type = type
                )
            )
        }
    }

    private fun spawnBubble(x: Float, y: Float) {
        val candidates = buildList {
            if (spreadLevel < 4) {
                add(PowerUpKind.SPREAD)
                add(PowerUpKind.SPREAD)
            }
            add(PowerUpKind.RAPID)
            if (!hasShield) add(PowerUpKind.SHIELD)
        }
        val kind = candidates[Random.nextInt(candidates.size)]
        bubbles.add(
            PowerUpBubble(
                x = x.coerceIn(24f * density, (width - 24f * density).coerceAtLeast(24f * density)),
                y = y,
                vy = 95f * density,
                phase = Random.nextFloat() * 6.28f,
                kind = kind
            )
        )
    }

    private fun applyPowerUp(kind: PowerUpKind) {
        when (kind) {
            PowerUpKind.SPREAD -> {
                if (spreadLevel < 4) {
                    spreadLevel++
                    pickupBannerText = "SPREAD LV.$spreadLevel"
                } else {
                    score += 50
                    if (score > bestScore) {
                        bestScore = score
                        isNewBest = true
                        onSaveBest(bestScore)
                    }
                    pickupBannerText = "MAX SPREAD +50"
                }
            }
            PowerUpKind.RAPID -> {
                rapidTimer = 8.0f
                pickupBannerText = kind.label
            }
            PowerUpKind.SHIELD -> {
                hasShield = true
                pickupBannerText = kind.label
            }
        }
        pickupBannerColor = kind.color
        pickupBannerTimer = 1.5f
    }

    private fun emitSparks(x: Float, y: Float, color: Color, count: Int) {
        repeat(count) {
            val angle = Random.nextFloat() * 2f * PI.toFloat()
            val speed = (60f + Random.nextFloat() * 200f) * density
            val life = 0.25f + Random.nextFloat() * 0.35f
            sparks.add(
                Spark(
                    x = x,
                    y = y,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed,
                    life = life,
                    maxLife = life,
                    color = color
                )
            )
        }
    }

    private fun syncHud() {
        hudScore = score
        hudBest = bestScore
        hudGameOver = isGameOver
        hudNewBest = isNewBest
        hudSpread = spreadLevel
        hudRapidActive = rapidTimer > 0f
        hudShieldActive = hasShield
        hudPickupText = pickupBannerText
        hudPickupColor = pickupBannerColor
    }
}

@Composable
fun ZenithSpaceShooterContent(
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val scheme = MaterialTheme.colorScheme

    // Force white status/nav bar icons while playing on the pure black space backdrop,
    // and restore AZenithTheme's appearance when the game closes.
    val themeIsDark = scheme.surface.luminance() < 0.5f
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, view) }
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            controller?.isAppearanceLightStatusBars = !themeIsDark
            controller?.isAppearanceLightNavigationBars = !themeIsDark
        }
    }

    BackHandler(onBack = onClose)

    val prefs = remember { context.getSharedPreferences(SPACE_SHOOTER_PREFS, Context.MODE_PRIVATE) }
    val engine = remember {
        SpaceShooterEngine(
            initialBest = prefs.getInt(KEY_HIGH_SCORE, 0),
            onSaveBest = { newBest ->
                prefs.edit().putInt(KEY_HIGH_SCORE, newBest).apply()
            },
            onHaptic = { strong ->
                haptic.performHapticFeedback(
                    if (strong) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
                )
            }
        )
    }

    // Read ONLY inside Canvas draw scope so gameplay runs at 60/120fps with zero Compose recompositions.
    val frameTick = remember { mutableLongStateOf(0L) }

    LaunchedEffect(engine) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = (now - lastNanos) / 1_000_000_000f
                    engine.step(dt)
                }
                lastNanos = now
                frameTick.longValue = now
            }
        }
    }

    val primaryColor = scheme.primary
    val tertiaryColor = scheme.tertiary

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { sz: IntSize ->
                engine.onViewportSized(sz.width.toFloat(), sz.height.toFloat(), density.density)
            }
            .pointerInput(engine) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    engine.moveShipBy(dragAmount.x, dragAmount.y)
                }
            }
    ) {
        // Full-screen 2D game Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subscribe this draw pass to frameTick without triggering recomposition.
            val tick = frameTick.longValue
            if (tick < 0L) return@Canvas

            val d = density.density
            val spd = if (engine.isGameOver) 0.45f else engine.speedMultiplier

            // 1. Background Material Shapes (parallax)
            for (p in engine.bgShapes) {
                val baseColor = if (p.useTertiary) tertiaryColor else primaryColor
                val c = baseColor.copy(alpha = p.alpha)
                rotate(degrees = p.angle, pivot = Offset(p.x, p.y)) {
                    drawMaterialBgShape(p.shape, Offset(p.x, p.y), p.size, c, d)
                }
            }

            // 2. Speed Lines (streaks that lengthen & accelerate with speedMultiplier)
            for (l in engine.speedLines) {
                val len = l.baseLen * (0.75f + spd * 0.55f)
                drawLine(
                    color = Color.White.copy(alpha = l.alpha),
                    start = Offset(l.x, l.y),
                    end = Offset(l.x, l.y - len),
                    strokeWidth = (1.1f * d),
                    cap = StrokeCap.Round
                )
            }

            // 3. Power-up Bubbles
            for (bub in engine.bubbles) {
                drawPowerUpBubble(bub, d)
            }

            // 4. Player Bullets
            for (b in engine.bullets) {
                drawLine(
                    color = Color.White,
                    start = Offset(b.x, b.y),
                    end = Offset(b.x, b.y + 11f * d),
                    strokeWidth = 2.1f * d,
                    cap = StrokeCap.Round
                )
            }

            // 4b. Enemy Bullets (red projectiles)
            for (eb in engine.enemyBullets) {
                drawLine(
                    color = Color(0xFFFF3B30).copy(alpha = 0.32f),
                    start = Offset(eb.x, eb.y),
                    end = Offset(eb.x, eb.y - 12f * d),
                    strokeWidth = 5.2f * d,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFFFF3B30),
                    start = Offset(eb.x, eb.y),
                    end = Offset(eb.x, eb.y - 11f * d),
                    strokeWidth = 2.3f * d,
                    cap = StrokeCap.Round
                )
            }

            // 5. Enemies
            for (e in engine.enemies) {
                drawEnemy(e, d)
            }

            // 6. Explosion Sparks
            for (s in engine.sparks) {
                val a = (s.life / s.maxLife).coerceIn(0f, 1f)
                drawCircle(
                    color = s.color.copy(alpha = a),
                    radius = 2.2f * d * a + 0.8f * d,
                    center = Offset(s.x, s.y)
                )
            }

            // 7. Player Ship (simple crisp white outline fighter)
            if (!engine.isGameOver && engine.shipInitialized) {
                val blinkVisible = engine.invulnTimer <= 0f || ((engine.invulnTimer * 16f).toInt() % 2 == 0)
                if (blinkVisible) {
                    drawPlayerShip(
                        cx = engine.shipX,
                        cy = engine.shipY,
                        d = d,
                        thrusterPhase = engine.thrusterPhase,
                        accentColor = primaryColor,
                        hasShield = engine.hasShield
                    )
                }
            }
        }

        // Minimal HUD overlay (only recomposes on discrete score/power-up events)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = engine.hudScore.toString(),
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = stringResource(R.string.shooter_best_score, engine.hudBest),
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp
                )

                // Active feature badges
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    if (engine.hudSpread > 1) {
                        HudFeatPill("×${engine.hudSpread}", PowerUpKind.SPREAD.color)
                    }
                    if (engine.hudRapidActive) {
                        HudFeatPill("RAPID", PowerUpKind.RAPID.color)
                    }
                    if (engine.hudShieldActive) {
                        HudFeatPill("SHIELD", PowerUpKind.SHIELD.color)
                    }
                }
            }

            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = Color.White
                )
            }
        }

        // Power-up pickup toast pill
        AnimatedVisibility(
            visible = engine.hudPickupText != null && !engine.hudGameOver,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 72.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = engine.hudPickupColor.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, engine.hudPickupColor.copy(alpha = 0.8f))
            ) {
                Text(
                    text = engine.hudPickupText.orEmpty(),
                    color = engine.hudPickupColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Game Over overlay card
        AnimatedVisibility(
            visible = engine.hudGameOver,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = azShape(24.dp),
                color = Color(0xFF101014).copy(alpha = 0.94f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier
                    .padding(horizontal = 32.dp)
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.shooter_game_over),
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp
                    )

                    if (engine.hudNewBest) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = primaryColor.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, primaryColor)
                        ) {
                            Text(
                                text = stringResource(R.string.shooter_new_high_score),
                                color = primaryColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(R.string.shooter_score_label),
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 11.sp,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = engine.hudScore.toString(),
                                color = Color.White,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(R.string.shooter_best_label),
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 11.sp,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = engine.hudBest.toString(),
                                color = primaryColor,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onClose,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.dialog_exit_confirm_button), color = Color.White)
                        }
                        Button(
                            onClick = { engine.restart() },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1.2f)
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.common_retry))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudFeatPill(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.65f))
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

private fun DrawScope.drawMaterialBgShape(
    shape: BgMaterialShape,
    center: Offset,
    size: Float,
    color: Color,
    d: Float
) {
    val half = size / 2f
    val stroke = Stroke(width = 1.4f * d, join = StrokeJoin.Round)
    when (shape) {
        BgMaterialShape.ROUNDED_SQUARE -> {
            drawRoundRect(
                color = color,
                topLeft = Offset(center.x - half, center.y - half),
                size = Size(size, size),
                cornerRadius = CornerRadius(size * 0.28f, size * 0.28f),
                style = stroke
            )
        }
        BgMaterialShape.PILL -> {
            val w = size * 0.56f
            val h = size * 1.15f
            drawRoundRect(
                color = color,
                topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2f, w / 2f),
                style = stroke
            )
        }
        BgMaterialShape.DIAMOND -> {
            val path = Path().apply {
                moveTo(center.x, center.y - half)
                lineTo(center.x + half * 0.78f, center.y)
                lineTo(center.x, center.y + half)
                lineTo(center.x - half * 0.78f, center.y)
                close()
            }
            drawPath(path, color = color, style = stroke)
        }
        BgMaterialShape.HEXAGON -> {
            val path = Path().apply {
                for (i in 0 until 6) {
                    val rad = (i * 60.0 - 30.0) * PI / 180.0
                    val px = center.x + (cos(rad) * half).toFloat()
                    val py = center.y + (sin(rad) * half).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(path, color = color, style = stroke)
        }
        BgMaterialShape.FOUR_STAR -> {
            val inner = half * 0.36f
            val path = Path().apply {
                for (i in 0 until 8) {
                    val r = if (i % 2 == 0) half else inner
                    val rad = (i * 45.0) * PI / 180.0
                    val px = center.x + (cos(rad) * r).toFloat()
                    val py = center.y + (sin(rad) * r).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(path, color = color, style = stroke)
        }
    }
}

private fun DrawScope.drawPlayerShip(
    cx: Float,
    cy: Float,
    d: Float,
    thrusterPhase: Float,
    accentColor: Color,
    hasShield: Boolean
) {
    val outline = Stroke(width = 2.3f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)

    // Thruster flame pulse
    val flameLen = (9f + abs(sin(thrusterPhase)) * 7f) * d
    val flamePath = Path().apply {
        moveTo(cx - 5f * d, cy + 13f * d)
        lineTo(cx, cy + 13f * d + flameLen)
        lineTo(cx + 5f * d, cy + 13f * d)
    }
    drawPath(
        path = flamePath,
        color = accentColor.copy(alpha = 0.85f),
        style = Stroke(width = 1.8f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    // Main simple fighter hull outline (pure white)
    val hull = Path().apply {
        moveTo(cx, cy - 22f * d)              // Nose
        lineTo(cx + 7f * d, cy - 4f * d)      // Right fuselage
        lineTo(cx + 20f * d, cy + 13f * d)    // Right wingtip
        lineTo(cx + 16f * d, cy + 16f * d)    // Right wing trailing
        lineTo(cx + 6f * d, cy + 11f * d)     // Right inner notch
        lineTo(cx, cy + 15f * d)              // Center tail
        lineTo(cx - 6f * d, cy + 11f * d)     // Left inner notch
        lineTo(cx - 16f * d, cy + 16f * d)    // Left wing trailing
        lineTo(cx - 20f * d, cy + 13f * d)    // Left wingtip
        lineTo(cx - 7f * d, cy - 4f * d)      // Left fuselage
        close()
    }
    drawPath(path = hull, color = Color.White, style = outline)

    // Small cockpit line
    drawLine(
        color = Color.White.copy(alpha = 0.75f),
        start = Offset(cx, cy - 11f * d),
        end = Offset(cx, cy - 2f * d),
        strokeWidth = 1.6f * d,
        cap = StrokeCap.Round
    )

    // Active Shield bubble ring
    if (hasShield) {
        val pulse = 27f * d + sin(thrusterPhase * 0.25f) * 2f * d
        drawCircle(
            color = PowerUpKind.SHIELD.color.copy(alpha = 0.14f),
            radius = pulse,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = PowerUpKind.SHIELD.color.copy(alpha = 0.85f),
            radius = pulse,
            center = Offset(cx, cy),
            style = Stroke(width = 1.6f * d)
        )
    }
}

private fun DrawScope.drawEnemy(e: Enemy, d: Float) {
    val r = e.radius
    val stroke = Stroke(width = 2.0f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (e.type) {
        EnemyType.SCOUT -> {
            val path = Path().apply {
                moveTo(e.x, e.y + r)
                lineTo(e.x - r * 0.9f, e.y - r * 0.85f)
                lineTo(e.x, e.y - r * 0.45f)
                lineTo(e.x + r * 0.9f, e.y - r * 0.85f)
                close()
            }
            drawPath(path, color = Color(0xFFFF6E6E), style = stroke)
        }
        EnemyType.STRIKER -> {
            val path = Path().apply {
                moveTo(e.x, e.y - r)
                lineTo(e.x + r * 0.82f, e.y)
                lineTo(e.x, e.y + r)
                lineTo(e.x - r * 0.82f, e.y)
                close()
            }
            drawPath(path, color = Color(0xFFFFB74D), style = stroke)
            if (e.hp > 1) {
                drawCircle(Color(0xFFFFB74D).copy(alpha = 0.55f), radius = 3.2f * d, center = Offset(e.x, e.y))
            }
        }
        EnemyType.HEAVY -> {
            val path = Path().apply {
                for (i in 0 until 6) {
                    val rad = (i * 60.0 + 30.0) * PI / 180.0
                    val px = e.x + (cos(rad) * r).toFloat()
                    val py = e.y + (sin(rad) * r).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(path, color = Color(0xFFEA80FC), style = stroke)
            val hpFrac = (e.hp.toFloat() / e.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
            drawCircle(
                color = Color(0xFFEA80FC).copy(alpha = 0.25f + 0.55f * hpFrac),
                radius = r * 0.42f * hpFrac,
                center = Offset(e.x, e.y)
            )
        }
    }
}

private fun DrawScope.drawPowerUpBubble(bub: PowerUpBubble, d: Float) {
    val r = 15f * d
    val c = bub.kind.color
    val center = Offset(bub.x, bub.y)

    // Translucent bubble fill + crisp glowing ring
    drawCircle(color = c.copy(alpha = 0.16f), radius = r, center = center)
    drawCircle(color = c, radius = r, center = center, style = Stroke(width = 1.8f * d))
    // Bubble specular highlight dot
    drawCircle(
        color = Color.White.copy(alpha = 0.7f),
        radius = 2.2f * d,
        center = Offset(bub.x - r * 0.42f, bub.y - r * 0.42f)
    )

    // Crisp geometric icon inside bubble
    val iconStroke = Stroke(width = 1.7f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (bub.kind) {
        PowerUpKind.SPREAD -> {
            // 3 diverging rays
            drawLine(c, Offset(bub.x, bub.y + 5f * d), Offset(bub.x, bub.y - 6f * d), 1.7f * d, StrokeCap.Round)
            drawLine(c, Offset(bub.x, bub.y + 5f * d), Offset(bub.x - 5.5f * d, bub.y - 4.5f * d), 1.7f * d, StrokeCap.Round)
            drawLine(c, Offset(bub.x, bub.y + 5f * d), Offset(bub.x + 5.5f * d, bub.y - 4.5f * d), 1.7f * d, StrokeCap.Round)
        }
        PowerUpKind.RAPID -> {
            // Double upward chevron
            val p = Path().apply {
                moveTo(bub.x - 5f * d, bub.y + 1f * d)
                lineTo(bub.x, bub.y - 5f * d)
                lineTo(bub.x + 5f * d, bub.y + 1f * d)
                moveTo(bub.x - 5f * d, bub.y + 6f * d)
                lineTo(bub.x, bub.y)
                lineTo(bub.x + 5f * d, bub.y + 6f * d)
            }
            drawPath(p, color = c, style = iconStroke)
        }
        PowerUpKind.SHIELD -> {
            val p = Path().apply {
                moveTo(bub.x, bub.y - 6.5f * d)
                lineTo(bub.x + 5.5f * d, bub.y - 3.5f * d)
                lineTo(bub.x + 4.5f * d, bub.y + 3f * d)
                lineTo(bub.x, bub.y + 6.5f * d)
                lineTo(bub.x - 4.5f * d, bub.y + 3f * d)
                lineTo(bub.x - 5.5f * d, bub.y - 3.5f * d)
                close()
            }
            drawPath(p, color = c, style = iconStroke)
        }
    }
}
