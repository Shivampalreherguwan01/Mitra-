package com.shivam.mitra

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            MitraForegroundService.start(context)
            val manager = TimeQuotaManager(context)
            manager.ensureDailyRollover()
            manager.flushBackup()
        }
    }
}
