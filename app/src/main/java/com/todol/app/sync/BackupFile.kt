package com.todol.app.sync

import java.nio.ByteBuffer

/**
 * An encrypted backup of everything in the app, as one file you can keep anywhere (Drive, email, a USB stick).
 * Works without any server and without an account. It is opened only with the password chosen when it was saved.
 *
 * Layout: magic (16 bytes) | PBKDF2 rounds (4 bytes) | salt (16 bytes) | AES-256-GCM sealed data.
 * The header is part of what the encryption authenticates, so changing any byte of it makes the file unreadable.
 */
object BackupFile {
    private val MAGIC = "COCKPIT-BACKUP-01".toByteArray(Charsets.US_ASCII).copyOf(16)
    private const val SALT_BYTES = 16
    private const val HEADER = 16 + 4 + SALT_BYTES
    private const val MAX_ITERATIONS = 5_000_000

    /** Biggest file we agree to read, so a wrong pick (a video, say) can't exhaust memory. */
    const val MAX_FILE_BYTES = 32 * 1024 * 1024

    sealed class Result {
        data class Ok(val doc: SyncDoc) : Result()

        /** Wrong password, or the file was damaged / changed (these two look the same on purpose). */
        object WrongPasswordOrDamaged : Result()

        /** Not a Cockpit backup at all. */
        object NotBackup : Result()

        /** Saved by a newer version of the app. */
        object TooNew : Result()
    }

    fun encode(doc: SyncDoc, password: String, iterations: Int = Crypto.KDF_ITERATIONS): ByteArray {
        require(password.isNotEmpty()) { "empty password" }
        val salt = Crypto.randomBytes(SALT_BYTES)
        val header = header(iterations, salt)
        val key = Crypto.keyFromPassword(password, salt, iterations)
        val sealed = Crypto.encryptWithKey(key, SyncDocJson.encode(doc), aad(header))
        return header + sealed
    }

    /** Reads a stream fully, or returns null when it is bigger than [MAX_FILE_BYTES]. */
    fun readCapped(input: java.io.InputStream): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            total += n
            if (total > MAX_FILE_BYTES) return null
            out.write(chunk, 0, n)
        }
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray, password: String): Result {
        if (password.isEmpty()) return Result.WrongPasswordOrDamaged
        if (bytes.size < HEADER + 29 || !bytes.copyOfRange(0, 16).contentEquals(MAGIC)) return Result.NotBackup
        val iterations = ByteBuffer.wrap(bytes, 16, 4).int
        if (iterations < 1 || iterations > MAX_ITERATIONS) return Result.NotBackup
        val header = bytes.copyOfRange(0, HEADER)
        val salt = bytes.copyOfRange(20, HEADER)
        val key = Crypto.keyFromPassword(password, salt, iterations)
        val json = Crypto.decryptWithKey(key, bytes.copyOfRange(HEADER, bytes.size), aad(header))
            ?: return Result.WrongPasswordOrDamaged
        return when (val d = SyncDocJson.decode(json)) {
            is SyncDocJson.Decoded.Ok -> Result.Ok(d.doc)
            SyncDocJson.Decoded.TooNew -> Result.TooNew
            SyncDocJson.Decoded.Invalid -> Result.WrongPasswordOrDamaged
        }
    }

    private fun header(iterations: Int, salt: ByteArray): ByteArray =
        MAGIC + ByteBuffer.allocate(4).putInt(iterations).array() + salt

    private fun aad(header: ByteArray) = "cockpit/v1/backup|" + Crypto.b64(header)
}
