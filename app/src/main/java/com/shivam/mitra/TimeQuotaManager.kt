package com.shivam.mitra

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class TimeQuotaManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "mitra_quota_prefs_v2"
        private const val KEY_DATE = "last_date"
        private const val KEY_USED = "used_today"
        private const val KEY_BASE_TODAY = "base_today"
        private const val KEY_LOAN_GRANTED = "loan_granted_today"
        private const val KEY_DEBT_OUT = "debt_outstanding"

        const val DAILY_BASE_SECONDS = 3600L
        const val MAX_DEBT_SECONDS = 7200L
        const val MAX_SINGLE_LOAN_MINUTES = 120

        const val PKG_YOUTUBE = "com.google.android.youtube"
        const val PKG_INSTAGRAM = "com.instagram.android"
        const val PKG_FACEBOOK = "com.facebook.katana"
        const val PKG_FACEBOOK_LITE = "com.facebook.lite"

        fun isTargetPackage(packageName: String?): Boolean {
            return packageName == PKG_YOUTUBE ||
                packageName == PKG_INSTAGRAM ||
                packageName == PKG_FACEBOOK ||
                packageName == PKG_FACEBOOK_LITE
        }

        fun getAppDisplayName(packageName: String?): String {
            return when (packageName) {
                PKG_YOUTUBE -> "YouTube"
                PKG_INSTAGRAM -> "Instagram"
                PKG_FACEBOOK, PKG_FACEBOOK_LITE -> "Facebook"
                else -> "App"
            }
        }
    }

    private fun todayString(): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    fun isActiveWindow(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour in 10..16
    }

    fun getWindowStatusText(): String {
        return if (isActiveWindow()) {
            "Active Window (10:00 AM – 05:00 PM) — Monitoring ON"
        } else {
            "Off / Papa-Safe Window (05:00 PM – 10:00 AM) — Free"
        }
    }

    @Synchronized
    fun ensureDailyRollover() {
        val today = todayString()
        val savedDate = prefs.getString(KEY_DATE, "")
        if (savedDate == today) return
        if (!isActiveWindow()) return

        val previousDebtOut = prefs.getLong(KEY_DEBT_OUT, 0L)
        val repay = minOf(previousDebtOut, DAILY_BASE_SECONDS)
        val newDebtStart = previousDebtOut - repay
        val newBaseToday = DAILY_BASE_SECONDS - repay

        prefs.edit()
            .putString(KEY_DATE, today)
            .putLong(KEY_USED, 0L)
            .putLong(KEY_BASE_TODAY, newBaseToday)
            .putLong(KEY_LOAN_GRANTED, 0L)
            .putLong(KEY_DEBT_OUT, newDebtStart)
            .apply()
    }

    @Synchronized
    fun getBaseTodaySeconds(): Long {
        ensureDailyRollover()
        return prefs.getLong(KEY_BASE_TODAY, DAILY_BASE_SECONDS)
    }

    @Synchronized
    fun getUsedTodaySeconds(): Long {
        ensureDailyRollover()
        return prefs.getLong(KEY_USED, 0L)
    }

    @Synchronized
    fun getLoanGrantedTodaySeconds(): Long {
        ensureDailyRollover()
        return prefs.getLong(KEY_LOAN_GRANTED, 0L)
    }

    @Synchronized
    fun getLoanUsedTodaySeconds(): Long {
        val base = getBaseTodaySeconds()
        val used = getUsedTodaySeconds()
        val granted = getLoanGrantedTodaySeconds()
        return (used - base).coerceAtLeast(0L).coerceAtMost(granted)
    }

    @Synchronized
    fun getLoanRemainingTodaySeconds(): Long {
        val granted = getLoanGrantedTodaySeconds()
        val loanUsed = getLoanUsedTodaySeconds()
        return (granted - loanUsed).coerceAtLeast(0L)
    }

    @Synchronized
    fun getDebtOutstandingSeconds(): Long {
        ensureDailyRollover()
        return prefs.getLong(KEY_DEBT_OUT, 0L)
    }

    @Synchronized
    fun getBaseRemainingTodaySeconds(): Long {
        val base = getBaseTodaySeconds()
        val used = getUsedTodaySeconds()
        return (base - used).coerceAtLeast(0L)
    }

    @Synchronized
    fun getAvailableLoanSeconds(): Long {
        ensureDailyRollover()
        val debtOut = getDebtOutstandingSeconds()
        val loanRemaining = getLoanRemainingTodaySeconds()
        val potentialDebt = debtOut + loanRemaining
        return (MAX_DEBT_SECONDS - potentialDebt).coerceAtLeast(0L)
    }

    @Synchronized
    fun getAvailableLoanMinutes(): Int {
        return (getAvailableLoanSeconds() / 60L).toInt()
    }

    @Synchronized
    fun addSecond(): Boolean {
        ensureDailyRollover()
        if (!isActiveWindow()) return false

        val base = getBaseTodaySeconds()
        val used = getUsedTodaySeconds()
        val granted = getLoanGrantedTodaySeconds()
        val debtOut = getDebtOutstandingSeconds()

        if (used >= base + granted) return false

        val newUsed = used + 1L
        var newDebtOut = debtOut

        val loanUsedBefore = (used - base).coerceAtLeast(0L).coerceAtMost(granted)
        val loanUsedAfter = (newUsed - base).coerceAtLeast(0L).coerceAtMost(granted)
        if (loanUsedAfter > loanUsedBefore) {
            newDebtOut += (loanUsedAfter - loanUsedBefore)
        }

        prefs.edit()
            .putLong(KEY_USED, newUsed)
            .putLong(KEY_DEBT_OUT, newDebtOut)
            .apply()
        return true
    }

    @Synchronized
    fun isBlocked(): Boolean {
        ensureDailyRollover()
        if (!isActiveWindow()) return false
        val base = getBaseTodaySeconds()
        val granted = getLoanGrantedTodaySeconds()
        val used = getUsedTodaySeconds()
        return used >= base + granted
    }

    @Synchronized
    fun requestLoan(minutes: Int): Boolean {
        ensureDailyRollover()
        if (!isActiveWindow()) return false
        if (minutes < 1 || minutes > MAX_SINGLE_LOAN_MINUTES) return false

        val requestedSeconds = minutes * 60L
        val available = getAvailableLoanSeconds()
        if (requestedSeconds > available) return false

        val granted = getLoanGrantedTodaySeconds()
        prefs.edit()
            .putLong(KEY_LOAN_GRANTED, granted + requestedSeconds)
            .apply()
        return true
    }
}
