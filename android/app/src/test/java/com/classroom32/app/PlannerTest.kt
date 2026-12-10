package com.classroom32.app

import com.classroom32.app.domain.planner.DayCapacity
import com.classroom32.app.domain.planner.Graph
import com.classroom32.app.domain.planner.PlanTopic
import com.classroom32.app.domain.planner.Planner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlannerTest {
    private val today = LocalDate.of(2026, 12, 14)

    private fun topic(
        id: String, minutes: Int, importance: Double = 0.5, gap: Double = 0.5, revision: Double = 0.0,
        prereq: List<String> = emptyList()
    ) = PlanTopic(id, id, minutes, importance, gap, revision, prereq)

    private fun days(n: Int, minutes: Int) = (0 until n).map { DayCapacity(today.plusDays(it.toLong()), minutes) }

    @Test
    fun prerequisitesAreScheduledFirstEvenWhenLowerPriority() {
        val a = topic("A", 60, importance = 0.1, gap = 0.1)
        val b = topic("B", 60, importance = 1.0, gap = 1.0, prereq = listOf("A"))
        val result = Planner.plan(listOf(b, a), days(3, 240), null, today)
        val firstA = result.blocks.indexOfFirst { it.topicId == "A" }
        val firstB = result.blocks.indexOfFirst { it.topicId == "B" }
        assertTrue(firstA >= 0 && firstB >= 0)
        assertTrue(firstA < firstB)
    }

    @Test
    fun blocksNeverOverlapAndStayWithinUsableCapacity() {
        val topics = (1..6).map { topic("T$it", 90) }
        val result = Planner.plan(topics, days(4, 120), null, today)
        val byDay = result.blocks.groupBy { it.date }
        for ((_, list) in byDay) {
            val sorted = list.sortedBy { it.startMinute }
            for (i in 1 until sorted.size) {
                assertTrue(sorted[i].startMinute >= sorted[i - 1].startMinute + sorted[i - 1].minutes)
            }
            assertTrue(list.sumOf { it.minutes } <= 108) // 120 minutes minus the 10% buffer
        }
    }

    @Test
    fun emptyScheduleWhenThereIsNoTime() {
        val result = Planner.plan(listOf(topic("A", 60)), days(3, 0), null, today)
        assertTrue(result.blocks.isEmpty())
        assertNotNull(result.note)
        assertEquals(listOf("A"), result.unscheduledTopicIds)
    }

    @Test
    fun emptyScheduleWhenExamDateHasPassed() {
        val result = Planner.plan(listOf(topic("A", 60)), days(3, 120), today.minusDays(1), today)
        assertTrue(result.blocks.isEmpty())
        assertTrue(result.note!!.contains("passed"))
    }

    @Test
    fun noBlocksAreScheduledAfterTheExamDate() {
        val result = Planner.plan(listOf(topic("A", 600)), days(10, 120), today.plusDays(1), today)
        assertTrue(result.blocks.all { !it.date.isAfter(today.plusDays(1)) })
        assertFalse(result.unscheduledTopicIds.isEmpty())
    }

    @Test
    fun overflowIsReportedInsteadOfPilingUp() {
        val result = Planner.plan(listOf(topic("A", 500)), days(1, 60), null, today)
        assertEquals(listOf("A"), result.unscheduledTopicIds)
        assertTrue(result.blocks.sumOf { it.minutes } <= 54)
    }

    @Test
    fun planIsDeterministic() {
        val topics = listOf(topic("A", 60), topic("B", 60), topic("C", 60))
        assertEquals(Planner.plan(topics, days(3, 180), null, today), Planner.plan(topics, days(3, 180), null, today))
    }

    @Test
    fun examUrgencyRisesAsTheExamApproaches() {
        val far = Planner.examUrgency(today.plusDays(170), today)
        val near = Planner.examUrgency(today.plusDays(10), today)
        assertTrue(near > far)
        assertEquals(0.5, Planner.examUrgency(null, today), 0.0001)
    }

    @Test
    fun cycleDetection() {
        assertTrue(Graph.hasCycle(listOf("A", "B"), mapOf("A" to listOf("B"), "B" to listOf("A"))))
        assertFalse(Graph.hasCycle(listOf("A", "B"), mapOf("B" to listOf("A"))))
    }
}
