package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Distinct full-screen destinations across the Future Drop exam journey.
 */
enum class ExamScreen {
    WELCOME,
    INTRO,
    HOME,
    SETTINGS,
    UPLOAD_PAPER,
    PAPER_VALIDATION,
    STUDENT_DETAILS,
    OMR_EXAM,
    NOTEBOOK_SCANNER,
    EVALUATION_WAITING,
    RESULT,
    CERTIFICATE
}

data class UploadedPaperFile(
    val uriString: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

data class PaperQuestion(
    val number: Int,
    val text: String,
    val type: String, // "MCQ" or "WRITTEN"
    val marks: Int,
    val correctAnswer: String,
    val options: List<String> = emptyList()
)

data class QuestionPaperAnalysis(
    val isQuestionPaper: Boolean,
    val rejectionReason: String = "",
    val subject: String = "",
    val studentClass: String = "",
    val boardOrExam: String = "",
    val language: String = "",
    val totalMarks: Int = 100,
    val totalQuestions: Int = 20,
    val questionTypes: String = "Both",
    val questions: List<PaperQuestion> = emptyList(),
    val answerKeySummary: String = ""
) {
    fun toJsonString(): String {
        val obj = JSONObject()
        obj.put("isQuestionPaper", isQuestionPaper)
        obj.put("rejectionReason", rejectionReason)
        obj.put("subject", subject)
        obj.put("studentClass", studentClass)
        obj.put("boardOrExam", boardOrExam)
        obj.put("language", language)
        obj.put("totalMarks", totalMarks)
        obj.put("totalQuestions", totalQuestions)
        obj.put("questionTypes", questionTypes)
        obj.put("answerKeySummary", answerKeySummary)
        val arr = JSONArray()
        questions.forEach { q ->
            val qObj = JSONObject()
            qObj.put("number", q.number)
            qObj.put("text", q.text)
            qObj.put("type", q.type)
            qObj.put("marks", q.marks)
            qObj.put("correctAnswer", q.correctAnswer)
            val optArr = JSONArray()
            q.options.forEach { optArr.put(it) }
            qObj.put("options", optArr)
            arr.put(qObj)
        }
        obj.put("questions", arr)
        return obj.toString()
    }

    companion object {
        fun fromJsonString(raw: String): QuestionPaperAnalysis {
            val obj = JSONObject(raw)
            val qArr = obj.optJSONArray("questions") ?: JSONArray()
            val questions = (0 until qArr.length()).map { idx ->
                val qObj = qArr.getJSONObject(idx)
                val optArr = qObj.optJSONArray("options") ?: JSONArray()
                val opts = (0 until optArr.length()).map { optArr.getString(it) }
                PaperQuestion(
                    number = qObj.optInt("number", idx + 1),
                    text = qObj.optString("text", ""),
                    type = qObj.optString("type", "MCQ"),
                    marks = qObj.optInt("marks", 1),
                    correctAnswer = qObj.optString("correctAnswer", ""),
                    options = opts
                )
            }
            return QuestionPaperAnalysis(
                isQuestionPaper = obj.optBoolean("isQuestionPaper", false),
                rejectionReason = obj.optString("rejectionReason", ""),
                subject = obj.optString("subject", "General Exam"),
                studentClass = obj.optString("studentClass", ""),
                boardOrExam = obj.optString("boardOrExam", ""),
                language = obj.optString("language", "English"),
                totalMarks = obj.optInt("totalMarks", 100),
                totalQuestions = obj.optInt("totalQuestions", 20).coerceAtLeast(1),
                questionTypes = obj.optString("questionTypes", "Both"),
                questions = questions,
                answerKeySummary = obj.optString("answerKeySummary", "")
            )
        }
    }
}

data class StudentDetails(
    val fullName: String = "",
    val studentClass: String = "",
    val rollNumber: String = "",
    val schoolName: String = "",
    val boardOrMedium: String = ""
) {
    fun isComplete(): Boolean =
        fullName.isNotBlank() &&
            studentClass.isNotBlank() &&
            rollNumber.isNotBlank() &&
            schoolName.isNotBlank() &&
            boardOrMedium.isNotBlank()

    fun toJsonString(): String = JSONObject().apply {
        put("fullName", fullName)
        put("studentClass", studentClass)
        put("rollNumber", rollNumber)
        put("schoolName", schoolName)
        put("boardOrMedium", boardOrMedium)
    }.toString()

    companion object {
        fun fromJsonString(raw: String): StudentDetails {
            val obj = JSONObject(raw)
            return StudentDetails(
                fullName = obj.optString("fullName", ""),
                studentClass = obj.optString("studentClass", ""),
                rollNumber = obj.optString("rollNumber", ""),
                schoolName = obj.optString("schoolName", ""),
                boardOrMedium = obj.optString("boardOrMedium", "")
            )
        }
    }
}

data class ScannedPage(
    val id: String = UUID.randomUUID().toString(),
    val pageNumber: Int,
    val filePath: String,
    val sharpnessScore: Double
)

data class ExamMistake(
    val questionNumber: String,
    val studentAnswer: String,
    val correctAnswer: String,
    val explanation: String,
    val marksLost: Double
)

data class TopicPerformance(
    val topic: String,
    val status: String, // "Strong", "Needs Practice", "Weak"
    val scorePercent: Int,
    val note: String
)

data class EvaluationResult(
    val totalMarks: Double,
    val scoredMarks: Double,
    val marksLost: Double,
    val summary: String,
    val mistakes: List<ExamMistake>,
    val goodAnswers: List<String>,
    val topicPerformance: List<TopicPerformance>
) {
    val percentage: Int
        get() = if (totalMarks > 0) ((scoredMarks / totalMarks) * 100.0).toInt().coerceIn(0, 100) else 0

    fun toJsonString(): String {
        val obj = JSONObject()
        obj.put("totalMarks", totalMarks)
        obj.put("scoredMarks", scoredMarks)
        obj.put("marksLost", marksLost)
        obj.put("summary", summary)

        val mistakesArr = JSONArray()
        mistakes.forEach { m ->
            mistakesArr.put(JSONObject().apply {
                put("questionNumber", m.questionNumber)
                put("studentAnswer", m.studentAnswer)
                put("correctAnswer", m.correctAnswer)
                put("explanation", m.explanation)
                put("marksLost", m.marksLost)
            })
        }
        obj.put("mistakes", mistakesArr)

        val goodArr = JSONArray()
        goodAnswers.forEach { goodArr.put(it) }
        obj.put("goodAnswers", goodArr)

        val topicArr = JSONArray()
        topicPerformance.forEach { t ->
            topicArr.put(JSONObject().apply {
                put("topic", t.topic)
                put("status", t.status)
                put("scorePercent", t.scorePercent)
                put("note", t.note)
            })
        }
        obj.put("topicPerformance", topicArr)
        return obj.toString()
    }

    companion object {
        fun fromJsonString(raw: String): EvaluationResult {
            val obj = JSONObject(raw)
            val mistakesArr = obj.optJSONArray("mistakes") ?: JSONArray()
            val mistakes = (0 until mistakesArr.length()).map { i ->
                val m = mistakesArr.getJSONObject(i)
                ExamMistake(
                    questionNumber = m.optString("questionNumber", "${i + 1}"),
                    studentAnswer = m.optString("studentAnswer", "Not attempted"),
                    correctAnswer = m.optString("correctAnswer", ""),
                    explanation = m.optString("explanation", ""),
                    marksLost = m.optDouble("marksLost", 0.0)
                )
            }
            val goodArr = obj.optJSONArray("goodAnswers") ?: JSONArray()
            val goodAnswers = (0 until goodArr.length()).map { goodArr.getString(it) }
            val topicArr = obj.optJSONArray("topicPerformance") ?: JSONArray()
            val topics = (0 until topicArr.length()).map { i ->
                val t = topicArr.getJSONObject(i)
                TopicPerformance(
                    topic = t.optString("topic", "General"),
                    status = t.optString("status", "Average"),
                    scorePercent = t.optInt("scorePercent", 0).coerceIn(0, 100),
                    note = t.optString("note", "")
                )
            }
            return EvaluationResult(
                totalMarks = obj.optDouble("totalMarks", 100.0),
                scoredMarks = obj.optDouble("scoredMarks", 0.0),
                marksLost = obj.optDouble("marksLost", 0.0),
                summary = obj.optString("summary", ""),
                mistakes = mistakes,
                goodAnswers = goodAnswers,
                topicPerformance = topics
            )
        }
    }
}

data class ExamAttemptRecord(
    val id: String,
    val timestampMillis: Long,
    val formattedDate: String,
    val paperAnalysis: QuestionPaperAnalysis,
    val studentDetails: StudentDetails,
    val omrAnswers: Map<Int, String>,
    val scannedPagePaths: List<String>,
    val evaluationResult: EvaluationResult,
    val certificateImagePath: String?
)

fun omrMapToJson(answers: Map<Int, String>): String {
    val obj = JSONObject()
    answers.toSortedMap().forEach { (q, opt) -> obj.put(q.toString(), opt) }
    return obj.toString()
}

fun omrMapFromJson(raw: String): Map<Int, String> {
    if (raw.isBlank()) return emptyMap()
    val obj = JSONObject(raw)
    val result = mutableMapOf<Int, String>()
    val keys = obj.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        key.toIntOrNull()?.let { result[it] = obj.optString(key, "") }
    }
    return result
}

fun omrIntMapToJson(counts: Map<Int, Int>): String {
    val obj = JSONObject()
    counts.toSortedMap().forEach { (q, count) -> obj.put(q.toString(), count) }
    return obj.toString()
}

fun omrIntMapFromJson(raw: String): Map<Int, Int> {
    if (raw.isBlank()) return emptyMap()
    val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
    val result = mutableMapOf<Int, Int>()
    val keys = obj.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        key.toIntOrNull()?.let { result[it] = obj.optInt(key, 0) }
    }
    return result
}

fun pathsListToJson(paths: List<String>): String {
    val arr = JSONArray()
    paths.forEach { arr.put(it) }
    return arr.toString()
}

fun pathsListFromJson(raw: String): List<String> {
    if (raw.isBlank()) return emptyList()
    val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
    return (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
}

fun formatMarks(value: Double): String {
    return if (value % 1.0 == 0.0) value.toInt().toString() else String.format("%.1f", value)
}
