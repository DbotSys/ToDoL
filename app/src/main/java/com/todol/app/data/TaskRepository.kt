package com.todol.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class StatResets(val done: Long = 0L, val streak: Long = 0L, val week: Long = 0L)

/** Stores tasks as JSON in SharedPreferences: small, fast and needs no extra libraries. */
class TaskRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("todo_store", Context.MODE_PRIVATE)

    fun loadTasks(): List<Task> {
        val raw = prefs.getString(KEY_TASKS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveTasks(tasks: List<Task>) {
        val arr = JSONArray()
        tasks.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(KEY_TASKS, arr.toString()).apply()
    }

    fun focusMinutes(day: LocalDate): Int = prefs.getInt("focus_min_$day", 0)
    fun focusSessions(day: LocalDate): Int = prefs.getInt("focus_ses_$day", 0)

    fun addFocusSession(day: LocalDate, minutes: Int) {
        prefs.edit()
            .putInt("focus_min_$day", focusMinutes(day) + minutes)
            .putInt("focus_ses_$day", focusSessions(day) + 1)
            .apply()
    }

    /** Focus length in seconds (older versions stored minutes under "focus_len"). */
    var focusSeconds: Int
        get() = prefs.getInt("focus_sec", prefs.getInt("focus_len", 25) * 60)
        set(v) = prefs.edit().putInt("focus_sec", v).apply()
    /** Each completion-based stat only counts tasks completed after its reset moment. */
    fun loadResets() = StatResets(
        done = prefs.getLong("reset_done", 0L),
        streak = prefs.getLong("reset_streak", 0L),
        week = prefs.getLong("reset_week", 0L),
    )

    fun saveResets(r: StatResets) {
        prefs.edit().putLong("reset_done", r.done).putLong("reset_streak", r.streak).putLong("reset_week", r.week).apply()
    }

    fun clearFocusMinutes(day: LocalDate) = prefs.edit().remove("focus_min_$day").apply()
    fun clearFocusSessions(day: LocalDate) = prefs.edit().remove("focus_ses_$day").apply()
    fun clearAllFocus() {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("focus_min_") || it.startsWith("focus_ses_") }.forEach { editor.remove(it) }
        editor.apply()
    }

    var breakLength: Int
        get() = prefs.getInt("break_len", 5)
        set(v) = prefs.edit().putInt("break_len", v).apply()

    private fun toJson(t: Task) = JSONObject().apply {
        put("id", t.id)
        put("title", t.title)
        put("notes", t.notes)
        t.dueAt?.let { put("dueAt", it) }
        put("priority", t.priority)
        put("category", t.category)
        put("estimateMin", t.estimateMin)
        put("reminder", t.reminder)
        put("done", t.done)
        put("createdAt", t.createdAt)
        t.completedAt?.let { put("completedAt", it) }
        put("pinned", t.pinned)
        put("subtasks", JSONArray().also { arr ->
            t.subtasks.forEach { s ->
                arr.put(JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("done", s.done)
                    s.completedAt?.let { put("completedAt", it) }
                })
            }
        })
    }

    private fun fromJson(o: JSONObject) = Task(
        id = o.getLong("id"),
        title = o.optString("title"),
        notes = o.optString("notes"),
        dueAt = if (o.has("dueAt")) o.getLong("dueAt") else null,
        priority = o.optInt("priority", 1),
        category = o.optString("category"),
        estimateMin = o.optInt("estimateMin", 0),
        reminder = o.optBoolean("reminder", false),
        done = o.optBoolean("done", false),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        completedAt = if (o.has("completedAt")) o.getLong("completedAt") else null,
        pinned = o.optBoolean("pinned", false),
        subtasks = o.optJSONArray("subtasks")?.let { arr ->
            (0 until arr.length()).map { i ->
                val s = arr.getJSONObject(i)
                Subtask(
                    id = s.getLong("id"),
                    title = s.optString("title"),
                    done = s.optBoolean("done", false),
                    completedAt = if (s.has("completedAt")) s.getLong("completedAt") else null,
                )
            }
        } ?: emptyList(),
    )

    private companion object {
        const val KEY_TASKS = "tasks"
    }
}
