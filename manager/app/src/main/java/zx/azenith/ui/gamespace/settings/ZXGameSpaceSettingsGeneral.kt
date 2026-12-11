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

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package zx.azenith.ui.gamespace.settings

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import zx.azenith.ui.mainscreens.isLauncherIconEnabled
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddHome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zx.azenith.R
import zx.azenith.ui.component.DialogSpec
import zx.azenith.ui.component.gamepadFocusOutline
import zx.azenith.ui.gamespace.AdaptiveSettingsGrid
import zx.azenith.ui.gamespace.GameSpaceDialog
import zx.azenith.ui.gamespace.GameSpaceInputSource
import zx.azenith.ui.gamespace.LocalGameSpaceSnackbarHostState
import zx.azenith.ui.gamespace.SettingsActionCard
import zx.azenith.ui.gamespace.SettingsSwitchCard
import zx.azenith.ui.gamespace.isGameSpaceLauncherEnabled
import zx.azenith.ui.gamespace.setGameSpaceLauncherEnabled
import zx.azenith.ui.util.AudioUtil
import zx.azenith.ui.util.BackupManager
import zx.azenith.ui.util.ConfigUtils
import zx.azenith.ui.util.RebootManager
import zx.azenith.ui.util.dumpDiagnosticLogs
import zx.azenith.ui.viewmodel.SettingsViewModel
import zx.azenith.ui.viewmodel.TweakViewModel

@Composable
internal fun ZXGameSpaceSettingsGeneral(
    settingsViewModel: SettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    SettingsGeneralPane(
        settingsViewModel = settingsViewModel,
        modifier = modifier
    )
}

