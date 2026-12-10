package com.classroom32.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Profile::class, ExamGoal::class, Subject::class, Topic::class, TopicPrerequisite::class,
        Commitment::class, AvailabilitySlot::class, Task::class, StudySession::class,
        Question::class, QuestionOption::class, Assessment::class, AssessmentQuestionSnapshot::class,
        AssessmentAnswer::class, RecallEvent::class, TopicMastery::class, ConsentRecord::class,
        AuditEvent::class, LearningResource::class, ReportSnapshot::class,
        VirtualStudent::class, VirtualDay::class, VirtualExamResult::class, FocusSession::class, TeacherInteraction::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        /** Adds the school tables. Existing study data is kept untouched. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `VirtualStudent` (`id` TEXT NOT NULL, `displayName` TEXT NOT NULL, " +
                        "`avatarId` INTEGER NOT NULL, `seed` INTEGER NOT NULL, `preparation` REAL NOT NULL, " +
                        "`consistency` REAL NOT NULL, `availability` INTEGER NOT NULL, `simulatorVersion` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `VirtualDay` (`id` TEXT NOT NULL, `studentId` TEXT NOT NULL, `day` TEXT NOT NULL, " +
                        "`minutes` INTEGER NOT NULL, `attended` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`studentId`) REFERENCES `VirtualStudent`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_VirtualDay_studentId` ON `VirtualDay` (`studentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_VirtualDay_day` ON `VirtualDay` (`day`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `VirtualExamResult` (`id` TEXT NOT NULL, `studentId` TEXT NOT NULL, " +
                        "`assessmentId` TEXT NOT NULL, `score` REAL NOT NULL, `seed` INTEGER NOT NULL, " +
                        "`simulatorVersion` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`studentId`) REFERENCES `VirtualStudent`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`assessmentId`) REFERENCES `Assessment`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_VirtualExamResult_studentId` ON `VirtualExamResult` (`studentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_VirtualExamResult_assessmentId` ON `VirtualExamResult` (`assessmentId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `FocusSession` (`id` TEXT NOT NULL, `studySessionId` TEXT, `mode` TEXT NOT NULL, " +
                        "`startedAt` INTEGER NOT NULL, `endedAt` INTEGER, `overrideUsed` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                        "PRIMARY KEY(`id`), FOREIGN KEY(`studySessionId`) REFERENCES `StudySession`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_FocusSession_studySessionId` ON `FocusSession` (`studySessionId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `TeacherInteraction` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                        "`minimalContextRef` TEXT NOT NULL, `message` TEXT NOT NULL, `reply` TEXT, `provider` TEXT, " +
                        "`timestamp` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }

        /**
         * No destructive fallback on purpose. If a migration is missing or fails, Room throws
         * and the app shows an error instead of silently erasing the user's data.
         */
        fun build(ctx: Context): AppDatabase =
            Room.databaseBuilder(ctx.applicationContext, AppDatabase::class.java, "classroom32.db")
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
