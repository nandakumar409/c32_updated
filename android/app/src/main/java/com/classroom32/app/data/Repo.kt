package com.classroom32.app.data

import android.content.Context
import androidx.room.withTransaction
import com.classroom32.app.core.common.Ids
import com.classroom32.app.core.common.SafeLog
import com.classroom32.app.core.common.Settings
import com.classroom32.app.core.database.*
import com.classroom32.app.domain.assessment.ScoredQuestion
import com.classroom32.app.domain.assessment.Scoring
import com.classroom32.app.domain.assessment.ScoringPolicy
import com.classroom32.app.domain.planner.DayCapacity
import com.classroom32.app.domain.planner.PlanTopic
import com.classroom32.app.domain.planner.Planner
import com.classroom32.app.domain.recall.Recall
import com.classroom32.app.domain.school.Attendance
import com.classroom32.app.domain.school.BusyTime
import com.classroom32.app.domain.simulation.SimStudent
import com.classroom32.app.domain.simulation.Simulator
import com.classroom32.app.feature.content.ContentParser
import com.classroom32.app.feature.content.QuestionRow
import com.classroom32.app.feature.content.SyllabusRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class TaskView(val task: Task, val topicName: String, val subjectName: String)
data class PlanSummary(val blocks: Int, val plannedMinutes: Int, val unscheduled: Int, val note: String?)
data class HomeData(
    val examName: String?,
    val daysLeft: Long?,
    val next: TaskView?,
    val dueRecall: Int,
    val missed: Int,
    val hasPlanThisWeek: Boolean,
    val openAssessmentId: String?,
    val openSession: StudySession?
)
data class QuizItem(
    val snapshot: AssessmentQuestionSnapshot,
    val options: List<Pair<String, String>>,
    val answer: AssessmentAnswer?
)
data class QuizData(val assessment: Assessment, val items: List<QuizItem>)
data class ImportReport(val imported: Int, val skipped: Int, val messages: List<String>)
data class SyllabusView(val exam: ExamGoal, val subjects: List<Pair<Subject, List<Topic>>>, val questionCounts: Map<String, Int>)
data class RecallItem(val topic: Topic, val subjectName: String, val hint: String?, val provisional: Boolean)
data class TopicStat(val topic: Topic, val estimate: Double?, val evidence: Int)
data class ReportData(
    val kind: String,
    val from: LocalDate,
    val to: LocalDate,
    val plannedMinutes: Int,
    val completedMinutes: Int,
    val completion: Double?,
    val attempted: Int,
    val correct: Int,
    val accuracy: Double?,
    val verifiedScore: ScoreSum?,
    val recallReviewed: Int,
    val recallDue: Int,
    val missedTasks: Int,
    val doneTasks: Int,
    val backlog: Int,
    val weakTopics: List<Pair<String, Double>>
)

class Repo(private val app: Context, private val db: AppDatabase, private val settings: Settings) {
    private val dao = db.dao()
    private val zone: ZoneId get() = ZoneId.systemDefault()

