package com.example.apiarymanager

import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.apiarymanager.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class MediaTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun uuid() = UUID.randomUUID().toString()

    @Test
    fun migrationPhotosReopenImportAndCascade() = runBlocking {
        val name = uuid()
        val files = MediaFiles(File(context.cacheDir, name))
        fun open() = Room.databaseBuilder(context, JournalDatabase::class.java, name)
            .addMigrations(JournalDatabase.addMedia).build()
        var db = open()
        val remote = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java).build()
        try {
            db.dao().save(Apiary("Юг", "Сочи", 1))
            db.dao().insertHive(Hive(1, "1", "Рута", 12, 1))
            db.dao().save(Inspection(1, 20000, 6, "До обновления"))
            val original = JournalRepository(db, context.getString(R.string.legacy_quantity)).snapshot()
            db.close()
            context.openOrCreateDatabase(name, 0, null).use {
                it.execSQL("DROP TABLE MediaAttachment")
                it.version = 5
            }
            db = open()
            val repo = JournalRepository(db, context.getString(R.string.legacy_quantity), files)
            assertEquals(original, repo.snapshot())
            val folder = uuid()
            val photos = listOf("Матка", "Улей").map { category ->
                val file = files.create(folder, MediaKind.PHOTO)
                val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                file.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
                image.recycle()
                files.inspect(file, MediaKind.PHOTO).copy(category = category)
            }
            val inspection = Inspection(1, 20001, 9, "Сегодня")
            val missing = files.create(folder, MediaKind.PHOTO)
            assertTrue(runCatching { files.inspect(missing, MediaKind.PHOTO) }.isFailure)
            val bad = MediaAttachment(missing.name, 0, MediaKind.PHOTO)
            assertTrue(runCatching { repo.write(inspection, false, MediaDraft(folder, photos + bad)) }.isFailure)
            assertEquals(original, repo.snapshot())
            repo.write(inspection, false, MediaDraft(folder, photos))
            db.close()
            db = open()
            val reopened = JournalRepository(db, context.getString(R.string.legacy_quantity), files)
            val saved = reopened.snapshot()
            val row = saved.inspections.single { it.notes == "Сегодня" }
            val items = saved.mediaByInspection.getValue(row.id)
            assertEquals(photos.map { it.copy(inspectionId = row.id) }.toSet(), items.toSet())
            assertTrue(items.all { files.resolve(it).isFile })
            val local = FileSync(db, context.getString(R.string.legacy_quantity))
            val other = FileSync(remote, context.getString(R.string.legacy_quantity))
            val json = local.export()
            assertFalse(items.any { it.fileName in json })
            other.apply(other.preview(JournalFile.read(json.byteInputStream(), context.getString(R.string.legacy_quantity))))
            val copy = remote.dao().inspections().single { it.notes == "Сегодня" }
            remote.dao().save(copy.copy(notes = "После импорта"))
            local.apply(local.preview(JournalFile.read(other.export().byteInputStream(), context.getString(R.string.legacy_quantity))))
            assertEquals("После импорта", db.dao().inspections().single { it.id == row.id }.notes)
            assertEquals(items, db.dao().attachments())
            val updated = row.copy(notes = "Правка")
            reopened.write(updated, false, MediaDraft(uuid(), listOf(items.last().copy(category = "Расплод"))))
            assertFalse(files.resolve(items.first()).exists())
            assertEquals("Расплод", db.dao().attachments().single().category)
            reopened.write(saved.apiaries.single(), true)
            assertTrue(db.dao().attachments().isEmpty())
            assertFalse(files.resolve(items.last()).exists())
        } finally {
            db.close()
            remote.close()
            context.deleteDatabase(name)
            File(context.cacheDir, name).deleteRecursively()
        }
    }

    @Test
    fun cameraUriPickerCopyCancelAndCorruptFile() = runBlocking {
        val files = MediaFiles(context.filesDir)
        val folder = uuid()
        try {
            val file = files.create(folder, MediaKind.PHOTO)
            val uri = files.captureUri(context, file)
            requireNotNull(context.contentResolver.openOutputStream(uri)).use {
                Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            val copy = files.copy(context, uri, folder, MediaKind.PHOTO)
            assertTrue(files.resolve(copy, folder).readBytes().contentEquals(file.readBytes()))
            file.writeText("Повреждено")
            for (kind in MediaKind.entries) {
                assertTrue(runCatching { files.copy(context, uri, folder, kind) }.isFailure)
            }
            files.discard(folder)
            assertFalse(file.exists())
            assertFalse(files.resolve(copy, folder).exists())
        } finally { files.discard(folder) }
    }
}
