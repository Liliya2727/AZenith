/*
 * Copyright (C) 2026-2027 Zexshia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)

package zx.azenith.ui.gamespace

import zx.azenith.ui.sidepanel.ZXSidePanelService

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.WindowRecomposerFactory
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.chrisbanes.haze.HazeState
import zx.azenith.ui.component.GamepadDirectionRepeat
import zx.azenith.ui.component.GamepadInput
import zx.azenith.ui.component.GamepadStickScroll
import zx.azenith.ui.component.LocalActiveDialogCount
import zx.azenith.ui.component.LocalAppBlurEnabled
import zx.azenith.ui.component.LocalAppHazeState
import zx.azenith.ui.component.RootDialogsProvider
import zx.azenith.ui.theme.AZenithTheme
import zx.azenith.ui.util.BgmManager
import zx.azenith.ui.util.FixedMotionDurationScale
import zx.azenith.ui.util.TapHapticState

private tailrec fun Context.findGameSpaceActivity(): ZXGameSpaceActivity? = when (this) {
    is ZXGameSpaceActivity -> this
    is ContextWrapper -> baseContext.findGameSpaceActivity()
    else -> null
}

/**
 * Window recomposer factory installed process-wide from [ZXGameSpaceActivity.onCreate]
 * (window recomposers are only created on attach, so this precedes them). For windows
 * hosted by GameSpace — its activity window, its dialogs, and floating-app ComposeViews
 * created with the activity context — the base context already carries
 * [FixedMotionDurationScale], so Compose never installs its system animator-scale
 * element: every animation in those windows (declarative `animate*AsState`/`sharedBounds`
 * included) runs at 1x at any system scale, 0 included. All other windows (manager,
 * sidepanel service) get the stock lifecycle-aware recomposer unchanged.
 */
private object GameSpaceWindowRecomposerFactory : WindowRecomposerFactory {
    override fun createRecomposer(windowRootView: View): Recomposer =
        if (windowRootView.context.findGameSpaceActivity() != null) {
            windowRootView.createLifecycleAwareWindowRecomposer(FixedMotionDurationScale)
        } else {
            WindowRecomposerFactory.LifecycleAware.createRecomposer(windowRootView)
        }
}

/**
 * Hosts Game Space. Separate from [zx.azenith.MainActivity] because the shell needs a landscape,
 * immersive window that the rest of the manager must never inherit.
 */
class ZXGameSpaceActivity : ComponentActivity() {

    companion object {
        private const val TRIGGER_THRESHOLD = 0.5f
    }

    // Logical pressed state shared by the digital key and analog axis paths, so a
    // controller that reports both can't toggle an overlay twice per press.
    private var l2Held = false
    private var r2Held = false
    private var introCompleted = false

    /** Feed a synthesized L2/R2 key through this window so the hub's key handler sees it. */
    private fun emitTrigger(down: Boolean, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        val action = if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
        super.dispatchKeyEvent(KeyEvent(now, now, action, keyCode, 0))
        Log.d("PAD", "trigger synth key=$keyCode down=$down")
    }

    /** Synthesized direction keys must dispatch through this window, not the manager's. */
    private fun wireGamepadDirectionRepeat() {
        GamepadDirectionRepeat.sendKey = { code, action, repeat ->
            val now = android.os.SystemClock.uptimeMillis()
            super@ZXGameSpaceActivity.dispatchKeyEvent(KeyEvent(now, now, action, code, repeat))
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!introCompleted) {
            return true
        }
        GameSpaceInputSource.onTouchEvent(event)
        return super.dispatchTouchEvent(event)
    }

