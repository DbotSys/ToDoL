package com.todol.app.sync

/**
 * Where the sync server lives (see server/README.md). The address can also be typed in inside the app,
 * so moving to another server never needs a new version of the app.
 */
object SyncConfig {
    const val DEFAULT_ENDPOINT = "https://cockpit-sync.danieldasharon.workers.dev/"

    /** Only HTTPS addresses are accepted, so nothing travels in the clear. */
    fun normalize(raw: String): String? {
        val t = raw.trim().trimEnd('/')
        return if (t.startsWith("https://", ignoreCase = true) && t.length > 12 && !t.contains(' ')) "$t/" else null
    }
}
