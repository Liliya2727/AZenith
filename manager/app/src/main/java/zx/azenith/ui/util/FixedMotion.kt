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

package zx.azenith.ui.util

import android.content.Context
import android.content.ContextWrapper
import android.provider.Settings
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect

/**
 * View animators multiply their duration by the system "Animator duration scale".
 * [fixedAnimDuration] pre-divides by that scale so the on-screen result stays at 1x.
 */
object FixedMotion {
    private const val GAME_SPACE_ACTIVITY_CLASS = "zx.azenith.ui.gamespace.ZXGameSpaceActivity"

    private fun systemScale(context: Context): Float = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)

    fun fixedAnimDuration(context: Context, baseMs: Long): Long {
        val scale = systemScale(context)
        if (scale <= 0f) return baseMs
        return (baseMs / scale).toLong().coerceAtLeast(1L)
    }

    /** Current system "Animator duration scale" (1f when unset/unreadable). */
    fun systemDurationScale(context: Context): Float = systemScale(context)

    /**
     * Scale a Compose spec will actually be evaluated under for [context]'s window.
     * GameSpace windows already run a recomposer carrying [FixedMotionDurationScale]
     * (installed by ZXGameSpaceActivity's WindowRecomposerFactory), so their effective
     * scale is 1f: compensating their specs by the system scale would apply it twice
     * (e.g. a 180ms shared-bounds fade becoming 360ms at system scale 0.5). Every other
     * window (manager, sidepanel service) uses the system scale. Detected by class name
     * to keep this util free of a dependency on the gamespace package.
     */
    private fun composeSpecScale(context: Context): Float {
        var node: Context? = context
        while (node != null) {
            if (node.javaClass.name == GAME_SPACE_ACTIVITY_CLASS) return 1f
            node = (node as? ContextWrapper)?.baseContext
        }
        return systemScale(context)
    }

    /**
     * Spec-side compensation for declarative animations (shared bounds fades, bounds
     * springs) whose specs run in the composition context, where [FixedMotionDurationScale]
     * cannot be installed. Compose evaluates a spec at `playTime = elapsed / systemScale`,
     * so a tween of `baseMs / systemScale` finishes after exactly `baseMs` real time.
     * At system scale 0 Compose jumps to the end regardless of any spec; the base value
     * is returned unchanged (that case can only be fixed at the coroutine-context level).
     * In GameSpace windows the effective scale is already 1 (see [composeSpecScale]),
     * so the base value passes through uncompensated.
     */
    fun fixedTweenDurationMs(context: Context, baseMs: Int): Int {
        val scale = composeSpecScale(context)
        if (scale <= 0f) return baseMs
        return (baseMs / scale).toInt().coerceAtLeast(1)
    }

    /**
     * Spring counterpart of [fixedTweenDurationMs]: a spring's trajectory depends on
     * `omega * playTime`, and playTime advances at `1 / systemScale` of real time, so
     * scaling stiffness (omega^2) by `systemScale^2` reproduces the intended trajectory
     * in real time. Damping ratio and visibility threshold are scale-free, unchanged.
     */
    fun fixedSpringStiffness(context: Context, baseStiffness: Float): Float {
        val scale = composeSpecScale(context)
        if (scale <= 0f) return baseStiffness
        return baseStiffness * scale * scale
    }

    /**
     * Drop-in replacement for the default `sharedBounds` bounds transform
     * (`SharedTransitionDefaults`: spring stiffness 400, no bounce, Rect visibility
     * threshold) with the stiffness compensated by [fixedSpringStiffness], so the
     * bounds morph keeps its designed timing at any system animator scale > 0.
     */
    fun fixedBoundsTransform(context: Context): BoundsTransform = BoundsTransform { _, _ ->
        spring(
            stiffness = fixedSpringStiffness(context, 400f),
            visibilityThreshold = Rect.VisibilityThreshold
        )
    }
}

/**
 * Compose counterpart of [FixedMotion.fixedAnimDuration]: installing this element
 * (scaleFactor 1f) in an animation coroutine's context replaces the system
 * MotionDurationScale the Recomposer propagates from "Animator duration scale", so
 * `tween`/`spring` durations (and spring frame stepping) always run at 1x, while plain
 * coroutine `delay()` — which was never scaled — stays in sync with them. At system
 * scale 0 the motion still plays instead of finishing on the next frame.
 */
val FixedMotionDurationScale: MotionDurationScale = object : MotionDurationScale {
    override val scaleFactor: Float = 1f
}
