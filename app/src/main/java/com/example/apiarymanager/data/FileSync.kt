package com.example.apiarymanager.data

import com.example.apiarymanager.R
import androidx.room.withTransaction
import org.json.JSONObject
import java.util.UUID

internal data class Changes(val added: Int, val updated: Int, val deleted: Int)

internal data class ImportPreview(
    val changes: Changes,
    val conflicts: Int,
    val incomingChanges: Changes,
    internal val device: String,
    internal val before: Versions,
    internal val incoming: Versions,
)

private fun Map<String, Long>.covers(other: Map<String, Long>) =
    other.all { (key, count) -> (this[key] ?: 0L) >= count }

private fun Map<String, Long>.advance(device: String) =
    this + (device to ((this[device] ?: 0L) + 1))

private class LocalState(
    val device: String,
    val rows: FileRows,
    saved: List<FileRevision>,
    legacyFormat: String,
) {
    // Даже при каскадном удалении запись остаётся в истории с пустым телом.
    val versions: Versions = buildMap<String, Revision> {
        for (old in saved) {
            val value = rows.rows[old.recordKey]
            val stamp = JSONObject(old.stamp).run { keys().asSequence().associateWith { getLong(it) } }
            put(old.recordKey, Revision(if (value == old.body) stamp else stamp.advance(device), value))
        }
        for ((key, value) in rows.rows) {
            if (key !in this) put(key, Revision(mapOf(device to 1L), value))
        }
    }.checked(legacyFormat)

    // Сравниваем версии по устройствам, а не по времени на телефонах.
    fun combine(incoming: Versions, preferFile: Boolean): Pair<Versions, Int> {
        val result = versions.toMutableMap()
        var conflicts = 0
        for ((key, other) in incoming) {
            val own = versions[key]
            result[key] = when {
                own == null || own == other -> other
                own.stamp == other.stamp -> throw SyncIssue(R.string.sync_inconsistent)
                own.stamp.covers(other.stamp) -> own
                other.stamp.covers(own.stamp) -> other
                else -> {
                    val union = (own.stamp.keys + other.stamp.keys).associateWith {
                        maxOf(own.stamp[it] ?: 0L, other.stamp[it] ?: 0L)
                    }
                    if (own.body == other.body) Revision(union, own.body)
                    else {
                        conflicts++
                        Revision(union.advance(device), if (preferFile) other.body else own.body)
                    }
                }
            }
        }
        return result to conflicts
    }

    fun changes(merged: Versions): Changes {
        val after = merged.live()
        return Changes(after.keys.count { it !in rows.rows },
            after.count { (key, body) -> key in rows.rows && rows.rows[key] != body },
            rows.rows.keys.count { it !in after })
    }
}

internal class FileSync(private val database: JournalDatabase, private val legacyFormat: String) {
    private val dao = database.dao()

    private suspend fun local(fallback: String = UUID.randomUUID().toString()): LocalState {
        val device = dao.deviceId() ?: fallback
        val saved = dao.revisions()
        return LocalState(device, FileRows(database.openHelper.writableDatabase, device, saved), saved, legacyFormat)
    }

    private suspend fun save(local: LocalState, versions: Versions) {
        if (dao.deviceId() == null) dao.identify(FileIdentity(device = local.device))
        val entries = versions.map { (key, value) ->
            FileRevision(key, value.body?.let { local.rows.ids.getLong(key) },
                JSONObject(value.stamp).toString(), value.body)
        }
        dao.saveRevisions(entries)
    }

    suspend fun export(): String = database.withTransaction {
        val local = local()
        val content = JournalFile.encode(local.versions)
        // В базе старые поля остаются нетронутыми до явного импорта.
        save(local, local.versions.mapValues { (key, value) -> value.copy(body = local.rows.rows[key]) })
        content
    }

    // Предпросмотр не записывает данные и не требует повторного чтения файла.
    suspend fun preview(incoming: Versions): ImportPreview = database.withTransaction {
        val local = local()
        val (keep, conflicts) = local.combine(incoming, false)
        val take = if (conflicts == 0) keep else local.combine(incoming, true).first
        if (conflicts == 0) keep.checked(legacyFormat)
        ImportPreview(local.changes(keep), conflicts, local.changes(take), local.device, local.versions, incoming)
    }

    suspend fun apply(preview: ImportPreview, preferFile: Boolean = false): Changes = database.withTransaction {
        val local = local(preview.device)
        if (local.device != preview.device || local.versions != preview.before)
            throw SyncIssue(R.string.sync_stale)
        val merged = local.combine(preview.incoming, preferFile).first.checked(legacyFormat)
        val changes = local.changes(merged)
        local.rows.apply(database.openHelper.writableDatabase, merged.live())
        save(local, merged)
        check(local().versions == merged)
        changes
    }
}
