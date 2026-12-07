package com.todol.app.data

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * Moves a task into the Info tab as a note, and back.
 * What a note can't hold natively (due date, priority, category, estimate, reminder) travels as plain fields,
 * so the note stays readable and editable, and the task comes back as it was.
 * Completed subtasks are left behind on purpose.
 */
object TaskVaultConvert {
    const val F_DUE = "מועד"
    const val F_PRIORITY = "עדיפות"
    const val F_CATEGORY = "קטגוריה"
    const val F_ESTIMATE = "זמן משוער"
    const val F_REMINDER = "תזכורת"

    private const val OPEN = "☐ "
    private const val DONE = "☑ "
    private const val OLD_DUE_PREFIX = "מועד: "
    private val DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
    private val PRIORITY = listOf("נמוכה", "בינונית", "גבוהה")

    fun toEntry(t: Task, id: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): VaultEntry {
        val open = t.subtasks.filter { !it.done }
        // A blank line between every subtask, so the list is easy to read
        val notes = listOfNotNull(
            t.notes.trim().ifEmpty { null },
            open.takeIf { it.isNotEmpty() }?.joinToString("\n\n") { OPEN + it.title },
        ).joinToString("\n\n")
        val fields = buildList {
            t.dueAt?.let { add(VaultField(F_DUE, LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone).format(DATE))) }
            if (t.priority != 1) add(VaultField(F_PRIORITY, PRIORITY[t.priority.coerceIn(0, 2)]))
            if (t.category.isNotBlank()) add(VaultField(F_CATEGORY, t.category))
            if (t.estimateMin > 0) add(VaultField(F_ESTIMATE, "${t.estimateMin} דק׳"))
            if (t.reminder && t.dueAt != null) add(VaultField(F_REMINDER, "כן"))
        }
        return VaultEntry(
            id = id, type = VaultType.NOTE, title = t.title, fields = fields, notes = notes,
            pinned = t.pinned, createdAt = now, updatedAt = now,
        )
    }

    fun toTask(e: VaultEntry, id: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Task {
        fun field(label: String) = e.fields.firstOrNull { it.label.trim() == label }?.value?.trim().orEmpty()
        fun parse(text: String): Long? = try {
            LocalDateTime.parse(text.trim(), DATE).atZone(zone).toInstant().toEpochMilli()
        } catch (ex: DateTimeParseException) {
            null
        }

        val lines = e.notes.lines()
        // Notes moved by the first version carried the due date as a "מועד: ..." line
        val oldDueLine = lines.firstOrNull { it.startsWith(OLD_DUE_PREFIX) && parse(it.removePrefix(OLD_DUE_PREFIX)) != null }
        val due = field(F_DUE).takeIf { it.isNotEmpty() }?.let(::parse)
            ?: oldDueLine?.let { parse(it.removePrefix(OLD_DUE_PREFIX)) }

        val subtasks = lines.filter { it.startsWith(OPEN) }.map { it.removePrefix(OPEN).trim() }.filter { it.isNotEmpty() }
            .mapIndexed { i, title -> Subtask(id = now + i + 1, title = title) }
        val notes = lines.filterNot { it.startsWith(OPEN) || it.startsWith(DONE) || it == oldDueLine }
            .joinToString("\n").trim()

        return Task(
            id = id,
            title = e.title,
            notes = notes,
            dueAt = due,
            priority = PRIORITY.indexOf(field(F_PRIORITY)).takeIf { it >= 0 } ?: 1,
            category = field(F_CATEGORY),
            estimateMin = field(F_ESTIMATE).takeWhile { it.isDigit() }.toIntOrNull() ?: 0,
            reminder = due != null && field(F_REMINDER) == "כן",
            createdAt = now,
            pinned = e.pinned,
            subtasks = subtasks,
            updatedAt = now,
        )
    }
}
