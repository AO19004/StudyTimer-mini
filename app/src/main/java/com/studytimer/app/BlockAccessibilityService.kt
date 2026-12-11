package com.studytimer.app

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * اختیاری: تشخیص سریع‌تر برنامهٔ پیش‌زمینه.
 * فقط نام بستهٔ پنجرهٔ جدید خوانده می‌شود؛ هیچ متنی خوانده، ذخیره یا ارسال نمی‌شود.
 */
class BlockAccessibilityService : AccessibilityService() {

    companion object {
        fun enabled(ctx: Context): Boolean {
            val cn = ComponentName(ctx, BlockAccessibilityService::class.java)
            val v = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            return v.split(':').any { ComponentName.unflattenFromString(it) == cn }
        }
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (BlockCheck.shouldBlock(this, pkg)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            BlockCheck.launch(this, pkg)
        }
    }

    override fun onInterrupt() {}
}
