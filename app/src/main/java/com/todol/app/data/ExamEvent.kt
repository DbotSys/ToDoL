package com.todol.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** A read-only event from the school calendar. For all-day events [endMillis] is exclusive (midnight after the last day). */
data class ExamEvent(
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
)

object ExamJson {
    fun encode(list: List<ExamEvent>): String {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("t", it.title).put("s", it.startMillis).put("e", it.endMillis).put("a", it.allDay))
        }
        return arr.toString()
    }

    fun decode(raw: String): List<ExamEvent> = try {
        val arr = JSONArray(raw)
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            ExamEvent(o.getString("t"), o.getLong("s"), o.getLong("e"), o.getBoolean("a"))
        }
    } catch (e: Exception) {
        emptyList()
    }
}

/** Minimal iCalendar (.ics) reader: single events, all-day and timed. */
object IcsParser {
    private val BASIC_DATE = DateTimeFormatter.BASIC_ISO_DATE
    private val BASIC_DT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    fun parse(text: String): List<ExamEvent> {
        val lines = text.replace("\r\n", "\n").replace("\r", "\n").replace(Regex("\n[ \t]"), "").split("\n")
        val result = mutableListOf<ExamEvent>()
        var props: MutableMap<String, Pair<String, String>>? = null

        for (line in lines) {
            when {
                line == "BEGIN:VEVENT" -> props = mutableMapOf()
                line == "END:VEVENT" -> {
                    props?.let { toEvent(it)?.let(result::add) }
                    props = null
                }
                props != null -> {
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val head = line.substring(0, colon)
                        val name = head.substringBefore(';').uppercase()
                        val params = head.substringAfter(';', "")
                        props[name] = params to line.substring(colon + 1)
                    }
                }
            }
        }
        return result.sortedBy { it.startMillis }
    }

    private fun toEvent(p: Map<String, Pair<String, String>>): ExamEvent? {
        if (p["STATUS"]?.second.equals("CANCELLED", ignoreCase = true)) return null
        val title = unescape(p["SUMMARY"]?.second ?: return null).trim()
        val (startMs, allDay) = parseTime(p["DTSTART"] ?: return null) ?: return null
        val endMs = p["DTEND"]?.let { parseTime(it)?.first }
            ?: if (allDay) startMs + 24 * 3600 * 1000L else startMs
        return ExamEvent(title, startMs, endMs, allDay)
    }

    private fun parseTime(prop: Pair<String, String>): Pair<Long, Boolean>? = try {
        val (params, value) = prop
        val zone = Regex("TZID=([^;]+)").find(params)?.groupValues?.get(1)
            ?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.of("Asia/Jerusalem")
        when {
            params.contains("VALUE=DATE") || value.length == 8 ->
                LocalDate.parse(value, BASIC_DATE).atStartOfDay(zone).toInstant().toEpochMilli() to true
            value.endsWith("Z") ->
                LocalDateTime.parse(value.dropLast(1), BASIC_DT).toInstant(ZoneOffset.UTC).toEpochMilli() to false
            else ->
                LocalDateTime.parse(value, BASIC_DT).atZone(zone).toInstant().toEpochMilli() to false
        }
    } catch (e: Exception) {
        null
    }

    private fun unescape(s: String) = s.replace("\\n", "\n").replace("\\N", "\n")
        .replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")
}
