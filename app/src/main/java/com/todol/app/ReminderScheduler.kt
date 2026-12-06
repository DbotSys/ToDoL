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

    private fun pending(context: Context, code: Int, title: String?, text: String?): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_ID, code)
            title?.let { putExtra(EXTRA_TITLE, it) }
            text?.let { putExtra(EXTRA_TEXT, it) }
        }
        return PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal fun fire(context: Context, intent: Intent) {
        Notifications.show(
            context,
            intent.getIntExtra(EXTRA_ID, 0),
            intent.getStringExtra(EXTRA_TITLE) ?: "ToDo",
            intent.getStringExtra(EXTRA_TEXT) ?: "",
        )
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
