package com.todol.app.sync

import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Everything derived from "username + password".
 * Only [userId] and [auth] are ever sent to the server, and [auth] is just a proof that you know the
 * password: it cannot be turned back into the password or into the key that opens the data.
 */
class AccountKeys(val userId: String, val auth: ByteArray, val kek: ByteArray)

/**
 * Zero-knowledge crypto for the cloud copy:
 *  - password --PBKDF2-HMAC-SHA256 (600k rounds)--> master key --HMAC--> [auth key] and [key-encryption key]
 *  - a random data key encrypts the data (AES-256-GCM); the key-encryption key only wraps that data key
 * The server stores ciphertext and a hash of the auth key. Without the password nobody can read the data.
 */
object Crypto {
    const val KDF_ITERATIONS = 600_000
    private const val AAD_BLOB = "cockpit/v1/blob|"
    private const val AAD_KEY = "cockpit/v1/key|"
    private val rng = SecureRandom()

    fun normalizeUsername(raw: String): String =
        Normalizer.normalize(raw.trim(), Normalizer.Form.NFKC).lowercase(Locale.ROOT)

    fun deriveKeys(username: String, password: String, iterations: Int = KDF_ITERATIONS): AccountKeys {
        val u = normalizeUsername(username)
        val salt = sha256("cockpit/v1/salt/$u".toByteArray(Charsets.UTF_8))
        val pw = Normalizer.normalize(password, Normalizer.Form.NFKC).toByteArray(Charsets.UTF_8)
        val master = pbkdf2Sha256(pw, salt, iterations)
        val userId = b64(sha256("cockpit/v1/id/$u".toByteArray(Charsets.UTF_8)))
        return AccountKeys(
            userId = userId,
            auth = hmac(master, "cockpit/v1/auth"),
            kek = hmac(master, "cockpit/v1/kek"),
        )
    }

    fun newDataKey(): ByteArray = ByteArray(32).also { rng.nextBytes(it) }

    // ---- the data key, wrapped by the password-derived key -------------------------------------

    fun wrapKey(kek: ByteArray, dataKey: ByteArray, userId: String): String =
        b64(seal(kek, dataKey, AAD_KEY + userId))

    fun unwrapKey(kek: ByteArray, wrapped: String, userId: String): ByteArray? =
        unb64(wrapped)?.let { open(kek, it, AAD_KEY + userId) }

    // ---- the data itself -----------------------------------------------------------------------

    /** JSON text -> gzip -> AES-GCM -> base64url. */
    fun encryptDoc(dataKey: ByteArray, json: String, userId: String): String =
        b64(seal(dataKey, gzip(json.toByteArray(Charsets.UTF_8)), AAD_BLOB + userId))

    /** Null when the blob is damaged, was tampered with, or was encrypted with another key. */
    fun decryptDoc(dataKey: ByteArray, blob: String, userId: String): String? {
        val plain = unb64(blob)?.let { open(dataKey, it, AAD_BLOB + userId) } ?: return null
        return try {
            String(gunzip(plain), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    // ---- backup file: the same envelope, keyed by a password that belongs to the file ----------------

    /** Password (any text) + random salt -> 32-byte key for [encryptWithKey] / [decryptWithKey]. */
    fun keyFromPassword(password: String, salt: ByteArray, iterations: Int): ByteArray =
        pbkdf2Sha256(Normalizer.normalize(password, Normalizer.Form.NFKC).toByteArray(Charsets.UTF_8), salt, iterations)

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { rng.nextBytes(it) }

    /** JSON text -> gzip -> AES-GCM. [aad] is authenticated but not stored (the caller rebuilds it). */
    fun encryptWithKey(key: ByteArray, json: String, aad: String): ByteArray =
        seal(key, gzip(json.toByteArray(Charsets.UTF_8)), aad)

    /** Null when the key is wrong or the bytes were damaged / changed. */
    fun decryptWithKey(key: ByteArray, sealed: ByteArray, aad: String): String? {
        val plain = open(key, sealed, aad) ?: return null
        return try {
            String(gunzip(plain), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    // ---- building blocks -----------------------------------------------------------------------

    /** Own PBKDF2 loop (single 32-byte block) so the result never depends on a platform provider's quirks. */
    internal fun pbkdf2Sha256(password: ByteArray, salt: ByteArray, iterations: Int): ByteArray {
        require(password.isNotEmpty()) { "empty password" }
        require(iterations >= 1)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        mac.update(salt)
        mac.update(byteArrayOf(0, 0, 0, 1))
        var u = mac.doFinal()
        val t = u.copyOf()
        for (i in 2..iterations) {
            u = mac.doFinal(u)
            for (j in t.indices) t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
        }
        return t
    }

    internal fun hmac(key: ByteArray, label: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(label.toByteArray(Charsets.UTF_8))
    }

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    /** format: 0x01 | 12-byte random nonce | ciphertext+tag */
    internal fun seal(key: ByteArray, plain: ByteArray, aad: String): ByteArray {
        val nonce = ByteArray(12).also { rng.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return byteArrayOf(1) + nonce + c.doFinal(plain)
    }

    internal fun open(key: ByteArray, sealed: ByteArray, aad: String): ByteArray? {
        if (sealed.size < 1 + 12 + 16 || sealed[0] != 1.toByte()) return null
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed.copyOfRange(1, 13)))
            c.updateAAD(aad.toByteArray(Charsets.UTF_8))
            c.doFinal(sealed, 13, sealed.size - 13)
        } catch (e: GeneralSecurityException) {
            null
        }
    }

    private fun gzip(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(data) }
        return out.toByteArray()
    }

    private fun gunzip(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPInputStream(data.inputStream()).use { input ->
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                require(total <= MAX_PLAIN_BYTES) { "too large" }
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray()
    }

    private const val MAX_PLAIN_BYTES = 64 * 1024 * 1024

    fun b64(data: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(data)

    fun unb64(text: String): ByteArray? = try {
        Base64.getUrlDecoder().decode(text)
    } catch (e: IllegalArgumentException) {
        null
    }
}
