package com.studylock

import android.content.Context
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** All state lives here. Focus time and ticked tasks reset every day. */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("studylock", Context.MODE_PRIVATE)

    companion object {
        const val MAX_SESSION_MS = 3L * 60 * 60 * 1000 // a forgotten timer counts at most 3h

        /** Apps usable while locked (user-editable). Everything else is blocked. */
        val DEFAULT_ALLOWED = setOf(
            "com.google.android.apps.youtube.music", // YT Music
            // phone / contacts
            "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer",
            "com.google.android.contacts", "com.android.contacts", "com.samsung.android.app.contacts",
            // messages (SMS)
            "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
            // settings (remove it in the picker if you want it blocked too)
            "com.android.settings"
        )
    }

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun loadCode(): List<CodeTask> = try {
        val a = JSONArray(sp.getString("code", "[]") ?: "[]")
        (0 until a.length()).map { CodeTask.fromJson(a.getJSONObject(it)) }
    } catch (e: Exception) { emptyList() }

    private fun storeCode(l: List<CodeTask>) {
        val a = JSONArray()
        l.forEach { a.put(it.toJson()) }
        sp.edit().putString("code", a.toString()).apply()
    }

    private fun rollover() {
        if (sp.getString("day", "") != today()) {
            val keep = loadCode().filter { !it.solved } // solved problems are cleared each new day
            sp.edit().putString("day", today()).putLong("focusMs", 0L)
                .putStringSet("done", emptySet()).putLong("sessionStart", 0L).apply()
            storeCode(keep)
        }
    }

    // ---- code problems ----
    var lcUser: String
        get() = sp.getString("lcUser", "") ?: ""
        set(v) = sp.edit().putString("lcUser", v.trim()).apply()
    var cfUser: String
        get() = sp.getString("cfUser", "") ?: ""
        set(v) = sp.edit().putString("cfUser", v.trim()).apply()
    var acUser: String
        get() = sp.getString("acUser", "") ?: ""
        set(v) = sp.edit().putString("acUser", v.trim()).apply()

    fun codeTasks(): List<CodeTask> { rollover(); return loadCode() }
    fun addCode(t: CodeTask) { val l = codeTasks(); if (l.none { it.id == t.id }) storeCode(l + t) }
    fun removeCode(t: CodeTask) = storeCode(codeTasks().filter { it.id != t.id })
    fun markSolved(ids: Set<String>) = storeCode(codeTasks().map { if (it.id in ids) it.copy(solved = true) else it })

    var allowed: Set<String>
        get() = sp.getStringSet("allowed", null)?.toSet() ?: DEFAULT_ALLOWED
        set(v) = sp.edit().putStringSet("allowed", HashSet(v)).apply()

    var requiredMin: Int
        get() = sp.getInt("requiredMin", 0)
        set(v) = sp.edit().putInt("requiredMin", v).apply()

    var url: String
        get() = sp.getString("url", "") ?: ""
        set(v) = sp.edit().putString("url", v.trim()).apply()

    val tasks: List<String>
        get() = (sp.getString("tasks", "") ?: "").split("\n").filter { it.isNotBlank() }

    fun addTask(t: String) {
        val title = t.trim().replace("\n", " ")
        if (title.isNotEmpty() && title !in tasks) sp.edit().putString("tasks", (tasks + title).joinToString("\n")).apply()
    }

    fun removeTask(t: String) {
        sp.edit().putString("tasks", (tasks - t).joinToString("\n")).apply()
    }

    fun doneTasks(): Set<String> {
        rollover()
        return sp.getStringSet("done", emptySet())?.toSet() ?: emptySet()
    }

    fun setDone(t: String, done: Boolean) {
        val d = doneTasks()
        sp.edit().putStringSet("done", HashSet(if (done) d + t else d - t)).apply()
    }

    // ---- focus timer ----
    fun sessionActive(): Boolean { rollover(); return sp.getLong("sessionStart", 0L) > 0L }

    private fun sessionMs(): Long {
        val s = sp.getLong("sessionStart", 0L)
        return if (s > 0L) minOf(System.currentTimeMillis() - s, MAX_SESSION_MS) else 0L
    }

    fun startSession() { rollover(); sp.edit().putLong("sessionStart", System.currentTimeMillis()).apply() }

    fun stopSession() {
        rollover()
        sp.edit().putLong("focusMs", sp.getLong("focusMs", 0L) + sessionMs()).putLong("sessionStart", 0L).apply()
    }

    fun focusMs(): Long { rollover(); return sp.getLong("focusMs", 0L) + sessionMs() }

    // ---- lock state ----
    fun isUnlocked(): Boolean {
        val needMs = requiredMin * 60_000L
        val t = tasks
        val code = codeTasks()
        if (needMs == 0L && t.isEmpty() && code.isEmpty()) return true // nothing configured -> nothing to earn
        return focusMs() >= needMs && doneTasks().containsAll(t) && code.all { it.solved }
    }
}
