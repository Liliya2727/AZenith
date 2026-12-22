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

package zx.azenith.ui.gamespace.settings

import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import zx.azenith.R
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.MediaBannerEditorDialog
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.gamespace.GameSpaceDialog
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.sidepanel.ZXSidePanelIcons
import zx.azenith.ui.subscreens.NetworkClockBannerPreviewCard
import zx.azenith.ui.util.AudioUtil
import zx.azenith.ui.util.KEY_SIDEPANEL_BANNER_IMAGE
import zx.azenith.ui.util.clearSidepanelBannerImage
import zx.azenith.ui.util.getBannerGradientAlpha
import zx.azenith.ui.util.getSidepanelBannerImage
import zx.azenith.ui.util.saveSidepanelBannerImage

@Composable
internal fun SidepanelWidgetsSubPane(
    prefs: SharedPreferences,
    firstFocusRequester: FocusRequester,
    onFirstPositioned: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()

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
        contract = ActivityResultContracts.PickVisualMedia()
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
                Toast.makeText(context, context.getString(R.string.str_max_video_size), Toast.LENGTH_SHORT).show()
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
                Toast.makeText(context, "Sidepanel banner updated", Toast.LENGTH_SHORT).show()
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
        AudioUtil.playOk(context)
        val mutable = activeWidgets.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(target, item)
        updateLayout(mutable, libraryWidgets)
    }

    fun hideWidget(widgetId: String) {
        if (!activeWidgets.contains(widgetId)) return
        AudioUtil.playOk(context)
        val nextActive = activeWidgets.filter { it != widgetId }
        val nextLibrary = if (libraryWidgets.contains(widgetId)) libraryWidgets else libraryWidgets + widgetId
        updateLayout(nextActive, nextLibrary)
    }

    fun addWidget(widgetId: String) {
        if (activeWidgets.contains(widgetId)) return
        AudioUtil.playOk(context)
        val nextActive = activeWidgets + widgetId
        val nextLibrary = libraryWidgets.filter { it != widgetId }
        updateLayout(nextActive, nextLibrary)
    }

    RegisterGamepadActions(
        enabled = !showResetDialog && pendingEditorUri == null,
        columnScrollState = scrollState,
        onBack = { onBackClick(); true }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SidepanelSubTabHeader(
            title = "Widgets & Banner",
            subtitle = "${activeWidgets.size} active • ${if (customBannerUri != null) "Custom 3:1 banner" else "Default 3:1 banner"}",
            onBackClick = onBackClick
        )

        // Bento Card 1: Network & Clock Banner (3:1)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = scheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Network & Clock Banner",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "Fixed 3:1 ratio • Separate from Manager banner",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }

                NetworkClockBannerPreviewCard(
                    bannerUri = customBannerUri,
                    gradientAlpha = gradientAlpha
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BentoPillActionButton(
                        icon = Icons.Rounded.PhotoLibrary,
                        label = if (customBannerUri != null) "Change Banner" else "Choose Banner",
                        containerColor = scheme.primaryContainer,
                        contentColor = scheme.onPrimaryContainer,
                        enabled = true,
                        onClick = {
                            AudioUtil.playOk(context)
                            mediaPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(firstFocusRequester)
                            .onGloballyPositioned { onFirstPositioned() }
                    )

                    BentoPillActionButton(
                        icon = Icons.Rounded.RestartAlt,
                        label = "Reset Banner",
                        containerColor = if (customBannerUri != null) scheme.errorContainer else scheme.surfaceContainerHigh,
                        contentColor = if (customBannerUri != null) scheme.onErrorContainer else scheme.onSurfaceVariant,
                        enabled = customBannerUri != null,
                        onClick = {
                            AudioUtil.playOk(context)
                            context.clearSidepanelBannerImage()
                            customBannerUri = null
                            Toast.makeText(context, "Sidepanel banner reset to default", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Bento Card 2: Active Widgets Order
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = scheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Active Widgets (${activeWidgets.size})",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "Reorder widgets shown on the sidepanel dashboard",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.errorContainer.copy(alpha = 0.85f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .gamepadFocusOutline(RoundedCornerShape(12.dp))
                            .clickable {
                                AudioUtil.playOk(context)
                                showResetDialog = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = "Reset order",
                                tint = scheme.onErrorContainer,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Reset",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onErrorContainer
                            )
                        }
                    }
                }

                if (activeWidgets.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainerHigh.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No active widgets. Add widgets from the hidden list below or tap Reset.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    activeWidgets.forEachIndexed { index, widgetId ->
                        val meta = catalog[widgetId] ?: return@forEachIndexed
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = scheme.surfaceContainerHigh.copy(alpha = 0.72f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(11.dp),
                                    color = scheme.primaryContainer,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = ZXSidePanelIcons.get(meta.icon),
                                            contentDescription = meta.title,
                                            tint = scheme.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = meta.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = scheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Surface(
                                            shape = CircleShape,
                                            color = scheme.surfaceContainerLowest
                                        ) {
                                            Text(
                                                text = "#${index + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = scheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = meta.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    BentoIconCircleButton(
                                        icon = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "Move up",
                                        enabled = index > 0,
                                        containerColor = scheme.surfaceContainerHighest,
                                        contentColor = scheme.onSurface,
                                        onClick = { moveWidget(index, -1) }
                                    )
                                    BentoIconCircleButton(
                                        icon = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Move down",
                                        enabled = index < activeWidgets.lastIndex,
                                        containerColor = scheme.surfaceContainerHighest,
                                        contentColor = scheme.onSurface,
                                        onClick = { moveWidget(index, 1) }
                                    )
                                    BentoIconCircleButton(
                                        icon = Icons.Rounded.Remove,
                                        contentDescription = "Hide widget",
                                        enabled = true,
                                        containerColor = scheme.errorContainer,
                                        contentColor = scheme.onErrorContainer,
                                        onClick = { hideWidget(widgetId) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bento Card 3: Hidden Widgets (Library)
        if (libraryWidgets.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = scheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column {
                        Text(
                            text = "Hidden Widgets (${libraryWidgets.size})",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "Add widgets back to the sidepanel dashboard",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }

                    libraryWidgets.forEach { widgetId ->
                        val meta = catalog[widgetId] ?: return@forEach
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = scheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(11.dp),
                                    color = scheme.surfaceContainerHighest,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = ZXSidePanelIcons.get(meta.icon),
                                            contentDescription = meta.title,
                                            tint = scheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = meta.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = meta.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                BentoIconCircleButton(
                                    icon = Icons.Rounded.Add,
                                    contentDescription = "Add widget",
                                    enabled = true,
                                    containerColor = scheme.primaryContainer,
                                    contentColor = scheme.onPrimaryContainer,
                                    onClick = { addWidget(widgetId) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    GameSpaceDialog(
        visible = showResetDialog,
        overlayTag = "SidepanelWidgetsReset",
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
                    Toast.makeText(context, "Widget order restored to default", Toast.LENGTH_SHORT).show()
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
private fun BentoPillActionButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = modifier
            .height(42.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(14.dp))
            .then(if (enabled) Modifier.gamepadFocusOutline(RoundedCornerShape(14.dp)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BentoIconCircleButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier
            .size(32.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(CircleShape)
            .then(if (enabled) Modifier.gamepadFocusOutline(CircleShape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}
