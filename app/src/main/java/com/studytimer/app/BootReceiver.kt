package com.studytimer.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** بعد از ریبوت یا به‌روزرسانی برنامه، یادآورهای ذخیره‌شده دوباره زمان‌بندی می‌شوند */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Reminders.apply(ctx)
    }
}
