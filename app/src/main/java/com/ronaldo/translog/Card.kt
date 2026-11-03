package com.ronaldo.translog

/** Satu kartu kosakata. Kolom FSRS disimpan bersama kartu. */
data class Card(
    val id: Long,
    val term: String,
    val lang: String,
    val pinyin: String?,
    val meaning: String,
    val explanation: String?,
    val wordType: String?,
    val context: String?,
    val sourceTitle: String?,
    val createdAt: Long,
    val due: Long,
    val stability: Double,
    val difficulty: Double,
    val reps: Int,
    val lapses: Int,
    val state: Int,
    val lastReview: Long,
) {
    val isMastered: Boolean
        get() = state == STATE_REVIEW && (due - lastReview) >= 21L * DAY_MS

    companion object {
        const val STATE_NEW = 0
        const val STATE_LEARNING = 1
        const val STATE_REVIEW = 2
        const val STATE_RELEARNING = 3

        const val MINUTE_MS = 60_000L
        const val DAY_MS = 86_400_000L
    }
}

fun stateLabel(card: Card): String = when {
    card.state == Card.STATE_NEW -> "Baru"
    card.isMastered -> "Dikuasai"
    card.state == Card.STATE_REVIEW -> "Review"
    else -> "Belajar"
}

/** Format jarak waktu singkat: 1m, 10m, 3j, 4h, 2bl. */
fun formatSpan(ms: Long): String {
    val minutes = ms / Card.MINUTE_MS
    return when {
        minutes < 1 -> "<1m"
        minutes < 60 -> "${minutes}m"
        minutes < 60 * 24 -> "${minutes / 60}j"
        minutes < 60 * 24 * 30 -> "${minutes / (60 * 24)}h"
        minutes < 60 * 24 * 365 -> "${minutes / (60 * 24 * 30)}bl"
        else -> "${minutes / (60 * 24 * 365)}th"
    }
}

fun startOfToday(): Long {
    val c = java.util.Calendar.getInstance()
    c.set(java.util.Calendar.HOUR_OF_DAY, 0)
    c.set(java.util.Calendar.MINUTE, 0)
    c.set(java.util.Calendar.SECOND, 0)
    c.set(java.util.Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

fun containsHan(text: String): Boolean = text.any {
    Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN
}
