package com.todol.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.todol.app.data.Task
import com.todol.app.data.TaskRepository

object ReminderScheduler {
    const val FOCUS_CODE = 0x3FFFFFFF + 1
    private const val EXTRA_ID = "id"
    private const val EXTRA_TITLE = "title"
    private const val EXTRA_TEXT = "text"
    private const val EXTRA_RING = "ring"

    fun schedule(context: Context, code: Int, atMillis: Long, title: String, text: String) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pending(context, code, title, text)
        val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        try {
            if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        }
    }

    /**
     * Rings like an alarm clock at [atMillis]: exact, works in Doze, and plays the alarm sound
     * even when the screen is off, the phone is locked or the app is closed.
     */
    fun scheduleRinging(context: Context, code: Int, atMillis: Long, title: String, text: String) {
        val am = context.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, show), pending(context, code, title, text, ring = true))
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending(context, code, title, text, ring = true))
        }
    }

    fun cancel(context: Context, code: Int) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context, code, null, null))
    }

    /** Schedules or cancels a task's reminder to match its current state. */
    fun sync(context: Context, task: Task) {
        val due = task.dueAt
        if (task.reminder && !task.done && due != null && due > System.currentTimeMillis()) {
            val text = buildString {
                append("הגיע הזמן למשימה")
                if (task.estimateMin > 0) append(" · ${task.estimateMin} דק׳")
                if (task.notes.isNotBlank()) append("\n").append(task.notes)
            }
            schedule(context, task.alarmCode, due, "⏰ ${task.title}", text)
        } else {
            cancel(context, task.alarmCode)
        }
    }

    private fun pending(context: Context, code: Int, title: String?, text: String?, ring: Boolean = false): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_ID, code)
            if (ring) putExtra(EXTRA_RING, true)
            title?.let { putExtra(EXTRA_TITLE, it) }
            text?.let { putExtra(EXTRA_TEXT, it) }
        }
        return PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal fun fire(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_ID, 0)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Cockpit"
        val text = intent.getStringExtra(EXTRA_TEXT) ?: ""
        if (intent.getBooleanExtra(EXTRA_RING, false)) {
            try {
                AlarmService.start(context, title, text)
                return
            } catch (_: Exception) {
                // Fall back to a normal notification below
            }
        }
        Notifications.show(context, id, title, text)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = ReminderScheduler.fire(context, intent)
}

/** Alarms are wiped on reboot, so re-register every future reminder. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        TaskRepository(context).loadTasks().forEach { ReminderScheduler.sync(context, it) }
    }
}
