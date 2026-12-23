package com.example.apiarymanager

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.apiarymanager.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FileSyncTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun database() = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java).build()
    private fun decode(text: String) = JournalFile.read(text.byteInputStream(), context.getString(R.string.legacy_quantity))
    private suspend fun FileSync.receive(text: String) = apply(preview(decode(text)))

    private suspend fun seed(dao: JournalDao) {
        dao.save(Apiary("Север", "Лес", 1, 120, 10))
        dao.insertHive(Hive(1, "7", "Рута", 12, 1, "Дерево", "Хорошее", 11))
        dao.addFamily(BeeFamily(1, 8, queenPresent = true, queenMonths = 4))
        dao.save(Inspection(1, 12, 8, "Запись\nс кавычками \"7\"", brood = 3, swarmSigns = true))
        dao.save(Event(1, 14, "Обработка", false, "", reminderMinutes = 617,
            workType = "Обработка", quantity = "12", unit = "мл"))
        dao.save(Harvest(1, 15, 1234, "", waxGrams = 75, quality = "Первый сорт"))
    }

    @Test
    fun upgradeInstalledVersionAndReopen() = runBlocking {
        val file = "upgrade-${java.util.UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, JournalDatabase::class.java, file)
            .addMigrations(JournalDatabase.fileMigration(4), JournalDatabase.addMedia).build()
        try {
            val before = open()
            seed(before.dao())
            val original = JournalRepository(before, context.getString(R.string.legacy_quantity)).snapshot()
            before.close()
            // Версия 4 имела те же шесть пользовательских таблиц.
            context.openOrCreateDatabase(file, 0, null).use {
                it.execSQL("DROP TABLE MediaAttachment")
                it.execSQL("DROP TABLE FileIdentity")
                it.execSQL("DROP TABLE FileRevision")
                it.execSQL("CREATE TABLE SyncState (id INTEGER PRIMARY KEY)")
                it.version = 4
            }
            val upgraded = open()
            assertEquals(original, JournalRepository(upgraded, context.getString(R.string.legacy_quantity)).snapshot())
            val exported = FileSync(upgraded, context.getString(R.string.legacy_quantity)).export()
            upgraded.close()
            val reopened = open()
            try {
                assertEquals(Changes(0, 0, 0), FileSync(reopened, context.getString(R.string.legacy_quantity)).receive(exported))
                assertEquals(original, JournalRepository(reopened, context.getString(R.string.legacy_quantity)).snapshot())
            } finally { reopened.close() }
        } finally { context.deleteDatabase(file) }
    }

    @Test
    fun roundTripAllRecordsAndDeletions() = runBlocking {
        val a = database()
        val b = database()
        try {
            val left = a.dao()
            val right = b.dao()
            val first = FileSync(a, context.getString(R.string.legacy_quantity))
            val second = FileSync(b, context.getString(R.string.legacy_quantity))
            seed(left)
            right.save(Apiary("Юг", "Поле", 1))
            right.insertHive(Hive(1, "7", "Дадан", 10, 1))
            val original = first.export()
            val preview = second.preview(decode(original))
            assertEquals(6, preview.changes.added)
            assertEquals(1, right.hives().size)
            assertTrue(right.revisions().isEmpty())
            second.apply(preview)
            assertEquals(Changes(0, 0, 0), second.receive(original))
            val hive = right.hives().single { it.apiaryId != 1L }
            assertEquals("Север", right.apiaries().single { it.id == hive.apiaryId }.name)
            assertEquals(hive.id, right.families().single().hiveId)
            assertEquals(4, right.families().single().queenMonths)
            assertEquals(617, right.events().single().reminderMinutes)
            assertEquals(75L, right.harvests().single().waxGrams)
            assertTrue(JournalRepository(b, context.getString(R.string.legacy_quantity)).snapshot().history.all { it.hiveId == hive.id })
            assertEquals(left.inspections().single().notes, right.inspections().single().notes)

            right.save(right.inspections().single().copy(notes = "Изменено"))
            left.save(left.events().single().copy(completed = true))
            first.receive(second.export())
            second.receive(first.export())
            assertEquals("Изменено", left.inspections().single().notes)
            assertTrue(right.events().single().completed)
            assertEquals(2, left.hives().size)
            left.delete(left.hives().single { it.apiaryId == 1L })
            left.insertHive(Hive(1, "7", "Рута", 11))
            val changed = first.export()
            assertEquals(Changes(1, 0, 5), second.receive(changed))
            assertEquals(Changes(0, 0, 0), second.receive(original))
            assertEquals(11, right.hives().single { it.apiaryId != 1L }.frames)
            assertTrue(right.families().isEmpty())
            assertTrue(right.events().isEmpty())
            assertEquals("Юг", right.apiaries().first().name)
        } finally { a.close(); b.close() }
    }

    @Test
    fun conflictsAndStalePreviews() = runBlocking {
        val a = database()
        val b = database()
        try {
            val first = FileSync(a, context.getString(R.string.legacy_quantity))
            val second = FileSync(b, context.getString(R.string.legacy_quantity))
            seed(a.dao())
            second.receive(first.export())
            val ours = b.dao().inspections().single()
            a.dao().save(a.dao().inspections().single().copy(notes = "Файл"))
            b.dao().save(ours.copy(notes = "Местная"))
            val incoming = decode(first.export())
            val preview = second.preview(incoming)
            assertEquals(1, preview.conflicts)
            assertEquals(1, preview.incomingChanges.updated)
            b.dao().save(ours.copy(notes = "Позже"))
            assertTrue(runCatching { second.apply(preview, true) }.isFailure)
            assertEquals("Позже", b.dao().inspections().single().notes)
            second.apply(second.preview(incoming), false)
            assertEquals(0, second.preview(incoming).conflicts)
            first.receive(second.export())
            assertEquals("Позже", a.dao().inspections().single().notes)
            a.dao().delete(a.dao().inspections().single())
            b.dao().save(ours.copy(notes = "Ещё правка"))
            val deletion = second.preview(decode(first.export()))
            assertEquals(1, deletion.conflicts)
            assertEquals(1, deletion.incomingChanges.deleted)
            second.apply(deletion, true)
            assertTrue(b.dao().inspections().isEmpty())
        } finally { a.close(); b.close() }
    }

    @Test
    fun malformedFilesAndSqlFailureLeaveJournalIntact() = runBlocking {
        val a = database()
        val b = database()
        try {
            seed(a.dao())
            b.dao().save(Apiary("Своя", "Юг", 1))
            val file = FileSync(a, context.getString(R.string.legacy_quantity)).export()
            val original = JournalRepository(b, context.getString(R.string.legacy_quantity)).snapshot()
            val receiver = FileSync(b, context.getString(R.string.legacy_quantity))
            for (bad in listOf("{}", file.take(100), file + "!", file.replace("Север", "Севeр"),
                JSONObject(file).put("version", 99).toString(),
                JSONObject(file).put("records", "bad").toString())) {
                assertTrue(runCatching { receiver.receive(bad) }.isFailure)
                assertEquals(original, JournalRepository(b, context.getString(R.string.legacy_quantity)).snapshot())
            }
            val damaged = decode(file).filterKeys { !it.startsWith("Hive:") }
            assertTrue(runCatching { receiver.receive(JournalFile.encode(damaged)) }.isFailure)
            b.openHelper.writableDatabase.execSQL("""CREATE TRIGGER reject_harvest
                BEFORE INSERT ON Harvest BEGIN SELECT RAISE(ABORT, 'test'); END""")
            assertTrue(runCatching { receiver.receive(file) }.isFailure)
            assertEquals(original, JournalRepository(b, context.getString(R.string.legacy_quantity)).snapshot())
            assertTrue(b.dao().revisions().isEmpty())
            b.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_harvest")
            assertEquals(6, receiver.receive(file).added)
        } finally { a.close(); b.close() }
    }
}
