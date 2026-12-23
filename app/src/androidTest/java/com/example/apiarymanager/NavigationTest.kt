package com.example.apiarymanager

import androidx.compose.ui.test.*
import com.example.apiarymanager.ui.JournalViewModel
import com.example.apiarymanager.ui.ThemeMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions.swipeUp
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.recyclerview.widget.RecyclerView
import com.example.apiarymanager.data.JournalDatabase
import com.example.apiarymanager.data.Apiary
import com.example.apiarymanager.data.Hive
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.util.UUID

/** Создаёт собственную пасеку и удаляет только её после проверки. */
class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val name = "Лесная " + UUID.randomUUID().toString().take(6)

    private fun waitFor(label: String) {
        compose.waitUntil(10000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(label: String) {
        waitFor(label)
        compose.onNodeWithText(label).performClick()
    }

    private fun fill(label: String, value: String) {
        compose.onNodeWithText(label).performScrollTo().performTextInput(value)
        Espresso.closeSoftKeyboard()
    }

    @After
    fun cleanup() {
        val dao = JournalDatabase.open(compose.activity).dao()
        runBlocking { dao.apiaries().find { it.name == name }?.let { dao.delete(it) } }
    }

    @Test
    fun createHiveAndInspectionWithRecreation() {
        tap("Добавить пасеку")
        fill("Название пасеки", name)
        fill("Местоположение", "Север")
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        tap(name)
        tap("Добавить улей")
        fill("Номер улья", "07")
        fill("Количество рамок", "12")
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        tap("Улей № 07")
        tap("Добавить осмотр")
        tap("Оценить силу семьи")
        tap("5 из 10")
        fill("Заметки осмотра", "Проверить рамки")
        compose.activityRule.scenario.recreate()
        waitFor("Проверить рамки")
        compose.onNodeWithText("Медиаматериалы").assertExists()
        compose.onNodeWithText("Улей № 07 · $name").assertExists()
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        waitFor("Осмотр · сила семьи 5 из 10")
        compose.onNodeWithContentDescription("Пчёл в рое · 5 из 10").assertExists()
        compose.onNodeWithContentDescription("Назад").performClick()
        waitFor("Ульи пасеки")
        compose.onNodeWithContentDescription("Назад").performClick()
        waitFor("Список пасек")
    }

    @Test
    fun harvestAndEventUpdateStatisticsAndCalendar() {
        val dao = JournalDatabase.open(compose.activity).dao()
        runBlocking {
            dao.save(Apiary(name, "Запад"))
            val id = dao.apiaries().single { it.name == name }.id
            dao.save(Hive(id, "12", "Рута", 10))
        }
        tap(name)
        tap("Улей № 12")
        tap("Записать откачку")
        fill("Мёд, кг", "2,75")
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        waitFor("Откачка · 2,75 кг")
        tap("Добавить событие")
        compose.onNodeWithText("Сохранить").assertIsNotEnabled()
        tap("Выберите тип работы")
        tap("Обработка")
        fill("Объём препарата, мл", "12")
        tap("Тип работы · Обработка")
        tap("Подкормка")
        compose.onNodeWithText("Масса корма, кг").assertExists()
        compose.onNodeWithText("12").assertDoesNotExist()
        fill("Масса корма, кг", "1,5")
        compose.onNodeWithText("Напомнить в день события").performScrollTo().performClick()
        compose.onNodeWithText("Время напоминания · ", substring = true).assertExists()
        compose.onNodeWithText("Напомнить в день события").performScrollTo().performClick()
        compose.onNodeWithText("Сохранить").performScrollTo().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        waitFor("Запланировано")
        compose.onNodeWithText("Масса корма · 1,5 кг").assertExists()
        compose.onNodeWithContentDescription("Назад").performClick()
        waitFor("Ульи пасеки")
        compose.onNodeWithContentDescription("Назад").performClick()
        tap("Статистика")
        waitFor("Всего собрано 2,75 кг")
        tap("Календарь")
        // В журнале могут быть записи за предыдущие дни. RecyclerView создаёт строки по мере прокрутки.
        val today = java.time.LocalDate.now().dayOfMonth.toString()
        val app = compose.activity.application
        val finish = app.getString(R.string.finish_event)
        tap(today)
        compose.onNodeWithText(today).assertIsSelected()
            .assert(hasContentDescription(app.getString(R.string.day_mixed)))
        if (compose.onAllNodesWithText(finish).fetchSemanticsNodes().isEmpty()) {
            Espresso.onView(isAssignableFrom(RecyclerView::class.java)).perform(swipeUp())
        }
        waitFor(finish)
        compose.onNodeWithText(finish).performSemanticsAction(SemanticsActions.OnClick)
        waitFor(app.getString(R.string.completed))
        compose.onNodeWithText(today).assert(hasContentDescription(app.getString(R.string.day_done)))
    }

    @Test
    fun lightAndDarkThemeSurviveRecreation() {
        val app = compose.activity.application
        fun model() = androidx.lifecycle.ViewModelProvider(compose.activity)[JournalViewModel::class.java]
        val previous = compose.runOnIdle { model().theme.value }
        try {
            for (mode in listOf(ThemeMode.Dark, ThemeMode.Light)) {
                tap(app.getString(R.string.settings))
                compose.onNodeWithText(app.getString(mode.titleRes)).performScrollTo().performClick()
                tap(app.getString(R.string.done))
                compose.activityRule.scenario.recreate()
                waitFor(app.getString(R.string.settings))
                compose.runOnIdle { org.junit.Assert.assertEquals(mode, model().theme.value) }
            }
        } finally {
            compose.runOnIdle { model().chooseTheme(previous) }
        }
    }

    @Test
    fun calendarSelectionAndTabsSurviveRecreation() {
        tap("Календарь")
        compose.onNodeWithContentDescription("Следующий месяц").performClick()
        tap("8")
        tap("Статистика")
        compose.activityRule.scenario.recreate()
        waitFor("Динамика силы семей")
        tap("Календарь")
        waitFor("8")
        compose.onNodeWithText("8").assertIsSelected()
        Espresso.pressBack()
        waitFor("Список пасек")
        tap("Осмотр")
        waitFor("Новый осмотр")
    }
}
