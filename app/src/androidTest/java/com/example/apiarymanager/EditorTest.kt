package com.example.apiarymanager

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.core.app.ActivityOptionsCompat
import androidx.test.platform.app.InstrumentationRegistry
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
    fun captureReviewAndCategorizePhoto() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = java.util.UUID.randomUUID().toString()
        val files = MediaFiles(context.filesDir)
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                                             input: I, options: ActivityOptionsCompat?) {
                    check(contract is ActivityResultContracts.TakePicture)
                    context.contentResolver.openOutputStream(input as Uri)!!.use {
                        Bitmap.createBitmap(96, 64, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it)
                    }
                    dispatchResult(requestCode, true)
                }
            }
        }
        var saved: MediaDraft? = null
        try {
            compose.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    RecordEditor(Kind.Inspection, journal, journal.inspections.single(), 1, 1, today, false,
                        onSave = { fail() }, mediaFolder = folder, saveInspection = { _, draft -> saved = draft })
                }
            }
            compose.onNodeWithText("Снять фото").performScrollTo().performClick()
            compose.waitUntil(8000) { compose.onAllNodesWithText("Открыть").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Открыть").performScrollTo().performClick()
            compose.waitUntil(8000) {
                compose.onAllNodesWithContentDescription("Фотография осмотра", useUnmergedTree = true).fetchSemanticsNodes().size >= 2
            }
            compose.onNodeWithText("Закрыть").performClick()
            compose.onNodeWithText("Категория · Другое").performScrollTo().performClick()
            compose.onNodeWithText("Расплод").performClick()
            compose.onNodeWithText("Сохранить").performScrollTo().performClick()
            compose.runOnIdle { assertEquals("Расплод", saved?.items?.single()?.category) }
        } finally { files.discard(folder) }
    }

    @Test
    fun microphoneRefusalDoesNotBlockInspection() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        org.junit.Assume.assumeTrue(context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
            != android.content.pm.PackageManager.PERMISSION_GRANTED)
        var requests = 0
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                                             input: I, options: ActivityOptionsCompat?) {
                    check(contract is ActivityResultContracts.RequestPermission)
                    assertEquals(android.Manifest.permission.RECORD_AUDIO, input)
                    requests++
                    dispatchResult(requestCode, false)
                }
            }
        }
        var saved = false
        val folder = java.util.UUID.randomUUID().toString()
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                RecordEditor(Kind.Inspection, journal, journal.inspections.single(), 1, 1, today, false,
                    onSave = { fail() }, mediaFolder = folder,
                    saveInspection = { _, draft -> saved = draft.items.isEmpty() })
            }
        }
        compose.runOnIdle { assertEquals(0, requests) }
        compose.onNodeWithText(context.getString(R.string.record_audio)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.microphone_denied)).assertExists()
        compose.onNodeWithText(context.getString(R.string.save)).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, requests)
            assertTrue(saved)
        }
    }

    @Test
    fun expiredTimeBlocksSaveUntilDisabled() {
        val event = Event(1, today - 1, "Уход", false, "", 1, 567, "Другое")
        var saved: Event? = null
        compose.setContent {
            RecordEditor(Kind.Event, journal, event, 1, 1, today, false, mediaFolder = "", saveInspection = { _, _ -> fail() },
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
            RecordEditor(Kind.Family, journal, family, 1, 1, today, false, mediaFolder = "", saveInspection = { _, _ -> fail() }, onSave = { saved = it as BeeFamily })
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