    private fun now() = System.currentTimeMillis()
    private fun dayStart(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun dayEnd(d: LocalDate) = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1

    // =============================================================================================
    // Content: bundled files and imports
    // =============================================================================================

    /** Loads files from the bundled content folder. Safe to run repeatedly. */
    suspend fun seedBundled() = withContext(Dispatchers.IO) {
        val names = (app.assets.list("") ?: emptyArray()).filter { n ->
            !n.startsWith("_") && (n.endsWith(".syllabus.csv") || n.endsWith(".syllabus.json") ||
                n.endsWith(".questions.csv") || n.endsWith(".questions.json"))
        }.sorted()
        val texts = names.associateWith { n -> app.assets.open(n).use { it.readBytes().toString(Charsets.UTF_8) } }
        val hash = texts.entries.joinToString("|") { it.key + ":" + it.value.hashCode() }.hashCode().toString()
        if (hash == settings.contentHash && dao.exams().isNotEmpty()) return@withContext
        for (n in names.filter { it.contains(".syllabus.") }) {
            val text = texts.getValue(n).removePrefix("\uFEFF")
            val p = ContentParser.preview(text, n.endsWith(".json"), "SAMPLE")
            if (p is ContentParser.Preview.Syllabus) {
                p.result.errors.forEach { SafeLog.w("Seed", "$n: $it") }
                importSyllabus(p.result.rows)
            } else {
                SafeLog.w("Seed", "$n is not a syllabus file")
            }
        }
        for (n in names.filter { it.contains(".questions.") }) {
            val text = texts.getValue(n).removePrefix("\uFEFF")
            val p = ContentParser.preview(text, n.endsWith(".json"), "BUNDLED")
            if (p is ContentParser.Preview.Questions) {
                p.result.errors.forEach { SafeLog.w("Seed", "$n: $it") }
                importQuestions(p.result.rows)
            } else {
                SafeLog.w("Seed", "$n is not a questions file")
            }
        }
        settings.contentHash = hash
    }

    suspend fun importSyllabus(rows: List<SyllabusRow>): ImportReport = db.withTransaction {
        var topics = 0
        for ((code, group) in rows.groupBy { it.examCode }) {
            val examId = Ids.stable("exam", code)
            val old = dao.examByCode(code)
            dao.upsertExam(
                ExamGoal(
                    examId, code, group.first().examName, old?.examDateMillis, old?.priority ?: 1,
                    "content-1", null, old?.status ?: "AVAILABLE"
                )
            )
            val subjectOrder = group.map { it.subject }.distinct()
            for ((idx, name) in subjectOrder.withIndex()) {
                val imp = group.first { it.subject == name }.subjectImportance
                dao.upsertSubject(Subject(Ids.stable("subject", code, name), examId, name, imp, idx))
            }
            val idByName = HashMap<String, String>()
            for (r in group) {
                val id = Ids.stable("topic", code, r.subject, r.topic)
                idByName.putIfAbsent(r.topic, id)
                dao.upsertTopic(Topic(id, Ids.stable("subject", code, r.subject), null, r.topic, r.estimatedMinutes, r.difficulty))
                topics++
            }
            dao.clearPrereqs(group.map { Ids.stable("topic", code, it.subject, it.topic) })
            for (r in group) {
                val id = Ids.stable("topic", code, r.subject, r.topic)
                for (p in r.prerequisites) {
                    val pid = Ids.stable("topic", code, r.subject, p).takeIf { k -> group.any { Ids.stable("topic", code, it.subject, it.topic) == k } }
                        ?: idByName[p]
                    if (pid != null && pid != id) dao.insertPrereq(TopicPrerequisite(id, pid))
                }
            }
        }
        dao.insertAudit(AuditEvent(Ids.random(), "CONTENT_SYLLABUS", "rows=" + rows.size, "", now()))
        ImportReport(topics, 0, emptyList())
    }

    suspend fun importQuestions(rows: List<QuestionRow>): ImportReport = db.withTransaction {
        var ok = 0
        val messages = ArrayList<String>()
        for (r in rows) {
            val topicId = Ids.stable("topic", r.examCode, r.subject, r.topic)
            if (dao.topic(topicId) == null) {
                messages.add("Skipped \"" + r.prompt.take(40) + "\": unknown topic " + r.examCode + " / " + r.subject + " / " + r.topic)
                continue
            }
            val qid = Ids.stable("question", r.examCode, r.id)
            val old = dao.question(qid)
            val oldOptions = dao.optionsOf(listOf(qid)).map { it.label to it.text }
            val changed = old != null && (old.prompt != r.prompt || old.answer != r.answer || old.explanation != r.explanation || oldOptions != r.options)
            val version = when {
                old == null -> r.version
                changed -> maxOf(old.version + 1, r.version)
                else -> old.version
            }
            dao.upsertQuestion(
                Question(
                    qid, topicId, "MCQ", r.prompt, r.answer, r.explanation, r.source, r.license,
                    if (r.verified) "VERIFIED" else "UNVERIFIED", version, r.origin
                )
            )
            dao.clearOptions(qid)
            dao.insertOptions(r.options.map { QuestionOption(qid, it.first, it.second) })
            ok++
        }
        dao.insertAudit(AuditEvent(Ids.random(), "CONTENT_QUESTIONS", "rows=" + rows.size, "", now()))
        ImportReport(ok, rows.size - ok, messages)
    }

    // =============================================================================================
    // Onboarding and exams
    // =============================================================================================

    suspend fun exams(): List<ExamGoal> = dao.exams()
    suspend fun activeExam(): ExamGoal? = settings.activeExamCode.takeIf { it.isNotBlank() }?.let { dao.examByCode(it) }

    suspend fun completeOnboarding(code: String, examDate: LocalDate?, weeklyMinutes: Int, level: Int, strictness: Int) {
        db.withTransaction {
            val exam = dao.examByCode(code) ?: error("Unknown exam")
            dao.updateExamPlan(exam.id, examDate?.let { dayStart(it) }, 1, "ACTIVE")
            val n = now()
            dao.upsertProfile(Profile(dao.profile()?.id ?: Ids.random(), "en", strictness, dao.profile()?.createdAt ?: n, n))
        }
        settings.activeExamCode = code
        settings.weeklyMinutes = weeklyMinutes
        settings.level = level
        settings.strictness = strictness
        settings.onboarded = true
        generatePlan()
    }

    suspend fun setExamDate(examId: String, date: LocalDate?) {
        val e = dao.exam(examId) ?: return
        dao.updateExamPlan(e.id, date?.let { dayStart(it) }, e.priority, e.status)
    }

    suspend fun syllabus(): List<SyllabusView> {
        val out = ArrayList<SyllabusView>()
        for (e in dao.exams()) {
            val topics = dao.topicsOfExam(e.id)
            val subjects = dao.subjects(e.id).map { s -> s to topics.filter { it.subjectId == s.id } }
            val counts = HashMap<String, Int>()
            for (q in dao.questionsOfExam(e.id)) {
                val label = questionLabel(q.origin, q.verification)
                counts[label] = (counts[label] ?: 0) + 1
            }
            out.add(SyllabusView(e, subjects, counts))
        }
        return out
    }

    // =============================================================================================
    // Planner
    // =============================================================================================

    suspend fun generatePlan(today: LocalDate = LocalDate.now()): PlanSummary {
        val exam = activeExam() ?: return PlanSummary(0, 0, 0, "Pick an exam first.")
        return db.withTransaction {
            dao.markMissedBefore(today.toString())
            val topics = dao.topicsOfExam(exam.id)
            val subjects = dao.subjects(exam.id).associateBy { it.id }
            val prereqs = dao.prereqsOfExam(exam.id).groupBy({ it.topicId }, { it.prerequisiteId })
            val masteries = dao.masteries().associateBy { it.topicId }
            val tasks = dao.tasksOfExam(exam.id)
            val spent = tasks.groupBy { it.topicId }.mapValues { (_, v) ->
                v.sumOf { t -> if (t.status == "DONE") maxOf(t.actualMin, t.estimateMin) else t.actualMin }
            }
            dao.deletePlannedFrom(exam.id, today.toString())

            val defaultGap = when (settings.level) { 0 -> 0.9; 2 -> 0.3; else -> 0.6 }
            val nowMs = now()
            val planTopics = topics.map { t ->
                val m = masteries[t.id]
                val est = m?.estimate
                val dueAt = m?.nextRevisionAt
                val imp = (subjects[t.subjectId]?.importance ?: 3) / 5.0
                PlanTopic(
                    id = t.id, name = t.name,
                    remainingMinutes = maxOf(0, t.estimatedMinutes - (spent[t.id] ?: 0)),
                    importance = imp,
                    knowledgeGap = if (est != null) 1.0 - est else defaultGap,
                    revisionUrgency = if (dueAt != null && dueAt <= nowMs) 1.0 else 0.0,
                    prerequisites = prereqs[t.id].orEmpty()
                )
            }

            val studyDays = settings.studyDays.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()
            val perDay = if (studyDays.isEmpty()) 0 else settings.weeklyMinutes / studyDays.size
            val busy = BusyTime.parse(settings.busyMinutes)
            val days = (0..6).map { today.plusDays(it.toLong()) }
                .filter { it.dayOfWeek.value in studyDays }
                .map { DayCapacity(it, maxOf(0, perDay - (busy[it.dayOfWeek.value] ?: 0))) }
            val examDate = exam.examDateMillis?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            val result = Planner.plan(planTopics, days, examDate, today)

            val topicPriority = Planner.priorities(planTopics.filter { it.remainingMinutes > 0 }, examDate, today)
            val newTasks = result.blocks.map { b ->
                Task(
                    Ids.random(), exam.id, b.topicId, "STUDY", b.date.toString(), b.startMinute, null, null,
                    b.minutes, 0, topicPriority[b.topicId] ?: 0.0, "PLANNED", "TIMER_OR_MANUAL"
                )
            }
            if (newTasks.isNotEmpty()) dao.insertTasks(newTasks)

            val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val planned = result.blocks.sumOf { it.minutes }
            val commitmentId = dao.commitmentForWeek(weekStart.toString())?.id ?: Ids.random()
            dao.upsertCommitment(
                Commitment(
                    commitmentId, weekStart.toString(), zone.id, settings.weeklyMinutes, planned,
                    (settings.weeklyMinutes * 0.1).toInt(), nowMs
                )
            )
            dao.insertAudit(AuditEvent(Ids.random(), "PLAN_GENERATED", "blocks=" + result.blocks.size, "", nowMs))
            PlanSummary(result.blocks.size, planned, result.unscheduledTopicIds.size, result.note)
        }
    }

    suspend fun tasksForWeek(from: LocalDate = LocalDate.now()): List<TaskView> {
        dao.markMissedBefore(LocalDate.now().toString())
        return dao.tasksBetween(from.minusDays(7).toString(), from.plusDays(14).toString()).map { toView(it) }
    }

    suspend fun toView(t: Task): TaskView {
        val topic = dao.topic(t.topicId)
        val subject = topic?.let { dao.subject(it.subjectId) }
        return TaskView(t, topic?.name ?: "Topic", subject?.name ?: "")
    }

    suspend fun task(id: String): TaskView? = dao.task(id)?.let { toView(it) }

    suspend fun markTaskMissed(id: String) {
        val t = dao.task(id) ?: return
        if (t.status == "PLANNED" || t.status == "IN_PROGRESS") dao.updateTaskProgress(id, t.actualMin, "MISSED")
    }

    suspend fun markTaskDone(id: String) {
        val t = dao.task(id) ?: return
        dao.updateTaskProgress(id, t.actualMin, "DONE")
        dao.insertAudit(AuditEvent(Ids.random(), "TASK_SELF_DONE", id, "", now()))
    }

    // =============================================================================================
    // Home
    // =============================================================================================

    suspend fun home(): HomeData {
        val exam = activeExam()
        dao.markMissedBefore(LocalDate.now().toString())
        val today = LocalDate.now()
        val next = dao.nextTask(today.toString())?.let { toView(it) }
        val daysLeft = exam?.examDateMillis?.let {
            java.time.temporal.ChronoUnit.DAYS.between(today, java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate())
        }
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return HomeData(
            exam?.name, daysLeft, next, recallQueue().size, dao.missedCount(),
            dao.commitmentForWeek(weekStart.toString()) != null,
            dao.openAssessment()?.id, dao.openSession()
        )
    }

    // =============================================================================================
    // Study sessions
    // =============================================================================================

    /** Time counted so far, including the stretch since the last tick when the session is running. */
    fun activeSecondsNow(s: StudySession): Long {
        val extra = if (s.status == "ACTIVE") ((now() - s.lastTickAt) / 1000).coerceAtLeast(0) else 0
        return s.activeSeconds + extra
    }

    suspend fun startSession(taskId: String): StudySession = db.withTransaction {
        dao.openSession()?.let { return@withTransaction it } // only one open session at a time
        val n = now()
        val s = StudySession(Ids.random(), taskId, n, null, 0, 0, "ACTIVE", n)
        dao.insertSession(s)
        val t = dao.task(taskId)
        if (t != null && t.status == "PLANNED") dao.updateTaskProgress(t.id, t.actualMin, "IN_PROGRESS")
        s
    }

    suspend fun openSession(): StudySession? = dao.openSession()

    suspend fun pauseSession(): StudySession? {
        val s = dao.openSession() ?: return null
        if (s.status != "ACTIVE") return s
        val n = now()
        val updated = s.copy(activeSeconds = activeSecondsNow(s), status = "PAUSED", lastTickAt = n)
        dao.upsertSession(updated)
        return updated
    }

    suspend fun resumeSession(): StudySession? {
        val s = dao.openSession() ?: return null
        if (s.status != "PAUSED") return s
        val n = now()
        val gap = ((n - s.lastTickAt) / 1000).coerceAtLeast(0)
        val updated = s.copy(pausedSeconds = s.pausedSeconds + gap, status = "ACTIVE", lastTickAt = n)
        dao.upsertSession(updated)
        return updated
    }

    /** Saves progress so a killed app loses at most a few seconds. */
    suspend fun tickSession() {
        val s = dao.openSession() ?: return
        if (s.status != "ACTIVE") return
        dao.upsertSession(s.copy(activeSeconds = activeSecondsNow(s), lastTickAt = now()))
    }

    suspend fun stopSession(): Task? = db.withTransaction {
        val s = dao.openSession() ?: return@withTransaction null
        val n = now()
        val secs = activeSecondsNow(s)
        dao.upsertSession(s.copy(activeSeconds = secs, status = "DONE", endedAt = n, lastTickAt = n))
        val t = dao.task(s.taskId) ?: return@withTransaction null
        val actual = t.actualMin + (secs / 60).toInt()
        val status = if (actual >= t.estimateMin) "DONE" else if (t.status == "DONE") "DONE" else "IN_PROGRESS"
        dao.updateTaskProgress(t.id, actual, status)
        dao.task(t.id)
    }

    /** After a crash or kill, a running session becomes paused. At most two minutes of the gap are counted. */
    suspend fun recoverSessions() {
        val s = dao.openSession() ?: return
        if (s.status != "ACTIVE") return
        val gap = ((now() - s.lastTickAt) / 1000).coerceIn(0, 120)
        dao.upsertSession(s.copy(activeSeconds = s.activeSeconds + gap, status = "PAUSED", lastTickAt = now()))
    }

    // =============================================================================================
    // Assessments
    // =============================================================================================

    fun questionLabel(origin: String, verification: String): String = when {
        origin == "SAMPLE" -> "sample, unverified"
        origin == "AI" -> "AI-generated, unverified"
        verification == "VERIFIED" -> "verified"
        else -> "unverified"
    }

    /** Returns the in-progress assessment if there is one (crash recovery), otherwise creates a new one. */
    suspend fun startAssessment(type: String, count: Int, negativeMarking: Boolean): String? = db.withTransaction {
        dao.openAssessment()?.let { return@withTransaction it.id }
        val exam = activeExam() ?: return@withTransaction null
        val all = dao.questionsOfExam(exam.id)
        if (all.isEmpty()) return@withTransaction null
        val rng = java.util.Random(now())
        val chosen = all.shuffled(rng).take(count)
        val options = dao.optionsOf(chosen.map { it.id }).groupBy { it.questionId }
        val policy = ScoringPolicy(1.0, if (negativeMarking && type != "DAILY" && type != "DIAGNOSTIC") 0.25 else 0.0)
        val id = Ids.random()
        val n = now()
        dao.insertAssessment(Assessment(id, exam.id, type, "IN_PROGRESS", n, null, chosen.size * 90, 0.0, null, 0.0, 0.0, policy.serialize()))
        dao.insertSnapshots(
            chosen.mapIndexed { i, q ->
                AssessmentQuestionSnapshot(
                    id, q.id, q.version, i, policy.marksCorrect, q.prompt,
                    (options[q.id].orEmpty()).joinToString("\n") { it.label + "\t" + it.text },
                    q.answer, q.explanation, q.verification == "VERIFIED" && q.origin != "SAMPLE" && q.origin != "AI",
                    questionLabel(q.origin, q.verification)
                )
            }
        )
        dao.insertAnswers(chosen.map { AssessmentAnswer(id, it.id, null, null, 0, false) })
        id
    }

    suspend fun loadQuiz(id: String): QuizData? {
        val a = dao.assessment(id) ?: return null
        val answers = dao.answers(id).associateBy { it.questionId }
        val items = dao.snapshots(id).map { s ->
            val opts = s.optionsText.split('\n').filter { it.isNotBlank() }.map {
                it.substringBefore('\t') to it.substringAfter('\t', "")
            }
            QuizItem(s, opts, answers[s.questionId])
        }
        return QuizData(a, items)
    }

    suspend fun saveAnswer(assessmentId: String, questionId: String, answer: String?, secondsSpent: Int, marked: Boolean) {
        val a = dao.assessment(assessmentId) ?: return
        if (a.status != "IN_PROGRESS") return // a submitted attempt is final
        dao.upsertAnswer(AssessmentAnswer(assessmentId, questionId, answer, null, secondsSpent, marked))
    }

    /** Safe to call twice: only the first call changes the attempt and computes the score. */
    suspend fun submitAssessment(id: String): Boolean = db.withTransaction {
        val n = now()
        if (dao.markSubmitted(id, n) == 0) return@withTransaction false
        val a = dao.assessment(id) ?: return@withTransaction false
        val policy = ScoringPolicy.parse(a.scoringPolicySnapshot)
        val answers = dao.answers(id).associateBy { it.questionId }
        val snaps = dao.snapshots(id)
        val scored = snaps.map { ScoredQuestion(it.marks, it.verified, it.correctAnswer, answers[it.questionId]?.answer) }
        val result = Scoring.score(scored, policy)
        snaps.forEachIndexed { i, s -> dao.saveAnswerScore(id, s.questionId, result.perQuestion[i]) }
        dao.saveScores(id, result.official, result.officialMax, result.practice, result.practiceMax)
        dao.insertAudit(AuditEvent(Ids.random(), "ASSESSMENT_SUBMITTED", id, a.type, n))
        for (topicId in snaps.mapNotNull { dao.question(it.questionId)?.topicId }.distinct()) recomputeMastery(topicId, n)
        createClassResults(id, a.type, n)
        true
    }

    suspend fun openAssessment(): Assessment? = dao.openAssessment()
    suspend fun history(): List<Assessment> = dao.recentSubmitted(20)
    suspend fun assessment(id: String): Assessment? = dao.assessment(id)

    // =============================================================================================
    // Recall and mastery
    // =============================================================================================

    suspend fun recomputeMastery(topicId: String, at: Long) {
        val answers = dao.answersForTopic(topicId).filter { !it.answer.isNullOrBlank() }
        val recent = answers.take(20)
        val prior = answers.drop(20)
        val events = dao.recallEvents(topicId)
        val pairs = events.map { it.reviewedAt to it.quality }
        val est = Recall.mastery(
            Recall.accuracy(recent.count { it.answer.equals(it.correct, true) }, recent.size),
            Recall.delayedRecallScore(pairs),
            Recall.accuracy(prior.count { it.answer.equals(it.correct, true) }, prior.size),
            answers.size + events.size
        )
        val old = dao.mastery(topicId)
        dao.upsertMastery(TopicMastery(topicId, est, answers.size + events.size, at, old?.nextRevisionAt))
    }

    suspend fun recallQueue(): List<RecallItem> {
        val exam = activeExam() ?: return emptyList()
        val examTopics = dao.topicsOfExam(exam.id).associateBy { it.id }
        val eligible = (dao.studiedTopicIds() + dao.answeredTopicIds() + dao.recalledTopicIds()).toSet().filter { it in examTopics }
        val masteries = dao.masteries().associateBy { it.topicId }
        val n = now()
        return eligible.filter { id ->
            val due = masteries[id]?.nextRevisionAt
            due == null || due <= n
        }.sortedBy { masteries[it]?.nextRevisionAt ?: 0L }.mapNotNull { id ->
            val t = examTopics[id] ?: return@mapNotNull null
            val hint = dao.questionsOfTopic(id, 1).firstOrNull()?.prompt
            val provisional = Recall.provisionallyMastered(dao.recallEvents(id).map { it.reviewedAt to it.quality })
            RecallItem(t, dao.subject(t.subjectId)?.name ?: "", hint, provisional)
        }
    }

    suspend fun rateRecall(topicId: String, quality: Int) = db.withTransaction {
        val n = now()
        val events = dao.recallEvents(topicId)
        val previousInterval = events.lastOrNull()?.let { ((it.nextReviewAt - it.reviewedAt) / (24L * 60 * 60 * 1000)).toInt() } ?: 0
        val next = Recall.nextReviewAt(n, quality, previousInterval)
        dao.insertRecall(RecallEvent(Ids.random(), topicId, quality.coerceIn(0, 5), n, next))
        recomputeMastery(topicId, n)
        val m = dao.mastery(topicId)
        dao.upsertMastery((m ?: TopicMastery(topicId, null, 1, n, null)).copy(nextRevisionAt = next, lastAssessedAt = n))
    }

    suspend fun topicStats(): List<TopicStat> {
        val exam = activeExam() ?: return emptyList()
        val masteries = dao.masteries().associateBy { it.topicId }
        return dao.topicsOfExam(exam.id).map { TopicStat(it, masteries[it.id]?.estimate, masteries[it.id]?.evidenceCount ?: 0) }
    }

    // =============================================================================================
    // Reports
    // =============================================================================================

    suspend fun report(kind: String, anchor: LocalDate = LocalDate.now()): ReportData {
        val from = if (kind == "WEEKLY") anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) else anchor
        val to = if (kind == "WEEKLY") from.plusDays(6) else anchor
        val tasks = dao.tasksBetween(from.toString(), to.toString())
        val planned = tasks.sumOf { it.estimateMin }
        val completed = tasks.sumOf { minOf(it.actualMin, it.estimateMin) }
        val answers = dao.answersBetween(dayStart(from), dayEnd(to))
        val attempted = answers.count { !it.answer.isNullOrBlank() }
        val correct = answers.count { !it.answer.isNullOrBlank() && it.answer.equals(it.correct, true) }
        val score = dao.verifiedScoreBetween(dayStart(from), dayEnd(to)).takeIf { it.possible > 0.0 }
        val stats = topicStats().filter { it.estimate != null }.sortedBy { it.estimate }.take(3)
        val backlog = dao.tasksBetween("0000-01-01", from.minusDays(1).toString()).count { it.status == "MISSED" || it.status == "PLANNED" }
        return ReportData(
            kind, from, to, planned, completed, Scoring.ratio(completed.toDouble(), planned.toDouble()),
            attempted, correct, Scoring.accuracy(correct, attempted), score,
            dao.recallCountBetween(dayStart(from), dayEnd(to)), recallQueue().size,
            tasks.count { it.status == "MISSED" }, tasks.count { it.status == "DONE" }, backlog,
            stats.map { it.topic.name to (it.estimate ?: 0.0) }
        )
    }

