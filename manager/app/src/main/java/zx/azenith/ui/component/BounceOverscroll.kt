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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zx.azenith.ui.util.FixedMotionDurationScale

/**
 * Remembers a [BounceOverscrollFactory] modelled on iOS / Flutter
 * `BouncingScrollPhysics` + `AndroidGlideScrollPhysics`:
 *
 * - Normal scrolling keeps Android's native fling glide between list ends.
 * - Dragging past an edge applies viewport-proportional quadratic friction
 *   (`0.52 * (1 - fraction)^2`) directly to the visual offset.
 * - Releasing a pull or flinging into an edge runs a single critically-damped
 *   spring (`dampingRatio = 1f`, `stiffness = 200f`) with continuous
 *   `initialVelocity`, eliminating the pause/kink of two-stage bounce animations.
 */
@Composable
fun rememberBounceOverscrollFactory(): OverscrollFactory {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        BounceOverscrollFactory(scope = scope)
    }
}

private class BounceOverscrollFactory(
    private val scope: CoroutineScope
) : OverscrollFactory {

    override fun createOverscrollEffect(): OverscrollEffect =
        BounceOverscrollEffect(scope = scope)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BounceOverscrollFactory) return false
        return scope == other.scope
    }

    override fun hashCode(): Int = scope.hashCode()
}

/**
 * Dual-axis fluid bounce [OverscrollEffect].
 *
 * Stores the visual pixel translation directly in [overscrollX] / [overscrollY]
 * so the spring simulation runs undistorted in screen space on the graphics layer.
 */
