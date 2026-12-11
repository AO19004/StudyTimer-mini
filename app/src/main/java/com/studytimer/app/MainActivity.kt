package com.studytimer.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.PowerManager
import android.provider.Telephony
import android.telecom.TelecomManager
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Vibrator
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.io.File

class MainActivity : Activity() {

    private lateinit var web: WebView
    private var pendingExport: String = ""

    companion object {
        private const val REQ_EXPORT = 101
        private const val REQ_IMPORT = 102
        private const val REQ_SND = 105
        private const val REQ_NOTIF = 203
    }

    inner class Bridge {
        @JavascriptInterface
        fun exportData(name: String, json: String) {
            pendingExport = json
            runOnUiThread {
                val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                    putExtra(Intent.EXTRA_TITLE, name)
                }
                startActivityForResult(i, REQ_EXPORT)
            }
        }

        @JavascriptInterface
        fun importData() {
            runOnUiThread {
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                startActivityForResult(i, REQ_IMPORT)
            }
        }

        /** هم‌رنگ کردن نوار وضعیت با سربرگ صفحه */
        @Suppress("DEPRECATION")
        @JavascriptInterface
        fun setBar(hex: String, light: Boolean) {
            runOnUiThread {
                try {
                    window.statusBarColor = android.graphics.Color.parseColor(hex)
                    var f = window.decorView.systemUiVisibility
                    f = if (light) f or android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    else f and android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
                    window.decorView.systemUiVisibility = f
                } catch (e: Exception) {
                }
            }
        }

