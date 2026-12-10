package com.classroom32.app.domain.assessment

data class ScoringPolicy(val marksCorrect: Double = 1.0, val negativeMark: Double = 0.0) {
    fun serialize(): String = "correct=$marksCorrect;negative=$negativeMark"

    companion object {
        fun parse(s: String): ScoringPolicy {
            val map = s.split(';').mapNotNull {
                val i = it.indexOf('=')
                if (i < 0) null else it.substring(0, i) to it.substring(i + 1)
            }.toMap()
            return ScoringPolicy(
                map["correct"]?.toDoubleOrNull() ?: 1.0,
                map["negative"]?.toDoubleOrNull() ?: 0.0
            )
        }
    }
}

data class ScoredQuestion(
    val marks: Double,
    val verified: Boolean,
    val correctAnswer: String,
    val answer: String?
)

data class ScoreResult(
    /** Null when the attempt has no verified question. Sample and AI questions never count here. */
    val official: Double?,
    val officialMax: Double,
    val practice: Double,
    val practiceMax: Double,
    val attempted: Int,
    val correct: Int,
    val perQuestion: List<Double>
)

object Scoring {
    fun scoreOne(answer: String?, correct: String, marks: Double, policy: ScoringPolicy): Double {
        if (answer.isNullOrBlank()) return 0.0
        return if (answer.trim().equals(correct.trim(), ignoreCase = true)) marks else -policy.negativeMark
    }

    fun score(questions: List<ScoredQuestion>, policy: ScoringPolicy): ScoreResult {
        val per = questions.map { scoreOne(it.answer, it.correctAnswer, it.marks, policy) }
        var official = 0.0
        var officialMax = 0.0
        var practice = 0.0
        var practiceMax = 0.0
        var attempted = 0
        var correct = 0
        questions.forEachIndexed { i, q ->
            practice += per[i]
            practiceMax += q.marks
            if (q.verified) {
                official += per[i]
                officialMax += q.marks
            }
            if (!q.answer.isNullOrBlank()) {
                attempted++
                if (q.answer.trim().equals(q.correctAnswer.trim(), ignoreCase = true)) correct++
            }
        }
        val hasVerified = questions.any { it.verified }
        return ScoreResult(if (hasVerified) official else null, officialMax, practice, practiceMax, attempted, correct, per)
    }

    /** Returns null when nothing was attempted, so the UI can show N/A instead of dividing by zero. */
    fun accuracy(correct: Int, attempted: Int): Double? = if (attempted <= 0) null else correct.toDouble() / attempted

    fun ratio(part: Double, whole: Double): Double? = if (whole <= 0.0) null else part / whole

    fun percentText(v: Double?): String = if (v == null) "N/A" else String.format(java.util.Locale.US, "%.0f%%", v * 100)
}