private class BounceOverscrollEffect(
    private val scope: CoroutineScope
) : OverscrollEffect {

    private val overscrollX = Animatable(0f, visibilityThreshold = 0.5f)
    private val overscrollY = Animatable(0f, visibilityThreshold = 0.5f)

    private var viewportWidth = 1f
    private var viewportHeight = 1f

    override val isInProgress: Boolean
        get() = abs(overscrollX.value) > 0.5f ||
            abs(overscrollY.value) > 0.5f ||
            overscrollX.isRunning ||
            overscrollY.isRunning

    override val node: DelegatableNode = object : Modifier.Node(), LayoutModifierNode {
        override fun MeasureScope.measure(
            measurable: Measurable,
            constraints: Constraints
        ): MeasureResult {
            val placeable = measurable.measure(constraints)
            viewportWidth = placeable.width.coerceAtLeast(1).toFloat()
            viewportHeight = placeable.height.coerceAtLeast(1).toFloat()
            return layout(placeable.width, placeable.height) {
                placeable.placeRelativeWithLayer(0, 0) {
                    translationX = overscrollX.value
                    translationY = overscrollY.value
                }
            }
        }
    }

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset
    ): Offset {
        // 1. If pulled into overscroll and dragging back toward rest, move 1:1
        //    back to 0 before letting the list scroll so content stays glued to the finger.
        var preConsumedX = 0f
        var preConsumedY = 0f

        if (source == NestedScrollSource.UserInput) {
            val curX = overscrollX.value
            if (curX != 0f && delta.x != 0f && sign(curX) != sign(delta.x)) {
                val nextX = if (abs(delta.x) >= abs(curX)) 0f else curX + delta.x
                preConsumedX = nextX - curX
                snapAxis(overscrollX, nextX)
            }

            val curY = overscrollY.value
            if (curY != 0f && delta.y != 0f && sign(curY) != sign(delta.y)) {
                val nextY = if (abs(delta.y) >= abs(curY)) 0f else curY + delta.y
                preConsumedY = nextY - curY
                snapAxis(overscrollY, nextY)
            }
        }

        val preConsumed = Offset(preConsumedX, preConsumedY)
        val remainingForScroll = delta - preConsumed

        // 2. Let the scrollable (and nested scrollables like TopAppBar) consume normally.
        val consumedByScroll = performScroll(remainingForScroll)
        val leftover = remainingForScroll - consumedByScroll

        // 3. Apply quadratic viewport friction to any unconsumed user drag.
        if (source == NestedScrollSource.UserInput && (leftover.x != 0f || leftover.y != 0f)) {
            if (leftover.x != 0f) {
                val curX = overscrollX.value
                val dampedX = leftover.x * frictionFactor(abs(curX) / viewportWidth)
                val maxX = viewportWidth * MAX_OVERSCROLL_FRACTION
                snapAxis(overscrollX, (curX + dampedX).coerceIn(-maxX, maxX))
            }
            if (leftover.y != 0f) {
                val curY = overscrollY.value
                val dampedY = leftover.y * frictionFactor(abs(curY) / viewportHeight)
                val maxY = viewportHeight * MAX_OVERSCROLL_FRACTION
                snapAxis(overscrollY, (curY + dampedY).coerceIn(-maxY, maxY))
            }
            return preConsumed + consumedByScroll + leftover
        }

        return preConsumed + consumedByScroll
    }

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity
    ) {
        val curX = overscrollX.value
        val curY = overscrollY.value
        val hadPullX = abs(curX) > 0.5f
        val hadPullY = abs(curY) > 0.5f

        if (hadPullX || hadPullY) {
            // Released from an active overscroll pull: spring back to 0 while
            // preserving release velocity for seamless continuity.
            // FixedMotionDurationScale keeps the spring at 1x under any system animator
            // scale; applyToFling inherits the scrollable's context, which carries the
            // system MotionDurationScale and would stretch/skip the bounce.
            withContext(FixedMotionDurationScale) {
                coroutineScope {
                    if (hadPullX) {
                        val vX = releaseVelocity(velocity.x, curX, viewportWidth)
                        launch {
                            overscrollX.animateTo(
                                targetValue = 0f,
                                initialVelocity = vX,
                                animationSpec = bounceSpring
                            )
                        }
                    }
                    if (hadPullY) {
                        val vY = releaseVelocity(velocity.y, curY, viewportHeight)
                        launch {
                            overscrollY.animateTo(
                                targetValue = 0f,
                                initialVelocity = vY,
                                animationSpec = bounceSpring
                            )
                        }
                    }
                }
            }
            return
        }

        // Normal Android glide first, then single critically-damped spring bounce
        // on whatever velocity remains when hitting the end of the list.
        val consumed = performFling(velocity)
        val remaining = velocity - consumed

        val bounceX = abs(remaining.x) > FLING_VELOCITY_THRESHOLD
        val bounceY = abs(remaining.y) > FLING_VELOCITY_THRESHOLD
        if (!bounceX && !bounceY) return

        withContext(FixedMotionDurationScale) {
            coroutineScope {
                if (bounceX) {
                    val vX = (remaining.x * FLING_VELOCITY_SCALE)
                        .coerceIn(-viewportWidth * MAX_FLING_VELOCITY_FACTOR, viewportWidth * MAX_FLING_VELOCITY_FACTOR)
                    launch {
                        overscrollX.animateTo(
                            targetValue = 0f,
                            initialVelocity = vX,
                            animationSpec = bounceSpring
                        )
                    }
                }
                if (bounceY) {
                    val vY = (remaining.y * FLING_VELOCITY_SCALE)
                        .coerceIn(-viewportHeight * MAX_FLING_VELOCITY_FACTOR, viewportHeight * MAX_FLING_VELOCITY_FACTOR)
                    launch {
                        overscrollY.animateTo(
                            targetValue = 0f,
                            initialVelocity = vY,
                            animationSpec = bounceSpring
                        )
                    }
                }
            }
        }
    }

    private fun snapAxis(axis: Animatable<Float, *>, target: Float) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            axis.snapTo(target)
        }
    }

    private fun releaseVelocity(rawVelocity: Float, currentOffset: Float, viewportExtent: Float): Float {
        val scaled = if (rawVelocity != 0f && sign(rawVelocity) == sign(currentOffset)) {
            rawVelocity * frictionFactor(abs(currentOffset) / viewportExtent)
        } else {
            rawVelocity
        }
        val cap = viewportExtent * MAX_FLING_VELOCITY_FACTOR
        return scaled.coerceIn(-cap, cap)
    }

    companion object {
        private const val FLING_VELOCITY_THRESHOLD = 50f
        private const val FLING_VELOCITY_SCALE = 0.85f
        private const val MAX_OVERSCROLL_FRACTION = 0.5f
        private const val MAX_FLING_VELOCITY_FACTOR = 8f

        // Matches Flutter BouncingScrollPhysics (mass = 0.5, stiffness = 100, ratio = 1.0)
        // normalized to Compose's unit-mass spring (stiffness = 200, ratio = 1.0).
        private val bounceSpring = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 200f,
            visibilityThreshold = 0.5f
        )

        /**
         * Flutter BouncingScrollPhysics friction curve: 0.52 * (1 - fraction)^2.
         */
        private fun frictionFactor(overscrollFraction: Float): Float {
            val remaining = (1f - overscrollFraction).coerceIn(0f, 1f)
            return 0.52f * remaining * remaining
        }
    }
}
