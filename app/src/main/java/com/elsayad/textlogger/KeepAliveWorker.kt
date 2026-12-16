package com.elsayad.textlogger

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Worker
import androidx.work.WorkerParameters

class KeepAliveWorker(
    context: Context,
    params: WorkerParameters
) : Worker(context, params) {

    override fun doWork(): Result {
        val prefs = PrefsManager(applicationContext)
        if (prefs.backgroundServiceEnabled) {
            BackgroundService.scheduleWatchdogAlarm(applicationContext)
            if (!BackgroundService.isActuallyRunning(applicationContext)) {
                val intent = Intent(applicationContext, BackgroundService::class.java)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        applicationContext.startForegroundService(intent)
                    } else {
                        applicationContext.startService(intent)
                    }
                } catch (_: Exception) {
                    return Result.retry()
                }
            }
        }
        return Result.success()
    }
}
