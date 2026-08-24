package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.model.Alarm
import com.example.ui.alert.AlarmAlertActivity
import com.example.util.AlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AlarmService : Service() {

    private lateinit var soundPlayer: AlarmSoundPlayer
    private val serviceScope = CoroutineScope(Dispatchers.IO)
    private var autoStopJob: Job? = null

    companion object {
        const val CHANNEL_ID = "alarm_ringing_channel"
        const val NOTIFICATION_ID = 2026

        const val ACTION_START_ALARM = "com.example.action.START_ALARM"
        const val ACTION_DISMISS = "com.example.action.DISMISS_ALARM"
        const val ACTION_SNOOZE = "com.example.action.SNOOZE_ALARM"

        var isAlarmRinging = false
            private set
        var currentRingingAlarmId: Long = -1L
            private set
        var currentAlarmLabel: String = ""
            private set
    }

    override fun onCreate() {
        super.onCreate()
        soundPlayer = AlarmSoundPlayer(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        when (action) {
            ACTION_START_ALARM -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                val label = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL) ?: ""
                val soundType = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_SOUND) ?: Alarm.SOUND_DEFAULT
                val isVibrate = intent.getBooleanExtra(AlarmScheduler.EXTRA_ALARM_VIBRATE, true)
                val snoozeMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_SNOOZE_MINUTES, 10)

                currentRingingAlarmId = alarmId
                currentAlarmLabel = label
                isAlarmRinging = true

                // Start Foreground with high priority notification
                val notification = buildAlarmNotification(alarmId, label, soundType, isVibrate, snoozeMinutes)
                startForeground(NOTIFICATION_ID, notification)

                // Play alarm sound and vibration
                soundPlayer.play(soundType, isVibrate, loop = true)

                // Auto stop after 5 minutes
                autoStopJob?.cancel()
                autoStopJob = serviceScope.launch {
                    delay(5 * 60 * 1000L)
                    stopAlarm()
                }
            }
            ACTION_DISMISS -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, currentRingingAlarmId)
                handleDismiss(alarmId)
            }
            ACTION_SNOOZE -> {
                val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, currentRingingAlarmId)
                val label = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL) ?: currentAlarmLabel
                val soundType = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_SOUND) ?: Alarm.SOUND_DEFAULT
                val isVibrate = intent.getBooleanExtra(AlarmScheduler.EXTRA_ALARM_VIBRATE, true)
                val snoozeMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_SNOOZE_MINUTES, 10)
                handleSnooze(alarmId, label, soundType, isVibrate, snoozeMinutes)
            }
            else -> {
                stopAlarm()
            }
        }

        return START_NOT_STICKY
    }

    private fun handleDismiss(alarmId: Long) {
        serviceScope.launch {
            if (alarmId > 0) {
                val db = AppDatabase.getDatabase(applicationContext)
                val alarm = db.alarmDao().getAlarmById(alarmId)
                if (alarm != null) {
                    if (alarm.repeatDays.isEmpty()) {
                        // One-time alarm, turn off
                        db.alarmDao().updateAlarm(alarm.copy(isEnabled = false))
                    } else {
                        // Recurring alarm, schedule next occurrence
                        AlarmScheduler.scheduleAlarm(applicationContext, alarm)
                    }
                }
            }
            stopAlarm()
        }
    }

    private fun handleSnooze(alarmId: Long, label: String, soundType: String, isVibrate: Boolean, snoozeMinutes: Int) {
        AlarmScheduler.scheduleSnooze(applicationContext, alarmId, label, soundType, isVibrate, snoozeMinutes)
        stopAlarm()
    }

    private fun stopAlarm() {
        isAlarmRinging = false
        currentRingingAlarmId = -1L
        currentAlarmLabel = ""
        autoStopJob?.cancel()
        soundPlayer.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildAlarmNotification(
        alarmId: Long,
        label: String,
        soundType: String,
        isVibrate: Boolean,
        snoozeMinutes: Int
    ): Notification {
        val title = if (label.isNotBlank()) label else "Alarm Berdering!"
        val content = "Ketuk untuk membuka alarm atau geser untuk mematikan."

        // Fullscreen Intent to AlarmAlertActivity
        val fullScreenIntent = Intent(this, AlarmAlertActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmScheduler.EXTRA_ALARM_LABEL, label)
            putExtra(AlarmScheduler.EXTRA_ALARM_SOUND, soundType)
            putExtra(AlarmScheduler.EXTRA_ALARM_VIBRATE, isVibrate)
            putExtra(AlarmScheduler.EXTRA_ALARM_SNOOZE_MINUTES, snoozeMinutes)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            alarmId.toInt(),
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Dismiss Action
        val dismissIntent = Intent(this, AlarmService::class.java).apply {
            action = ACTION_DISMISS
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
        }
        val dismissPendingIntent = PendingIntent.getService(
            this,
            (alarmId + 1000).toInt(),
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Snooze Action
        val snoozeIntent = Intent(this, AlarmService::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmScheduler.EXTRA_ALARM_LABEL, label)
            putExtra(AlarmScheduler.EXTRA_ALARM_SOUND, soundType)
            putExtra(AlarmScheduler.EXTRA_ALARM_VIBRATE, isVibrate)
            putExtra(AlarmScheduler.EXTRA_ALARM_SNOOZE_MINUTES, snoozeMinutes)
        }
        val snoozePendingIntent = PendingIntent.getService(
            this,
            (alarmId + 2000).toInt(),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(content)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Matikan", dismissPendingIntent)
            .addAction(android.R.drawable.ic_popup_reminder, "Tunda ($snoozeMinutes mnt)", snoozePendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Alarm Berdering",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifikasi suara dan layar penuh saat alarm berdering"
                setSound(null, null) // Sound is handled by AlarmSoundPlayer
                enableVibration(false) // Vibration is handled by AlarmSoundPlayer
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopAlarm()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
