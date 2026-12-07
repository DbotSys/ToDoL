package com.todol.app.data

import org.json.JSONArray
import org.json.JSONObject

/** JSON form of a task, shared by local storage and the cloud copy. Old data without newer fields still loads. */
object TaskJson {
    fun toJson(t: Task): JSONObject = JSONObject().apply {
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
        put("updatedAt", t.updatedAt)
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

    fun fromJson(o: JSONObject): Task {
        val created = o.optLong("createdAt", System.currentTimeMillis())
        val completed = if (o.has("completedAt")) o.getLong("completedAt") else null
        return Task(
            id = o.getLong("id"),
            title = o.optString("title"),
            notes = o.optString("notes"),
            dueAt = if (o.has("dueAt")) o.getLong("dueAt") else null,
            priority = o.optInt("priority", 1),
            category = o.optString("category"),
            estimateMin = o.optInt("estimateMin", 0),
            reminder = o.optBoolean("reminder", false),
            done = o.optBoolean("done", false),
            createdAt = created,
            completedAt = completed,
            pinned = o.optBoolean("pinned", false),
            // Tasks saved before sync existed have no timestamp: treat them as last changed when created / completed
            updatedAt = o.optLong("updatedAt", maxOf(created, completed ?: 0L)),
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
    }
}

/** "This id was deleted at this time" records, so a deletion on one device also reaches the others. */
object TombJson {
    fun toJson(m: Map<Long, Long>): JSONObject {
        val o = JSONObject()
        m.toSortedMap().forEach { (id, at) -> o.put(id.toString(), at) }
        return o
    }

    fun fromJson(o: JSONObject?): Map<Long, Long> {
        if (o == null) return emptyMap()
        val out = HashMap<Long, Long>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val id = k.toLongOrNull() ?: continue
            out[id] = o.optLong(k)
        }
        return out
    }
}
