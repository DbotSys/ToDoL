package com.todol.app.sync

import org.json.JSONObject

/** One answer from the sync server. [code] 0 means there was no connection at all. */
class Reply(val code: Int, val body: JSONObject?) {
    val ok: Boolean get() = code in 200..299 && body != null && body.optBoolean("ok", false)
}

interface Transport {
    /** Sends one request to the sync server. Blocking: call it off the main thread. */
    fun post(body: JSONObject): Reply
}

/** A signed-in account on this phone. The keys stay on the phone, they are never sent anywhere. */
data class Session(
    val username: String,
    val userId: String,
    val auth: ByteArray,
    val dataKey: ByteArray,
    /** Version of the cloud copy that this phone last saw. */
    val version: Int,
    /** Fingerprint of the data as of the last successful sync, to tell if there is anything new to upload. */
    val syncedDigest: String,
    val lastSyncAt: Long,
)

interface SessionStore {
    val session: Session?
}

sealed class Outcome {
    /**
     * Success. [merged] is the data this phone should now hold, or null when it is already up to date.
     * The caller must first put [merged] on the phone and only then save [newSession] (or forget the session
     * when [clearSession] is set). That order means a crash in between can never make the phone believe
     * it is in sync with the cloud while it still lacks what the cloud has.
     */
    data class Done(val merged: SyncDoc?, val newSession: Session? = null, val clearSession: Boolean = false) : Outcome()
    object BadCredentials : Outcome()
    object Exists : Outcome()
    object NotSignedIn : Outcome()
    object Offline : Outcome()
    /** The cloud copy can't be opened (damaged or encrypted with a different key). */
    object Corrupt : Outcome()
    /** The cloud copy was written by a newer version of the app. */
    object TooNew : Outcome()
    data class Locked(val retryAfterSec: Int) : Outcome()
    data class Failed(val code: Int) : Outcome()
}

/**
 * Account + sync logic with no Android in it, so it can be tested on a computer.
 * The phone keeps working from its own copy; this only registers / signs in and then merges that copy with the cloud one.
 */
