package com.example.apiarymanager.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/** Фиксированный порядок полей формата 1. Чужие локальные id и URI не переносятся. */
internal val tables = linkedMapOf(
    "Apiary" to "name location elevation founded",
    "Hive" to "apiaryId number type frames material condition installed",
    "BeeFamily" to "hiveId strength queenCode queenColor breed queenPresent queenMonths temperament",
    "Inspection" to "hiveId day strength notes queenSeen brood honey pollen diseases swarmSigns",
    "Event" to "hiveId day title completed notes reminderMinutes workType quantity unit",
    "Harvest" to "hiveId day grams notes waxGrams quality",
).mapValues { it.value.split(" ") }

internal typealias Rows = Map<String, String>
internal fun table(key: String) = key.substringBefore(':')
private fun parent(field: String) = when (field) {
    "apiaryId" -> "Apiary"
    "hiveId" -> "Hive"
    else -> null
}

/** Применяем правила к итоговому снимку. Старый файл можно исправить локально до обмена. */
internal fun Rows.checkedJournal(): Rows {
    validate()
    return mapValues { (key, raw) ->
        val name = table(key)
        val fields = tables.getValue(name)
        val row = JSONArray(raw)
        fun index(field: String) = fields.indexOf(field).also { check(it >= 0) }
        fun int(field: String) = index(field).takeUnless { row.isNull(it) }?.let { row.getInt(it) }
        fun text(field: String) = index(field).takeUnless { row.isNull(it) }?.let { row.getString(it) }
        fun set(field: String, value: String?) { row.put(index(field), value ?: JSONObject.NULL) }

        when (name) {
            "Apiary" -> if (!validLocation(row.getString(index("location"))))
                throw SyncIssue("Проверьте координаты пасеки «${text("name")}».")
            "BeeFamily" -> if (int("queenPresent") != 1) {
                for (field in listOf("queenCode", "queenColor", "queenMonths")) set(field, null)
            }
            "Inspection" -> {
                val hive = JSONArray(getValue(row.getString(index("hiveId"))))
                val limit = hive.getInt(tables.getValue("Hive").indexOf("frames"))
                if (!validFrames(limit, int("brood"), int("honey"), int("pollen")))
                    throw SyncIssue("Количество рамок в осмотре превышает вместимость улья. Проверьте записи.")
            }
            "Event" -> {
                val title = text("workType")
                val work = Work.find(title)
                if (title != null && work == null) throw SyncIssue("Неизвестный тип работы. Проверьте событие.")
                val event = Event(0, 0, "", false, text("notes").orEmpty(), workType = title,
                    quantity = text("quantity"), unit = text("unit")).compatibleFields().normalized()
                if (event.notes.length > 2000) throw SyncIssue("Проверьте описание события «${text("title")}».")
                set("notes", event.notes)
                set("quantity", event.quantity)
                set("unit", event.unit)
            }
        }
        row.toString()
    }
}

private fun Rows.validate() {
    val numbers = mutableSetOf<Pair<String, String>>()
    val families = mutableSetOf<String>()
    for ((key, raw) in this) {
        val fields = tables.getValue(table(key))
        val values = JSONArray(raw)
        require(values.length() == fields.size)
        fields.forEachIndexed { index, field ->
            val value = values.get(index)
            if (value == JSONObject.NULL) {
                require(field !in listOf("name", "location", "number", "type", "frames", "strength",
                    "apiaryId", "hiveId", "day", "notes", "title", "completed", "grams"))
            } else when (field) {
                "apiaryId", "hiveId" -> {
                    require(value is String && table(value) == parent(field))
                    if (value !in this) throw SyncIssue("Конфликт удаления. У одной из записей удалён улей или пасека.")
                    if (table(key) == "BeeFamily" && !families.add(value))
                        throw SyncIssue("Для одного улья созданы две семьи. Согласуйте карточки.")
                }
                "number" -> {
                    require(value is String && value.isNotBlank() && value.length <= 16)
                    if (!numbers.add(values.getString(0) to value.lowercase()))
                        throw SyncIssue("Совпали номера ульев на одной пасеке. Измените номер и повторите.")
                }
                "name", "title", "location", "type" -> require(value is String && value.isNotBlank() && value.length <= 100)
                "frames" -> require(value is Int && value in 1..999)
                "strength" -> require(value is Int && value in 1..10)
                "queenPresent", "queenSeen", "swarmSigns", "completed" -> require(value is Int && value in 0..1)
                "day", "installed", "founded" -> require(value is Int && value in -25567..47846)
                "queenMonths" -> require(value is Int && value in 0..240)
                "elevation" -> require(value is Int && value in -500..9000)
                "brood", "honey", "pollen" -> require(value is Int && value in 0..999)
                "reminderMinutes" -> require(value is Int && value in 0..1439)
                "grams", "waxGrams" -> require(value is Int && value in (if (field == "grams") 1 else 0)..999999999)
                "quantity" -> require(value is String && validQuantity(value))
                "unit" -> require(value == "кг" || value == "мл")
                else -> require(value is String && value.length <= 2000)
            }
        }
    }
}

