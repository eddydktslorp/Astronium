package app.astronium.mobile.data

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.astronium.mobile.MainActivity
import app.astronium.mobile.R
import app.astronium.mobile.core.isComplete
import app.astronium.mobile.core.formatValue
import app.astronium.mobile.core.valueOn
import app.astronium.mobile.core.weeklyQuotaMet
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Calendar

data class Reminder(
    val id: Int,
    val habitId: Long,
    val hour: Int,
    val minute: Int
) {
    fun timeLabel(): String = "%02d:%02d".format(hour, minute)
}

/** Local daily reminders per habit, stored independently from syncable data. */
object ReminderStore {
    private const val PREFS = "astronium_reminders"
    private const val ITEMS = "items"
    private const val NEXT_ID = "next_id"

    fun all(context: Context): List<Reminder> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(ITEMS, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                Reminder(
                    id = item.getInt("id"),
                    habitId = item.getLong("habit_id"),
                    hour = item.getInt("hour"),
                    minute = item.getInt("minute")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun save(context: Context, reminders: List<Reminder>) {
        val array = JSONArray()
        reminders.forEach { reminder ->
            array.put(JSONObject().apply {
                put("id", reminder.id)
                put("habit_id", reminder.habitId)
                put("hour", reminder.hour)
                put("minute", reminder.minute)
            })
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(ITEMS, array.toString()).apply()
    }

    fun add(context: Context, habitId: Long, hour: Int, minute: Int): Reminder {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val next = prefs.getInt(NEXT_ID, 1)
        val reminder = Reminder(next, habitId, hour, minute)
        prefs.edit().putInt(NEXT_ID, next + 1).apply()
        save(context, all(context) + reminder)
        return reminder
    }

    fun remove(context: Context, reminderId: Int) {
        save(context, all(context).filterNot { it.id == reminderId })
    }

    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(ITEMS, "[]").apply()
    }
}

object ReminderScheduler {
    const val ACTION_REMIND = "app.astronium.mobile.action.REMINDER"
    const val ACTION_DONE = "app.astronium.mobile.action.REMINDER_DONE"
    const val ACTION_ADD_STEP = "app.astronium.mobile.action.REMINDER_ADD_STEP"
    const val ACTION_SNOOZE = "app.astronium.mobile.action.REMINDER_SNOOZE"
    const val EXTRA_REMINDER_ID = "reminder_id"
    const val EXTRA_HABIT_ID = "habit_id"
    const val SNOOZE_MINUTES = 10
    private const val SNOOZE_REQUEST_OFFSET = 500_000

    private fun flags(): Int = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun pendingIntent(
        context: Context,
        reminderId: Int,
        habitId: Long,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_REMIND
            putExtra(EXTRA_REMINDER_ID, reminderId)
            putExtra(EXTRA_HABIT_ID, habitId)
        }
        return PendingIntent.getBroadcast(context, requestCode, intent, flags())
    }

    fun schedule(context: Context, reminder: Reminder) {
        ReminderNotifications.ensureChannel(context)
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        cancelSnooze(context, reminder.id, reminder.habitId)
        val now = Calendar.getInstance()
        val trigger = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, reminder.hour)
            set(Calendar.MINUTE, reminder.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        alarm.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            trigger.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            pendingIntent(context, reminder.id, reminder.habitId, reminder.id)
        )
    }

    fun cancel(context: Context, reminder: Reminder) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.cancel(pendingIntent(context, reminder.id, reminder.habitId, reminder.id))
        cancelSnooze(context, reminder.id, reminder.habitId)
    }

    /** Programa un único recordatorio dentro de diez minutos tras posponerlo. */
    fun snooze(context: Context, reminderId: Int, habitId: Long) {
        if (reminderId <= 0 || habitId <= 0) return
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val trigger = System.currentTimeMillis() + SNOOZE_MINUTES * 60_000L
        alarm.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            trigger,
            pendingIntent(context, reminderId, habitId, SNOOZE_REQUEST_OFFSET + reminderId)
        )
    }

    private fun cancelSnooze(context: Context, reminderId: Int, habitId: Long) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.cancel(
            pendingIntent(context, reminderId, habitId, SNOOZE_REQUEST_OFFSET + reminderId)
        )
    }

    fun rescheduleAll(context: Context) {
        ReminderStore.all(context).forEach { schedule(context, it) }
    }
}

