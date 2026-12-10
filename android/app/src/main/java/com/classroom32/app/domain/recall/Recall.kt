package com.classroom32.app.domain.recall

/**
 * Active recall and spaced review. The interval table and the mastery weights come from the blueprint.
 * They are engineering defaults, not proven values.
 */
object Recall {
    private val baseIntervalDays = intArrayOf(1, 1, 2, 4, 7, 14)
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /**
     * Quality 0-5 maps to the base interval. To avoid overconfidence, an interval never more than doubles
     * the previous one for quality 3 and above.
     */
    fun nextIntervalDays(quality: Int, previousIntervalDays: Int = 0): Int {
        val base = baseIntervalDays[quality.coerceIn(0, 5)]
        return if (quality >= 3 && previousIntervalDays > 0) minOf(base, previousIntervalDays * 2) else base
    }

    fun nextReviewAt(reviewedAt: Long, quality: Int, previousIntervalDays: Int = 0): Long =
        reviewedAt + nextIntervalDays(quality, previousIntervalDays) * DAY_MS

    fun accuracy(correct: Int, attempted: Int): Double? = if (attempted <= 0) null else correct.toDouble() / attempted

    /**
     * Score from recall events that happened at least ~20 hours after the previous one ("delayed" recall).
     * Returns the average of the latest five, as a 0..1 value, or null if there is no delayed recall yet.
     */
    fun delayedRecallScore(events: List<Pair<Long, Int>>): Double? {
        val sorted = events.sortedBy { it.first }
        val delayed = sorted.filterIndexed { i, e -> i > 0 && e.first - sorted[i - 1].first >= 20L * 60 * 60 * 1000 }
        if (delayed.isEmpty()) return null
        return delayed.takeLast(5).map { it.second / 5.0 }.average()
    }

    /** A topic counts as provisionally mastered only after a successful (quality 4+) delayed recall. */
    fun provisionallyMastered(events: List<Pair<Long, Int>>): Boolean {
        val sorted = events.sortedBy { it.first }
        val lastDelayed = sorted.filterIndexed { i, e -> i > 0 && e.first - sorted[i - 1].first >= 20L * 60 * 60 * 1000 }.lastOrNull()
        return lastDelayed != null && lastDelayed.second >= 4
    }

    /**
     * Mastery estimate = 0.50 recent accuracy + 0.30 delayed recall + 0.20 prior accuracy.
     * Missing parts are left out and the remaining weights are rescaled. With fewer than [minEvidence]
     * pieces of evidence the result is null, which the UI shows as "insufficient evidence".
     */
    fun mastery(
        recentAccuracy: Double?,
        delayedRecall: Double?,
        priorAccuracy: Double?,
        evidenceCount: Int,
        minEvidence: Int = 3
    ): Double? {
        if (evidenceCount < minEvidence) return null
        var weighted = 0.0
        var weights = 0.0
        if (recentAccuracy != null) { weighted += 0.5 * recentAccuracy; weights += 0.5 }
        if (delayedRecall != null) { weighted += 0.3 * delayedRecall; weights += 0.3 }
        if (priorAccuracy != null) { weighted += 0.2 * priorAccuracy; weights += 0.2 }
        return if (weights == 0.0) null else (weighted / weights).coerceIn(0.0, 1.0)
    }
}
