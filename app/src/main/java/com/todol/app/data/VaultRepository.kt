package com.todol.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stores the info vault as JSON in app-private storage.
 * The file is excluded from Android's cloud backup (see backup_rules.xml), so passwords never reach it.
 */
class VaultRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): List<VaultEntry> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(entries: List<VaultEntry>) {
        val arr = JSONArray()
        entries.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    companion object {
        const val PREFS = "todo_vault"
        private const val KEY = "entries"

        fun toJson(e: VaultEntry) = JSONObject().apply {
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
}
