package com.todol.app.sync

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Plain HTTPS POST of a JSON body. The body is already encrypted / hashed by [SyncEngine]. */
class HttpTransport(private val urlProvider: () -> String) : Transport {
    /** True when the address answers like a Cockpit sync server (used by the "test connection" button). */
    fun ping(): Boolean = try {
        val conn = URL(urlProvider()).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        val text = try {
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else ""
        } finally {
            conn.disconnect()
        }
        JSONObject(text).optString("service") == "cockpit-sync"
    } catch (e: Exception) {
        false
    }

    override fun post(body: JSONObject): Reply {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlProvider()).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = try {
                JSONObject(text)
            } catch (e: Exception) {
                null
            }
            Reply(code, json)
        } catch (e: IOException) {
            Reply(0, null)
        } finally {
            conn?.disconnect()
        }
    }
}
