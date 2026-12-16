package com.elsayad.textlogger

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class BackgroundService : Service() {

    companion object {
        const val CHANNEL_ID = "background_service_channel"
        const val NOTIFICATION_ID = 1001
        private const val RESTART_REQUEST_CODE = 1002

        @Volatile
        var isRunning: Boolean = false
            private set

        fun isActuallyRunning(context: Context): Boolean {
            if (!isRunning) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                if (nm != null) {
                    return nm.activeNotifications.any { it.id == NOTIFICATION_ID }
                }
            }
            return true
        }

        private const val WATCHDOG_REQUEST_CODE = 1003
        private const val WATCHDOG_INTERVAL_MS = 30_000L
        private const val PERIODIC_WORK_NAME = "background_keep_alive_periodic"

        fun schedulePeriodicKeepAlive(context: Context) {
            try {
                val periodicRequest = PeriodicWorkRequestBuilder<KeepAliveWorker>(
                    15, TimeUnit.MINUTES
                ).build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    periodicRequest
                )
            } catch (_: Exception) {
            }
        }

        fun scheduleWatchdogAlarm(context: Context, delayMs: Long = WATCHDOG_INTERVAL_MS) {
            val appCtx = context.applicationContext
            val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(appCtx, ServiceRestartReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pendingIntent = PendingIntent.getBroadcast(
                appCtx,
                WATCHDOG_REQUEST_CODE,
                intent,
                flags
            )
            val triggerAt = SystemClock.elapsedRealtime() + delayMs
            try {
                val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    if (canExact) {
                        alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.ELAPSED_REALTIME_WAKEUP,
                            triggerAt,
                            pendingIntent
                        )
                    } else {
                        alarmManager.setAndAllowWhileIdle(
                            AlarmManager.ELAPSED_REALTIME_WAKEUP,
                            triggerAt,
                            pendingIntent
                        )
                    }
                } else {
                    alarmManager.setExact(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAt,
                        pendingIntent
                    )
                }
            } catch (_: Exception) {
            }
        }

        fun cancelWatchdog(context: Context) {
            val appCtx = context.applicationContext
            try {
                WorkManager.getInstance(appCtx).cancelUniqueWork(PERIODIC_WORK_NAME)
            } catch (_: Exception) {
            }
            val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(appCtx, ServiceRestartReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pendingIntent = PendingIntent.getBroadcast(
                appCtx,
                WATCHDOG_REQUEST_CODE,
                intent,
                flags
            )
            alarmManager.cancel(pendingIntent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        val hasLocPerm = LocationTracker.hasLocationPermission(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val serviceType = if (hasLocPerm) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            startForeground(
                NOTIFICATION_ID,
                notification,
                serviceType
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        isRunning = true

        if (PrefsManager(this).liveLocationEnabled && hasLocPerm) {
            LocationTracker.startTracking(this)
        }

        if (PrefsManager(this).backgroundServiceEnabled) {
            schedulePeriodicKeepAlive(applicationContext)
            scheduleWatchdogAlarm(applicationContext)
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (PrefsManager(this).backgroundServiceEnabled) {
            scheduleRestart()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onTimeout(startId: Int) {
        if (PrefsManager(this).backgroundServiceEnabled) {
            scheduleRestart()
        }
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        LocationTracker.stopTracking()
        try {
            getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        } catch (_: Exception) {
        }
        if (PrefsManager(this).backgroundServiceEnabled) {
            scheduleRestart()
        }
        super.onDestroy()
    }

    private fun scheduleRestart() {
        try {
            val workRequest = androidx.work.OneTimeWorkRequestBuilder<KeepAliveWorker>()
                .setInitialDelay(3, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            androidx.work.WorkManager.getInstance(applicationContext).enqueueUniqueWork(
                "background_keep_alive_restart",
                androidx.work.ExistingWorkPolicy.REPLACE,
                workRequest
            )
        } catch (_: Exception) {
        }
        // Trigger ServiceRestartReceiver via exact alarm in 1.5s so it can restart safely and keep the watchdog alive
        scheduleWatchdogAlarm(applicationContext, 1500L)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.bg_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = getString(R.string.bg_channel_description)
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }

            getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle(getString(R.string.bg_notification_title))
            .setContentText(getString(R.string.bg_notification_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pendingIntent)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
