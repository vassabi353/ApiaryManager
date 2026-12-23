package com.example.apiarymanager

import com.example.apiarymanager.data.*
import com.example.apiarymanager.ui.kilograms
import com.example.apiarymanager.ui.parseGrams
import org.junit.Assert.*
import org.junit.Test

class StatisticsTest {
    @Test
    fun pastRemindersBlockOnlyUnfinishedEvents() {
        val now = java.time.LocalDateTime.of(2026, 12, 18, 9, 0)
        val event = Event(1, now.toLocalDate().toEpochDay(), "План", false, "", reminderMinutes = 540)
        assertTrue(event.hasExpiredReminder(now))
        assertTrue(event.copy(reminderMinutes = 539).hasExpiredReminder(now))
        assertFalse(event.copy(reminderMinutes = 541).hasExpiredReminder(now))
        assertFalse(event.copy(completed = true).hasExpiredReminder(now))
        assertFalse(event.copy(reminderMinutes = null).hasExpiredReminder(now))
        assertFalse(event.copy(day = event.day + 1).hasExpiredReminder(now))
    }

    @Test
    fun validateCoordinatesAndFrames() {
        listOf("91, 45", "-90.01 10", "0;181", "55,,37", "55.1", "12, 34, 56", "NaN, 30").forEach {
            assertFalse(it, validLocation(it))
        }
        listOf("55.75, 37.62", "-90;180", "+90 -180", "Москва, ул. Садовая, 7").forEach {
            assertTrue(it, validLocation(it))
        }
        assertFalse(validFrames(10, -1, null, null))
        assertFalse(validFrames(10, 4, 5, 2))
        assertTrue(validFrames(10, 6, null, 4))
    }

    @Test
    fun familyAndEventRules() {
        val family = BeeFamily(1, 8, queenCode = "A", queenColor = "Белый", queenMonths = 12, breed = "Карника")
        for (present in listOf(null, false, true)) {
            val saved = family.copy(queenPresent = present).normalized()
            assertEquals(present == true, saved.queenCode != null)
            assertEquals(present == true, saved.queenColor != null)
            assertEquals(present == true, saved.queenMonths != null)
            assertEquals("Карника", saved.breed)
        }
        for (work in Work.entries) {
            val event = Event(1, 10, work.stored, false, "", workType = work.stored, quantity = "1,5").normalized()
            assertEquals(work.unit, event.unit)
            assertEquals(if (work.unit == null) null else "1,5", event.quantity)
        }
    }

    @Test
    fun emptyJournalAndZeroWeight() {
        val journal = Journal(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        assertTrue(journal.strengths.isEmpty())
        assertEquals("0", kilograms(journal.totals.values.sum()))
        assertNull(parseGrams("0"))
        assertNull(parseGrams("-1"))
        assertNull(parseGrams("1.2345"))
    }

    @Test
    fun totalsAndStrengthAreGroupedByHiveAndOrderedByDate() {
        val journal = Journal(
            emptyList(), emptyList(),
            listOf(Inspection(1, 21, 6, "", 1), Inspection(1, 19, 5, "", 3), Inspection(1, 21, 8, "", 2)),
            emptyList(),
            listOf(Harvest(1, 10, 1234, ""), Harvest(2, 10, 400, ""), Harvest(1, 11, 66, "")),
        )
        assertEquals(listOf(8, 6, 5), journal.strengths.getValue(1).map { it.strength })
        assertEquals("1,3", kilograms(journal.totals.getValue(1)))
        assertEquals(1700L, journal.totals.values.sum())
        assertEquals(1234L, parseGrams("1,234"))
        assertEquals(1234L, parseGrams("1.234"))
    }
}
