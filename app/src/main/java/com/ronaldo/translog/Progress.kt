package com.ronaldo.translog

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** XP, level, dan streak. Disimpan di SharedPreferences. */
class Progress(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("translog_progress", Context.MODE_PRIVATE)

    val xp: Int get() = prefs.getInt(KEY_XP, 0)

    fun addXp(amount: Int) {
        prefs.edit().putInt(KEY_XP, xp + amount).apply()
    }

    /** Level 1 mulai dari 0 XP; ambang naik level: 100, 250, 450, 700, … */
    val level: Int get() = levelFor(xp)

    /** Progres di level sekarang (0..1) dan XP yang dibutuhkan untuk naik. */
    fun levelProgress(): Pair<Float, Int> {
        val lv = level
        val start = threshold(lv - 1)
        val end = threshold(lv)
        val fraction = (xp - start).toFloat() / (end - start).toFloat()
        return fraction.coerceIn(0f, 1f) to (end - xp)
    }

    /** Streak yang masih berlaku: putus jika hari terakhir selesai sebelum kemarin. */
    val streak: Int
        get() {
            val last = prefs.getString(KEY_LAST_DAY, null) ?: return 0
            return if (last == dayKey(0) || last == dayKey(-1)) prefs.getInt(KEY_STREAK, 0) else 0
        }

    val bestStreak: Int get() = prefs.getInt(KEY_BEST, 0)

    val completedToday: Boolean get() = prefs.getString(KEY_LAST_DAY, null) == dayKey(0)

    /**
     * Tandai semua review hari ini selesai. Menambah streak dan bonus XP sekali per hari.
     * @return true jika ini penyelesaian pertama hari ini.
     */
    fun markDayComplete(): Boolean {
        val today = dayKey(0)
        val last = prefs.getString(KEY_LAST_DAY, null)
        if (last == today) return false
        val newStreak = if (last == dayKey(-1)) prefs.getInt(KEY_STREAK, 0) + 1 else 1
        prefs.edit()
            .putString(KEY_LAST_DAY, today)
            .putInt(KEY_STREAK, newStreak)
            .putInt(KEY_BEST, maxOf(bestStreak, newStreak))
            .putInt(KEY_XP, xp + XP_DAY_COMPLETE)
            .apply()
        return true
    }

    private fun dayKey(offsetDays: Int): String {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_YEAR, offsetDays)
        return SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(c.timeInMillis))
    }

    companion object {
        const val XP_NEW_WORD = 5
        const val XP_RECALL = 2
        const val XP_FORGOT = 1
        const val XP_DAY_COMPLETE = 20

        private const val KEY_XP = "xp"
        private const val KEY_STREAK = "streak"
        private const val KEY_BEST = "best_streak"
        private const val KEY_LAST_DAY = "last_complete_day"

        fun threshold(n: Int): Int = if (n <= 0) 0 else 25 * n * n + 75 * n

        fun levelFor(xp: Int): Int {
            var n = 0
            while (threshold(n + 1) <= xp) n++
            return n + 1
        }

        fun xpForRating(rating: Int): Int = if (rating >= 3) XP_RECALL else XP_FORGOT
    }
}
