package com.example.apiarymanager.ui

internal data class DemoApiary(val id: String, val name: String, val location: String)

internal data class DemoHive(
    val id: String,
    val apiaryId: String,
    val number: String,
    val type: String,
    val frames: Int,
    val strength: Int,
    val previousStrength: Int,
    val honeyKg: Int,
) {
    val name get() = "Улей № $number"
}

internal val demoApiaries = listOf(
    DemoApiary("forest", "Лесная пасека", "Посёлок Лесной"),
    DemoApiary("meadow", "Луговая пасека", "Деревня Луговая"),
)

internal val demoHives = listOf(
    DemoHive("forest-03", "forest", "03", "Дадан", 12, 8, 6, 18),
    DemoHive("forest-07", "forest", "07", "Рута", 10, 7, 7, 14),
    DemoHive("meadow-01", "meadow", "01", "Лежак", 16, 6, 5, 10),
)

internal data class DemoEvent(
    val hiveId: String,
    val day: Int,
    val title: String,
    val description: String,
    val completed: Boolean = false,
)

internal val demoEvents = listOf(
    DemoEvent("forest-03", 5, "Подкормка", "Корм добавлен", completed = true),
    DemoEvent("forest-07", 8, "Осмотр", "Матка обнаружена", completed = true),
    DemoEvent("forest-03", 12, "Осмотр", "Матка обнаружена, 6 рамок с расплодом", completed = true),
    DemoEvent("meadow-01", 14, "Осмотр", "Матка обнаружена", completed = true),
    DemoEvent("forest-03", 19, "Обработка", "Плановая обработка семьи"),
    DemoEvent("meadow-01", 24, "Откачка мёда", "Проверка медовых рамок перед откачкой"),
)
