package com.example.ui

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AlarmApplication
import com.example.data.model.Alarm
import com.example.data.repository.AlarmRepository
import com.example.service.AlarmSoundPlayer
import com.example.util.AlarmScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AlarmViewModel(
    application: Application,
    private val repository: AlarmRepository
) : AndroidViewModel(application) {

    val allAlarms: StateFlow<List<Alarm>> = repository.allAlarms
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _editingAlarm = MutableStateFlow<Alarm?>(null)
    val editingAlarm: StateFlow<Alarm?> = _editingAlarm.asStateFlow()

    private val _isEditSheetOpen = MutableStateFlow(false)
    val isEditSheetOpen: StateFlow<Boolean> = _isEditSheetOpen.asStateFlow()

    private val _previewingSound = MutableStateFlow<String?>(null)
    val previewingSound: StateFlow<String?> = _previewingSound.asStateFlow()

    private var soundPlayer: AlarmSoundPlayer? = null

    // Compute next upcoming alarm info
    val nextUpcomingAlarmInfo: StateFlow<Pair<Alarm, String>?> = allAlarms.map { list ->
        val activeAlarms = list.filter { it.isEnabled }
        if (activeAlarms.isEmpty()) return@map null

        var earliestTime = Long.MAX_VALUE
        var earliestAlarm: Alarm? = null

        for (alarm in activeAlarms) {
            val triggerTime = AlarmScheduler.calculateNextTriggerTime(alarm.hour, alarm.minute, alarm.repeatDays)
            if (triggerTime < earliestTime) {
                earliestTime = triggerTime
                earliestAlarm = alarm
            }
        }

        if (earliestAlarm != null) {
            val formatted = AlarmScheduler.getTimeUntilAlarmFormatted(
                earliestAlarm.hour,
                earliestAlarm.minute,
                earliestAlarm.repeatDays
            )
            Pair(earliestAlarm, formatted)
        } else {
            null
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun openCreateAlarm(initialHour: Int? = null, initialMinute: Int? = null) {
        val now = java.util.Calendar.getInstance()
        val h = initialHour ?: ((now.get(java.util.Calendar.HOUR_OF_DAY) + 1) % 24)
        val m = initialMinute ?: 0

        _editingAlarm.value = Alarm(
            id = 0,
            hour = h,
            minute = m,
            label = "",
            isEnabled = true,
            repeatDays = emptyList(),
            soundType = Alarm.SOUND_DEFAULT,
            isVibrate = true,
            snoozeMinutes = 10
        )
        _isEditSheetOpen.value = true
    }

    fun openEditAlarm(alarm: Alarm) {
        _editingAlarm.value = alarm
        _isEditSheetOpen.value = true
    }

    fun closeEditSheet() {
        stopSoundPreview()
        _isEditSheetOpen.value = false
        _editingAlarm.value = null
    }

    fun saveAlarm(alarm: Alarm, context: Context) {
        viewModelScope.launch {
            val isNew = alarm.id == 0L
            val alarmId = if (isNew) {
                repository.insertAlarm(alarm)
            } else {
                repository.updateAlarm(alarm)
                alarm.id
            }

            val savedAlarm = alarm.copy(id = alarmId)

            if (savedAlarm.isEnabled) {
                AlarmScheduler.scheduleAlarm(context, savedAlarm)
                val remainingText = AlarmScheduler.getTimeUntilAlarmFormatted(
                    savedAlarm.hour,
                    savedAlarm.minute,
                    savedAlarm.repeatDays
                )
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        "Alarm ${savedAlarm.formattedTime} aktif • $remainingText",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } else {
                AlarmScheduler.cancelAlarm(context, savedAlarm.id)
            }

            closeEditSheet()
        }
    }

    fun toggleAlarm(alarm: Alarm, isEnabled: Boolean, context: Context) {
        viewModelScope.launch {
            val updated = alarm.copy(isEnabled = isEnabled)
            repository.updateAlarm(updated)

            if (isEnabled) {
                AlarmScheduler.scheduleAlarm(context, updated)
                val remainingText = AlarmScheduler.getTimeUntilAlarmFormatted(
                    updated.hour,
                    updated.minute,
                    updated.repeatDays
                )
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        "Alarm ${updated.formattedTime} aktif • $remainingText",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                AlarmScheduler.cancelAlarm(context, updated.id)
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        "Alarm ${updated.formattedTime} dinonaktifkan",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    fun deleteAlarm(alarm: Alarm, context: Context) {
        viewModelScope.launch {
            AlarmScheduler.cancelAlarm(context, alarm.id)
            repository.deleteAlarm(alarm)
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Alarm ${alarm.formattedTime} dihapus", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun toggleSoundPreview(soundType: String, context: Context) {
        if (_previewingSound.value == soundType) {
            stopSoundPreview()
        } else {
            stopSoundPreview()
            soundPlayer = AlarmSoundPlayer(context).apply {
                play(soundType, isVibrate = false, loop = false)
            }
            _previewingSound.value = soundType
        }
    }

    fun stopSoundPreview() {
        soundPlayer?.stop()
        soundPlayer = null
        _previewingSound.value = null
    }

    override fun onCleared() {
        stopSoundPreview()
        super.onCleared()
    }
}

class AlarmViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val app = application as AlarmApplication
        return AlarmViewModel(app, app.repository) as T
    }
}
