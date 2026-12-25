/*
 * Copyright (C) 2026-2027 Rianixia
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

import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * The shape of the row being composed, so a focus outline can follow the row's
 * own corners.
 */
val LocalRowShape = compositionLocalOf<Shape> { RoundedCornerShape(4.dp) }

/**
 * True while the main pager is the screen on top of the nav stack.
 *
 * The pager's pages stay composed even when a subscreen is pushed over them, so
 * `LocalIsCurrentPagerPage` alone would let a hidden page keep answering
 * shortcut keys and scroll requests. Screens combine both before registering.
 */
val LocalMainPagerActive = compositionLocalOf { true }

/** Index of the pager page a screen is composed as; -1 outside the pager. */
val LocalPagerPageIndex = compositionLocalOf { -1 }

/** Active focus scope key for the current screen (e.g. "page:0" or per-screen id). */
val LocalGamepadFocusScope = compositionLocalOf<String?> { null }

/**
 * False for subtrees that must not participate in gamepad focus at all (e.g.
 * GameSpace while it is being reworked). The outline stays off, no activation
 * is published and screen entries do not seed focus. D-pad shortcuts and the
 * Activity's back/search keys are unaffected.
 */
val LocalGamepadFocusEnabled = compositionLocalOf { true }

/**
 * Every action a controller button can ask the UI to take.
 *
 * This enum is the vocabulary; [GamepadKeymap] is the only place a physical
 * keycode is turned into one of these, so remapping a button later means
 * editing that one `when` and nothing else.
 */
enum class GamepadAction {
    DPAD_UP, DPAD_DOWN, DPAD_LEFT, DPAD_RIGHT,
    CONFIRM,      // Cross / A          -> click or toggle the focused row
    BACK,         // Circle / B         -> close overlay -> close search -> pop
    SEARCH,       // Square / X         -> toggle search
    TOP_ACTION,   // Triangle / Y       -> toggle the action beside search
    PAGE_PREV,    // L1                 -> previous pager page
    PAGE_NEXT,    // R1                 -> next pager page
    NONE
}

/**
 * The single keycode -> action map.
 *
 * Android's standard gamepad keycodes are used, and the keyboard equivalents
 * (arrows, Enter, Escape) are aliases so a TV remote or a keyboard behaves the
 * same way. Remap a button by changing its line here.
 */
object GamepadKeymap {
    fun map(keyCode: Int): GamepadAction = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> GamepadAction.DPAD_UP
        KeyEvent.KEYCODE_DPAD_DOWN -> GamepadAction.DPAD_DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> GamepadAction.DPAD_LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> GamepadAction.DPAD_RIGHT

        // Cross / A. D-pad centre and Enter are the keyboard aliases, so a
        // focused row can also be activated from a remote.
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER -> GamepadAction.CONFIRM

        // Circle / B.
        KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_BUTTON_SELECT,
        KeyEvent.KEYCODE_ESCAPE -> GamepadAction.BACK

        // Square / X.
        KeyEvent.KEYCODE_BUTTON_X -> GamepadAction.SEARCH

        // Triangle / Y.
        KeyEvent.KEYCODE_BUTTON_Y -> GamepadAction.TOP_ACTION

        KeyEvent.KEYCODE_BUTTON_L1 -> GamepadAction.PAGE_PREV
        KeyEvent.KEYCODE_BUTTON_R1 -> GamepadAction.PAGE_NEXT
        else -> GamepadAction.NONE
    }

    /** KeyUps that have to be swallowed so a handled shortcut cannot fire twice. */
    fun consumesKeyUp(action: GamepadAction): Boolean = when (action) {
        GamepadAction.BACK,
        GamepadAction.SEARCH,
        GamepadAction.TOP_ACTION,
        GamepadAction.PAGE_PREV,
        GamepadAction.PAGE_NEXT,
        GamepadAction.CONFIRM -> true
        else -> false
    }
}

/**
 * D-pad, TV-remote and gamepad state for the whole app.
 */
object GamepadInput {
    /** True while a d-pad / gamepad is driving the UI. A finger going down clears it. */
    var dpadMode: Boolean by mutableStateOf(false)
        private set

    /** A gamepad or d-pad-capable device is attached. */
    var controllerConnected: Boolean by mutableStateOf(false)
        private set

    val active: Boolean get() = dpadMode

    fun onDpadKey() {
        if (!dpadMode) dpadMode = true
    }

    fun onTouch() {
        if (dpadMode) dpadMode = false
    }

    fun onControllerPresence(connected: Boolean) {
        if (controllerConnected != connected) controllerConnected = connected
    }

    fun hasDpadDevice(): Boolean = InputDevice.getDeviceIds().any { id ->
        val device = InputDevice.getDevice(id) ?: return@any false
        if (!device.isEnabled || device.isVirtual) return@any false
        val sources = device.sources
        sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            (sources and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD && device.isExternal)
    }
}

/**
 * Right stick scroll (vertical). Positive = scroll down.
 *
 * Values below [REST_SNAP] are treated as rest, so a worn stick that never
 * quite returns to zero cannot make the list creep.
 */
object GamepadStickScroll {
    const val DEADZONE = 0.15f
    private const val REST_SNAP = 0.04f

    var axisY by mutableStateOf(0f)
        private set

    /** Called from the Activity's dispatchGenericMotionEvent. */
    fun onAxisY(value: Float) {
        axisY = if (abs(value) < REST_SNAP) 0f else value
    }

    /** Centres the axis, e.g. when the app is paused or a controller detaches. */
    fun reset() {
        if (axisY != 0f) axisY = 0f
    }
}

/**
 * Left stick as a D-pad. Kept for the focus-manager helpers used by focus
 * restoration; the stick's movement itself now goes through [GamepadDirectionRepeat]
 * as synthesized D-pad keys so it behaves identically to the physical D-pad.
 */
object GamepadStickNav {
    var focusManager: FocusManager? = null

    /** Move focus one step in [direction]. */
    fun moveFocus(direction: FocusDirection): Boolean =
        runCatching { focusManager?.moveFocus(direction) == true }.getOrDefault(false)

    fun moveFocusNext(): Boolean = moveFocus(FocusDirection.Next)

    fun reset() {
        GamepadDirectionRepeat.release()
    }
}

/**
 * One direction pipeline for every gamepad source: physical D-pad, hat switch
 * and the left analogue stick. Each emits the same synthesized D-pad key events
 * through [sendKey], so all three follow the identical [gamepadKeyWatch] path —
 * focus movement, horizontal policy, slider ticks and hold repeats included.
 *
 * Holding a direction repeats with an accelerating interval, which is what
 * makes a held Up/Down walk rows quickly and a held Left/Right sweep a slider
 * that has no steps.
 */
object GamepadDirectionRepeat {
    private const val FIRST_REPEAT_MS = 180L
    private const val MIN_REPEAT_MS = 24L
    private const val ACCEL_STEPS = 6

