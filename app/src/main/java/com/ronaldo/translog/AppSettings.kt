package com.ronaldo.translog

import android.content.Context

/** Pengaturan pengguna. */
class AppSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("translog_settings", Context.MODE_PRIVATE)

    var geminiKey: String
        get() = prefs.getString("gemini_key", "") ?: ""
        set(value) = prefs.edit().putString("gemini_key", value.trim()).apply()

    var geminiModel: String
        get() = (prefs.getString("gemini_model", null) ?: "").ifBlank { DEFAULT_MODEL }
        set(value) = prefs.edit().putString("gemini_model", value.trim()).apply()

    /** Target retensi FSRS, 0.80–0.95. */
    var retention: Float
        get() = prefs.getFloat("retention", 0.9f)
        set(value) = prefs.edit().putFloat("retention", value.coerceIn(0.8f, 0.95f)).apply()

    var newPerDay: Int
        get() = prefs.getInt("new_per_day", 15)
        set(value) = prefs.edit().putInt("new_per_day", value.coerceIn(1, 100)).apply()

    /** Jam pengingat review harian (0–23). */
    var reminderHour: Int
        get() = prefs.getInt("reminder_hour", 19)
        set(value) = prefs.edit().putInt("reminder_hour", value.coerceIn(0, 23)).apply()

    var reminderEnabled: Boolean
        get() = prefs.getBoolean("reminder_enabled", true)
        set(value) = prefs.edit().putBoolean("reminder_enabled", value).apply()

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
    }
}
