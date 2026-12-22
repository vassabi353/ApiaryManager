package com.example.apiarymanager.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.apiarymanager.R
import com.example.apiarymanager.data.*
import com.example.apiarymanager.data.Record
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.launch

private enum class Section(val label: String, val icon: Int) {
    Apiaries("Пасеки", R.drawable.ic_apiaries),
    Inspection("Осмотр", R.drawable.ic_inspection),
    Calendar("Календарь", R.drawable.ic_calendar),
    Statistics("Статистика", R.drawable.ic_statistics),
}

internal enum class Kind(val title: String) {
    Family("Пчелиная семья"), Apiary("Пасека"), Hive("Улей"), Inspection("Осмотр"), Event("Событие"), Harvest("Откачка мёда")
}

private fun Record.kind() = when (this) {
    is BeeFamily -> Kind.Family
    is Apiary -> Kind.Apiary
    is Hive -> Kind.Hive
    is Inspection -> Kind.Inspection
    is Event -> Kind.Event
    is Harvest -> Kind.Harvest
}

private fun Journal.find(kind: Kind?, id: Long): Record? = when (kind) {
    Kind.Family -> families.find { it.id == id }
    Kind.Apiary -> apiaryById[id]
    Kind.Hive -> hiveById[id]
    Kind.Inspection -> inspections.find { it.id == id }
    Kind.Event -> events.find { it.id == id }
    Kind.Harvest -> harvests.find { it.id == id }
    null -> null
}

