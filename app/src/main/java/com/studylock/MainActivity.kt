package com.studylock

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var root: LinearLayout
    private var statusView: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            statusView?.text = statusLine()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(24))
        }
        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() { super.onResume(); render(); handler.post(tick) }
    override fun onPause() { super.onPause(); handler.removeCallbacks(tick) }

    private fun locked() = !prefs.isUnlocked()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun statusLine(): String {
        val mins = prefs.focusMs() / 60_000L
        val done = prefs.doneTasks().count { it in prefs.tasks }
        val state = if (prefs.isUnlocked()) "UNLOCKED 🎉" else "LOCKED 🔒"
        return "$state\nFocus: $mins / ${prefs.requiredMin} min   Tasks: $done / ${prefs.tasks.size}"
    }

    private fun serviceEnabled(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(':').any { it.startsWith("$packageName/") && it.endsWith("LockService") }
    }

    private fun render() {
        root.removeAllViews()
        root.addView(label("StudyLock", 28f, true))

        if (!serviceEnabled()) {
            root.addView(label("Step 1: turn on the StudyLock accessibility service. Until then nothing is blocked.", 15f))
            root.addView(btn("Open accessibility settings") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        }

        statusView = label(statusLine(), 18f, true)
        root.addView(statusView)
        root.addView(btn(if (prefs.sessionActive()) "Stop focus session" else "Start focus session") {
            if (prefs.sessionActive()) prefs.stopSession() else prefs.startSession()
            render()
        })
        root.addView(label("Time only counts while a session is running (max 3h per session).", 12f))

        // --- daily goal ---
        root.addView(label("Daily focus goal (minutes)", 16f, true))
        val goal = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText(prefs.requiredMin.toString()) }
        root.addView(goal)
        root.addView(btn("Save goal") {
            val v = goal.text.toString().toIntOrNull() ?: return@btn
            if (locked() && v < prefs.requiredMin) toast("Locked: you can raise the goal, not lower it, until today's work is done.")
            else { prefs.requiredMin = v; render() }
        })

        // --- tasks ---
        root.addView(label("Today's tasks (long-press to delete)", 16f, true))
        val done = prefs.doneTasks()
        for (t in prefs.tasks) {
            root.addView(CheckBox(this).apply {
                text = t
                isChecked = t in done
                setOnCheckedChangeListener { _, c -> prefs.setDone(t, c); statusView?.text = statusLine() }
                setOnLongClickListener {
                    if (locked()) toast("Locked: tasks can't be deleted until today's work is done.")
                    else { prefs.removeTask(t); render() }
                    true
                }
            })
        }
        val newTask = EditText(this).apply { hint = "e.g. Finish the HackerRank assessment"; setSingleLine() }
        root.addView(newTask)
        root.addView(btn("Add task") { prefs.addTask(newTask.text.toString()); render() })

        // --- link ---
        root.addView(label("Link to your assessment / class (shown on the lock screen)", 16f, true))
        val url = EditText(this).apply { hint = "https://..."; setSingleLine(); setText(prefs.url) }
        root.addView(url)
        root.addView(btn("Save link") { prefs.url = url.text.toString(); toast("Saved") })

        // --- allowed apps ---
        root.addView(label("While locked, ONLY these ${prefs.allowed.size} apps (plus phone, SMS, keyboard, home screen) work. Everything else is blocked.", 16f, true))
        root.addView(btn("Choose allowed apps") { pickApps() })
    }

    private fun pickApps() {
        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        val current = prefs.allowed
        val checked = BooleanArray(apps.size) { apps[it].first in current }
        AlertDialog.Builder(this)
            .setTitle(if (locked()) "Locked: you can only remove allowed apps" else "Apps allowed while locked")
            .setMultiChoiceItems(apps.map { it.second }.toTypedArray(), checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("Save") { _, _ ->
                val chosen = apps.indices.filter { checked[it] }.map { apps[it].first }.toSet()
                prefs.allowed = if (locked()) current.intersect(chosen) else chosen
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
