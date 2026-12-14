package com.studylock

import android.app.Activity
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Net {
    private fun call(url: String, body: String?): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 25000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) StudyLock")
        c.setRequestProperty("Accept", "application/json")
        if (body != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Referer", "https://leetcode.com/")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw IOException("HTTP $code ${text.take(120)}")
        return text
    }

    fun get(url: String): String = call(url, null)
    fun postJson(url: String, body: String): String = call(url, body)

    /** Run [work] off the main thread and deliver the result on it. */
    fun <T> bg(act: Activity, work: () -> T, done: (Result<T>) -> Unit) {
        Thread {
            val r = runCatching { work() }
            act.runOnUiThread { done(r) }
        }.start()
    }
}
