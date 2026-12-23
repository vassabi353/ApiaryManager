package com.example.apiarymanager.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.apiarymanager.R
import com.example.apiarymanager.data.*
import com.example.apiarymanager.data.Record
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone
import java.util.Locale

internal val russian = Locale.forLanguageTag("ru-RU")
internal fun Context.formatDate(day: Long): String = SimpleDateFormat(getString(R.string.date_pattern), russian).apply {
    timeZone = TimeZone.getTimeZone("UTC")
}.format(Date(day * 86_400_000L))

internal fun kilograms(grams: Long): String =
    BigDecimal.valueOf(grams, 3).stripTrailingZeros().toPlainString().replace('.', ',')

internal fun parseGrams(value: String): Long? {
    if (!value.matches(Regex("[0-9]{1,6}([.,][0-9]{1,3})?"))) return null
    return value.replace(',', '.').toBigDecimal().movePointRight(3).toLong().takeIf { it > 0 }
}

@Composable
internal fun ApiariesScreen(data: Journal, onOpen: (Long) -> Unit, onAdd: () -> Unit) {
    RecordList(data.apiaries, stringResource(R.string.apiaries_empty), header = {
        Surface(color = MaterialTheme.colorScheme.primary, shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.journal_counts, data.apiaries.size, data.hives.size))
            }
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_apiary)) }
        Heading(stringResource(R.string.apiary_list))
    }) { apiary ->
        ListCard(apiary.name, apiary.location) { onOpen(apiary.id) }
    }
}

@Composable
internal fun HivesScreen(
    data: Journal, apiary: Apiary, onOpen: (Long) -> Unit, onAdd: () -> Unit,
    edit: (Record) -> Unit, delete: (Record) -> Unit,
    weather: Weather?, requestWeather: () -> Unit,
) {
    val context = LocalContext.current
    RecordList(data.hives.filter { it.apiaryId == apiary.id }, stringResource(R.string.hives_empty), header = {
        Panel {
            Heading(apiary.name)
            Text(apiary.location)
            apiary.elevation?.let { Text(stringResource(R.string.elevation_value, it)) }
            apiary.founded?.let { Text(stringResource(R.string.founded_value, context.formatDate(it))) }
            Actions({ edit(apiary) }, { delete(apiary) })
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_hive)) }
        WeatherPanel(weather, requestWeather)
    }) { hive ->
        ListCard(context.hiveName(hive), stringResource(R.string.hive_details, context.hiveType(hive.type), hive.frames)) { onOpen(hive.id) }
    }
}

@Composable
internal fun HiveScreen(
    data: Journal, hive: Hive, add: (Kind) -> Unit, edit: (Record) -> Unit, delete: (Record) -> Unit,
) {
    val context = LocalContext.current
    val family = data.familyByHive[hive.id]
    val strength = data.currentStrength(hive.id)
    var previous by rememberSaveable(hive.id) { mutableIntStateOf(0) }
    RecordList(data.history.filter { it.hiveId == hive.id }, stringResource(R.string.history_empty), header = {
        Panel {
            Heading(data.apiaryById[hive.apiaryId]?.name.orEmpty())
            Text(stringResource(R.string.hive_details, context.hiveType(hive.type), hive.frames))
            hive.material?.let { Text(stringResource(R.string.material_value, it)) }
            hive.condition?.let { Text(stringResource(R.string.condition_value, it)) }
            hive.installed?.let { Text(stringResource(R.string.installed_value, context.formatDate(it))) }
            if (strength != null) {
                Swarm(strength, previous)
                SideEffect { previous = strength }
            }
            Actions({ edit(hive) }, { delete(hive) })
        }
        Button(onClick = { add(Kind.Inspection) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_inspection)) }
        OutlinedButton(onClick = { add(Kind.Event) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_event)) }
        OutlinedButton(onClick = { add(Kind.Harvest) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_harvest)) }
        if (family == null) {
            OutlinedButton(onClick = { add(Kind.Family) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_family)) }
        } else Panel {
            Heading(stringResource(R.string.family))
            strength?.let { MetricBar(stringResource(R.string.strength), stringResource(R.string.strength_score, it), it / 10f) }
            family.breed?.let { Text(stringResource(R.string.breed_value, it)) }
            family.temperament?.let { Text(stringResource(R.string.temperament_value, it)) }
            family.queenPresent?.let { Text(if (it) stringResource(R.string.queen_present) else stringResource(R.string.queen_absent)) }
            if (family.queenPresent == true) {
                family.queenCode?.let { Text(stringResource(R.string.queen_code_value, it)) }
                family.queenColor?.let { Text(stringResource(R.string.queen_color_value, it)) }
                family.queenMonths?.let { Text(stringResource(R.string.queen_age_value, it)) }
            }
            Actions({ edit(family) }, { delete(family) })
        }
        Heading(stringResource(R.string.history))
    }) { entry ->
        EntryCard(entry, edit, delete, attachments = data.mediaByInspection[entry.id].orEmpty())
    }
}

