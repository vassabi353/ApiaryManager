package com.example.apiarymanager.reminders

import android.Manifest
import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.example.apiarymanager.MainActivity
import com.example.apiarymanager.R
import com.example.apiarymanager.data.JournalDatabase
import com.example.apiarymanager.data.Reminder
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

internal data class ReminderSettings(val enabled: Boolean, val minutes: Int,
    val swarm: Boolean = true, val winter: Boolean = true,
)

internal fun trigger(day: Long, minutes: Int, zone: ZoneId): Long =
    LocalDate.ofEpochDay(day).atTime(LocalTime.ofSecondOfDay(minutes * 60L))
        .atZone(zone).toInstant().toEpochMilli()

/** После каждого сигнала выбираем ближайшее оставшееся напоминание. */
internal class Reminders(private val context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val notifications = context.getSystemService(NotificationManager::class.java)!!
    private val alarms = context.getSystemService(AlarmManager::class.java)!!

    companion object {
        private const val CHANNEL = "planned_work"
        private const val ALARM = "com.example.apiarymanager.PLANNED_WORK"
        private const val PENDING = "scheduled_time"
        private const val SEASON = 103
        private const val WORK = 101
        private const val TEST = 102
        private val lock = Mutex()
    }

    init {
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL, "Работы на пасеке", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    fun settings() = ReminderSettings(
        preferences.getBoolean("reminders", false),
        preferences.getInt("minutes", 9 * 60),
        preferences.getBoolean("swarm", true),
        preferences.getBoolean("winter", true),
    )

    fun configure(value: ReminderSettings) {
        preferences.edit {
            putBoolean("reminders", value.enabled)
            putInt("minutes", value.minutes)
            putBoolean("swarm", value.swarm)
            putBoolean("winter", value.winter)
        }
    }

    fun allowed(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED) return false
        if (!notifications.areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 26 ||
            notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun alarmIntent(code: Int = 0) = PendingIntent.getBroadcast(
        context, code, Intent(context, ReminderReceiver::class.java).setAction(ALARM),
        PendingIntent.FLAG_IMMUTABLE,
    )

    /** Сверяет будильник и уже показанные уведомления с Room, включая каскадные удаления. */
    suspend fun refresh(action: String? = null, clock: Clock = Clock.systemDefaultZone()) = lock.withLock {
        val settings = settings()
        val alarm = alarmIntent()
        if (!settings.enabled || !allowed()) {
            alarms.cancel(alarm)
            preferences.edit { remove(PENDING) }
            alarms.cancel(alarmIntent(SEASON))
            notifications.cancelAll()
            return@withLock
        }
        val zone = clock.zone
        val today = LocalDate.now(clock).toEpochDay()
        val dao = JournalDatabase.open(context).dao()
        seasonal(settings, clock, dao)
        val jobs = dao.reminders(today)
        val now = clock.millis()
        val scheduled = preferences.getLong(PENDING, -1)
        val times = jobs.associateWith { trigger(it.day, it.reminderMinutes, zone) }
        val due = times.filter { (job, time) -> job.day == today && time <= now }
        val byTag = due.keys.associateBy { it.id.toString() }
        notifications.activeNotifications.filter { it.id == WORK }.forEach { posted ->
            val item = byTag[posted.tag]
            if (item == null) {
                notifications.cancel(posted.tag, WORK)
            } else if (posted.notification.extras.getString(Notification.EXTRA_TITLE) != item.title ||
                posted.notification.extras.getString(Notification.EXTRA_TEXT) != item.description()) {
                show(item.title, item.description(), posted.tag)
            }
        }
        // Android может отложить неточный будильник. При новом запуске учитываем задержку.
        if (scheduled >= 0 && now >= scheduled && action != Intent.ACTION_TIME_CHANGED) {
            due.forEach { (item, time) ->
                if (time >= scheduled) show(item.title, item.description(), item.id.toString())
            }
        }
        val next = times.values.filter { it > now }.minOrNull()
        if (next == null) {
            alarms.cancel(alarm)
            preferences.edit { remove(PENDING) }
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm)
            preferences.edit { putLong(PENDING, next) }
        }
    }

    private suspend fun seasonal(options: ReminderSettings, clock: Clock,
                                 dao: com.example.apiarymanager.data.JournalDao) {
        val today = LocalDate.now(clock)
        val year = today.year
        val active = mutableSetOf<String>()
        val delivered = preferences.getStringSet("seasonSent", emptySet()).orEmpty()
        val sent = mutableSetOf<String>()
        fun alert(tag: String, title: String, text: String) {
            active.add(tag)
            if (tag in delivered || show(title, text, tag, SEASON)) sent.add(tag)
        }
        val candidates = mutableListOf<Long>()
        if (options.winter && dao.hives().isNotEmpty()) {
            val start = LocalDate.of(year, 9, 1)
            val at = trigger(start.toEpochDay(), options.minutes, clock.zone)
            if (clock.millis() >= at && today.monthValue in 9..11) {
                alert("winter-$year", "Подготовка к зиме", "Запланируйте осеннюю проверку ульев и запасов корма.")
            }
            candidates += if (at > clock.millis()) at else
                trigger(start.plusYears(1).toEpochDay(), options.minutes, clock.zone)
        }
        if (options.swarm) {
            val day = today.toEpochDay()
            val peak = LocalDate.of(year, 5, 1).toEpochDay()
            for (row in dao.swarmRisks(day)) {
                if (today.monthValue in 5..7) {
                    alert("swarm-${row.id}-${row.day}", "Признаки роения",
                        "${row.apiary} · Улей № ${row.number}. Проверьте состояние семьи.")
                    candidates += trigger(minOf(row.day + 14, LocalDate.of(year, 8, 1).toEpochDay()), 0, clock.zone)
                } else if (day < peak && row.day + 14 > peak) {
                    candidates += trigger(peak, options.minutes, clock.zone)
                }
            }
        }
        notifications.activeNotifications.filter { it.id == SEASON && it.tag !in active }
            .forEach { notifications.cancel(it.tag, SEASON) }
        preferences.edit { putStringSet("seasonSent", sent) }
        val next = candidates.minOrNull()
        val alarm = alarmIntent(SEASON)
        if (next == null) alarms.cancel(alarm)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm)
    }

    private fun Reminder.description() = "$apiary · Улей № $number"

    fun test() = settings().enabled && show("Проверка напоминаний", "Уведомления о работах включены", null)

    private fun show(title: String, text: String, tag: String?, id: Int = if (tag == null) TEST else WORK): Boolean {
        if (!allowed()) return false
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_apiaries)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(tag != null)
            .build()
        return try {
            notifications.notify(tag, id, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}

/** Получает сигнал Android даже при закрытом экране приложения. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Reminders(context.applicationContext).refresh(intent.action)
            } catch (error: Exception) {
                Log.e("ReminderReceiver", "Ошибка планирования", error)
            } finally {
                result.finish()
            }
        }
    }
}
