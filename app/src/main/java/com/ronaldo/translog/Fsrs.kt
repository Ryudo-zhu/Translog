package com.ronaldo.translog

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Penjadwal FSRS-5 (Free Spaced Repetition Scheduler) dengan parameter default.
 * Nilai: 1 = Lupa, 2 = Sulit, 3 = Bisa, 4 = Mudah.
 */
object Fsrs {

    private val w = doubleArrayOf(
        0.40255, 1.18385, 3.173, 15.69105, 7.1949, 0.5345, 1.4604, 0.0046, 1.54575, 0.1192,
        1.01925, 1.9395, 0.11, 0.29605, 2.2698, 0.2315, 2.9898, 0.51655, 0.6621,
    )
    private const val DECAY = -0.5
    private const val FACTOR = 19.0 / 81.0
    private const val MAX_DAYS = 36500.0

    data class Outcome(
        val stability: Double,
        val difficulty: Double,
        val state: Int,
        val due: Long,
    )

    fun retrievability(elapsedDays: Double, stability: Double): Double =
        (1.0 + FACTOR * elapsedDays / stability).pow(DECAY)

    private fun intervalDays(stability: Double, retention: Double): Double {
        val raw = stability / FACTOR * (retention.pow(1.0 / DECAY) - 1.0)
        return raw.coerceIn(1.0, MAX_DAYS)
    }

    private fun initStability(g: Int): Double = max(w[g - 1], 0.1)

    private fun initDifficulty(g: Int): Double =
        (w[4] - exp(w[5] * (g - 1)) + 1.0).coerceIn(1.0, 10.0)

    private fun nextDifficulty(d: Double, g: Int): Double {
        val delta = -w[6] * (g - 3)
        val damped = d + delta * (10.0 - d) / 9.0
        return (w[7] * initDifficulty(4) + (1.0 - w[7]) * damped).coerceIn(1.0, 10.0)
    }

    private fun recallStability(d: Double, s: Double, r: Double, g: Int): Double {
        val hard = if (g == 2) w[15] else 1.0
        val easy = if (g == 4) w[16] else 1.0
        return s * (exp(w[8]) * (11.0 - d) * s.pow(-w[9]) * (exp(w[10] * (1.0 - r)) - 1.0) * hard * easy + 1.0)
    }

    private fun forgetStability(d: Double, s: Double, r: Double): Double {
        val f = w[11] * d.pow(-w[12]) * ((s + 1.0).pow(w[13]) - 1.0) * exp(w[14] * (1.0 - r))
        return min(f, s)
    }

    private fun shortTermStability(s: Double, g: Int): Double =
        s * exp(w[17] * (g - 3 + w[18]))

    private fun dueInDays(now: Long, days: Double): Long =
        now + days.roundToLong().coerceAtLeast(1L) * Card.DAY_MS

    /** Hitung jadwal berikutnya untuk satu nilai. */
    fun schedule(card: Card, g: Int, now: Long, retention: Double): Outcome {
        require(g in 1..4)
        return when (card.state) {
            Card.STATE_NEW -> {
                val s = initStability(g)
                val d = initDifficulty(g)
                when (g) {
                    1 -> Outcome(s, d, Card.STATE_LEARNING, now + 1 * Card.MINUTE_MS)
                    2 -> Outcome(s, d, Card.STATE_LEARNING, now + 6 * Card.MINUTE_MS)
                    else -> Outcome(s, d, Card.STATE_REVIEW, dueInDays(now, intervalDays(s, retention)))
                }
            }

            Card.STATE_LEARNING, Card.STATE_RELEARNING -> {
                val s = shortTermStability(card.stability, g).coerceAtLeast(0.1)
                val d = nextDifficulty(card.difficulty, g)
                when (g) {
                    1 -> Outcome(s, d, card.state, now + 1 * Card.MINUTE_MS)
                    2 -> Outcome(s, d, card.state, now + 10 * Card.MINUTE_MS)
                    else -> Outcome(s, d, Card.STATE_REVIEW, dueInDays(now, intervalDays(s, retention)))
                }
            }

            else -> {
                val elapsed = max(0.0, (now - card.lastReview).toDouble() / Card.DAY_MS)
                val r = retrievability(elapsed, card.stability)
                val d = nextDifficulty(card.difficulty, g)
                if (g == 1) {
                    val s = forgetStability(card.difficulty, card.stability, r).coerceAtLeast(0.1)
                    Outcome(s, d, Card.STATE_RELEARNING, now + 10 * Card.MINUTE_MS)
                } else {
                    val s = if (elapsed < 1.0) {
                        shortTermStability(card.stability, g)
                    } else {
                        recallStability(card.difficulty, card.stability, r, g)
                    }.coerceAtLeast(0.1)
                    Outcome(s, d, Card.STATE_REVIEW, dueInDays(now, intervalDays(s, retention)))
                }
            }
        }
    }

    /** Jadwal untuk keempat tombol, dengan urutan Sulit ≤ Bisa < Mudah untuk kartu yang lulus. */
    fun preview(card: Card, now: Long, retention: Double): Map<Int, Outcome> {
        val out = (1..4).associateWith { schedule(card, it, now, retention) }.toMutableMap()
        val hard = out.getValue(2)
        val good = out.getValue(3)
        val easy = out.getValue(4)
        val fixedGood = if (hard.state == Card.STATE_REVIEW && good.due < hard.due) good.copy(due = hard.due) else good
        val fixedEasy = if (easy.due <= fixedGood.due) easy.copy(due = fixedGood.due + Card.DAY_MS) else easy
        out[3] = fixedGood
        out[4] = fixedEasy
        return out
    }
}
