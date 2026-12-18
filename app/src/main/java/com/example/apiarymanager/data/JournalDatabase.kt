package com.example.apiarymanager.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.map

/** Связанные строки удаляются самой SQLite в рамках одной операции. */
@Dao
interface JournalDao {
    @Query("""
        SELECT e.id, e.day, e.title, h.number, a.name AS apiary
        FROM Event e JOIN Hive h ON h.id = e.hiveId JOIN Apiary a ON a.id = h.apiaryId
        WHERE e.completed = 0 AND e.day >= :today ORDER BY e.day, e.id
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

    @Query("SELECT * FROM `Inspection` ORDER BY id DESC")
    suspend fun inspections(): List<Inspection>
    @Upsert suspend fun save(value: Inspection)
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
    entities = [Apiary::class, Hive::class, Inspection::class, Event::class, Harvest::class],
    version = 1,
    exportSchema = false,
)
abstract class JournalDatabase : RoomDatabase() {
    abstract fun dao(): JournalDao

    companion object {
        @Volatile private var instance: JournalDatabase? = null

        fun open(context: Context): JournalDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, JournalDatabase::class.java, "journal.db")
                .build().also { instance = it }
        }
    }
}

/** Читает все таблицы в одной транзакции, чтобы экран не увидел половину каскадного удаления. */
class JournalRepository(private val database: JournalDatabase) {
    private val dao = database.dao()
    val journal = database.invalidationTracker.createFlow("Apiary", "Hive", "Inspection", "Event", "Harvest")
        .map { snapshot() }

    suspend fun snapshot() = database.withTransaction {
        Journal(dao.apiaries(), dao.hives(), dao.inspections(), dao.events(), dao.harvests())
    }

    suspend fun write(record: Record, delete: Boolean) {
        when (record) {
            is Apiary -> if (delete) dao.delete(record) else dao.save(record)
            is Hive -> if (delete) dao.delete(record) else dao.save(record)
            is Inspection -> if (delete) dao.delete(record) else dao.save(record)
            is Event -> if (delete) dao.delete(record) else dao.save(record)
            is Harvest -> if (delete) dao.delete(record) else dao.save(record)
        }
    }
}
