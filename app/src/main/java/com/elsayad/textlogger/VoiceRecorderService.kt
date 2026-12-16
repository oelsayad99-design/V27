package com.elsayad.textlogger

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.withLock

class VoiceRecorderService : Service() {

    private var mediaRecorder: MediaRecorder? = null
    private var activeTempFile: File? = null
    private var isRecording = false

    private val handler = Handler(Looper.getMainLooper())
    private val rotateRunnable = Runnable {
        if (isRecording && !isServiceDestroyed) {
            finalizeCurrentSegment()
            startNewSegment()
        }
    }

    @Volatile
    private var isServiceDestroyed = false

    override fun onCreate() {
        super.onCreate()
        isServiceDestroyed = false
        createNotificationChannel()
        if (!startForegroundWithType()) {
            isRunning = false
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRecordingAndService()
            return START_NOT_STICKY
        }

        if (!isRecording && !isServiceDestroyed) {
            isRunning = true
            startNewSegment()
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithType(): Boolean {
        return try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun createMediaRecorder(): MediaRecorder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
    }

    private fun startNewSegment() {
        if (isServiceDestroyed) return

        val dir = PrefsManager.getVoiceRecordingsDir(this)
        val tempFile = File(dir, "recording_active.m4a")
        if (tempFile.exists()) {
            tempFile.delete()
        }

        val audioSources = listOf(
            MediaRecorder.AudioSource.VOICE_CALL,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.DEFAULT
        )

        var startedRecorder: MediaRecorder? = null
        for (source in audioSources) {
            val recorder = createMediaRecorder()
            try {
                recorder.apply {
                    setAudioSource(source)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioEncodingBitRate(64000)
                    setAudioSamplingRate(44100)
                    setOutputFile(tempFile.absolutePath)
                    prepare()
                    start()
                }
                startedRecorder = recorder
                break
            } catch (e: Exception) {
                e.printStackTrace()
                try {
                    recorder.release()
                } catch (_: Exception) {
                }
                if (tempFile.exists()) tempFile.delete()
            }
        }

        if (startedRecorder != null) {
            mediaRecorder = startedRecorder
            activeTempFile = tempFile
            isRecording = true

            handler.removeCallbacks(rotateRunnable)
            handler.postDelayed(rotateRunnable, SEGMENT_DURATION_MS)
        } else {
            isRecording = false
            isRunning = false
            stopSelf()
        }
    }

    private fun finalizeCurrentSegment() {
        handler.removeCallbacks(rotateRunnable)
        val recorder = mediaRecorder
        val tempFile = activeTempFile
        mediaRecorder = null
        activeTempFile = null
        isRecording = false

        if (recorder != null) {
            try {
                recorder.stop()
            } catch (_: Exception) {
            }
            try {
                recorder.release()
            } catch (_: Exception) {
            }
        }

        var savedAudio = false
        if (tempFile != null && tempFile.exists() && tempFile.length() > 0L) {
            PrefsManager.audioLock.withLock {
                val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
                val finalFile = File(tempFile.parentFile, "Voice_$timestamp.m4a")
                if (!tempFile.renameTo(finalFile)) {
                    try {
                        tempFile.copyTo(finalFile, overwrite = true)
                    } catch (_: Exception) {
                    }
                    tempFile.delete()
                }
                savedAudio = finalFile.exists() && finalFile.length() > 0L
            }
        } else if (tempFile != null && tempFile.exists()) {
            tempFile.delete()
        }

        if (savedAudio) {
            enqueueImmediateEmailSend()
        }
    }

    private fun enqueueImmediateEmailSend() {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val workRequest = OneTimeWorkRequestBuilder<EmailWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(applicationContext).enqueueUniqueWork(
                "ImmediateCallAudioSend",
                ExistingWorkPolicy.REPLACE,
                workRequest
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopRecordingAndService() {
        isRunning = false
        finalizeCurrentSegment()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.voice_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.voice_channel_description)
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
            .setContentTitle(getString(R.string.voice_notification_title))
            .setContentText(getString(R.string.voice_notification_text))
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()
    }

    override fun onDestroy() {
        isServiceDestroyed = true
        isRunning = false
        finalizeCurrentSegment()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.elsayad.textlogger.VOICE_START"
        const val ACTION_STOP = "com.elsayad.textlogger.VOICE_STOP"
        private const val CHANNEL_ID = "voice_transcriber_channel"
        private const val NOTIFICATION_ID = 1002
        private const val SEGMENT_DURATION_MS = 10 * 60 * 1000L

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
