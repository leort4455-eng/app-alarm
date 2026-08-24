package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.data.local.AppDatabase
import com.example.data.repository.AlarmRepository

class AlarmApplication : Application() {

    val database by lazy { AppDatabase.getDatabase(this) }
    val repository by lazy { AlarmRepository(database.alarmDao()) }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val alarmChannel = NotificationChannel(
                "alarm_ringing_channel",
                "Alarm Berdering",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifikasi alarm bersuara dan bergetar"
                lockscreenVisibility = NotificationManager.IMPORTANCE_HIGH
            }

            val reminderChannel = NotificationChannel(
                "alarm_reminder_channel",
                "Pengingat Alarm Mendatang",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Pengingat jadwal penting sebelum alarm berdering"
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager?.createNotificationChannels(listOf(alarmChannel, reminderChannel))
        }
    }
}
