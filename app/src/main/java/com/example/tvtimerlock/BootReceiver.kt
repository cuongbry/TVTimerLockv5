package com.example.tvtimerlock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class BootReceiver : BroadcastReceiver() {

    private fun getTodayString(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    }

    private fun isValidSystemDate(): Boolean {
        val year = Calendar.getInstance().get(Calendar.YEAR)
        return year >= 2025
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val allowedActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED
        )
        if (action !in allowedActions) return

        // Dùng deviceProtectedStorageContext để đọc được ngay cả khi máy chưa mở khóa Direct Boot
        val storageContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.createDeviceProtectedStorageContext()
        } else {
            context
        }
        val prefs = storageContext.getSharedPreferences("TVLockPrefs", Context.MODE_PRIVATE)

        val isLocked = prefs.getBoolean("is_locked", false)
        val endTime = prefs.getLong("end_time", 0L)
        val lastDate = prefs.getString("last_date", "") ?: ""
        val today = getTodayString()

        // Chỉ reset sang ngày mới khi đồng hồ hệ thống đã đồng bộ hợp lệ VÀ ngày mới lớn hơn ngày cũ
        if (isValidSystemDate() && lastDate.isNotEmpty() && today > lastDate) {
            prefs.edit()
                .putString("last_date", today)
                .putBoolean("is_locked", false)
                .putLong("end_time", 0L)
                .commit()
            return
        }

        // Nếu đang bị khóa hoặc vẫn còn bộ đếm giờ đang chạy (chưa mở khóa) -> khởi động lại TimerService ngay lập tức
        if (isLocked || endTime > 0L) {
            val serviceIntent = Intent(context, TimerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        }
    }
}
