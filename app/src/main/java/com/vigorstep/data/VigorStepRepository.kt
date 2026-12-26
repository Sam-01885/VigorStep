package com.vigorstep.data

import android.content.Context
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class DailyRecord(
    val date: String,
    val steps: Int = 0,
    val activeMinutes: Int = 0
)

class VigorStepRepository(context: Context) {
    private val prefs = context.getSharedPreferences("vigorstep", Context.MODE_PRIVATE)
    private val formatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun today(): String = LocalDate.now().format(formatter)

    fun getRecord(date: String = today()): DailyRecord {
        val value = prefs.getString("record_$date", null)
        if (value != null) {
            val parts = value.split("|")
            return DailyRecord(date, parts.getOrNull(1)?.toIntOrNull() ?: 0, parts.getOrNull(2)?.toIntOrNull() ?: 0)
        }
        return DailyRecord(date)
    }

    fun setSteps(steps: Int) {
        save(getRecord().copy(steps = steps.coerceAtLeast(0)))
    }

    fun addSteps(count: Int) {
        val record = getRecord()
        save(record.copy(steps = record.steps + count))
    }

    fun setActiveMinutes(minutes: Int) {
        save(getRecord().copy(activeMinutes = minutes.coerceAtLeast(0)))
    }

    fun getHistory(limit: Int = 30): List<DailyRecord> =
        prefs.all.keys
            .filter { it.startsWith("record_") }
            .mapNotNull { key ->
                val date = key.removePrefix("record_")
                getRecord(date)
            }
            .sortedByDescending { it.date }
            .take(limit)

    fun inactivityMinutes(): Int =
        prefs.getInt("inactivity_minutes", 45).coerceIn(1, 180)

    fun setInactivityMinutes(minutes: Int) {
        prefs.edit().putInt("inactivity_minutes", minutes.coerceIn(1, 180)).apply()
    }

    fun remindersEnabled(): Boolean = prefs.getBoolean("reminders_enabled", true)

    fun setRemindersEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("reminders_enabled", enabled).apply()
    }

    fun stepGoal(): Int = prefs.getInt("step_goal", 8000).coerceIn(1000, 50000)

    fun setStepGoal(goal: Int) {
        prefs.edit().putInt("step_goal", goal.coerceIn(1000, 50000)).apply()
    }

    private fun save(record: DailyRecord) {
        prefs.edit()
            .putString("record_${record.date}", "${record.date}|${record.steps}|${record.activeMinutes}")
            .apply()
    }
}
