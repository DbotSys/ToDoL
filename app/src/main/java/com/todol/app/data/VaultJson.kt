package com.todol.app.data

import org.json.JSONArray
import org.json.JSONObject

/** JSON form of a vault entry, shared by local storage and the cloud copy. */
object VaultJson {
    fun toJson(e: VaultEntry): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("type", e.type.name)
        put("title", e.title)
        put("notes", e.notes)
        put("pinned", e.pinned)
        put("createdAt", e.createdAt)
        put("updatedAt", e.updatedAt)
        put("fields", JSONArray().also { arr ->
            e.fields.forEach { f ->
                arr.put(JSONObject().put("label", f.label).put("value", f.value).put("secret", f.secret))
            }
        })
    }

    fun fromJson(o: JSONObject): VaultEntry {
        val fieldsArr = o.optJSONArray("fields")
        val fields = if (fieldsArr == null) emptyList() else (0 until fieldsArr.length()).map { i ->
            val f = fieldsArr.getJSONObject(i)
            VaultField(f.optString("label"), f.optString("value"), f.optBoolean("secret", false))
        }
        val type = try {
            VaultType.valueOf(o.optString("type"))
        } catch (e: Exception) {
            VaultType.NOTE
        }
        return VaultEntry(
            id = o.getLong("id"),
            type = type,
            title = o.optString("title"),
            fields = fields,
            notes = o.optString("notes"),
            pinned = o.optBoolean("pinned", false),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
        )
    }
}
