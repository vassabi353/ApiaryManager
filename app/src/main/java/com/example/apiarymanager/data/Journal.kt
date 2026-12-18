package com.example.apiarymanager.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Идентификатор 0 обозначает новую запись до вставки в Room. */
sealed interface Record {
    val id: Long
}

/** Данные ближайших работ с актуальными названиями из трёх таблиц. */
data class Reminder(val id: Long, val day: Long, val title: String, val number: String, val apiary: String)

@Entity
data class Apiary(
    val name: String,
    val location: String,
    @PrimaryKey(autoGenerate = true) override val id: Long = 0,
) : Record

@Entity(
    foreignKeys = [ForeignKey(Apiary::class, ["id"], ["apiaryId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["apiaryId", "number"], unique = true)],
)
data class Hive(
    val apiaryId: Long,
    val number: String,
    val type: String,
    val frames: Int,
    @PrimaryKey(autoGenerate = true) override val id: Long = 0,
) : Record {
    val name get() = "Улей № $number"
}

/** Дата хранится как число дней от 01.01.1970, без часового пояса. */
sealed interface Entry : Record {
    val hiveId: Long
    val day: Long
    val notes: String
}

@Entity(
    foreignKeys = [ForeignKey(Hive::class, ["id"], ["hiveId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("hiveId")],
)
data class Inspection(
    override val hiveId: Long,
    override val day: Long,
    val strength: Int,
    override val notes: String,
    @PrimaryKey(autoGenerate = true) override val id: Long = 0,
) : Entry

@Entity(
    foreignKeys = [ForeignKey(Hive::class, ["id"], ["hiveId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("hiveId")],
)
data class Event(
    override val hiveId: Long,
    override val day: Long,
    val title: String,
    val completed: Boolean,
    override val notes: String,
    @PrimaryKey(autoGenerate = true) override val id: Long = 0,
) : Entry

@Entity(
    foreignKeys = [ForeignKey(Hive::class, ["id"], ["hiveId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("hiveId")],
)
data class Harvest(
    override val hiveId: Long,
    override val day: Long,
    val grams: Long,
    override val notes: String,
    @PrimaryKey(autoGenerate = true) override val id: Long = 0,
) : Entry

/** Согласованный снимок журнала. Сила семьи определяется по двум последним осмотрам. */
data class Journal(
    val apiaries: List<Apiary>,
    val hives: List<Hive>,
    val inspections: List<Inspection>,
    val events: List<Event>,
    val harvests: List<Harvest>,
) {
    val apiaryById = apiaries.associateBy { it.id }
    val hiveById = hives.associateBy { it.id }
    val history = (inspections + events + harvests).sortedByDescending { it.day }
    val strengths = inspections.sortedWith(compareByDescending<Inspection> { it.day }.thenByDescending { it.id })
        .groupBy { it.hiveId }
    val totals = harvests.groupingBy { it.hiveId }.fold(0L) { total, harvest -> total + harvest.grams }

    fun label(hive: Hive) = "${hive.name} · ${apiaryById[hive.apiaryId]?.name.orEmpty()}"
}
