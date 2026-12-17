package com.shivam.mitra

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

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
                    stopTicker()
                    if (::timeQuotaManager.isInitialized) timeQuotaManager.flushBackup()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    isScreenOn = true
                    val pkg = currentTargetPackage
                    if (pkg != null && TimeQuotaManager.isTargetPackage(pkg)) {
                        if (timeQuotaManager.isBlocked()) {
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
                stopTicker()
                return
            }
            if (!TimeQuotaManager.isTargetPackage(pkg)) {
                stopTicker()
                return
            }
            if (timeQuotaManager.isBlocked()) {
                blockApp(pkg)
                return
            }
            val allowed = timeQuotaManager.addSecond()
            if (!allowed || timeQuotaManager.isBlocked()) {
                blockApp(pkg)
                return
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        timeQuotaManager = TimeQuotaManager(this)
        timeQuotaManager.ensureDailyRollover()

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        isScreenOn = pm.isInteractive

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!::timeQuotaManager.isInitialized) {
            timeQuotaManager = TimeQuotaManager(this)
        }

        val type = event.eventType
        val pkg = event.packageName?.toString() ?: ""

        // 0. ANTI-BYPASS SETTINGS GUARD (sirf window change par, 10 AM - 5 PM)
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            pkg == "com.android.settings" &&
            timeQuotaManager.isActiveWindow()
        ) {
            if (isMitraProtectedSettingsScreen()) {
                performGlobalAction(GLOBAL_ACTION_BACK)
                performGlobalAction(GLOBAL_ACTION_HOME)
                return
            }
        }

        // 1. 24/7 TYPING BLOCKER (YouTube Search + Har App)
        if (type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED ||
            type == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            val sourceNode = event.source
            if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
                (sourceNode == null || !sourceNode.isEditable)
            ) {
                return
            }

            val combinedText = extractTypedText(event, sourceNode)
            if (TypingGuard.containsBlockedContent(combinedText)) {
                clearInputNode(sourceNode)
                performGlobalAction(GLOBAL_ACTION_BACK)
                performGlobalAction(GLOBAL_ACTION_HOME)
                return
            }
            return
        }

        // 2. QUOTA + LOAN LOGIC
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        if (pkg == "com.android.systemui" || pkg == "android") return

        timeQuotaManager.ensureDailyRollover()

        if (pkg == packageName) {
            currentTargetPackage = null
            stopTicker()
            return
        }

        if (!TimeQuotaManager.isTargetPackage(pkg)) {
            currentTargetPackage = null
            stopTicker()
            return
        }

        currentTargetPackage = pkg

        if (timeQuotaManager.isBlocked()) {
            blockApp(pkg)
        } else {
            if (isScreenOn && timeQuotaManager.isActiveWindow()) {
                startTicker()
            } else {
                stopTicker()
            }
        }
    }

    private fun isMitraProtectedSettingsScreen(): Boolean {
        val root = rootInActiveWindow ?: return false
        return try {
            val hasMitraTitle =
                root.findAccessibilityNodeInfosByText("Mitra").isNotEmpty() ||
                    root.findAccessibilityNodeInfosByText("मित्र").isNotEmpty()

            if (!hasMitraTitle) return false

            root.findAccessibilityNodeInfosByText("Clear data").isNotEmpty() ||
                root.findAccessibilityNodeInfosByText("Clear storage").isNotEmpty() ||
                root.findAccessibilityNodeInfosByText("Storage usage").isNotEmpty() ||
                root.findAccessibilityNodeInfosByText("Force stop").isNotEmpty() ||
                root.findAccessibilityNodeInfosByText("Uninstall").isNotEmpty() ||
                root.findAccessibilityNodeInfosByText("Deactivate").isNotEmpty() ||
                root.findAccessibilityNodeInfosByText("Remove").isNotEmpty() ||
                root.findAccessibilityNodeInfosByText("Device admin").isNotEmpty() ||
                root.findAccessibilityNodeInfosByText("Use service").isNotEmpty() ||
                root.findAccessibilityNodeInfosByText("डेटा साफ़ करें").isNotEmpty() ||
                root.findAccessibilityNodeInfosByText("स्टोरेज").isNotEmpty() ||
                root.findAccessibilityNodeInfosByText("बलपूर्वक रोकें").isNotEmpty()
        } catch (_: Exception) {
            false
        } finally {
            try { root.recycle() } catch (_: Exception) { }
        }
    }

    private fun extractTypedText(event: AccessibilityEvent, node: AccessibilityNodeInfo?): String {
        val sb = StringBuilder()
        event.text?.forEach { sb.append(it).append(' ') }
        if (node != null) {
            node.text?.let { sb.append(it).append(' ') }
            node.contentDescription?.let { sb.append(it).append(' ') }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child != null) {
                    if (child.isEditable || child.text != null) {
                        child.text?.let { sb.append(it).append(' ') }
                    }
                    child.recycle()
                }
            }
        }
        return sb.toString()
    }

    private fun clearInputNode(node: AccessibilityNodeInfo?) {
        if (node == null) return
        try {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } catch (_: Exception) { }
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
        stopTicker()
        currentTargetPackage = null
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
        stopTicker()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopTicker()
        if (::timeQuotaManager.isInitialized) timeQuotaManager.flushBackup()
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) { }
    }
}
