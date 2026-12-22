package com.example.apiarymanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.example.apiarymanager.data.*
import com.example.apiarymanager.data.Record
import java.time.LocalDate

/** Общая форма создания и редактирования. Идентификатор сохраняется при изменении записи. */
@Composable
internal fun RecordEditor(
    kind: Kind,
    data: Journal,
    original: Record?,
    apiaryId: Long,
    hiveId: Long,
    initialDay: Long,
    busy: Boolean,
    onSave: (Record) -> Unit,
    mediaFolder: String,
    saveInspection: (Inspection, MediaDraft) -> Unit,
    cancelInspection: () -> Unit = {},
    notificationsEnabled: Boolean = false,
    openSettings: () -> Unit = {},
    onApiaries: (() -> Unit)? = null,
) {
    val event = (original as? Event)?.compatibleFields()
    val entry = event ?: original as? Entry
    val id = original?.id ?: 0L
    var mediaBusy by remember { mutableStateOf(false) }
    var attachments by rememberSaveable {
        mutableStateOf<List<MediaAttachment>>(if (kind == Kind.Inspection) data.mediaByInspection[id].orEmpty() else emptyList())
    }
    var name by rememberSaveable { mutableStateOf(when (original) {
        is Apiary -> original.name
        is Hive -> original.number
        is Event -> original.title
        else -> ""
    }) }
    var location by rememberSaveable { mutableStateOf((original as? Apiary)?.location.orEmpty()) }
    var type by rememberSaveable { mutableStateOf((original as? Hive)?.type ?: "Дадан") }
    var frames by rememberSaveable { mutableStateOf((original as? Hive)?.frames?.toString().orEmpty()) }
    var selectedId by rememberSaveable { mutableLongStateOf(entry?.hiveId ?: hiveId) }
    var date by rememberSaveable { mutableLongStateOf(entry?.day ?: initialDay) }
    var notes by rememberSaveable { mutableStateOf(entry?.notes.orEmpty()) }
    var strength by rememberSaveable { mutableStateOf((original as? Inspection)?.strength ?: (original as? BeeFamily)?.strength) }
    var completed by rememberSaveable { mutableStateOf((original as? Event)?.completed ?: false) }
    val existingTime = (original as? Event)?.reminderMinutes
    var remind by rememberSaveable { mutableStateOf(existingTime != null) }
    var minutes by rememberSaveable { mutableIntStateOf(existingTime ?: 9 * 60) }
    var honey by rememberSaveable {
        mutableStateOf((original as? Harvest)?.let { kilograms(it.grams) }.orEmpty())
    }
    var elevation by rememberSaveable { mutableStateOf((original as? Apiary)?.elevation?.toString().orEmpty()) }
    var founded by rememberSaveable { mutableStateOf((original as? Apiary)?.founded) }
    var material by rememberSaveable { mutableStateOf((original as? Hive)?.material.orEmpty()) }
    var condition by rememberSaveable { mutableStateOf((original as? Hive)?.condition.orEmpty()) }
    var installed by rememberSaveable { mutableStateOf((original as? Hive)?.installed) }
    var queenCode by rememberSaveable { mutableStateOf((original as? BeeFamily)?.queenCode.orEmpty()) }
    var queenColor by rememberSaveable { mutableStateOf((original as? BeeFamily)?.queenColor.orEmpty()) }
    var breed by rememberSaveable { mutableStateOf((original as? BeeFamily)?.breed.orEmpty()) }
    var queenPresent by rememberSaveable { mutableStateOf((original as? BeeFamily)?.queenPresent) }
    var queenMonths by rememberSaveable { mutableStateOf((original as? BeeFamily)?.queenMonths?.toString().orEmpty()) }
    var temperament by rememberSaveable { mutableStateOf((original as? BeeFamily)?.temperament.orEmpty()) }
    var queenSeen by rememberSaveable { mutableStateOf((original as? Inspection)?.queenSeen) }
    var brood by rememberSaveable { mutableStateOf((original as? Inspection)?.brood?.toString().orEmpty()) }
    var honeyFrames by rememberSaveable { mutableStateOf((original as? Inspection)?.honey?.toString().orEmpty()) }
    var pollen by rememberSaveable { mutableStateOf((original as? Inspection)?.pollen?.toString().orEmpty()) }
    var diseases by rememberSaveable { mutableStateOf((original as? Inspection)?.diseases.orEmpty()) }
    var swarmSigns by rememberSaveable { mutableStateOf((original as? Inspection)?.swarmSigns) }
    var workType by rememberSaveable { mutableStateOf((original as? Event)?.workType.orEmpty()) }
    var quantity by rememberSaveable { mutableStateOf(event?.quantity.orEmpty()) }
    val work = Work.find(workType)
    val hasHistory = !data.strengths[hiveId].isNullOrEmpty()
    var waxGrams by rememberSaveable { mutableStateOf((original as? Harvest)?.waxGrams?.let(::kilograms).orEmpty()) }
    var quality by rememberSaveable { mutableStateOf((original as? Harvest)?.quality.orEmpty()) }
    val hive = data.hiveById[selectedId]
    val count = frames.toIntOrNull()?.takeIf { it in 1..999 }
    val grams = parseGrams(honey)
    val duplicate = data.hives.any {
        it.apiaryId == apiaryId && it.id != id && it.number.equals(name.trim(), ignoreCase = true)
    }
    val future = date > LocalDate.now().toEpochDay()
    val today = LocalDate.now().toEpochDay()
    val extraError = when (kind) {
        Kind.Apiary -> when {
            location.isNotBlank() && !validLocation(location) ->
                "Укажите адрес или координаты. Широта от −90 до 90, долгота от −180 до 180."
            elevation.isNotEmpty() && elevation.toIntOrNull() !in -500..9000 -> "Укажите высоту от −500 до 9000 м."
            (founded ?: today) > today -> "Дата основания не может быть в будущем."
            else -> null
        }
        Kind.Hive -> when {
            (installed ?: today) > today -> "Улей ещё не установлен. Проверьте дату."
            count != null && data.inspections.any { it.hiveId == id && !validFrames(count, it.brood, it.honey, it.pollen) } ->
                "В осмотрах указано больше рамок. Проверьте количество."
            else -> null
        }
        Kind.Family -> if (queenPresent == true && queenMonths.isNotEmpty() && queenMonths.toIntOrNull() !in 0..240)
            "Введите возраст в месяцах от 0 до 240." else null
        Kind.Inspection -> {
            val limit = hive?.frames ?: 999
            if (listOf(brood, honeyFrames, pollen).any { it.isNotEmpty() && it.toIntOrNull() == null } ||
                !validFrames(limit, brood.toIntOrNull(), honeyFrames.toIntOrNull(), pollen.toIntOrNull()))
                "Введите целые неотрицательные числа. Всего в улье до $limit рамок." else null
        }
        Kind.Event -> if (notes.length > 2000) "Сократите описание до 2000 символов." else if (work?.unit != null && quantity.isNotEmpty() && !validQuantity(quantity))
            "Введите положительное количество, до трёх знаков после запятой." else null
        Kind.Harvest -> if (waxGrams.isNotEmpty() && waxGrams != "0" && parseGrams(waxGrams) == null)
            "Укажите вес воска в кг или 0." else null
    }
    val checkTime = kind == Kind.Event && !completed && remind
    var now by remember { mutableStateOf(java.time.LocalDateTime.now()) }
    LaunchedEffect(checkTime) {
        while (checkTime) {
            now = java.time.LocalDateTime.now()
            kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    val expired = checkTime && !LocalDate.ofEpochDay(date).atTime(reminderTime(minutes)).isAfter(now)
    val valid = !expired && extraError == null && when (kind) {
        Kind.Family -> hive != null && strength != null
        Kind.Apiary -> name.isNotBlank() && location.isNotBlank()
        Kind.Hive -> name.isNotBlank() && !duplicate && count != null
        Kind.Event -> hive != null && name.isNotBlank() && (original != null || work != null)
        Kind.Inspection -> hive != null && strength != null && !future
        Kind.Harvest -> hive != null && grams != null && !future
    }

    ScreenColumn {
        when (kind) {
            Kind.Apiary -> {
                Field("Название пасеки", name, { name = it })
                Field("Местоположение", location, { location = it })
                Text("Для прогноза укажите населённый пункт или координаты, например 55.75, 37.62.",
                    style = MaterialTheme.typography.bodySmall)
                Field("Высота над уровнем моря, м", elevation, { elevation = it }, limit = 5)
                OptionalDate("Дата основания", founded) { founded = it }
            }
            Kind.Hive -> {
                Heading(data.apiaryById[apiaryId]?.name.orEmpty())
                Field("Номер улья", name, { name = it }, limit = 16)
                if (duplicate) ErrorText("На этой пасеке уже есть улей с таким номером.")
                Choice("Тип улья · $type", listOf("Дадан", "Рута", "Лежак", "Другой"), { it }) { type = it }
                Field("Количество рамок", frames, { frames = it }, KeyboardType.Number, 3)
                Field("Материал", material, { material = it })
                Field("Состояние", condition, { condition = it })
                OptionalDate("Дата установки", installed) { installed = it }
                if (frames.isNotEmpty() && count == null) ErrorText("Введите число от 1 до 999.")
            }
            Kind.Family -> {
                Heading(hive?.let(data::label).orEmpty())
                if (original == null || !hasHistory) {
                    Choice(strength?.let { "Начальная сила · $it из 10" } ?: "Начальная сила семьи",
                        (1..10).toList(), { "$it из 10" }) { strength = it }
                }
                if (hasHistory) {
                    Text("Текущая сила · ${data.currentStrength(hiveId)} из 10")
                    Text("Чтобы обновить оценку, добавьте осмотр.")
                }
                Field("Порода", breed, { breed = it })
                Field("Миролюбивость", temperament, { temperament = it })
                Flag("Наличие матки", queenPresent) { queenPresent = it }
                if (queenPresent == true) {
                    Field("Идентификатор матки", queenCode, { queenCode = it })
                    Field("Цвет матки", queenColor, { queenColor = it })
                    Field("Возраст матки, мес.", queenMonths, { queenMonths = it }, KeyboardType.Number, 3)
                }
            }
            else -> {
                if (data.hives.isEmpty()) {
                    Text("Чтобы записать осмотр, сначала добавьте пасеку и улей.")
                    if (onApiaries != null) Button(onClick = onApiaries) { Text("Открыть пасеки") }
                    return@ScreenColumn
                }
                Choice(hive?.let(data::label) ?: "Выбрать улей", data.hives, data::label) { selectedId = it.id }
                DateField(date) { date = it }
                if (kind != Kind.Event && future) ErrorText("Выберите сегодняшний день или более раннюю дату.")
                when (kind) {
                    Kind.Inspection -> Choice(
                        strength?.let { "Сила семьи · $it из 10" } ?: "Оценить силу семьи",
                        (1..10).toList(), { "$it из 10" },
                    ) { strength = it }
                    Kind.Harvest -> {
                        Field("Мёд, кг", honey, { honey = it }, KeyboardType.Decimal, 10)
                        Field("Воск, кг", waxGrams, { waxGrams = it }, KeyboardType.Decimal, 10)
                        Field("Качество мёда", quality, { quality = it })
                        if (honey.isNotEmpty() && grams == null) ErrorText("Укажите положительный вес с точностью до грамма.")
                    }
                    Kind.Event -> {
                        Choice(work?.let { "Тип работы · ${it.title}" } ?: "Выберите тип работы",
                            Work.entries.toList(), { it.title }) { selected ->
                            if (work != selected) {
                                if (name.isBlank() || name == workType) name = selected.title
                                workType = selected.title
                                quantity = ""
                            }
                        }
                        Field("Название события", name, { name = it })
                        if (work?.unit != null) {
                            Field("${work.label}, ${work.unit}", quantity, { quantity = it }, KeyboardType.Decimal, 10)
                        }
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(checked = completed, onCheckedChange = { completed = it })
                            Text("Выполнено")
                        }
                        if (!completed) {
                            Row(
                                Modifier.toggleable(remind, role = Role.Switch) { remind = it },
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            ) {
                                Text("Напомнить в день события", Modifier.weight(1f))
                                Switch(checked = remind, onCheckedChange = null)
                            }
                            if (remind) {
                                ReminderTimeButton("Время напоминания", minutes) { minutes = it }
                                if (expired) {
                                    ErrorText("Время уже прошло. Выберите будущее время или отключите напоминание.")
                                }
                                if (!notificationsEnabled) {
                                    Text("Уведомления отключены. Включите их, чтобы получать напоминания.")
                                    TextButton(onClick = openSettings) { Text("Настройки напоминаний") }
                                }
                            }
                        }
                    }
                    else -> Unit
                }
                Field(
                    if (kind == Kind.Inspection) "Заметки осмотра" else "Описание",
                    notes, { notes = it }, limit = maxOf(2000, notes.length), multiline = true,
                )
            }
        }
        if (kind == Kind.Inspection) {
            Flag("Матка обнаружена", queenSeen) { queenSeen = it }
            Field("Рамки с расплодом", brood, { brood = it }, KeyboardType.Number, 3)
            Field("Рамки с мёдом", honeyFrames, { honeyFrames = it }, KeyboardType.Number, 3)
            Field("Рамки с пергой", pollen, { pollen = it }, KeyboardType.Number, 3)
            Field("Болезни и вредители", diseases, { diseases = it }, limit = 500, multiline = true)
            Flag("Признаки роения", swarmSigns) { swarmSigns = it }
            MediaEditor(mediaFolder, attachments, busy, { attachments = it }, { mediaBusy = it })
        }
        if (extraError != null) ErrorText(extraError)
        Button(
            enabled = valid && !busy && !mediaBusy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val record = when (kind) {
                    Kind.Apiary -> Apiary(name.trim(), location.trim(), id, elevation.toIntOrNull(), founded)
                    Kind.Hive -> Hive(apiaryId, name.trim(), type, requireNotNull(count), id, material.clean(), condition.clean(), installed)
                    Kind.Family -> BeeFamily(hiveId, requireNotNull(strength), id, queenCode.clean(),
                        queenColor.clean(), breed.clean(), queenPresent, queenMonths.toIntOrNull(), temperament.clean()).normalized()
                    Kind.Inspection -> Inspection(selectedId, date, requireNotNull(strength), notes.trim(), id,
                        queenSeen, brood.toIntOrNull(), honeyFrames.toIntOrNull(), pollen.toIntOrNull(), diseases.clean(),
                        swarmSigns, (original as? Inspection)?.photoUri)
                    Kind.Event -> Event(selectedId, date, name.trim(), completed, notes.trim(), id,
                        reminderMinutes = minutes.takeIf { remind },
                        workType = workType.clean(), quantity = quantity.clean()).normalized()
                    Kind.Harvest -> Harvest(selectedId, date, requireNotNull(grams), notes.trim(), id,
                        if (waxGrams == "0") 0L else parseGrams(waxGrams), quality.clean())
                }
                if (record is Event && record.hasExpiredReminder()) now = java.time.LocalDateTime.now()
                else if (record is Inspection) saveInspection(record, MediaDraft(mediaFolder, attachments))
                else onSave(record)
            },
        ) { Text("Сохранить") }
        if (kind == Kind.Inspection) TextButton(onClick = cancelInspection, enabled = !busy,
            modifier = Modifier.fillMaxWidth()) { Text("Отменить осмотр") }
    }
}

