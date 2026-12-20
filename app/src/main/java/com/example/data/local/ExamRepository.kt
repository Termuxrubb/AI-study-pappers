package com.example.data.local

import android.content.Context
import com.example.data.EvaluationResult
import com.example.data.ExamAttemptRecord
import com.example.data.QuestionPaperAnalysis
import com.example.data.StudentDetails
import com.example.data.omrMapFromJson
import com.example.data.omrMapToJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray

class ExamRepository(
    context: Context,
    private val dao: ExamRecordDao,
    private val activeExamDao: ActiveExamDao? = null
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val historyFlow: Flow<List<ExamAttemptRecord>> = dao.observeAll().map { entities ->
        entities.mapNotNull { runCatching { it.toDomain() }.getOrNull() }
    }

    fun hasSeenIntro(): Boolean = prefs.getBoolean(KEY_INTRO_SEEN, false)

    fun markIntroSeen() {
        prefs.edit().putBoolean(KEY_INTRO_SEEN, true).apply()
    }

    suspend fun saveAttempt(record: ExamAttemptRecord) {
        val pathsArray = JSONArray().apply {
            record.scannedPagePaths.forEach { put(it) }
        }
        val entity = ExamRecordEntity(
            id = record.id,
            timestampMillis = record.timestampMillis,
            formattedDate = record.formattedDate,
            subject = record.paperAnalysis.subject,
            scoredMarks = record.evaluationResult.scoredMarks,
            totalMarks = record.evaluationResult.totalMarks,
            paperJson = record.paperAnalysis.toJsonString(),
            studentJson = record.studentDetails.toJsonString(),
            omrJson = omrMapToJson(record.omrAnswers),
            scannedPathsJson = pathsArray.toString(),
            evaluationJson = record.evaluationResult.toJsonString(),
            certificateImagePath = record.certificateImagePath
        )
        dao.insertOrUpdate(entity)
    }

    suspend fun updateCertificatePath(recordId: String, path: String) {
        dao.updateCertificatePath(recordId, path)
    }

    suspend fun deleteAttempt(recordId: String) {
        dao.deleteById(recordId)
    }

    suspend fun saveActiveExam(exam: ActiveExamEntity) {
        activeExamDao?.upsert(exam)
    }

    suspend fun getActiveExam(): ActiveExamEntity? {
        return activeExamDao?.getActiveExam()
    }

    suspend fun clearActiveExam() {
        activeExamDao?.clear()
    }

    fun saveLockedOmrSnapshot(recordId: String, answers: Map<Int, String>) {
        prefs.edit()
            .putString(KEY_LAST_LOCKED_OMR_ID, recordId)
            .putString(KEY_LAST_LOCKED_OMR_JSON, omrMapToJson(answers))
            .apply()
    }

    private fun ExamRecordEntity.toDomain(): ExamAttemptRecord {
        val arr = runCatching { JSONArray(scannedPathsJson) }.getOrDefault(JSONArray())
        val paths = (0 until arr.length()).map { arr.getString(it) }
        return ExamAttemptRecord(
            id = id,
            timestampMillis = timestampMillis,
            formattedDate = formattedDate,
            paperAnalysis = QuestionPaperAnalysis.fromJsonString(paperJson),
            studentDetails = StudentDetails.fromJsonString(studentJson),
            omrAnswers = omrMapFromJson(omrJson),
            scannedPagePaths = paths,
            evaluationResult = EvaluationResult.fromJsonString(evaluationJson),
            certificateImagePath = certificateImagePath
        )
    }

    companion object {
        private const val PREFS_NAME = "future_drop_prefs"
        private const val KEY_INTRO_SEEN = "intro_seen"
        private const val KEY_LAST_LOCKED_OMR_ID = "locked_omr_id"
        private const val KEY_LAST_LOCKED_OMR_JSON = "locked_omr_json"
    }
}
