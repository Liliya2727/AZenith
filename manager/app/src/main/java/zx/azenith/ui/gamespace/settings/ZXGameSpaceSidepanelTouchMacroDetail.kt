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

package zx.azenith.ui.gamespace.settings

import android.content.SharedPreferences
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt
import zx.azenith.ui.component.AZenithSheet
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.RootAppDialog
import zx.azenith.ui.component.SheetItem
import zx.azenith.ui.component.SheetRowStyle
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.gamespace.GameSpaceDialog
import zx.azenith.ui.gamespace.SettingsActionCard
import zx.azenith.ui.sidepanel.TouchMacroDetailHeroIllustration
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore

@Composable
internal fun GameSpaceSidepanelTouchMacroDetail(
    prefs: SharedPreferences,
    macroId: String,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    var macro by remember(macroId) {
        mutableStateOf(ZXSidePanelConfigStore.loadTouchMacros(context).firstOrNull { it.id == macroId })
    }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember { mutableStateOf("") }
    var showExportSheet by remember { mutableStateOf(false) }
    var requestHideExportSheet by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    DisposableEffect(prefs, macroId) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == ZXSidePanelConfigStore.PREF_TOUCH_RECORDS_REV) {
                macro = ZXSidePanelConfigStore.loadTouchMacros(context).firstOrNull { it.id == macroId }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    LaunchedEffect(macro) {
        if (macro == null) {
            onBackClick()
        }
    }

    val current = macro ?: return

    BackHandler(enabled = !showRenameDialog && !showDeleteDialog && !showExportSheet) {
        onBackClick()
    }

    val saveToFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            ZXSidePanelConfigStore.exportTouchMacroToUri(context, current, uri)
                .onSuccess {
                    Toast.makeText(context, "Saved ${current.name}", Toast.LENGTH_SHORT).show()
                }
                .onFailure { err ->
                    Toast.makeText(context, err.message ?: "Save failed", Toast.LENGTH_SHORT).show()
                }
        }
    }

    RegisterGamepadActions(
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
        val sec = current.durationMs / 1000.0
        val mode = if (current.loopMode) "Loop" else "Once"
        SidepanelSubTabHeader(
            title = current.name,
            subtitle = String.format(Locale.US, "%.1fs • %.2gx • %s", sec, current.speed, mode),
            onBackClick = onBackClick
        )

        TouchMacroDetailHeroIllustration(item = current)

        SettingsActionCard(
            icon = Icons.Rounded.Edit,
            title = "Rename Macro",
            summary = current.name,
            onClick = {
                renameDraft = current.name
                showRenameDialog = true
            }
        )

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Overlay Size",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "${current.sizeDp}dp",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.primary
                    )
                }
                ZenithSlider(
                    value = current.sizeDp.toFloat(),
                    onValueChange = { v ->
                        val snapped = v.roundToInt().coerceIn(34, 64)
                        macro = current.copy(sizeDp = snapped)
                    },
                    onValueChangeFinished = {
                        val latest = macro ?: return@ZenithSlider
                        val updated = ZXSidePanelConfigStore.updateTouchMacroSize(context, latest.id, latest.sizeDp)
                        macro = updated.firstOrNull { it.id == macroId }
                    },
                    valueRange = 34f..64f
                )
            }
        }

        SettingsActionCard(
            icon = Icons.Rounded.Share,
            title = "Export Macro",
            summary = "Save to folder or share config file",
            onClick = { showExportSheet = true }
        )

        SettingsActionCard(
            icon = Icons.Rounded.Delete,
            title = "Delete Macro",
            summary = "Permanently remove this touch macro",
            onClick = { showDeleteDialog = true }
        )
    }

    RootAppDialog {
        AZenithSheet(
            show = showExportSheet,
            onDismiss = {
                showExportSheet = false
                requestHideExportSheet = false
            },
            title = "Export Macro",
            subtitle = current.name,
            style = SheetRowStyle.Action,
            items = listOf(
                SheetItem(
                    label = "Save to folder",
                    summary = "Save ${ZXSidePanelConfigStore.suggestedTouchMacroFileName(current)} to device storage",
                    icon = Icons.Rounded.FolderSpecial
                ),
                SheetItem(
                    label = "Share macro",
                    summary = "Share touch macro config to other apps",
                    icon = Icons.Rounded.Share
                )
            ),
            onItemClick = { index ->
                if (index == 0) {
                    saveToFolderLauncher.launch(ZXSidePanelConfigStore.suggestedTouchMacroFileName(current))
                } else {
                    ZXSidePanelConfigStore.shareTouchMacro(context, current)
                        .onFailure { err ->
                            Toast.makeText(context, err.message ?: "Share failed", Toast.LENGTH_SHORT).show()
                        }
                }
            },
            externalHideRequest = requestHideExportSheet,
            onExternalHideConsumed = { requestHideExportSheet = false }
        )
    }

    GameSpaceDialog(
        visible = showRenameDialog,
        overlayTag = "SidepanelTouchMacroRename",
        onDismiss = { showRenameDialog = false },
        spec = DialogSpec.Confirm
    ) {
        Text(
            text = "Rename Macro",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = scheme.onSurface
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = renameDraft,
            onValueChange = { renameDraft = it.replace("\n", "").take(24) },
            singleLine = true,
            label = { Text("Macro Name") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(
                onClick = { showRenameDialog = false },
                modifier = Modifier.weight(1f)
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    val updated = ZXSidePanelConfigStore.renameTouchMacro(context, current.id, renameDraft)
                    macro = updated.firstOrNull { it.id == macroId }
                    showRenameDialog = false
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Save")
            }
        }
    }

    GameSpaceDialog(
        visible = showDeleteDialog,
        overlayTag = "SidepanelTouchMacroDelete",
        onDismiss = { showDeleteDialog = false },
        spec = DialogSpec.Confirm
    ) {
        Text(
            text = "Delete Macro?",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = scheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Delete \"${current.name}\"? This action cannot be undone.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(
                onClick = { showDeleteDialog = false },
                modifier = Modifier.weight(1f)
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    showDeleteDialog = false
                    ZXSidePanelConfigStore.deleteTouchMacro(context, current.id)
                    onBackClick()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.error,
                    contentColor = scheme.onError
                ),
                modifier = Modifier.weight(1f)
            ) {
                Text("Delete")
            }
        }
    }
}
