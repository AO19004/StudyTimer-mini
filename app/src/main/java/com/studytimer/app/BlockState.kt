package com.studytimer.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** وضعیت مسدودسازی: فهرست برنامه‌ها، حالت، پنجره‌های زمانی و فعال‌بودن جلسهٔ مطالعه */
object BlockState {
    private const val PREF = "st_blk"

    class Cfg(val on: Boolean, val mode: String, val type: String, val list: Set<String>, val win: List<LongArray>)

    @Volatile private var cache: Cfg? = null
    @Volatile private var loaded = false
    @Volatile var study = false
    @Volatile var studyEnd = 0L // 0 = نامشخص (مثلاً هنگام مکث)
    @Volatile var unlockUntil = 0L // باز شدن موقت با پین والدین
    @Volatile var lockPersonal = false // قفل شخصی: حتی پین هم باز نمی‌کند
    @Volatile var studyWin: List<LongArray>? = null // پنجره‌های مطالعه؛ در استراحت بیرون از پنجره‌ها باز است

    fun init(ctx: Context) {
        if (loaded) return
        loaded = true
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        study = sp.getBoolean("study", false)
        studyEnd = sp.getLong("end", 0L)
        unlockUntil = sp.getLong("unlock", 0L)
        lockPersonal = sp.getBoolean("lock", false)
        studyWin = parseWin(sp.getString("win", null))
    }

    private fun parseWin(j: String?): List<LongArray>? {
        if (j == null) return null
        return try {
            val a = JSONArray(j)
            val l = ArrayList<LongArray>()
            for (i in 0 until a.length()) {
                val x = a.getJSONObject(i)
                l.add(longArrayOf(x.getLong("s"), x.getLong("e")))
            }
            l
        } catch (e: Exception) {
            null
        }
    }

    fun unlock(ctx: Context, ms: Long) {
        init(ctx)
        unlockUntil = System.currentTimeMillis() + ms
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putLong("unlock", unlockUntil).apply()
    }

    private fun parse(json: String): Cfg {
        val o = JSONObject(json)
        val l = HashSet<String>()
        val a = o.optJSONArray("list")
        if (a != null) for (i in 0 until a.length()) l.add(a.getString(i))
        val w = ArrayList<LongArray>()
        val wa = o.optJSONArray("win")
        if (wa != null) for (i in 0 until wa.length()) {
            val x = wa.getJSONObject(i)
            w.add(longArrayOf(x.getLong("s"), x.getLong("e")))
        }
        return Cfg(o.optBoolean("on", true), o.optString("mode", "study"), o.optString("type", "block"), l, w)
    }

    fun setConfig(ctx: Context, json: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("cfg", json).apply()
        cache = try { parse(json) } catch (e: Exception) { null }
    }

    fun cfg(ctx: Context): Cfg {
        cache?.let { return it }
        val j = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("cfg", null)
        val c = try { if (j != null) parse(j) else null } catch (e: Exception) { null }
            ?: Cfg(false, "study", "block", emptySet(), emptyList())
        cache = c
        return c
    }

    /** win: آرایهٔ JSON از {"s","e"} (فقط زمان‌های مطالعه) یا null یعنی کل جلسه */
    fun setStudy(ctx: Context, on: Boolean, end: Long, lock: Boolean, winJson: String?) {
        loaded = true
        study = on
        studyEnd = end
        lockPersonal = on && lock
        studyWin = if (on) parseWin(winJson) else null
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putBoolean("study", on).putLong("end", end)
            .putBoolean("lock", lockPersonal).putString("win", if (on) winJson else null)
            .apply()
    }

    fun sessionOn(): Boolean = studyOn()

    /** قفل شخصی فعال است: پین والدین هم نمی‌تواند باز کند */
    fun lockActive(): Boolean = lockPersonal && studyOn()

    private fun inStudyTime(now: Long): Boolean {
        if (!studyOn()) return false
        val w = studyWin ?: return true
        return w.any { now >= it[0] && now <= it[1] }
    }

    /** جلسهٔ مطالعه در حال اجراست (اگر زمان پایان گذشته باشد، دیگر فعال حساب نمی‌شود) */
    private fun studyOn(): Boolean = study && (studyEnd == 0L || System.currentTimeMillis() <= studyEnd + 5000)

    /** الان باید مسدود کرد؟ */
    fun active(ctx: Context): Boolean {
        val c = cfg(ctx)
        if (c.type != "allow" && c.list.isEmpty()) return false
        if (!c.on && !lockActive()) return false
        val now = System.currentTimeMillis()
        if (now < unlockUntil && !lockActive()) return false
        if (lockActive()) return inStudyTime(now) || (c.mode == "always")
        return when (c.mode) {
            "always" -> true
            "plan" -> inStudyTime(now) || c.win.any { now >= it[0] && now <= it[1] }
            else -> inStudyTime(now)
        }
    }

    /** سرویس پایش باید روشن بماند؟ */
    fun shouldRun(ctx: Context): Boolean {
        val c = cfg(ctx)
        if (c.type != "allow" && c.list.isEmpty()) return false
        if (!c.on && !lockActive()) return false
        return c.mode != "study" || studyOn()
    }
}