    /** Saves a report once per kind and period. A saved snapshot is never changed. Returns false if one already exists. */
    suspend fun saveSnapshot(r: ReportData): Boolean {
        val json = JSONObject()
            .put("kind", r.kind).put("from", r.from.toString()).put("to", r.to.toString())
            .put("plannedMinutes", r.plannedMinutes).put("completedMinutes", r.completedMinutes)
            .put("completion", r.completion ?: JSONObject.NULL)
            .put("attempted", r.attempted).put("correct", r.correct).put("accuracy", r.accuracy ?: JSONObject.NULL)
            .put("verifiedScore", r.verifiedScore?.total ?: JSONObject.NULL)
            .put("verifiedMax", r.verifiedScore?.possible ?: JSONObject.NULL)
            .put("missedTasks", r.missedTasks).put("doneTasks", r.doneTasks)
            .put("note", "Sample and AI-generated questions are excluded from verified scores. No simulated classmates in this build.")
        return dao.insertSnapshot(ReportSnapshot(Ids.random(), r.kind, r.from.toString(), now(), json.toString())) != -1L
    }

    suspend fun snapshots(): List<ReportSnapshot> = dao.recentReportSnapshots(20)

    // =============================================================================================
    // Consent, audit, deletion
    // =============================================================================================

    suspend fun activeConsent(capability: String): Boolean = dao.activeConsent(capability) != null

