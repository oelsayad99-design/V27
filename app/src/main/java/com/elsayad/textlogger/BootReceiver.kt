package com.elsayad.textlogger

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            val prefs = PrefsManager(context)
            if (prefs.email.isNotBlank() && prefs.appPassword.isNotBlank()) {
                MainActivity.schedulePeriodicWorker(context, prefs.intervalMinutes)
            }
            if (prefs.backgroundServiceEnabled) {
                BackgroundService.schedulePeriodicKeepAlive(context)
                BackgroundService.scheduleWatchdogAlarm(context)
                val serviceIntent = Intent(context, BackgroundService::class.java)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(serviceIntent)
                    } else {
                        context.startService(serviceIntent)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }
}
