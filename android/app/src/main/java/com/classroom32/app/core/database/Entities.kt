package com.classroom32.app.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// All IDs are UUID strings. All instants are UTC epoch milliseconds. Local dates are ISO yyyy-MM-dd strings.

@Entity
data class Profile(
    @PrimaryKey val id: String,
    val preferredLanguage: String,
    val strictness: Int,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(indices = [Index(value = ["code"], unique = true)])
data class ExamGoal(
    @PrimaryKey val id: String,
    val code: String,
    val name: String,
    val examDateMillis: Long?,
    val priority: Int,
    val syllabusVersion: String,
    val sourceUrl: String?,
    val status: String
)

@Entity(
    foreignKeys = [ForeignKey(entity = ExamGoal::class, parentColumns = ["id"], childColumns = ["examId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("examId")]
)
data class Subject(
    @PrimaryKey val id: String,
    val examId: String,
    val name: String,
    val importance: Int,
    val displayOrder: Int
)

@Entity(
    foreignKeys = [ForeignKey(entity = Subject::class, parentColumns = ["id"], childColumns = ["subjectId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("subjectId")]
)
data class Topic(
    @PrimaryKey val id: String,
    val subjectId: String,
    val parentId: String?,
    val name: String,
    val estimatedMinutes: Int,
    val difficulty: Int
)

@Entity(
    primaryKeys = ["topicId", "prerequisiteId"],
    foreignKeys = [
        ForeignKey(entity = Topic::class, parentColumns = ["id"], childColumns = ["topicId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Topic::class, parentColumns = ["id"], childColumns = ["prerequisiteId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("prerequisiteId")]
)
data class TopicPrerequisite(val topicId: String, val prerequisiteId: String)

@Entity
data class Commitment(
    @PrimaryKey val id: String,
    val weekStartLocalDate: String,
    val timezone: String,
    val availableMinutes: Int,
    val plannedMinutes: Int,
    val bufferMinutes: Int,
    val acceptedAt: Long
)

@Entity(
    foreignKeys = [ForeignKey(entity = Commitment::class, parentColumns = ["id"], childColumns = ["commitmentId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("commitmentId")]
)
data class AvailabilitySlot(
    @PrimaryKey val id: String,
    val commitmentId: String,
    val startLocal: String,
    val endLocal: String,
    val type: String
)

@Entity(
    foreignKeys = [
        ForeignKey(entity = ExamGoal::class, parentColumns = ["id"], childColumns = ["examId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Topic::class, parentColumns = ["id"], childColumns = ["topicId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("examId"), Index("topicId"), Index("plannedDate")]
)
data class Task(
    @PrimaryKey val id: String,
    val examId: String,
    val topicId: String,
    val type: String,
    val plannedDate: String?,
    val startMinute: Int?,
    val startAt: Long?,
    val deadlineAt: Long?,
    val estimateMin: Int,
    val actualMin: Int,
    val priority: Double,
    val status: String,
    val completionRule: String
)

@Entity(
    foreignKeys = [ForeignKey(entity = Task::class, parentColumns = ["id"], childColumns = ["taskId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("taskId"), Index("status")]
)
data class StudySession(
    @PrimaryKey val id: String,
    val taskId: String,
    val startedAt: Long,
    val endedAt: Long?,
    val activeSeconds: Long,
    val pausedSeconds: Long,
    val status: String,
    val lastTickAt: Long
)

@Entity(
    foreignKeys = [ForeignKey(entity = Topic::class, parentColumns = ["id"], childColumns = ["topicId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("topicId")]
)
data class Question(
    @PrimaryKey val id: String,
    val topicId: String,
    val type: String,
    val prompt: String,
    val answer: String,
    val explanation: String,
    val source: String,
    val license: String,
    val verification: String,
    val version: Int,
    val origin: String
)

@Entity(
    primaryKeys = ["questionId", "label"],
    foreignKeys = [ForeignKey(entity = Question::class, parentColumns = ["id"], childColumns = ["questionId"], onDelete = ForeignKey.CASCADE)]
)
data class QuestionOption(val questionId: String, val label: String, val text: String)

@Entity(
    foreignKeys = [ForeignKey(entity = ExamGoal::class, parentColumns = ["id"], childColumns = ["examId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("examId"), Index("status")]
)
data class Assessment(
    @PrimaryKey val id: String,
    val examId: String,
    val type: String,
    val status: String,
    val startAt: Long,
    val submitAt: Long?,
    val durationSec: Int,
    /** Maximum marks from verified questions only. */
    val maxScore: Double,
    /** Official score from verified questions only. Null when there are none. */
    val actualScore: Double?,
    val practiceScore: Double,
    val practiceMax: Double,
    val scoringPolicySnapshot: String
)

/** A frozen copy of the question as it was shown, so later edits never change a past attempt. */
@Entity(
    primaryKeys = ["assessmentId", "questionId"],
    foreignKeys = [ForeignKey(entity = Assessment::class, parentColumns = ["id"], childColumns = ["assessmentId"], onDelete = ForeignKey.CASCADE)]
)
data class AssessmentQuestionSnapshot(
    val assessmentId: String,
    val questionId: String,
    val questionVersion: Int,
    val orderIdx: Int,
    val marks: Double,
    val prompt: String,
    /** One option per line, formatted as LABEL, a tab, then the text. */
    val optionsText: String,
    val correctAnswer: String,
    val explanation: String,
    val verified: Boolean,
    val label: String
)

@Entity(
    primaryKeys = ["assessmentId", "questionId"],
    foreignKeys = [ForeignKey(entity = Assessment::class, parentColumns = ["id"], childColumns = ["assessmentId"], onDelete = ForeignKey.CASCADE)]
)
data class AssessmentAnswer(
    val assessmentId: String,
    val questionId: String,
    val answer: String?,
    val score: Double?,
    val secondsSpent: Int,
    val markedForReview: Boolean
)

@Entity(
    foreignKeys = [ForeignKey(entity = Topic::class, parentColumns = ["id"], childColumns = ["topicId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("topicId")]
)
data class RecallEvent(
    @PrimaryKey val id: String,
    val topicId: String,
    val quality: Int,
    val reviewedAt: Long,
    val nextReviewAt: Long
)

@Entity(
    foreignKeys = [ForeignKey(entity = Topic::class, parentColumns = ["id"], childColumns = ["topicId"], onDelete = ForeignKey.CASCADE)]
)
data class TopicMastery(
    @PrimaryKey val topicId: String,
    val estimate: Double?,
    val evidenceCount: Int,
    val lastAssessedAt: Long?,
    val nextRevisionAt: Long?
)

@Entity
data class ConsentRecord(
    @PrimaryKey val id: String,
    val capability: String,
    val choice: String,
    val grantedAt: Long,
    val revokedAt: Long?,
    val version: Int
)

@Entity
data class AuditEvent(
    @PrimaryKey val id: String,
    val eventType: String,
    val entityRef: String,
    val minimalRedactedPayload: String,
    val timestamp: Long
)

/** Stored for a later phase. Phase 1 has no screen for it. */
@Entity
data class LearningResource(
    @PrimaryKey val id: String,
    val provider: String,
    val title: String,
    val topicId: String?,
    val httpsUrl: String,
    val verifiedLinkStatus: String
)

// ---- Added in database version 2 -----------------------------------------------------------------

/** One of exactly 32 fictional classmates. Synthetic data, always labelled as such in the UI. */
@Entity
data class VirtualStudent(
    @PrimaryKey val id: String,
    val displayName: String,
    val avatarId: Int,
    val seed: Long,
    val preparation: Double,
    val consistency: Double,
    val availability: Int,
    val simulatorVersion: Int
)

/** One simulated school day for one classmate. The id is "studentId|day", so replaying a day is a no-op. */
@Entity(
    foreignKeys = [ForeignKey(entity = VirtualStudent::class, parentColumns = ["id"], childColumns = ["studentId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("studentId"), Index("day")]
)
data class VirtualDay(
    @PrimaryKey val id: String,
    val studentId: String,
    val day: String,
    val minutes: Int,
    val attended: Boolean
)

/** A classmate's result for one of the user's assessments, as a fraction from 0 to 1. Never adjusted. */
@Entity(
    foreignKeys = [
        ForeignKey(entity = VirtualStudent::class, parentColumns = ["id"], childColumns = ["studentId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Assessment::class, parentColumns = ["id"], childColumns = ["assessmentId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("studentId"), Index("assessmentId")]
)
data class VirtualExamResult(
    @PrimaryKey val id: String,
    val studentId: String,
    val assessmentId: String,
    val score: Double,
    val seed: Long,
    val simulatorVersion: Int
)

/** A voluntary focus session. The user can always end it at once. */
@Entity(
    foreignKeys = [ForeignKey(entity = StudySession::class, parentColumns = ["id"], childColumns = ["studySessionId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("studySessionId")]
)
data class FocusSession(
    @PrimaryKey val id: String,
    val studySessionId: String?,
    val mode: String,
    val startedAt: Long,
    val endedAt: Long?,
    val overrideUsed: Boolean,
    val status: String
)

@Entity
data class TeacherInteraction(
    @PrimaryKey val id: String,
    val type: String,
    val minimalContextRef: String,
    val message: String,
    val reply: String?,
    val provider: String?,
    val timestamp: Long
)

/** Insert-only. One snapshot per kind and period, never updated. */
@Entity(indices = [Index(value = ["kind", "periodStart"], unique = true)])
data class ReportSnapshot(
    @PrimaryKey val id: String,
    val kind: String,
    val periodStart: String,
    val createdAt: Long,
    val payload: String
)
