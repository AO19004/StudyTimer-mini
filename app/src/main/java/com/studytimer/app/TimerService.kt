package com.studytimer.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.sin

/**
 * سرویس پیش‌زمینه‌ی تایمر مطالعه (مرحله‌های مطالعه و استراحت).
 * برنامه‌ی زمانی (cue ها با زمان مطلق) را از صفحه می‌گیرد و حتی با خاموش‌بودن صفحه بوق و لرزش را اجرا می‌کند.
 */
@Suppress("DEPRECATION")
class TimerService : Service() {

    private val h = Handler(Looper.getMainLooper())
    private var wl: PowerManager.WakeLock? = null
    private var title = ""
    private var mute = false
    private var vibOn = true
    private var started = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") {
            shutdown(); return START_NOT_STICKY
        }
        val json = intent?.getStringExtra("json")
        if (json == null) {
            shutdown(); return START_NOT_STICKY
        }
        try {
            val o = JSONObject(json)
            title = o.optString("title", "تایمر مطالعه")
            mute = o.optBoolean("mute", false)
            vibOn = o.optBoolean("vib", true)
            h.removeCallbacksAndMessages(null)
            if (!started) {
                started = true
                startFg(notif(title, "در حال اجرا"))
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "studytimer:timer").apply {
                    setReferenceCounted(false); acquire(8 * 60 * 60 * 1000L)
                }
            }
            val cues = o.getJSONArray("cues")
            val now = System.currentTimeMillis()
            var last = 0L
            for (i in 0 until cues.length()) {
                val c = cues.getJSONObject(i)
                val t = c.getLong("t")
                val k = c.getString("k")
                val n = c.optString("n", "")
                val r = c.optInt("r", 0)
                val sj = c.optJSONObject("s")
                if (t > last) last = t
                val delay = t - now
                if (delay < -700 && k != "ph") continue
                h.postDelayed({ fire(k, n, r, sj) }, if (delay < 0) 0 else delay)
            }
            // اگر به هر دلیلی cue ی «done» نیامد، سرویس بعد از آخرین cue بسته شود
            h.postDelayed({ shutdown() }, (last - now).coerceAtLeast(0) + 6000)
        } catch (e: Exception) {
            shutdown()
        }
        return START_NOT_STICKY
    }

    private fun fire(k: String, n: String, r: Int, sj: JSONObject?) {
        ov = sj
        when (k) {
            "ph" -> setText(n)
            "set" -> { setText(n); beep(listOf(Tone(880, 150, 0), Tone(1175, 250, 200)), longArrayOf(0, 200, 100, 200)) }
            "rest" -> { setText(n); beep(listOf(Tone(392, 600, 0), Tone(294, 600, 150)), longArrayOf(0, 500)) }
            "tick" -> beep(listOf(Tone(1000, 80, 0)), longArrayOf(0, 40))
            "ftick" -> {
                setText(n)
                beep(listOf(Tone(1000, 80, 0)), longArrayOf(0, 40))
            }
            "done" -> {
                setText(n)
                beep(listOf(Tone(523, 350, 0), Tone(659, 350, 200), Tone(784, 350, 400), Tone(1047, 350, 600)), longArrayOf(0, 300, 150, 300, 150, 600))
                h.postDelayed({ shutdown() }, 1800)
            }
        }
    }

    private class Tone(val f: Int, val ms: Int, val at: Int)

    companion object {
        /** پخش فایل صوتی سفارشی کاربر (ذخیره‌شده با sndSave) */
        fun playFile(ctx: Context, id: String) {
            try {
                val safe = id.filter { it.isLetterOrDigit() }
                val f = java.io.File(ctx.filesDir, "snd_$safe")
                if (!f.exists()) return
                val mp = android.media.MediaPlayer()
                mp.setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                mp.setDataSource(f.absolutePath)
                mp.setOnCompletionListener { try { it.release() } catch (e: Exception) { } }
                mp.setOnErrorListener { m, _, _ -> try { m.release() } catch (e: Exception) { }; true }
                mp.setOnPreparedListener { it.start() }
                mp.prepareAsync()
            } catch (e: Exception) {
            }
        }
    }

    /** صدای سفارشی کاربر برای cue جاری: {"n":1} بدون صدا، {"t":[[f,at,ms],...]} نت‌ها */
    private var ov: JSONObject? = null

    private fun custom(tones: List<Tone>): List<Tone>? {
        val o = ov ?: return tones
        if (o.optInt("n", 0) == 1) return null
        val a = o.optJSONArray("t") ?: return tones
        val l = ArrayList<Tone>()
        for (i in 0 until a.length()) {
            val x = a.getJSONArray(i)
            l.add(Tone(x.getInt(0), x.getInt(2), x.getInt(1)))
        }
        return if (l.isEmpty()) tones else l
    }

    private fun beep(tones0: List<Tone>, vib: LongArray) {
        if (vibOn) try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(vib, -1))
            else v.vibrate(vib, -1)
        } catch (e: Exception) {
        }
        if (mute) return
        val fid = ov?.optString("f", "") ?: ""
        if (fid.isNotEmpty()) { playFile(this, fid); return }
        val tones = custom(tones0) ?: return
        try {
            val sr = 22050
            val total = tones.maxOf { it.at + it.ms } + 40
            val buf = ShortArray(sr * total / 1000)
            for (t in tones) {
                val s0 = sr * t.at / 1000
                val len = sr * t.ms / 1000
                for (i in 0 until len) {
                    val env = minOf(1f, i / 200f, (len - i) / 400f).coerceAtLeast(0f)
                    buf[s0 + i] = (sin(2.0 * PI * t.f * i / sr) * env * 0.85 * Short.MAX_VALUE).toInt().toShort()
                }
            }
            val at = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                )
                .setBufferSizeInBytes(buf.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC).build()
            at.write(buf, 0, buf.size)
            at.play()
            h.postDelayed({ try { at.release() } catch (e: Exception) { } }, total + 300L)
        } catch (e: Exception) {
        }
    }

    private fun channel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel("st_timer") == null) {
                nm.createNotificationChannel(
                    NotificationChannel("st_timer", "تایمر مطالعه", NotificationManager.IMPORTANCE_LOW)
                )
            }
        }
    }

    private fun notif(t: String, txt: String): Notification {
        channel()
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "st_timer")
        else Notification.Builder(this)
        return b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(t).setContentText(txt).setOngoing(true)
            .setOnlyAlertOnce(true).setContentIntent(pi).build()
    }

    private fun startFg(n: Notification) {
        if (Build.VERSION.SDK_INT >= 29) startForeground(77, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(77, n)
    }

    private fun setText(txt: String) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(77, notif(title, txt))
        } catch (e: Exception) {
        }
    }

    private fun shutdown() {
        h.removeCallbacksAndMessages(null)
        try { wl?.let { if (it.isHeld) it.release() } } catch (e: Exception) { }
        wl = null
        started = false
        try { stopForeground(true) } catch (e: Exception) { }
        stopSelf()
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        try { wl?.let { if (it.isHeld) it.release() } } catch (e: Exception) { }
        super.onDestroy()
    }
}
