package app.astronium.mobile.data

import android.content.Context
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.Manifest
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.astronium.mobile.core.EntryMode
import app.astronium.mobile.core.isComplete
import app.astronium.mobile.core.valueOn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReminderStoreTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ReminderStore.clear(context)
    }

    @Test
    fun addListAndRemoveReminders() {
        val first = ReminderStore.add(context, 7L, 9, 30)
        val second = ReminderStore.add(context, 7L, 21, 0)
        assertEquals(listOf(first, second), ReminderStore.all(context))
        assertEquals("09:30", first.timeLabel())
        assertEquals("21:00", second.timeLabel())
        assertTrue(second.id > first.id)
        ReminderStore.remove(context, first.id)
        assertEquals(listOf(second), ReminderStore.all(context))
        ReminderStore.clear(context)
        assertTrue(ReminderStore.all(context).isEmpty())
    }

    @Test
    fun schedulesAndCancelsDailyAlarm() {
        val reminder = ReminderStore.add(context, 7L, 9, 30)
        val manager = context.getSystemService(AlarmManager::class.java)
        val shadow = Shadows.shadowOf(manager)
        ReminderScheduler.schedule(context, reminder)
        assertEquals(1, shadow.scheduledAlarms.size)
        ReminderScheduler.cancel(context, reminder)
        assertEquals(0, shadow.scheduledAlarms.size)
        ReminderStore.clear(context)
    }

    @Test
    fun reminderNotificationAndDoneActionWork() {
        context.deleteDatabase("astronium.db")
        val repository = AstroniumRepository(context)
        val habitId = repository.addHabit("Aviso", EntryMode.CHECK, "", null, 1.0, "leaf", "gold")
        val application = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val reminderIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderScheduler.ACTION_REMIND
            putExtra(ReminderScheduler.EXTRA_REMINDER_ID, 5)
            putExtra(ReminderScheduler.EXTRA_HABIT_ID, habitId)
        }
        ReminderReceiver().onReceive(context, reminderIntent)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNotifications = Shadows.shadowOf(notificationManager)
        assertEquals(1, shadowNotifications.size())

        val doneIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderScheduler.ACTION_DONE
            putExtra(ReminderScheduler.EXTRA_REMINDER_ID, 5)
            putExtra(ReminderScheduler.EXTRA_HABIT_ID, habitId)
        }
        ReminderReceiver().onReceive(context, doneIntent)
        assertEquals(0, shadowNotifications.size())
        val refreshed = AstroniumRepository(context).loadState()
        val habit = refreshed.habits.first { it.id == habitId }
        assertTrue(habit.isComplete(refreshed.valueOn(habitId, refreshed.today)))
    }

    @Test
    fun reminderCanBeSnoozedForTenMinutes() {
        context.deleteDatabase("astronium.db")
        val repository = AstroniumRepository(context)
        val habitId = repository.addHabit("Posponer", EntryMode.CHECK, "", null, 1.0, "leaf", "gold")
        val application = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val nowTime = LocalTime.now()
        val reminder = Reminder(5, habitId, (nowTime.hour + 2) % 24, nowTime.minute)
        ReminderScheduler.schedule(context, reminder)
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val shadowAlarms = Shadows.shadowOf(alarmManager)
        assertEquals(1, shadowAlarms.scheduledAlarms.size)

        val remindIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderScheduler.ACTION_REMIND
            putExtra(ReminderScheduler.EXTRA_REMINDER_ID, 5)
            putExtra(ReminderScheduler.EXTRA_HABIT_ID, habitId)
        }
        ReminderReceiver().onReceive(context, remindIntent)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNotifications = Shadows.shadowOf(notificationManager)
        assertEquals(1, shadowNotifications.size())
        val titles = shadowNotifications.allNotifications
            .single()
            .actions
            .map { it.title.toString() }
        assertTrue(titles.contains("Posponer 10 min"))

        val before = System.currentTimeMillis()
        val snoozeIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderScheduler.ACTION_SNOOZE
            putExtra(ReminderScheduler.EXTRA_REMINDER_ID, 5)
            putExtra(ReminderScheduler.EXTRA_HABIT_ID, habitId)
        }
        ReminderReceiver().onReceive(context, snoozeIntent)
        assertEquals(0, shadowNotifications.size())
        assertEquals(2, shadowAlarms.scheduledAlarms.size)
        val snoozed = shadowAlarms.scheduledAlarms
            .filter { it.triggerAtTime >= before }
            .minByOrNull { it.triggerAtTime }!!
        val delay = snoozed.triggerAtTime - before
        assertTrue(delay in 9 * 60_000L..11 * 60_000L)

        ReminderScheduler.cancel(context, reminder)
        assertEquals(0, shadowAlarms.scheduledAlarms.size)
    }
}
