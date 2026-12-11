package com.studytimer.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** گزارش رویدادهای مهم برای والد؛ فقط روی همین گوشی ذخیره می‌شود */
object EventLog {
    private const val PREF = "st_log"
    private const val MAX = 300

    @Synchronized
    fun add(ctx: Context, k: String, a: String) {
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val arr = try { JSONArray(sp.getString("l", "[]")) } catch (e: Exception) { JSONArray() }
        arr.put(JSONObject().put("t", System.currentTimeMillis()).put("k", k).put("a", a))
        val out = if (arr.length() > MAX) {
            val n = JSONArray()
            for (i in arr.length() - MAX until arr.length()) n.put(arr.get(i))
            n
        } else arr
        sp.edit().putString("l", out.toString()).apply()
    }

    fun list(ctx: Context): String = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("l", "[]") ?: "[]"

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
