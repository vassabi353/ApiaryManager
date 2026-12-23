package com.example.apiarymanager

import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import com.example.apiarymanager.data.*
import com.example.apiarymanager.ui.JournalViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

class TransferScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) {
        compose.waitUntil(15000) {
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun fileConfirmationAndCancellation() {
        val context = compose.activity.application
        val dao = JournalDatabase.open(context).dao()
        val name = "Импорт-${UUID.randomUUID()}"
        val file = File.createTempFile("journal", ".json", context.cacheDir)
        val uri = Uri.fromFile(file)
        val source = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java).build()
        try {
            runBlocking {
                source.dao().save(Apiary(name, "Север"))
                file.writeText(FileSync(source, context.getString(R.string.legacy_quantity)).export())
            }
            waitFor("Настройки")
            compose.onNodeWithText("Настройки").performClick()
            waitFor("Синхронизация данных")
            compose.onNodeWithText("Экспорт данных").assertIsEnabled()
            compose.onNodeWithText("Импорт данных").assertIsEnabled()
            val model = compose.runOnIdle { ViewModelProvider(compose.activity)[JournalViewModel::class.java] }
            compose.runOnIdle { model.inspectFile(uri) }
            waitFor("Импортировать данные?")
            compose.onNodeWithText("Отмена").performClick()
            waitFor("Импорт отменён")
            assertFalse(runBlocking { dao.apiaries().any { it.name == name } })
            compose.runOnIdle { model.inspectFile(uri) }
            waitFor("Импортировать данные?")
            compose.onNodeWithText("Импортировать").performClick()
            waitFor("Импорт завершён")
            assertTrue(runBlocking { dao.apiaries().any { it.name == name } })
            compose.runOnIdle { model.export(uri) }
            waitFor("Журнал сохранён")
            val result = file.inputStream().use { JournalFile.read(it, context.getString(R.string.legacy_quantity)) }
            assertTrue(result.live().values.any { it.contains(name) })
        } finally {
            source.close()
            file.delete()
            runBlocking { dao.apiaries().find { it.name == name }?.let { dao.delete(it) } }
        }
    }
}
