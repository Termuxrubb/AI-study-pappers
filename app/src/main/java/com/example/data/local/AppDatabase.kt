package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ExamRecordEntity::class, ActiveExamEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun examRecordDao(): ExamRecordDao
    abstract fun activeExamDao(): ActiveExamDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `active_exam` (
                        `id` TEXT NOT NULL,
                        `attemptId` TEXT NOT NULL,
                        `phase` TEXT NOT NULL,
                        `paperJson` TEXT NOT NULL,
                        `studentJson` TEXT NOT NULL,
                        `savedPdfPath` TEXT,
                        `savedPdfFileName` TEXT NOT NULL,
                        `omrAnswersJson` TEXT NOT NULL,
                        `omrChangeCountsJson` TEXT NOT NULL,
                        `examStartWallTimeMs` INTEGER NOT NULL,
                        `examStartElapsedMs` INTEGER NOT NULL,
                        `totalPausedDurationMs` INTEGER NOT NULL,
                        `isPaused` INTEGER NOT NULL,
                        `pauseStartWallTimeMs` INTEGER NOT NULL,
                        `pauseStartElapsedMs` INTEGER NOT NULL,
                        `pausesRemaining` INTEGER NOT NULL,
                        `backgroundViolations` INTEGER NOT NULL,
                        `selectedTab` INTEGER NOT NULL,
                        `scannedPathsJson` TEXT NOT NULL,
                        `totalQuestions` INTEGER NOT NULL,
                        `pendingAutoSubmit` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "future_drop_local.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(false)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
