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

package zx.azenith.ui.subscreens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import zx.azenith.R
import zx.azenith.ipc.AZenithIpcClient
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveSwitchItem
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.theme.azShape

const val GESTURE_HOOK_PACKAGE = "zx.azenith.gesturehook"
const val PREF_EXP_GESTURE_LOCK_ENABLED = "exp_gesture_lock_enabled"
private const val BOOT_MARKER_SYSFW = "zx_gesture_hook_sysfw_boot"
private const val BOOT_MARKER_SYSUI = "zx_gesture_hook_sysui_boot"

data class GestureHookActiveStatus(
    val systemFrameworkActive: Boolean,
    val systemUiActive: Boolean
) {
    val isAnyActive: Boolean get() = systemFrameworkActive || systemUiActive
}

fun isGestureHookInstalled(context: Context): Boolean = runCatching {
    context.packageManager.getPackageInfo(GESTURE_HOOK_PACKAGE, 0)
    true
}.getOrDefault(false)

fun readGestureHookActiveStatus(context: Context): GestureHookActiveStatus {
    val cr = context.contentResolver ?: return GestureHookActiveStatus(false, false)
    val bootCount = runCatching {
        android.provider.Settings.Global.getInt(cr, android.provider.Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)
    if (bootCount <= 0) return GestureHookActiveStatus(false, false)
    val sysFw = runCatching {
        android.provider.Settings.Global.getInt(cr, BOOT_MARKER_SYSFW, -1) == bootCount
    }.getOrDefault(false)
    val sysUi = runCatching {
        android.provider.Settings.Global.getInt(cr, BOOT_MARKER_SYSUI, -1) == bootCount
    }.getOrDefault(false)
    return GestureHookActiveStatus(sysFw, sysUi)
}

/**
 * Experimental feature switches. Currently surfaces the Sidepanel Lock Gesture
 * toggle when the standalone LSPosed companion (`zx.azenith.gesturehook`) is installed.
 */
@Composable
fun ExperimentalScreen(navController: NavController) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val settingsPrefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var companionInstalled by remember { mutableStateOf(isGestureHookInstalled(context)) }
    var hookStatus by remember { mutableStateOf(readGestureHookActiveStatus(context)) }
    var gestureLockEnabled by remember {
        mutableStateOf(settingsPrefs.getBoolean(PREF_EXP_GESTURE_LOCK_ENABLED, false))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                companionInstalled = isGestureHookInstalled(context)
                hookStatus = readGestureHookActiveStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    RegisterGamepadActions(
        enabled = true,
        onBack = {
            navController.safePopBackStack()
            true
        }
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                AboutTopAppBar(
                    title = stringResource(R.string.section_experimental),
                    onBack = { navController.safePopBackStack() },
                    scrollBehavior = scrollBehavior
                )
            },
            contentColor = ScaffoldContentColor(),
            containerColor = ScaffoldContainerColor(MaterialTheme.colorScheme.surface)
        ) { innerPadding ->
            if (companionInstalled) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazePageSource()
                        .gamepadScreenEntry(scopeKey = "subscreen:experimental")
                        .verticalScroll(rememberScrollState())
                        .padding(
                            top = innerPadding.calculateTopPadding() + 16.dp,
                            start = 16.dp,
                            end = 16.dp,
                            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val activeScopes = buildList {
                        if (hookStatus.systemFrameworkActive) {
                            add(stringResource(R.string.experimental_gesture_lock_scope_sysfw))
                        }
                        if (hookStatus.systemUiActive) {
                            add(stringResource(R.string.experimental_gesture_lock_scope_sysui))
                        }
                    }.joinToString(" & ")
                    val gestureSummary = if (hookStatus.isAnyActive) {
                        stringResource(R.string.experimental_gesture_lock_summary_active, activeScopes)
                    } else {
                        stringResource(R.string.experimental_gesture_lock_summary_inactive)
                    }
                    ExpressiveList(
                        content = listOf(
                            {
                                ExpressiveSwitchItem(
                                    icon = Icons.Rounded.Lock,
                                    title = stringResource(R.string.experimental_gesture_lock_title),
                                    summary = gestureSummary,
                                    checked = gestureLockEnabled,
                                    onCheckedChange = { checked ->
                                        gestureLockEnabled = checked
                                        settingsPrefs.edit()
                                            .putBoolean(PREF_EXP_GESTURE_LOCK_ENABLED, checked)
                                            .apply()
                                        if (!checked) {
                                            scope.launch(Dispatchers.IO) {
                                                AZenithIpcClient.setGestureLock(false)
                                            }
                                        }
                                    }
                                )
                            }
                        )
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazePageSource()
                        .gamepadScreenEntry(scopeKey = "subscreen:experimental")
                        .padding(
                            top = innerPadding.calculateTopPadding(),
                            start = 32.dp,
                            end = 32.dp,
                            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .clip(azShape(26.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Science,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = stringResource(R.string.experimental_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.experimental_empty_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
