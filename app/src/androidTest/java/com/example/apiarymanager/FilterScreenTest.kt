package com.example.apiarymanager

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.apiarymanager.data.*
import com.example.apiarymanager.ui.CalendarScreen
import com.example.apiarymanager.ui.StatisticsScreen
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class FilterScreenTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.now().toEpochDay()
    private val data = Journal(
        listOf(Apiary("Лес", "Север", 1), Apiary("Луг", "Юг", 2)),
        listOf(Hive(1, "7", "Рута", 12, 1), Hive(2, "7", "Дадан", 10, 2)),
        emptyList(),
        listOf(Event(1, today, "Первая", false, "", 1, workType = "Обработка"),
            Event(2, today, "Вторая", true, "", 2, workType = "Обработка")),
        listOf(Harvest(1, today, 1500, ""), Harvest(2, today, 2000, "")),
    )

    private fun tap(text: String) {
        compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    @Test
    fun apiaryAndOrderApplyToStatistics() {
        compose.setContent { StatisticsScreen(data) }
        compose.onNodeWithText("Всего собрано 3,5 кг").assertExists()
        tap("Все пасеки")
        tap("Лес")
        tap("Сортировка · По номеру")
        tap("По медопродуктивности")
        compose.onNodeWithText("Всего собрано 1,5 кг").assertExists()
        compose.onNodeWithText("Улей № 7 · Луг").assertDoesNotExist()
    }

    @Test
    fun calendarCombinesFiltersAndResetsWithoutLosingMonth() {
        compose.setContent { CalendarScreen(data, {}, {}, {}, {}) }
        tap("Фильтры")
        tap("Все типы")
        tap("Обработка")
        tap("Все статусы")
        tap("Запланированные")
        tap("Все пасеки")
        tap("Лес")
        tap("Все ульи")
        tap("Улей № 7")
        compose.onNodeWithText("Записей · 1").assertExists()
        tap("Скрыть фильтры")
        tap("Фильтры · 4")
        tap("Пасека · Лес")
        tap("Луг")
        compose.onNodeWithText("Все ульи").assertExists()
        compose.onNodeWithText("Записей · 0").assertExists()
        tap("Сбросить фильтры")
        compose.onNodeWithText("Записей · 4").assertExists()
        compose.onNodeWithText("Сбросить фильтры").assertIsNotEnabled()
    }
}
