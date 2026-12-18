package com.example.apiarymanager

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.example.apiarymanager.data.*
import com.example.apiarymanager.reminders.ReminderSettings
import com.example.apiarymanager.reminders.Reminders
import com.example.apiarymanager.ui.formatDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class ExternalTest {
    @Test
    fun coordinatesSkipGeocodingAndMissingLocationsProduceAnError() = runBlocking {
        val forecast = WeatherRepository { url ->
            assertTrue(url.startsWith("https://api.open-meteo.com/"))
            JSONObject("""{"daily":{"time":["2026-12-18"],"temperature_2m_min":[-3],"temperature_2m_max":[2]}}""")
        }.forecast("55.75, 37.62") as Weather.Forecast
        assertEquals(-3, forecast.days.single().low)
        assertEquals("18 декабря 2026", formatDate(forecast.days.single().date.toEpochDay()))
        assertTrue(WeatherRepository { JSONObject() }.forecast("Неизвестно") is Weather.Error)
        assertNull(coordinates("91, 45"))
    }

    @Test
    fun remindersFollowDateChangesCompletionAndCascadeDeletion() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val manager = context.getSystemService(NotificationManager::class.java)!!
        val reminders = Reminders(context)
        val previous = reminders.settings()
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val dao = JournalDatabase.open(context).dao()
        val name = UUID.randomUUID().toString()
        dao.save(Apiary(name, "Запад"))
        val apiary = dao.apiaries().single { it.name == name }
        try {
            val options = ReminderSettings(true, 600)
            reminders.configure(options)
            dao.save(Hive(apiary.id, "1", "Рута", 12))
            val hive = dao.hives().single { it.apiaryId == apiary.id }
            val tomorrow = LocalDate.now().plusDays(1).toEpochDay()
            dao.save(Event(hive.id, tomorrow, "Осмотр", false, ""))
            val event = dao.events().single { it.hiveId == hive.id }
            val zone = ZoneId.systemDefault()
            reminders.refresh()
            assertEquals(options.trigger(tomorrow, zone), prefs.getLong("scheduled_time", -1))
            val moved = event.copy(day = tomorrow + 1, title = "Подкормка")
            dao.save(moved)
            reminders.refresh()
            val trigger = options.trigger(moved.day, zone)
            assertEquals(trigger, prefs.getLong("scheduled_time", -1))
            reminders.refresh(clock = Clock.fixed(Instant.ofEpochMilli(trigger + 1000), zone))
            withTimeout(5000) {
                while (manager.activeNotifications.none { it.tag == event.id.toString() }) delay(50)
            }
            dao.save(moved.copy(completed = true))
            reminders.refresh()
            assertFalse(prefs.contains("scheduled_time"))
            withTimeout(5000) {
                while (manager.activeNotifications.any { it.tag == event.id.toString() }) delay(50)
            }
            dao.save(moved)
            reminders.refresh()
            assertTrue(prefs.contains("scheduled_time"))
            dao.delete(hive)
            reminders.refresh()
            assertFalse(prefs.contains("scheduled_time"))
        } finally {
            dao.delete(apiary)
            reminders.configure(previous)
            reminders.refresh()
        }
    }
}
