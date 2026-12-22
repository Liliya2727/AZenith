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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package zx.azenith.ui.gamespace

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import zx.azenith.R
import zx.azenith.ipc.AZenithIpcClient
import zx.azenith.ui.component.LocalAppHazeState
import zx.azenith.ui.component.ZenithSnackbarHost
import zx.azenith.ui.util.RootUtils
import zx.azenith.ui.viewmodel.ApplistViewmodel

val LocalGameSpaceSnackbarHostState = compositionLocalOf<SnackbarHostState?> { null }

/**
 * Lets non-Composable GameSpace helpers (e.g. [GameLauncher], [GameLaunchController])
 * post messages to the active [ZenithSnackbarHost], falling back to [Toast] if the shell
 * is not currently attached.
 */
internal object GameSpaceSnackbarBridge {
    private var hostState: SnackbarHostState? = null
    private var scope: CoroutineScope? = null

    fun attach(hostState: SnackbarHostState, scope: CoroutineScope) {
        this.hostState = hostState
        this.scope = scope
    }

    fun detach(hostState: SnackbarHostState) {
        if (this.hostState === hostState) {
            this.hostState = null
            this.scope = null
        }
    }

    fun show(context: Context, message: String) {
        val activeHost = hostState
        val activeScope = scope
        if (activeHost != null && activeScope != null) {
            activeScope.launch {
                activeHost.showSnackbar(message)
            }
        } else {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Game Space in one place: the boot intro hands off to the hub, and both sit on the same scheme
 * surface the manager fades through, so there is no seam between the two.
 *
 * The install side of the mode (the manager covering the screen and starting this) lives in
 * `ui/subscreens/ExperimentalScreen.kt`; this composable only owns the shell itself.
 */
@Composable
fun ZXGameSpaceShell(
    onExit: () -> Unit,
    onExitApp: () -> Unit = {},
    onIntroFinished: () -> Unit = {},
    snackbarHostState: SnackbarHostState = LocalGameSpaceSnackbarHostState.current ?: remember { SnackbarHostState() }
) {
    val context = LocalContext.current
    val motion = MaterialTheme.motionScheme
    val applist: ApplistViewmodel = viewModel()
    val scope = rememberCoroutineScope()
    val rootHazeState = LocalAppHazeState.current

    DisposableEffect(snackbarHostState, scope) {
        GameSpaceSnackbarBridge.attach(snackbarHostState, scope)
        onDispose {
            GameSpaceSnackbarBridge.detach(snackbarHostState)
        }
    }

    var introActive by remember { mutableStateOf(true) }
    var leaving by remember { mutableStateOf(false) }
    val introReveal = remember { IntroRevealState() }
    val exitFade = remember { Animatable(0f) }

    LaunchedEffect(Unit) { applist.loadApps(context) }

    // The list is a companion-level snapshot state, so it re-reads itself when the load lands.
    val installed = ApplistViewmodel.apps
    val games = remember(installed) {
        installed
            .filter { it.isRecommended || it.isEnabledInConfig }
            .sortedWith(
                compareByDescending<ApplistViewmodel.AppInfo> { it.isEnabledInConfig }
                    .thenBy { it.label.lowercase() }
            )
    }
    val userApps = remember(installed) {
        installed
            .filter { !it.isSystem }
            .sortedWith(
                compareByDescending<ApplistViewmodel.AppInfo> { it.isEnabledInConfig }
                    .thenByDescending { it.isRecommended }
                    .thenBy { it.label.lowercase() }
            )
    }

    val profileRes by RootUtils.observeProfileRes().collectAsState(initial = R.string.status_unknown)
    val profileValue by RootUtils.observeProfileValue().collectAsState(initial = "")
    val profile = stringResource(profileRes)

    LaunchedEffect(leaving) {
        if (!leaving) return@LaunchedEffect
        exitFade.animateTo(1f, motion.defaultEffectsSpec())
        onExit()
    }

    // Back skips the intro, then hub handles back navigation and confirmation dialogue.
    BackHandler(enabled = introActive) {
        introActive = false
        scope.launch {
            introReveal.snapCompleted()
        }
        onIntroFinished()
    }

    CompositionLocalProvider(LocalIntroRevealState provides introReveal) {
        val shellModifier = Modifier
            .fillMaxSize()
            .let { if (rootHazeState != null) it.hazeSource(rootHazeState) else it }
            .background(MaterialTheme.colorScheme.surface)
        Box(modifier = shellModifier) {
            // The Hub sits at full layout scale underneath so HomeWordmark reports its
            // exact final window bounds for the wordmark morph, while the ribbon and UI
            // chrome animate in sequentially via LocalIntroRevealState.
            Box(modifier = Modifier.fillMaxSize()) {
                ZXGameSpaceHub(
                    introActive = introActive,
                    profile = profile,
                    profileValue = profileValue,
                    games = games,
                    allApps = userApps,
                    onApplyProfile = { id ->
                        scope.launch(Dispatchers.IO) {
                            val modeInt = id.toIntOrNull()
                            if (modeInt == null || !AZenithIpcClient.setProfile(modeInt)) {
                                com.topjohnwu.superuser.Shell.cmd(
                                    "/data/adb/modules/AZenith/system/bin/sys.azenith-service -p $id"
                                ).submit()
                            }
                        }
                    },
                    onLaunch = { app -> GameLauncher.launchAsync(scope, context, app.packageName, app.label) },
                    onExit = { leaving = true },
                    onExitApp = onExitApp,
                    loading = applist.isRefreshing
                )
            }

            if (introActive) {
                ZXGameSpaceIntro(
                    onFinished = {
                        introActive = false
                        onIntroFinished()
                    }
                )
            }

            ZenithSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = exitFade.value }
                    .background(MaterialTheme.colorScheme.surface)
            )
        }
    }
}

/**
 * Hands the game to the launcher through the single [GameLauncher] entry point.
 */
internal fun launchGame(
    scope: kotlinx.coroutines.CoroutineScope,
    context: android.content.Context,
    packageName: String,
    label: String? = null
) {
    GameLauncher.launchAsync(scope, context, packageName, label)
}
