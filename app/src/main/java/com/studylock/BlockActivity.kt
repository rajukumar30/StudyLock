package com.studylock

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

class BlockActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        val p = Prefs(this)
        if (p.isUnlocked()) { finish(); return }

        val left = (p.requiredMin - (p.focusMs() / 60_000L).toInt()).coerceAtLeast(0)
        val open = p.tasks.filter { it !in p.doneTasks() }
        val code = p.codeTasks().filter { !it.solved }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        col.addView(label("🔒 Locked", 32f, true))
        col.addView(label("Finish your work first, then come back.", 16f))
        code.forEach { col.addView(label("• Solve ${it.label}", 18f)) }
        if (left > 0) col.addView(label("• $left more focus minutes", 18f))
        open.forEach { col.addView(label("• $it", 18f)) }

        if (code.isNotEmpty()) col.addView(btn("I solved it - check now") { check() })
        col.addView(btn("Open StudyLock") { startActivity(Intent(this, MainActivity::class.java)); finish() })
        col.addView(btn("Go home") { goHome() })
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(col) })
    }

    private fun check() {
        Toast.makeText(this, "Checking…", Toast.LENGTH_SHORT).show()
        Net.bg(this, { Checker.check(Prefs(this)) }) { r ->
            Toast.makeText(this, r.getOrElse { "Check failed: ${it.message}" }, Toast.LENGTH_LONG).show()
            build()
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    @Deprecated("Back also goes home so the blocked app is never revealed")
    override fun onBackPressed() = goHome()
}
