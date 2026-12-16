package com.shivam.mitra

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var timeQuotaManager: TimeQuotaManager
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var tvWindowStatus: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var tvYtStatus: TextView
    private lateinit var tvIgStatus: TextView
    private lateinit var tvFbStatus: TextView

    private val refreshRunnable = object : Runnable {
        override fun run() {
            updateDashboard()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        timeQuotaManager = TimeQuotaManager(this)
        timeQuotaManager.checkAndResetDaily()

        tvWindowStatus = findViewById(R.id.tvWindowStatus)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        tvYtStatus = findViewById(R.id.tvYtStatus)
        tvIgStatus = findViewById(R.id.tvIgStatus)
        tvFbStatus = findViewById(R.id.tvFbStatus)

        val btnAccessibility = findViewById<Button>(R.id.btnAccessibility)
        val btnAppSettings = findViewById<Button>(R.id.btnAppSettings)
        val btnResetTimers = findViewById<Button>(R.id.btnResetTimers)

        btnAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnAppSettings.setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }

        btnResetTimers.setOnClickListener {
            timeQuotaManager.resetAllTimers()
            updateDashboard()
        }
    }

    override fun onResume() {
        super.onResume()
        timeQuotaManager.checkAndResetDaily()
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun updateDashboard() {
        tvWindowStatus.text = timeQuotaManager.getWindowStatusText()

        val enabled = isAccessibilityServiceEnabled()
        tvAccessibilityStatus.text = if (enabled) {
            "Accessibility Service: ON ✅"
        } else {
            "Accessibility Service: OFF ❌ (Permission On Karein)"
        }

        tvYtStatus.text = formatAppStatus("YouTube", "yt_sec")
        tvIgStatus.text = formatAppStatus("Instagram", "ig_sec")
        tvFbStatus.text = formatAppStatus("Facebook", "fb_sec")
    }

    private fun formatAppStatus(name: String, key: String): String {
        val used = timeQuotaManager.getUsedSeconds(key)
        val remaining = timeQuotaManager.getRemainingSeconds(key)
        val status = if (timeQuotaManager.isActiveWindow() && used >= TimeQuotaManager.QUOTA_SECONDS) {
            "BLOCKED"
        } else {
            "Allowed"
        }
        return "$name: Used ${formatTime(used)} | Remaining ${formatTime(remaining)} [$status]"
    }

    private fun formatTime(seconds: Long): String {
        val mins = seconds / 60
        val secs = seconds % 60
        return String.format(Locale.US, "%02dm %02ds", mins, secs)
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = "$packageName/${GuardAccessibilityService::class.java.name}"
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val component = splitter.next()
            if (component.equals(expected, ignoreCase = true)) {
                return true
            }
        }
        return false
    }
}
