package com.classroom32.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert

data class AnswerRow(
    val answer: String?,
    val correct: String,
    val verified: Boolean,
    val at: Long?,
    val topicId: String?
)

data class ScoreSum(val total: Double, val possible: Double)

data class MinuteSum(val studentId: String, val total: Int)

@Dao
interface AppDao {
    // ---- profile, exams, syllabus -------------------------------------------------
    @Upsert suspend fun upsertProfile(p: Profile)
    @Query("SELECT * FROM Profile LIMIT 1") suspend fun profile(): Profile?

    @Upsert suspend fun upsertExam(e: ExamGoal)
    @Upsert suspend fun upsertSubject(s: Subject)
    @Upsert suspend fun upsertTopic(t: Topic)
    @Query("DELETE FROM TopicPrerequisite WHERE topicId IN (:ids)") suspend fun clearPrereqs(ids: List<String>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertPrereq(p: TopicPrerequisite)

    @Query("SELECT * FROM ExamGoal ORDER BY name") suspend fun exams(): List<ExamGoal>
    @Query("SELECT * FROM ExamGoal WHERE code = :code") suspend fun examByCode(code: String): ExamGoal?
    @Query("SELECT * FROM ExamGoal WHERE id = :id") suspend fun exam(id: String): ExamGoal?
    @Query("UPDATE ExamGoal SET examDateMillis = :date, priority = :priority, status = :status WHERE id = :id")
    suspend fun updateExamPlan(id: String, date: Long?, priority: Int, status: String)

    @Query("SELECT * FROM Subject WHERE examId = :examId ORDER BY displayOrder, name") suspend fun subjects(examId: String): List<Subject>
    @Query("SELECT * FROM Subject WHERE id = :id") suspend fun subject(id: String): Subject?
    @Query("SELECT t.* FROM Topic t JOIN Subject s ON t.subjectId = s.id WHERE s.examId = :examId ORDER BY s.displayOrder, t.name")
    suspend fun topicsOfExam(examId: String): List<Topic>
    @Query("SELECT * FROM Topic WHERE id = :id") suspend fun topic(id: String): Topic?
    @Query("SELECT p.* FROM TopicPrerequisite p JOIN Topic t ON p.topicId = t.id JOIN Subject s ON t.subjectId = s.id WHERE s.examId = :examId")
    suspend fun prereqsOfExam(examId: String): List<TopicPrerequisite>
    @Query("SELECT s.examId FROM Topic t JOIN Subject s ON t.subjectId = s.id WHERE t.id = :topicId")
    suspend fun examIdOfTopic(topicId: String): String?

    // ---- questions -----------------------------------------------------------------
    @Upsert suspend fun upsertQuestion(q: Question)
    @Query("DELETE FROM QuestionOption WHERE questionId = :id") suspend fun clearOptions(id: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertOptions(o: List<QuestionOption>)
    @Query("SELECT * FROM Question WHERE id = :id") suspend fun question(id: String): Question?
    @Query("SELECT * FROM QuestionOption WHERE questionId IN (:ids) ORDER BY label")
    suspend fun optionsOf(ids: List<String>): List<QuestionOption>
    @Query("SELECT q.* FROM Question q JOIN Topic t ON q.topicId = t.id JOIN Subject s ON t.subjectId = s.id WHERE s.examId = :examId")
    suspend fun questionsOfExam(examId: String): List<Question>
    @Query("SELECT * FROM Question WHERE topicId = :topicId LIMIT :limit") suspend fun questionsOfTopic(topicId: String, limit: Int): List<Question>

    // ---- tasks and sessions -------------------------------------------------------------
    @Insert suspend fun insertTasks(tasks: List<Task>)
    @Query("SELECT * FROM Task WHERE id = :id") suspend fun task(id: String): Task?
    @Query("SELECT * FROM Task WHERE examId = :examId") suspend fun tasksOfExam(examId: String): List<Task>
    @Query("DELETE FROM Task WHERE examId = :examId AND status = 'PLANNED' AND plannedDate >= :fromDate")
    suspend fun deletePlannedFrom(examId: String, fromDate: String)
    @Query("UPDATE Task SET status = 'MISSED' WHERE status = 'PLANNED' AND plannedDate < :today")
    suspend fun markMissedBefore(today: String)
    @Query("UPDATE Task SET status = :status, actualMin = :actual WHERE id = :id")
    suspend fun updateTaskProgress(id: String, actual: Int, status: String)
    @Query("SELECT * FROM Task WHERE plannedDate BETWEEN :from AND :to ORDER BY plannedDate, startMinute")
    suspend fun tasksBetween(from: String, to: String): List<Task>
    @Query("SELECT * FROM Task WHERE status IN ('PLANNED','IN_PROGRESS') AND plannedDate >= :today ORDER BY plannedDate, startMinute LIMIT 1")
    suspend fun nextTask(today: String): Task?
    @Query("SELECT COUNT(*) FROM Task WHERE status = 'MISSED'") suspend fun missedCount(): Int
    @Query("SELECT DISTINCT topicId FROM Task WHERE status = 'DONE' OR actualMin > 0") suspend fun studiedTopicIds(): List<String>

    @Upsert suspend fun upsertCommitment(c: Commitment)
    @Insert suspend fun insertSlots(slots: List<AvailabilitySlot>)
    @Query("SELECT * FROM Commitment WHERE weekStartLocalDate = :weekStart LIMIT 1") suspend fun commitmentForWeek(weekStart: String): Commitment?

    @Insert suspend fun insertSession(s: StudySession)
    @Upsert suspend fun upsertSession(s: StudySession)
    @Query("SELECT * FROM StudySession WHERE status IN ('ACTIVE','PAUSED') LIMIT 1") suspend fun openSession(): StudySession?

    // ---- assessments -------------------------------------------------------------------
    @Insert suspend fun insertAssessment(a: Assessment)
    @Insert suspend fun insertSnapshots(s: List<AssessmentQuestionSnapshot>)
    @Insert suspend fun insertAnswers(a: List<AssessmentAnswer>)
    @Upsert suspend fun upsertAnswer(a: AssessmentAnswer)
    @Query("SELECT * FROM Assessment WHERE id = :id") suspend fun assessment(id: String): Assessment?
    @Query("SELECT * FROM Assessment WHERE status = 'IN_PROGRESS' ORDER BY startAt DESC LIMIT 1") suspend fun openAssessment(): Assessment?
    @Query("SELECT * FROM Assessment WHERE status = 'SUBMITTED' ORDER BY submitAt DESC LIMIT :limit") suspend fun recentSubmitted(limit: Int): List<Assessment>
    @Query("SELECT * FROM AssessmentQuestionSnapshot WHERE assessmentId = :id ORDER BY orderIdx") suspend fun snapshots(id: String): List<AssessmentQuestionSnapshot>
    @Query("SELECT * FROM AssessmentAnswer WHERE assessmentId = :id") suspend fun answers(id: String): List<AssessmentAnswer>
    /** Only the first caller changes the row, so a repeated submit is a no-op. */
    @Query("UPDATE Assessment SET status = 'SUBMITTED', submitAt = :at WHERE id = :id AND status = 'IN_PROGRESS'")
    suspend fun markSubmitted(id: String, at: Long): Int
    @Query("UPDATE Assessment SET actualScore = :official, maxScore = :officialMax, practiceScore = :practice, practiceMax = :practiceMax WHERE id = :id")
    suspend fun saveScores(id: String, official: Double?, officialMax: Double, practice: Double, practiceMax: Double)
    @Query("UPDATE AssessmentAnswer SET score = :score WHERE assessmentId = :aid AND questionId = :qid")
    suspend fun saveAnswerScore(aid: String, qid: String, score: Double)

    @Query(
        "SELECT a.answer AS answer, s.correctAnswer AS correct, s.verified AS verified, x.submitAt AS at, q.topicId AS topicId " +
            "FROM AssessmentAnswer a " +
            "JOIN AssessmentQuestionSnapshot s ON s.assessmentId = a.assessmentId AND s.questionId = a.questionId " +
            "JOIN Assessment x ON x.id = a.assessmentId " +
            "LEFT JOIN Question q ON q.id = a.questionId " +
            "WHERE x.status = 'SUBMITTED' AND x.submitAt BETWEEN :from AND :to"
    )
    suspend fun answersBetween(from: Long, to: Long): List<AnswerRow>

    @Query(
        "SELECT a.answer AS answer, s.correctAnswer AS correct, s.verified AS verified, x.submitAt AS at, q.topicId AS topicId " +
            "FROM AssessmentAnswer a " +
            "JOIN AssessmentQuestionSnapshot s ON s.assessmentId = a.assessmentId AND s.questionId = a.questionId " +
            "JOIN Assessment x ON x.id = a.assessmentId " +
            "JOIN Question q ON q.id = a.questionId " +
            "WHERE x.status = 'SUBMITTED' AND q.topicId = :topicId ORDER BY x.submitAt DESC"
    )
    suspend fun answersForTopic(topicId: String): List<AnswerRow>

    @Query(
        "SELECT DISTINCT q.topicId FROM AssessmentAnswer a " +
            "JOIN Assessment x ON x.id = a.assessmentId JOIN Question q ON q.id = a.questionId " +
            "WHERE x.status = 'SUBMITTED' AND a.answer IS NOT NULL"
    )
    suspend fun answeredTopicIds(): List<String>

    @Query(
        "SELECT COALESCE(SUM(actualScore), 0.0) AS total, COALESCE(SUM(maxScore), 0.0) AS possible FROM Assessment " +
            "WHERE status = 'SUBMITTED' AND type != 'DIAGNOSTIC' AND actualScore IS NOT NULL AND submitAt BETWEEN :from AND :to"
    )
    suspend fun verifiedScoreBetween(from: Long, to: Long): ScoreSum

    // ---- recall and mastery -----------------------------------------------------------------
    @Insert suspend fun insertRecall(e: RecallEvent)
    @Query("SELECT * FROM RecallEvent WHERE topicId = :topicId ORDER BY reviewedAt") suspend fun recallEvents(topicId: String): List<RecallEvent>
    @Query("SELECT COUNT(*) FROM RecallEvent WHERE reviewedAt BETWEEN :from AND :to") suspend fun recallCountBetween(from: Long, to: Long): Int
    @Query("SELECT DISTINCT topicId FROM RecallEvent") suspend fun recalledTopicIds(): List<String>
    @Upsert suspend fun upsertMastery(m: TopicMastery)
    @Query("SELECT * FROM TopicMastery WHERE topicId = :topicId") suspend fun mastery(topicId: String): TopicMastery?
    @Query("SELECT * FROM TopicMastery") suspend fun masteries(): List<TopicMastery>

    // ---- consent, audit, reports -----------------------------------------------------------------
    @Insert suspend fun insertConsent(c: ConsentRecord)
    @Query("SELECT * FROM ConsentRecord WHERE capability = :capability AND revokedAt IS NULL AND choice = 'GRANTED' LIMIT 1")
    suspend fun activeConsent(capability: String): ConsentRecord?
    @Query("UPDATE ConsentRecord SET revokedAt = :at WHERE capability LIKE :prefix AND revokedAt IS NULL")
    suspend fun revokeConsents(prefix: String, at: Long)
    @Insert suspend fun insertAudit(e: AuditEvent)

    // ---- simulated classmates ---------------------------------------------------------------------
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertStudents(list: List<VirtualStudent>)
    @Query("SELECT COUNT(*) FROM VirtualStudent") suspend fun studentCount(): Int
    @Query("SELECT MAX(day) FROM VirtualDay") suspend fun lastSimDay(): String?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertVirtualDays(list: List<VirtualDay>)
    @Query("SELECT * FROM VirtualDay WHERE day = :day") suspend fun virtualDaysOn(day: String): List<VirtualDay>
    @Query("SELECT studentId AS studentId, COALESCE(SUM(minutes), 0) AS total FROM VirtualDay WHERE day <= :day GROUP BY studentId")
    suspend fun minutesUpTo(day: String): List<MinuteSum>
    @Query("SELECT studentId AS studentId, COALESCE(SUM(minutes), 0) AS total FROM VirtualDay WHERE day BETWEEN :from AND :to GROUP BY studentId")
    suspend fun minutesBetween(from: String, to: String): List<MinuteSum>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertVirtualResults(list: List<VirtualExamResult>)
    @Query("SELECT * FROM VirtualExamResult WHERE assessmentId = :assessmentId") suspend fun virtualResults(assessmentId: String): List<VirtualExamResult>
    @Query("SELECT r.* FROM VirtualExamResult r JOIN Assessment a ON a.id = r.assessmentId WHERE r.studentId = :studentId ORDER BY a.submitAt DESC LIMIT 1")
    suspend fun latestResultOf(studentId: String): VirtualExamResult?
    @Query("SELECT * FROM Assessment WHERE status = 'SUBMITTED' AND type != 'DIAGNOSTIC' ORDER BY submitAt DESC LIMIT 1")
    suspend fun latestScoredAssessment(): Assessment?

    // ---- focus, teacher history, learning links -----------------------------------------------------
    @Insert suspend fun insertFocus(f: FocusSession)
    @Upsert suspend fun upsertFocus(f: FocusSession)
    @Query("SELECT * FROM FocusSession WHERE status = 'ACTIVE' LIMIT 1") suspend fun openFocus(): FocusSession?
    @Insert suspend fun insertInteraction(t: TeacherInteraction)
    @Query("SELECT * FROM TeacherInteraction ORDER BY timestamp DESC LIMIT :n") suspend fun recentInteractions(n: Int): List<TeacherInteraction>
    @Upsert suspend fun upsertResource(r: LearningResource)
    @Query("SELECT * FROM LearningResource ORDER BY title") suspend fun resources(): List<LearningResource>
    @Query("DELETE FROM LearningResource WHERE id = :id") suspend fun deleteResource(id: String)

    // ---- export ---------------------------------------------------------------------------------------
    @Query("SELECT * FROM Task") suspend fun allTasks(): List<Task>
    @Query("SELECT * FROM Topic") suspend fun allTopics(): List<Topic>
    @Query("SELECT * FROM RecallEvent") suspend fun allRecallEvents(): List<RecallEvent>
    @Query("SELECT * FROM Assessment WHERE status = 'SUBMITTED'") suspend fun allSubmitted(): List<Assessment>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertSnapshot(s: ReportSnapshot): Long
    @Query("SELECT * FROM ReportSnapshot ORDER BY periodStart DESC, createdAt DESC LIMIT :limit") suspend fun recentReportSnapshots(limit: Int): List<ReportSnapshot>
    @Query("SELECT COUNT(*) FROM Question WHERE verification = 'VERIFIED'") suspend fun verifiedQuestionCount(): Int
}
