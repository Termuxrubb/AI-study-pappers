package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "exam_records")
data class ExamRecordEntity(
    @PrimaryKey val id: String,
    val timestampMillis: Long,
    val formattedDate: String,
    val subject: String,
    val scoredMarks: Double,
    val totalMarks: Double,
    val paperJson: String,
    val studentJson: String,
    val omrJson: String,
    val scannedPathsJson: String,
    val evaluationJson: String,
    val certificateImagePath: String?
)
