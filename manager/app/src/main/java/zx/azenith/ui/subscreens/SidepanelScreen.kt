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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package zx.azenith.ui.subscreens

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import zx.azenith.R
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.ExpressiveSwitchItem
import zx.azenith.ui.component.LeadingIcon
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.sidepanel.ZXSidePanelService

@Composable
fun SidepanelScreen(navController: NavController) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val prefs = remember(context) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }
    var sidepanelOn by remember {
        mutableStateOf(prefs.getBoolean("gamespace_sidepanel_enabled", false))
    }
    var screenRecordOn by remember {
        mutableStateOf(prefs.getBoolean("gs_screenrecord_enabled", true))
    }
    val screenRecSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var recResolution by remember { mutableStateOf(prefs.getString("gs_rec_resolution", "720p") ?: "720p") }
    var recFps by remember { mutableIntStateOf(prefs.getInt("gs_rec_fps", 60).coerceIn(30, 120)) }
    var recBitrate by remember { mutableIntStateOf(prefs.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24)) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "gamespace_sidepanel_enabled" -> sidepanelOn = sp.getBoolean("gamespace_sidepanel_enabled", false)
                "gs_screenrecord_enabled" -> screenRecordOn = sp.getBoolean("gs_screenrecord_enabled", true)
                "gs_rec_resolution" -> recResolution = sp.getString("gs_rec_resolution", "720p") ?: "720p"
                "gs_rec_fps" -> recFps = sp.getInt("gs_rec_fps", 60).coerceIn(30, 120)
                "gs_rec_bitrate_mbps" -> recBitrate = sp.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    RegisterGamepadActions(
        enabled = true,
        onBack = {
            navController.safePopBackStack()
            true
        },
        scrollState = listState,
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                AboutTopAppBar(
                    title = stringResource(R.string.sidepanels_title),
                    onBack = { navController.safePopBackStack() },
                    scrollBehavior = scrollBehavior
                )
            },
            contentColor = ScaffoldContentColor(),
            containerColor = ScaffoldContainerColor(MaterialTheme.colorScheme.surface)
        ) { innerPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .hazePageSource()
                    .gamepadScreenEntry(scopeKey = "subscreen:sidepanel"),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                )
            ) {
                item {
                    ExpressiveList(
                        content = listOf(
                            {
                                ExpressiveSwitchItem(
                                    icon = Icons.AutoMirrored.Rounded.ViewSidebar,
                                    title = stringResource(R.string.sidepanel_enable_title),
                                    summary = stringResource(R.string.sidepanel_enable_desc),
                                    checked = sidepanelOn,
                                    focusKey = "sidepanel.enable",
                                    onCheckedChange = { checked ->
                                        if (checked && !Settings.canDrawOverlays(context)) {
                                            val intent = Intent(
                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.parse("package:${context.packageName}")
                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            runCatching { context.startActivity(intent) }
                                            return@ExpressiveSwitchItem
                                        }
                                        sidepanelOn = checked
                                        prefs.edit().putBoolean("gamespace_sidepanel_enabled", checked).apply()
                                        if (!checked) {
                                            ZXSidePanelService.hide(context)
                                        }
                                    }
                                )
                            }
                        )
                    )
                }

                if (screenRecSupported) {
                    item {
                        Spacer(modifier = Modifier.height(14.dp))
                        val resLabel = when (recResolution) {
                            "1080p" -> "1080p"
                            "native" -> "Native"
                            else -> "720p"
                        }
                        ExpressiveList(
                            content = listOf(
                                {
                                    ExpressiveSwitchItem(
                                        icon = Icons.Rounded.Videocam,
                                        title = stringResource(R.string.sidepanel_screenrecord_title),
                                        summary = stringResource(R.string.sidepanel_screenrecord_desc),
                                        checked = screenRecordOn,
                                        focusKey = "sidepanel.screenrecord.enabled",
                                        onCheckedChange = { checked ->
                                            screenRecordOn = checked
                                            prefs.edit().putBoolean("gs_screenrecord_enabled", checked).apply()
                                        }
                                    )
                                },
                                {
                                    ExpressiveListItem(
                                        onClick = { navController.navigate("screenrecordscreen") },
                                        focusKey = "sidepanel.screenrecord",
                                        leadingContent = {
                                            LeadingIcon(
                                                icon = Icons.Rounded.Videocam,
                                                contentDescription = "Screen Recorder",
                                                contentColor = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        headlineContent = { Text(stringResource(R.string.sidepanel_screenrecord_title)) },
                                        supportingContent = {
                                            Text("$resLabel • $recFps FPS • $recBitrate Mbps")
                                        },
                                        trailingContent = {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = null
                                            )
                                        }
                                    )
                                }
                            )
                        )
                    }
                }
            }
        }
    }
}