    /** Delivered as (keyCode, KeyEvent.ACTION_*, repeatCount) to the Activity. */
    var sendKey: ((Int, Int, Int) -> Unit)? = null

    var active: Int? by mutableStateOf(null)
        private set

    private var nextAt = 0L
    private var repeat = 0

    fun onDirectionDown(keyCode: Int, now: Long = SystemClock.uptimeMillis()) {
        if (active == keyCode) return
        if (active != null) release()
        active = keyCode
        repeat = 0
        nextAt = now + FIRST_REPEAT_MS
        sendKey?.invoke(keyCode, KeyEvent.ACTION_DOWN, 0)
    }

    /** Called once per frame while a direction is held. */
    fun tick(now: Long = SystemClock.uptimeMillis()) {
        val key = active ?: return
        if (now < nextAt) return
        repeat++
        sendKey?.invoke(key, KeyEvent.ACTION_DOWN, repeat)
        val progress = repeat.coerceAtMost(ACCEL_STEPS).toFloat() / ACCEL_STEPS
        val interval = FIRST_REPEAT_MS - (FIRST_REPEAT_MS - MIN_REPEAT_MS) * progress
        nextAt = now + interval.toLong()
    }

    fun releaseIf(keyCode: Int) {
        if (active == keyCode) release()
    }

    fun release() {
        val key = active ?: return
        sendKey?.invoke(key, KeyEvent.ACTION_UP, 0)
        active = null
        repeat = 0
    }
}

/**
 * Registry for the *currently active screen's* gamepad behaviour.
 *
 * The pager keeps all four pages composed, so a screen cannot rely on its own
 * composition to know it is the one on screen. Screens register through
 * [RegisterGamepadActions] while they are active and drop their registration in
 * `onDispose`; the map is keyed by a per-screen token so a page that goes out of
 * date can never clear a newer page's handlers.
 *
 * Pager-level behaviour (L1/R1 and the global back fallback) is published once
 * by the main screen, not by the pages.
 */
object GamepadShortcuts {
    /** One screen's handlers. Mutated in place by [RegisterGamepadActions]. */
    class Actions {
        var hasSearch: Boolean = false
        var isSearchOpen: Boolean = false
        var onSearchToggle: (() -> Unit)? = null
        var onSearchClose: (() -> Unit)? = null

        var hasTopAction: Boolean = false
        var isTopActionOpen: Boolean = false
        /** Implemented as a toggle by the screen (open when closed, close when open). */
        var onTopAction: (() -> Unit)? = null

        /** Close a dialog/sheet owned by this screen. Returns true when something closed. */
        var onCloseOverlay: (() -> Boolean)? = null
        /** Screen-specific back, e.g. a search screen popping itself. */
        var onBack: (() -> Boolean)? = null

        /** The screen's list, scrolled by the right stick post-frame. */
        var scrollState: LazyListState? = null
        var shiftableScrollState: ScrollState? = null
        /** Also called with the per-frame delta, so app bars can collapse/expand. */
        var onScrollDelta: ((Float) -> Unit)? = null
        var scrollDeadzone: Float = GamepadStickScroll.DEADZONE
        var scrollSpeedPxPerSecond: Float = 2200f
    }

    private var currentToken: Any? = null
    private var currentActions: Actions? = null

    val actions: Actions? get() = currentActions

    fun register(token: Any, actions: Actions) {
        currentToken = token
        currentActions = actions
    }

    fun unregister(token: Any) {
        if (currentToken === token) {
            currentToken = null
            currentActions = null
        }
    }

    // --- Global state, published by the root / main screen -------------------

    /** True while any dialog (in-composition or its own window) is up. */
    var isDialogOpen: Boolean = false

    /** Main pager state, only meaningful while [isOnMainPager]. */
    var isOnMainPager: Boolean = false
    var pageIndex: Int = 0
    var pageCount: Int = 0
    /** Ask the main screen to animate to a page; null outside the pager. */
    var onPageTarget: ((Int) -> Unit)? = null
    /** Last-resort Circle: pop the current subscreen. Returns true when handled. */
    var onGlobalBack: (() -> Boolean)? = null

    // --- Focused row activation ---------------------------------------------

    private var activationToken: Any? = null
    private var activation: (() -> Unit)? = null
    private var lastFocusSoundToken: Any? = null

    /**
     * Last activation callback published by each outlined node.
     *
     * A dialog or sheet is its own window, so while it is up the row behind it
     * keeps Compose focus and gets no focus-loss event. When the sheet's own row
     * takes focus it overwrites the single [activation] slot, and on dismissal
     * clearing that slot leaves the (still focused) row behind with nothing for
     * Cross to invoke. Keeping the callback per requester lets focus restoration
     * re-publish it when requestFocus() lands on an already-focused node.
     */
    private val activationByRequester = HashMap<Any, () -> Unit>()

    /** True when focus sits on an outlined content row / switch / slider / button. */
    val hasRowFocus: Boolean get() = activationToken != null

    /** True when the root gamepad container has any focus (for restore heuristics). */
    var rootHasFocus: Boolean by mutableStateOf(false)

    fun publishActivation(token: Any, callback: (() -> Unit)?) {
        val focusMoved = token !== lastFocusSoundToken
        activationToken = token
        activation = callback
        if (callback != null) activationByRequester[token] = callback
        GamepadFocusNav.publishLastFocusedToken(token)
        if (focusMoved) {
            lastFocusSoundToken = token
            if (GamepadInput.active) {
                zx.azenith.ui.util.AudioUtil.playFocusMove()
            }
        }
    }

    fun clearActivation(token: Any) {
        if (activationToken === token) {
            activationToken = null
            activation = null
            lastFocusSoundToken = null
        }
        // Keep the remembered callback: the node may still be focused in the
        // main window while a dialog window above it comes and goes.
    }

    /** Re-publish a remembered activation when focus is restored to [token]. */
    fun reassertActivation(token: Any): Boolean {
        val callback = activationByRequester[token] ?: return false
        activationToken = token
        activation = callback
        lastFocusSoundToken = token
        Log.d("PAD", "activation reassert focusKeyRemembered token=${token.javaClass.simpleName}")
        return true
    }

    fun forgetActivation(token: Any) {
        activationByRequester.remove(token)
    }

    /** Invoke the focused row's click, if it has one. */
    fun activateFocused(): Boolean {
        val callback = activation ?: return false
        callback()
        return true
    }

    // --- Held CONFIRM (Cross) -------------------------------------------------
    // A normal Cross press activates the row on KeyDown. Holding it past
    // HOLD_MS instead runs the row's optional long action (e.g. the banner's
    // easter egg) when Cross is released. Kept here because gamepadKeyWatch is
    // a plain Modifier extension with no Composition to remember state in.

    private const val HOLD_MS = 350L
    private var confirmDownAt = 0L
    private var confirmDeferred = false
    private var confirmHoldFired = false
    private var holdActivation: (() -> Unit)? = null

    val hasHoldActivation: Boolean
        get() = holdActivation != null

