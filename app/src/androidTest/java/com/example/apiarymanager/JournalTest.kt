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
    fun rulesSurviveWritesAndRecalculateHistory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java).build()
        try {
            val repo = JournalRepository(db, context.getString(R.string.legacy_quantity))
            val dao = db.dao()
            dao.save(Apiary("Лес", "Москва", 1))
            dao.insertHive(Hive(1, "7", "Рута", 10, 1))
            repo.write(BeeFamily(1, 4, queenCode = "Q", queenPresent = true), false)
            val family = dao.families().single()
            assertTrue(runCatching { repo.write(BeeFamily(1, 3), false) }.isFailure)
            assertTrue(runCatching { repo.write(Inspection(1, 10, 7, "", brood = 6, honey = 5), false) }.isFailure)
            repo.write(Inspection(1, 20, 7, "", brood = 6, honey = 4), false)
            repo.write(Inspection(1, 10, 5, ""), false)
            repo.write(family.copy(strength = 2, queenPresent = false, queenMonths = 12), false)
            val saved = dao.families().single()
            assertNull(saved.queenMonths)
            assertNull(saved.queenCode)
            assertEquals(4, saved.strength)
            assertEquals(7, repo.snapshot().currentStrength(1))
            val recent = dao.inspections().single { it.day == 20L }
            repo.write(recent.copy(strength = 9), false)
            assertEquals(9, repo.snapshot().currentStrength(1))
            repo.write(recent, true)
            assertEquals(5, repo.snapshot().currentStrength(1))
            repo.write(dao.inspections().single(), true)
            assertEquals(4, repo.snapshot().currentStrength(1))
            repo.write(Event(1, 20, "Откачка", false, "", workType = "Откачка", quantity = "7"), false)
            assertTrue(repo.snapshot().totals.isEmpty())
            repo.write(Harvest(1, 12, 1500, ""), false)
            val harvest = dao.harvests().single()
            repo.write(harvest.copy(grams = 2000), false)
            assertEquals(2000L, repo.snapshot().totals[1])
            repo.write(harvest, true)
            assertTrue(repo.snapshot().totals.isEmpty())
        } finally { db.close() }
    }

    @Test
    fun upgradeOldJournals() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (version in 1..2) {
            val file = "migration-${UUID.randomUUID()}.db"
            try {
                context.openOrCreateDatabase(file, 0, null).use { old ->
                    old.execSQL("CREATE TABLE IF NOT EXISTS `Apiary` (`name` TEXT NOT NULL, `location` TEXT NOT NULL, `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)")
                    old.execSQL("CREATE TABLE IF NOT EXISTS `Hive` (`apiaryId` INTEGER NOT NULL, `number` TEXT NOT NULL, `type` TEXT NOT NULL, `frames` INTEGER NOT NULL, `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, FOREIGN KEY(`apiaryId`) REFERENCES `Apiary`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                    old.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_Hive_apiaryId_number` ON `Hive` (`apiaryId`, `number`)")
                    old.execSQL("CREATE TABLE IF NOT EXISTS `Inspection` (`hiveId` INTEGER NOT NULL, `day` INTEGER NOT NULL, `strength` INTEGER NOT NULL, `notes` TEXT NOT NULL, `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, FOREIGN KEY(`hiveId`) REFERENCES `Hive`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                    old.execSQL("CREATE INDEX IF NOT EXISTS `index_Inspection_hiveId` ON `Inspection` (`hiveId`)")
                    old.execSQL("CREATE TABLE IF NOT EXISTS `Event` (`hiveId` INTEGER NOT NULL, `day` INTEGER NOT NULL, `title` TEXT NOT NULL, `completed` INTEGER NOT NULL, `notes` TEXT NOT NULL, `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, FOREIGN KEY(`hiveId`) REFERENCES `Hive`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                    old.execSQL("CREATE INDEX IF NOT EXISTS `index_Event_hiveId` ON `Event` (`hiveId`)")
                    old.execSQL("CREATE TABLE IF NOT EXISTS `Harvest` (`hiveId` INTEGER NOT NULL, `day` INTEGER NOT NULL, `grams` INTEGER NOT NULL, `notes` TEXT NOT NULL, `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, FOREIGN KEY(`hiveId`) REFERENCES `Hive`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                    old.execSQL("CREATE INDEX IF NOT EXISTS `index_Harvest_hiveId` ON `Harvest` (`hiveId`)")
                    old.execSQL("INSERT INTO Apiary VALUES ('Лес','Север',4)")
                    old.execSQL("INSERT INTO Hive VALUES (4,'9','Рута',10,7)")
                    old.execSQL("INSERT INTO Inspection VALUES (7,11,8,'Новое',1),(7,10,5,'Старое',2)")
                    old.execSQL("INSERT INTO Event VALUES (7,20,'Осмотр',0,'Заметка',9)")
                    old.execSQL("INSERT INTO Harvest VALUES (7,10,1490,'Мёд',1)")
                    if (version == 2) {
                        old.execSQL("ALTER TABLE Event ADD COLUMN reminderMinutes INTEGER")
                        old.execSQL("UPDATE Event SET reminderMinutes = 473")
                    }
                    old.version = version
                }
                val db = Room.databaseBuilder(context, JournalDatabase::class.java, file)
                    .addMigrations(JournalDatabase.migrateReminders(context), JournalDatabase.expandJournal,
                        JournalDatabase.fileMigration(3), JournalDatabase.addMedia).build()
                try {
                    val journal = JournalRepository(db, context.getString(R.string.legacy_quantity)).snapshot()
                    assertEquals(8, journal.familyByHive.getValue(7).strength)
                    assertEquals(2, journal.inspections.size)
                    assertEquals("Заметка", journal.events.single().notes)
                    if (version == 2) assertEquals(473, journal.events.single().reminderMinutes)
                    assertEquals(1490L, journal.totals.getValue(7))
                } finally { db.close() }
            } finally { context.deleteDatabase(file) }
        }
    }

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
                dao.addFamily(BeeFamily(1, 5, queenCode = "Q1"))
                dao.updateFamily(dao.families().single().copy(queenMonths = 15))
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
                val repository = JournalRepository(database, context.getString(R.string.legacy_quantity))
                val journal = repository.snapshot()
                assertEquals("Лесная", journal.apiaries.first().name)
                assertEquals(15, journal.families.single().queenMonths)
                assertEquals(16, journal.hives.first().frames)
                assertEquals(8, journal.inspections.single().strength)
                assertTrue(journal.events.single().completed)
                assertEquals(2500L, journal.totals.getValue(1))
                repository.write(journal.apiaries.first(), delete = true)
                val remaining = repository.snapshot()
                assertTrue(remaining.families.isEmpty())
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
