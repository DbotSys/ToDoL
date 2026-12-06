package com.todol.app

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val HEBREW: Locale = Locale.forLanguageTag("he")
private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")
private val DATE_FMT = DateTimeFormatter.ofPattern("EEE d/M", HEBREW)
val HEADER_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d 'ב'MMMM", HEBREW)

fun Long.toLocalDateTime(): LocalDateTime =
    LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())

fun Long.toLocalDate(): LocalDate = toLocalDateTime().toLocalDate()

fun LocalDateTime.toMillis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

fun startOfDay(day: LocalDate): Long = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** "היום 14:30", "מחר 09:00", "אתמול 18:00", "ה׳ 12/12 10:00" */
fun formatDue(millis: Long): String {
    val dt = millis.toLocalDateTime()
    val today = LocalDate.now()
    val day = when (dt.toLocalDate()) {
        today -> "היום"
        today.plusDays(1) -> "מחר"
        today.minusDays(1) -> "אתמול"
        else -> dt.format(DATE_FMT)
    }
    return "$day ${dt.format(TIME_FMT)}"
}

/** Moves [current] (or a sensible default time) onto [day]. */
fun dueOn(day: LocalDate, current: Long?): Long {
    val time = current?.toLocalDateTime()?.toLocalTime() ?: if (day == LocalDate.now()) {
        LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0)
            .let { if (it.hour == 0) LocalTime.of(23, 59) else it }
    } else {
        LocalTime.of(9, 0)
    }
    return LocalDateTime.of(day, time).toMillis()
}

fun formatMinutes(min: Int): String = when {
    min < 60 -> "$min דק׳"
    min % 60 == 0 -> "${min / 60} ש׳"
    else -> "${min / 60} ש׳ ${min % 60} דק׳"
}

fun withTime(millis: Long, hour: Int, minute: Int): Long =
    millis.toLocalDateTime().toLocalDate().atTime(hour, minute).toMillis()
