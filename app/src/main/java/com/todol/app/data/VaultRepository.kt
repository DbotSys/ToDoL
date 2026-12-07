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
        val arr = try {
            JSONArray(raw)
        } catch (e: Exception) {
            prefs.edit().putString("entries_unreadable", raw).apply()
            return emptyList()
        }
        return (0 until arr.length()).mapNotNull { i ->
            try {
                VaultJson.fromJson(arr.getJSONObject(i))
            } catch (e: Exception) {
                null
            }
        }
    }

    fun save(entries: List<VaultEntry>) {
        val arr = JSONArray()
        entries.forEach { arr.put(VaultJson.toJson(it)) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    fun loadTombstones(): Map<Long, Long> = TombJson.fromJson(
        prefs.getString(KEY_TOMBS, null)?.let { try { JSONObject(it) } catch (e: Exception) { null } }
    )

    fun saveTombstones(tombs: Map<Long, Long>) {
        prefs.edit().putString(KEY_TOMBS, TombJson.toJson(tombs).toString()).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val PREFS = "todo_vault"
        private const val KEY = "entries"
        private const val KEY_TOMBS = "tombstones"
    }
}