    /** True while Cross is held down on a control with a hold action (drives press visual). */
    var isConfirmHolding by mutableStateOf(false)
        private set

    fun noteConfirmDown(deferShortClick: Boolean = false) {
        confirmDownAt = SystemClock.uptimeMillis()
        confirmDeferred = deferShortClick
        confirmHoldFired = false
        if (deferShortClick) isConfirmHolding = true
    }

    /** True when the focused control deferred its short click to wait for a possible hold. */
    val isConfirmDeferred: Boolean
        get() = confirmDeferred

    /**
     * Fires the hold action as soon as [HOLD_MS] elapses during key repeat so the
     * user gets immediate haptic and visual feedback without guessing when to release.
     */
    fun tryFireConfirmHoldOnRepeat(): Boolean {
        if (!confirmDeferred || confirmHoldFired || confirmDownAt == 0L) return false
        if (SystemClock.uptimeMillis() - confirmDownAt < HOLD_MS) return false
        confirmHoldFired = true
        isConfirmHolding = false
        return activateHeld()
    }

    /**
     * Resolves Cross KeyUp: runs the hold action if held past [HOLD_MS], or the
     * deferred short click on a quick tap. Returns false when nothing was deferred.
     */
    fun finishConfirmUp(): Boolean {
        val wasDeferred = confirmDeferred
        val alreadyFired = confirmHoldFired
        val held = confirmDownAt != 0L && SystemClock.uptimeMillis() - confirmDownAt >= HOLD_MS
        confirmDownAt = 0L
        confirmDeferred = false
        confirmHoldFired = false
        isConfirmHolding = false

        if (!wasDeferred) {
            if (held && !alreadyFired) return activateHeld()
            return false
        }
        if (alreadyFired) return true
        return if (held) activateHeld() else activateFocused()
    }

    fun publishHoldActivation(token: Any, callback: (() -> Unit)?) {
        if (activationToken === token) holdActivation = callback
    }

    fun clearHoldActivation(token: Any) {
        if (activationToken === token) {
            holdActivation = null
            if (confirmDeferred) {
                confirmDeferred = false
                confirmDownAt = 0L
                confirmHoldFired = false
                isConfirmHolding = false
            }
        }
    }

    /** Invoke the focused row's held action, if it has one. Kept registered for repeated holds. */
    fun activateHeld(): Boolean {
        val callback = holdActivation ?: return false
        callback()
        return true
    }
}

/**
 * Edge-aware horizontal D-pad handling for a focused row.
 *
 * Directions marked blocked are consumed by [gamepadKeyWatch] so the pager does
 * not react and focus does not jump past the row; others pass through to the
 * focus system (or a slider).
 */
enum class HorizontalNav {
    BLOCK_BOTH,
    BLOCK_LEFT,
    BLOCK_RIGHT,
    PASS_BOTH
}

/** Saved focus identity for a scope so it can be restored after recomposition. */
data class SavedFocus(val key: String, val index: Int? = null)

/**
 * Where the bottom bar and the pages hand focus back to content.
 *
 * Page entries are kept per pager index, because the pager keeps every page
 * composed: a single "entry" requester would always point at whichever page
 * happened to compose last.
 */
object GamepadFocusNav {
    var pageEntry: FocusRequester? by mutableStateOf(null)
        private set

    var lastEntry: FocusRequester? by mutableStateOf(null)
        private set

    /** Index of the pager page on screen; -1 when not on the pager. */
    var currentPage by mutableIntStateOf(-1)

    fun publishPageEntry(page: Int, requester: FocusRequester) {
        if (page >= 0) pageEntries[page] = requester else publishLastEntry(requester)
    }

    fun clearPageEntry(page: Int, requester: FocusRequester) {
        if (page >= 0) {
            if (pageEntries[page] === requester) pageEntries.remove(page)
        } else if (lastEntry === requester) {
            lastEntry = null
        }
    }

    fun publishLastEntry(requester: FocusRequester?) {
        if (lastEntry !== requester) lastEntry = requester
        if (requester != null) pageEntry = requester
    }

    private val pageEntries = HashMap<Int, FocusRequester>()

    /** True when the focused node is a slider, which owns D-pad left/right. */
    var focusedSlider: Boolean = false
        private set

    fun publishFocusedSlider(focused: Boolean) {
        focusedSlider = focused
    }

    /** Horizontal D-pad policy published by the focused row (edge-aware). */
    var horizontalNav: HorizontalNav = HorizontalNav.BLOCK_BOTH
        private set
    private var horizontalNavOwner: Any? = null

    fun publishHorizontalNav(token: Any, nav: HorizontalNav) {
        horizontalNavOwner = token
        horizontalNav = nav
    }

    fun clearHorizontalNav(token: Any) {
        if (horizontalNavOwner === token) {
            horizontalNavOwner = null
            horizontalNav = HorizontalNav.BLOCK_BOTH
        }
    }

    fun isHorizontalBlocked(left: Boolean): Boolean = when (horizontalNav) {
        HorizontalNav.BLOCK_BOTH -> true
        HorizontalNav.BLOCK_LEFT -> left
        HorizontalNav.BLOCK_RIGHT -> !left
        HorizontalNav.PASS_BOTH -> false
    }

    /** Last focused row key per scope ("page:<index>" or standalone screen scope). */
    val lastKeyByScope = mutableStateMapOf<String, String>()
    private val lastIndexByScope = HashMap<String, Int>()
    private val pendingRestoreScopes = mutableStateMapOf<String, Boolean>()
    private val requestersByScope = HashMap<String, MutableMap<String, FocusRequester>>()

    fun currentScope(): String? =
        if (currentPage >= 0) "page:$currentPage" else lastEntryScope

    /** Scope associated with the active standalone screen entry, if any. */
    var lastEntryScope: String? = null

    fun registerFocusRequester(scope: String, key: String, requester: FocusRequester) {
        val bucket = requestersByScope.getOrPut(scope) { HashMap() }
        bucket[key] = requester
    }

    fun unregisterFocusRequester(scope: String, key: String, requester: FocusRequester) {
        val bucket = requestersByScope[scope] ?: return
        if (bucket[key] === requester) {
            bucket.remove(key)
            if (bucket.isEmpty()) requestersByScope.remove(scope)
        }
    }

    fun requesterFor(scope: String, key: String): FocusRequester? =
        requestersByScope[scope]?.get(key)

    fun saveFocusKey(scope: String, key: String, index: Int?) {
        lastKeyByScope[scope] = key
        if (index != null) lastIndexByScope[scope] = index else lastIndexByScope.remove(scope)
        Log.d("PAD", "saveFocus scope=$scope key=$key index=$index")
    }

    fun savedKey(scope: String): String? = lastKeyByScope[scope]
    fun savedIndex(scope: String): Int? = lastIndexByScope[scope]

    fun markRestorePending(scope: String) {
        pendingRestoreScopes[scope] = true
    }

    fun clearRestorePending(scope: String) {
        pendingRestoreScopes.remove(scope)
    }

