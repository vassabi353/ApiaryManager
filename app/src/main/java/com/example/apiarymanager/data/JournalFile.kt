package com.example.apiarymanager.data

import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.StringReader
import java.security.MessageDigest

internal data class Revision(val stamp: Map<String, Long>, val body: String?)
internal typealias Versions = Map<String, Revision>

internal fun Versions.live(): Rows = mapNotNull { (key, revision) ->
    revision.body?.let { key to it }
}.toMap()

internal fun Versions.checked(): Versions {
    val clean = live().checkedJournal()
    return mapValues { (key, revision) -> revision.copy(body = clean[key]) }
}

/** JSON v1. Пустой массив media зарезервирован для будущей версии. */
internal object JournalFile {
    private const val LIMIT = 8 * 1024 * 1024
    private const val MAX_RECORDS = 30000
    private val uuid = Regex("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")
    private val keyPattern = Regex("[A-Za-z]+:${uuid.pattern}:[1-9][0-9]{0,18}")

    // Контрольная сумма обнаруживает случайное повреждение, подписью не является.
    private fun checksum(records: Versions): String {
        val digest = MessageDigest.getInstance("SHA-256")
        for ((key, record) in records.toSortedMap()) {
            digest.update(JSONArray().put(key).put(JSONObject(record.stamp.toSortedMap()))
                .put(record.body ?: JSONObject.NULL).toString().toByteArray())
        }
        return android.util.Base64.encodeToString(digest.digest(), android.util.Base64.NO_WRAP)
    }

    fun encode(records: Versions): String {
        if (records.size > MAX_RECORDS) throw SyncIssue("В журнале больше 30 000 записей с учётом удалённых.")
        val rows = JSONObject()
        records.forEach { (key, record) ->
            require(record.stamp.size <= 256)
            val data = record.body?.let { raw ->
                val values = JSONArray(raw)
                JSONObject().apply {
                    tables.getValue(table(key)).forEachIndexed { index, field -> put(field, values.get(index)) }
                }
            }
            rows.put(key, JSONObject().put("revision", JSONObject(record.stamp))
                .put("data", data ?: JSONObject.NULL))
        }
        val text = JSONObject().put("format", "ApiaryManager").put("version", 1)
            .put("records", rows).put("media", JSONArray()).put("checksum", checksum(records)).toString()
        if (text.toByteArray().size > LIMIT) throw SyncIssue("Размер журнала превышает 8 МБ.")
        return text
    }

    fun read(input: InputStream): Versions {
        val text = input.buffered().use { source ->
            val buffer = ByteArray(8192)
            val bytes = java.io.ByteArrayOutputStream()
            while (true) {
                val n = source.read(buffer)
                if (n < 0) break
                if (bytes.size() + n > LIMIT) throw SyncIssue("Файл больше 8 МБ.")
                bytes.write(buffer, 0, n)
            }
            bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
        }
        return decode(text)
    }

    private fun JsonReader.fields(expected: Set<String>? = null, block: (String) -> Unit) {
        beginObject()
        val seen = hashSetOf<String>()
        while (hasNext()) {
            val name = nextName()
            require(seen.add(name) && (expected == null || name in expected))
            block(name)
        }
        endObject()
        require(expected == null || seen == expected)
    }

    private fun JsonReader.integer(): Long {
        require(peek() == JsonToken.NUMBER)
        return nextString().toLong()
    }

    private fun JsonReader.string(): String {
        require(peek() == JsonToken.STRING)
        return nextString()
    }

    private fun JsonReader.record(key: String): Revision {
        val stamp = mutableMapOf<String, Long>()
        var raw: String? = null
        fields(setOf("revision", "data")) { part ->
            if (part == "revision") {
                fields { device ->
                    require(uuid.matches(device) && stamp.size < 256)
                    stamp[device] = integer().also { require(it in 1..9007199254740991L) }
                }
            } else if (peek() == JsonToken.NULL) {
                nextNull()
            } else {
                val names = tables.getValue(table(key))
                val values = JSONArray()
                fields(names.toSet()) { field ->
                    val value: Any = when (peek()) {
                        JsonToken.NULL -> { nextNull(); JSONObject.NULL }
                        JsonToken.STRING -> string()
                        JsonToken.NUMBER -> integer().also { require(it in Int.MIN_VALUE..Int.MAX_VALUE) }.toInt()
                        else -> throw SyncIssue("Неверное значение поля $field.")
                    }
                    values.put(names.indexOf(field), value)
                }
                raw = values.toString()
            }
        }
        require(stamp.isNotEmpty())
        return Revision(stamp, raw)
    }

    private fun decode(text: String): Versions {
        val rows = linkedMapOf<String, Revision>()
        var expected = ""
        JsonReader(StringReader(text)).use { reader ->
            reader.fields(setOf("format", "version", "records", "media", "checksum")) { field ->
                when (field) {
                    "format" -> require(reader.string() == "ApiaryManager")
                    "version" -> if (reader.integer() != 1L) throw SyncIssue("Эта версия файла не поддерживается.")
                    "checksum" -> expected = reader.string()
                    "media" -> { reader.beginArray(); reader.endArray() }
                    "records" -> reader.fields { key ->
                        require(rows.size < MAX_RECORDS && keyPattern.matches(key) && table(key) in tables)
                        rows[key] = reader.record(key)
                    }
                }
            }
            require(reader.peek() == JsonToken.END_DOCUMENT)
        }
        if (checksum(rows) != expected) throw SyncIssue("Файл повреждён или изменён. Импорт отменён.")
        return rows.checked()
    }
}