    suspend fun grantConsent(capability: String) {
        if (dao.activeConsent(capability) == null) dao.insertConsent(ConsentRecord(Ids.random(), capability, "GRANTED", now(), null, 1))
        dao.insertAudit(AuditEvent(Ids.random(), "CONSENT_GRANTED", capability, "", now()))
    }

    suspend fun revokeConsent(prefix: String) {
        dao.revokeConsents("$prefix%", now())
        dao.insertAudit(AuditEvent(Ids.random(), "CONSENT_REVOKED", prefix, "", now()))
    }

    suspend fun audit(type: String, ref: String) = dao.insertAudit(AuditEvent(Ids.random(), type, ref, "", now()))

    /** Today's study blocks, missed blocks and due recall items, for the teacher. */
    suspend fun counts(): Triple<Int, Int, Int> {
        val today = LocalDate.now().toString()
        return Triple(dao.tasksBetween(today, today).size, dao.missedCount(), recallQueue().size)
    }

    suspend fun subjectOf(topic: Topic): Subject? = dao.subject(topic.subjectId)
    suspend fun questionsForTopic(topicId: String, limit: Int) = dao.questionsOfTopic(topicId, limit)
    suspend fun topicsForActiveExam(): List<Topic> = activeExam()?.let { dao.topicsOfExam(it.id) } ?: emptyList()
    suspend fun examOfTopic(topicId: String): ExamGoal? = dao.examIdOfTopic(topicId)?.let { dao.exam(it) }
    suspend fun topic(id: String): Topic? = dao.topic(id)

