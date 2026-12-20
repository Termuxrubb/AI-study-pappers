package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "active_exam")
data class ActiveExamEntity(
    @PrimaryKey val id: String = SINGLETON_ID,
    val attemptId: String,
    val phase: String, // "OMR_EXAM", "NOTEBOOK_SCANNER", "EVALUATION_WAITING"
    val paperJson: String,
    val studentJson: String,
    val savedPdfPath: String?,
    val savedPdfFileName: String,
    val omrAnswersJson: String,
    val omrChangeCountsJson: String,
    val examStartWallTimeMs: Long,
    val examStartElapsedMs: Long,
    val totalPausedDurationMs: Long,
    val isPaused: Boolean,
    val pauseStartWallTimeMs: Long,
    val pauseStartElapsedMs: Long,
    val pausesRemaining: Int,
    val backgroundViolations: Int,
    val selectedTab: Int,
    val scannedPathsJson: String,
    val totalQuestions: Int,
    val pendingAutoSubmit: Boolean,
    val updatedAtMillis: Long
) {
    companion object {
        const val SINGLETON_ID = "current_exam"
        const val PHASE_OMR_EXAM = "OMR_EXAM"
        const val PHASE_NOTEBOOK_SCANNER = "NOTEBOOK_SCANNER"
        const val PHASE_EVALUATION_WAITING = "EVALUATION_WAITING"
    }
}
