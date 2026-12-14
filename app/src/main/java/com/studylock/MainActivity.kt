package com.studylock

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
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
        val code = prefs.codeTasks()
        val state = if (prefs.isUnlocked()) "UNLOCKED 🎉" else "LOCKED 🔒"
        return "$state\nCode: ${code.count { it.solved }} / ${code.size}   Tasks: $done / ${prefs.tasks.size}   Focus: $mins / ${prefs.requiredMin} min"
    }

    private fun serviceEnabled(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(':').any { it.startsWith("$packageName/") && it.endsWith("LockService") }
    }

    private fun field(hint: String, value: String = "", url: Boolean = false) = EditText(this).apply {
        this.hint = hint
        setText(value)
        setSingleLine()
        if (url) inputType = InputType.TYPE_TEXT_VARIATION_URI
    }

    private fun render() {
        root.removeAllViews()
        root.addView(label("StudyLock", 28f, true))

        if (!serviceEnabled()) {
            root.addView(label("Step 1: turn on the StudyLock accessibility service. Until then nothing is blocked.", 15f))
            root.addView(btn("Open accessibility settings") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        }

        statusView = label(statusLine(), 17f, true)
        root.addView(statusView)

        // ---------------- code problems ----------------
        root.addView(label("Code problems to solve", 18f, true))
        val code = prefs.codeTasks()
        if (code.isEmpty()) root.addView(label("None yet. Add one below, or get suggestions from a lecture.", 14f))
        for (t in code) {
            root.addView(label((if (t.solved) "✅ " else "⬜ ") + t.label, 16f).apply {
                setOnClickListener {
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(t.url))) }
                    catch (e: Exception) { toast("No app can open ${t.url}") }
                }
                setOnLongClickListener {
                    if (locked()) toast("Locked: problems can't be removed until today's work is done.")
                    else { prefs.removeCode(t); render() }
                    true
                }
            })
        }
        root.addView(label("Tap a problem to open it, long-press to remove. Solve on any device; the app checks your account.", 12f))
        root.addView(btn("Check my solves now") { checkNow() })

        val addUrl = field("Paste a LeetCode / Codeforces / AtCoder problem link", url = true)
        root.addView(addUrl)
        root.addView(btn("Add problem") {
            val t = CodeTask.parseUrl(addUrl.text.toString())
            if (t == null) toast("Unsupported link. Use leetcode.com, codeforces.com or atcoder.jp problem links.")
            else { prefs.addCode(t); render() }
        })

        root.addView(label("Get problems from a lecture", 16f, true))
        val topic = field("YouTube lecture link, or a topic like \"binary search\"")
        root.addView(topic)
        root.addView(btn("Suggest problems") { suggest(topic.text.toString()) })

        root.addView(label("Your usernames (used only to look up accepted solutions)", 16f, true))
        val lc = field("LeetCode username", prefs.lcUser)
        val cf = field("Codeforces handle", prefs.cfUser)
        val ac = field("AtCoder username", prefs.acUser)
        listOf(lc, cf, ac).forEach { root.addView(it) }
        root.addView(btn("Save usernames") {
            prefs.lcUser = lc.text.toString(); prefs.cfUser = cf.text.toString(); prefs.acUser = ac.text.toString()
            toast("Saved")
        })

        // ---------------- optional: focus timer ----------------
        root.addView(label("Optional: focus timer", 18f, true))
        root.addView(btn(if (prefs.sessionActive()) "Stop focus session" else "Start focus session") {
            if (prefs.sessionActive()) prefs.stopSession() else prefs.startSession()
            render()
        })
        root.addView(label("Daily focus goal in minutes (0 = off)", 14f))
        val goal = field("0", prefs.requiredMin.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        root.addView(goal)
        root.addView(btn("Save goal") {
            val v = goal.text.toString().toIntOrNull() ?: return@btn
            if (locked() && v < prefs.requiredMin) toast("Locked: you can raise the goal, not lower it, until today's work is done.")
            else { prefs.requiredMin = v; render() }
        })

        // ---------------- optional: manual tasks ----------------
        root.addView(label("Optional: manual tasks (long-press to delete)", 18f, true))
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
        val newTask = field("e.g. Revise notes")
        root.addView(newTask)
        root.addView(btn("Add task") { prefs.addTask(newTask.text.toString()); render() })

        // ---------------- allowed apps ----------------
        root.addView(label("While locked, ONLY ${prefs.allowed.size} apps (plus phone, SMS, keyboard, home screen) work. Everything else is blocked.", 16f, true))
        root.addView(btn("Choose allowed apps") { pickApps() })
    }

    private fun checkNow() {
        toast("Checking…")
        Net.bg(this, { Checker.check(prefs) }) { r ->
            toast(r.getOrElse { "Check failed: ${it.message}" })
            render()
        }
    }

    private fun suggest(input: String) {
        if (input.isBlank()) { toast("Paste a YouTube link or type a topic, e.g. binary search"); return }
        AlertDialog.Builder(this)
            .setTitle("Difficulty")
            .setItems(arrayOf("Easy", "Medium", "Hard")) { _, level ->
                toast("Finding problems…")
                val exclude = prefs.codeTasks().map { it.id }.toSet()
                Net.bg(this, { Suggest.find(input, level, exclude) }) { r ->
                    r.fold({ showSuggestions(it) }, { toast(it.message ?: "Failed") })
                }
            }.show()
    }

    private fun showSuggestions(f: Found) {
        val checked = BooleanArray(f.tasks.size) { true }
        AlertDialog.Builder(this)
            .setTitle("Topic: ${f.topic}")
            .setMultiChoiceItems(f.tasks.map { it.label }.toTypedArray(), checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("Add to my list") { _, _ ->
                f.tasks.filterIndexed { i, _ -> checked[i] }.forEach { prefs.addCode(it) }
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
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
