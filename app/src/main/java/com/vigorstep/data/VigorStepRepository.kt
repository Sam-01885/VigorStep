package com.vigorstep.data

import android.content.Context
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class DailyRecord(
    val date: String,
    val steps: Int = 0,
    val activeMinutes: Int = 0
)

data class UserProfile(
    val fullName: String,
    val email: String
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
        prefs.getInt("inactivity_minutes", 2).coerceIn(2, 180)

    fun setInactivityMinutes(minutes: Int) {
        prefs.edit().putInt("inactivity_minutes", minutes.coerceIn(2, 180)).apply()
    }

    fun remindersEnabled(): Boolean = prefs.getBoolean("reminders_enabled", true)

    fun setRemindersEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("reminders_enabled", enabled).apply()
    }

    fun stepGoal(): Int = prefs.getInt("step_goal", 5000).coerceIn(1000, 50000)

    fun setStepGoal(goal: Int) {
        prefs.edit().putInt("step_goal", goal.coerceIn(1000, 50000)).apply()
    }

    fun userProfile(): UserProfile? {
        val name = prefs.getString("profile_name", null)?.trim().orEmpty()
        val email = prefs.getString("profile_email", null)?.trim().orEmpty()
        return if (name.isNotEmpty() && email.isNotEmpty()) UserProfile(name, email) else null
    }

    fun saveUserProfile(profile: UserProfile) {
        prefs.edit()
            .putString("profile_name", profile.fullName.trim())
            .putString("profile_email", profile.email.trim())
            .apply()
    }

    fun stepCounterBaseline(date: String = today()): Float? {
        val key = "step_counter_baseline_$date"
        return if (prefs.contains(key)) prefs.getFloat(key, 0f) else null
    }

    fun saveStepCounterBaseline(value: Float, date: String = today()) {
        prefs.edit().putFloat("step_counter_baseline_$date", value).apply()
    }

    fun activeStepSensor(): String = prefs.getString("active_step_sensor", "Checking sensors") ?: "Checking sensors"

    fun setActiveStepSensor(name: String) {
        prefs.edit().putString("active_step_sensor", name).apply()
    }

    private fun save(record: DailyRecord) {
        prefs.edit()
            .putString("record_${record.date}", "${record.date}|${record.steps}|${record.activeMinutes}")
            .apply()
    }
}
