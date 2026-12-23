package com.example.apiarymanager.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.animation.*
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
import com.example.apiarymanager.data.Work
import com.example.apiarymanager.data.Hive
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Первый день месяца и выбранная дата сохраняются независимо от часового пояса. */
@Composable
internal fun CalendarScreen(
    data: Journal, add: (Long) -> Unit, edit: (Record) -> Unit, delete: (Record) -> Unit,
    toggle: (Event) -> Unit,
) {
    val context = LocalContext.current
    val today = LocalDate.now()
    var start by rememberSaveable { mutableLongStateOf(today.withDayOfMonth(1).toEpochDay()) }
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    val month = LocalDate.ofEpochDay(start)
    val end = start + month.lengthOfMonth()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var status by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var apiaryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var hiveId by rememberSaveable { mutableStateOf<Long?>(null) }
    val apiary = data.apiaryById[apiaryId]
    val hive = data.hiveById[hiveId]?.takeIf { apiary == null || it.apiaryId == apiary.id }
    LaunchedEffect(apiaryId, hiveId, data) {
        if (apiary == null) apiaryId = null
        if (hive == null) hiveId = null
    }
    val filters = CalendarFilters(type, status, apiary?.id, hive?.id)
    val matching = remember(data, filters) { data.history.filter { filters.matches(it, data) } }
    val entries = remember(matching, start) { matching.filter { it.day in start until end }.sortedBy { it.day } }
    val visible = entries.filter { selected == null || it.day == selected }

    fun move(months: Long) {
        start = month.plusMonths(months).toEpochDay()
        selected = null
    }

    val empty = if (filters.count == 0) stringResource(R.string.month_empty)
        else stringResource(R.string.filtered_empty)
    RecordList(visible, empty, header = {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { move(-1) }, enabled = start > LocalDate.of(1900, 1, 1).toEpochDay()) {
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.previous_month))
                }
                Text(
                    month.format(DateTimeFormatter.ofPattern(stringResource(R.string.month_pattern), russian)),
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                )
                IconButton(onClick = { move(1) }, enabled = month < LocalDate.of(2100, 12, 1)) {
                    Icon(painterResource(R.drawable.ic_chevron), stringResource(R.string.next_month))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { move(-12) }, enabled = month.year > 1900) { Text(stringResource(R.string.previous_year)) }
                TextButton(onClick = { move(12) }, enabled = month.year < 2100) { Text(stringResource(R.string.next_year)) }
            }
            Row {
                listOf(stringResource(R.string.monday), stringResource(R.string.tuesday), stringResource(R.string.wednesday), stringResource(R.string.thursday), stringResource(R.string.friday), stringResource(R.string.saturday), stringResource(R.string.sunday)).forEach {
                    Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                }
            }
            AnimatedContent(start, transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (slideInHorizontally { direction * it / 3 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -direction * it / 3 } + fadeOut())
            }, label = "month") { page ->
                val pageMonth = LocalDate.ofEpochDay(page)
                val marks = remember(page, matching) {
                    matching.filter { it.day in page until page + pageMonth.lengthOfMonth() }.groupBy { it.day }
                }
                Column {
                    val offset = pageMonth.dayOfWeek.value - 1
                    repeat((offset + pageMonth.lengthOfMonth() + 6) / 7) { week ->
                        Row {
                            repeat(7) { weekday ->
                                val date = page + week * 7 + weekday - offset
                                val cell = Modifier.weight(1f).height(40.dp)
                                if (date !in page until page + pageMonth.lengthOfMonth()) Spacer(cell)
                                else {
                                    val chosen = selected == date
                                    val colors = MaterialTheme.colorScheme
                                    Box(
                                        cell.selectable(chosen, role = Role.Button, onClick = {
                                            selected = if (chosen) null else date
                                        }),
                                        contentAlignment = Alignment.TopCenter,
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = when {
                                                chosen -> colors.primary
                                                date in marks -> colors.secondaryContainer
                                                else -> colors.surfaceContainer
                                            },
                                        ) {
                                            Text((date - page + 1).toString(), Modifier.padding(4.dp),
                                                style = MaterialTheme.typography.labelMedium)
                                        }
                                        val records = marks[date].orEmpty()
                                        DayMarks(
                                            records.any { it is Event && !it.completed },
                                            records.any { it !is Event || it.completed },
                                            Modifier.align(Alignment.BottomCenter),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Heading(selected?.let(context::formatDate) ?: stringResource(R.string.month_records)) }
            TextButton(onClick = { expanded = !expanded }) {
                Text(when {
                    expanded -> stringResource(R.string.collapse_filters)
                    filters.count > 0 -> stringResource(R.string.filter_count, filters.count)
                    else -> stringResource(R.string.filters)
                })
            }
        }
        if (expanded) Panel {
            val types = Work.entries.map { it.stored } + listOf(NO_TYPE, INSPECTION, HARVEST)
            Choice(type?.let { stringResource(R.string.type_value, context.workLabel(it)) } ?: stringResource(R.string.all_types), listOf(null) + types, { it?.let(context::workLabel) ?: stringResource(R.string.all_types) }) {
                type = it
                if (it == INSPECTION || it == HARVEST) status = null
            }
            if (type != INSPECTION && type != HARVEST) {
                val statuses = mapOf(null to stringResource(R.string.all_statuses), false to stringResource(R.string.planned_filter), true to stringResource(R.string.completed_filter))
                Choice(statuses.getValue(status), statuses.keys.toList(), { statuses.getValue(it) }) { status = it }
            }
            ApiaryFilter(data, apiary?.id) { id ->
                if (id != null && hive?.apiaryId != id) hiveId = null
                apiaryId = id
            }
            val hives = data.hives.filter { apiary == null || it.apiaryId == apiary.id }
            val label = { item: Hive ->
                if (apiary == null) context.hiveLabel(data, item) else context.hiveName(item)
            }
            Choice(hive?.let(label) ?: stringResource(R.string.all_hives), listOf(null) + hives, { it?.let(label) ?: stringResource(R.string.all_hives) }) {
                hiveId = it?.id
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.record_count, visible.size), Modifier.weight(1f))
                TextButton(enabled = filters.count > 0, onClick = {
                    type = null
                    status = null
                    apiaryId = null
                    hiveId = null
                }) { Text(stringResource(R.string.reset_filters)) }
            }
        }
        if (selected != null) TextButton(onClick = { selected = null }) { Text(stringResource(R.string.full_month)) }
        if (data.hives.isEmpty()) Text(stringResource(R.string.calendar_no_hive))
        else Button(
            onClick = { add(selected ?: today.toEpochDay().takeIf { it in start until end } ?: start) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.add_event)) }
    }) { entry ->
        EntryCard(entry, edit, delete, data.mediaByInspection[entry.id].orEmpty(), data.hiveById[entry.hiveId]?.let { context.hiveLabel(data, it) }, toggle)
    }
}