/** Навигация хранит только ключи записей. Сами данные всегда берутся из текущего снимка Room. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ApiaryApp(model: JournalViewModel) {
    val loaded by model.journal.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    val status by model.writeState.collectAsStateWithLifecycle()
    val weather by model.weather.collectAsStateWithLifecycle()
    val options by model.reminderSettings.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(model.reminders.allowed()) }
    LifecycleResumeEffect(model) {
        allowed = model.reminders.allowed()
        model.refreshReminders()
        onPauseOrDispose { }
    }
    var section by rememberSaveable { mutableStateOf(Section.Apiaries) }
    var apiaryId by rememberSaveable { mutableLongStateOf(0) }
    var hiveId by rememberSaveable { mutableLongStateOf(0) }
    var editor by rememberSaveable { mutableStateOf<Kind?>(null) }
    var recordId by rememberSaveable { mutableLongStateOf(0) }
    var initialDay by rememberSaveable { mutableLongStateOf(0) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var tabFolder by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var editFolder by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    val screenState = rememberSaveableStateHolder()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val busy = status != WriteState.Idle
    val data = loaded
    if (failed || data == null) {
        Surface(Modifier.fillMaxSize()) {
            Box(contentAlignment = Alignment.Center) {
                if (failed) Button(onClick = model::load) { Text("Ошибка чтения. Повторить") }
                else CircularProgressIndicator()
            }
        }
        return
    }
    val apiary = data.apiaryById[apiaryId]
    val hive = data.hiveById[hiveId]
    val selected = data.find(editor, recordId)
    val activeEditor = editor.takeUnless { deleting }
    val nested = activeEditor != null || apiary != null
    val title = when {
        activeEditor != null -> activeEditor.title
        hive != null -> hive.name
        apiary != null -> "Ульи пасеки"
        section == Section.Inspection -> "Новый осмотр"
        else -> section.label
    }

    fun back() {
        if (busy) return
        when {
            editor != null -> {
                if (editor == Kind.Inspection) model.discardMedia(editFolder)
                editor = null
            }
            section == Section.Inspection -> {
                model.discardMedia(tabFolder)
                screenState.removeState("inspection")
                tabFolder = UUID.randomUUID().toString()
                section = Section.Apiaries
            }
            hiveId != 0L -> hiveId = 0
            apiaryId != 0L -> apiaryId = 0
            else -> section = Section.Apiaries
        }
    }

    fun open(kind: Kind, id: Long = 0, day: Long = LocalDate.now().toEpochDay(), remove: Boolean = false) {
        if (busy) return
        if (kind == Kind.Inspection) editFolder = UUID.randomUUID().toString()
        recordId = id
        initialDay = day
        deleting = remove
        editor = kind
    }
    fun edit(record: Record) = open(record.kind(), record.id)
    fun remove(record: Record) = open(record.kind(), record.id, remove = true)

    LaunchedEffect(status) {
        if (status == WriteState.Idle || status == WriteState.Saving) return@LaunchedEffect
        val message = when (status) {
            WriteState.Failed -> "Не удалось изменить запись. Проверьте данные."
            WriteState.Deleted -> {
                if (editor == Kind.Hive) hiveId = 0
                if (editor == Kind.Apiary) apiaryId = 0
                editor = null
                deleting = false
                "Запись удалена"
            }
            else -> {
                if (section == Section.Inspection) {
                    tabFolder = UUID.randomUUID().toString()
                    screenState.removeState("inspection")
                    section = Section.Apiaries
                }
                editor = null
                "Запись сохранена"
            }
        }
        model.acknowledge()
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }
    BackHandler(enabled = nested || section != Section.Apiaries || busy, onBack = ::back)

    if (settings) {
        SettingsDialog(model) { settings = false }
    }

    if (deleting && selected != null) {
        val details = when (selected) {
            is Apiary -> "Пасека «${selected.name}», все её ульи, семьи, осмотры, события и откачки будут удалены."
            is Hive -> "${selected.name} и его семья, осмотры, события и откачки будут удалены."
            is BeeFamily -> "Удалить сведения о семье? История осмотров сохранится."
            is Entry -> "Удалить запись за ${formatDate(selected.day)}?"
        }
        AlertDialog(
            onDismissRequest = { if (!busy) { deleting = false; editor = null } },
            title = { Text("Удаление записи") },
            text = { Text(details) },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { model.write(selected, delete = true) }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { deleting = false; editor = null }) { Text("Отмена") }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 2) },
                navigationIcon = {
                    if (nested) IconButton(onClick = ::back, enabled = !busy) {
                        Icon(painterResource(R.drawable.ic_back), "Назад")
                    }
                },
                actions = {
                    if (!nested) TextButton(onClick = { settings = true }) { Text("Настройки") }
                },
            )
        },
        bottomBar = {
            if (!nested) NavigationBar {
                Section.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = section == destination,
                        onClick = { section = destination },
                        enabled = !busy,
                        icon = { Icon(painterResource(destination.icon), null) },
                        label = {
                            Text(destination.label, maxLines = 1,
                                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 12.sp))
                        },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                when {
                    activeEditor != null -> RecordEditor(
                        activeEditor, data, selected, apiaryId, hiveId, initialDay, busy,
                        mediaFolder = editFolder,
                        cancelInspection = ::back, saveInspection = { record, draft -> model.write(record, draft = draft) },
                        notificationsEnabled = options.enabled && allowed,
                        openSettings = { settings = true },
                        onSave = { model.write(it) },
                    )
                    section == Section.Inspection -> screenState.SaveableStateProvider("inspection") {
                        RecordEditor(
                            Kind.Inspection, data, null, 0, 0, LocalDate.now().toEpochDay(), busy,
                            mediaFolder = tabFolder,
                            cancelInspection = ::back, saveInspection = { record, draft -> model.write(record, draft = draft) },
                            onSave = { model.write(it) }, onApiaries = { section = Section.Apiaries },
                        )
                    }
                    section == Section.Calendar -> screenState.SaveableStateProvider("calendar") {
                        CalendarScreen(data, { open(Kind.Event, day = it) }, ::edit, ::remove) {
                            if (!busy) {
                                val changed = it.copy(completed = !it.completed)
                                if (changed.hasExpiredReminder()) {
                                    edit(it)
                                    scope.launch { snackbar.showSnackbar("Снимите отметку выполнения и измените или отключите напоминание.") }
                                } else model.write(changed)
                            }
                        }
                    }
                    section == Section.Statistics -> screenState.SaveableStateProvider("statistics") {
                        StatisticsScreen(data)
                    }
                    hive != null -> screenState.SaveableStateProvider("hive/${hive.id}") {
                        HiveScreen(data, hive, { open(it) }, ::edit, ::remove)
                    }
                    apiary != null -> screenState.SaveableStateProvider("apiary/${apiary.id}") {
                        HivesScreen(
                            data, apiary, { hiveId = it }, { open(Kind.Hive) }, ::edit, ::remove,
                            weather?.takeIf { it.first == apiary.location }?.second,
                            { model.requestWeather(apiary.location) },
                        )
                    }
                    else -> screenState.SaveableStateProvider("apiaries") {
                        ApiariesScreen(data, { apiaryId = it }, { open(Kind.Apiary) })
                    }
                }
            }
        }
    }
}
