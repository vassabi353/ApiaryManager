package com.example.apiarymanager.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.map

/** Связанные строки удаляются самой SQLite в рамках одной операции. */
@Dao
interface JournalDao {
    @Query("SELECT * FROM FileRevision")
    suspend fun revisions(): List<FileRevision>
    @Upsert suspend fun saveRevisions(values: List<FileRevision>)

    @Query("SELECT device FROM FileIdentity WHERE id = 1")
    suspend fun deviceId(): String?
    @Insert suspend fun identify(identity: FileIdentity)

    @Query("""SELECT i.id, i.day, h.number, a.name AS apiary
        FROM Inspection i JOIN Hive h ON h.id=i.hiveId JOIN Apiary a ON a.id=h.apiaryId
        WHERE i.swarmSigns=1 AND i.day BETWEEN :today-13 AND :today
        AND i.id=(SELECT id FROM Inspection WHERE hiveId=i.hiveId AND day<=:today
                  ORDER BY day DESC, id DESC LIMIT 1)""")
    suspend fun swarmRisks(today: Long): List<SwarmRisk>

    @Query("""
        SELECT e.id, e.day, e.title, h.number, a.name AS apiary, e.reminderMinutes
        FROM Event e JOIN Hive h ON h.id = e.hiveId JOIN Apiary a ON a.id = h.apiaryId
        WHERE e.completed = 0 AND e.day >= :today AND e.reminderMinutes IS NOT NULL
        ORDER BY e.day, e.reminderMinutes, e.id
    """)
    suspend fun reminders(today: Long): List<Reminder>

    @Query("SELECT * FROM `Apiary` ORDER BY id ASC")
    suspend fun apiaries(): List<Apiary>
    @Upsert suspend fun save(value: Apiary)
    @Delete suspend fun delete(value: Apiary)

    @Query("SELECT * FROM `Hive` ORDER BY id ASC")
    suspend fun hives(): List<Hive>
    @Insert suspend fun insertHive(value: Hive)
    @Update suspend fun updateHive(value: Hive): Int
    suspend fun save(value: Hive) {
        if (value.id == 0L) insertHive(value) else check(updateHive(value) == 1)
    }
    @Delete suspend fun delete(value: Hive)

    @Query("SELECT frames FROM Hive WHERE id=:id")
    suspend fun frameLimit(id: Long): Int?
    @Query("""SELECT COALESCE(MAX(COALESCE(brood,0)+COALESCE(honey,0)+COALESCE(pollen,0)),0)
        FROM Inspection WHERE hiveId=:id""")
    suspend fun requiredFrames(id: Long): Int
    @Query("SELECT strength FROM BeeFamily WHERE id=:id AND EXISTS (SELECT 1 FROM Inspection WHERE hiveId=BeeFamily.hiveId)")
    suspend fun lockedStrength(id: Long): Int?

    @Query("SELECT * FROM BeeFamily ORDER BY id")
    suspend fun families(): List<BeeFamily>
    @Insert suspend fun addFamily(value: BeeFamily)
    @Update suspend fun updateFamily(value: BeeFamily): Int
    @Delete suspend fun delete(value: BeeFamily)

    @Query("SELECT * FROM `Inspection` ORDER BY id DESC")
    suspend fun inspections(): List<Inspection>
    @Upsert suspend fun save(value: Inspection)
    @Insert suspend fun insertInspection(value: Inspection): Long
    @Update suspend fun updateInspection(value: Inspection): Int
    @Query("SELECT * FROM MediaAttachment ORDER BY rowid")
    suspend fun attachments(): List<MediaAttachment>
    @Query("DELETE FROM MediaAttachment WHERE inspectionId=:id")
    suspend fun clearAttachments(id: Long)
    @Insert suspend fun attach(values: List<MediaAttachment>)
    @Delete suspend fun delete(value: Inspection)

    @Query("SELECT * FROM `Event` ORDER BY id DESC")
    suspend fun events(): List<Event>
    @Upsert suspend fun save(value: Event)
    @Delete suspend fun delete(value: Event)

    @Query("SELECT * FROM `Harvest` ORDER BY id DESC")
    suspend fun harvests(): List<Harvest>
    @Upsert suspend fun save(value: Harvest)
    @Delete suspend fun delete(value: Harvest)
}

@Database(
    entities = [Apiary::class, Hive::class, BeeFamily::class, Inspection::class, Event::class, Harvest::class,
        FileRevision::class, FileIdentity::class, MediaAttachment::class],
    version = 6,
    exportSchema = false,
)
abstract class JournalDatabase : RoomDatabase() {
    abstract fun dao(): JournalDao

