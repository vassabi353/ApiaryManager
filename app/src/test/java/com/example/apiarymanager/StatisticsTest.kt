package com.example.apiarymanager

import com.example.apiarymanager.data.*
import com.example.apiarymanager.ui.kilograms
import com.example.apiarymanager.ui.parseGrams
import org.junit.Assert.*
import org.junit.Test

class StatisticsTest {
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
