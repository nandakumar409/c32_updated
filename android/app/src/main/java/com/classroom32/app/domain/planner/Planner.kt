package com.classroom32.app.domain.planner

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/** Directed graph helpers. Edges map a node to the nodes it depends on. */
object Graph {
    fun hasCycle(nodes: Collection<String>, prerequisites: Map<String, List<String>>): Boolean {
        val nodeSet = nodes.toSet()
        val indegree = HashMap<String, Int>()
        val dependents = HashMap<String, MutableList<String>>()
        for (n in nodeSet) indegree[n] = 0
        for (n in nodeSet) {
            for (p in prerequisites[n].orEmpty()) {
                if (p !in nodeSet) continue
                indegree[n] = (indegree[n] ?: 0) + 1
                dependents.getOrPut(p) { mutableListOf() }.add(n)
            }
        }
        val queue = ArrayDeque(nodeSet.filter { (indegree[it] ?: 0) == 0 })
        var visited = 0
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            visited++
            for (d in dependents[n].orEmpty()) {
                val left = (indegree[d] ?: 0) - 1
                indegree[d] = left
                if (left == 0) queue.addLast(d)
            }
        }
        return visited != nodeSet.size
    }
}

data class PlanTopic(
    val id: String,
    val name: String,
    val remainingMinutes: Int,
    /** 0..1, taken from the subject importance. */
    val importance: Double,
    /** 0..1, where 1 means the topic is not known at all. */
    val knowledgeGap: Double,
    /** 0..1, where 1 means a revision is due now. */
    val revisionUrgency: Double,
    val prerequisites: List<String>
)

data class DayCapacity(val date: LocalDate, val minutes: Int)

data class PlannedBlock(val topicId: String, val date: LocalDate, val startMinute: Int, val minutes: Int)

data class PlanResult(
    val blocks: List<PlannedBlock>,
    val unscheduledTopicIds: List<String>,
    val note: String?
)

/** Tunable product defaults from the blueprint. They are not research-proven values. */
data class PlannerConfig(
    val weightExamUrgency: Double = 0.30,
    val weightKnowledgeGap: Double = 0.25,
    val weightSyllabusImportance: Double = 0.20,
    val weightRevisionUrgency: Double = 0.15,
    val weightPrerequisiteImportance: Double = 0.10,
    val bufferFraction: Double = 0.10,
    val breakMinutes: Int = 5,
    val maxBlockMinutes: Int = 60,
    val minBlockMinutes: Int = 10,
    val dayStartMinute: Int = 18 * 60
)

object Planner {

    /** 1.0 when the exam is today, falling to 0.0 when it is 180 or more days away. Unknown date gives 0.5. */
    fun examUrgency(examDate: LocalDate?, today: LocalDate): Double {
        if (examDate == null) return 0.5
        val days = ChronoUnit.DAYS.between(today, examDate).toDouble()
        return (1.0 - days / 180.0).coerceIn(0.0, 1.0)
    }

    fun priorities(
        topics: List<PlanTopic>,
        examDate: LocalDate?,
        today: LocalDate,
        cfg: PlannerConfig = PlannerConfig()
    ): Map<String, Double> {
        val ids = topics.map { it.id }.toSet()
        val dependentCount = HashMap<String, Int>()
        for (t in topics) for (p in t.prerequisites) if (p in ids) dependentCount[p] = (dependentCount[p] ?: 0) + 1
        val maxDependents = (dependentCount.values.maxOrNull() ?: 0).toDouble()
        val urgency = examUrgency(examDate, today)
        return topics.associate { t ->
            val prereqImportance = if (maxDependents == 0.0) 0.0 else (dependentCount[t.id] ?: 0) / maxDependents
            t.id to (cfg.weightExamUrgency * urgency +
                cfg.weightKnowledgeGap * t.knowledgeGap.coerceIn(0.0, 1.0) +
                cfg.weightSyllabusImportance * t.importance.coerceIn(0.0, 1.0) +
                cfg.weightRevisionUrgency * t.revisionUrgency.coerceIn(0.0, 1.0) +
                cfg.weightPrerequisiteImportance * prereqImportance)
        }
    }

    /** Highest priority first, but a topic never appears before its prerequisites. Ties break by name. */
    fun order(topics: List<PlanTopic>, priority: Map<String, Double>): List<PlanTopic> {
        val ids = topics.map { it.id }.toSet()
        val done = HashSet<String>()
        val remaining = topics.toMutableList()
        val result = ArrayList<PlanTopic>()
        val comparator = compareBy<PlanTopic> { priority[it.id] ?: 0.0 }.thenByDescending { it.name }
        while (remaining.isNotEmpty()) {
            val ready = remaining.filter { t -> t.prerequisites.all { it !in ids || it in done } }
            val pool = if (ready.isEmpty()) remaining else ready // a cycle should never reach here
            val pick = pool.maxWithOrNull(comparator) ?: break
            result.add(pick)
            done.add(pick.id)
            remaining.remove(pick)
        }
        return result
    }

    fun plan(
        topics: List<PlanTopic>,
        days: List<DayCapacity>,
        examDate: LocalDate?,
        today: LocalDate,
        cfg: PlannerConfig = PlannerConfig()
    ): PlanResult {
        val candidates = topics.filter { it.remainingMinutes > 0 }
        val allIds = candidates.map { it.id }
        if (candidates.isEmpty()) return PlanResult(emptyList(), emptyList(), "Nothing left to plan for this exam.")
        if (examDate != null && examDate.isBefore(today)) {
            return PlanResult(emptyList(), allIds, "The exam date has passed. Update the exam date to plan.")
        }
        val usable = days
            .filter { !it.date.isBefore(today) && (examDate == null || !it.date.isAfter(examDate)) }
            .map { it.date to floor(it.minutes * (1.0 - cfg.bufferFraction)).toInt() }
            .filter { it.second > 0 }
            .sortedBy { it.first }
        if (usable.isEmpty()) {
            return PlanResult(emptyList(), allIds, "No study time is available. Add study days or hours to get a plan.")
        }

        val ordered = order(candidates, priorities(candidates, examDate, today, cfg))
        val blocks = ArrayList<PlannedBlock>()
        val unscheduled = LinkedHashSet<String>()
        var di = 0
        var used = 0
        outer@ for (t in ordered) {
            var left = t.remainingMinutes
            while (left > 0) {
                while (di < usable.size && usable[di].second - used < minOf(left, cfg.minBlockMinutes)) {
                    di++
                    used = 0
                }
                if (di >= usable.size) {
                    unscheduled.add(t.id)
                    continue@outer
                }
                val cap = usable[di].second
                val len = minOf(left, cfg.maxBlockMinutes, cap - used)
                blocks.add(PlannedBlock(t.id, usable[di].first, cfg.dayStartMinute + used, len))
                left -= len
                used += len
                if (used + cfg.breakMinutes <= cap) used += cfg.breakMinutes
            }
        }
        val note = if (unscheduled.isNotEmpty()) "Not everything fits this week. The rest moves to the next plan." else null
        return PlanResult(blocks, unscheduled.toList(), note)
    }
}