@Composable
private fun ErrorText(message: String) {
    Text(message, color = MaterialTheme.colorScheme.error)
}

@Composable
private fun Field(
    label: String,
    value: String,
    change: (String) -> Unit,
    keyboard: KeyboardType = KeyboardType.Text,
    limit: Int = 100,
    multiline: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= limit) change(it) },
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = !multiline,
        minLines = if (multiline) 3 else 1,
        maxLines = if (multiline) 6 else 1,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(day: Long, onSelect: (Long) -> Unit) {
    var show by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { show = true }, modifier = Modifier.fillMaxWidth()) { Text(formatDate(day)) }
    if (show) {
        val state = rememberDatePickerState(initialSelectedDateMillis = day * 86400000L)
        DatePickerDialog(
            onDismissRequest = { show = false },
            confirmButton = {
                TextButton(enabled = state.selectedDateMillis != null, onClick = {
                    state.selectedDateMillis?.let { onSelect(it / 86400000L) }
                    show = false
                }) { Text("Выбрать") }
            },
            dismissButton = { TextButton(onClick = { show = false }) { Text("Отмена") } },
        ) { DatePicker(state) }
    }
}

private fun String.clean() = trim().ifEmpty { null }

@Composable
private fun Flag(label: String, value: Boolean?, change: (Boolean?) -> Unit) {
    val labels = mapOf(true to "Да", false to "Нет", null to "Не указано")
    Choice("$label · ${labels[value]}", labels.keys.toList(), { labels.getValue(it) }, change)
}

@Composable
private fun OptionalDate(label: String, value: Long?, change: (Long?) -> Unit) {
    if (value == null) {
        OutlinedButton(onClick = { change(LocalDate.now().toEpochDay()) }) { Text("Указать дату · $label") }
    } else {
        Text(label)
        DateField(value) { change(it) }
        TextButton(onClick = { change(null) }) { Text("Убрать дату") }
    }
}
