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
data class Reminder(val id: Long, val day: Long, val title: String, val number: String, val apiary: String, val reminderMinutes: Int)

@Entity
data class Apiary(
    val name: String,
    val location: String,
    @PrimaryKey(autoGenerate = true) override val id: Long = 0,
    val elevation: Int? = null,
    val founded: Long? = null,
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
    val material: String? = null,
    val condition: String? = null,
    val installed: Long? = null,
) : Record {
    val name get() = "Улей № $number"
}

/** В улье может быть одна текущая семья. История измерений хранится в осмотрах. */
@Entity(
    foreignKeys = [ForeignKey(Hive::class, ["id"], ["hiveId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("hiveId", unique = true)],
)
data class BeeFamily(
    val hiveId: Long,
    /** Начальная оценка, которая остаётся после удаления всех осмотров. */
    val strength: Int,
    @PrimaryKey(autoGenerate = true) override val id: Long = 0,
    val queenCode: String? = null,
    val queenColor: String? = null,
    val breed: String? = null,
    val queenPresent: Boolean? = null,
    val queenMonths: Int? = null,
    val temperament: String? = null,
) : Record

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
    val queenSeen: Boolean? = null,
    val brood: Int? = null,
    val honey: Int? = null,
    val pollen: Int? = null,
    val diseases: String? = null,
    val swarmSigns: Boolean? = null,
    val photoUri: String? = null,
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
    val reminderMinutes: Int? = null,
    val workType: String? = null,
    val quantity: String? = null,
    val unit: String? = null,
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
    val waxGrams: Long? = null,
    val quality: String? = null,
) : Entry

/** Согласованный снимок журнала. Сила семьи определяется по двум последним осмотрам. */
data class Journal(
    val apiaries: List<Apiary>,
    val hives: List<Hive>,
    val inspections: List<Inspection>,
    val events: List<Event>,
    val harvests: List<Harvest>,
    val families: List<BeeFamily> = emptyList(),
    val attachments: List<MediaAttachment> = emptyList(),
) {
    val mediaByInspection = attachments.groupBy { it.inspectionId }
    val familyByHive = families.associateBy { it.hiveId }
    val apiaryById = apiaries.associateBy { it.id }
    val hiveById = hives.associateBy { it.id }
    val history = (inspections + events + harvests).sortedByDescending { it.day }
    val strengths = inspections.sortedWith(compareByDescending<Inspection> { it.day }.thenByDescending { it.id })
        .groupBy { it.hiveId }
    fun currentStrength(hiveId: Long): Int? =
        strengths[hiveId]?.firstOrNull()?.strength ?: familyByHive[hiveId]?.strength

    val totals = harvests.groupingBy { it.hiveId }.fold(0L) { total, harvest -> total + harvest.grams }

    fun label(hive: Hive) = "${hive.name} · ${apiaryById[hive.apiaryId]?.name.orEmpty()}"
}

data class SwarmRisk(val id: Long, val day: Long, val number: String, val apiary: String)
