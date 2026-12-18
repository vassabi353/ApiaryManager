package com.example.apiarymanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.apiarymanager.R

@Composable
internal fun ApiariesScreen(onOpenApiary: (String) -> Unit) {
    ScreenColumn {
        val colors = MaterialTheme.colorScheme
        Surface(
            color = colors.primary,
            contentColor = colors.onPrimary,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Учёт пчелиных ульев", style = MaterialTheme.typography.headlineMedium)
                Text("Демонстрационные данные", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Heading("Список пасек")
        demoApiaries.forEach { apiary ->
            val hiveCount = demoHives.count { it.apiaryId == apiary.id }
            val countLabel = if (hiveCount == 1) "1 улей" else "$hiveCount улья"
            ListCard(apiary.name, "${apiary.location} · $countLabel") { onOpenApiary(apiary.id) }
        }
    }
}

@Composable
internal fun HivesScreen(apiary: DemoApiary, onOpenHive: (String) -> Unit) {
    ScreenColumn {
        Heading(apiary.name)
        Text(apiary.location)
        demoHives.filter { it.apiaryId == apiary.id }.forEach { hive ->
            ListCard(hive.name, "${hive.type} · ${hive.frames} рамок") { onOpenHive(hive.id) }
        }
    }
}

@Composable
internal fun HiveScreen(hive: DemoHive, onInspect: () -> Unit) {
    ScreenColumn {
        Heading(demoApiaries.first { it.id == hive.apiaryId }.name)
        Text("${hive.type} · ${hive.frames} рамок")
        Panel { MetricBar("Сила семьи", "${hive.strength} из 10", hive.strength / 10f) }
        Button(onClick = onInspect, modifier = Modifier.fillMaxWidth()) { Text("Добавить осмотр") }
        Heading("История осмотров и событий")
        demoEvents.filter { it.hiveId == hive.id }.asReversed().forEach { EventCard(it, showHive = false) }
    }
}

@Composable
internal fun InspectionScreen(initialHiveId: String? = null, onComplete: () -> Unit) {
    var selectedHiveId by rememberSaveable(initialHiveId) { mutableStateOf(initialHiveId) }
    var notes by rememberSaveable(initialHiveId) { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val selectedHive = demoHives.find { it.id == selectedHiveId }
    ScreenColumn(Modifier.imePadding()) {
        Text("Демонстрационная форма. Введённые заметки не сохраняются.", style = MaterialTheme.typography.bodyMedium)
        Panel {
            Heading("Улей")
            Box(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(selectedHive?.name ?: "Выбрать улей")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    demoHives.forEach { hive ->
                        val apiary = demoApiaries.first { it.id == hive.apiaryId }
                        DropdownMenuItem(
                            text = { Text("${hive.name} · ${apiary.name}") },
                            onClick = {
                                selectedHiveId = hive.id
                                menuOpen = false
                            },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = notes,
                onValueChange = { if (it.length <= 2000) notes = it },
                label = { Text("Заметки осмотра") },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Button(
            enabled = selectedHive != null,
            onClick = {
                selectedHiveId = initialHiveId
                notes = ""
                onComplete()
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Готово") }
    }
}

@Composable
internal fun CalendarScreen() {
    var selectedDay by rememberSaveable { mutableStateOf<Int?>(null) }
    val eventDays = demoEvents.map { it.day }.toSet()
    val visibleEvents = demoEvents.filter { selectedDay == null || it.day == selectedDay }
    val colors = MaterialTheme.colorScheme
    ScreenColumn {
        Panel {
            Heading("Июнь 2026")
            Row(Modifier.fillMaxWidth()) {
                listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEach { weekday ->
                    Text(weekday, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                }
            }
            (1..35).chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        val cell = Modifier.weight(1f).height(48.dp)
                        when {
                            day in eventDays -> {
                                val selected = selectedDay == day
                                Box(
                                    cell.selectable(
                                        selected = selected,
                                        onClick = { selectedDay = if (selected) null else day },
                                        role = Role.Button,
                                    ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (selected) colors.primary else colors.secondaryContainer,
                                        contentColor = if (selected) colors.onPrimary else colors.onSecondaryContainer,
                                    ) {
                                        Text(day.toString(), Modifier.padding(vertical = 5.dp, horizontal = 4.dp),
                                            style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                            day <= 30 -> Box(cell, contentAlignment = Alignment.Center) {
                                Text(day.toString(), style = MaterialTheme.typography.bodySmall)
                            }
                            else -> Spacer(cell)
                        }
                    }
                }
            }
        }
        Heading(selectedDay?.let { "События на $it июня" } ?: "Все события")
        if (selectedDay != null) {
            FilledTonalButton(onClick = { selectedDay = null }) { Text("Показать все события") }
        }
        visibleEvents.forEach { EventCard(it) }
    }
}

@Composable
internal fun StatisticsScreen() {
    ScreenColumn {
        Text("Демонстрационные данные · июнь 2026", style = MaterialTheme.typography.bodyMedium)
        Panel {
            Heading("Медопродуктивность по ульям")
            Text("Всего собрано ${demoHives.sumOf { it.honeyKg }} кг")
            val maxHoney = demoHives.maxOf { it.honeyKg }
            demoHives.forEach { hive ->
                MetricBar(hive.name, "${hive.honeyKg} кг", hive.honeyKg.toFloat() / maxHoney)
            }
        }
        Panel {
            Heading("Динамика силы семей")
            Text("С мая по июнь · оценка от 1 до 10")
            demoHives.forEach { hive ->
                MetricBar(
                    label = hive.name,
                    value = "Май: ${hive.previousStrength}, июнь: ${hive.strength}",
                    progress = hive.strength / 10f,
                )
            }
        }
    }
}

@Composable
private fun ScreenColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun ListCard(title: String, subtitle: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).background(colors.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_apiaries), contentDescription = null, tint = colors.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Heading(title)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Icon(painterResource(R.drawable.ic_chevron), contentDescription = null)
        }
    }
}

@Composable
private fun EventCard(event: DemoEvent, showHive: Boolean = true) {
    val hive = demoHives.first { it.id == event.hiveId }
    val status = if (event.completed) "Выполнено" else "Запланировано"
    Panel {
        Text(
            "${event.day} июня · $status",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Heading(if (showHive) "${event.title} · ${hive.name}" else event.title)
        Text(event.description, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MetricBar(label: String, value: String, progress: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
}