    /** Erases every local record. Re-seeds the bundled content afterwards. */
    suspend fun deleteEverything() = withContext(Dispatchers.IO) {
        db.clearAllTables()
        settings.clearAll()
        seedBundled()
    }

    fun localTime(minute: Int): String = LocalTime.of((minute / 60) % 24, minute % 60).toString()

    // =============================================================================================
    // Morning assembly (the user's own attendance)
    // =============================================================================================

    suspend fun attendanceInfo(today: LocalDate = LocalDate.now()): AttendanceInfo {
        val days = Attendance.parse(settings.attendance)
        val start = days.minOrNull() ?: today
        return AttendanceInfo(today in days, Attendance.streak(days, today), Attendance.percent(days, start, today))
    }

    suspend fun markPresent(today: LocalDate = LocalDate.now()) {
        val days = Attendance.parse(settings.attendance) + today
        settings.attendance = Attendance.serialize(days)
        audit("ATTENDANCE", today.toString())
    }

    // =============================================================================================
    // Simulated classmates (synthetic, labelled as such in the UI)
    // =============================================================================================

    suspend fun ensureSimulation(today: LocalDate = LocalDate.now()) {
        db.withTransaction { simulateUpTo(today) }
    }

    /** Fills in every missing school day up to [today]. Rows have fixed ids, so running it twice changes nothing. */
    private suspend fun simulateUpTo(today: LocalDate) {
        if (dao.studentCount() < Simulator.COUNT) {
            dao.insertStudents(Simulator.students.map {
                VirtualStudent(it.id, it.name, it.avatarId, it.seed, it.preparation, it.consistency, it.availability, Simulator.VERSION)
            })
        }
        val last = dao.lastSimDay()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val first = if (last == null) today.minusDays(30) else last.plusDays(1)
        val from = if (first.isBefore(today.minusDays(60))) today.minusDays(60) else first
        var d = from
        val rows = ArrayList<VirtualDay>()
        while (!d.isAfter(today)) {
            for (s in Simulator.students) {
                val m = Simulator.dayMinutes(s, d)
                rows.add(VirtualDay(s.id + "|" + d, s.id, d.toString(), m, m > 0))
            }
            d = d.plusDays(1)
        }
        if (rows.isNotEmpty()) dao.insertVirtualDays(rows)
    }

