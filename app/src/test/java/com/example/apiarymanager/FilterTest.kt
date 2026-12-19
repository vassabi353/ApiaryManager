package com.example.apiarymanager

import com.example.apiarymanager.data.*
import com.example.apiarymanager.ui.*
import org.junit.Assert.*
import org.junit.Test

class FilterTest {
    private val data = Journal(
        listOf(Apiary("Лес", "Север", 1), Apiary("Луг", "Юг", 2)),
        listOf(Hive(1, "10", "Рута", 12, 1), Hive(1, "2", "Рута", 12, 2),
            Hive(2, "2", "Рута", 12, 3), Hive(1, "4", "Рута", 12, 4)),
        listOf(Inspection(1, 1, 9, ""), Inspection(1, 2, 5, "")),
        listOf(Event(1, 3, "А", false, "", workType = "Подкормка"),
            Event(1, 4, "Б", true, "", workType = "Подкормка"),
            Event(2, 4, "В", false, "", workType = "Подкормка"),
            Event(3, 5, "Г", false, "", workType = "Подкормка"),
            Event(1, 6, "Д", false, "", workType = "Обработка"),
            Event(1, 7, "Е", false, "")),
        listOf(Harvest(1, 2, 500, ""), Harvest(1, 3, 600, ""), Harvest(2, 2, 700, ""),
            Harvest(3, 2, 9000, "")),
        listOf(BeeFamily(1, 10), BeeFamily(2, 7)),
    )

    @Test
    fun apiaryAffectsTotalsScaleAndBothRankings() {
        fun numbers(order: HiveOrder) = data.statistics(1, order).hives.map { it.number }
        assertEquals(listOf("2", "4", "10"), numbers(HiveOrder.NUMBER))
        assertEquals(listOf("10", "2", "4"), numbers(HiveOrder.HONEY))
        assertEquals(listOf("2", "10", "4"), numbers(HiveOrder.STRENGTH))
        val stats = data.statistics(1, HiveOrder.HONEY)
        assertEquals(1800L, stats.total)
        assertEquals(1100L, stats.maximum)
        assertEquals(10800L, data.statistics(null, HiveOrder.NUMBER).total)
        assertEquals(0L, data.statistics(9, HiveOrder.NUMBER).maximum)
    }

    @Test
    fun filtersCombineAndResetForAllJournalEntries() {
        fun matching(filter: CalendarFilters) = data.history.filter { filter.matches(it, data) }
        val filter = CalendarFilters("Подкормка", false, 1, 1)
        assertEquals(4, filter.count)
        assertEquals(3L, matching(filter).single().day)
        assertEquals(4L, matching(filter.copy(completed = true)).single().day)
        assertTrue(matching(filter.copy(apiaryId = 2)).isEmpty())
        assertEquals(2, matching(filter.copy(hiveId = null)).size)
        assertEquals(4, matching(CalendarFilters(completed = false)).count { it is Event && it.workType != null })
        assertEquals(5, matching(CalendarFilters(completed = false)).size)
        assertEquals(2, matching(CalendarFilters(INSPECTION)).size)
        assertEquals(4, matching(CalendarFilters(HARVEST)).size)
        assertEquals(7L, matching(CalendarFilters(NO_TYPE)).single().day)
        assertEquals(data.history, matching(CalendarFilters()))
    }
}
