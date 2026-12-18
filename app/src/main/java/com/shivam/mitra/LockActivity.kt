package com.shivam.mitra

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Calendar
import java.util.Locale

class LockActivity : AppCompatActivity() {

    private lateinit var timeQuotaManager: TimeQuotaManager
    private val handler = Handler(Looper.getMainLooper())
    private var blockedPkg: String? = null

    private lateinit var tvLockTitle: TextView
    private lateinit var tvLockMessage: TextView
    private lateinit var tvCountdown: TextView
    private lateinit var etLoanMinutes: EditText
    private lateinit var btnLockTakeLoan: Button

    private val countdownRunnable = object : Runnable {
        override fun run() {
            if (!timeQuotaManager.isActiveWindow()) {
                goHomeAndFinish()
                return
            }
            updateCountdown()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        timeQuotaManager = TimeQuotaManager(this)
        timeQuotaManager.ensureDailyRollover()

        if (!timeQuotaManager.isActiveWindow()) {
            goHomeAndFinish()
            return
        }

        setContentView(R.layout.activity_lock)
        blockedPkg = intent.getStringExtra("BLOCKED_PACKAGE")

        tvLockTitle = findViewById(R.id.tvLockTitle)
        tvLockMessage = findViewById(R.id.tvLockMessage)
        tvCountdown = findViewById(R.id.tvCountdown)
        etLoanMinutes = findViewById(R.id.etLockLoanMinutes)
        btnLockTakeLoan = findViewById(R.id.btnLockTakeLoan)
        val btnGoHome = findViewById<Button>(R.id.btnGoHome)

        val appName = TimeQuotaManager.getAppDisplayName(blockedPkg)
        tvLockTitle.text = "$appName Quota Khatam!"
        tvLockMessage.text = "Aaj ka base + loan quota poora ho gaya. Loan lein (1-120 min) ya 5:00 PM tak wait karein."

        btnLockTakeLoan.setOnClickListener {
            if (!timeQuotaManager.canTakeLoanNow()) {
                Toast.makeText(this, "Pehle aaj ka base quota poora use karein", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val text = etLoanMinutes.text.toString().trim()
            val minutes = text.toIntOrNull()
            if (minutes == null || minutes < 1 || minutes > TimeQuotaManager.MAX_SINGLE_LOAN_MINUTES) {
                Toast.makeText(this, "Loan 1 se 120 minutes ke beech daalein", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (timeQuotaManager.requestLoan(minutes)) {
                Toast.makeText(this, "$minutes minute loan mil gaya", Toast.LENGTH_SHORT).show()
                openBlockedAppOrHome()
            } else {
                Toast.makeText(this, "Loan nahi mila (limit cross)", Toast.LENGTH_SHORT).show()
            }
        }

        btnGoHome.setOnClickListener { goHomeAndFinish() }

        updateCountdown()
        handler.post(countdownRunnable)
    }

    private fun updateCountdown() {
        val now = Calendar.getInstance()
        val end = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 17)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var diff = end.timeInMillis - now.timeInMillis
        if (diff < 0) diff = 0
        val totalSec = diff / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        tvCountdown.text = String.format(Locale.US, "5:00 PM tak unlock: %02d:%02d:%02d", h, m, s)
    }

    private fun openBlockedAppOrHome() {
        val pkg = blockedPkg
        if (!pkg.isNullOrEmpty()) {
            val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launchIntent)
                finish()
                return
            }
        }
        goHomeAndFinish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        goHomeAndFinish()
    }

    private fun goHomeAndFinish() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(homeIntent)
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(countdownRunnable)
    }
}
