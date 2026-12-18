package com.example.apiarymanager

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.apiarymanager.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class JournalTest {
    @Test
    fun changesSurviveReopeningAndCascadeOnlyWithinOneApiary() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = "test-${UUID.randomUUID()}.db"
        suspend fun withDatabase(block: suspend (JournalDatabase) -> Unit) {
            val database = Room.databaseBuilder(context, JournalDatabase::class.java, file).build()
            try {
                block(database)
            } finally {
                database.close()
            }
        }
        try {
            withDatabase { database ->
                val dao = database.dao()
                dao.save(Apiary("Лес", "Север", 1))
                dao.save(Apiary("Луг", "Юг", 2))
                dao.insertHive(Hive(1, "1", "Дадан", 10, 1))
                dao.insertHive(Hive(2, "1", "Рута", 12, 2))
                dao.save(Inspection(1, 1, 5, "Осмотр", 1))
                dao.save(Event(1, 2, "Работа", false, "", 1))
                dao.save(Harvest(1, 3, 900, "", 1))
                dao.save(dao.apiaries().first().copy(name = "Лесная"))
                dao.save(dao.hives().first().copy(frames = 16))
                dao.save(dao.inspections().single().copy(strength = 8))
                dao.save(dao.events().single().copy(completed = true))
                dao.save(dao.harvests().single().copy(grams = 2500))
            }
            withDatabase { database ->
                val repository = JournalRepository(database)
                val journal = repository.snapshot()
                assertEquals("Лесная", journal.apiaries.first().name)
                assertEquals(16, journal.hives.first().frames)
                assertEquals(8, journal.inspections.single().strength)
                assertTrue(journal.events.single().completed)
                assertEquals(2500L, journal.totals.getValue(1))
                repository.write(journal.apiaries.first(), delete = true)
                val remaining = repository.snapshot()
                assertTrue(remaining.history.isEmpty())
                assertEquals(2L, remaining.hives.single().id)
                repository.write(remaining.hives.single(), delete = true)
                repository.write(remaining.apiaries.single(), delete = true)
                assertTrue(repository.snapshot().apiaries.isEmpty())
            }
        } finally {
            context.deleteDatabase(file)
        }
    }
}
