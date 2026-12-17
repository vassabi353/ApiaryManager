package com.example.apiarymanager

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import org.junit.Rule
import org.junit.Test

/** Проверяет оба пути к осмотру и восстановление экранов при пересоздании Activity. */
class NavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun nestedInspectionSurvivesRecreationAndBackReturnsThroughHiveAndApiary() {
        compose.onNodeWithText("Лесная пасека").performScrollTo().performClick()
        compose.onNodeWithText("Улей № 07").performScrollTo().performClick()
        compose.onNodeWithText("Добавить осмотр").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Проверить рамки")
        Espresso.closeSoftKeyboard()
        compose.activityRule.scenario.recreate()

        compose.onNodeWithText("Новый осмотр").assertIsDisplayed()
        compose.onNodeWithText("Улей № 07").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Проверить рамки").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.onNodeWithText("Улей № 07").assertIsDisplayed()
        compose.onNodeWithText("История осмотров и событий").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Ульи пасеки").assertIsDisplayed()
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.onNodeWithText("Список пасек").assertIsDisplayed()
    }

    @Test
    fun tabsRestoreCalendarFilterAndInspectionDraft() {
        compose.onNodeWithText("Осмотр").performClick()
        compose.onNodeWithText("Готово").assertIsNotEnabled()
        compose.onNodeWithText("Выбрать улей").performScrollTo().performClick()
        compose.onNodeWithText("Улей № 01 · Луговая пасека").performClick()
        compose.onNodeWithText("Календарь").performClick()
        compose.onNodeWithText("19").performScrollTo().performClick()
        compose.onNodeWithText("Статистика").performClick()
        compose.onNodeWithText("Медопродуктивность по ульям").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Динамика силы семей").performScrollTo().assertIsDisplayed()
        compose.activityRule.scenario.recreate()

        compose.onNode(hasText("Статистика") and hasClickAction()).assertIsSelected()
        compose.onNodeWithText("Динамика силы семей").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Календарь").performClick()
        compose.onNodeWithText("События на 19 июня").performScrollTo().assertIsDisplayed()
        Espresso.pressBack()
        compose.onNodeWithText("Список пасек").assertIsDisplayed()
        compose.onNodeWithText("Осмотр").performClick()
        compose.onNodeWithText("Улей № 01").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Готово").performScrollTo().performClick()
        compose.onNodeWithText("Список пасек").assertIsDisplayed()
    }
}
