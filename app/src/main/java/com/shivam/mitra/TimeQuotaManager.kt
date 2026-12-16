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

    private val inMemoryUsed = mutableMapOf(
        KEY_YT to -1L,
        KEY_IG to -1L,
        KEY_FB to -1L
    )
    private var ticksSinceFlush = 0

    companion object {
        private const val PREFS_NAME = "mitra_quota_prefs"
        private const val KEY_DATE = "last_date"
        private const val KEY_YT = "yt_sec"
        private const val KEY_IG = "ig_sec"
        private const val KEY_FB = "fb_sec"

        const val QUOTA_SECONDS = 3600L

        const val PKG_YOUTUBE = "com.google.android.youtube"
        const val PKG_INSTAGRAM = "com.instagram.android"
        const val PKG_FACEBOOK = "com.facebook.katana"
        const val PKG_FACEBOOK_LITE = "com.facebook.lite"

        fun getKeyForPackage(packageName: String?): String? {
            return when (packageName) {
                PKG_YOUTUBE -> KEY_YT
                PKG_INSTAGRAM -> KEY_IG
                PKG_FACEBOOK, PKG_FACEBOOK_LITE -> KEY_FB
                else -> null
            }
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

    fun isActiveWindow(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour in 10..16 // 10:00 AM to 04:59:59 PM
    }

    fun getWindowStatusText(): String {
        return if (isActiveWindow()) {
            "Active Window (10:00 AM – 05:00 PM) — Monitoring ON"
        } else {
            "Off / Papa-Safe Window (05:00 PM – 10:00 AM) — Free"
        }
    }

    fun checkAndResetDaily() {
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val savedDate = prefs.getString(KEY_DATE, "")
        if (today != savedDate) {
            prefs.edit()
                .putString(KEY_DATE, today)
                .putLong(KEY_YT, 0L)
                .putLong(KEY_IG, 0L)
                .putLong(KEY_FB, 0L)
                .apply()
            inMemoryUsed[KEY_YT] = 0L
            inMemoryUsed[KEY_IG] = 0L
            inMemoryUsed[KEY_FB] = 0L
        }
    }

    @Synchronized
    fun getUsedSeconds(key: String): Long {
        val mem = inMemoryUsed[key]
        if (mem != null && mem >= 0L) return mem
        val loaded = prefs.getLong(key, 0L)
        inMemoryUsed[key] = loaded
        return loaded
    }

    @Synchronized
    fun getUsedSecondsForPackage(packageName: String?): Long {
        val key = getKeyForPackage(packageName) ?: return 0L
        return getUsedSeconds(key)
    }

    @Synchronized
    fun getRemainingSeconds(key: String): Long {
        val used = getUsedSeconds(key)
        return (QUOTA_SECONDS - used).coerceAtLeast(0L)
    }

    @Synchronized
    fun addSecond(packageName: String) {
        checkAndResetDaily()
        val key = getKeyForPackage(packageName) ?: return
        val current = getUsedSeconds(key)
        if (current >= QUOTA_SECONDS + 5) return
        val updated = current + 1L
        inMemoryUsed[key] = updated
        ticksSinceFlush++
        if (ticksSinceFlush >= 5) {
            flush()
        }
    }

    @Synchronized
    fun flush() {
        val editor = prefs.edit()
        for ((k, v) in inMemoryUsed) {
            if (v >= 0L) {
                editor.putLong(k, v)
            }
        }
        editor.apply()
        ticksSinceFlush = 0
    }

    @Synchronized
    fun isBlocked(packageName: String?): Boolean {
        if (!isActiveWindow()) return false
        val key = getKeyForPackage(packageName) ?: return false
        return getUsedSeconds(key) >= QUOTA_SECONDS
    }

    @Synchronized
    fun resetAllTimers() {
        inMemoryUsed[KEY_YT] = 0L
        inMemoryUsed[KEY_IG] = 0L
        inMemoryUsed[KEY_FB] = 0L
        flush()
    }
}
