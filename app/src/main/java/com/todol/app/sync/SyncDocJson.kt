package com.todol.app.sync

import com.todol.app.data.StatResets
import com.todol.app.data.TaskJson
import com.todol.app.data.TombJson
import com.todol.app.data.VaultJson
import org.json.JSONArray
import org.json.JSONObject

/** Turns a [SyncDoc] into JSON text and back. This text is what gets encrypted before it leaves the phone. */
object SyncDocJson {
    const val VERSION = 1

    sealed class Decoded {
        data class Ok(val doc: SyncDoc) : Decoded()
        /** Written by a newer version of the app. */
        object TooNew : Decoded()
        object Invalid : Decoded()
    }

    fun encode(doc: SyncDoc): String {
        val o = JSONObject()
        o.put("v", VERSION)
        o.put("tasks", JSONArray().also { arr -> doc.tasks.forEach { arr.put(TaskJson.toJson(it)) } })
        o.put("taskTombs", TombJson.toJson(doc.taskTombs))
        o.put("vault", JSONArray().also { arr -> doc.vault.forEach { arr.put(VaultJson.toJson(it)) } })
        o.put("vaultTombs", TombJson.toJson(doc.vaultTombs))
        val focus = JSONObject()
        doc.focus.toSortedMap().forEach { (day, f) ->
            focus.put(day, JSONObject().put("m", f.minutes).put("s", f.sessions).put("t", f.ts))
        }
        o.put("focus", focus)
        doc.settings?.let { o.put("settings", JSONObject().put("focusSec", it.focusSec).put("breakLen", it.breakLen).put("t", it.ts)) }
        o.put("resets", JSONObject().put("done", doc.resets.done).put("streak", doc.resets.streak).put("week", doc.resets.week))
        return o.toString()
    }

    fun decode(text: String): Decoded {
        val o = try {
            JSONObject(text)
        } catch (e: Exception) {
            return Decoded.Invalid
        }
        val v = o.optInt("v", 0)
        if (v > VERSION) return Decoded.TooNew
        if (v < 1) return Decoded.Invalid
        return try {
            val tasksArr = o.optJSONArray("tasks") ?: JSONArray()
            val vaultArr = o.optJSONArray("vault") ?: JSONArray()
            val focusObj = o.optJSONObject("focus")
            val focus = HashMap<String, FocusDay>()
            if (focusObj != null) {
                val keys = focusObj.keys()
                while (keys.hasNext()) {
                    val day = keys.next()
                    val f = focusObj.getJSONObject(day)
                    focus[day] = FocusDay(f.optInt("m"), f.optInt("s"), f.optLong("t"))
                }
            }
            val s = o.optJSONObject("settings")
            val r = o.optJSONObject("resets")
            Decoded.Ok(
                SyncDoc(
                    tasks = (0 until tasksArr.length()).map { TaskJson.fromJson(tasksArr.getJSONObject(it)) },
                    taskTombs = TombJson.fromJson(o.optJSONObject("taskTombs")),
                    vault = (0 until vaultArr.length()).map { VaultJson.fromJson(vaultArr.getJSONObject(it)) },
                    vaultTombs = TombJson.fromJson(o.optJSONObject("vaultTombs")),
                    focus = focus,
                    settings = s?.let { SyncSettings(it.optInt("focusSec", 25 * 60), it.optInt("breakLen", 5), it.optLong("t")) },
                    resets = r?.let { StatResets(it.optLong("done"), it.optLong("streak"), it.optLong("week")) } ?: StatResets(),
                )
            )
        } catch (e: Exception) {
            Decoded.Invalid
        }
    }
}