    private suspend fun createClassResults(assessmentId: String, type: String, submitAt: Long) {
        if (type == "DIAGNOSTIC") return
        val day = java.time.Instant.ofEpochMilli(submitAt).atZone(zone).toLocalDate()
        simulateUpTo(day)
        val minutes = dao.minutesUpTo(day.toString()).associate { it.studentId to it.total }
        dao.insertVirtualResults(
            Simulator.students.map { s ->
                VirtualExamResult(
                    s.id + "|" + assessmentId, s.id, assessmentId,
                    Simulator.examFraction(s, minutes[s.id] ?: 0, assessmentId), s.seed, Simulator.VERSION
                )
            }
        )
    }

    suspend fun classmates(today: LocalDate = LocalDate.now()): List<ClassmateView> {
        ensureSimulation(today)
        val present = dao.virtualDaysOn(today.toString()).associate { it.studentId to it.attended }
        val week = dao.minutesBetween(today.minusDays(6).toString(), today.toString()).associate { it.studentId to it.total }
        return Simulator.students.map { s ->
            ClassmateView(s, present[s.id] == true, week[s.id] ?: 0, dao.latestResultOf(s.id)?.score)
        }
    }

    /** The merit list for one attempt, or the latest scored attempt. Simulated classmates are not real people. */
    suspend fun leaderboard(assessmentId: String? = null): Leaderboard? {
        val a = (if (assessmentId != null) dao.assessment(assessmentId) else dao.latestScoredAssessment()) ?: return null
        if (a.status != "SUBMITTED" || a.type == "DIAGNOSTIC") return null
        var results = dao.virtualResults(a.id)
        if (results.size < Simulator.COUNT) {
            db.withTransaction { createClassResults(a.id, a.type, a.submitAt ?: now()) }
            results = dao.virtualResults(a.id)
        }
        val byId = Simulator.students.associateBy { it.id }
        val userFraction = if (a.practiceMax > 0.0) (a.practiceScore / a.practiceMax).coerceIn(0.0, 1.0) else null
        val rows = ArrayList<LeaderRow>()
        for (r in results) {
            val s = byId[r.studentId] ?: continue
            rows.add(LeaderRow(s.name, r.score, false, s.avatarId))
        }
        if (userFraction != null) rows.add(LeaderRow("You", userFraction, true, -1))
        rows.sortWith(compareByDescending<LeaderRow> { it.fraction }.thenBy { it.isUser.not() }.thenBy { it.name })
        val rank = if (userFraction == null) null else Simulator.rank(userFraction, results.map { it.score })
        return Leaderboard(a, rank, rows)
    }