    fun isRestorePending(scope: String): Boolean = pendingRestoreScopes[scope] == true

    /**
     * Restore a saved focus key for [scope]. Tries the registered requester
     * first (node still composed), otherwise scrolls to the saved index and
     * marks the scope pending so the node can claim focus once composed.
     * Returns true when focus was requested or a restore was initiated.
     */
    fun restoreSavedFocus(scope: String): Boolean {
        val key = lastKeyByScope[scope] ?: return false
        val requester = requesterFor(scope, key)
        if (requester != null) {
            val got = runCatching { requester.requestFocus() }.getOrDefault(false)
            Log.d("PAD", "restoreSavedFocus direct scope=$scope key=$key got=$got")
            if (got) {
                // requestFocus on an already-focused row fires no focus event,
                // so re-publish its activation (e.g. after a sheet). Re-publishing
                // the remembered wrapper is harmless when focus already did it.
                GamepadShortcuts.reassertActivation(requester)
                clearRestorePending(scope)
                return true
            }
        }
        markRestorePending(scope)
        val index = lastIndexByScope[scope]
        Log.d("PAD", "restoreSavedFocus pending scope=$scope key=$key index=$index")
        if (index != null) {
            val ls = GamepadShortcuts.actions?.scrollState
            if (ls != null) {
                MainScope().launch { runCatching { ls.scrollToItem(index) } }
            }
        }
        // A composed matching node will claim focus via gamepadFocusOutline.
        return true
    }

    private val focusHistory = ArrayDeque<FocusRequester>()

    fun lastFocusedRequester(): FocusRequester? = focusHistory.lastOrNull()

    fun publishLastFocused(requester: FocusRequester) {
        publishLastFocusedToken(requester)
    }

    fun publishLastFocusedToken(token: Any) {
        if (token is FocusRequester) {
            focusHistory.remove(token)
            focusHistory.addLast(token)
            while (focusHistory.size > 8) focusHistory.removeFirst()
        }
    }

    /**
     * Focus the first row of [page] after a pager switch.
     *
     * Requests the page's list container and then steps into it, so the outline
     * lands on the first content row rather than on the invisible container.
     */
    fun requestPageEntry(page: Int): Boolean {
        val requester = pageEntries[page]
        val focused = requester != null &&
            runCatching { requester.requestFocus() }.getOrDefault(false)
        if (!focused) return restoreFocus()
        GamepadStickNav.moveFocus(FocusDirection.Next) ||
            GamepadStickNav.moveFocus(FocusDirection.Down) ||
            GamepadStickNav.moveFocus(FocusDirection.Enter)
        return true
    }

    /**
     * Re-seed focus after a page swap, a dialog closing or a rotation.
     *
     * Prefers the requested page's entry, then the last focused row, then the
     * last screen entry, and finally lets the focus system pick any candidate.
     */
    fun forget(requester: FocusRequester) {
        focusHistory.remove(requester)
        if (lastEntry === requester) lastEntry = null
        if (pageEntry === requester) pageEntry = null
        pageEntries.values.remove(requester)
    }

    fun restoreFocus(): Boolean {
        if (!GamepadInput.active) return false
        val scope = currentScope()
        if (scope != null && lastKeyByScope.containsKey(scope)) {
            val restoredByKey = restoreSavedFocus(scope)
            if (restoredByKey && !isRestorePending(scope)) {
                Log.d("PAD", "restoreFocus saved-key scope=$scope")
                return true
            }
            if (isRestorePending(scope)) {
                Log.d("PAD", "restoreFocus saved-key pending scope=$scope")
                return true
            }
        }

        val currentPageEntry = pageEntries[currentPage]
        val candidates = focusHistory.toList().asReversed() +
            listOfNotNull(currentPageEntry, lastEntry, pageEntry)
        val restored = candidates.any { candidate ->
            val got = runCatching { candidate.requestFocus() }.getOrDefault(false)
            if (got) GamepadShortcuts.reassertActivation(candidate)
            got
        }
        if (restored) {
            if (scope != null) clearRestorePending(scope)
            // A screen entry is focusable but invisible: stepping into the first
            // outlined row is what actually puts the ring on screen. Without it
            // focus sits on the container and no row ever lights up (landscape
            // two-pane screens with an empty illustration pane were hit hardest).
            if (!GamepadShortcuts.hasRowFocus) {
                GamepadStickNav.moveFocus(FocusDirection.Next) ||
                    GamepadStickNav.moveFocus(FocusDirection.Down) ||
                    GamepadStickNav.moveFocus(FocusDirection.Enter)
            }
            Log.d("PAD", "restoreFocus candidate scope=$scope rowFocus=${GamepadShortcuts.hasRowFocus}")
            return true
        }
        val moved = GamepadStickNav.moveFocusNext()
        Log.d("PAD", "restoreFocus fallback scope=$scope moved=$moved rowFocus=${GamepadShortcuts.hasRowFocus}")
        return moved
    }
}

/**
 * Makes a container (the navbar, the landscape dock) and everything inside it
 * unreachable by D-pad. Applied to the bar's root node, which prunes the whole
 * subtree from focus search. Also used after `clickable` on top-bar chips and
 * icons to keep them touch-tappable but out of d-pad focus search.
 */
fun Modifier.gamepadNotFocusable(): Modifier = this.focusProperties { canFocus = false }

/**
 * Publishes [onActivate] as the focused node's Cross action, independent of
 * [gamepadFocusOutline]. Needed for subtrees that opt out of the focus ring
 * (GameSpace) but still want Cross to activate the focused control: the ring
 * helper is a no-op there, so it cannot publish the activation itself.
 *
 * The callback is read through [rememberUpdatedState], so a recomposition never
 * leaves a stale click behind.
 */
@Composable
fun Modifier.gamepadActivation(onActivate: () -> Unit): Modifier {
    val requester = remember { FocusRequester() }
    val activationState = rememberUpdatedState(onActivate)
    DisposableEffect(requester) {
        onDispose {
            GamepadShortcuts.clearActivation(requester)
            GamepadShortcuts.forgetActivation(requester)
        }
    }
    return this
        .onFocusChanged { focusState ->
            if (focusState.isFocused) {
                GamepadShortcuts.publishActivation(requester) { activationState.value() }
            } else {
                GamepadShortcuts.clearActivation(requester)
            }
        }
        .focusRequester(requester)
}

/**
 * The gamepad focus ring and activation for a content row, switch, slider or
 * dialog button.
 *
 * The ring only ever draws while [GamepadInput.active] is true — i.e. after a
 * real gamepad/d-pad key press — so a touch session never shows it.
 *
 * [onActivate] is what Cross runs while this node is focused. Compose's
 * `clickable` does not know BUTTON_A, so the focused node publishes its click
 * here and [gamepadKeyWatch] invokes it.
 *
 * [slider] marks the node as owning D-pad left/right, so the global handler
 * leaves those keys for the slider itself.
 */
