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

import zx.azenith.R
import androidx.compose.ui.res.stringResource
import android.content.Context
import android.content.SharedPreferences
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
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import zx.azenith.ui.component.ExpressiveDropdownItem
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveSwitchItem
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.sidepanel.loadScreenRecAudioMode

@Composable
fun ScreenRecordScreen(navController: NavController) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val prefs = remember(context) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }

    var recResolution by remember { mutableStateOf(prefs.getString("gs_rec_resolution", "720p") ?: "720p") }
    var recFps by remember { mutableIntStateOf(prefs.getInt("gs_rec_fps", 60).coerceIn(30, 120)) }
    var recBitrate by remember { mutableIntStateOf(prefs.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24)) }
    var recAudioMode by remember { mutableStateOf(loadScreenRecAudioMode(prefs)) }
    var recFloatingIndicator by remember { mutableStateOf(prefs.getBoolean("gs_rec_floating_indicator", true)) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "gs_rec_resolution" -> recResolution = sp.getString("gs_rec_resolution", "720p") ?: "720p"
                "gs_rec_fps" -> recFps = sp.getInt("gs_rec_fps", 60).coerceIn(30, 120)
                "gs_rec_bitrate_mbps" -> recBitrate = sp.getInt("gs_rec_bitrate_mbps", 6).coerceIn(4, 24)
                "gs_rec_audio", "gs_rec_audio_mode" -> recAudioMode = loadScreenRecAudioMode(sp)
                "gs_rec_floating_indicator" -> recFloatingIndicator = sp.getBoolean("gs_rec_floating_indicator", true)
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

    val resKeys = remember { listOf("720p", "1080p", "native") }
    val resLabels = remember { listOf("720p (Light)", "1080p (HD)", "Native") }
    val fpsValues = remember { listOf(30, 60, 90, 120) }
    val fpsLabels = remember { listOf("30 FPS", "60 FPS", "90 FPS", "120 FPS") }
    val bitrateValues = remember { listOf(4, 6, 8, 12, 16, 20) }
    val bitrateLabels = remember { listOf("4 Mbps", "6 Mbps", "8 Mbps", "12 Mbps", "16 Mbps", "20 Mbps") }
    val audioKeys = remember { listOf("none", "internal", "mic", "both") }
    val audioLabels = remember { listOf("Off", "Internal audio", "Microphone", "Internal + Mic") }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                AboutTopAppBar(
                    title = stringResource(R.string.screenrec_title),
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
                    .gamepadScreenEntry(scopeKey = "subscreen:screenrecord"),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                )
            ) {
                item {
                    ExpressiveList(
                        title = stringResource(R.string.screenrec_section_video),
                        content = listOf(
                            {
                                ExpressiveDropdownItem(
                                    icon = Icons.Rounded.AspectRatio,
                                    title = stringResource(R.string.screenrec_resolution),
                                    items = resLabels,
                                    selectedIndex = resKeys.indexOf(recResolution).coerceAtLeast(0),
                                    focusKey = "screenrec.resolution",
                                    onItemSelected = { idx ->
                                        val chosen = resKeys.getOrElse(idx) { "720p" }
                                        recResolution = chosen
                                        prefs.edit().putString("gs_rec_resolution", chosen).apply()
                                    }
                                )
                            },
                            {
                                ExpressiveDropdownItem(
                                    icon = Icons.Rounded.Speed,
                                    title = stringResource(R.string.screenrec_frame_rate),
                                    items = fpsLabels,
                                    selectedIndex = fpsValues.indexOf(recFps).coerceAtLeast(0),
                                    focusKey = "screenrec.fps",
                                    onItemSelected = { idx ->
                                        val chosen = fpsValues.getOrElse(idx) { 60 }
                                        recFps = chosen
                                        prefs.edit().putInt("gs_rec_fps", chosen).apply()
                                    }
                                )
                            },
                            {
                                ExpressiveDropdownItem(
                                    icon = Icons.Rounded.Videocam,
                                    title = stringResource(R.string.screenrec_video_bitrate),
                                    items = bitrateLabels,
                                    selectedIndex = bitrateValues.indexOf(recBitrate).coerceAtLeast(0),
                                    focusKey = "screenrec.bitrate",
                                    onItemSelected = { idx ->
                                        val chosen = bitrateValues.getOrElse(idx) { 6 }
                                        recBitrate = chosen
                                        prefs.edit().putInt("gs_rec_bitrate_mbps", chosen).apply()
                                    }
                                )
                            }
                        )
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(14.dp))
                    ExpressiveList(
                        title = stringResource(R.string.section_audio),
                        content = listOf(
                            {
                                ExpressiveDropdownItem(
                                    icon = Icons.Rounded.GraphicEq,
                                    title = stringResource(R.string.screenrec_audio_source),
                                    items = audioLabels,
                                    selectedIndex = audioKeys.indexOf(recAudioMode).coerceAtLeast(0),
                                    focusKey = "screenrec.audio",
                                    onItemSelected = { idx ->
                                        val chosen = audioKeys.getOrElse(idx) { "internal" }
                                        recAudioMode = chosen
                                        prefs.edit()
                                            .putString("gs_rec_audio_mode", chosen)
                                            .putBoolean("gs_rec_audio", chosen != "none")
                                            .apply()
                                    }
                                )
                            }
                        )
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(14.dp))
                    ExpressiveList(
                        title = stringResource(R.string.screenrec_section_overlay),
                        content = listOf(
                            {
                                ExpressiveSwitchItem(
                                    icon = Icons.Rounded.PictureInPictureAlt,
                                    title = stringResource(R.string.screenrec_floating_indicator),
                                    summary = stringResource(R.string.screenrec_floating_indicator_desc),
                                    checked = recFloatingIndicator,
                                    focusKey = "screenrec.floating_indicator",
                                    onCheckedChange = { enabled ->
                                        recFloatingIndicator = enabled
                                        prefs.edit().putBoolean("gs_rec_floating_indicator", enabled).apply()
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
