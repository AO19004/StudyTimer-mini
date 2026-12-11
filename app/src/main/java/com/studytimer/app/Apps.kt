package com.studytimer.app

import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/** فهرست برنامه‌ها و برنامه‌های ضروری که هرگز مسدود نمی‌شوند */
object Apps {
    private val FIXED = listOf(
        "android", "com.android.settings", "com.android.phone", "com.android.dialer", "com.google.android.dialer",
        "com.samsung.android.dialer", "com.android.contacts", "com.google.android.contacts",
        "com.samsung.android.contacts", "com.android.mms", "com.google.android.apps.messaging",
        "com.samsung.android.messaging", "com.android.emergency", "com.android.systemui",
        "com.android.packageinstaller", "com.google.android.packageinstaller",
        "com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.android.intentresolver"
    )

    fun skip(ctx: Context): Set<String> {
        val s = HashSet<String>(FIXED)
        s.add(ctx.packageName)
        try {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            for (r in ctx.packageManager.queryIntentActivities(home, 0)) s.add(r.activityInfo.packageName)
        } catch (e: Exception) {
        }
        try {
            (ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).defaultDialerPackage?.let { s.add(it) }
        } catch (e: Exception) {
        }
        try {
            Telephony.Sms.getDefaultSmsPackage(ctx)?.let { s.add(it) }
        } catch (e: Exception) {
        }
        try {
            val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            for (m in imm.enabledInputMethodList) s.add(m.packageName)
        } catch (e: Exception) {
        }
        return s
    }

    fun launchable(ctx: Context): Set<String> {
        val li = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return try {
            ctx.packageManager.queryIntentActivities(li, 0).map { it.activityInfo.packageName }.toSet()
        } catch (e: Exception) {
            emptySet()
        }
    }

    fun label(ctx: Context, pkg: String): String {
        return try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
    }
}
