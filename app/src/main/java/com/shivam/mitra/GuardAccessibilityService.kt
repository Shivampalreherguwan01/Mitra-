package com.shivam.mitra

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent

class GuardAccessibilityService : AccessibilityService() {

    private lateinit var timeQuotaManager: TimeQuotaManager
    private val handler = Handler(Looper.getMainLooper())

    private var currentTargetPackage: String? = null
    private var isScreenOn: Boolean = true
    private var isTickerRunning: Boolean = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    timeQuotaManager.flush()
                    stopTicker()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    isScreenOn = true
                    val pkg = currentTargetPackage
                    if (pkg != null) {
                        if (timeQuotaManager.isBlocked(pkg)) {
                            blockApp(pkg)
                        } else if (timeQuotaManager.isActiveWindow()) {
                            startTicker()
                        }
                    }
                }
            }
        }
    }

    private val tickerRunnable = object : Runnable {
        override fun run() {
            val pkg = currentTargetPackage
            if (pkg == null || !isScreenOn || !timeQuotaManager.isActiveWindow()) {
                timeQuotaManager.flush()
                stopTicker()
                return
            }

            if (timeQuotaManager.isBlocked(pkg)) {
                blockApp(pkg)
                return
            }

            timeQuotaManager.addSecond(pkg)

            if (timeQuotaManager.isBlocked(pkg)) {
                blockApp(pkg)
                return
            }

            handler.postDelayed(this, 1000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        timeQuotaManager = TimeQuotaManager(this)
        timeQuotaManager.checkAndResetDaily()

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        isScreenOn = pm.isInteractive

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg == "com.android.systemui" || pkg == "android") return

        timeQuotaManager.checkAndResetDaily()

        if (pkg == packageName) {
            currentTargetPackage = null
            timeQuotaManager.flush()
            stopTicker()
            return
        }

        if (pkg == currentTargetPackage) {
            if (timeQuotaManager.isBlocked(pkg)) {
                blockApp(pkg)
            } else if (isScreenOn && timeQuotaManager.isActiveWindow() && !isTickerRunning) {
                startTicker()
            }
            return
        }

        val targetKey = TimeQuotaManager.getKeyForPackage(pkg)
        if (targetKey == null) {
            currentTargetPackage = null
            timeQuotaManager.flush()
            stopTicker()
            return
        }

        currentTargetPackage = pkg

        if (!isScreenOn || !timeQuotaManager.isActiveWindow()) {
            timeQuotaManager.flush()
            stopTicker()
            return
        }

        if (timeQuotaManager.isBlocked(pkg)) {
            blockApp(pkg)
        } else {
            startTicker()
        }
    }

    private fun startTicker() {
        if (isTickerRunning) return
        isTickerRunning = true
        handler.postDelayed(tickerRunnable, 1000L)
    }

    private fun stopTicker() {
        isTickerRunning = false
        handler.removeCallbacks(tickerRunnable)
    }

    private fun blockApp(pkg: String) {
        timeQuotaManager.flush()
        currentTargetPackage = null
        stopTicker()

        performGlobalAction(GLOBAL_ACTION_HOME)

        val lockIntent = Intent(this, LockActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra("BLOCKED_PACKAGE", pkg)
        }
        startActivity(lockIntent)
    }

    override fun onInterrupt() {
        timeQuotaManager.flush()
        stopTicker()
    }

    override fun onDestroy() {
        super.onDestroy()
        timeQuotaManager.flush()
        stopTicker()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
    }
}