@Composable
internal fun EntryCard(
    entry: Entry, edit: (Record) -> Unit, delete: (Record) -> Unit,
    attachments: List<MediaAttachment>,
    hiveLabel: String? = null, toggle: ((Event) -> Unit)? = null,
) {
    val context = LocalContext.current
    Panel {
        Text(context.formatDate(entry.day), color = MaterialTheme.colorScheme.primary)
        if (hiveLabel != null) Text(hiveLabel, style = MaterialTheme.typography.bodyMedium)
        when (entry) {
            is Inspection -> {
                Heading(stringResource(R.string.inspection_strength, entry.strength))
                MediaList(attachments)
                entry.queenSeen?.let { Text(if (it) stringResource(R.string.queen_seen) else stringResource(R.string.queen_missing)) }
                entry.brood?.let { Text(stringResource(R.string.brood_count, it)) }
                entry.honey?.let { Text(stringResource(R.string.honey_count, it)) }
                entry.pollen?.let { Text(stringResource(R.string.pollen_count, it)) }
                entry.diseases?.let { Text(stringResource(R.string.diseases_value, it)) }
                entry.swarmSigns?.let { Text(if (it) stringResource(R.string.swarm_yes) else stringResource(R.string.swarm_no)) }
            }
            is Harvest -> {
                Heading(stringResource(R.string.harvest_weight, kilograms(entry.grams)))
                entry.waxGrams?.let { Text(stringResource(R.string.wax_weight, kilograms(it))) }
                entry.quality?.let { Text(stringResource(R.string.quality_value, it)) }
            }
            is Event -> {
                Heading(entry.title)
                entry.workType?.let { Text(stringResource(R.string.work_value, context.workLabel(it))) }
                val work = Work.find(entry.workType)
                if (work?.unit != null && entry.quantity != null && (entry.unit == null || entry.unit == work.unit))
                    Text(stringResource(R.string.quantity_detail, stringResource(work.labelRes), entry.quantity, stringResource(work.unitRes)))
                Text(if (entry.completed) stringResource(R.string.completed) else stringResource(R.string.planned))
                if (!entry.completed) entry.reminderMinutes?.let {
                    Text(stringResource(R.string.reminder_value, reminderTime(it)))
                }
                if (toggle != null) {
                    FilledTonalButton(onClick = { toggle(entry) }) {
                        Text(if (entry.completed) stringResource(R.string.reopen_event) else stringResource(R.string.finish_event))
                    }
                }
            }
        }
        if (entry.notes.isNotBlank()) Text(entry.notes)
        Actions({ edit(entry) }, { delete(entry) })
    }
}

@Composable
private fun ListCard(title: String, subtitle: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_apiaries), null, tint = colors.tertiary)
            Column(Modifier.weight(1f)) {
                Heading(title)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Icon(painterResource(R.drawable.ic_chevron), null)
        }
    }
}

@Composable
internal fun StatisticsScreen(data: Journal) {
    val context = LocalContext.current
    var apiaryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var order by rememberSaveable { mutableStateOf(HiveOrder.NUMBER) }
    val selected = data.apiaryById[apiaryId]?.id
    LaunchedEffect(selected) { if (selected == null) apiaryId = null }
    val (hives, total, maximum) = remember(data, selected, order) { data.statistics(selected, order) }
    ScreenColumn {
        ApiaryFilter(data, selected) { apiaryId = it }
        Choice(stringResource(R.string.order_value, stringResource(order.titleRes)), HiveOrder.entries.toList(), { stringResource(it.titleRes) }) { order = it }
        Panel {
            Heading(stringResource(R.string.productivity))
            Text(stringResource(R.string.total_honey, kilograms(total)))
            if (hives.isEmpty()) Text(stringResource(R.string.no_harvest))
            hives.forEach { hive ->
                val grams = data.totals[hive.id] ?: 0L
                val fraction = if (maximum == 0L) 0f else grams.toFloat() / maximum
                MetricBar(context.hiveLabel(data, hive), stringResource(R.string.kg_value, kilograms(grams)), fraction)
            }
        }
        Panel {
            Heading(stringResource(R.string.strength_history))
            if (hives.none { data.currentStrength(it.id) != null }) Text(stringResource(R.string.strength_empty))
            hives.forEach { hive ->
                val measurements = data.strengths[hive.id].orEmpty()
                val latest = data.currentStrength(hive.id) ?: return@forEach
                MetricBar(context.hiveLabel(data, hive), stringResource(R.string.strength_score, latest), latest / 10f)
                if (measurements.isEmpty()) Text(stringResource(R.string.initial_only))
                measurements.take(2).forEach { inspection ->
                    Text(stringResource(R.string.measurement, context.formatDate(inspection.day), inspection.strength),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun MetricBar(label: String, value: String, progress: Float) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.tertiary,
    )
}
