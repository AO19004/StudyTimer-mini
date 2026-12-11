package com.studytimer.app

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.Toast

/** تصمیم‌گیری مشترک بین BlockAccessibilityService */
object BlockCheck {
    private var launchSet: Set<String> = emptySet()
    private var skipSet: Set<String> = emptySet()
    private var at = 0L
    private var lastLaunch = 0L
    private val lastLog = HashMap<String, Long>()

    @Synchronized
    private fun refresh(ctx: Context) {
        val n = SystemClock.elapsedRealtime()
        if (n - at > 30_000 || launchSet.isEmpty()) {
            at = n
            launchSet = Apps.launchable(ctx)
            skipSet = Apps.skip(ctx)
        }
    }

    fun shouldBlock(ctx: Context, pkg: String): Boolean {
        if (pkg.isEmpty() || pkg == ctx.packageName) return false
        BlockState.init(ctx)
        if (!BlockState.active(ctx)) return false
        refresh(ctx)
        if (pkg in skipSet) return false
        val c = BlockState.cfg(ctx)
        return if (c.type == "allow") (pkg in launchSet && pkg !in c.list) else pkg in c.list
    }

    fun launch(ctx: Context, pkg: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastLaunch < 1200) return
        lastLaunch = now
        if (now - (lastLog[pkg] ?: 0L) > 10_000) {
            lastLog[pkg] = now
            EventLog.add(ctx, "blocked", Apps.label(ctx, pkg))
        }
        try {
            Toast.makeText(ctx, "الان زمان مطالعه است", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
        }
        try {
            ctx.startActivity(
                Intent(ctx, BlockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            )
        } catch (e: Exception) {
        }
    }

    fun onForeground(ctx: Context, pkg: String) {
        if (shouldBlock(ctx, pkg)) launch(ctx, pkg)
    }
}