object ReminderNotifications {
    const val CHANNEL_ID = "astronium_recordatorios"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Recordatorios de hábitos",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Avisos diarios para registrar tus hábitos en Astronium."
        }
        manager.createNotificationChannel(channel)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getIntExtra(ReminderScheduler.EXTRA_REMINDER_ID, -1)
        val habitId = intent.getLongExtra(ReminderScheduler.EXTRA_HABIT_ID, -1L)
        val notificationId = 7000 + reminderId
        if (intent.action == ReminderScheduler.ACTION_DONE) {
            if (habitId > 0) {
                runCatching { AstroniumRepository(context).setCheck(habitId, LocalDate.now(), true) }
            }
            NotificationManagerCompat.from(context).cancel(notificationId)
            return
        }
        if (intent.action == ReminderScheduler.ACTION_ADD_STEP) {
            if (habitId > 0) {
                runCatching {
                    val repository = AstroniumRepository(context)
                    val today = LocalDate.now()
                    repository.loadState(today).habits
                        .firstOrNull { it.id == habitId && !it.archived && !it.paused }
                        ?.let { repository.addStep(it, today) }
                }
            }
            NotificationManagerCompat.from(context).cancel(notificationId)
            return
        }
        if (intent.action == ReminderScheduler.ACTION_SNOOZE) {
            NotificationManagerCompat.from(context).cancel(notificationId)
            ReminderScheduler.snooze(context, reminderId, habitId)
            return
        }
        if (habitId <= 0) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ReminderNotifications.ensureChannel(context)
        val repository = AstroniumRepository(context)
        val state = repository.loadState(LocalDate.now())
        val habit = state.habits.firstOrNull { it.id == habitId } ?: return
        if (habit.archived || habit.paused || !habit.runsOn(state.today)) return
        if (state.weeklyQuotaMet(habit, state.today)) {
            NotificationManagerCompat.from(context).cancel(notificationId)
            return
        }
        if (habit.isComplete(state.valueOn(habitId, state.today))) return

        val openIntent = PendingIntent.getActivity(
            context,
            200000 + reminderId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, ReminderNotifications.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(habit.name)
            .setContentText("Un pequeño paso para hoy.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    if (habit.isNumeric) {
                        "Tu recordatorio diario de Astronium. ¿Un momento para ${habit.name}?"
                    } else {
                        "Tu recordatorio diario de Astronium. Tómate un momento para ${habit.name}."
                    }
                )
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
        if (habit.isNumeric) {
            val addStepIntent = PendingIntent.getBroadcast(
                context,
                150000 + reminderId,
                Intent(context, ReminderReceiver::class.java).apply {
                    action = ReminderScheduler.ACTION_ADD_STEP
                    putExtra(ReminderScheduler.EXTRA_REMINDER_ID, reminderId)
                    putExtra(ReminderScheduler.EXTRA_HABIT_ID, habitId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val unit = if (habit.unit.isBlank()) "" else " ${habit.unit}"
            builder.addAction(0, "Sumar ${formatValue(habit.step)}$unit", addStepIntent)
        } else {
            val doneIntent = PendingIntent.getBroadcast(
                context,
                100000 + reminderId,
                Intent(context, ReminderReceiver::class.java).apply {
                    action = ReminderScheduler.ACTION_DONE
                    putExtra(ReminderScheduler.EXTRA_REMINDER_ID, reminderId)
                    putExtra(ReminderScheduler.EXTRA_HABIT_ID, habitId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Marcar hecho", doneIntent)
        }
        val snoozeIntent = PendingIntent.getBroadcast(
            context,
            300000 + reminderId,
            Intent(context, ReminderReceiver::class.java).apply {
                action = ReminderScheduler.ACTION_SNOOZE
                putExtra(ReminderScheduler.EXTRA_REMINDER_ID, reminderId)
                putExtra(ReminderScheduler.EXTRA_HABIT_ID, habitId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(0, "Posponer 10 min", snoozeIntent)
        NotificationManagerCompat.from(context).notify(notificationId, builder.build())
    }
}

class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            ReminderScheduler.rescheduleAll(context)
        }
    }
}
