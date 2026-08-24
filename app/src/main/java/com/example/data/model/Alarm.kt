package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alarms")
data class Alarm(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val isEnabled: Boolean = true,
    val repeatDays: List<Int> = emptyList(), // 1=Sen, 2=Sel, 3=Rab, 4=Kam, 5=Jum, 6=Sab, 7=Min. Empty = Sekali (Once)
    val soundType: String = SOUND_DEFAULT,
    val isVibrate: Boolean = true,
    val snoozeMinutes: Int = 10,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val SOUND_DEFAULT = "DEFAULT_ALARM"
        const val SOUND_DIGITAL_BEEP = "DIGITAL_BEEP"
        const val SOUND_GENTLE_CHIME = "GENTLE_CHIME"
        const val SOUND_RADIANT_BELL = "RADIANT_BELL"
        const val SOUND_ENERGETIC_PULSE = "ENERGETIC_PULSE"
        const val SOUND_NATURE_BREEZE = "NATURE_BREEZE"

        val AVAILABLE_SOUNDS = listOf(
            SOUND_DEFAULT to "Nada Dering Sistem",
            SOUND_DIGITAL_BEEP to "Bip Digital Modern",
            SOUND_GENTLE_CHIME to "Lonceng Lembut Harmonis",
            SOUND_RADIANT_BELL to "Lonceng Ceria Pagi",
            SOUND_ENERGETIC_PULSE to "Pulsa Bangun Cepat",
            SOUND_NATURE_BREEZE to "Harmoni Udara Pagi"
        )
    }

    val formattedTime: String
        get() = String.format("%02d:%02d", hour, minute)

    val isRecurring: Boolean
        get() = repeatDays.isNotEmpty()

    val repeatDaysSummary: String
        get() {
            if (repeatDays.isEmpty()) return "Sekali (Hari ini / Besok)"
            if (repeatDays.size == 7) return "Setiap Hari"
            if (repeatDays.containsAll(listOf(1, 2, 3, 4, 5)) && repeatDays.size == 5) return "Hari Kerja (Sen - Jum)"
            if (repeatDays.containsAll(listOf(6, 7)) && repeatDays.size == 2) return "Akhir Pekan (Sab - Min)"

            val dayNames = mapOf(
                1 to "Sen",
                2 to "Sel",
                3 to "Rab",
                4 to "Kam",
                5 to "Jum",
                6 to "Sab",
                7 to "Min"
            )
            return repeatDays.sorted().joinToString(", ") { dayNames[it] ?: "" }
        }
}
