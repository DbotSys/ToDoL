package com.todol.app.data

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL

/** Loads the (read-only) school exam calendar: live from Google Calendar, with a saved copy for offline use. */
class CalendarRepository(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("todo_exams", Context.MODE_PRIVATE)

    val lastUpdated: Long get() = prefs.getLong("updated", 0L)

    /** The last downloaded copy, or the copy bundled in the app. */
    fun cachedOrSnapshot(): List<ExamEvent> {
        prefs.getString("cache", null)?.let { raw ->
            ExamJson.decode(raw).takeIf { it.isNotEmpty() }?.let { return it }
        }
        return try {
            ExamJson.decode(app.assets.open("exams_snapshot.json").bufferedReader().use { it.readText() })
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Downloads the calendar. Returns null when offline or the calendar can't be read. Call off the main thread. */
    fun fetch(): List<ExamEvent>? = try {
        val conn = URL(ICS_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 20_000
        try {
            if (conn.responseCode != 200) null
            else {
                val events = IcsParser.parse(conn.inputStream.bufferedReader().use { it.readText() })
                if (events.isEmpty()) null
                else {
                    prefs.edit()
                        .putString("cache", ExamJson.encode(events))
                        .putLong("updated", System.currentTimeMillis())
                        .apply()
                    events
                }
            }
        } finally {
            conn.disconnect()
        }
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val ICS_URL =
            "https://calendar.google.com/calendar/ical/62qjk3jqvtqo96ln9r97t3tblk%40group.calendar.google.com/public/basic.ics"
    }
}
