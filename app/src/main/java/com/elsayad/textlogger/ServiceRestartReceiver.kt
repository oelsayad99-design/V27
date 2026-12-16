package com.elsayad.textlogger

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class ServiceRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = PrefsManager(context)
        if (!prefs.backgroundServiceEnabled) return

        // Always re-arm the watchdog first so the restart loop never breaks
        BackgroundService.scheduleWatchdogAlarm(context)

        if (!BackgroundService.isActuallyRunning(context)) {
            val serviceIntent = Intent(context, BackgroundService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            } catch (_: Exception) {
                try {
                    val workRequest = OneTimeWorkRequestBuilder<KeepAliveWorker>()
                        .setInitialDelay(2, TimeUnit.SECONDS)
                        .build()
                    WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                        "background_keep_alive_restart",
                        ExistingWorkPolicy.REPLACE,
                        workRequest
                    )
                } catch (_: Exception) {
                }
            }
        }
    }
}
