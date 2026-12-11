package com.studytimer.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.EditText
import android.widget.Toast
import android.app.AlertDialog
import android.text.InputType
import org.json.JSONObject
import android.widget.TextView

/** صفحهٔ تمام‌صفحه که روی برنامهٔ مسدود می‌آید */
class BlockActivity : Activity() {

    private val h = Handler(Looper.getMainLooper())
    private lateinit var sub: TextView

    private fun fa(s: String): String = s.map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")

    private val tick = object : Runnable {
        override fun run() {
            if (!BlockState.active(this@BlockActivity)) {
                finish()
                return
            }
            val e = BlockState.studyEnd
            val now = System.currentTimeMillis()
            sub.text = if (e > now) {
                val min = ((e - now) + 59_999) / 60_000
                "باقی‌ماندهٔ جلسه: حدود " + fa(min.toString()) + " دقیقه"
            } else ""
            h.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BlockState.init(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#3B4A6B"))
            setPadding(64, 64, 64, 64)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val t = TextView(this).apply {
            text = if (BlockState.lockActive()) "قفل شخصی روشن است" else "الان زمان مطالعه است"
            textSize = 26f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        sub = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.parseColor("#D5DBEA"))
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 48)
        }
        val btn = Button(this).apply {
            text = "بازگشت به خانه"
            setOnClickListener { goHome() }
        }
        root.addView(t)
        root.addView(sub)
        root.addView(btn)
        if (PinStore.has(this) && !BlockState.lockActive()) {
            val pb = Button(this).apply {
                text = "باز کردن با پین والدین"
                setOnClickListener { askPin() }
            }
            root.addView(pb)
        }
        setContentView(root)
        h.post(tick)
    }

    private fun askPin() {
        val et = EditText(this)
        et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        et.hint = "پین"
        AlertDialog.Builder(this)
            .setMessage("پین والدین را وارد کنید؛ مسدودسازی ۱۰ دقیقه آزاد می‌شود.")
            .setView(et)
            .setPositiveButton("تأیید") { _, _ ->
                val r = JSONObject(PinStore.verify(this, et.text.toString().trim()))
                if (r.optBoolean("ok")) {
                    BlockState.unlock(this, 10 * 60_000L)
                    finish()
                } else {
                    val lock = r.optLong("lock")
                    val msg = if (lock > 0) "قفل شد؛ " + fa(lock.toString()) + " ثانیه صبر کنید"
                    else "پین اشتباه است؛ " + fa(r.optInt("left").toString()) + " تلاش مانده"
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun goHome() {
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
        }
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        goHome()
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
