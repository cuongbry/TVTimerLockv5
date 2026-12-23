package com.example.tvtimerlock

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private fun getTodayString(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val etMinutes = findViewById<EditText>(R.id.etMinutes)
        val etPin = findViewById<EditText>(R.id.etPin)
        val btnStart = findViewById<Button>(R.id.btnStart)
        val btnReset = findViewById<Button>(R.id.btnReset)
        val btnSettings = findViewById<Button>(R.id.btnSettings)
        val btnAbout = findViewById<Button>(R.id.btnAbout)
        val btnDonate = findViewById<Button>(R.id.btnDonate)
        val tvStatus = findViewById<TextView>(R.id.tvStatus)

        val storageContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            createDeviceProtectedStorageContext()
        } else {
            this
        }
        val prefs = storageContext.getSharedPreferences("TVLockPrefs", Context.MODE_PRIVATE)
        etPin.setText(prefs.getString("pin", "0000"))
        val savedLimit = prefs.getLong("daily_limit_minutes", 30L)
        etMinutes.setText(savedLimit.toString())

        // Kiểm tra tự động reset nếu đã sang ngày mới
        val today = getTodayString()
        val lastDate = prefs.getString("last_date", "")
        val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        if (currentYear >= 2025 && !lastDate.isNullOrEmpty() && today > lastDate) {
            prefs.edit()
                .putString("last_date", today)
                .putBoolean("is_locked", false)
                .putLong("end_time", 0L)
                .commit()
            tvStatus.text = "Trạng thái: Đã tự động reset cho ngày mới ($today)"
        }

        btnStart.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Vui lòng cấp quyền hiển thị trên ứng dụng khác!", Toast.LENGTH_LONG).show()
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
                return@setOnClickListener
            }

            val minutes = etMinutes.text.toString().toLongOrNull() ?: 0L
            val pin = etPin.text.toString()

            if (minutes <= 0 || pin.length != 4) {
                Toast.makeText(this, "Nhập thời gian > 0 và mã PIN đủ 4 số!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val currentDay = getTodayString()
            val endTime = System.currentTimeMillis() + (minutes * 60 * 1000L)
            prefs.edit()
                .putString("pin", pin)
                .putLong("daily_limit_minutes", minutes)
                .putString("last_date", currentDay)
                .putLong("end_time", endTime)
                .putBoolean("is_locked", false)
                .commit()

            val serviceIntent = Intent(this, TimerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

            tvStatus.text = "Đang đếm ngược: $minutes phút (Tự động reset vào ngày hôm sau)"
            Toast.makeText(this, "Đã kích hoạt hẹn giờ khóa sau $minutes phút!", Toast.LENGTH_SHORT).show()
            moveTaskToBack(true)
        }

        btnReset.setOnClickListener {
            val todayStr = getTodayString()
            prefs.edit()
                .putString("last_date", todayStr)
                .putBoolean("is_locked", false)
                .putLong("end_time", 0L)
                .commit()
            stopService(Intent(this, TimerService::class.java))
            tvStatus.text = "Trạng thái: Đã reset thời gian sử dụng hôm nay"
            Toast.makeText(this, "Đã reset thành công!", Toast.LENGTH_SHORT).show()
        }

        btnSettings.setOnClickListener {
            val view = layoutInflater.inflate(R.layout.dialog_settings, null)
            val etLockTitle = view.findViewById<EditText>(R.id.etLockTitle)
            val etLockMessage = view.findViewById<EditText>(R.id.etLockMessage)

            val defaultTitle = "HẾT GIỜ XEM TIVI HÔM NAY!"
            val defaultMessage = "Đã đến giờ nghỉ ngơi. Thời gian sẽ tự động reset vào ngày mai, hoặc nhập mã PIN để tiếp tục."

            etLockTitle.setText(prefs.getString("lock_title", defaultTitle))
            etLockMessage.setText(prefs.getString("lock_message", defaultMessage))

            AlertDialog.Builder(this)
                .setView(view)
                .setPositiveButton("LƯU") { _, _ ->
                    val newTitle = etLockTitle.text.toString().trim().ifEmpty { defaultTitle }
                    val newMessage = etLockMessage.text.toString().trim().ifEmpty { defaultMessage }
                    prefs.edit()
                        .putString("lock_title", newTitle)
                        .putString("lock_message", newMessage)
                        .commit()
                    Toast.makeText(this, "Đã lưu nội dung thông báo!", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Hủy", null)
                .show()
        }

        btnAbout.setOnClickListener {
            val view = layoutInflater.inflate(R.layout.dialog_about, null)
            AlertDialog.Builder(this)
                .setView(view)
                .setPositiveButton("Đóng", null)
                .show()
        }

        btnDonate.setOnClickListener {
            val view = layoutInflater.inflate(R.layout.dialog_donate, null)
            AlertDialog.Builder(this)
                .setView(view)
                .setPositiveButton("Đóng", null)
                .show()
        }
    }
}
