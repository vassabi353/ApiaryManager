package com.example.apiarymanager.ui

import com.example.apiarymanager.R
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import android.content.Context
import androidx.compose.runtime.Composable
import com.example.apiarymanager.data.*

internal enum class HiveOrder(@get:StringRes val titleRes: Int) {
    NUMBER(R.string.order_number), HONEY(R.string.order_honey), STRENGTH(R.string.order_strength)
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

internal const val NO_TYPE = "no_type"
internal const val INSPECTION = "inspection"
internal const val HARVEST = "actual_harvest"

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
    Choice(current?.let { stringResource(R.string.apiary_value, it.name) } ?: stringResource(R.string.all_apiaries),
        listOf(null) + data.apiaries, { it?.name ?: stringResource(R.string.all_apiaries) }) { change(it?.id) }
}

// У типов ульев, как и у работ, коды в Room и JSON не зависят от языка интерфейса.
internal enum class HiveType(val stored: String, @get:StringRes val titleRes: Int) {
    DADAN("Дадан", R.string.hive_dadan), RUTA("Рута", R.string.hive_ruta),
    LOUNGER("Лежак", R.string.hive_lounger), OTHER("Другой", R.string.hive_other)
}

internal fun Context.hiveType(stored: String): String =
    HiveType.entries.find { it.stored == stored }?.let { getString(it.titleRes) } ?: stored

internal fun Context.hiveName(hive: Hive) = getString(R.string.hive_number_title, hive.number)

internal fun Context.hiveLabel(data: Journal, hive: Hive) =
    getString(R.string.hive_and_apiary, hiveName(hive), data.apiaryById[hive.apiaryId]?.name.orEmpty())

internal fun Context.workLabel(value: String): String = when (value) {
    NO_TYPE -> getString(R.string.no_type)
    INSPECTION -> getString(R.string.inspection)
    HARVEST -> getString(R.string.actual_harvest)
    else -> Work.find(value)?.let { getString(it.titleRes) } ?: value
}
