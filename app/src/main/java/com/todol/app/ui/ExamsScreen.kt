@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.todol.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.todol.app.ExamStatus
import com.todol.app.HEADER_FMT
import com.todol.app.HEBREW
import com.todol.app.TodoViewModel
import com.todol.app.data.ExamEvent
import com.todol.app.formatMinutes
import com.todol.app.toLocalDate
import com.todol.app.toLocalDateTime
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val MONTH_FMT = DateTimeFormatter.ofPattern("MMMM yyyy", HEBREW)
private val HOUR_FMT = DateTimeFormatter.ofPattern("HH:mm")
private val EXAM_WORDS = listOf("מבחן", "בגרות", "מתכונת", "שאלה מסכמת", "הערכה", "מועד")

private fun ExamEvent.isExam() = EXAM_WORDS.any { title.contains(it) }

/** Last calendar day of the event (all-day events store an exclusive end). */
private fun ExamEvent.lastDay(): LocalDate {
    val start = startMillis.toLocalDate()
    if (!allDay) return start
    val last = endMillis.toLocalDate().minusDays(1)
    return if (last.isBefore(start)) start else last
}

private fun ExamEvent.durationText(): String {
    if (allDay) {
        val days = ChronoUnit.DAYS.between(startMillis.toLocalDate(), lastDay()).toInt() + 1
        return when (days) {
            1 -> "יום שלם"
            2 -> "יומיים"
            else -> "$days ימים"
        }
    }
    val min = ((endMillis - startMillis) / 60_000).toInt()
    return if (min <= 0) "" else formatMinutes(min)
}

private fun ExamEvent.dateText(): String {
    val first = startMillis.toLocalDate().format(HEADER_FMT)
    val last = lastDay()
    val base = if (last != startMillis.toLocalDate()) "$first – עד ${last.format(HEADER_FMT)}" else first
    return if (allDay) base else base + " · " + startMillis.toLocalDateTime().format(HOUR_FMT) +
        "–" + endMillis.toLocalDateTime().format(HOUR_FMT)
}

private fun ExamEvent.countdown(today: LocalDate): String {
    val start = startMillis.toLocalDate()
    val days = ChronoUnit.DAYS.between(today, start).toInt()
    return when {
        days < 0 -> "מתרחש עכשיו"
        days == 0 -> "היום"
        days == 1 -> "מחר"
        days == 2 -> "מחרתיים"
        else -> "בעוד $days ימים"
    }
}

@Composable
fun ExamsScreen(vm: TodoViewModel) {
    val all by vm.exams.collectAsState()
    var onlyExams by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now()

    val upcoming = remember(all, onlyExams, today) {
        all.filter { it.lastDay() >= today && (!onlyExams || it.isExam()) }
            .sortedWith(compareBy({ it.startMillis }, { it.title }))
    }
    // Events already under way are listed under the current month
    val grouped = remember(upcoming, today) {
        upcoming.groupBy { YearMonth.from(it.startMillis.toLocalDate().let { d -> if (d.isBefore(today)) today else d }) }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("לוח מבחנים", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        when (vm.examStatus) {
                            ExamStatus.LOADING -> "מתעדכן מהיומן…"
                            ExamStatus.LIVE -> "מעודכן עכשיו · שכבת י״א"
                            ExamStatus.OFFLINE -> "אין חיבור – מוצג המידע האחרון שנשמר"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                if (vm.examStatus == ExamStatus.LOADING) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                } else {
                    IconButton(onClick = vm::refreshExams) {
                        Icon(Icons.Filled.Refresh, contentDescription = "רענן")
                    }
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !onlyExams, onClick = { onlyExams = false }, label = { Text("כל האירועים") })
                FilterChip(selected = onlyExams, onClick = { onlyExams = true }, label = { Text("מבחנים בלבד") })
            }
        }
        if (upcoming.isEmpty()) {
            item {
                Text(
                    "אין אירועים קרובים.",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
        grouped.forEach { (month, events) ->
            item(key = "m$month") {
                Text(
                    month.format(MONTH_FMT),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(events, key = { "${it.startMillis}-${it.title}" }) { ExamCard(it, today) }
        }
        item {
            Text(
                "לוח לקריאה בלבד – נטען אוטומטית מיומן שכבת י״א.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun ExamCard(e: ExamEvent, today: LocalDate) {
    val exam = e.isExam()
    val accent = if (exam) PriorityHigh else MaterialTheme.colorScheme.outline
    val soon = ChronoUnit.DAYS.between(today, e.startMillis.toLocalDate()) in 0..2

    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(accent))
            Column(Modifier.padding(12.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        e.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (exam) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        e.countdown(today),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (soon) PriorityHigh else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(e.dateText(), style = MaterialTheme.typography.bodyMedium)
                val d = e.durationText()
                if (d.isNotEmpty()) {
                    Text("משך: $d", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}
