package com.studylock

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Toast

class BlockActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        val p = Prefs(this)
        if (p.isUnlocked()) { finish(); return }

        val left = (p.requiredMin - (p.focusMs() / 60_000L).toInt()).coerceAtLeast(0)
        val open = p.tasks.filter { it !in p.doneTasks() }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        col.addView(label("🔒 Locked", 32f, true))
        col.addView(label("Finish your work first, then come back.", 16f))
        if (left > 0) col.addView(label("• $left more focus minutes", 18f))
        open.forEach { col.addView(label("• $it", 18f)) }

        if (p.url.isNotBlank()) col.addView(btn("Open my assessment / class") { openUrl(p.url) })
        col.addView(btn("Open StudyLock (start timer / tick tasks)") {
            startActivity(Intent(this, MainActivity::class.java)); finish()
        })
        col.addView(btn("Go home") { goHome() })
        setContentView(col)
    }

    private fun openUrl(raw: String) {
        val u = if (raw.startsWith("http")) raw else "https://$raw"
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))); finish() }
        catch (e: Exception) { Toast.makeText(this, "Can't open that link", Toast.LENGTH_SHORT).show() }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    @Deprecated("Back also goes home so the blocked app is never revealed")
    override fun onBackPressed() = goHome()
}
