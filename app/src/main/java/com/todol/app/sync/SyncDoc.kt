package com.todol.app.sync

import com.todol.app.data.StatResets
import com.todol.app.data.Task
import com.todol.app.data.TaskJson
import com.todol.app.data.VaultEntry
import com.todol.app.data.VaultJson

/** Focus minutes / sessions for one day. [ts] = when it last changed (0 for data from before sync existed). */
data class FocusDay(val minutes: Int, val sessions: Int, val ts: Long)

/** Timer lengths the user picked. [ts] = when they last changed them. */
data class SyncSettings(val focusSec: Int, val breakLen: Int, val ts: Long)

/**
 * Everything that is saved to the cloud, as one document.
 * Deleted tasks / entries leave a tombstone behind so that the deletion reaches the other phone too.
 */
data class SyncDoc(
    val tasks: List<Task> = emptyList(),
    val taskTombs: Map<Long, Long> = emptyMap(),
    val vault: List<VaultEntry> = emptyList(),
    val vaultTombs: Map<Long, Long> = emptyMap(),
    val focus: Map<String, FocusDay> = emptyMap(),
    val settings: SyncSettings? = null,
    val resets: StatResets = StatResets(),
)

/**
 * Combines two copies of the data (this phone and the cloud) into one.
 * The result does not depend on which copy is passed first, and merging a copy with itself changes nothing.
 */
object SyncMerge {
    const val TOMB_KEEP_MS = 90L * 24 * 60 * 60 * 1000

    /** Same content, fixed order, so two equal documents compare equal. */
    fun canonical(d: SyncDoc): SyncDoc = d.copy(tasks = d.tasks.sortedBy { it.id }, vault = d.vault.sortedBy { it.id })

    fun merge(a: SyncDoc, b: SyncDoc, now: Long): SyncDoc {
        val (tasks, taskTombs) = mergeItems(
            a.tasks, a.taskTombs, b.tasks, b.taskTombs, now,
            id = { it.id }, stamp = { it.updatedAt }, tie = { TaskJson.toJson(it).toString() },
        )
        val (vault, vaultTombs) = mergeItems(
            a.vault, a.vaultTombs, b.vault, b.vaultTombs, now,
            id = { it.id }, stamp = { it.updatedAt }, tie = { VaultJson.toJson(it).toString() },
        )
        return SyncDoc(
            tasks = tasks,
            taskTombs = taskTombs,
            vault = vault,
            vaultTombs = vaultTombs,
            focus = mergeFocus(a.focus, b.focus),
            settings = mergeSettings(a.settings, b.settings),
            resets = StatResets(
                done = maxOf(a.resets.done, b.resets.done),
                streak = maxOf(a.resets.streak, b.resets.streak),
                week = maxOf(a.resets.week, b.resets.week),
            ),
        )
    }

    /** The newest version of each item wins; a deletion wins over any older edit, a newer edit wins over a deletion. */
    private fun <T> mergeItems(
        a: List<T>, aTombs: Map<Long, Long>,
        b: List<T>, bTombs: Map<Long, Long>,
        now: Long,
        id: (T) -> Long, stamp: (T) -> Long, tie: (T) -> String,
    ): Pair<List<T>, Map<Long, Long>> {
        val tombs = HashMap<Long, Long>(aTombs)
        for ((k, v) in bTombs) tombs[k] = maxOf(tombs[k] ?: v, v)

        val newest = HashMap<Long, T>()
        for (item in a + b) {
            val cur = newest[id(item)]
            if (cur == null || stamp(item) > stamp(cur) || (stamp(item) == stamp(cur) && tie(item) > tie(cur))) {
                newest[id(item)] = item
            }
        }

        val items = ArrayList<T>()
        val outTombs = HashMap<Long, Long>()
        for ((k, ts) in tombs) if (now - ts < TOMB_KEEP_MS) outTombs[k] = ts
        for ((k, item) in newest) {
            val deletedAt = tombs[k]
            if (deletedAt != null && stamp(item) <= deletedAt) continue // deleted after its last edit
            items.add(item)
            outTombs.remove(k)                                         // edited after the deletion: it lives again
        }
        return items.sortedBy(id) to outTombs
    }

    private fun mergeFocus(a: Map<String, FocusDay>, b: Map<String, FocusDay>): Map<String, FocusDay> {
        val out = HashMap<String, FocusDay>(a)
        for ((day, x) in b) {
            val y = out[day]
            out[day] = when {
                y == null -> x
                x.ts != y.ts -> if (x.ts > y.ts) x else y
                x.minutes != y.minutes -> if (x.minutes > y.minutes) x else y
                x.sessions >= y.sessions -> x
                else -> y
            }
        }
        return out
    }

    private fun mergeSettings(a: SyncSettings?, b: SyncSettings?): SyncSettings? = when {
        a == null -> b
        b == null -> a
        a.ts != b.ts -> if (a.ts > b.ts) a else b
        a.focusSec != b.focusSec -> if (a.focusSec > b.focusSec) a else b
        else -> if (a.breakLen >= b.breakLen) a else b
    }
}
