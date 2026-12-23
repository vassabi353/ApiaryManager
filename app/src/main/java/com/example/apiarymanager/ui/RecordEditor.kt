package com.example.apiarymanager.ui

import com.example.apiarymanager.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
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
    val context = LocalContext.current
    val event = (original as? Event)?.compatibleFields(stringResource(R.string.legacy_quantity))
    val hiveLabel = { item: Hive -> context.hiveLabel(data, item) }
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
    var type by rememberSaveable { mutableStateOf((original as? Hive)?.type ?: HiveType.DADAN.stored) }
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
                stringResource(R.string.invalid_location)
            elevation.isNotEmpty() && elevation.toIntOrNull() !in -500..9000 -> stringResource(R.string.invalid_elevation)
            (founded ?: today) > today -> stringResource(R.string.invalid_founded)
            else -> null
        }
        Kind.Hive -> when {
            (installed ?: today) > today -> stringResource(R.string.invalid_installed)
            count != null && data.inspections.any { it.hiveId == id && !validFrames(count, it.brood, it.honey, it.pollen) } ->
                stringResource(R.string.frames_in_use)
            else -> null
        }
        Kind.Family -> if (queenPresent == true && queenMonths.isNotEmpty() && queenMonths.toIntOrNull() !in 0..240)
            stringResource(R.string.invalid_queen_age) else null
        Kind.Inspection -> {
            val limit = hive?.frames ?: 999
            if (listOf(brood, honeyFrames, pollen).any { it.isNotEmpty() && it.toIntOrNull() == null } ||
                !validFrames(limit, brood.toIntOrNull(), honeyFrames.toIntOrNull(), pollen.toIntOrNull()))
                stringResource(R.string.invalid_frames, limit) else null
        }
        Kind.Event -> if (notes.length > 2000) stringResource(R.string.notes_limit) else if (work?.unit != null && quantity.isNotEmpty() && !validQuantity(quantity))
            stringResource(R.string.invalid_quantity) else null
        Kind.Harvest -> if (waxGrams.isNotEmpty() && waxGrams != "0" && parseGrams(waxGrams) == null)
            stringResource(R.string.invalid_wax) else null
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
                Field(stringResource(R.string.apiary_name), name, { name = it })
                Field(stringResource(R.string.location), location, { location = it })
                Text(stringResource(R.string.location_hint),
                    style = MaterialTheme.typography.bodySmall)
                Field(stringResource(R.string.elevation), elevation, { elevation = it }, limit = 5)
                OptionalDate(stringResource(R.string.founded), founded) { founded = it }
            }
            Kind.Hive -> {
                Heading(data.apiaryById[apiaryId]?.name.orEmpty())
                Field(stringResource(R.string.hive_number), name, { name = it }, limit = 16)
                if (duplicate) ErrorText(stringResource(R.string.duplicate_hive))
                Choice(stringResource(R.string.hive_type, context.hiveType(type)), HiveType.entries,
                    { stringResource(it.titleRes) }) { type = it.stored }
                Field(stringResource(R.string.frames), frames, { frames = it }, KeyboardType.Number, 3)
                Field(stringResource(R.string.material), material, { material = it })
                Field(stringResource(R.string.condition), condition, { condition = it })
                OptionalDate(stringResource(R.string.installed), installed) { installed = it }
                if (frames.isNotEmpty() && count == null) ErrorText(stringResource(R.string.invalid_capacity))
            }
            Kind.Family -> {
                Heading(hive?.let(hiveLabel).orEmpty())
                if (original == null || !hasHistory) {
                    Choice(strength?.let { stringResource(R.string.initial_score, it) } ?: stringResource(R.string.initial_strength),
                        (1..10).toList(), { stringResource(R.string.strength_score, it) }) { strength = it }
                }
                data.currentStrength(hiveId)?.takeIf { hasHistory }?.let { current ->
                    Text(stringResource(R.string.current_strength, current))
                    Text(stringResource(R.string.strength_hint))
                }
                Field(stringResource(R.string.breed), breed, { breed = it })
                Field(stringResource(R.string.temperament), temperament, { temperament = it })
                Flag(stringResource(R.string.queen_presence), queenPresent) { queenPresent = it }
                if (queenPresent == true) {
                    Field(stringResource(R.string.queen_code), queenCode, { queenCode = it })
                    Field(stringResource(R.string.queen_color), queenColor, { queenColor = it })
                    Field(stringResource(R.string.queen_age), queenMonths, { queenMonths = it }, KeyboardType.Number, 3)
                }
            }
            else -> {
                if (data.hives.isEmpty()) {
                    Text(stringResource(R.string.inspection_no_hive))
                    if (onApiaries != null) Button(onClick = onApiaries) { Text(stringResource(R.string.open_apiaries)) }
                    return@ScreenColumn
                }
                Choice(hive?.let(hiveLabel) ?: stringResource(R.string.choose_hive), data.hives, { hiveLabel(it) }) { selectedId = it.id }
                DateField(date) { date = it }
                if (kind != Kind.Event && future) ErrorText(stringResource(R.string.future_date))
                when (kind) {
                    Kind.Inspection -> Choice(
                        strength?.let { stringResource(R.string.strength_value, it) } ?: stringResource(R.string.rate_strength),
                        (1..10).toList(), { stringResource(R.string.strength_score, it) },
                    ) { strength = it }
                    Kind.Harvest -> {
                        Field(stringResource(R.string.honey_kg), honey, { honey = it }, KeyboardType.Decimal, 10)
                        Field(stringResource(R.string.wax_kg), waxGrams, { waxGrams = it }, KeyboardType.Decimal, 10)
                        Field(stringResource(R.string.quality), quality, { quality = it })
                        if (honey.isNotEmpty() && grams == null) ErrorText(stringResource(R.string.invalid_honey))
                    }
                    Kind.Event -> {
                        val titles = Work.entries.associateWith { stringResource(it.titleRes) }
                        Choice(work?.let { stringResource(R.string.work_value, titles.getValue(it)) } ?: stringResource(R.string.choose_work),
                            Work.entries, { titles.getValue(it) }) { selected ->
                            if (work != selected) {
                                if (name.isBlank() || name == workType || name == titles[work]) {
                                    name = titles.getValue(selected)
                                }
                                workType = selected.stored
                                quantity = ""
                            }
                        }
                        Field(stringResource(R.string.event_title), name, { name = it })
                        if (work?.unit != null) {
                            Field(stringResource(R.string.quantity_field, stringResource(work.labelRes), stringResource(work.unitRes)), quantity, { quantity = it }, KeyboardType.Decimal, 10)
                        }
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(checked = completed, onCheckedChange = { completed = it })
                            Text(stringResource(R.string.completed))
                        }
                        if (!completed) {
                            Row(
                                Modifier.toggleable(remind, role = Role.Switch) { remind = it },
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.remind_today), Modifier.weight(1f))
                                Switch(checked = remind, onCheckedChange = null)
                            }
                            if (remind) {
                                ReminderTimeButton(stringResource(R.string.reminder_time), minutes) { minutes = it }
                                if (expired) {
                                    ErrorText(stringResource(R.string.reminder_expired))
                                }
                                if (!notificationsEnabled) {
                                    Text(stringResource(R.string.reminder_disabled))
                                    TextButton(onClick = openSettings) { Text(stringResource(R.string.reminder_settings)) }
                                }
                            }
                        }
                    }
                    else -> Unit
                }
                Field(
                    if (kind == Kind.Inspection) stringResource(R.string.inspection_notes) else stringResource(R.string.description),
                    notes, { notes = it }, limit = maxOf(2000, notes.length), multiline = true,
                )
            }
        }
        if (kind == Kind.Inspection) {
            Flag(stringResource(R.string.queen_seen), queenSeen) { queenSeen = it }
            Field(stringResource(R.string.brood_frames), brood, { brood = it }, KeyboardType.Number, 3)
            Field(stringResource(R.string.honey_frames), honeyFrames, { honeyFrames = it }, KeyboardType.Number, 3)
            Field(stringResource(R.string.pollen_frames), pollen, { pollen = it }, KeyboardType.Number, 3)
            Field(stringResource(R.string.diseases), diseases, { diseases = it }, limit = 500, multiline = true)
            Flag(stringResource(R.string.swarm_signs), swarmSigns) { swarmSigns = it }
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
        ) { Text(stringResource(R.string.save)) }
        if (kind == Kind.Inspection) TextButton(onClick = cancelInspection, enabled = !busy,
            modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel_inspection)) }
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
    OutlinedButton(onClick = { show = true }, modifier = Modifier.fillMaxWidth()) { Text(LocalContext.current.formatDate(day)) }
    if (show) {
        val state = rememberDatePickerState(initialSelectedDateMillis = day * 86400000L)
        DatePickerDialog(
            onDismissRequest = { show = false },
            confirmButton = {
                TextButton(enabled = state.selectedDateMillis != null, onClick = {
                    state.selectedDateMillis?.let { onSelect(it / 86400000L) }
                    show = false
                }) { Text(stringResource(R.string.select_date)) }
            },
            dismissButton = { TextButton(onClick = { show = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state) }
    }
}

private fun String.clean() = trim().ifEmpty { null }

@Composable
private fun Flag(label: String, value: Boolean?, change: (Boolean?) -> Unit) {
    val labels = mapOf(true to stringResource(R.string.yes), false to stringResource(R.string.no), null to stringResource(R.string.unspecified))
    Choice(stringResource(R.string.label_value, label, labels.getValue(value)), labels.keys.toList(), { labels.getValue(it) }, change)
}

@Composable
private fun OptionalDate(label: String, value: Long?, change: (Long?) -> Unit) {
    if (value == null) {
        OutlinedButton(onClick = { change(LocalDate.now().toEpochDay()) }) { Text(stringResource(R.string.set_date, label)) }
    } else {
        Text(label)
        DateField(value) { change(it) }
        TextButton(onClick = { change(null) }) { Text(stringResource(R.string.clear_date)) }
    }
}
