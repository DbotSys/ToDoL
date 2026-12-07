package com.todol.app

import java.time.Duration
import java.time.ZonedDateTime

/** When the exam calendar refreshes itself: every night at 03:00, local time. */
object ExamSchedule {
    const val HOUR = 3

    /** Milliseconds from [now] to the next 03:00 (always in the future; 03:00 itself counts as already passed). */
    fun millisUntilNextRun(now: ZonedDateTime = ZonedDateTime.now()): Long {
        var next = now.toLocalDate().atTime(HOUR, 0).atZone(now.zone)
        if (!next.isAfter(now.plusMinutes(1))) {
            // Built from the date (not "+24 hours") so that clock changes don't shift the hour
            next = now.toLocalDate().plusDays(1).atTime(HOUR, 0).atZone(now.zone)
        }
        return Duration.between(now, next).toMillis()
    }
}
