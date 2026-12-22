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
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import zx.azenith.R
import zx.azenith.ui.component.AZenithDialog
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.LeadingIcon
import zx.azenith.ui.component.MediaBannerEditorDialog
import zx.azenith.ui.component.MediaBannerRenderer
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.navigation.safePopBackStack
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.sidepanel.ZXSidePanelIcons
import zx.azenith.ui.util.KEY_SIDEPANEL_BANNER_IMAGE
import zx.azenith.ui.util.clearSidepanelBannerImage
import zx.azenith.ui.util.getBannerGradientAlpha
import zx.azenith.ui.util.getSidepanelBannerImage
import zx.azenith.ui.util.saveSidepanelBannerImage

@Composable
fun SidepanelWidgetsScreen(navController: NavController) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }

    val catalog = remember { ZXSidePanelConfigStore.overviewWidgetCatalog() }
    var layoutPair by remember { mutableStateOf(ZXSidePanelConfigStore.loadWidgetLayout(prefs)) }
    val activeWidgets = layoutPair.first
    val libraryWidgets = layoutPair.second

    var customBannerUri by remember { mutableStateOf(context.getSidepanelBannerImage()) }
    val gradientAlpha = remember { context.getBannerGradientAlpha() }
    var pendingEditorUri by remember { mutableStateOf<Uri?>(null) }
    var showResetDialog by remember { mutableStateOf(false) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                ZXSidePanelConfigStore.PREF_ACTIVE_WIDGETS,
                ZXSidePanelConfigStore.PREF_LIBRARY_WIDGETS -> {
                    layoutPair = ZXSidePanelConfigStore.loadWidgetLayout(sp)
                }
                KEY_SIDEPANEL_BANNER_IMAGE -> {
                    customBannerUri = context.getSidepanelBannerImage()
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val mediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { sourceUri ->
            var sizeBytes = 0L
            context.contentResolver.query(sourceUri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex != -1) sizeBytes = cursor.getLong(sizeIndex)
                }
            }
            val maxSize = 150 * 1024 * 1024L
            if (sizeBytes > maxSize) {
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.str_max_video_size))
                }
                return@let
            }
            pendingEditorUri = sourceUri
        }
    }

    pendingEditorUri?.let { editUri ->
        MediaBannerEditorDialog(
            sourceUri = editUri,
            cropAspectRatio = 3f,
            onDismiss = { pendingEditorUri = null },
            onSaved = { savedUri ->
                context.saveSidepanelBannerImage(savedUri)
                customBannerUri = savedUri
                pendingEditorUri = null
                scope.launch {
                    snackbarHostState.showSnackbar("Sidepanel banner updated")
                }
            }
        )
    }

    fun updateLayout(newActive: List<String>, newLibrary: List<String>) {
        layoutPair = newActive to newLibrary
        ZXSidePanelConfigStore.saveWidgetLayout(prefs, newActive, newLibrary)
    }

    fun moveWidget(index: Int, delta: Int) {
        val target = index + delta
        if (index !in activeWidgets.indices || target !in activeWidgets.indices) return
        val mutable = activeWidgets.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(target, item)
        updateLayout(mutable, libraryWidgets)
    }

    fun hideWidget(widgetId: String) {
        if (!activeWidgets.contains(widgetId)) return
        val nextActive = activeWidgets.filter { it != widgetId }
        val nextLibrary = if (libraryWidgets.contains(widgetId)) libraryWidgets else libraryWidgets + widgetId
        updateLayout(nextActive, nextLibrary)
    }

    fun addWidget(widgetId: String) {
        if (activeWidgets.contains(widgetId)) return
        val nextActive = activeWidgets + widgetId
        val nextLibrary = libraryWidgets.filter { it != widgetId }
        updateLayout(nextActive, nextLibrary)
    }

    RegisterGamepadActions(
        enabled = !showResetDialog && pendingEditorUri == null,
        onBack = { navController.safePopBackStack(); true },
        scrollState = listState
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AboutTopAppBar(
                title = "Widgets & Banner",
                onBack = { navController.safePopBackStack() },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentColor = ScaffoldContentColor(),
        containerColor = ScaffoldContainerColor(scheme.surface)
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .hazePageSource()
                .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_widgets"),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "banner_section") {
                ExpressiveList(
                    title = "Network & Clock Banner (3:1)",
                    content = listOf(
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                NetworkClockBannerPreviewCard(
                                    bannerUri = customBannerUri,
                                    gradientAlpha = gradientAlpha
                                )
                                Text(
                                    text = "Custom sidepanel banner is stored separately from the Manager header banner and cropped to 3:1.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        },
                        {
                            ExpressiveListItem(
                                onClick = {
                                    mediaPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                },
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.PhotoLibrary,
                                        contentDescription = "Choose Custom Banner"
                                    )
                                },
                                headlineContent = { Text("Choose Custom Banner") },
                                supportingContent = {
                                    Text(
                                        if (customBannerUri != null) "Replace custom 3:1 image, GIF or video"
                                        else "Pick an image, GIF or video (3:1 crop)"
                                    )
                                }
                            )
                        },
                        {
                            ExpressiveListItem(
                                onClick = {
                                    context.clearSidepanelBannerImage()
                                    customBannerUri = null
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Sidepanel banner reset to default")
                                    }
                                },
                                enabled = customBannerUri != null,
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.RestartAlt,
                                        contentDescription = "Reset Banner",
                                        contentColor = if (customBannerUri != null) scheme.error else scheme.onSurfaceVariant
                                    )
                                },
                                headlineContent = {
                                    Text(
                                        text = "Reset Banner to Default",
                                        color = if (customBannerUri != null) scheme.error else scheme.onSurfaceVariant
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        if (customBannerUri != null) "Revert to the built-in default banner"
                                        else "Already using the default banner"
                                    )
                                }
                            )
                        }
                    )
                )
            }

            item(key = "active_widgets_section") {
                if (activeWidgets.isEmpty()) {
                    ExpressiveList(
                        title = "Active Widgets (0)",
                        content = listOf {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "No active widgets",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface
                                )
                                Text(
                                    text = "Add widgets from the hidden list below or reset to defaults.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    )
                } else {
                    ExpressiveList(
                        title = "Active Widgets (${activeWidgets.size})",
                        content = activeWidgets.mapIndexed { index, widgetId ->
                            {
                                val meta = catalog[widgetId]
                                if (meta != null) {
                                    ExpressiveListItem(
                                        leadingContent = {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = scheme.primaryContainer,
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = ZXSidePanelIcons.get(meta.icon),
                                                        contentDescription = meta.title,
                                                        tint = scheme.onPrimaryContainer,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        },
                                        headlineContent = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = meta.title,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                Surface(
                                                    shape = CircleShape,
                                                    color = scheme.surfaceContainerHighest
                                                ) {
                                                    Text(
                                                        text = "#${index + 1}",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                        color = scheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        },
                                        supportingContent = {
                                            Text(
                                                text = meta.subtitle,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingContent = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                IconButton(
                                                    onClick = { moveWidget(index, -1) },
                                                    enabled = index > 0,
                                                    modifier = Modifier.size(34.dp),
                                                    colors = IconButtonDefaults.iconButtonColors(
                                                        contentColor = scheme.onSurface,
                                                        disabledContentColor = scheme.onSurfaceVariant.copy(alpha = 0.35f)
                                                    )
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                                        contentDescription = "Move up",
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { moveWidget(index, 1) },
                                                    enabled = index < activeWidgets.lastIndex,
                                                    modifier = Modifier.size(34.dp),
                                                    colors = IconButtonDefaults.iconButtonColors(
                                                        contentColor = scheme.onSurface,
                                                        disabledContentColor = scheme.onSurfaceVariant.copy(alpha = 0.35f)
                                                    )
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                                        contentDescription = "Move down",
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { hideWidget(widgetId) },
                                                    modifier = Modifier.size(34.dp),
                                                    colors = IconButtonDefaults.iconButtonColors(
                                                        contentColor = scheme.error
                                                    )
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Remove,
                                                        contentDescription = "Hide widget",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    )
                }
            }

            if (libraryWidgets.isNotEmpty()) {
                item(key = "library_widgets_section") {
                    ExpressiveList(
                        title = "Hidden Widgets (${libraryWidgets.size})",
                        content = libraryWidgets.map { widgetId ->
                            {
                                val meta = catalog[widgetId]
                                if (meta != null) {
                                    ExpressiveListItem(
                                        onClick = { addWidget(widgetId) },
                                        leadingContent = {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = scheme.surfaceContainerHighest,
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = ZXSidePanelIcons.get(meta.icon),
                                                        contentDescription = meta.title,
                                                        tint = scheme.onSurfaceVariant,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        },
                                        headlineContent = { Text(meta.title) },
                                        supportingContent = {
                                            Text(
                                                text = meta.subtitle,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        trailingContent = {
                                            IconButton(
                                                onClick = { addWidget(widgetId) },
                                                modifier = Modifier.size(34.dp),
                                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                    containerColor = scheme.primaryContainer,
                                                    contentColor = scheme.onPrimaryContainer
                                                )
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = "Add widget",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    )
                }
            }

            item(key = "reset_layout_section") {
                ExpressiveList(
                    content = listOf {
                        ExpressiveListItem(
                            onClick = { showResetDialog = true },
                            leadingContent = {
                                LeadingIcon(
                                    icon = Icons.Rounded.RestartAlt,
                                    contentDescription = "Reset Widget Order",
                                    contentColor = scheme.error
                                )
                            },
                            headlineContent = {
                                Text(
                                    text = "Reset Widget Order",
                                    color = scheme.error
                                )
                            },
                            supportingContent = {
                                Text("Restore all widgets to their default order and visibility")
                            }
                        )
                    }
                )
            }
        }
    }

    AZenithDialog(
        visible = showResetDialog,
        onDismiss = { showResetDialog = false },
        spec = DialogSpec.Confirm
    ) {
        Text(
            text = "Reset Widget Order?",
            style = MaterialTheme.typography.titleLarge,
            color = scheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "All sidepanel widgets will be restored to their default order and visibility. Your custom banner will be kept.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = { showResetDialog = false }) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    layoutPair = ZXSidePanelConfigStore.resetWidgetLayout(prefs)
                    showResetDialog = false
                    scope.launch {
                        snackbarHostState.showSnackbar("Widget order restored to default")
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.error,
                    contentColor = scheme.onError
                )
            ) {
                Text("Reset")
            }
        }
    }
}

@Composable
internal fun NetworkClockBannerPreviewCard(
    bannerUri: String?,
    gradientAlpha: Float,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(3f)
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceContainerLow)
    ) {
        MediaBannerRenderer(
            uriString = bannerUri,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            scheme.surfaceContainerLow.copy(alpha = gradientAlpha.coerceAtLeast(0.78f))
                        )
                    )
                )
        )
        Surface(
            shape = CircleShape,
            color = scheme.surfaceContainerLowest.copy(alpha = 0.78f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        ) {
            Text(
                text = if (bannerUri != null) "Custom • 3:1" else "Default • 3:1",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = scheme.primaryContainer.copy(alpha = 0.9f),
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = ZXSidePanelIcons.get("wifi"),
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "12:00",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Surface(
                        shape = CircleShape,
                        color = scheme.primary.copy(alpha = 0.85f)
                    ) {
                        Text(
                            text = "18 ms",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = scheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    text = "Wi-Fi • Battery 85%",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "120",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = scheme.primary,
                    maxLines = 1
                )
                Text(
                    text = "FPS",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
    }
}