@Composable
internal fun SettingsGeneralPane(
    settingsViewModel: SettingsViewModel = viewModel(),
    tweakViewModel: TweakViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val uiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = LocalGameSpaceSnackbarHostState.current
    var statusFeedback by remember { mutableStateOf<String?>(null) }
    var isSavingLog by remember { mutableStateOf(false) }
    var saveLogBadge by remember { mutableStateOf<String?>(null) }
    var saveLogSummary by remember { mutableStateOf<String?>(null) }
    var pendingDisableTweakValue by remember { mutableStateOf<Boolean?>(null) }

    // Backup & Restore state (mirrors Main Manager TweakScreen)
    var showBackupOptionsDialog by remember { mutableStateOf(false) }
    var optBackupTweaks by remember { mutableStateOf(true) }
    var optBackupApplist by remember { mutableStateOf(true) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var pendingRestoreResult by remember { mutableStateOf<TweakViewModel.ValidationResult?>(null) }
    var optRestoreTweaks by remember { mutableStateOf(true) }
    var optRestoreApplist by remember { mutableStateOf(true) }
    var isBackupRestoreBusy by remember { mutableStateOf(false) }

    val currentSocType by produceState("") {
        value = withContext(Dispatchers.IO) {
            ConfigUtils.load().socType?.toString().orEmpty()
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        uri?.let {
            isBackupRestoreBusy = true
            coroutineScope.launch {
                val success = try {
                    tweakViewModel.createConfigFileBackup(context, it, optBackupTweaks, optBackupApplist)
                } finally {
                    isBackupRestoreBusy = false
                }
                val msg = context.getString(
                    if (success) R.string.dialog_backup_success else R.string.dialog_backup_fail
                )
                statusFeedback = msg
                snackbarHostState?.showSnackbar(msg)
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            isBackupRestoreBusy = true
            coroutineScope.launch {
                val result = try {
                    tweakViewModel.validateAndRestoreFile(context, it)
                } finally {
                    isBackupRestoreBusy = false
                }
                if (result.isValid && result.data != null) {
                    pendingRestoreResult = result
                    optRestoreTweaks = result.hasTweaks
                    optRestoreApplist = result.hasApplist
                    showRestoreDialog = true
                } else {
                    val err = result.message.ifBlank { context.getString(R.string.err_invalid_backup) }
                    statusFeedback = err
                    snackbarHostState?.showSnackbar(err)
                }
            }
        }
    }

    val scrollState = rememberScrollState()
    zx.azenith.ui.component.RegisterGamepadActions(columnScrollState = scrollState)
    var isLauncherVisible by remember { mutableStateOf(isLauncherIconEnabled(context)) }
    var isGameSpaceLauncherVisible by remember { mutableStateOf(isGameSpaceLauncherEnabled(context)) }
    val scheme = MaterialTheme.colorScheme

    LaunchedEffect(uiState.isLoaded) {
        if (uiState.isLoaded) {
            RebootManager.captureBaselineOnce("disable_tweak", uiState.disableTweak)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = stringResource(R.string.gamespace_settings_general),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
                Text(
                    text = stringResource(R.string.gamespace_settings_general_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }

            statusFeedback?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = scheme.primaryContainer
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        val cards = listOf<@Composable () -> Unit>(
            {
                SettingsSwitchCard(
                    icon = Icons.Rounded.NotificationsActive,
                    title = stringResource(R.string.show_notifications),
                    summary = stringResource(R.string.gamespace_settings_notifications_desc),
                    checked = uiState.profileNotifications,
                    onCheckedChange = { settingsViewModel.setProfileNotifications(it) }
                )
            },
            {
                SettingsSwitchCard(
                    icon = Icons.Rounded.Memory,
                    title = stringResource(R.string.disable_auto_mode),
                    summary = stringResource(R.string.gamespace_settings_auto_mode_desc),
                    checked = uiState.autoMode,
                    onCheckedChange = { settingsViewModel.setAutoMode(it) }
                )
            },
            {
                SettingsSwitchCard(
                    icon = Icons.Rounded.Vibration,
                    title = stringResource(R.string.tap_haptic_feedback),
                    summary = stringResource(R.string.gamespace_settings_haptic_desc),
                    checked = uiState.tapHaptic,
                    onCheckedChange = { settingsViewModel.onTapHapticToggle(it) }
                )
            },
            {
                SettingsSwitchCard(
                    icon = Icons.Rounded.Security,
                    title = stringResource(R.string.disable_tweak),
                    summary = stringResource(R.string.disable_tweak_desc),
                    checked = uiState.disableTweak,
                    onCheckedChange = { isChecked ->
                        if (RebootManager.wouldRequireReboot("disable_tweak", isChecked)) {
                            pendingDisableTweakValue = isChecked
                        } else {
                            settingsViewModel.setDisableTweak(isChecked)
                        }
                    }
                )
            },
            {
                SettingsSwitchCard(
                    icon = Icons.Rounded.Info,
                    title = stringResource(R.string.show_toast),
                    summary = stringResource(R.string.gamespace_settings_toast_desc),
                    checked = uiState.stateToast,
                    onCheckedChange = { settingsViewModel.setShowToast(it) }
                )
            },
            {
                SettingsSwitchCard(
                    icon = Icons.Rounded.HourglassEmpty,
                    title = stringResource(R.string.profile_timeout),
                    summary = stringResource(R.string.profile_timeout_desc),
                    checked = uiState.profileTimeout,
                    onCheckedChange = { settingsViewModel.setProfileTimeout(it) }
                )
            },
            {
                SettingsSwitchCard(
                    icon = Icons.Rounded.BugReport,
                    title = stringResource(R.string.allow_verbose_log),
                    summary = stringResource(R.string.gamespace_settings_verbose_log_desc),
                    checked = uiState.debugMode,
                    onCheckedChange = { settingsViewModel.setDebugMode(it) }
                )
            },
            {
                SettingsSwitchCard(
                    icon = Icons.Rounded.AddHome,
                    title = stringResource(R.string.show_icon),
                    summary = stringResource(R.string.gamespace_settings_show_icon_desc),
                    checked = isLauncherVisible,
                    onCheckedChange = { isChecked ->
                        isLauncherVisible = isChecked
                        val pkg = context.packageManager
                        val componentName = ComponentName(context.packageName, "${context.packageName}.Launcher")
                        val newState = if (isChecked) {
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        } else {
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        }
                        pkg.setComponentEnabledSetting(componentName, newState, PackageManager.DONT_KILL_APP)
                    }
                )
            },
            {
                SettingsSwitchCard(
                    icon = Icons.Rounded.SportsEsports,
                    title = stringResource(R.string.gamespace_enable),
                    summary = stringResource(R.string.gamespace_enable_desc),
                    checked = isGameSpaceLauncherVisible,
                    onCheckedChange = { isChecked ->
                        isGameSpaceLauncherVisible = isChecked
                        setGameSpaceLauncherEnabled(context, isChecked)
                    }
                )
            }
        )

        AdaptiveSettingsGrid(
            items = cards,
            minColumnWidth = 340.dp,
            spacing = 10.dp
        )

        Text(
            text = stringResource(R.string.section_diagnostics).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            ),
            color = scheme.primary,
            modifier = Modifier.padding(top = 4.dp)
        )

        val diagnosticCards = listOf<@Composable () -> Unit>(
            {
                SettingsActionCard(
                    icon = Icons.Rounded.RestartAlt,
                    title = stringResource(R.string.restart_service),
                    summary = stringResource(R.string.restart_service_desc),
                    onClick = {
                        Shell.cmd("/data/adb/modules/AZenith/system/bin/sys.azenith-service --rerun").submit { res ->
                            statusFeedback = if (res.isSuccess) {
                                context.getString(R.string.toast_restarting_service)
                            } else {
                                context.getString(R.string.gamespace_restart_failed)
                            }
                        }
                    }
                )
            },
            {
                SettingsActionCard(
                    icon = Icons.Rounded.Save,
                    title = stringResource(R.string.save_log),
                    summary = saveLogSummary ?: stringResource(R.string.save_log_desc),
                    trailingBadge = when {
                        isSavingLog -> stringResource(R.string.gamespace_saving)
                        else -> saveLogBadge
                    },
                    enabled = !isSavingLog,
                    onClick = {
                        if (isSavingLog) return@SettingsActionCard
                        isSavingLog = true
                        saveLogBadge = context.getString(R.string.gamespace_saving)
                        coroutineScope.launch {
                            val file = dumpDiagnosticLogs(context, saveToDownloads = true)
                            isSavingLog = false
                            if (file != null) {
                                val msg = context.getString(R.string.toast_log_saved)
                                statusFeedback = msg
                                saveLogBadge = context.getString(R.string.gamespace_saved)
                                saveLogSummary = "$msg (${file.name})"
                            } else {
                                val err = context.getString(R.string.toast_log_save_fail)
                                statusFeedback = err
                                saveLogBadge = context.getString(R.string.gamespace_failed)
                                saveLogSummary = err
                            }
                        }
                    }
                )
            }
        )

        AdaptiveSettingsGrid(
            items = diagnosticCards,
            minColumnWidth = 340.dp,
            spacing = 10.dp
        )

        Text(
            text = stringResource(R.string.str_backup_restore).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            ),
            color = scheme.primary,
            modifier = Modifier.padding(top = 4.dp)
        )

        val backupCards = listOf<@Composable () -> Unit>(
            {
                SettingsActionCard(
                    icon = Icons.Rounded.Backup,
                    title = stringResource(R.string.str_backup_configuration),
                    summary = stringResource(R.string.gamespace_backup_config_desc),
                    enabled = !isBackupRestoreBusy,
                    onClick = {
                        optBackupTweaks = true
                        optBackupApplist = true
                        showBackupOptionsDialog = true
                    }
                )
            },
            {
                SettingsActionCard(
                    icon = Icons.Rounded.Restore,
                    title = stringResource(R.string.str_restore_configuration),
                    summary = stringResource(R.string.str_load_a_previously_saved_backup),
                    enabled = !isBackupRestoreBusy,
                    onClick = {
                        openBackupLauncher.launch(arrayOf("*/*"))
                    }
                )
            }
        )

        AdaptiveSettingsGrid(
            items = backupCards,
            minColumnWidth = 340.dp,
            spacing = 10.dp
        )
    }

    var lastDisableTweakValue by remember { mutableStateOf(false) }
    pendingDisableTweakValue?.let { lastDisableTweakValue = it }
    val confirmRequester = remember { FocusRequester() }
    val confirmAction = {
        AudioUtil.playOk(context)
        settingsViewModel.setDisableTweak(lastDisableTweakValue)
        pendingDisableTweakValue = null
    }
    val dismissDisableTweak = {
        AudioUtil.playCancel(context)
        pendingDisableTweakValue = null
    }

    GameSpaceDialog(
        visible = pendingDisableTweakValue != null,
        overlayTag = "DisableTweakRebootDialog",
        onDismiss = { pendingDisableTweakValue = null },
        spec = DialogSpec(
            minWidth = 360.dp,
            maxWidth = 480.dp,
            cornerRadius = 24.dp,
            contentPadding = 20.dp
        )
    ) {
        LaunchedEffect(pendingDisableTweakValue) {
            if (pendingDisableTweakValue != null && GameSpaceInputSource.isGamepadLast) {
                for (attempt in 1..12) {
                    withFrameNanos { }
                    if (runCatching { confirmRequester.requestFocus() }.getOrDefault(false)) break
                }
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = stringResource(R.string.dialog_reboot_required_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
            }
            Text(
                text = stringResource(R.string.reboot_required_content),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = dismissDisableTweak,
                    colors = ButtonDefaults.textButtonColors(),
                    modifier = Modifier.gamepadFocusOutline(
                        shape = CircleShape,
                        onActivate = dismissDisableTweak
                    )
                ) {
                    Text(stringResource(R.string.no), color = scheme.outline)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = confirmAction,
                    modifier = Modifier
                        .focusRequester(confirmRequester)
                        .gamepadFocusOutline(
                            shape = CircleShape,
                            onActivate = confirmAction
                        )
                ) {
                    Text(stringResource(R.string.yes))
                }
            }
        }
    }

    // Backup Options Dialog
    GameSpaceDialog(
        visible = showBackupOptionsDialog,
        overlayTag = "BackupOptionsDialog",
        onDismiss = { showBackupOptionsDialog = false },
        spec = DialogSpec(
            minWidth = 360.dp,
            maxWidth = 480.dp,
            cornerRadius = 24.dp,
            contentPadding = 20.dp
        )
    ) {
        val confirmBackup = {
            AudioUtil.playOk(context)
            showBackupOptionsDialog = false
            val sdf = java.text.SimpleDateFormat("ddMMyyyy_HHmmss", java.util.Locale.getDefault())
            val timestamp = sdf.format(java.util.Date())
            createBackupLauncher.launch("AZenithConfig_Backup_$timestamp.zx")
        }
        val dismissBackup = {
            AudioUtil.playCancel(context)
            showBackupOptionsDialog = false
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.dialog_backup_options_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface
            )
            Text(
                text = stringResource(R.string.str_select_the_configurations_you),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .gamepadFocusOutline(
                        shape = RoundedCornerShape(12.dp),
                        onActivate = { optBackupTweaks = !optBackupTweaks }
                    )
                    .clickable { optBackupTweaks = !optBackupTweaks }
            ) {
                Checkbox(checked = optBackupTweaks, onCheckedChange = { optBackupTweaks = it })
                Text(stringResource(R.string.str_tweak_configuration_settings), color = scheme.onSurface)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .gamepadFocusOutline(
                        shape = RoundedCornerShape(12.dp),
                        onActivate = { optBackupApplist = !optBackupApplist }
                    )
                    .clickable { optBackupApplist = !optBackupApplist }
            ) {
                Checkbox(checked = optBackupApplist, onCheckedChange = { optBackupApplist = it })
                Text(stringResource(R.string.str_per_app_applist_settings), color = scheme.onSurface)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = dismissBackup,
                    colors = ButtonDefaults.textButtonColors(),
                    modifier = Modifier.gamepadFocusOutline(
                        shape = CircleShape,
                        onActivate = dismissBackup
                    )
                ) {
                    Text(stringResource(R.string.dialog_cancel), color = scheme.outline)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = confirmBackup,
                    enabled = optBackupTweaks || optBackupApplist,
                    modifier = Modifier.gamepadFocusOutline(
                        shape = CircleShape,
                        onActivate = { if (optBackupTweaks || optBackupApplist) confirmBackup() }
                    )
                ) {
                    Text(stringResource(R.string.dialog_backup_options_confirm))
                }
            }
        }
    }

    // Restore Options Dialog
    GameSpaceDialog(
        visible = showRestoreDialog,
        overlayTag = "RestoreOptionsDialog",
        onDismiss = { showRestoreDialog = false },
        spec = DialogSpec(
            minWidth = 360.dp,
            maxWidth = 500.dp,
            cornerRadius = 24.dp,
            contentPadding = 20.dp
        )
    ) {
        val result = pendingRestoreResult
        val isSocMismatch = result != null && result.socType != currentSocType
        val canConfirmRestore = result != null && ((optRestoreTweaks && !isSocMismatch) || optRestoreApplist)
        val confirmRestore = {
            if (result != null && result.data != null && canConfirmRestore) {
                AudioUtil.playOk(context)
                showRestoreDialog = false
                isBackupRestoreBusy = true
                coroutineScope.launch {
                    try {
                        tweakViewModel.applyRestoreData(
                            context,
                            result.data,
                            optRestoreTweaks && !isSocMismatch,
                            optRestoreApplist
                        )
                        tweakViewModel.loadAllConfiguration(context)
                    } finally {
                        isBackupRestoreBusy = false
                    }
                    val msg = context.getString(R.string.gamespace_restore_success)
                    statusFeedback = msg
                    snackbarHostState?.showSnackbar(msg)
                }
            }
        }
        val dismissRestore = {
            AudioUtil.playCancel(context)
            showRestoreDialog = false
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.str_restore_configuration),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface
            )
            if (result != null) {
                val socName = BackupManager.getSocName(context, result.socType)
                Text(
                    text = stringResource(R.string.str_backup_content_detected_select),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
                if (isSocMismatch && result.hasTweaks) {
                    Text(
                        text = stringResource(R.string.str_warning_backup_is_for_socname, socName),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error
                    )
                }
                if (result.hasTweaks) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .gamepadFocusOutline(
                                shape = RoundedCornerShape(12.dp),
                                onActivate = { if (!isSocMismatch) optRestoreTweaks = !optRestoreTweaks }
                            )
                            .clickable { if (!isSocMismatch) optRestoreTweaks = !optRestoreTweaks }
                    ) {
                        Checkbox(
                            checked = optRestoreTweaks && !isSocMismatch,
                            onCheckedChange = { if (!isSocMismatch) optRestoreTweaks = it },
                            enabled = !isSocMismatch
                        )
                        Text(
                            text = stringResource(R.string.str_tweak_configuration_settings),
                            color = if (isSocMismatch) scheme.outline else scheme.onSurface
                        )
                    }
                }
                if (result.hasApplist) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .gamepadFocusOutline(
                                shape = RoundedCornerShape(12.dp),
                                onActivate = { optRestoreApplist = !optRestoreApplist }
                            )
                            .clickable { optRestoreApplist = !optRestoreApplist }
                    ) {
                        Checkbox(checked = optRestoreApplist, onCheckedChange = { optRestoreApplist = it })
                        Text(stringResource(R.string.str_per_app_applist_settings), color = scheme.onSurface)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = dismissRestore,
                    colors = ButtonDefaults.textButtonColors(),
                    modifier = Modifier.gamepadFocusOutline(
                        shape = CircleShape,
                        onActivate = dismissRestore
                    )
                ) {
                    Text(stringResource(R.string.dialog_cancel), color = scheme.outline)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = confirmRestore,
                    enabled = canConfirmRestore,
                    modifier = Modifier.gamepadFocusOutline(
                        shape = CircleShape,
                        onActivate = { if (canConfirmRestore) confirmRestore() }
                    )
                ) {
                    Text(stringResource(R.string.dialog_restore_confirm))
                }
            }
        }
    }

    // Backup / Restore Loading Dialog
    GameSpaceDialog(
        visible = isBackupRestoreBusy,
        overlayTag = "BackupRestoreLoadingDialog",
        onDismiss = {},
        playDismissSfx = false,
        spec = DialogSpec(
            minWidth = 240.dp,
            maxWidth = 320.dp,
            cornerRadius = 24.dp,
            contentPadding = 20.dp,
            dismissible = false
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularWavyProgressIndicator(
                modifier = Modifier.size(32.dp),
                color = scheme.primary
            )
            Text(
                text = stringResource(R.string.str_backup_restore),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface
            )
        }
    }
}
