package com.todol.app.data

import android.content.Context
import com.todol.app.sync.FocusDay
import com.todol.app.sync.SyncSettings
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Stores tasks as JSON in SharedPreferences: small, fast and needs no extra libraries. */
class TaskRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("todo_store", Context.MODE_PRIVATE)

    fun loadTasks(): List<Task> {
        val raw = prefs.getString(KEY_TASKS, null) ?: return emptyList()
        val arr = try {
            JSONArray(raw)
        } catch (e: Exception) {
            // Never lose what we can't read: keep a copy aside before the next save overwrites it
            prefs.edit().putString("tasks_unreadable", raw).apply()
            return emptyList()
        }
        return (0 until arr.length()).mapNotNull { i ->
            try {
                TaskJson.fromJson(arr.getJSONObject(i))
            } catch (e: Exception) {
                null
            }
        }
    }

    fun saveTasks(tasks: List<Task>) {
        val arr = JSONArray()
        tasks.forEach { arr.put(TaskJson.toJson(it)) }
        prefs.edit().putString(KEY_TASKS, arr.toString()).apply()
    }

    /** Ids of deleted tasks and when they were deleted, so the deletion can reach other phones. */
    fun loadTombstones(): Map<Long, Long> = TombJson.fromJson(
        prefs.getString(KEY_TOMBS, null)?.let { try { JSONObject(it) } catch (e: Exception) { null } }
    )

    fun saveTombstones(tombs: Map<Long, Long>) {
        prefs.edit().putString(KEY_TOMBS, TombJson.toJson(tombs).toString()).apply()
    }

    // ---- focus history: one entry per day, with the moment it last changed ----

    fun focusMinutes(day: LocalDate): Int = prefs.getInt("focus_min_$day", 0)
    fun focusSessions(day: LocalDate): Int = prefs.getInt("focus_ses_$day", 0)

    fun addFocusSession(day: LocalDate, minutes: Int) {
        prefs.edit()
            .putInt("focus_min_$day", focusMinutes(day) + minutes)
            .putInt("focus_ses_$day", focusSessions(day) + 1)
            .putLong("focus_ts_$day", System.currentTimeMillis())
            .apply()
    }

    /** Cleared days stay as zeros (with a fresh timestamp) so the clearing also reaches other phones. */
    fun clearFocusMinutes(day: LocalDate) =
        prefs.edit().putInt("focus_min_$day", 0).putLong("focus_ts_$day", System.currentTimeMillis()).apply()

    fun clearFocusSessions(day: LocalDate) =
        prefs.edit().putInt("focus_ses_$day", 0).putLong("focus_ts_$day", System.currentTimeMillis()).apply()

    fun clearAllFocus() {
        val now = System.currentTimeMillis()
        val editor = prefs.edit()
        focusDays().keys.forEach { day ->
            editor.putInt("focus_min_$day", 0).putInt("focus_ses_$day", 0).putLong("focus_ts_$day", now)
        }
        editor.apply()
    }

    fun focusDays(): Map<String, FocusDay> {
        val days = HashSet<String>()
        for (key in prefs.all.keys) {
            for (prefix in DAY_PREFIXES) if (key.startsWith(prefix)) days.add(key.removePrefix(prefix))
        }
        return days.associateWith { d ->
            FocusDay(prefs.getInt("focus_min_$d", 0), prefs.getInt("focus_ses_$d", 0), prefs.getLong("focus_ts_$d", 0L))
        }
    }

    fun applyFocusDays(days: Map<String, FocusDay>) {
        val editor = prefs.edit()
        days.forEach { (d, f) ->
            editor.putInt("focus_min_$d", f.minutes).putInt("focus_ses_$d", f.sessions).putLong("focus_ts_$d", f.ts)
        }
        editor.apply()
    }

    // ---- timer settings ----

    /** Focus length in seconds (older versions stored minutes under "focus_len"). */
    var focusSeconds: Int
        get() = prefs.getInt("focus_sec", prefs.getInt("focus_len", 25) * 60)
        set(v) = prefs.edit().putInt("focus_sec", v).putLong(KEY_SETTINGS_TS, System.currentTimeMillis()).apply()

    var breakLength: Int
        get() = prefs.getInt("break_len", 5)
        set(v) = prefs.edit().putInt("break_len", v).putLong(KEY_SETTINGS_TS, System.currentTimeMillis()).apply()

    /** The timer settings with their timestamp, or null while they were never changed on this phone. */
    fun loadSettings(): SyncSettings? {
        val ts = prefs.getLong(KEY_SETTINGS_TS, 0L)
        return if (ts == 0L) null else SyncSettings(focusSeconds, breakLength, ts)
    }

    fun applySettings(s: SyncSettings) {
        prefs.edit().putInt("focus_sec", s.focusSec).putInt("break_len", s.breakLen).putLong(KEY_SETTINGS_TS, s.ts).apply()
    }

    /** Each completion-based stat only counts tasks completed after its reset moment. */
    fun loadResets() = StatResets(
        done = prefs.getLong("reset_done", 0L),
        streak = prefs.getLong("reset_streak", 0L),
        week = prefs.getLong("reset_week", 0L),
    )

    fun saveResets(r: StatResets) {
        prefs.edit().putLong("reset_done", r.done).putLong("reset_streak", r.streak).putLong("reset_week", r.week).apply()
    }

    /** Wipes everything this repository holds (used when signing out and removing the data from the phone). */
    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_TASKS = "tasks"
        const val KEY_TOMBS = "task_tombs"
        const val KEY_SETTINGS_TS = "settings_ts"
        val DAY_PREFIXES = listOf("focus_min_", "focus_ses_", "focus_ts_")
    }
}
