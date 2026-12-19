package com.example.apiarymanager.ui

import androidx.compose.runtime.Composable
import com.example.apiarymanager.data.*

internal enum class HiveOrder(val title: String) {
    NUMBER("По номеру"), HONEY("По медопродуктивности"), STRENGTH("По силе семьи")
}

internal data class HiveStatistics(val hives: List<Hive>, val total: Long, val maximum: Long)

internal fun Journal.statistics(apiaryId: Long?, order: HiveOrder): HiveStatistics {
    val byNumber = compareBy<Hive> { it.number.toLongOrNull() ?: Long.MAX_VALUE }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.number }
        .thenBy { it.apiaryId }
    val comparator = when (order) {
        HiveOrder.NUMBER -> byNumber
        HiveOrder.HONEY -> compareByDescending<Hive> { totals[it.id] ?: 0L }.then(byNumber)
        HiveOrder.STRENGTH -> compareByDescending<Hive> { currentStrength(it.id) ?: 0 }.then(byNumber)
    }
    val selected = hives.filter { apiaryId == null || it.apiaryId == apiaryId }.sortedWith(comparator)
    return HiveStatistics(selected, selected.sumOf { totals[it.id] ?: 0L },
        selected.maxOfOrNull { totals[it.id] ?: 0L } ?: 0L)
}

internal const val NO_TYPE = "Без типа"
internal const val INSPECTION = "Осмотр"
internal const val HARVEST = "Фактическая откачка"

internal data class CalendarFilters(
    val type: String? = null,
    val completed: Boolean? = null,
    val apiaryId: Long? = null,
    val hiveId: Long? = null,
) {
    val count get() = listOfNotNull(type, completed, apiaryId, hiveId).size

    fun matches(entry: Entry, data: Journal): Boolean {
        if (apiaryId != null && data.hiveById[entry.hiveId]?.apiaryId != apiaryId) return false
        if (hiveId != null && entry.hiveId != hiveId) return false
        // У осмотров и фактических откачек нет статуса выполнения.
        if (completed != null && (entry as? Event)?.completed != completed) return false
        return type == null || type == when (entry) {
            is Inspection -> INSPECTION
            is Harvest -> HARVEST
            is Event -> entry.workType ?: NO_TYPE
        }
    }
}

@Composable
internal fun ApiaryFilter(data: Journal, selected: Long?, change: (Long?) -> Unit) {
    val current = data.apiaryById[selected]
    Choice(current?.let { "Пасека · ${it.name}" } ?: "Все пасеки",
        listOf(null) + data.apiaries, { it?.name ?: "Все пасеки" }) { change(it?.id) }
}
