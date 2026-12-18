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

internal data class ReminderSettings(val enabled: Boolean, val minutes: Int) {
    val time: LocalTime get() = LocalTime.of(minutes / 60, minutes % 60)

    fun trigger(day: Long, zone: ZoneId): Long =
        LocalDate.ofEpochDay(day).atTime(time).atZone(zone).toInstant().toEpochMilli()
}

/** Одно неточное срабатывание на ближайший день охватывает все работы этого дня. */
internal class Reminders(private val context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val notifications = context.getSystemService(NotificationManager::class.java)!!
    private val alarms = context.getSystemService(AlarmManager::class.java)!!

    companion object {
        private const val CHANNEL = "planned_work"
        private const val ALARM = "com.example.apiarymanager.PLANNED_WORK"
        private const val PENDING = "scheduled_time"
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
    )

    fun configure(value: ReminderSettings) {
        preferences.edit {
            putBoolean("reminders", value.enabled)
            putInt("minutes", value.minutes)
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

    private fun alarmIntent() = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java).setAction(ALARM),
        PendingIntent.FLAG_IMMUTABLE,
    )

    /** Сверяет будильник и уже показанные уведомления с Room, включая каскадные удаления. */
    suspend fun refresh(action: String? = null, clock: Clock = Clock.systemDefaultZone()) = lock.withLock {
        val settings = settings()
        val alarm = alarmIntent()
        if (!settings.enabled || !allowed()) {
            alarms.cancel(alarm)
            preferences.edit { remove(PENDING) }
            notifications.cancelAll()
            return@withLock
        }
        val zone = clock.zone
        val today = LocalDate.now(clock).toEpochDay()
        val jobs = JournalDatabase.open(context).dao().reminders(today)
        val now = clock.millis()
        val scheduled = preferences.getLong(PENDING, -1)
        val todayTime = settings.trigger(today, zone)
        val due = jobs.filter { it.day == today }.associateBy { it.id.toString() }
        notifications.activeNotifications.filter { it.id == WORK }.forEach { posted ->
            val item = due[posted.tag]
            if (item == null || todayTime > now) {
                notifications.cancel(posted.tag, WORK)
            } else if (posted.notification.extras.getString(Notification.EXTRA_TITLE) != item.title ||
                posted.notification.extras.getString(Notification.EXTRA_TEXT) != item.description()) {
                show(item.title, item.description(), posted.tag)
            }
        }
        // Android может отложить неточный будильник. При новом запуске учитываем задержку.
        if (scheduled == todayTime && now >= todayTime && action != Intent.ACTION_TIME_CHANGED) {
            due.values.forEach { show(it.title, it.description(), it.id.toString()) }
        }
        val next = jobs.firstOrNull { settings.trigger(it.day, zone) > now }
        if (next == null) {
            alarms.cancel(alarm)
            preferences.edit { remove(PENDING) }
        } else {
            val time = settings.trigger(next.day, zone)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, alarm)
            preferences.edit { putLong(PENDING, time) }
        }
    }

    private fun Reminder.description() = "$apiary · Улей № $number"

    fun test() = settings().enabled && show("Проверка напоминаний", "Уведомления о работах включены", null)

    private fun show(title: String, text: String, tag: String?): Boolean {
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
            notifications.notify(tag, if (tag == null) TEST else WORK, notification)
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
