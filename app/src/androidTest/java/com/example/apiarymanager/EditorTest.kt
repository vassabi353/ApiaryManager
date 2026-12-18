package com.example.apiarymanager

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.apiarymanager.data.*
import com.example.apiarymanager.ui.Kind
import com.example.apiarymanager.ui.RecordEditor
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class EditorTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.now().toEpochDay()
    private val journal = Journal(
        listOf(Apiary("Север", "Москва", 1)), listOf(Hive(1, "7", "Рута", 12, 1)),
        listOf(Inspection(1, today, 8, "", 1)), emptyList(), emptyList(),
    )

    @Test
    fun expiredTimeBlocksSaveUntilDisabled() {
        val event = Event(1, today - 1, "Уход", false, "", 1, 567, "Другое")
        var saved: Event? = null
        compose.setContent {
            RecordEditor(Kind.Event, journal, event, 1, 1, today, false,
                onSave = { saved = it as Event }, notificationsEnabled = true)
        }
        compose.onNodeWithText("Время напоминания · 09:27").assertExists()
        compose.onNodeWithText("Сохранить").assertIsNotEnabled()
        compose.onNodeWithText("Напомнить в день события").performScrollTo().performClick()
        compose.onNodeWithText("Сохранить").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertNotNull(saved)
            assertNull(saved?.reminderMinutes)
        }
    }

    @Test
    fun queenFieldsAndStrengthFollowFamilyState() {
        val family = BeeFamily(1, 4, 1, "A", "Белый", "Карника", true, 12, "Спокойная")
        var saved: BeeFamily? = null
        compose.setContent {
            RecordEditor(Kind.Family, journal, family, 1, 1, today, false, onSave = { saved = it as BeeFamily })
        }
        compose.onNodeWithText("Текущая сила · 8 из 10").assertExists()
        compose.onNodeWithText("Начальная сила", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Идентификатор матки").assertExists()
        compose.onNodeWithText("Наличие матки · Да").performScrollTo().performClick()
        compose.onNodeWithText("Нет").performClick()
        compose.onNodeWithText("Идентификатор матки").assertDoesNotExist()
        compose.onNodeWithText("Цвет матки").assertDoesNotExist()
        compose.onNodeWithText("Возраст матки, мес.").assertDoesNotExist()
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(family.copy(queenPresent = false).normalized(), saved) }
    }
}