        @JavascriptInterface
        fun pickSound() {
            runOnUiThread {
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "audio/*"
                }
                startActivityForResult(i, REQ_SND)
            }
        }

        @JavascriptInterface
        fun keepAwake(on: Boolean) {
            runOnUiThread {
                if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        /** برنامهٔ cue ها (زمان مطلق) به سرویس پیش‌زمینه داده می‌شود */
        @JavascriptInterface
        fun tmSet(json: String) {
            runOnUiThread {
                try {
                    val i = Intent(this@MainActivity, TimerService::class.java).putExtra("json", json)
                    startForegroundService(i)
                } catch (e: Exception) {
                }
            }
        }

        @JavascriptInterface
        fun tmStop() {
            runOnUiThread {
                try {
                    startService(Intent(this@MainActivity, TimerService::class.java).setAction("stop"))
                } catch (e: Exception) {
                }
            }
        }

        @JavascriptInterface
        fun sndSave(id: String, b64: String): Boolean {
            return try {
                val safe = id.filter { it.isLetterOrDigit() }
                if (safe.isEmpty() || b64.length > 2_000_000) return false
                File(filesDir, "snd_$safe").writeBytes(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
                true
            } catch (e: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun sndPlay(id: String) {
            runOnUiThread { TimerService.playFile(this@MainActivity, id) }
        }

        @Suppress("DEPRECATION")
        @JavascriptInterface
        fun alarm() {
            runOnUiThread {
                try {
                    val tg = ToneGenerator(AudioManager.STREAM_ALARM, 100)
                    val h = Handler(Looper.getMainLooper())
                    for (n in 0 until 3) {
                        h.postDelayed({ tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 500) }, n * 700L)
                    }
                    h.postDelayed({ tg.release() }, 2800L)
                } catch (e: Exception) {
                }
                try {
                    val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                    v.vibrate(longArrayOf(0, 400, 200, 400, 200, 400), -1)
                } catch (e: Exception) {
                }
            }
        }

        // ---------- یادآورهای درس ----------
        @JavascriptInterface
        fun schedSet(json: String) {
            Reminders.save(this@MainActivity, json)
        }

        /** {"notif","exact","usage","overlay","battery"} */
        // ---------- مسدودسازی برنامه‌ها ----------
        private fun skipPackages(): Set<String> = Apps.skip(this@MainActivity)

        private fun icon64(d: Drawable): String {
            val sz = 48
            val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            d.setBounds(0, 0, sz, sz)
            d.draw(c)
            val bo = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bo)
            return android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP)
        }

        /** فهرست برنامه‌های دارای Launcher: [{"p":بسته,"n":نام,"g":بازی؟,"i":نماد base64}] */
        @JavascriptInterface
        fun getInstalledApps(): String {
            val arr = JSONArray()
            try {
                val pm = packageManager
                val li = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val skip = skipPackages()
                val seen = HashSet<String>()
                for (r in pm.queryIntentActivities(li, 0)) {
                    val p = r.activityInfo.packageName
                    if (p in skip || !seen.add(p)) continue
                    val o = JSONObject()
                    o.put("p", p)
                    o.put("n", r.loadLabel(pm).toString())
                    o.put("g", if (r.activityInfo.applicationInfo.category == ApplicationInfo.CATEGORY_GAME) 1 else 0)
                    o.put("i", try { icon64(r.loadIcon(pm)) } catch (e: Exception) { "" })
                    arr.put(o)
                }
            } catch (e: Exception) {
            }
            return arr.toString()
        }

        /** {"on":bool,"mode":"study|plan|always","list":[بسته‌ها],"win":[{"s":ms,"e":ms}]} */
        @JavascriptInterface
        fun setBlocked(json: String) {
            BlockState.setConfig(this@MainActivity, json)
        }

        /** {"end":ms,"lock":bool,"win":[{"s","e"}]} — win فقط زمان‌های مطالعه است؛ در استراحت برنامه‌ها باز می‌شوند */
        @JavascriptInterface
        fun startStudy(json: String) {
            var end = 0L
            var lock = false
            var win: String? = null
            try {
                val o = JSONObject(json)
                end = o.optLong("end", 0L)
                lock = o.optBoolean("lock", false)
                win = o.optJSONArray("win")?.toString()
            } catch (e: Exception) {
            }
            BlockState.setStudy(this@MainActivity, true, end, lock, win)
        }

        @JavascriptInterface
        fun stopStudy() {
            BlockState.setStudy(this@MainActivity, false, 0L, false, null)
        }

        // ---------- گزارش رویدادها و مدیر دستگاه ----------
        @JavascriptInterface
        fun getLog(): String = EventLog.list(this@MainActivity)

        @JavascriptInterface
        fun logEvent(k: String, a: String) {
            EventLog.add(this@MainActivity, k, a)
        }

        @JavascriptInterface
        fun clearLog() {
            EventLog.clear(this@MainActivity)
        }

        /** {"acc":bool,"notif":bool} — تنها مجوز لازم برای مسدودسازی دسترسی‌پذیری است */
        @JavascriptInterface
        fun permState(): String {
            val n = Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            return JSONObject()
                .put("acc", BlockAccessibilityService.enabled(this@MainActivity))
                .put("notif", n)
                .toString()
        }

        /** acc = تنظیمات دسترسی‌پذیری، notif = اعلان‌ها، هر چیز دیگر = اطلاعات برنامه (برای آزادکردن «تنظیم محدود») */
        @JavascriptInterface
        fun openPermission(name: String) {
            runOnUiThread {
                try {
                    when (name) {
                        "acc" -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        "notif" -> {
                            if (Build.VERSION.SDK_INT >= 33 &&
                                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
                            else openNotifSettings()
                        }
                        else -> openAppSettings()
                    }
                } catch (e: Exception) {
                    openAppSettings()
                }
            }
        }

        // ---------- پین والدین ----------
        @JavascriptInterface
        fun pinHas(): Boolean = PinStore.has(this@MainActivity)

        /** {"ok","lock","left"} */
        @JavascriptInterface
        fun pinVerify(pin: String): String = PinStore.verify(this@MainActivity, pin.trim())

        /** ساخت یا تغییر پین. اگر پین قبلی هست، old باید درست باشد. نتیجه: {"ok","lock","left","err"} */
        @JavascriptInterface
        fun pinSet(old: String, nw: String): String {
            val c = this@MainActivity
            if (PinStore.has(c)) {
                val r = JSONObject(PinStore.verify(c, old.trim()))
                if (!r.optBoolean("ok")) return r.toString()
            }
            if (!PinStore.validFormat(nw.trim())) return JSONObject().put("ok", false).put("err", "format").toString()
            PinStore.set(c, nw.trim())
            return JSONObject().put("ok", true).toString()
        }

        @JavascriptInterface
        fun pinRemove(pin: String): String {
            val r = JSONObject(PinStore.verify(this@MainActivity, pin.trim()))
            if (r.optBoolean("ok")) PinStore.remove(this@MainActivity)
            return r.toString()
        }

        @JavascriptInterface
        fun reqNotif() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
                else openNotifSettings()
            }
        }

        @JavascriptInterface
        fun openAppSettings() {
            runOnUiThread { this@MainActivity.openAppSettings() }
        }
    }

    private var quick = false

    private fun openNotifSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        } catch (e: Exception) {
            openAppSettings()
        }
    }

    private fun openAppSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        } catch (e: Exception) {
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        web.addJavascriptInterface(Bridge(), "AndroidBridge")

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assetLoader.shouldInterceptRequest(request.url)

            override fun onPageFinished(view: WebView, url: String?) {
                if (quick) {
                    quick = false
                    view.evaluateJavascript("window.onQuick&&onQuick()", null)
                }
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton("باشه") { _, _ -> result.confirm() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }

            override fun onJsPrompt(
                view: WebView, url: String?, message: String?, defaultValue: String?,
                result: android.webkit.JsPromptResult
            ): Boolean {
                val et = android.widget.EditText(this@MainActivity)
                et.setText(defaultValue ?: "")
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setView(et)
                    .setPositiveButton("تأیید") { _, _ -> result.confirm(et.text.toString()) }
                    .setNegativeButton("انصراف") { _, _ -> result.cancel() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }

            override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton("بله") { _, _ -> result.confirm() }
                    .setNegativeButton("خیر") { _, _ -> result.cancel() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }
        }

        quick = intent?.action == "com.studytimer.app.QUICK"
        if (savedInstanceState == null) {
            web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
        } else {
            web.restoreState(savedInstanceState)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.action == "com.studytimer.app.QUICK") web.evaluateJavascript("window.onQuick&&onQuick()", null)
    }

    override fun onResume() {
        super.onResume()
        BlockState.init(this)
        web.evaluateJavascript("window.onResumeApp&&onResumeApp()", null)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQ_EXPORT -> {
                val ok = try {
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(pendingExport.toByteArray(Charsets.UTF_8)) }
                    true
                } catch (e: Exception) {
                    false
                }
                pendingExport = ""
                web.evaluateJavascript("window.onExportDone($ok)", null)
            }
            REQ_SND -> {
                var name = "sound"
                try {
                    contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (c.moveToFirst() && idx >= 0) name = c.getString(idx) ?: "sound"
                    }
                } catch (e: Exception) {
                }
                val id = "f" + java.lang.Long.toString(System.currentTimeMillis(), 36)
                var res: Int
                try {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes == null) res = 0
                    else if (bytes.size > 1048576) res = 2
                    else {
                        File(filesDir, "snd_$id").writeBytes(bytes)
                        res = 1
                    }
                } catch (e: Exception) {
                    res = 0
                }
                web.evaluateJavascript(
                    "window.onSndPicked&&onSndPicked(" + JSONObject.quote(id) + "," + JSONObject.quote(name) + ",$res)", null
                )
            }
            REQ_IMPORT -> {
                val text = try {
                    contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                } catch (e: Exception) {
                    ""
                }
                web.evaluateJavascript("window.onImportData(" + JSONObject.quote(text) + ")", null)
            }
        }
    }

    /** کلید بازگشت: اول صفحهٔ وب یک مرحله عقب می‌رود؛ وگرنه برنامه به پس‌زمینه می‌رود */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript(
            "(function(){try{return window.onBackKey?window.onBackKey():false}catch(e){return false}})()"
        ) { r ->
            if (r != "true") moveTaskToBack(true)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }
}
