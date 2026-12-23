package com.example.apiarymanager

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.example.apiarymanager.data.*
import com.example.apiarymanager.reminders.ReminderSettings
import com.example.apiarymanager.reminders.Reminders
import com.example.apiarymanager.reminders.trigger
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
        assertEquals("18 декабря 2026", InstrumentationRegistry.getInstrumentation().targetContext.formatDate(forecast.days.single().date.toEpochDay()))
        assertTrue(WeatherRepository { JSONObject() }.forecast("Неизвестно") is Weather.Error)
        assertNull(coordinates("91, 45"))
    }

    @Test
    fun offlineForecastIsRecoverable() = runBlocking {
        var online = false
        val repository = WeatherRepository {
            if (!online) throw java.net.UnknownHostException()
            JSONObject("""{"daily":{"time":["2026-12-18"],"temperature_2m_min":[-3],"temperature_2m_max":[2]}}""")
        }
        assertEquals(Weather.Error(R.string.weather_offline), repository.forecast("55, 37"))
        online = true
        assertTrue(repository.forecast("55, 37") is Weather.Forecast)
    }

    @Test
    fun migrationKeepsPreviousReminderTimeForPendingEvents() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val reminders = Reminders(context)
        val previous = reminders.settings()
        val legacy = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val previousMinutes = legacy.getInt("minutes", -1)
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE Event (id INTEGER PRIMARY KEY, completed INTEGER NOT NULL)")
                    db.execSQL("INSERT INTO Event VALUES (1, 0), (2, 1)")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        try {
            legacy.edit().putInt("minutes", 485).apply()
            reminders.configure(ReminderSettings(true))
            FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
                val db = helper.writableDatabase
                JournalDatabase.migrateReminders(context).migrate(db)
                db.query("SELECT reminderMinutes FROM Event ORDER BY id").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(485, it.getInt(0))
                    assertTrue(it.moveToNext())
                    assertTrue(it.isNull(0))
                }
            }
        } finally {
            legacy.edit().apply {
                if (previousMinutes == -1) remove("minutes") else putInt("minutes", previousMinutes)
            }.apply()
            reminders.configure(previous)
        }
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
            val options = ReminderSettings(true)
            reminders.configure(options)
            dao.save(Hive(apiary.id, "1", "Рута", 12))
            val hive = dao.hives().single { it.apiaryId == apiary.id }
            val summer = LocalDate.of(2030, 6, 8)
            val zoneForSeason = ZoneId.systemDefault()
            suspend fun checkSeason(date: LocalDate, prefix: String, expected: Boolean, hour: Int = 9) {
                val clock = Clock.fixed(date.atTime(hour, 0).atZone(zoneForSeason).toInstant(), zoneForSeason)
                reminders.refresh(clock = clock)
                withTimeout(5000) {
                    while (manager.activeNotifications.any { it.tag?.startsWith(prefix) == true } != expected) delay(50)
                }
            }
            dao.save(Inspection(hive.id, summer.toEpochDay(), 7, "", swarmSigns = true))
            checkSeason(summer, "swarm-", false, 8)
            checkSeason(summer, "swarm-", true)
            dao.save(Inspection(hive.id, summer.plusDays(1).toEpochDay(), 7, "", swarmSigns = false))
            checkSeason(summer.plusDays(1), "swarm-", false)
            val afternoon = summer.plusDays(2)
            dao.save(Inspection(hive.id, afternoon.toEpochDay(), 7, "", swarmSigns = true))
            checkSeason(afternoon, "swarm-", false, 14)
            checkSeason(afternoon.plusDays(1), "swarm-", false, 8)
            checkSeason(afternoon.plusDays(1), "swarm-", true)
            checkSeason(LocalDate.of(2030, 9, 1), "winter-", false, 8)
            checkSeason(LocalDate.of(2030, 9, 1), "winter-", true)
            reminders.configure(options.copy(winter = false))
            checkSeason(LocalDate.of(2030, 9, 1), "winter-", false)
            reminders.configure(options)
            val tomorrow = LocalDate.now().plusDays(1).toEpochDay()
            dao.save(Event(hive.id, tomorrow, "Осмотр", false, "", reminderMinutes = 750))
            val event = dao.events().single { it.hiveId == hive.id }
            val zone = ZoneId.systemDefault()
            reminders.refresh()
            assertEquals(trigger(tomorrow, 750, zone), prefs.getLong("scheduled_time", -1))
            dao.save(Event(hive.id, tomorrow, "Без напоминания", false, ""))
            val moved = event.copy(day = tomorrow + 1, title = "Подкормка")
            dao.save(moved)
            reminders.refresh()
            val trigger = trigger(moved.day, 750, zone)
            assertEquals(trigger, prefs.getLong("scheduled_time", -1))
            dao.save(Event(hive.id, moved.day, "Вечер", false, "", reminderMinutes = 990))
            val later = dao.events().single { it.hiveId == hive.id && it.title == "Вечер" }
            reminders.refresh()
            reminders.refresh(clock = Clock.fixed(Instant.ofEpochMilli(trigger + 1000), zone))
            assertEquals(trigger(moved.day, 990, zone), prefs.getLong("scheduled_time", -1))
            withTimeout(5000) {
                while (manager.activeNotifications.none { it.tag == event.id.toString() }) delay(50)
            }
            assertFalse(manager.activeNotifications.any { it.tag == later.id.toString() })
            dao.save(later.copy(reminderMinutes = null))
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