    // =============================================================================================
    // Focus (study hall)
    // =============================================================================================

    suspend fun openFocus(): FocusSession? = dao.openFocus()

    suspend fun startFocus(mode: String): FocusSession {
        dao.openFocus()?.let { return it }
        val f = FocusSession(Ids.random(), dao.openSession()?.id, mode, now(), null, false, "ACTIVE")
        dao.insertFocus(f)
        return f
    }

    suspend fun endFocus(early: Boolean) {
        val f = dao.openFocus() ?: return
        dao.upsertFocus(f.copy(endedAt = now(), overrideUsed = early, status = "DONE"))
    }

    // =============================================================================================
    // Staff room history
    // =============================================================================================

    suspend fun logTeacher(type: String, reply: String, provider: String?) {
        dao.insertInteraction(TeacherInteraction(Ids.random(), type, "", "", reply.take(2000), provider, now()))
    }

    suspend fun recentTeacher(n: Int = 5): List<TeacherInteraction> = dao.recentInteractions(n)

    // =============================================================================================
    // Learning links
    // =============================================================================================

    suspend fun links(): List<LearningResource> = dao.resources()

    /** Returns an error message, or null when saved. Only https links are accepted. */
    suspend fun addLink(provider: String, title: String, url: String): String? {
        val t = title.trim()
        val u = url.trim()
        if (t.isEmpty() || t.length > 120) return "Enter a title of up to 120 characters."
        if (provider.length > 60) return "The provider name is too long."
        val uri = try { java.net.URI(u) } catch (e: Exception) { return "That link is not valid." }
        if (u.length > 400 || uri.scheme != "https" || uri.host.isNullOrBlank()) return "Only https:// links are accepted."
        dao.upsertResource(LearningResource(Ids.random(), provider.trim().ifBlank { "Other" }, t, null, u, "UNVERIFIED"))
        return null
    }

