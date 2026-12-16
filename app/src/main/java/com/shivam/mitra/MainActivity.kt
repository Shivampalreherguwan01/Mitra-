package com.shivam.mitra

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var timeQuotaManager: TimeQuotaManager
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var tvWindowStatus: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var tvUsageSummary: TextView
    private lateinit var tvBaseRemaining: TextView
    private lateinit var tvLoanStatus: TextView
    private lateinit var tvAvailableLoan: TextView
    private lateinit var tvLoanNote: TextView
    private lateinit var etLoanMinutes: EditText
    private lateinit var btnTakeLoan: Button

    private val refreshRunnable = object : Runnable {
        override fun run() {
            updateDashboard()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        MitraForegroundService.start(this)

        timeQuotaManager = TimeQuotaManager(this)
        timeQuotaManager.ensureDailyRollover()

        tvWindowStatus = findViewById(R.id.tvWindowStatus)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        tvUsageSummary = findViewById(R.id.tvUsageSummary)
        tvBaseRemaining = findViewById(R.id.tvBaseRemaining)
        tvLoanStatus = findViewById(R.id.tvLoanStatus)
        tvAvailableLoan = findViewById(R.id.tvAvailableLoan)
        tvLoanNote = findViewById(R.id.tvLoanNote)
        etLoanMinutes = findViewById(R.id.etLoanMinutes)
        btnTakeLoan = findViewById(R.id.btnTakeLoan)

        val btnAccessibility = findViewById<Button>(R.id.btnAccessibility)
        val btnAppSettings = findViewById<Button>(R.id.btnAppSettings)

        btnAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnAppSettings.setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }

        btnTakeLoan.setOnClickListener {
            val text = etLoanMinutes.text.toString().trim()
            val minutes = text.toIntOrNull()
            if (minutes == null || minutes < 1 || minutes > TimeQuotaManager.MAX_SINGLE_LOAN_MINUTES) {
                Toast.makeText(this, "Loan 1 se 120 minutes ke beech daalein", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val success = timeQuotaManager.requestLoan(minutes)
            if (success) {
                etLoanMinutes.setText("")
                Toast.makeText(this, "$minutes minute loan mil gaya", Toast.LENGTH_SHORT).show()
                updateDashboard()
            } else {
                Toast.makeText(this, "Loan nahi mila (window band ya limit cross)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        timeQuotaManager.ensureDailyRollover()
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun updateDashboard() {
        timeQuotaManager.ensureDailyRollover()

        tvWindowStatus.text = timeQuotaManager.getWindowStatusText()

        val enabled = isAccessibilityServiceEnabled()
        tvAccessibilityStatus.text = if (enabled) {
            "Accessibility Service: ON"
        } else {
            "Accessibility Service: OFF (Permission On Karein)"
        }

        val used = timeQuotaManager.getUsedTodaySeconds()
        val baseRemaining = timeQuotaManager.getBaseRemainingTodaySeconds()
        val loanRemaining = timeQuotaManager.getLoanRemainingTodaySeconds()
        val debt = timeQuotaManager.getDebtOutstandingSeconds()
        val availableLoanMin = timeQuotaManager.getAvailableLoanMinutes()

        tvUsageSummary.text = "Total Used Today (YT+IG+FB): ${formatTime(used)}"
        tvBaseRemaining.text = "Aaj ka Base Quota Bacha: ${formatTime(baseRemaining)}"
        tvLoanStatus.text = "Loan Credit Bacha: ${formatTime(loanRemaining)} | Loan Bakaya: ${formatTime(debt)}"
        tvAvailableLoan.text = "Aaj Aur Loan Le Sakte Hain: $availableLoanMin minutes (max 120)"

        tvLoanNote.text = if (timeQuotaManager.isActiveWindow()) {
            "Loan sirf 10 AM – 5 PM ke beech milega. Unused loan next day add nahi hoga. Agle din base 60 min se loan automatic cut hoga."
        } else {
            "Abhi Off Window hai (5 PM – 10 AM). Loan nahi milega. 10 AM ke baad rollover hoga."
        }

        btnTakeLoan.isEnabled = timeQuotaManager.isActiveWindow() && availableLoanMin >= 1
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