    private fun isSystemKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_HOME,
        KeyEvent.KEYCODE_POWER,
        KeyEvent.KEYCODE_SLEEP,
        KeyEvent.KEYCODE_WAKEUP,
        KeyEvent.KEYCODE_VOLUME_UP,
        KeyEvent.KEYCODE_VOLUME_DOWN,
        KeyEvent.KEYCODE_VOLUME_MUTE,
        KeyEvent.KEYCODE_APP_SWITCH,
        KeyEvent.KEYCODE_SYSRQ,
        KeyEvent.KEYCODE_ASSIST,
        KeyEvent.KEYCODE_VOICE_ASSIST -> true
        else -> false
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if ((!introCompleted || GameLaunchInputLock.isLocked) && !isSystemKey(event.keyCode)) {
            GamepadDirectionRepeat.release()
            l2Held = false
            r2Held = false
            return true
        }
        GameSpaceInputSource.onKeyEvent(event)
        // Real L2/R2 digital keys: keep the shared held state in sync and swallow
        // a duplicate arrived after we already synthesized the same press from
        // the analog axis.
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L2 ||
            event.keyCode == KeyEvent.KEYCODE_BUTTON_R2
        ) {
            val isL2 = event.keyCode == KeyEvent.KEYCODE_BUTTON_L2
            val held = if (isL2) l2Held else r2Held
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    GamepadInput.onDpadKey()
                    if (event.repeatCount == 0) {
                        if (held) {
                            Log.d("PAD", "trigger duplicate key ignored key=${event.keyCode}")
                            return true
                        }
                        if (isL2) l2Held = true else r2Held = true
                    }
                }
                KeyEvent.ACTION_UP -> {
                    if (isL2) l2Held = false else r2Held = false
                }
            }
        }
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_B || event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                onBackPressedDispatcher.onBackPressed()
            }
            return true
        }
        // Physical left/right feed the same accelerating pipeline as the stick
        // and hat so a held direction sweeps the game ribbon. R1/L1 and other
        // keys still reach the hub's own onPreviewKeyEvent handler.
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
            event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        ) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    GamepadInput.onDpadKey()
                    GamepadDirectionRepeat.onDirectionDown(event.keyCode)
                }
                KeyEvent.ACTION_UP -> GamepadDirectionRepeat.releaseIf(event.keyCode)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!introCompleted || GameLaunchInputLock.isLocked) {
            GamepadDirectionRepeat.release()
            l2Held = false
            r2Held = false
            return true
        }
        val source = event.source
        val isJoystick = source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
        val isGamepad = source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD
        if (event.action == MotionEvent.ACTION_MOVE && (isJoystick || isGamepad)) {
            // Analog triggers usually arrive only as motion axes (many pads never
            // emit BUTTON_L2/R2 key events). Synthesize the digital keys the hub
            // listens for. The shared held flag means a pad that sends both paths
            // won't fire the same press twice.
            val l2Value = maxOf(
                event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
                event.getAxisValue(MotionEvent.AXIS_BRAKE)
            )
            val r2Value = maxOf(
                event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
                event.getAxisValue(MotionEvent.AXIS_GAS)
            )
            val l2Down = l2Value >= TRIGGER_THRESHOLD
            val r2Down = r2Value >= TRIGGER_THRESHOLD
            if (l2Down != l2Held) {
                l2Held = l2Down
                if (l2Down) GameSpaceInputSource.onMotionEvent(event)
                emitTrigger(l2Down, KeyEvent.KEYCODE_BUTTON_L2)
            }
            if (r2Down != r2Held) {
                r2Held = r2Down
                if (r2Down) GameSpaceInputSource.onMotionEvent(event)
                emitTrigger(r2Down, KeyEvent.KEYCODE_BUTTON_R2)
            }
            GameSpaceGamepadMotion.handleStickAndHatMotion(event)
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Before setContent/attach: pin every GameSpace window's animations to 1x
        // regardless of the system animator duration scale (see factory above).
        WindowRecomposerPolicy.setFactory(GameSpaceWindowRecomposerFactory)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
        StatusBarGuard.restoreIfPending(this)
        wireGamepadDirectionRepeat()
        TapHapticState.init(this)
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        zx.azenith.ui.util.AudioUtil.isGameHubActive = true
        zx.azenith.ui.util.AudioUtil.init(this)
        BgmManager.init(this)

        // Pitch-black window background so the shared-element morph to pure black from
        // Manager's HomeScreen hands off with zero flash before the first Compose frame.
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attrib = window.attributes
            attrib.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = attrib
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        if (ZXSidePanelService.isForceSidepanelEnabled() && !ZXSidePanelService.isServiceActive) {
            ZXSidePanelService.show(this)
        }

        setContent {
            // Material You straight through: the shell reads the same dynamic palette as the
            // manager, in whichever mode the system is in, so there is no branded dark room.
            AZenithTheme {
                val context = LocalContext.current
                val settingsPrefs = remember {
                    context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                }
                var isBlurEnabled by remember {
                    mutableStateOf(settingsPrefs.getBoolean("expressive_blur_ui", false))
                }
                val hazeState = remember { HazeState() }
                val activeDialogCount = remember { mutableStateOf(0) }
                val snackbarHostState = remember { SnackbarHostState() }

                DisposableEffect(settingsPrefs) {
                    val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
                        if (key == "expressive_blur_ui") {
                            val newBlur = prefs.getBoolean("expressive_blur_ui", false)
                            if (isBlurEnabled != newBlur) isBlurEnabled = newBlur
                        }
                    }
                    settingsPrefs.registerOnSharedPreferenceChangeListener(listener)
                    onDispose {
                        settingsPrefs.unregisterOnSharedPreferenceChangeListener(listener)
                    }
                }

                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Ltr,
                    LocalAppHazeState provides hazeState,
                    LocalAppBlurEnabled provides isBlurEnabled,
                    LocalActiveDialogCount provides activeDialogCount,
                    LocalGameSpaceSnackbarHostState provides snackbarHostState
                ) {
                    RootDialogsProvider {
                        ZXGameSpaceShell(
                            onExit = { finish() },
                            onExitApp = { finishAffinity() },
                            onIntroFinished = {
                                if (!introCompleted) {
                                    introCompleted = true
                                    if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                                        BgmManager.onActivityResume(this@ZXGameSpaceActivity)
                                    }
                                }
                            },
                            snackbarHostState = snackbarHostState
                        )
                    }
                }
            }
        }
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onStart() {
        super.onStart()
        StatusBarGuard.restoreIfPending(this)
    }

    override fun onResume() {
        super.onResume()
        StatusBarGuard.restoreIfPending(this)
        // This window owns direction-key dispatch while GameSpace is foreground.
        wireGamepadDirectionRepeat()
        ZXSidePanelService.hide(this)
        zx.azenith.ui.util.AudioUtil.onActivityResume(this)
        if (introCompleted) {
            BgmManager.onActivityResume(this)
        }
    }

    override fun onPause() {
        super.onPause()
        GamepadDirectionRepeat.release()
        GamepadStickScroll.reset()
        zx.azenith.ui.util.AudioUtil.onActivityPause()
        BgmManager.onActivityPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        GameLaunchInputLock.isLocked = false
        zx.azenith.ui.util.AudioUtil.isGameHubActive = false
        zx.azenith.ui.util.AudioUtil.release()
        BgmManager.onDestroy()
    }
}
