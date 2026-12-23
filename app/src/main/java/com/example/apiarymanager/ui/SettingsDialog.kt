package com.example.apiarymanager.ui

import com.example.apiarymanager.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Разрешение запрашивается только по нажатию на переключатель напоминаний. */
@Composable
internal fun SettingsDialog(model: JournalViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val theme by model.theme.collectAsStateWithLifecycle()
    val options by model.reminderSettings.collectAsStateWithLifecycle()
    val error by model.reminderError.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(model.reminders.allowed()) }
    var feedback by remember { mutableStateOf<Int?>(null) }
    LifecycleResumeEffect(model) {
        allowed = model.reminders.allowed()
        onPauseOrDispose { }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = model.reminders.allowed()
        model.configure(options.copy(enabled = granted && allowed))
        feedback = if (granted && allowed) null else R.string.notifications_disabled
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Heading(stringResource(R.string.reminders)) }
                    Switch(checked = options.enabled, onCheckedChange = { enable ->
                        feedback = null
                        if (enable && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                                context, Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED) {
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            model.configure(options.copy(enabled = enable))
                        }
                    })
                }
                Text(stringResource(R.string.reminder_hint))
                if (!allowed && (options.enabled || feedback != null)) {
                    if (options.enabled) Text(stringResource(R.string.notifications_disabled))
                    TextButton(onClick = {
                        val intent = if (Build.VERSION.SDK_INT >= 26) {
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        } else {
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                "package:${context.packageName}".toUri())
                        }
                        try {
                            context.startActivity(intent)
                        } catch (_: android.content.ActivityNotFoundException) {
                            feedback = R.string.settings_unavailable
                        }
                    }) { Text(stringResource(R.string.android_settings)) }
                }
                if (options.enabled && allowed) {
                    Text(stringResource(R.string.seasonal_hint))
                    SeasonalOption(stringResource(R.string.swarm_setting), options.swarm) {
                        model.configure(options.copy(swarm = it))
                    }
                    Text(stringResource(R.string.swarm_hint))
                    SeasonalOption(stringResource(R.string.winter_setting), options.winter) {
                        model.configure(options.copy(winter = it))
                    }
                    Button(onClick = {
                        feedback = if (model.reminders.test()) R.string.check_notifications
                        else R.string.check_permission
                    }) { Text(stringResource(R.string.test_notification)) }
                }
                feedback?.let { Text(stringResource(it)) }
                if (error) {
                    Text(stringResource(R.string.reminder_error), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = model::refreshReminders) { Text(stringResource(R.string.retry)) }
                }
                HorizontalDivider()
                FileTransferPanel(model)
                HorizontalDivider()
                Heading(stringResource(R.string.theme))
                ThemeMode.entries.forEach { mode ->
                    TextButton(onClick = { model.chooseTheme(mode) }, modifier = Modifier.fillMaxWidth()) {
                        RadioButton(selected = theme == mode, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(mode.titleRes))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.done)) } },
    )
}

internal fun reminderTime(minutes: Int) = java.time.LocalTime.ofSecondOfDay(minutes * 60L)

@Composable
internal fun ReminderTimeButton(label: String, minutes: Int, onChange: (Int) -> Unit) {
    val context = LocalContext.current
    val time = reminderTime(minutes)
    OutlinedButton(onClick = {
        TimePickerDialog(context, { _, hour, minute ->
            onChange(hour * 60 + minute)
        }, time.hour, time.minute, true).show()
    }) { Text(stringResource(R.string.label_value, label, time)) }
}

@Composable
private fun SeasonalOption(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = change)
    }
}

@Composable
private fun FileTransferPanel(model: JournalViewModel) {
    val fileName = stringResource(R.string.export_filename, java.time.LocalDate.now())
    var unavailable by remember { mutableStateOf(false) }
    fun openPicker(launch: () -> Unit) {
        unavailable = false
        try {
            launch()
        } catch (_: android.content.ActivityNotFoundException) {
            unavailable = true
        }
    }
    val state by model.transferState.collectAsStateWithLifecycle()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let(model::export)
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::inspectFile)
    }
    Heading(stringResource(R.string.sync))
    Text(stringResource(R.string.sync_privacy),
        style = MaterialTheme.typography.bodySmall)
    val enabled = !state.busy && state.preview == null
    OutlinedButton(onClick = { openPicker { export.launch(fileName) } },
        enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.export_records)) }
    OutlinedButton(onClick = { openPicker { importFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) } },
        enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_records)) }
    if (state.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    if (unavailable) Text(stringResource(R.string.picker_error))
    else if (state.message.isNotEmpty()) Text(state.message)
    val preview = state.preview ?: return
    var preferFile by remember(preview) { mutableStateOf(false) }
    val changes = if (preferFile) preview.incomingChanges else preview.changes
    AlertDialog(
        onDismissRequest = model::cancelImport,
        title = { Text(stringResource(R.string.confirm_import)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.merge_hint))
                if (preview.conflicts > 0) {
                    Text(stringResource(R.string.conflicts, preview.conflicts))
                    listOf(false, true).forEach { fromFile ->
                        TextButton(onClick = { preferFile = fromFile }, modifier = Modifier.fillMaxWidth()) {
                            RadioButton(selected = preferFile == fromFile, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (fromFile) stringResource(R.string.prefer_file) else stringResource(R.string.keep_local))
                        }
                    }
                }
                Text(stringResource(R.string.changes_summary, changes.added, changes.updated, changes.deleted))
                if (changes.deleted > 0) Text(stringResource(R.string.deletion_warning),
                    color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = { model.confirmImport(preferFile) }) { Text(stringResource(R.string.apply_import)) } },
        dismissButton = { TextButton(onClick = model::cancelImport) { Text(stringResource(R.string.cancel)) } },
    )
}
