package com.example.ui.alert

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.service.AlarmService
import com.example.ui.theme.MyApplicationTheme
import com.example.util.AlarmScheduler

class AlarmAlertActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        turnScreenOnAndKeyguard()
        enableEdgeToEdge()

        val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL) ?: ""
        val soundType = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_SOUND) ?: ""
        val isVibrate = intent.getBooleanExtra(AlarmScheduler.EXTRA_ALARM_VIBRATE, true)
        val snoozeMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_SNOOZE_MINUTES, 10)

        setContent {
            MyApplicationTheme(darkTheme = true) {
                AlarmAlertScreen(
                    label = label,
                    snoozeMinutes = snoozeMinutes,
                    onDismiss = {
                        val dismissIntent = Intent(this, AlarmService::class.java).apply {
                            action = AlarmService.ACTION_DISMISS
                            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                        }
                        startService(dismissIntent)
                        Toast.makeText(this, "Alarm dimatikan", Toast.LENGTH_SHORT).show()
                        finish()
                    },
                    onSnooze = {
                        val snoozeIntent = Intent(this, AlarmService::class.java).apply {
                            action = AlarmService.ACTION_SNOOZE
                            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                            putExtra(AlarmScheduler.EXTRA_ALARM_LABEL, label)
                            putExtra(AlarmScheduler.EXTRA_ALARM_SOUND, soundType)
                            putExtra(AlarmScheduler.EXTRA_ALARM_VIBRATE, isVibrate)
                            putExtra(AlarmScheduler.EXTRA_ALARM_SNOOZE_MINUTES, snoozeMinutes)
                        }
                        startService(snoozeIntent)
                        Toast.makeText(this, "Alarm ditunda $snoozeMinutes menit", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                )
            }
        }
    }

    private fun turnScreenOnAndKeyguard() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            keyguardManager.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }
}