    companion object {
        @Volatile private var instance: JournalDatabase? = null

        internal fun migrateReminders(context: Context) = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Event ADD COLUMN reminderMinutes INTEGER")
                val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                if (prefs.getBoolean("reminders", false)) {
                    db.execSQL("UPDATE Event SET reminderMinutes = ? WHERE completed = 0",
                        arrayOf(prefs.getInt("minutes", 540)))
                }
            }
        }

        val expandJournal = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                fun extend(table: String, vararg fields: String) {
                    fields.forEach { db.execSQL("ALTER TABLE $table ADD COLUMN $it") }
                }
                extend("Apiary", "elevation INTEGER", "founded INTEGER")
                extend("Hive", "material TEXT", "condition TEXT", "installed INTEGER")
                extend("Inspection", "queenSeen INTEGER", "brood INTEGER", "honey INTEGER",
                    "pollen INTEGER", "diseases TEXT", "swarmSigns INTEGER", "photoUri TEXT")
                extend("Event", "workType TEXT", "quantity TEXT", "unit TEXT")
                extend("Harvest", "waxGrams INTEGER", "quality TEXT")
                db.execSQL("""CREATE TABLE BeeFamily (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, hiveId INTEGER NOT NULL,
                    strength INTEGER NOT NULL, queenCode TEXT, queenColor TEXT, breed TEXT,
                    queenPresent INTEGER, queenMonths INTEGER, temperament TEXT,
                    FOREIGN KEY(hiveId) REFERENCES Hive(id) ON DELETE CASCADE)""")
                db.execSQL("CREATE UNIQUE INDEX index_BeeFamily_hiveId ON BeeFamily(hiveId)")
                db.execSQL("""INSERT INTO BeeFamily(hiveId, strength)
                    SELECT i.hiveId, i.strength FROM Inspection i WHERE i.id =
                    (SELECT id FROM Inspection WHERE hiveId = i.hiveId ORDER BY day DESC, id DESC LIMIT 1)""")
            }
        }

        // Версия 4 встречается в ранее установленных локальных сборках.
        internal fun fileMigration(from: Int) = object : Migration(from, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (from == 4) db.execSQL("DROP TABLE IF EXISTS SyncState")
                db.execSQL("CREATE TABLE FileIdentity (id INTEGER NOT NULL PRIMARY KEY, device TEXT NOT NULL)")
                db.execSQL("""CREATE TABLE FileRevision (recordKey TEXT NOT NULL PRIMARY KEY,
                    localId INTEGER, stamp TEXT NOT NULL, body TEXT)""")
            }
        }

        val addMedia = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE MediaAttachment (
                    fileName TEXT NOT NULL PRIMARY KEY, inspectionId INTEGER NOT NULL,
                    kind TEXT NOT NULL, category TEXT, durationMs INTEGER NOT NULL,
                    FOREIGN KEY(inspectionId) REFERENCES Inspection(id) ON DELETE CASCADE)""")
                db.execSQL("CREATE INDEX index_MediaAttachment_inspectionId ON MediaAttachment(inspectionId)")
            }
        }

        fun open(context: Context): JournalDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, JournalDatabase::class.java, "journal.db")
                .addMigrations(migrateReminders(context.applicationContext), expandJournal,
                    fileMigration(3), fileMigration(4), addMedia)
                .build().also { instance = it }
        }
    }
}

/** Читает все таблицы в одной транзакции, чтобы экран не увидел половину каскадного удаления. */
class JournalRepository(
    private val database: JournalDatabase,
    private val legacyFormat: String,
    private val files: MediaFiles? = null,
) {
    private val dao = database.dao()
    val journal = database.invalidationTracker.createFlow("Apiary", "Hive", "BeeFamily", "Inspection", "Event", "Harvest", "MediaAttachment")
        .map { snapshot() }

    suspend fun snapshot() = database.withTransaction {
        Journal(dao.apiaries(), dao.hives(), dao.inspections(), dao.events(), dao.harvests(), dao.families(), dao.attachments())
    }

    suspend fun write(record: Record, delete: Boolean, draft: MediaDraft? = null) {
        val moved = mutableListOf<java.io.File>()
        try {
            database.withTransaction {
                saveRecord(record, delete, draft, moved)
            }
        } catch (error: Throwable) {
            // Отмена корутины может совпасть с уже состоявшимся COMMIT.
            if (moved.isNotEmpty()) kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.IO) {
                val kept = dao.attachments().map { it.fileName }.toSet()
                moved.filter { it.name !in kept }.forEach { requireNotNull(files).rollback(it) }
            }
            throw error
        }
        if (draft != null) files?.discard(draft.folder)
        if (draft != null || delete) files?.prune(database)
    }

    private suspend fun saveRecord(record: Record, delete: Boolean, draft: MediaDraft?, moved: MutableList<java.io.File>) {
        if (!delete) when (record) {
            is Apiary -> require(validLocation(record.location))
            is Hive -> require(record.frames in 1..999 && record.frames >= dao.requiredFrames(record.id))
            is Inspection -> require(record.strength in 1..10 &&
                validFrames(requireNotNull(dao.frameLimit(record.hiveId)), record.brood, record.honey, record.pollen))
            is BeeFamily -> require(record.strength in 1..10)
            is Event -> {
                require(record.id != 0L || Work.find(record.workType) != null)
                require(!record.hasExpiredReminder())
            }
            is Harvest -> require(record.grams > 0)
        }
        when (record) {
            is Apiary -> if (delete) dao.delete(record) else dao.save(record)
            is Hive -> if (delete) dao.delete(record) else dao.save(record)
            is BeeFamily -> when {
                delete -> dao.delete(record)
                record.id == 0L -> dao.addFamily(record.normalized())
                else -> check(dao.updateFamily(record.normalized().copy(
                    strength = dao.lockedStrength(record.id) ?: record.strength)) == 1)
            }
            is Inspection -> if (delete) dao.delete(record) else {
                val id = if (record.id == 0L) dao.insertInspection(record) else {
                    check(dao.updateInspection(record) == 1)
                    record.id
                }
                if (draft != null) {
                    val store = requireNotNull(files)
                    for (item in draft.items) {
                        if (item.inspectionId == 0L) moved += store.promote(draft.folder, item)
                        else require(item.inspectionId == id)
                    }
                    dao.clearAttachments(id)
                    dao.attach(draft.items.map { it.copy(inspectionId = id) })
                }
            }
            is Event -> if (delete) dao.delete(record) else dao.save(record.compatibleFields(legacyFormat).normalized())
            is Harvest -> if (delete) dao.delete(record) else dao.save(record)
        }
    }
}
