package com.example.apiarymanager.data

internal enum class Work(val title: String, val label: String? = null, val unit: String? = null) {
    FEED("Подкормка", "Масса корма", "кг"),
    TREAT("Обработка", "Объём препарата", "мл"),
    EXTRACT("Откачка", "Масса мёда", "кг"),
    REPLACE("Замена матки"),
    MOVE("Кочёвка"),
    OTHER("Другое");

    companion object {
        fun find(title: String?) = entries.find { it.title == title }
    }
}

internal fun validQuantity(value: String) =
    value.matches(Regex("[0-9]{1,6}([.,][0-9]{1,3})?")) && value.any { it in '1'..'9' }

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
