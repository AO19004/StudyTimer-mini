package com.studytimer.app

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * پین والدین: فقط هش با نمک (PBKDF2-SHA256) ذخیره می‌شود، نه متن ساده.
 * بعد از هر ۵ تلاش اشتباه، قفل ۱ دقیقه‌ای و دفعه‌های بعد دو برابر.
 */
object PinStore {
    private const val PREF = "st_pin"
    private const val ITER = 60000

    private fun sp(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun has(c: Context): Boolean = sp(c).contains("hash")

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITER, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun validFormat(pin: String): Boolean = Regex("^[0-9]{4,6}$").matches(pin)

    fun set(c: Context, pin: String) {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        sp(c).edit()
            .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("hash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP))
            .putInt("fails", 0).putInt("level", 0).putLong("lock", 0L)
            .apply()
    }

    fun remove(c: Context) {
        sp(c).edit().clear().apply()
    }

    private fun res(ok: Boolean, lockSec: Long, left: Int): String =
        JSONObject().put("ok", ok).put("lock", lockSec).put("left", left).toString()

    /** نتیجه: {"ok":bool,"lock":ثانیه‌های قفل,"left":تلاش‌های باقی‌مانده} */
    fun verify(c: Context, pin: String): String {
        val p = sp(c)
        if (!p.contains("hash")) return res(true, 0, 0)
        val now = System.currentTimeMillis()
        val lock = p.getLong("lock", 0L)
        if (now < lock) return res(false, (lock - now + 999) / 1000, 0)
        val ok = try {
            val salt = Base64.decode(p.getString("salt", "") ?: "", Base64.NO_WRAP)
            val want = Base64.decode(p.getString("hash", "") ?: "", Base64.NO_WRAP)
            MessageDigest.isEqual(hash(pin, salt), want)
        } catch (e: Exception) {
            false
        }
        if (ok) {
            p.edit().putInt("fails", 0).putInt("level", 0).putLong("lock", 0L).apply()
            return res(true, 0, 0)
        }
        val fails = p.getInt("fails", 0) + 1
        if (fails >= 5) {
            val level = p.getInt("level", 0)
            val ms = 60_000L shl minOf(level, 10)
            p.edit().putInt("fails", 0).putInt("level", level + 1).putLong("lock", now + ms).apply()
            return res(false, ms / 1000, 0)
        }
        p.edit().putInt("fails", fails).apply()
        return res(false, 0, 5 - fails)
    }
}