@Composable
fun Modifier.gamepadFocusOutline(
    shape: Shape = LocalRowShape.current,
    width: Dp = 2.dp,
    register: Boolean = false,
    slider: Boolean = false,
    horizontalNav: HorizontalNav = HorizontalNav.BLOCK_BOTH,
    focusKey: String? = null,
    focusIndex: Int? = null,
    onActivate: (() -> Unit)? = null,
    onHoldActivate: (() -> Unit)? = null,
): Modifier {
    // Opted-out subtrees (GameSpace) get no focusable node, ring or activation.
    // Returning the bare modifier keeps touch clickable handlers intact.
    if (!LocalGamepadFocusEnabled.current) return this
    val requester = remember { FocusRequester() }
    val activationState = rememberUpdatedState(onActivate)
    val holdActivationState = rememberUpdatedState(onHoldActivate)
    val horizontalNavState = rememberUpdatedState(horizontalNav)
    val pagerPage = LocalPagerPageIndex.current
    val scope = if (pagerPage >= 0) "page:$pagerPage" else GamepadFocusNav.lastEntryScope
    val focusKeyState = rememberUpdatedState(focusKey)
    val focusIndexState = rememberUpdatedState(focusIndex)
    var focused by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(
        targetValue = if (focused && GamepadInput.active) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "GamepadFocusOutline"
    )
    DisposableEffect(requester) {
        onDispose {
            GamepadFocusNav.forget(requester)
            GamepadShortcuts.forgetActivation(requester)
        }
    }

    if (scope != null && focusKey != null) {
        DisposableEffect(scope, focusKey, requester) {
            GamepadFocusNav.registerFocusRequester(scope, focusKey, requester)
            onDispose { GamepadFocusNav.unregisterFocusRequester(scope, focusKey, requester) }
        }
        LaunchedEffect(scope, focusKey, GamepadFocusNav.savedKey(scope), GamepadFocusNav.isRestorePending(scope)) {
            val saved = GamepadFocusNav.savedKey(scope)
            if (saved == focusKey && GamepadFocusNav.isRestorePending(scope)) {
                withFrameNanos { }
                val got = runCatching { requester.requestFocus() }.getOrDefault(false)
                Log.d("PAD", "claimFocus scope=$scope key=$focusKey got=$got")
                if (got) GamepadFocusNav.clearRestorePending(scope)
            }
        }
    }

    return this
        .onFocusChanged { focusState ->
            focused = focusState.isFocused
            if (focusState.isFocused) {
                if (register) GamepadFocusNav.publishLastFocused(requester)
                if (scope != null) {
                    val key = focusKeyState.value
                    if (key != null) {
                        GamepadFocusNav.saveFocusKey(scope, key, focusIndexState.value)
                        GamepadFocusNav.clearRestorePending(scope)
                    }
                }
                GamepadShortcuts.publishActivation(requester) { activationState.value?.invoke() }
                GamepadShortcuts.publishHoldActivation(requester) { holdActivationState.value?.invoke() }
                Log.d("PAD", "activation published focusKey=${focusKeyState.value} hasCallback=${activationState.value != null}")
                GamepadFocusNav.publishHorizontalNav(requester, horizontalNavState.value)
                if (slider) GamepadFocusNav.publishFocusedSlider(true)
            } else {
                if (slider) GamepadFocusNav.publishFocusedSlider(false)
                GamepadFocusNav.clearHorizontalNav(requester)
                GamepadShortcuts.clearHoldActivation(requester)
                GamepadShortcuts.clearActivation(requester)
                Log.d("PAD", "activation cleared focusKey=${focusKeyState.value}")
            }
        }
        .focusRequester(requester)
        .focusable()
        .then(
            if (alpha > 0.01f) {
                Modifier.border(
                    width = width,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                    shape = shape
                )
            } else {
                Modifier
            }
        )
}

/**
 * Marks a list/screen container as an entry point for focus.
 *
 * [page] is the pager index for the four main pages, or -1 for a standalone
 * screen. Only the page that is currently on screen requests focus, because the
 * pager keeps all four composed at once.
 */
@Composable
fun Modifier.gamepadScreenEntry(page: Int = -1, scopeKey: String? = null): Modifier {
    val focusEnabled = LocalGamepadFocusEnabled.current
    val requester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var entered by remember { mutableStateOf(false) }
    val standaloneScope = remember { "screen:${System.identityHashCode(Any())}" }
    val scope = scopeKey ?: if (page >= 0) "page:$page" else standaloneScope
    val pagerActive = LocalMainPagerActive.current
    val isActiveScreen = if (page >= 0) (pagerActive && page == GamepadFocusNav.currentPage) else true

    DisposableEffect(page, requester, scope) {
        GamepadFocusNav.publishPageEntry(page, requester)
        if (page < 0) GamepadFocusNav.lastEntryScope = scope
        onDispose { GamepadFocusNav.clearPageEntry(page, requester) }
    }

    LaunchedEffect(isActiveScreen) {
        if (!isActiveScreen) {
            entered = false
        } else if (focusEnabled && GamepadInput.dpadMode) {
            // When this screen/page becomes active again (e.g. returning from a
            // subscreen) and its rows are already composed, explicitly restore the
            // saved focus for this scope before falling back to generic seeding.
            Log.d("PAD", "screenEntry reactivate scope=$scope page=$page")
            withFrameNanos { }
            GamepadFocusNav.restoreFocus()
        }
    }

    LaunchedEffect(
        GamepadInput.dpadMode,
        pagerActive,
        page,
        GamepadFocusNav.currentPage
    ) {
        GamepadFocusNav.publishLastEntry(requester)
        if (page < 0) GamepadFocusNav.lastEntryScope = scope
        val canSeed = focusEnabled && GamepadInput.dpadMode && isActiveScreen
        if (!canSeed) return@LaunchedEffect

        val seedStart = SystemClock.uptimeMillis()
        withFrameNanos { }
        if (entered) return@LaunchedEffect
        Log.d("PAD", "screenEntry seed start scope=$scope page=$page")

        // Try to restore the last focused content row first (important when returning
        // from subscreens/dialogs). Prefer saved key for this scope. Two results mean
        // restore is in charge and generic seeding must NOT run:
        //  - a content row already has focus; or
        //  - a saved key is pending because its row has not recomposed yet (leaving
        //    search, where the pager page was disposed). Falling through to tryFocus
        //    here would focus the entry container and its first row, whose focus event
        //    overwrites the saved key and cancels the pending claim — the last row is
        //    never restored.
        // Only an invisible entry container with nothing pending needs tryFocus.
        if (GamepadFocusNav.restoreFocus() &&
            (GamepadShortcuts.hasRowFocus || GamepadFocusNav.isRestorePending(scope))
        ) {
            Log.d(
                "PAD",
                "screenEntry restored scope=$scope page=$page " +
                    "rowFocus=${GamepadShortcuts.hasRowFocus} " +
                    "pending=${GamepadFocusNav.isRestorePending(scope)} " +
                    "ms=${SystemClock.uptimeMillis() - seedStart}"
            )
            return@LaunchedEffect
        }

        val tryFocus = {
            val gotEntry = runCatching { requester.requestFocus() }.getOrDefault(false)
            val stepped = if (gotEntry) {
                // requestPageEntry steps into the first row for pager pages; the
                // standalone screen entry has to do the same. Focusing only the
                // container shows no ring and leaves the first row unfocused.
                runCatching { focusManager.moveFocus(FocusDirection.Next) }.getOrDefault(false) ||
                    runCatching { focusManager.moveFocus(FocusDirection.Down) }.getOrDefault(false) ||
                    runCatching { focusManager.moveFocus(FocusDirection.Enter) }.getOrDefault(false)
            } else {
                runCatching { focusManager.moveFocus(FocusDirection.Next) }.getOrDefault(false) ||
                    runCatching { focusManager.moveFocus(FocusDirection.Enter) }.getOrDefault(false)
            }
            stepped || GamepadShortcuts.hasRowFocus
        }

        if (tryFocus()) {
            Log.d(
                "PAD",
                "screenEntry focused scope=$scope page=$page rowFocus=${GamepadShortcuts.hasRowFocus} " +
                    "ms=${SystemClock.uptimeMillis() - seedStart}"
            )
            return@LaunchedEffect
        }

        while (SystemClock.uptimeMillis() - seedStart < 500) {
            // `entered` only means the invisible entry container has focus. Keep
            // retrying until an actual content row is focused, otherwise a screen
            // whose rows compose a bit later (loading -> content) stays ring-less.
            if (entered && GamepadShortcuts.hasRowFocus) return@LaunchedEffect
            delay(32)
            if (entered && GamepadShortcuts.hasRowFocus) return@LaunchedEffect
            if (tryFocus()) {
                Log.d(
                    "PAD",
                    "screenEntry focused scope=$scope page=$page rowFocus=${GamepadShortcuts.hasRowFocus} " +
                        "ms=${SystemClock.uptimeMillis() - seedStart}"
                )
                return@LaunchedEffect
            }
        }
        Log.d(
            "PAD",
            "screenEntry timeout scope=$scope page=$page rowFocus=${GamepadShortcuts.hasRowFocus} " +
                "ms=${SystemClock.uptimeMillis() - seedStart}"
        )
    }
    return this
        .focusRequester(requester)
        .focusable()
        // On standalone screens this container spans the whole content area. If
        // it stays a focus stop, d-pad search from a control above it (e.g. the
        // personalization preview card) lands on this invisible node and the ring
        // vanishes until another key seeds a row. Deactivating it only for focus
        // search lets Compose descend straight into the first content row: a
        // deactivated node is searched into, not pruned. Rows are still reached
        // by restore-by-key (their own requesters) and by moveFocus seeding.
        // Pager pages keep the stop.
        .focusProperties { if (!focusEnabled || page < 0) canFocus = false }
        .onFocusChanged { focusState ->
            entered = focusState.hasFocus
        }
        .focusGroup()
}

