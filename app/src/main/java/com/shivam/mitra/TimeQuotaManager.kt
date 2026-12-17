package com.shivam.mitra

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class TimeQuotaManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var lastBackupSaveMs = 0L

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

    init {
        restoreFromBackupIfCleared()
    }

    private fun getBackupFile(): File? {
        return try {
            val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            if (!docs.exists()) docs.mkdirs()
            File(docs, ".mitra_state.dat")
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    private fun restoreFromBackupIfCleared() {
        val currentDate = prefs.getString(KEY_DATE, "") ?: ""
        val currentUsed = prefs.getLong(KEY_USED, 0L)
        val currentDebt = prefs.getLong(KEY_DEBT_OUT, 0L)
        val currentLoan = prefs.getLong(KEY_LOAN_GRANTED, 0L)

        if (currentDate.isNotEmpty() && (currentUsed > 0L || currentDebt > 0L || currentLoan > 0L)) {
            return
        }

        try {
            val file = getBackupFile() ?: return
            if (!file.exists()) return
            val parts = file.readText().trim().split("|")
            if (parts.size != 5) return

            val bDate = parts[0]
            val bUsed = parts[1].toLongOrNull() ?: 0L
            val bBase = parts[2].toLongOrNull() ?: DAILY_BASE_SECONDS
            val bLoan = parts[3].toLongOrNull() ?: 0L
            val bDebt = parts[4].toLongOrNull() ?: 0L

            if (bDate.isNotEmpty() && (bUsed > currentUsed || bDebt > currentDebt || bLoan > currentLoan || currentDate.isEmpty())) {
                prefs.edit()
                    .putString(KEY_DATE, bDate)
                    .putLong(KEY_USED, bUsed)
                    .putLong(KEY_BASE_TODAY, bBase)
                    .putLong(KEY_LOAN_GRANTED, bLoan)
                    .putLong(KEY_DEBT_OUT, bDebt)
                    .apply()
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    private fun saveBackupState(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastBackupSaveMs < 3000L) return
        lastBackupSaveMs = now
        try {
            val file = getBackupFile() ?: return
            val d = prefs.getString(KEY_DATE, "") ?: ""
            val u = prefs.getLong(KEY_USED, 0L)
            val b = prefs.getLong(KEY_BASE_TODAY, DAILY_BASE_SECONDS)
            val l = prefs.getLong(KEY_LOAN_GRANTED, 0L)
            val debt = prefs.getLong(KEY_DEBT_OUT, 0L)
            file.writeText("$d|$u|$b|$l|$debt")
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun flushBackup() {
        saveBackupState(true)
    }

    private fun todayString(): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    private fun daysBetween(savedDate: String, todayDate: String): Int {
        return try {
            val sdf = SimpleDateFormat("yyyyMMdd", Locale.US)
            val d1 = sdf.parse(savedDate) ?: return 1
            val d2 = sdf.parse(todayDate) ?: return 1
            val diff = d2.time - d1.time
            val days = (diff / (24 * 60 * 60 * 1000L)).toInt()
            days.coerceAtLeast(1)
        } catch (_: Exception) {
            1
        }
    }

    fun isActiveWindow(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour in 10..16
    }

    fun getWindowStatusText(): String {
        return if (isActiveWindow()) {
            "Active Window (10:00 AM - 05:00 PM) - Monitoring ON"
        } else {
            "Off / Papa-Safe Window (05:00 PM - 10:00 AM) - Free"
        }
    }

    @Synchronized
    fun ensureDailyRollover() {
        restoreFromBackupIfCleared()
        val today = todayString()
        val savedDate = prefs.getString(KEY_DATE, "") ?: ""
        if (savedDate == today) return
        if (!isActiveWindow()) return

        val previousDebtOut = prefs.getLong(KEY_DEBT_OUT, 0L)

        if (savedDate.isEmpty()) {
            prefs.edit()
                .putString(KEY_DATE, today)
                .putLong(KEY_USED, 0L)
                .putLong(KEY_BASE_TODAY, DAILY_BASE_SECONDS)
                .putLong(KEY_LOAN_GRANTED, 0L)
                .putLong(KEY_DEBT_OUT, 0L)
                .apply()
            saveBackupState(true)
            return
        }

        val elapsedDays = daysBetween(savedDate, today)
        val repayFromMissedDays = minOf(previousDebtOut, (elapsedDays - 1).toLong() * DAILY_BASE_SECONDS)
        val debtBeforeToday = previousDebtOut - repayFromMissedDays
        val repayToday = minOf(debtBeforeToday, DAILY_BASE_SECONDS)
        val newDebtStart = debtBeforeToday - repayToday
        val newBaseToday = DAILY_BASE_SECONDS - repayToday

        prefs.edit()
            .putString(KEY_DATE, today)
            .putLong(KEY_USED, 0L)
            .putLong(KEY_BASE_TODAY, newBaseToday)
            .putLong(KEY_LOAN_GRANTED, 0L)
            .putLong(KEY_DEBT_OUT, newDebtStart)
            .apply()
        saveBackupState(true)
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
    fun getAvailableLoanMinutes(): Int = (getAvailableLoanSeconds() / 60L).toInt()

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
        saveBackupState(false)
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
        saveBackupState(true)
        return true
    }
}
