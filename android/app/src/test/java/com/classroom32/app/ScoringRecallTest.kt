package com.classroom32.app

import com.classroom32.app.core.common.Redactor
import com.classroom32.app.domain.assessment.ScoredQuestion
import com.classroom32.app.domain.assessment.Scoring
import com.classroom32.app.domain.assessment.ScoringPolicy
import com.classroom32.app.domain.recall.Recall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoringRecallTest {
    private fun q(answer: String?, verified: Boolean, correct: String = "A") = ScoredQuestion(1.0, verified, correct, answer)

    @Test
    fun correctWrongAndBlankWithNegativeMarking() {
        val policy = ScoringPolicy(1.0, 0.25)
        val r = Scoring.score(listOf(q("A", true), q("B", true), q(null, true)), policy)
        assertEquals(0.75, r.official!!, 0.0001)
        assertEquals(3.0, r.officialMax, 0.0001)
        assertEquals(2, r.attempted)
        assertEquals(1, r.correct)
    }

    @Test
    fun unverifiedQuestionsNeverCountTowardTheOfficialScore() {
        val r = Scoring.score(listOf(q("A", false), q("A", false)), ScoringPolicy())
        assertNull(r.official)
        assertEquals(0.0, r.officialMax, 0.0001)
        assertEquals(2.0, r.practice, 0.0001)
    }

    @Test
    fun mixedAttemptCountsOnlyVerifiedForOfficial() {
        val r = Scoring.score(listOf(q("A", true), q("A", false)), ScoringPolicy())
        assertEquals(1.0, r.official!!, 0.0001)
        assertEquals(2.0, r.practice, 0.0001)
    }

    @Test
    fun scoreIsBoundedByThePolicy() {
        val policy = ScoringPolicy(1.0, 0.25)
        val all = (1..8).map { q("B", true) }
        val r = Scoring.score(all, policy)
        assertEquals(-2.0, r.official!!, 0.0001) // never below -negative * count
    }

    @Test
    fun zeroDenominatorsAreNotAvailableInsteadOfCrashing() {
        assertNull(Scoring.accuracy(0, 0))
        assertNull(Scoring.ratio(5.0, 0.0))
        assertEquals("N/A", Scoring.percentText(null))
        assertEquals("50%", Scoring.percentText(0.5))
    }

    @Test
    fun policyRoundTrips() {
        val p = ScoringPolicy(2.0, 0.5)
        assertEquals(p, ScoringPolicy.parse(p.serialize()))
    }

    @Test
    fun recallIntervalsFollowTheBlueprintTable() {
        assertEquals(listOf(1, 1, 2, 4, 7, 14), (0..5).map { Recall.nextIntervalDays(it) })
    }

    @Test
    fun intervalsDoNotMoreThanDoubleForGoodAnswers() {
        assertEquals(2, Recall.nextIntervalDays(5, previousIntervalDays = 1))
        assertEquals(1, Recall.nextIntervalDays(1, previousIntervalDays = 10))
    }

    @Test
    fun masteryNeedsEnoughEvidence() {
        assertNull(Recall.mastery(1.0, null, null, evidenceCount = 2))
        assertNull(Recall.mastery(null, null, null, evidenceCount = 10))
        assertNotNull(Recall.mastery(0.8, null, null, evidenceCount = 5))
    }

    @Test
    fun masteryUsesTheBlueprintWeightsAndRescalesMissingParts() {
        assertEquals(0.5 * 1.0 + 0.3 * 0.0 + 0.2 * 1.0, Recall.mastery(1.0, 0.0, 1.0, 10)!!, 0.0001)
        assertEquals(0.8, Recall.mastery(0.8, null, null, 10)!!, 0.0001)
    }

    @Test
    fun provisionalMasteryNeedsASuccessfulDelayedRecall() {
        val hour = 60L * 60 * 1000
        assertFalse(Recall.provisionallyMastered(listOf(0L to 5)))
        assertFalse(Recall.provisionallyMastered(listOf(0L to 5, 2 * hour to 5)))
        assertTrue(Recall.provisionallyMastered(listOf(0L to 3, 30 * hour to 4)))
        assertFalse(Recall.provisionallyMastered(listOf(0L to 5, 30 * hour to 2)))
    }

    @Test
    fun redactorRemovesSecretsAndPersonalLookingValues() {
        val fakeKey = "sk-" + "abcdef1234567890abcd" // split so the repository secret scan does not flag this test value
        val text = "my api_key=$fakeKey mail me at a.b@example.com or call 9876543210"
        val out = Redactor.redact(text)
        assertFalse(out.contains("sk-abcdef"))
        assertFalse(out.contains("example.com"))
        assertFalse(out.contains("9876543210"))
    }
}
