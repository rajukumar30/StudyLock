package com.studylock

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

/**
 * Allow-list lock: while locked, every app is covered by the lock screen
 * except system essentials (launcher, keyboard, dialer, SMS, system UI) and
 * the apps in Prefs.allowed (YT Music by default).
 */
class LockService : AccessibilityService() {
    private lateinit var prefs: Prefs
    private var essentials: Set<String> = emptySet()

    override fun onServiceConnected() {
        prefs = Prefs(this)
        essentials = findEssentials()
    }

    private fun findEssentials(): Set<String> {
        val pm = packageManager
        val set = hashSetOf(packageName, "android", "com.android.systemui", "com.google.android.gms",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.android.incallui", "com.android.server.telecom", "com.samsung.android.incallui")
        val intents = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),     // launcher + recents
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:")),                     // dialer
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),                 // SMS app
            Intent(Intent.ACTION_VIEW, Uri.parse("content://contacts/people")) // contacts
        )
        for (i in intents) pm.queryIntentActivities(i, 0).forEach { set.add(it.activityInfo.packageName) }
        // keyboards, otherwise typing a message would trigger the lock
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList
            .forEach { set.add(it.packageName) }
        return set
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in essentials || pkg in prefs.allowed || prefs.isUnlocked()) return
        startActivity(
            Intent(this, BlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    override fun onInterrupt() {}
}
