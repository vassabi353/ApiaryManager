package com.example.apiarymanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
internal fun formatDate(day: Long): String = SimpleDateFormat("d MMMM yyyy", russian).apply {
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
    RecordList(data.apiaries, "Добавьте первую пасеку, чтобы начать вести журнал.", header = {
        Surface(color = MaterialTheme.colorScheme.primary, shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Учёт пчелиных ульев", style = MaterialTheme.typography.headlineMedium)
                Text("Пасек: ${data.apiaries.size} · Ульев: ${data.hives.size}")
            }
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("Добавить пасеку") }
        Heading("Список пасек")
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
    RecordList(data.hives.filter { it.apiaryId == apiary.id }, "На пасеке пока нет ульев.", header = {
        Panel {
            Heading(apiary.name)
            Text(apiary.location)
            Actions({ edit(apiary) }, { delete(apiary) })
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("Добавить улей") }
        WeatherPanel(weather, requestWeather)
    }) { hive ->
        ListCard(hive.name, "${hive.type} · Рамок: ${hive.frames}") { onOpen(hive.id) }
    }
}

@Composable
internal fun HiveScreen(
    data: Journal, hive: Hive, add: (Kind) -> Unit, edit: (Record) -> Unit, delete: (Record) -> Unit,
) {
    val strength = data.strengths[hive.id]?.firstOrNull()?.strength
    RecordList(data.history.filter { it.hiveId == hive.id }, "История пока пуста.", header = {
        Panel {
            Heading(data.apiaryById[hive.apiaryId]?.name.orEmpty())
            Text("${hive.type} · Рамок: ${hive.frames}")
            if (strength != null) MetricBar("Сила семьи", "$strength из 10", strength / 10f)
            Actions({ edit(hive) }, { delete(hive) })
        }
        Button(onClick = { add(Kind.Inspection) }, modifier = Modifier.fillMaxWidth()) { Text("Добавить осмотр") }
        OutlinedButton(onClick = { add(Kind.Event) }, modifier = Modifier.fillMaxWidth()) { Text("Добавить событие") }
        OutlinedButton(onClick = { add(Kind.Harvest) }, modifier = Modifier.fillMaxWidth()) { Text("Записать откачку") }
        Heading("История осмотров и событий")
    }) { entry ->
        EntryCard(entry, edit, delete)
    }
}

@Composable
internal fun EntryCard(
    entry: Entry, edit: (Record) -> Unit, delete: (Record) -> Unit,
    hiveLabel: String? = null, toggle: ((Event) -> Unit)? = null,
) {
    Panel {
        Text(formatDate(entry.day), color = MaterialTheme.colorScheme.primary)
        if (hiveLabel != null) Text(hiveLabel, style = MaterialTheme.typography.bodyMedium)
        when (entry) {
            is Inspection -> Heading("Осмотр · сила семьи ${entry.strength} из 10")
            is Harvest -> Heading("Откачка · ${kilograms(entry.grams)} кг")
            is Event -> {
                Heading(entry.title)
                Text(if (entry.completed) "Выполнено" else "Запланировано")
                if (toggle != null) {
                    FilledTonalButton(onClick = { toggle(entry) }) {
                        Text(if (entry.completed) "Вернуть в план" else "Отметить выполненным")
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
    val maximum = data.totals.values.maxOrNull() ?: 0L
    ScreenColumn {
        Panel {
            Heading("Медопродуктивность по ульям")
            Text("Всего собрано ${kilograms(data.totals.values.sum())} кг")
            if (data.hives.isEmpty()) Text("Добавьте улей и запишите откачку.")
            data.hives.forEach { hive ->
                val grams = data.totals[hive.id] ?: 0L
                val fraction = if (maximum == 0L) 0f else grams.toFloat() / maximum
                MetricBar(data.label(hive), "${kilograms(grams)} кг", fraction)
            }
        }
        Panel {
            Heading("Динамика силы семей")
            if (data.strengths.isEmpty()) Text("Оцените силу семьи при осмотре.")
            data.hives.forEach { hive ->
                val measurements = data.strengths[hive.id].orEmpty()
                val latest = measurements.firstOrNull() ?: return@forEach
                MetricBar(data.label(hive), "${latest.strength} из 10", latest.strength / 10f)
                measurements.take(2).forEach { inspection ->
                    Text("${formatDate(inspection.day)} · ${inspection.strength} из 10",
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
