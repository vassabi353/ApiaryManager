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

internal data class ReminderSettings(
    val enabled: Boolean,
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
        private const val SEASON_MINUTES = 9 * 60
        private const val SEASON = 103
        private const val WORK = 101
        private const val TEST = 102
        private val lock = Mutex()
    }

    init {
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.channel_work), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    fun settings() = ReminderSettings(
        preferences.getBoolean("reminders", false),
        preferences.getBoolean("swarm", true),
        preferences.getBoolean("winter", true),
    )

    fun configure(value: ReminderSettings) {
        preferences.edit {
            putBoolean("reminders", value.enabled)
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
            preferences.edit { remove("seasonWaiting") }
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
        val day = today.toEpochDay()
        val year = today.year
        val now = clock.millis()
        val active = mutableSetOf<String>()
        val delivered = preferences.getStringSet("seasonSent", emptySet()).orEmpty()
        val sent = mutableSetOf<String>()
        val candidates = mutableListOf<Long>()
        val waiting = mutableSetOf<String>()
        val pending = preferences.getStringSet("seasonWaiting", emptySet()).orEmpty()
        fun morning(date: Long) = trigger(date, SEASON_MINUTES, clock.zone)
        fun schedule(tag: String, title: String, text: String, from: Long, endDay: Long) {
            if (day >= endDay) return
            if (tag in delivered) {
                sent.add(tag)
                active.add(tag)
                candidates += morning(endDay)
                return
            }
            // Запись, созданная после 09:00, ждёт следующего утра. Уже назначенный
            // сигнал может опоздать из-за ограничений AlarmManager.
            val planned = pending.firstOrNull { it.startsWith("$tag:") }
                ?.substringAfter(':')?.toLongOrNull()?.takeIf { it in maxOf(day, from) until endDay }
            val dueDay = planned ?: maxOf(from, if (now > morning(day)) day + 1 else day)
            if (dueDay >= endDay) return
            val due = morning(dueDay)
            if (due > now) {
                waiting.add("$tag:$dueDay")
                candidates += due
            } else if (show(title, text, tag, SEASON)) {
                active.add(tag)
                sent.add(tag)
                candidates += morning(endDay)
            }
        }
        if (options.winter && dao.hives().isNotEmpty()) {
            val start = LocalDate.of(year, 9, 1)
            schedule("winter-$year", context.getString(R.string.winter_title),
                context.getString(R.string.winter_body),
                start.toEpochDay(), LocalDate.of(year, 12, 1).toEpochDay())
            schedule("winter-${year + 1}", context.getString(R.string.winter_title),
                context.getString(R.string.winter_body),
                start.plusYears(1).toEpochDay(), LocalDate.of(year + 1, 12, 1).toEpochDay())
        }
        if (options.swarm) {
            val peak = LocalDate.of(year, 5, 1).toEpochDay()
            val end = LocalDate.of(year, 8, 1).toEpochDay()
            for (row in dao.swarmRisks(day)) {
                schedule("swarm-${row.id}-${row.day}", context.getString(R.string.swarm_signs),
                    context.getString(R.string.swarm_body, row.apiary, row.number),
                    maxOf(peak, row.day), minOf(row.day + 14, end))
            }
        }
        notifications.activeNotifications.filter { it.id == SEASON && it.tag !in active }
            .forEach { notifications.cancel(it.tag, SEASON) }
        preferences.edit {
            putStringSet("seasonSent", sent)
            putStringSet("seasonWaiting", waiting)
        }
        val next = candidates.minOrNull()
        val alarm = alarmIntent(SEASON)
        if (next == null) alarms.cancel(alarm)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm)
    }

    private fun Reminder.description() = context.getString(R.string.reminder_location, apiary, number)

    fun test() = settings().enabled && show(context.getString(R.string.test_title), context.getString(R.string.test_body), null)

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
