package com.example.tvtimerlock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class TimerService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var lockView: View? = null
    private var enteredPin = ""

    private fun getPrefs() = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        createDeviceProtectedStorageContext()
    } else {
        this
    }).getSharedPreferences("TVLockPrefs", Context.MODE_PRIVATE)

    private fun getTodayString(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    }

    private fun isValidSystemDate(): Boolean {
        val year = Calendar.getInstance().get(Calendar.YEAR)
        return year >= 2025
    }

    private val checkRunnable = object : Runnable {
        override fun run() {
            val prefs = getPrefs()
            val today = getTodayString()
            val lastDate = prefs.getString("last_date", "") ?: ""

            // Chỉ tự động reset khi đồng hồ hệ thống hợp lệ (>= 2025) VÀ ngày hôm nay > ngày đã lưu
            // Tránh lỗi rút điện TV cắm lại bị reset giờ về 1970 khiến mở khóa nhầm
            if (isValidSystemDate() && lastDate.isNotEmpty() && today > lastDate) {
                val dailyMinutes = prefs.getLong("daily_limit_minutes", 30L)
                val newEndTime = if (dailyMinutes > 0) {
                    System.currentTimeMillis() + (dailyMinutes * 60 * 1000L)
                } else {
                    0L
                }
                prefs.edit()
                    .putString("last_date", today)
                    .putBoolean("is_locked", false)
                    .putLong("end_time", newEndTime)
                    .commit()
                removeLockOverlay()
                handler.postDelayed(this, 2000)
                return
            }

            val endTime = prefs.getLong("end_time", 0L)
            val isLocked = prefs.getBoolean("is_locked", false)

            if (isLocked || (endTime > 0 && System.currentTimeMillis() >= endTime)) {
                if (!isLocked) {
                    // Dùng commit() để ghi ngay lập tức xuống bộ nhớ, tránh mất trạng thái khi rút điện đột ngột
                    prefs.edit().putBoolean("is_locked", true).commit()
                }
                showLockOverlay()
                handler.postDelayed(this, 5000)
            } else if (endTime > 0) {
                handler.postDelayed(this, 2000)
            } else {
                stopSelf()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        handler.post(checkRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getPrefs()
        if (prefs.getBoolean("is_locked", false)) {
            showLockOverlay()
        }
        handler.removeCallbacks(checkRunnable)
        handler.post(checkRunnable)
        // START_STICKY giúp Android tự khởi động lại dịch vụ nếu bị hệ thống kill
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val channelId = "tv_lock_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "TV Timer Lock Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("TVTimerLock - NMC")
            .setContentText("Đang giám sát thời gian sử dụng Tivi (tự động reset ngày hôm sau)...")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .build()

        startForeground(1, notification)
    }

    private fun showLockOverlay() {
        if (lockView != null) return

        try {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
            val inflater = getSystemService(LAYOUT_INFLATER_SERVICE) as LayoutInflater
            lockView = inflater.inflate(R.layout.overlay_lock, null)

            val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                layoutFlag,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT
            )

            val tvLockTitle = lockView!!.findViewById<TextView>(R.id.tvLockTitle)
            val tvLockMessage = lockView!!.findViewById<TextView>(R.id.tvLockMessage)
            val tvPinDisplay = lockView!!.findViewById<TextView>(R.id.tvPinDisplay)
            val tvError = lockView!!.findViewById<TextView>(R.id.tvError)
            val prefs = getPrefs()
            val savedPin = prefs.getString("pin", "0000")

            val customTitle = prefs.getString("lock_title", "HẾT GIỜ XEM TIVI HÔM NAY!")
            val customMessage = prefs.getString(
                "lock_message",
                "Đã đến giờ nghỉ ngơi. Thời gian sẽ tự động reset vào ngày mai, hoặc nhập mã PIN để tiếp tục."
            )
            tvLockTitle.text = customTitle
            tvLockMessage.text = customMessage

            val numberIds = listOf(
                R.id.btn0, R.id.btn1, R.id.btn2, R.id.btn3, R.id.btn4,
                R.id.btn5, R.id.btn6, R.id.btn7, R.id.btn8, R.id.btn9
            )

            for (id in numberIds) {
                lockView!!.findViewById<Button>(id).setOnClickListener { btn ->
                    if (enteredPin.length < 4) {
                        enteredPin += (btn as Button).text.toString()
                        tvPinDisplay.text = "•".repeat(enteredPin.length)
                        tvError.text = ""
                    }
                }
            }

            lockView!!.findViewById<Button>(R.id.btnClear).setOnClickListener {
                enteredPin = ""
                tvPinDisplay.text = ""
                tvError.text = ""
            }

            lockView!!.findViewById<Button>(R.id.btnOk).setOnClickListener {
                if (enteredPin == savedPin) {
                    prefs.edit()
                        .putBoolean("is_locked", false)
                        .putLong("end_time", 0L)
                        .commit()
                    removeLockOverlay()
                    stopSelf()
                } else {
                    tvError.text = "Sai mã PIN! Vui lòng thử lại."
                    enteredPin = ""
                    tvPinDisplay.text = ""
                }
            }

            windowManager?.addView(lockView, params)
        } catch (e: Exception) {
            lockView = null
        }
    }

    private fun removeLockOverlay() {
        lockView?.let {
            try {
                windowManager?.removeView(it)
            } catch (e: Exception) {
            }
            lockView = null
        }
        enteredPin = ""
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(checkRunnable)
        removeLockOverlay()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