@Entity
data class FileIdentity(@PrimaryKey val id: Int = 1, val device: String)

@Entity
data class FileRevision(
    @PrimaryKey val recordKey: String,
    val localId: Long?,
    val stamp: String,
    val body: String?,
)

internal class SyncIssue(message: String) : Exception(message)

/** Читаем локальные ключи отдельно от переносимых идентификаторов. */
internal class FileRows(db: SupportSQLiteDatabase, device: String, previous: List<FileRevision>) {
    val ids = JSONObject().apply {
        previous.forEach { if (it.localId != null) put(it.recordKey, it.localId) }
    }
    val rows = linkedMapOf<String, String>()

    init {
        val keys = ids.keys().asSequence().associateBy { table(it) to ids.getLong(it) }.toMutableMap()
        tables.forEach { (name, fields) ->
            db.query("SELECT id, ${fields.joinToString()} FROM $name ORDER BY id").use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val key = keys.getOrPut(name to id) { "$name:$device:$id" }
                    ids.put(key, id)
                    val values = JSONArray()
                    fields.forEachIndexed { i, field ->
                        val ref = parent(field)
                        val column = i + 1
                        when {
                            ref != null -> values.put(keys.getValue(ref to cursor.getLong(column)))
                            cursor.isNull(column) -> values.put(JSONObject.NULL)
                            cursor.getType(column) == Cursor.FIELD_TYPE_INTEGER -> values.put(cursor.getLong(column))
                            else -> values.put(cursor.getString(column))
                        }
                    }
                    rows[key] = values.toString()
                }
            }
        }
    }

    fun apply(db: SupportSQLiteDatabase, merged: Rows) {
        // Удаляем дочерние записи до родителей, переносимые записи обновляем до каскада.
        fun remove(name: String) {
            for (key in rows.keys.filter { table(it) == name && it !in merged }) {
                db.delete(name, "id=?", arrayOf(ids.getLong(key)))
                ids.remove(key)
            }
        }
        tables.keys.drop(2).forEach(::remove)
        // Освободить номера при обмене номерами или создании улья взамен удалённого.
        for ((key, raw) in rows) {
            if (table(key) == "Hive" && raw != merged[key]) {
                db.execSQL("UPDATE Hive SET number=? WHERE id=?", arrayOf<Any>(UUID.randomUUID().toString(), ids.getLong(key)))
            }
        }
        for ((name, fields) in tables) {
            for ((key, raw) in merged) {
                if (table(key) != name || raw == rows[key]) continue
                val values = JSONArray(raw)
                val entry = ContentValues()
                fields.forEachIndexed { i, field ->
                    val value = values.get(i)
                    when {
                        value == JSONObject.NULL -> entry.putNull(field)
                        parent(field) != null -> entry.put(field, ids.getLong(value as String))
                        value is Number -> entry.put(field, value.toLong())
                        else -> entry.put(field, value as String)
                    }
                }
                if (key in rows) {
                    check(db.update(name, SQLiteDatabase.CONFLICT_ABORT, entry, "id=?", arrayOf(ids.getLong(key))) == 1)
                } else {
                    val id = db.insert(name, SQLiteDatabase.CONFLICT_ABORT, entry)
                    check(id > 0)
                    ids.put(key, id)
                }
            }
        }
        remove("Hive")
        remove("Apiary")
    }
}
