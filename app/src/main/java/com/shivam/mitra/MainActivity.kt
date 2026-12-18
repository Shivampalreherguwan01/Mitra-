package com.shivam.mitra

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.View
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
    private lateinit var tvWindowDescription: TextView
    private lateinit var tvAppState: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var tvBackupStatus: TextView
    private lateinit var tvUsageSummary: TextView
    private lateinit var tvBaseRemaining: TextView
    private lateinit var tvLoanStatus: TextView
    private lateinit var tvAvailableLoan: TextView
    private lateinit var tvLoanNote: TextView
    private lateinit var etLoanMinutes: EditText
    private lateinit var btnTakeLoan: Button
    private lateinit var btnAccessibility: Button
    private lateinit var btnStoragePermission: Button
    private lateinit var btnDeviceAdmin: Button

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
        tvWindowDescription = findViewById(R.id.tvWindowDescription)
        tvAppState = findViewById(R.id.tvAppState)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        tvBackupStatus = findViewById(R.id.tvBackupStatus)
        tvUsageSummary = findViewById(R.id.tvUsageSummary)
        tvBaseRemaining = findViewById(R.id.tvBaseRemaining)
        tvLoanStatus = findViewById(R.id.tvLoanStatus)
        tvAvailableLoan = findViewById(R.id.tvAvailableLoan)
        tvLoanNote = findViewById(R.id.tvLoanNote)
        etLoanMinutes = findViewById(R.id.etLoanMinutes)
        btnTakeLoan = findViewById(R.id.btnTakeLoan)
        btnAccessibility = findViewById(R.id.btnAccessibility)
        btnStoragePermission = findViewById(R.id.btnStoragePermission)
        btnDeviceAdmin = findViewById(R.id.btnDeviceAdmin)

        val btnAppSettings = findViewById<Button>(R.id.btnAppSettings)

        btnAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnStoragePermission.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            } else {
                requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 101)
            }
        }

        btnAppSettings.setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }

        btnDeviceAdmin.setOnClickListener {
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val adminComponent = ComponentName(this, MitraDeviceAdminReceiver::class.java)
            if (!dpm.isAdminActive(adminComponent)) {
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                    putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                    putExtra(
                        DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        "Mitra ko uninstall hone se bachane ke liye Device Admin on karein."
                    )
                }
                startActivity(intent)
            } else {
                Toast.makeText(this, "Device Admin already ON hai", Toast.LENGTH_SHORT).show()
            }
        }

        btnTakeLoan.setOnClickListener {
            if (!timeQuotaManager.canTakeLoanNow()) {
                Toast.makeText(this, "Pehle aaj ka 60 min base quota poora use karein", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val text = etLoanMinutes.text.toString().trim()
            val minutes = text.toIntOrNull()
            if (minutes == null || minutes < 1 || minutes > TimeQuotaManager.MAX_SINGLE_LOAN_MINUTES) {
                Toast.makeText(this, "Loan 1 se 120 minutes ke beech daalein", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (timeQuotaManager.requestLoan(minutes)) {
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
        timeQuotaManager.flushBackup()
    }

    override fun onDestroy() {
        super.onDestroy()
        timeQuotaManager.flushBackup()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        updateDashboard()
    }

    private fun isStorageBackupGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun updateDashboard() {
        timeQuotaManager.ensureDailyRollover()

        tvWindowStatus.text = timeQuotaManager.getWindowStatusText()
        tvWindowDescription.text = "Schedule automatic hai • Manual ON/OFF nahi"

        val enabled = isAccessibilityServiceEnabled()
        tvAccessibilityStatus.text = if (enabled) {
            "● Accessibility Service: ON"
        } else {
            "● Accessibility Service: OFF - Permission required"
        }

        btnAccessibility.visibility = if (enabled) View.GONE else View.VISIBLE
        tvAppState.text = if (enabled) "● Active" else "● Needs setup"

        val storageOk = isStorageBackupGranted()
        tvBackupStatus.text = if (storageOk) {
            "● Anti-Clear Backup: ON (Documents/.mitra_state.dat)"
        } else {
            "● Anti-Clear Backup: OFF - Files access required"
        }
        btnStoragePermission.visibility = if (storageOk) View.GONE else View.VISIBLE

        val used = timeQuotaManager.getUsedTodaySeconds()
        val baseLeft = timeQuotaManager.getBaseRemainingTodaySeconds()
        val totalLeft = timeQuotaManager.getTotalAvailableQuotaLeftSeconds()
        val loanRem = timeQuotaManager.getLoanRemainingTodaySeconds()
        val debt = timeQuotaManager.getDebtOutstandingSeconds()
        val availableLoanMin = timeQuotaManager.getAvailableLoanMinutes()

        tvUsageSummary.text = formatTime(used)
        tvBaseRemaining.text = "${formatTime(totalLeft)} (Base: ${formatTime(baseLeft)})"
        tvLoanStatus.text = "Loan Credit Left: ${formatTime(loanRem)} | Total Bakaya: ${formatTime(debt)}"
        tvAvailableLoan.text = "Aaj aur loan: $availableLoanMin min (max 120)"

        tvLoanNote.text = if (timeQuotaManager.isActiveWindow()) {
            if (timeQuotaManager.isBaseQuotaExhausted()) {
                "Base quota khatam ho gaya hai. Ab aap loan le sakte hain (1-120 min). 5 PM par unused loan auto-settle ho jayega."
            } else {
                "Loan tabhi milega jab aaj ka 60 min base quota poora khatam ho jaye. 5 PM par unused loan auto-settle hoga."
            }
        } else {
            "Abhi Papa-Safe Window hai (5 PM - 10 AM). Loan available nahi hai. 10 AM ke baad window automatic open hogi."
        }

        btnTakeLoan.isEnabled = timeQuotaManager.canTakeLoanNow() && availableLoanMin >= 1

        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(this, MitraDeviceAdminReceiver::class.java)
        val isAdmin = dpm.isAdminActive(adminComponent)
        btnDeviceAdmin.text = if (isAdmin) "DEVICE ADMIN: ON ✓" else "DEVICE ADMIN: OFF (Tap to Enable)"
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
            if (component.equals(expected, ignoreCase = true)) return true
        }
        return false
    }
}
