package com.todol.app.data

data class Subtask(
    val id: Long,
    val title: String,
    val done: Boolean = false,
    val completedAt: Long? = null,
)

data class Task(
    val id: Long = System.currentTimeMillis(),
    val title: String,
    val notes: String = "",
    val dueAt: Long? = null,
    /** 0 = low, 1 = medium, 2 = high */
    val priority: Int = 1,
    val category: String = "",
    val estimateMin: Int = 0,
    val reminder: Boolean = false,
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val pinned: Boolean = false,
    val subtasks: List<Subtask> = emptyList(),
) {
    /** Request code for this task's reminder alarm. */
    val alarmCode: Int get() = (id xor (id ushr 32)).toInt() and 0x3FFFFFFF
}