    suspend fun deleteLink(id: String) = dao.deleteResource(id)

    // =============================================================================================
    // Export (the caller encrypts the result with a passphrase)
    // =============================================================================================

    suspend fun exportJson(): String {
        val topics = dao.allTopics().associateBy { it.id }
        val exam = activeExam()
        val root = JSONObject()
        root.put("app", "Classroom 32").put("format", 1).put("exportedAt", java.time.Instant.now().toString())
        root.put("exam", exam?.name ?: JSONObject.NULL)
        root.put("attendance", settings.attendance)
        val tasks = org.json.JSONArray()
        for (t in dao.allTasks()) {
            tasks.put(
                JSONObject().put("date", t.plannedDate ?: "").put("topic", topics[t.topicId]?.name ?: "")
                    .put("plannedMin", t.estimateMin).put("studiedMin", t.actualMin).put("status", t.status)
            )
        }
        root.put("tasks", tasks)
        val assessments = org.json.JSONArray()
        for (a in dao.allSubmitted()) {
            assessments.put(
                JSONObject().put("type", a.type).put("submittedAt", a.submitAt ?: 0L)
                    .put("verifiedScore", a.actualScore ?: JSONObject.NULL).put("verifiedMax", a.maxScore)
                    .put("practiceScore", a.practiceScore).put("practiceMax", a.practiceMax)
            )
        }
        root.put("assessments", assessments)
        val recall = org.json.JSONArray()
        for (e in dao.allRecallEvents()) {
            recall.put(JSONObject().put("topic", topics[e.topicId]?.name ?: "").put("quality", e.quality).put("reviewedAt", e.reviewedAt))
        }
        root.put("recall", recall)
        val reports = org.json.JSONArray()
        for (s in dao.recentReportSnapshots(500)) reports.put(JSONObject().put("kind", s.kind).put("period", s.periodStart).put("data", s.payload))
        root.put("reportSnapshots", reports)
        val links = org.json.JSONArray()
        for (l in dao.resources()) links.put(JSONObject().put("provider", l.provider).put("title", l.title).put("url", l.httpsUrl))
        root.put("learningLinks", links)
        return root.toString()
    }
}

data class AttendanceInfo(val presentToday: Boolean, val streak: Int, val percent: Double?)
data class ClassmateView(val student: SimStudent, val presentToday: Boolean, val weekMinutes: Int, val latestExamFraction: Double?)
data class LeaderRow(val name: String, val fraction: Double, val isUser: Boolean, val avatarId: Int)
data class Leaderboard(val assessment: Assessment, val rank: Int?, val rows: List<LeaderRow>)