/**
 * Handles every gamepad shortcut key at the window/content level.
 *
 * - KeyDown with repeatCount == 0 triggers actions; KeyUp of a handled shortcut
 *   is consumed so nothing fires twice.
 * - Every mapped key sets dpadMode, which is what turns the focus ring on.
 * - While a dialog is open only Circle is live; it closes the dialog.
 */
fun Modifier.gamepadKeyWatch(): Modifier = this.onPreviewKeyEvent { event ->
    val keyCode = event.nativeKeyEvent.keyCode
    val action = GamepadKeymap.map(keyCode)
    if (action == GamepadAction.NONE) return@onPreviewKeyEvent false

    // Any real gamepad/d-pad key means the user is on a controller.
    GamepadInput.onDpadKey()

    val pageBefore = GamepadShortcuts.pageIndex
    val isLeftRight = action == GamepadAction.DPAD_LEFT || action == GamepadAction.DPAD_RIGHT
    // Alphabetical navigation is private to an open dialog: its buttons sit side
    // by side and there is no pager underneath to protect.
    val dialogOpen = GamepadShortcuts.isDialogOpen

    if (event.type == KeyEventType.KeyUp) {
        if (isLeftRight) {
            val consumed = if (dialogOpen) {
                false
            } else if (GamepadFocusNav.focusedSlider) {
                false
            } else if (!GamepadShortcuts.isOnMainPager) {
                // Subscreens have no pager underneath: let the focus system
                // walk side-by-side rows/swatches. BLOCK_BOTH is a pager rule.
                false
            } else if (!GamepadShortcuts.hasRowFocus) {
                true
            } else {
                GamepadFocusNav.isHorizontalBlocked(action == GamepadAction.DPAD_LEFT)
            }
            Log.d(
                "PAD",
                "LR key=${event.nativeKeyEvent.keyCode} type=UP repeat=${event.nativeKeyEvent.repeatCount} " +
                    "isOnMainPager=${GamepadShortcuts.isOnMainPager} dialogOpen=$dialogOpen " +
                    "slider=${GamepadFocusNav.focusedSlider} rowFocus=${GamepadShortcuts.hasRowFocus} " +
                    "nav=${GamepadFocusNav.horizontalNav} decision=${if (consumed) "blocked" else "passed"} " +
                    "pageBefore=$pageBefore pageAfter=${GamepadShortcuts.pageIndex}"
            )
            return@onPreviewKeyEvent consumed
        }
        // Held Cross: resolve deferred short-click vs long-press on release.
        if (action == GamepadAction.CONFIRM) {
            val result = GamepadShortcuts.finishConfirmUp()
            Log.d("PAD", "CONFIRM up result=$result dialog=$dialogOpen")
            if (result) return@onPreviewKeyEvent true
        }
        return@onPreviewKeyEvent GamepadKeymap.consumesKeyUp(action)
    }
    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    if (event.nativeKeyEvent.repeatCount != 0) {
        if (action == GamepadAction.CONFIRM && GamepadShortcuts.isConfirmDeferred) {
            GamepadShortcuts.tryFireConfirmHoldOnRepeat()
            return@onPreviewKeyEvent true
        }
        if (isLeftRight) {
            val consumed = if (dialogOpen) {
                false
            } else if (GamepadFocusNav.focusedSlider) {
                false
            } else if (!GamepadShortcuts.isOnMainPager) {
                // Subscreens have no pager underneath: let the focus system
                // walk side-by-side rows/swatches. BLOCK_BOTH is a pager rule.
                false
            } else if (!GamepadShortcuts.hasRowFocus) {
                true
            } else {
                GamepadFocusNav.isHorizontalBlocked(action == GamepadAction.DPAD_LEFT)
            }
            Log.d(
                "PAD",
                "LR key=${event.nativeKeyEvent.keyCode} type=DOWN repeat=${event.nativeKeyEvent.repeatCount} " +
                    "isOnMainPager=${GamepadShortcuts.isOnMainPager} dialogOpen=$dialogOpen " +
                    "slider=${GamepadFocusNav.focusedSlider} rowFocus=${GamepadShortcuts.hasRowFocus} " +
                    "nav=${GamepadFocusNav.horizontalNav} decision=${if (consumed) "blocked" else "passed"} " +
                    "pageBefore=$pageBefore pageAfter=${GamepadShortcuts.pageIndex}"
            )
            return@onPreviewKeyEvent consumed
        }
        return@onPreviewKeyEvent false
    }

    // Nothing focused yet (fresh page, rotation, a dialog just closed): seed
    // focus before this press is interpreted. While a dialog is up this must not
    // pull focus onto the rows behind it.
    if (!dialogOpen && !GamepadShortcuts.rootHasFocus &&
        action in setOf(
            GamepadAction.DPAD_UP, GamepadAction.DPAD_DOWN,
            GamepadAction.DPAD_LEFT, GamepadAction.DPAD_RIGHT,
            GamepadAction.CONFIRM
        )
    ) {
        GamepadFocusNav.restoreFocus()
    }

    val shortcuts = GamepadShortcuts.actions

    when (action) {
        // Circle. Priority: dialog/sheet (overlay) -> open search -> subscreen -> nothing.
        GamepadAction.BACK -> {
            // The dialog shell owns dismissal (its animated hide path). Defer to
            // it instead of letting Circle fall through to the global screen pop.
            if (dialogOpen) {
                Log.d("PAD", "BACK: dialogOpen deferring to dialog shell")
                return@onPreviewKeyEvent false
            }
            // Always try the screen's overlay closer first (sheets, in-composition
            // dialogs, etc.), then search, then screen/global back.
            val closedOverlay = shortcuts?.onCloseOverlay?.invoke() == true
            if (closedOverlay) {
                Log.d("PAD", "BACK: closedOverlay dialog=$dialogOpen search=${shortcuts.isSearchOpen}")
                return@onPreviewKeyEvent true
            }
            if (dialogOpen) {
                val global = GamepadShortcuts.onGlobalBack?.invoke() == true
                Log.d("PAD", "BACK: dialogOpen globalBack=$global")
                return@onPreviewKeyEvent true
            }
            if (shortcuts?.isSearchOpen == true) {
                val close = shortcuts.onSearchClose ?: shortcuts.onSearchToggle
                close?.invoke()
                Log.d("PAD", "BACK: closedSearch")
                return@onPreviewKeyEvent true
            }
            val screenBack = shortcuts?.onBack?.invoke() == true
            if (screenBack) {
                Log.d("PAD", "BACK: screenBack")
                return@onPreviewKeyEvent true
            }
            val globalBack = GamepadShortcuts.onGlobalBack?.invoke() == true
            Log.d("PAD", "BACK: globalBack=$globalBack dialog=$dialogOpen search=${shortcuts?.isSearchOpen}")
            return@onPreviewKeyEvent true
        }

        // Square.
        GamepadAction.SEARCH -> {
            if (dialogOpen) return@onPreviewKeyEvent true
            val s = shortcuts
            if (s != null && s.hasSearch) {
                if (s.onSearchToggle != null) {
                    s.onSearchToggle?.invoke()
                } else if (s.isSearchOpen) {
                    (s.onSearchClose ?: s.onSearchToggle)?.invoke()
                } else {
                    s.onSearchToggle?.invoke()
                }
            }
            return@onPreviewKeyEvent true
        }

        // Triangle.
        GamepadAction.TOP_ACTION -> {
            if (dialogOpen) return@onPreviewKeyEvent true
            val s = shortcuts
            if (s != null && s.hasTopAction) s.onTopAction?.invoke()
            return@onPreviewKeyEvent true
        }

        GamepadAction.PAGE_PREV, GamepadAction.PAGE_NEXT -> {
            if (dialogOpen) return@onPreviewKeyEvent true
            val onPageTarget = GamepadShortcuts.onPageTarget
            if (GamepadShortcuts.isOnMainPager && onPageTarget != null) {
                val delta = if (action == GamepadAction.PAGE_PREV) -1 else 1
                val target = (GamepadShortcuts.pageIndex + delta)
                    .coerceIn(0, GamepadShortcuts.pageCount - 1)
                if (target != GamepadShortcuts.pageIndex) onPageTarget(target)
            }
            return@onPreviewKeyEvent true
        }

        GamepadAction.CONFIRM -> {
            // Cross: if the focused control also has a hold action, defer short
            // activation to KeyUp so holding doesn't open a dialog on KeyDown.
            val defer = GamepadShortcuts.hasHoldActivation
            GamepadShortcuts.noteConfirmDown(deferShortClick = defer)
            if (defer) {
                Log.d("PAD", "CONFIRM deferred for hold dialog=$dialogOpen hasRowFocus=${GamepadShortcuts.hasRowFocus}")
                return@onPreviewKeyEvent true
            }
            val result = GamepadShortcuts.activateFocused()
            Log.d("PAD", "CONFIRM activate result=$result dialog=$dialogOpen hasRowFocus=${GamepadShortcuts.hasRowFocus}")
            return@onPreviewKeyEvent result
        }

        GamepadAction.DPAD_LEFT, GamepadAction.DPAD_RIGHT -> {
            // Only sliders own horizontal input. Edge-aware policy is published by the
            // focused outlined row: block when required so the pager cannot react,
            // otherwise pass through and let the focus system move. Never use a generic
            // moveFocus fallback (it can land on an adjacent pager page). Default when
            // no outlined row owns focus is BLOCK_BOTH.
            val consumed = if (dialogOpen) {
                false
            } else if (GamepadFocusNav.focusedSlider) {
                false
            } else if (!GamepadShortcuts.isOnMainPager) {
                // Subscreens have no pager underneath: let the focus system
                // walk side-by-side rows/swatches. BLOCK_BOTH is a pager rule.
                false
            } else if (!GamepadShortcuts.hasRowFocus) {
                true
            } else {
                GamepadFocusNav.isHorizontalBlocked(action == GamepadAction.DPAD_LEFT)
            }
            Log.d(
                "PAD",
                "LR key=${event.nativeKeyEvent.keyCode} type=DOWN repeat=${event.nativeKeyEvent.repeatCount} " +
                    "isOnMainPager=${GamepadShortcuts.isOnMainPager} dialogOpen=$dialogOpen " +
                    "slider=${GamepadFocusNav.focusedSlider} rowFocus=${GamepadShortcuts.hasRowFocus} " +
                    "nav=${GamepadFocusNav.horizontalNav} decision=${if (consumed) "blocked" else "passed"} " +
                    "pageBefore=$pageBefore pageAfter=${GamepadShortcuts.pageIndex}"
            )
            return@onPreviewKeyEvent consumed
        }

        // Vertical focus movement is the focus system's own job.
        else -> return@onPreviewKeyEvent false
    }
}

