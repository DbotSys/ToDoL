package com.todol.app.sync

import android.content.Context

/**
 * Where this phone remembers who is signed in. Kept in its own file that is left out of Android's cloud backup,
 * because it holds the keys for the cloud copy.
 */
class AccountStore(context: Context) : SessionStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override val session: Session?
        get() {
            val user = prefs.getString("user", null) ?: return null
            val auth = Crypto.unb64(prefs.getString("auth", "") ?: "") ?: return null
            val key = Crypto.unb64(prefs.getString("key", "") ?: "") ?: return null
            return Session(
                username = user,
                userId = prefs.getString("id", "") ?: return null,
                auth = auth,
                dataKey = key,
                version = prefs.getInt("version", 0),
                syncedDigest = prefs.getString("digest", "") ?: "",
                lastSyncAt = prefs.getLong("last", 0L),
            )
        }

    fun save(s: Session) {
        prefs.edit()
            .putString("user", s.username)
            .putString("id", s.userId)
            .putString("auth", Crypto.b64(s.auth))
            .putString("key", Crypto.b64(s.dataKey))
            .putInt("version", s.version)
            .putString("digest", s.syncedDigest)
            .putLong("last", s.lastSyncAt)
            .apply()
    }

    /** Signs out. The server address and the welcome-screen flag stay. */
    fun clear() {
        val seen = promptSeen
        val address = endpoint
        prefs.edit().clear().putBoolean("prompt_seen", seen).putString("endpoint", address).apply()
    }

    /** Address of the sync server; empty = no cloud features. */
    var endpoint: String
        get() = prefs.getString("endpoint", SyncConfig.DEFAULT_ENDPOINT) ?: ""
        set(v) = prefs.edit().putString("endpoint", v).apply()

    /** True once the "back up your data?" welcome screen was answered, so it is only shown once. */
    var promptSeen: Boolean
        get() = prefs.getBoolean("prompt_seen", false)
        set(v) = prefs.edit().putBoolean("prompt_seen", v).apply()

    companion object {
        const val PREFS = "todo_account"
    }
}
