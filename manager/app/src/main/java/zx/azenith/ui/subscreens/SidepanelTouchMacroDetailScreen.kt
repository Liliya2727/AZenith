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

@file:OptIn(ExperimentalMaterial3Api::class)

package zx.azenith.ui.subscreens

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import zx.azenith.R
import zx.azenith.ui.component.AZenithDialog
import zx.azenith.ui.component.AZenithSheet
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.ExpressiveList
import zx.azenith.ui.component.ExpressiveListItem
import zx.azenith.ui.component.LeadingIcon
import zx.azenith.ui.component.RegisterGamepadActions
import zx.azenith.ui.component.RootAppDialog
import zx.azenith.ui.component.ScaffoldContainerColor
import zx.azenith.ui.component.ScaffoldContentColor
import zx.azenith.ui.component.SheetItem
import zx.azenith.ui.component.SheetRowStyle
import zx.azenith.ui.component.ZenithSlider
import zx.azenith.ui.component.gamepadScreenEntry
import zx.azenith.ui.component.hazePageSource
import zx.azenith.ui.sidepanel.TouchMacroDetailHeroIllustration
import zx.azenith.ui.sidepanel.ZXSidePanelConfigStore
import zx.azenith.ui.navigation.safePopBackStack

@Composable
fun SidepanelTouchMacroDetailScreen(
    navController: NavController,
    macroId: String
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val rightListState = rememberLazyListState()
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var macro by remember(macroId) {
        mutableStateOf(ZXSidePanelConfigStore.loadTouchMacros(context).firstOrNull { it.id == macroId })
    }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember { mutableStateOf("") }
    var showExportSheet by remember { mutableStateOf(false) }
    var requestHideExportSheet by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var applistApps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    LaunchedEffect(Unit) {
        applistApps = withContext(Dispatchers.IO) {
            ZXSidePanelConfigStore.loadEnabledApplistPackages(context)
                .map { pkg -> pkg to ZXSidePanelConfigStore.resolveAppLabel(context, pkg) }
                .sortedBy { it.second.lowercase(Locale.US) }
        }
    }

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
            navController.safePopBackStack()
        }
    }

    val current = macro ?: return

    val saveToFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            ZXSidePanelConfigStore.exportTouchMacroToUri(context, current, uri)
                .onSuccess {
                    Toast.makeText(
                        context,
                        context.getString(R.string.touchmacro_saved_toast, current.name),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: context.getString(R.string.touchmacro_save_failed_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                }
        }
    }

    RegisterGamepadActions(
        enabled = !showRenameDialog && !showExportSheet && !showDeleteDialog,
        onBack = { navController.safePopBackStack(); true },
        scrollState = if (isLandscape) rightListState else listState
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AboutTopAppBar(
                title = current.name,
                onBack = { navController.safePopBackStack() },
                scrollBehavior = scrollBehavior
            )
        },
        contentColor = ScaffoldContentColor(),
        containerColor = ScaffoldContainerColor(MaterialTheme.colorScheme.surface)
    ) { innerPadding ->
        val bottomPad = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val detailItems: LazyListScope.() -> Unit = {
            item {
                val sec = current.durationMs / 1000.0
                val mode = stringResource(if (current.loopMode) R.string.touchmacro_mode_loop else R.string.touchmacro_mode_once)
                ExpressiveList(
                    title = stringResource(R.string.touchmacro_config_section),
                    content = listOf(
                        {
                            ExpressiveListItem(
                                onClick = {
                                    renameDraft = current.name
                                    showRenameDialog = true
                                },
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.Edit,
                                        contentDescription = stringResource(R.string.cd_rename),
                                        contentColor = MaterialTheme.colorScheme.primary
                                    )
                                },
                                headlineContent = { Text(stringResource(R.string.touchmacro_rename_title)) },
                                supportingContent = {
                                    Text(
                                        String.format(
                                            Locale.US,
                                            "%s • %.1fs • %.2gx • %s",
                                            current.name,
                                            sec,
                                            current.speed,
                                            mode
                                        )
                                    )
                                },
                                trailingContent = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null
                                    )
                                }
                            )
                        },
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.touchmacro_overlay_size),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Text(
                                            text = "${current.sizeDp}dp",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                    }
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
                    )
                )
            }

            item {
                val appRows: List<@Composable () -> Unit> = if (applistApps.isEmpty()) {
                    listOf {
                        Text(
                            text = stringResource(R.string.touchmacro_enabled_apps_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    }
                } else {
                    applistApps.map { (pkg, label) ->
                        {
                            val checked = pkg in current.enabledPackages
                            val toggleApp = { next: Boolean ->
                                val nextSet = if (next) current.enabledPackages + pkg else current.enabledPackages - pkg
                                val updated = ZXSidePanelConfigStore.updateTouchMacroEnabledPackages(
                                    context,
                                    current.id,
                                    nextSet
                                )
                                macro = updated.firstOrNull { it.id == macroId }
                            }
                            ExpressiveListItem(
                                onClick = { toggleApp(!checked) },
                                leadingContent = {
                                    SidepanelPackageIcon(
                                        packageName = pkg,
                                        fallbackIcon = Icons.Rounded.TouchApp,
                                        contentDescription = label
                                    )
                                },
                                headlineContent = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        text = stringResource(
                                            if (checked) R.string.touchmacro_app_enabled_desc
                                            else R.string.touchmacro_app_hidden_desc
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                trailingContent = {
                                    Switch(
                                        checked = checked,
                                        onCheckedChange = toggleApp,
                                        thumbContent = {
                                            Icon(
                                                imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                                                contentDescription = null,
                                                modifier = Modifier.size(SwitchDefaults.IconSize)
                                            )
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
                ExpressiveList(
                    title = stringResource(R.string.touchmacro_enabled_apps_section),
                    content = appRows
                )
            }

            item {
                ExpressiveList(
                    title = stringResource(R.string.touchmacro_export_section),
                    content = listOf(
                        {
                            ExpressiveListItem(
                                onClick = { showExportSheet = true },
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.Share,
                                        contentDescription = stringResource(R.string.cd_export_macro),
                                        contentColor = MaterialTheme.colorScheme.primary
                                    )
                                },
                                headlineContent = { Text(stringResource(R.string.touchmacro_export_title)) },
                                supportingContent = { Text(stringResource(R.string.touchmacro_export_desc)) },
                                trailingContent = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null
                                    )
                                }
                            )
                        },
                        {
                            ExpressiveListItem(
                                onClick = { showDeleteDialog = true },
                                leadingContent = {
                                    LeadingIcon(
                                        icon = Icons.Rounded.Delete,
                                        contentDescription = stringResource(R.string.touchmacro_delete_title),
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                },
                                headlineContent = {
                                    Text(
                                        text = stringResource(R.string.touchmacro_delete_title),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                supportingContent = { Text(stringResource(R.string.touchmacro_delete_desc)) }
                            )
                        }
                    )
                )
            }
        }

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                        .hazePageSource(),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = bottomPad
                    ),
                    verticalArrangement = Arrangement.Center
                ) {
                    item { TouchMacroDetailHeroIllustration(item = current) }
                }

                LazyColumn(
                    state = rightListState,
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                        .hazePageSource()
                        .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_touch_macro_detail"),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = bottomPad
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    detailItems()
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .hazePageSource()
                    .gamepadScreenEntry(scopeKey = "subscreen:sidepanel_touch_macro_detail"),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottomPad
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item { TouchMacroDetailHeroIllustration(item = current) }
                detailItems()
            }
        }
    }

    RootAppDialog {
        AZenithSheet(
            show = showExportSheet,
            onDismiss = {
                showExportSheet = false
                requestHideExportSheet = false
            },
            title = stringResource(R.string.touchmacro_export_title),
            subtitle = current.name,
            style = SheetRowStyle.Action,
            items = listOf(
                SheetItem(
                    label = stringResource(R.string.touchmacro_save_to_folder),
                    summary = stringResource(
                        R.string.touchmacro_save_to_folder_desc,
                        ZXSidePanelConfigStore.suggestedTouchMacroFileName(current)
                    ),
                    icon = Icons.Rounded.FolderSpecial
                ),
                SheetItem(
                    label = stringResource(R.string.touchmacro_share_title),
                    summary = stringResource(R.string.touchmacro_share_desc),
                    icon = Icons.Rounded.Share
                )
            ),
            onItemClick = { index ->
                if (index == 0) {
                    saveToFolderLauncher.launch(ZXSidePanelConfigStore.suggestedTouchMacroFileName(current))
                } else {
                    ZXSidePanelConfigStore.shareTouchMacro(context, current)
                        .onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: context.getString(R.string.touchmacro_share_failed_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                }
            },
            externalHideRequest = requestHideExportSheet,
            onExternalHideConsumed = { requestHideExportSheet = false }
        )
    }

    RootAppDialog {
        AZenithDialog(
            visible = showRenameDialog,
            onDismiss = { showRenameDialog = false },
            spec = DialogSpec.Confirm
        ) {
            Text(
                text = stringResource(R.string.touchmacro_rename_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = renameDraft,
                onValueChange = { renameDraft = it.replace("\n", "").take(24) },
                singleLine = true,
                label = { Text(stringResource(R.string.touchmacro_name_label)) },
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
                    Text(stringResource(R.string.common_cancel))
                }
                Button(
                    onClick = {
                        val updated = ZXSidePanelConfigStore.renameTouchMacro(context, current.id, renameDraft)
                        macro = updated.firstOrNull { it.id == macroId }
                        showRenameDialog = false
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.common_save))
                }
            }
        }
    }

    RootAppDialog {
        AZenithDialog(
            visible = showDeleteDialog,
            onDismiss = { showDeleteDialog = false },
            spec = DialogSpec.Confirm
        ) {
            Text(
                text = stringResource(R.string.touchmacro_delete_dialog_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.touchmacro_delete_dialog_message, current.name),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    Text(stringResource(R.string.common_cancel))
                }
                Button(
                    onClick = {
                        showDeleteDialog = false
                        ZXSidePanelConfigStore.deleteTouchMacro(context, current.id)
                        navController.safePopBackStack()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            }
        }
    }
}