@Composable
fun GamepadFocusRoot(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    LaunchedEffect(Unit) {
        while (true) {
            GamepadInput.onControllerPresence(GamepadInput.hasDpadDevice())
            delay(3000)
        }
    }

    val focusManager = LocalFocusManager.current
    DisposableEffect(focusManager) {
        GamepadStickNav.focusManager = focusManager
        onDispose {
            if (GamepadStickNav.focusManager === focusManager) {
                GamepadStickNav.focusManager = null
                GamepadStickNav.reset()
            }
        }
    }

    val focusEnabled = LocalGamepadFocusEnabled.current

    // A press that arrives after a rotation or a page swap has no focused row
    // to move from; seed one once the first frame is laid out.
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (focusEnabled && GamepadInput.dpadMode) GamepadFocusNav.restoreFocus()
    }

    LaunchedEffect(GamepadShortcuts.rootHasFocus, GamepadInput.dpadMode, GamepadShortcuts.isDialogOpen) {
        if (focusEnabled && GamepadInput.dpadMode &&
            !GamepadShortcuts.rootHasFocus && !GamepadShortcuts.isDialogOpen
        ) {
            repeat(5) {
                delay(120)
                if (GamepadShortcuts.rootHasFocus) return@LaunchedEffect
                GamepadFocusNav.restoreFocus()
            }
        }
    }

    val activeDialogCount = LocalActiveDialogCount.current
    GamepadShortcuts.isDialogOpen = activeDialogCount.value > 0

    // Drives the shared direction repeat: one accelerated D-pad key per frame
    // while any source (physical pad, hat, analogue stick) holds a direction.
    LaunchedEffect(Unit) {
        while (isActive) {
            snapshotFlow { GamepadDirectionRepeat.active }
                .first { it != null }
            while (isActive && GamepadDirectionRepeat.active != null) {
                withFrameNanos { GamepadDirectionRepeat.tick() }
            }
        }
    }

    // The right stick's per-frame driver. It suspends entirely while the stick
    // is centred (`snapshotFlow.first`), so at rest there is no frame work and
    // no drift, and it only scrolls the list the active screen registered.
    LaunchedEffect(Unit) {
        while (isActive) {
            snapshotFlow { GamepadStickScroll.axisY }
                .first { abs(it) > GamepadStickScroll.DEADZONE }

            var lastNanos = 0L
            while (isActive) {
                var delta = 0f
                var deadzone = GamepadStickScroll.DEADZONE
                withFrameNanos { frameNanos ->
                    val current = GamepadShortcuts.actions
                    deadzone = current?.scrollDeadzone ?: GamepadStickScroll.DEADZONE
                    val value = GamepadStickScroll.axisY
                    if (lastNanos != 0L && abs(value) > deadzone) {
                        val dt = (frameNanos - lastNanos) / 1_000_000_000f
                        val magnitude = (abs(value) - deadzone) / (1f - deadzone)
                        val speed = current?.scrollSpeedPxPerSecond ?: 2200f
                        delta = sign(value) * magnitude * speed * dt
                    }
                    lastNanos = frameNanos
                }

                val value = GamepadStickScroll.axisY
                if (abs(value) <= deadzone) break
                if (GamepadShortcuts.isDialogOpen) break

                if (delta != 0f) {
                    GamepadInput.onDpadKey()
                    val current = GamepadShortcuts.actions
                    current?.onScrollDelta?.invoke(delta)
                    val ls = current?.scrollState
                    if (ls != null) {
                        try { ls.scrollBy(delta) } catch (_: Throwable) {}
                    }
                    val cs = current?.shiftableScrollState
                    if (cs != null) {
                        try { cs.scrollBy(delta) } catch (_: Throwable) {}
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .onFocusChanged { focusState ->
                GamepadShortcuts.rootHasFocus = focusState.hasFocus || focusState.isFocused
            }
            .gamepadKeyWatch()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) {
                            GamepadInput.onTouch()
                            // Touch is not the stick: stop any in-flight scroll.
                            GamepadStickScroll.reset()
                        }
                    }
                }
            }
    ) {
        content()
    }
}

