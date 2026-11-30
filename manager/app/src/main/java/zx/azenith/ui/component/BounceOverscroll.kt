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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Remembers a [BounceOverscrollFactory] that replaces Android's default stretch
 * overscroll with a rubber-band spring bounce effect across all scrollables.
 */
@Composable
fun rememberBounceOverscrollFactory(
    maxOverscroll: Dp = 110.dp
): OverscrollFactory {
    val scope = rememberCoroutineScope()
    val maxOverscrollPx = with(LocalDensity.current) { maxOverscroll.toPx() }
    return remember(scope, maxOverscrollPx) {
        BounceOverscrollFactory(scope = scope, maxOverscrollPx = maxOverscrollPx)
    }
}

private class BounceOverscrollFactory(
    private val scope: CoroutineScope,
    private val maxOverscrollPx: Float
) : OverscrollFactory {

    override fun createOverscrollEffect(): OverscrollEffect =
        BounceOverscrollEffect(scope = scope, maxOverscrollPx = maxOverscrollPx)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BounceOverscrollFactory) return false
        return scope == other.scope && maxOverscrollPx == other.maxOverscrollPx
    }

    override fun hashCode(): Int = 31 * scope.hashCode() + maxOverscrollPx.hashCode()
}

/**
 * Dual-axis rubber-band bounce [OverscrollEffect].
 *
 * Translates the scrollable's graphics layer via [LayoutModifierNode] so overscroll
 * animation runs entirely on the render layer with zero relayout or recomposition.
 */
private class BounceOverscrollEffect(
    private val scope: CoroutineScope,
    private val maxOverscrollPx: Float
) : OverscrollEffect {

    private val overscrollX = Animatable(0f)
    private val overscrollY = Animatable(0f)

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
            return layout(placeable.width, placeable.height) {
                placeable.placeRelativeWithLayer(0, 0) {
                    translationX = rubberBand(overscrollX.value, maxOverscrollPx)
                    translationY = rubberBand(overscrollY.value, maxOverscrollPx)
                }
            }
        }
    }

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset
    ): Offset {
        // 1. If already pulled into overscroll and the user reverses direction,
        //    absorb that delta back toward 0 before scrolling content.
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

        // 3. Accumulate unconsumed user drag into the rubber-band pull.
        if (source == NestedScrollSource.UserInput && (leftover.x != 0f || leftover.y != 0f)) {
            if (leftover.x != 0f) {
                snapAxis(overscrollX, overscrollX.value + leftover.x)
            }
            if (leftover.y != 0f) {
                snapAxis(overscrollY, overscrollY.value + leftover.y)
            }
            return preConsumed + consumedByScroll + leftover
        }

        return preConsumed + consumedByScroll
    }

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity
    ) {
        val hadPullX = abs(overscrollX.value) > 0.5f
        val hadPullY = abs(overscrollY.value) > 0.5f

        if (hadPullX || hadPullY) {
            // Released from an active overscroll pull: spring smoothly back to rest.
            coroutineScope {
                if (hadPullX) {
                    launch {
                        overscrollX.animateTo(
                            targetValue = 0f,
                            animationSpec = releaseSpring
                        )
                    }
                }
                if (hadPullY) {
                    launch {
                        overscrollY.animateTo(
                            targetValue = 0f,
                            animationSpec = releaseSpring
                        )
                    }
                }
            }
            return
        }

        // Normal fling: let the scrollable decelerate first, then bounce on leftover velocity.
        val consumed = performFling(velocity)
        val remaining = velocity - consumed

        val bounceX = abs(remaining.x) > FLING_VELOCITY_THRESHOLD
        val bounceY = abs(remaining.y) > FLING_VELOCITY_THRESHOLD
        if (!bounceX && !bounceY) return

        coroutineScope {
            if (bounceX) {
                launch { animateImpactBounce(overscrollX, remaining.x) }
            }
            if (bounceY) {
                launch { animateImpactBounce(overscrollY, remaining.y) }
            }
        }
    }

    private fun snapAxis(axis: Animatable<Float, *>, target: Float) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            axis.snapTo(target)
        }
    }

    private suspend fun animateImpactBounce(
        axis: Animatable<Float, *>,
        remainingVelocity: Float
    ) {
        val impulse = (remainingVelocity * FLING_IMPULSE_SCALE)
            .coerceIn(-maxOverscrollPx * 1.4f, maxOverscrollPx * 1.4f)
        axis.animateTo(
            targetValue = impulse,
            animationSpec = impactSpring
        )
        axis.animateTo(
            targetValue = 0f,
            animationSpec = releaseSpring
        )
    }

    companion object {
        private const val FLING_VELOCITY_THRESHOLD = 150f
        private const val FLING_IMPULSE_SCALE = 0.045f

        private val impactSpring = spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        )

        private val releaseSpring = spring<Float>(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMediumLow
        )

        /**
         * Smooth asymptotic rubber-band curve: starts around 0.5x responsiveness
         * near 0 and asymptotically approaches [maxOffset] without hard clipping.
         */
        private fun rubberBand(rawOffset: Float, maxOffset: Float): Float {
            if (rawOffset == 0f || maxOffset <= 0f) return 0f
            val magnitude = abs(rawOffset)
            val damped = (maxOffset * magnitude) / (magnitude + maxOffset * 2f)
            return damped * sign(rawOffset)
        }
    }
}
