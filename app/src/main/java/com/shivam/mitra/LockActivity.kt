package com.shivam.mitra

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class LockActivity : AppCompatActivity() {

    private lateinit var timeQuotaManager: TimeQuotaManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        timeQuotaManager = TimeQuotaManager(this)

        if (!timeQuotaManager.isActiveWindow()) {
            goHomeAndFinish()
            return
        }

        setContentView(R.layout.activity_lock)

        val tvLockTitle = findViewById<TextView>(R.id.tvLockTitle)
        val tvLockMessage = findViewById<TextView>(R.id.tvLockMessage)
        val btnGoHome = findViewById<Button>(R.id.btnGoHome)

        val blockedPkg = intent.getStringExtra("BLOCKED_PACKAGE")
        val appName = TimeQuotaManager.getAppDisplayName(blockedPkg)

        tvLockTitle.text = "$appName Limit Reached!"
        tvLockMessage.text = "Aaj ka 1 ghanta poora ho gaya hai. Shaam 5:00 baje unlock hoga."

        btnGoHome.setOnClickListener {
            goHomeAndFinish()
        }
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
}
