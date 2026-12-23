package com.example.apiarymanager.data

import androidx.annotation.StringRes
import com.example.apiarymanager.R

// Значения stored и unit — ключи уже сохранённых записей Room и файлов версии 1.
internal enum class Work(
    val stored: String,
    @get:StringRes val titleRes: Int,
    val unit: String? = null,
    @get:StringRes val labelRes: Int = 0,
    @get:StringRes val unitRes: Int = 0,
) {
    FEED("Подкормка", R.string.work_feed, "кг", R.string.feed_weight, R.string.kg),
    TREAT("Обработка", R.string.work_treat, "мл", R.string.dose_volume, R.string.ml),
    EXTRACT("Откачка", R.string.work_extract, "кг", R.string.honey_weight, R.string.kg),
    REPLACE("Замена матки", R.string.work_replace),
    MOVE("Кочёвка", R.string.work_move),
    OTHER("Другое", R.string.other);

    companion object {
        fun find(value: String?) = entries.find { it.stored == value }
    }
}

internal fun validQuantity(value: String) =
    value.matches(Regex("[0-9]{1,6}([.,][0-9]{1,3})?")) && value.any { it in '1'..'9' }

/** Сохраняет старое значение в описании, если перевести единицы без догадок нельзя. */
internal fun Event.compatibleFields(legacyFormat: String): Event {
    val expected = Work.find(workType)?.unit
    if (quantity == null || expected != null && (unit == null || unit == expected)) return this
    val detail = legacyFormat.format(java.util.Locale.ROOT, quantity, unit.orEmpty()).trim()
    return copy(notes = listOf(notes, detail).filter { it.isNotBlank() }.joinToString("\n"),
        quantity = null, unit = null)
}

internal fun Event.normalized(): Event {
    val type = Work.find(workType)
    val amount = quantity?.takeIf { type?.unit != null && it.isNotBlank() }
    require(amount == null || validQuantity(amount))
    return copy(quantity = amount, unit = type?.unit?.takeIf { amount != null })
}

internal fun BeeFamily.normalized() =
    if (queenPresent == true) this else copy(queenCode = null, queenColor = null, queenMonths = null)

internal fun validFrames(limit: Int, vararg counts: Int?): Boolean =
    counts.all { it == null || it in 0..limit } && counts.sumOf { it ?: 0 } <= limit

private val coordinatePair = Regex("""([+-]?\d+(?:\.\d+)?)\s*(?:[,;]|\s)\s*([+-]?\d+(?:\.\d+)?)""")

internal fun coordinates(input: String): Pair<Double, Double>? {
    val (a, b) = coordinatePair.matchEntire(input.trim())?.destructured ?: return null
    val lat = a.toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return null
    val lon = b.toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return null
    return lat to lon
}

internal fun validLocation(value: String): Boolean {
    if (coordinates(value) != null) return true
    val text = value.trim()
    // Сохраняем адреса с номерами домов, но не принимаем неполную пару за город.
    if (!text.any(Char::isLetter)) return false
    if (text.any(Char::isDigit) && Regex("""(?i)[+\-.\d,;\s°NSEW]+""").matches(text)) return false
    return !Regex("""(?i)^[+-]?(?:\d+(?:\.\d+)?|NaN|Infinity)\s*[,;]""").containsMatchIn(text)
}

internal fun Event.hasExpiredReminder(now: java.time.LocalDateTime = java.time.LocalDateTime.now()): Boolean =
    !completed && reminderMinutes != null &&
        !java.time.LocalDate.ofEpochDay(day).atTime(reminderMinutes / 60, reminderMinutes % 60).isAfter(now)