@Composable
fun ProvideRowShape(shape: Shape, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalRowShape provides shape) { content() }
}

/**
 * Registers this screen's gamepad behaviour while [enabled].
 *
 * A token is allocated per screen instance, and the registration is removed on
 * dispose; a screen that drops out (pager page no longer selected, subscreen
 * popped, activity recreated) can never leave a stale handler behind or clear a
 * newer screen's registration.
 *
 * The handler object is mutated in a [SideEffect] rather than captured, so
 * changing `showFilterSheet` etc. does not churn the registration.
 */
@Composable
fun RegisterGamepadActions(
    enabled: Boolean = true,
    hasSearch: Boolean = false,
    isSearchOpen: Boolean = false,
    onSearchToggle: (() -> Unit)? = null,
    onSearchClose: (() -> Unit)? = null,
    hasTopAction: Boolean = false,
    isTopActionOpen: Boolean = false,
    onTopAction: (() -> Unit)? = null,
    onCloseOverlay: (() -> Boolean)? = null,
    onBack: (() -> Boolean)? = null,
    scrollState: LazyListState? = null,
    columnScrollState: ScrollState? = null,
    onScrollDelta: ((Float) -> Unit)? = null,
) {
    val token = remember { Any() }
    val holder = remember { GamepadShortcuts.Actions() }

    SideEffect {
        holder.hasSearch = hasSearch
        holder.isSearchOpen = isSearchOpen
        holder.onSearchToggle = onSearchToggle
        holder.onSearchClose = onSearchClose
        holder.hasTopAction = hasTopAction
        holder.isTopActionOpen = isTopActionOpen
        holder.onTopAction = onTopAction
        holder.onCloseOverlay = onCloseOverlay
        holder.onBack = onBack
        holder.scrollState = scrollState
        holder.shiftableScrollState = columnScrollState
        holder.onScrollDelta = onScrollDelta
    }

    DisposableEffect(token, enabled) {
        if (enabled) GamepadShortcuts.register(token, holder)
        else GamepadShortcuts.unregister(token)
        onDispose { GamepadShortcuts.unregister(token) }
    }
}

/**
 * Registers a list as the right stick's scroll target.
 *
 * Kept as a composable so screens that need nothing else (a plain list) can opt
 * in with one line. Screens that also have search/top actions should pass
 * `scrollState` to [RegisterGamepadActions] instead of using both.
 */
@Composable
fun GamepadStickScrollEffect(
    listState: LazyListState,
    deadzone: Float = GamepadStickScroll.DEADZONE,
    speedPxPerSecond: Float = 2200f,
    onScrollDelta: ((Float) -> Unit)? = null,
) {
    val token = remember(listState) { Any() }
    val holder = remember(listState) { GamepadShortcuts.Actions() }

    SideEffect {
        holder.scrollState = listState
        holder.onScrollDelta = onScrollDelta
        holder.scrollDeadzone = deadzone
        holder.scrollSpeedPxPerSecond = speedPxPerSecond
        GamepadShortcuts.register(token, holder)
    }

    DisposableEffect(token) {
        onDispose { GamepadShortcuts.unregister(token) }
    }
}
