package com.example.apiarymanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.apiarymanager.R
import com.example.apiarymanager.data.Event
import com.example.apiarymanager.data.Journal
import com.example.apiarymanager.data.Record
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Первый день месяца и выбранная дата сохраняются независимо от часового пояса. */
@Composable
internal fun CalendarScreen(
    data: Journal, add: (Long) -> Unit, edit: (Record) -> Unit, delete: (Record) -> Unit,
    toggle: (Event) -> Unit,
) {
    val today = LocalDate.now()
    var start by rememberSaveable { mutableLongStateOf(today.withDayOfMonth(1).toEpochDay()) }
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    val month = LocalDate.ofEpochDay(start)
    val end = start + month.lengthOfMonth()
    val entries = data.history.filter { it.day in start until end }.sortedBy { it.day }
    val marked = entries.map { it.day }.toSet()
    val visible = entries.filter { selected == null || it.day == selected }

    fun move(months: Long) {
        start = month.plusMonths(months).toEpochDay()
        selected = null
    }

    RecordList(visible, "За выбранный период записей нет.", header = {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { move(-1) }, enabled = start > LocalDate.of(1900, 1, 1).toEpochDay()) {
                    Icon(painterResource(R.drawable.ic_back), "Предыдущий месяц")
                }
                Text(
                    month.format(DateTimeFormatter.ofPattern("LLLL yyyy", russian)),
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                )
                IconButton(onClick = { move(1) }, enabled = month < LocalDate.of(2100, 12, 1)) {
                    Icon(painterResource(R.drawable.ic_chevron), "Следующий месяц")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { move(-12) }, enabled = month.year > 1900) { Text("Год назад") }
                TextButton(onClick = { move(12) }, enabled = month.year < 2100) { Text("Год вперёд") }
            }
            Row {
                listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEach {
                    Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                }
            }
            val offset = month.dayOfWeek.value - 1
            repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
                Row {
                    repeat(7) { weekday ->
                        val date = start + week * 7 + weekday - offset
                        val cell = Modifier.weight(1f).height(40.dp)
                        if (date !in start until end) Spacer(cell)
                        else {
                            val chosen = selected == date
                            val colors = MaterialTheme.colorScheme
                            Box(
                                cell.selectable(chosen, role = Role.Button, onClick = {
                                    selected = if (chosen) null else date
                                }),
                                contentAlignment = Alignment.Center,
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = when {
                                        chosen -> colors.primary
                                        date in marked -> colors.secondaryContainer
                                        else -> colors.surfaceContainer
                                    },
                                ) {
                                    Text((date - start + 1).toString(), Modifier.padding(4.dp),
                                        style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
        Heading(selected?.let(::formatDate) ?: "Записи за месяц")
        if (selected != null) TextButton(onClick = { selected = null }) { Text("Показать весь месяц") }
        if (data.hives.isEmpty()) Text("Для планирования добавьте улей в разделе «Пасеки».")
        else Button(
            onClick = { add(selected ?: today.toEpochDay().takeIf { it in start until end } ?: start) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Добавить событие") }
    }) { entry ->
        EntryCard(entry, edit, delete, data.hiveById[entry.hiveId]?.let(data::label), toggle)
    }
}
