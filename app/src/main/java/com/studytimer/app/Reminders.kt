package com.studytimer.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray

/** زمان‌بندی یادآورهای شروع درس با AlarmManager. فهرست از صفحه می‌آید و برای بعد از ریبوت ذخیره می‌شود. */
object Reminders {
    private const val PREF = "st_rem"

    private fun pi(ctx: Context, id: Int, title: String, body: String): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java)
            .putExtra("id", id).putExtra("title", title).putExtra("body", body)
        return PendingIntent.getBroadcast(
            ctx, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** json: [{"id":int,"t":epochMs,"title":"..","body":".."}, ...] */
    fun save(ctx: Context, json: String) {
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        cancelAll(ctx)
        sp.edit().putString("list", json).apply()
        apply(ctx)
    }

    private fun cancelAll(ctx: Context) {
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            val a = JSONArray(sp.getString("list", "[]") ?: "[]")
            for (k in 0 until a.length()) {
                val o = a.getJSONObject(k)
                am.cancel(pi(ctx, o.getInt("id"), "", ""))
            }
        } catch (e: Exception) {
        }
    }

    /** بعد از ذخیره یا بعد از ریبوت صدا زده می‌شود */
    fun apply(ctx: Context) {
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = System.currentTimeMillis()
        try {
            val a = JSONArray(sp.getString("list", "[]") ?: "[]")
            for (k in 0 until a.length()) {
                val o = a.getJSONObject(k)
                val t = o.getLong("t")
                if (t <= now) continue
                val p = pi(ctx, o.getInt("id"), o.optString("title"), o.optString("body"))
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p)
            }
        } catch (e: Exception) {
        }
    }
}