class SyncEngine(
    private val transport: Transport,
    private val store: SessionStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val kdfIterations: Int = Crypto.KDF_ITERATIONS,
) {
    fun register(username: String, password: String, local: SyncDoc): Outcome {
        val keys = Crypto.deriveKeys(username, password, kdfIterations)
        val dataKey = Crypto.newDataKey()
        val doc = SyncMerge.canonical(local)
        val reply = transport.post(
            JSONObject()
                .put("op", "register")
                .put("id", keys.userId)
                .put("auth", Crypto.b64(keys.auth))
                .put("wrappedKey", Crypto.wrapKey(keys.kek, dataKey, keys.userId))
                .put("blob", Crypto.encryptDoc(dataKey, SyncDocJson.encode(doc), keys.userId))
        )
        if (reply.code == 409) return Outcome.Exists
        failure(reply)?.let { return it }
        return Outcome.Done(
            merged = null,
            newSession = Session(
                username = Crypto.normalizeUsername(username),
                userId = keys.userId,
                auth = keys.auth,
                dataKey = dataKey,
                version = reply.body?.optInt("version", 1) ?: 1,
                syncedDigest = digest(doc),
                lastSyncAt = clock(),
            ),
        )
    }

    /** Signs in and merges what is on this phone with what is in the account. */
    fun login(username: String, password: String, local: SyncDoc): Outcome {
        val keys = Crypto.deriveKeys(username, password, kdfIterations)
        val reply = transport.post(
            JSONObject().put("op", "login").put("id", keys.userId).put("auth", Crypto.b64(keys.auth))
        )
        failure(reply)?.let { return it }
        val body = reply.body ?: return Outcome.Failed(reply.code)
        val dataKey = Crypto.unwrapKey(keys.kek, body.optString("wrappedKey"), keys.userId) ?: return Outcome.Corrupt
        val remote = when (val d = open(dataKey, body.optString("blob"), keys.userId)) {
            is SyncDocJson.Decoded.Ok -> SyncMerge.canonical(d.doc)
            SyncDocJson.Decoded.TooNew -> return Outcome.TooNew
            SyncDocJson.Decoded.Invalid -> return Outcome.Corrupt
        }
        val session = Session(
            username = Crypto.normalizeUsername(username),
            userId = keys.userId,
            auth = keys.auth,
            dataKey = dataKey,
            version = body.optInt("version", 1),
            syncedDigest = digest(remote),
            lastSyncAt = clock(),
        )
        // Whatever this phone has that the account lacks gets uploaded by the normal sync
        val localCanon = SyncMerge.canonical(local)
        return syncLoop(session, localCanon, remote)
    }

    /** Pulls the cloud copy, merges it with [local] and uploads the result if the cloud lacks something. */
    fun sync(local: SyncDoc): Outcome {
        val s = store.session ?: return Outcome.NotSignedIn
        return syncLoop(s, SyncMerge.canonical(local), null)
    }

    /** The cloud copy as this phone last heard of it. */
    private class Remote(val doc: SyncDoc, val version: Int)

    /**
     * Normal case costs one request: nothing new here -> a cheap "anything new?" check;
     * something new here -> upload straight away and only if the cloud has moved on, merge and upload again.
     */
    private fun syncLoop(start: Session, localCanon: SyncDoc, startRemote: SyncDoc?): Outcome {
        var s = start
        var current = localCanon
        var remote: Remote? = startRemote?.let { Remote(it, s.version) }
        for (attempt in 0 until MAX_TRIES) {
            val known = remote
            if (known == null) {
                if (digest(current) != s.syncedDigest) {
                    // Optimistic upload: succeeds unless another phone uploaded since we last looked
                    val push = push(s, s.version, current)
                    if (push.code == 409) {
                        remote = when (val got = remoteFrom(push, s)) {
                            is Got.Doc -> got.remote
                            Got.TooNew -> return Outcome.TooNew
                            Got.Corrupt -> return Outcome.Corrupt
                        }
                        continue
                    }
                    failure(push)?.let { return it }
                    val v = push.body?.optInt("version", s.version + 1) ?: (s.version + 1)
                    return Outcome.Done(null, s.copy(version = v, syncedDigest = digest(current), lastSyncAt = clock()))
                }
                val reply = transport.post(
                    JSONObject().put("op", "pull").put("id", s.userId).put("auth", Crypto.b64(s.auth)).put("known", s.version)
                )
                failure(reply)?.let { return it }
                val body = reply.body ?: return Outcome.Failed(reply.code)
                if (body.optBoolean("same", false)) {
                    return Outcome.Done(null, s.copy(version = body.optInt("version", s.version), lastSyncAt = clock()))
                }
                remote = when (val got = remoteFrom(reply, s)) {
                    is Got.Doc -> got.remote
                    Got.TooNew -> return Outcome.TooNew
                    Got.Corrupt -> return Outcome.Corrupt
                }
                continue
            }

            // We hold the cloud copy: merge it with ours
            val merged = SyncMerge.merge(current, known.doc, clock())
            val mergedDigest = digest(merged)
            val changedHere = merged != localCanon
            if (mergedDigest == digest(known.doc)) {
                return Outcome.Done(
                    if (changedHere) merged else null,
                    s.copy(version = known.version, syncedDigest = mergedDigest, lastSyncAt = clock()),
                )
            }
            val push = push(s, known.version, merged)
            if (push.code == 409) {
                current = merged
                remote = when (val got = remoteFrom(push, s)) {
                    is Got.Doc -> got.remote
                    Got.TooNew -> return Outcome.TooNew
                    Got.Corrupt -> return Outcome.Corrupt
                }
                continue
            }
            failure(push)?.let { return it }
            val v = push.body?.optInt("version", known.version + 1) ?: (known.version + 1)
            return Outcome.Done(
                if (changedHere) merged else null,
                s.copy(version = v, syncedDigest = mergedDigest, lastSyncAt = clock()),
            )
        }
        return Outcome.Failed(409)
    }

    private fun push(s: Session, base: Int, doc: SyncDoc): Reply = transport.post(
        JSONObject()
            .put("op", "push")
            .put("id", s.userId)
            .put("auth", Crypto.b64(s.auth))
            .put("base", base)
            .put("blob", Crypto.encryptDoc(s.dataKey, SyncDocJson.encode(doc), s.userId))
    )

    private sealed class Got {
        class Doc(val remote: Remote) : Got()
        object TooNew : Got()
        object Corrupt : Got()
    }

    /** Reads the cloud copy out of a "pull" answer or a "someone got there first" answer. */
    private fun remoteFrom(reply: Reply, s: Session): Got {
        val body = reply.body ?: return Got.Corrupt
        val blob = body.optString("blob")
        if (blob.isEmpty()) return Got.Corrupt
        return when (val d = open(s.dataKey, blob, s.userId)) {
            is SyncDocJson.Decoded.Ok -> Got.Doc(Remote(SyncMerge.canonical(d.doc), body.optInt("version", s.version)))
            SyncDocJson.Decoded.TooNew -> Got.TooNew
            SyncDocJson.Decoded.Invalid -> Got.Corrupt
        }
    }

    /** Sets a new password. The data key stays the same, only the lock around it changes. */
    fun changePassword(newPassword: String): Outcome {
        val s = store.session ?: return Outcome.NotSignedIn
        val nk = Crypto.deriveKeys(s.username, newPassword, kdfIterations)
        val reply = transport.post(
            JSONObject()
                .put("op", "changeAuth")
                .put("id", s.userId)
                .put("auth", Crypto.b64(s.auth))
                .put("newAuth", Crypto.b64(nk.auth))
                .put("wrappedKey", Crypto.wrapKey(nk.kek, s.dataKey, s.userId))
        )
        failure(reply)?.let { return it }
        return Outcome.Done(null, s.copy(auth = nk.auth))
    }

    /** Deletes the cloud copy and signs out. Data on this phone stays. */
    fun deleteAccount(): Outcome {
        val s = store.session ?: return Outcome.NotSignedIn
        val reply = transport.post(JSONObject().put("op", "delete").put("id", s.userId).put("auth", Crypto.b64(s.auth)))
        failure(reply)?.let { return it }
        return Outcome.Done(null, clearSession = true)
    }

    private fun failure(reply: Reply): Outcome? = when {
        reply.code == 0 -> Outcome.Offline
        reply.code == 401 -> Outcome.BadCredentials
        reply.code == 423 || reply.code == 429 -> Outcome.Locked(reply.body?.optInt("retryAfter", 60) ?: 60)
        reply.ok -> null
        else -> Outcome.Failed(reply.code)
    }

    private fun open(dataKey: ByteArray, blob: String, userId: String): SyncDocJson.Decoded {
        val json = Crypto.decryptDoc(dataKey, blob, userId) ?: return SyncDocJson.Decoded.Invalid
        return SyncDocJson.decode(json)
    }

    companion object {
        private const val MAX_TRIES = 4

        fun digest(doc: SyncDoc): String =
            Crypto.sha256(SyncDocJson.encode(SyncMerge.canonical(doc)).toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}
