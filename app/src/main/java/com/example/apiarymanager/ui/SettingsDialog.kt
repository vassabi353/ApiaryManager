package com.example.apiarymanager.ui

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
    var feedback by remember { mutableStateOf("") }
    LifecycleResumeEffect(model) {
        allowed = model.reminders.allowed()
        onPauseOrDispose { }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = model.reminders.allowed()
        model.configure(options.copy(enabled = granted && allowed))
        feedback = if (granted && allowed) "" else "Уведомления отключены в Android."
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text("Настройки") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Heading("Напоминания") }
                    Switch(checked = options.enabled, onCheckedChange = { enable ->
                        feedback = ""
                        if (enable && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                                context, Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED) {
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            model.configure(options.copy(enabled = enable))
                        }
                    })
                }
                Text("Уведомления о работах в день события по местному времени. Android может задержать доставку.")
                if (!allowed && (options.enabled || feedback.isNotEmpty())) {
                    if (options.enabled) Text("Уведомления отключены в Android.")
                    TextButton(onClick = {
                        val intent = if (Build.VERSION.SDK_INT >= 26) {
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        } else {
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                "package:${context.packageName}".toUri())
                        }
                        context.startActivity(intent)
                    }) { Text("Настройки Android") }
                }
                if (options.enabled && allowed) {
                    Text("Время работы выбирается в событии. Сезонные уведомления запланированы на 09:00.")
                    SeasonalOption("Признаки роения · май — июль", options.swarm) {
                        model.configure(options.copy(swarm = it))
                    }
                    Text("По последнему осмотру за 14 дней с отметкой о роении.")
                    SeasonalOption("Подготовка к зиме · 1 сентября", options.winter) {
                        model.configure(options.copy(winter = it))
                    }
                    Button(onClick = {
                        feedback = if (model.reminders.test()) "Проверьте панель уведомлений."
                        else "Проверьте разрешение на уведомления."
                    }) { Text("Проверить уведомление") }
                }
                if (feedback.isNotBlank()) Text(feedback)
                if (error) {
                    Text("Не удалось обновить напоминания.", color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = model::refreshReminders) { Text("Повторить") }
                }
                HorizontalDivider()
                FileTransferPanel(model)
                HorizontalDivider()
                Heading("Тема оформления")
                ThemeMode.entries.forEach { mode ->
                    TextButton(onClick = { model.chooseTheme(mode) }, modifier = Modifier.fillMaxWidth()) {
                        RadioButton(selected = theme == mode, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(mode.title)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Готово") } },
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
    }) { Text("$label · $time") }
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
    val state by model.transferState.collectAsStateWithLifecycle()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let(model::export)
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::inspectFile)
    }
    Heading("Синхронизация данных")
    Text("JSON содержит записи, адреса и заметки. Фото, аудио и видео остаются на устройстве. Храните файл в надёжном месте.",
        style = MaterialTheme.typography.bodySmall)
    val enabled = !state.busy && state.preview == null
    OutlinedButton(onClick = { export.launch("ApiaryManager-${java.time.LocalDate.now()}.json") },
        enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Экспорт данных") }
    OutlinedButton(onClick = { importFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
        enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Импорт данных") }
    if (state.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    if (state.message.isNotEmpty()) Text(state.message)
    val preview = state.preview ?: return
    var preferFile by remember(preview) { mutableStateOf(false) }
    val changes = if (preferFile) preview.incomingChanges else preview.changes
    AlertDialog(
        onDismissRequest = model::cancelImport,
        title = { Text("Импортировать данные?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Записи будут объединены с журналом на устройстве.")
                if (preview.conflicts > 0) {
                    Text("Конфликтов — ${preview.conflicts}. Выберите версию для всех спорных записей.")
                    listOf(false, true).forEach { fromFile ->
                        TextButton(onClick = { preferFile = fromFile }, modifier = Modifier.fillMaxWidth()) {
                            RadioButton(selected = preferFile == fromFile, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (fromFile) "Взять из файла" else "Оставить местные")
                        }
                    }
                }
                Text(changes.summary())
                if (changes.deleted > 0) Text("Удаление записей нельзя отменить.",
                    color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = { model.confirmImport(preferFile) }) { Text("Импортировать") } },
        dismissButton = { TextButton(onClick = model::cancelImport) { Text("Отмена") } },
    )
}
