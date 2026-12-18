package com.example.apiarymanager.ui

import androidx.compose.foundation.layout.*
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
    onApiaries: (() -> Unit)? = null,
) {
    val entry = original as? Entry
    val id = original?.id ?: 0L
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
    var strength by rememberSaveable { mutableStateOf((original as? Inspection)?.strength) }
    var completed by rememberSaveable { mutableStateOf((original as? Event)?.completed ?: false) }
    var honey by rememberSaveable {
        mutableStateOf((original as? Harvest)?.let { kilograms(it.grams) }.orEmpty())
    }
    val hive = data.hiveById[selectedId]
    val count = frames.toIntOrNull()?.takeIf { it in 1..999 }
    val grams = parseGrams(honey)
    val duplicate = data.hives.any {
        it.apiaryId == apiaryId && it.id != id && it.number.equals(name.trim(), ignoreCase = true)
    }
    val future = date > LocalDate.now().toEpochDay()
    val valid = when (kind) {
        Kind.Apiary -> name.isNotBlank() && location.isNotBlank()
        Kind.Hive -> name.isNotBlank() && !duplicate && count != null
        Kind.Event -> hive != null && name.isNotBlank()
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
            }
            Kind.Hive -> {
                Heading(data.apiaryById[apiaryId]?.name.orEmpty())
                Field("Номер улья", name, { name = it }, limit = 16)
                if (duplicate) ErrorText("На этой пасеке уже есть улей с таким номером.")
                Choice("Тип улья · $type", listOf("Дадан", "Рута", "Лежак", "Другой"), { it }) { type = it }
                Field("Количество рамок", frames, { frames = it }, KeyboardType.Number, 3)
                if (frames.isNotEmpty() && count == null) ErrorText("Введите число от 1 до 999.")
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
                        if (honey.isNotEmpty() && grams == null) ErrorText("Укажите положительный вес с точностью до грамма.")
                    }
                    Kind.Event -> {
                        Field("Название события", name, { name = it })
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(checked = completed, onCheckedChange = { completed = it })
                            Text("Выполнено")
                        }
                    }
                    else -> Unit
                }
                Field(
                    if (kind == Kind.Inspection) "Заметки осмотра" else "Описание",
                    notes, { notes = it }, limit = 2000, multiline = true,
                )
            }
        }
        Button(
            enabled = valid && !busy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val record = when (kind) {
                    Kind.Apiary -> Apiary(name.trim(), location.trim(), id)
                    Kind.Hive -> Hive(apiaryId, name.trim(), type, requireNotNull(count), id)
                    Kind.Inspection -> Inspection(selectedId, date, requireNotNull(strength), notes.trim(), id)
                    Kind.Event -> Event(selectedId, date, name.trim(), completed, notes.trim(), id)
                    Kind.Harvest -> Harvest(selectedId, date, requireNotNull(grams), notes.trim(), id)
                }
                onSave(record)
            },
        ) { Text("Сохранить") }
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

@Composable
private fun <T> Choice(label: String, items: List<T>, display: (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(label) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            items.forEach { value ->
                DropdownMenuItem(text = { Text(display(value)) }, onClick = {
                    expanded = false
                    onSelect(value)
                })
            }
        }
    }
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
