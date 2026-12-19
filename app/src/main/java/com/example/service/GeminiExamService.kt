package com.example.service

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.example.AppConfig
import com.example.data.EvaluationResult
import com.example.data.ExamMistake
import com.example.data.PaperQuestion
import com.example.data.QuestionPaperAnalysis
import com.example.data.StudentDetails
import com.example.data.TopicPerformance
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "GeminiExamService"

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class FriendlyAiException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Central queued Gemini service powered by Firebase AI Logic.
 * Enforces a minimum 2-second interval between requests, exponential backoff on 429s,
 * strict JSON schemas, streaming collection, and split-timeout failover.
 */
class GeminiExamService {
    private val queueMutex = Mutex()
    private var lastRequestTimestampMs = 0L

    // Schemas defined with Schema.obj(...) as required by the Kotlin SDK
    private val paperAnalysisSchema = Schema.obj(
        properties = mapOf(
            "isQuestionPaper" to Schema.boolean(description = "True only if the document is an exam question paper, model paper, sample paper, or MCQ test in any language."),
            "rejectionReason" to Schema.string(description = "If rejected, brief friendly reason why this is not a question paper."),
            "subject" to Schema.string(description = "Detected subject name in English."),
            "studentClass" to Schema.string(description = "Detected class/grade if visible, else empty string."),
            "boardOrExam" to Schema.string(description = "Detected board or exam name such as CBSE, UP Board, MH Board, NEET, JEE, or empty."),
            "language" to Schema.string(description = "Detected language of the paper."),
            "totalMarks" to Schema.integer(description = "Total marks of the paper. Default 100 if unclear."),
            "totalQuestions" to Schema.integer(description = "Total number of questions detected. Default 20 if unclear."),
            "questionTypes" to Schema.string(description = "One of: MCQ, Written, or Both."),
            "answerKeySummary" to Schema.string(description = "Concise summary of the generated answer key."),
            "questions" to Schema.array(
                description = "Extracted questions with AI-generated correct answers.",
                items = Schema.obj(
                    properties = mapOf(
                        "number" to Schema.integer(),
                        "text" to Schema.string(),
                        "type" to Schema.string(description = "MCQ or WRITTEN"),
                        "marks" to Schema.integer(),
                        "correctAnswer" to Schema.string(description = "For MCQ use A, B, C, or D plus brief value; for written give key points."),
                        "options" to Schema.array(items = Schema.string())
                    )
                )
            )
        ),
        optionalProperties = listOf("rejectionReason", "studentClass", "boardOrExam", "answerKeySummary")
    )

    private val scanCheckSchema = Schema.obj(
        properties = mapOf(
            "isClearNotebookPage" to Schema.boolean(description = "True only if frame shows a clear, readable, fully visible handwritten notebook or answer sheet page."),
            "feedback" to Schema.string(description = "Short 3-6 word guidance for the student camera overlay.")
        )
    )

    private val evaluationSchema = Schema.obj(
        properties = mapOf(
            "totalMarks" to Schema.double(description = "Total marks from the paper."),
            "scoredMarks" to Schema.double(description = "Marks earned by the student across OMR and written answers."),
            "marksLost" to Schema.double(description = "Total marks lost."),
            "summary" to Schema.string(description = "Concise encouraging examiner summary in 1-2 sentences."),
            "mistakes" to Schema.array(
                description = "List of incorrect, incomplete, or skipped answers.",
                items = Schema.obj(
                    properties = mapOf(
                        "questionNumber" to Schema.string(),
                        "studentAnswer" to Schema.string(),
                        "correctAnswer" to Schema.string(),
                        "explanation" to Schema.string(),
                        "marksLost" to Schema.double()
                    )
                )
            ),
            "goodAnswers" to Schema.array(
                description = "Short bullet highlights of strong answers.",
                items = Schema.string()
            ),
            "topicPerformance" to Schema.array(
                description = "Topic-wise breakdown of strengths and weaknesses.",
                items = Schema.obj(
                    properties = mapOf(
                        "topic" to Schema.string(),
                        "status" to Schema.string(description = "Strong, Needs Practice, or Weak"),
                        "scorePercent" to Schema.integer(description = "0 to 100"),
                        "note" to Schema.string()
                    )
                )
            )
        )
    )

    private fun createStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        maxTokens: Int
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = maxTokens
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val primaryPaperModel by lazy {
        createStructuredModel(AppConfig.GEMINI_PRIMARY_MODEL, ThinkingLevel.LOW, paperAnalysisSchema, 8192)
    }
    private val fallbackPaperModel by lazy {
        createStructuredModel(AppConfig.GEMINI_FALLBACK_MODEL, ThinkingLevel.MINIMAL, paperAnalysisSchema, 8192)
    }

    private val primaryScanModel by lazy {
        createStructuredModel(AppConfig.GEMINI_PRIMARY_MODEL, ThinkingLevel.LOW, scanCheckSchema, 1024)
    }
    private val fallbackScanModel by lazy {
        createStructuredModel(AppConfig.GEMINI_FALLBACK_MODEL, ThinkingLevel.MINIMAL, scanCheckSchema, 1024)
    }

    private val primaryEvalModel by lazy {
        createStructuredModel(AppConfig.GEMINI_PRIMARY_MODEL, ThinkingLevel.LOW, evaluationSchema, 8192)
    }
    private val fallbackEvalModel by lazy {
        createStructuredModel(AppConfig.GEMINI_FALLBACK_MODEL, ThinkingLevel.MINIMAL, evaluationSchema, 8192)
    }

    /**
     * Serializes requests and guarantees at least 2 seconds between consecutive API calls.
     */
    private suspend fun <T> enqueueRateLimited(block: suspend () -> T): T {
        return queueMutex.withLock {
            val now = SystemClock.elapsedRealtime()
            val elapsed = now - lastRequestTimestampMs
            if (lastRequestTimestampMs > 0 && elapsed < AppConfig.MIN_AI_REQUEST_INTERVAL_MS) {
                delay(AppConfig.MIN_AI_REQUEST_INTERVAL_MS - elapsed)
            }
            try {
                block()
            } finally {
                lastRequestTimestampMs = SystemClock.elapsedRealtime()
            }
        }
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { it in message }
        }
        return false
    }

    private fun isRateLimitError(e: Exception): Boolean {
        if (e is QuotaExceededException) return true
        val msg = e.message.orEmpty().lowercase()
        return "429" in msg || "quota" in msg || "rate limit" in msg || "resource_exhausted" in msg
    }

    private suspend fun streamJsonWithFailover(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        promptContent: Content
    ): String {
        return enqueueRateLimited {
            var attempt = 0
            while (true) {
                try {
                    return@enqueueRateLimited runWithFallback(primary, fallback) { model ->
                        val buffer = StringBuilder()
                        model.generateContentStream(promptContent).collect { chunk ->
                            chunk.text?.let { buffer.append(it) }
                        }
                        buffer.toString()
                    }
                } catch (e: TimeoutCancellationException) {
                    Log.e(TAG, "AI request timed out after fallback", e)
                    throw FriendlyAiException("AI took too long to respond. Please retry.", e)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (isRateLimitError(e) && attempt < AppConfig.MAX_RATE_LIMIT_RETRIES) {
                        attempt++
                        val backoffMs = 2_500L * attempt
                        Log.w(TAG, "Rate limit hit, retrying in ${backoffMs}ms (attempt $attempt)", e)
                        delay(backoffMs)
                        continue
                    }
                    Log.e(TAG, "AI generation failed", e)
                    val friendly = when {
                        isRateLimitError(e) -> "AI is busy right now (rate limit reached). Please wait a few seconds and tap Retry."
                        e.message.orEmpty().contains("app check", ignoreCase = true) ->
                            "Security attestation failed. Please relaunch the app and try again."
                        else -> e.localizedMessage ?: "AI service encountered an error. Please retry."
                    }
                    throw FriendlyAiException(friendly, e)
                }
            }
            @Suppress("UNREACHABLE_CODE")
            ""
        }
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(AppConfig.PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to ${AppConfig.GEMINI_FALLBACK_MODEL}", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back to ${AppConfig.GEMINI_FALLBACK_MODEL}", e)
        }
        return withTimeout(AppConfig.FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun validateAndExtractPaper(
        fileBytes: ByteArray,
        mimeType: String,
        fileName: String
    ): QuestionPaperAnalysis {
        val instruction = """
            Is this document an exam question paper (previous year paper, model paper, sample paper, MCQ test, any class or board such as NEET, JEE, UP Board, MH Board, CBSE, in any language such as English, Hindi, Marathi, Japanese, etc.)?
            Reply ONLY using the JSON schema.
            If it is NOT a question paper (e.g., selfie, receipt, blank page, random photo, meme, textbook cover only), set isQuestionPaper=false and provide a clear rejectionReason.
            If it IS a question paper, set isQuestionPaper=true and extract:
            - subject, studentClass (empty if not visible), boardOrExam (empty if not visible), language
            - totalMarks (from the paper; default 100 if missing)
            - totalQuestions (exact number of questions; default 20 if unclear)
            - questionTypes ("MCQ", "Written", or "Both")
            - questions: list up to 40 key questions with number, concise text, type ("MCQ" or "WRITTEN"), marks, options (if MCQ), and the CORRECT answer you solve accurately yourself.
            - answerKeySummary: brief summary like "Q1:B, Q2:D, ...".
            File name hint: $fileName
        """.trimIndent()

        val prompt = content {
            inlineData(fileBytes, mimeType)
            text(instruction)
        }

        val jsonText = streamJsonWithFailover(primaryPaperModel, fallbackPaperModel, prompt)
        if (jsonText.isBlank()) {
            throw FriendlyAiException("AI returned an empty response while checking your paper. Please retry.")
        }

        return try {
            val obj = JSONObject(jsonText)
            val isPaper = obj.optBoolean("isQuestionPaper", false)
            val qArr = obj.optJSONArray("questions") ?: JSONArray()
            val questions = (0 until qArr.length()).map { i ->
                val q = qArr.getJSONObject(i)
                val optArr = q.optJSONArray("options") ?: JSONArray()
                val options = (0 until optArr.length()).map { optArr.getString(it) }
                PaperQuestion(
                    number = q.optInt("number", i + 1),
                    text = q.optString("text", "Question ${i + 1}"),
                    type = q.optString("type", "MCQ").uppercase(),
                    marks = q.optInt("marks", 1).coerceAtLeast(1),
                    correctAnswer = q.optString("correctAnswer", ""),
                    options = options
                )
            }
            val detectedCount = obj.optInt("totalQuestions", AppConfig.DEFAULT_QUESTION_COUNT)
                .takeIf { it > 0 } ?: AppConfig.DEFAULT_QUESTION_COUNT
            QuestionPaperAnalysis(
                isQuestionPaper = isPaper,
                rejectionReason = obj.optString("rejectionReason", "Uploaded file is not a valid exam question paper."),
                subject = obj.optString("subject", "General Exam").ifBlank { "General Exam" },
                studentClass = obj.optString("studentClass", ""),
                boardOrExam = obj.optString("boardOrExam", ""),
                language = obj.optString("language", "English").ifBlank { "English" },
                totalMarks = obj.optInt("totalMarks", 100).coerceAtLeast(1),
                totalQuestions = detectedCount.coerceIn(1, 200),
                questionTypes = obj.optString("questionTypes", "Both").ifBlank { "Both" },
                questions = questions,
                answerKeySummary = obj.optString("answerKeySummary", "")
            )
        } catch (e: Exception) {
            Log.e(TAG, "Invalid JSON from paper validation: $jsonText", e)
            throw FriendlyAiException("AI returned unreadable data while checking the paper. Please retry.", e)
        }
    }

    suspend fun verifyNotebookPage(frameBitmap: Bitmap): Pair<Boolean, String> {
        val prompt = content {
            image(frameBitmap)
            text(
                "Inspect this camera frame. Is it a clear, sharp, well-lit, fully visible handwritten notebook or answer sheet page with legible writing? " +
                    "Return strict JSON with isClearNotebookPage (boolean) and short feedback (max 6 words)."
            )
        }

        val jsonText = streamJsonWithFailover(primaryScanModel, fallbackScanModel, prompt)
        return try {
            val obj = JSONObject(jsonText)
            val ok = obj.optBoolean("isClearNotebookPage", false)
            val feedback = obj.optString("feedback", if (ok) "Clear page detected" else "Hold steady and align page")
            ok to feedback
        } catch (e: Exception) {
            Log.e(TAG, "Invalid JSON from scan check: $jsonText", e)
            false to "Please steady camera and retry"
        }
    }

    suspend fun evaluateExam(
        paper: QuestionPaperAnalysis,
        omrAnswers: Map<Int, String>,
        student: StudentDetails,
        scannedBitmaps: List<Bitmap>
    ): EvaluationResult {
        val omrText = if (omrAnswers.isEmpty()) {
            "No OMR bubbles were marked."
        } else {
            omrAnswers.toSortedMap().entries.joinToString(", ") { (q, a) -> "Q$q: $a" }
        }

        val paperContext = buildString {
            appendLine("Subject: ${paper.subject}")
            appendLine("Class: ${student.studentClass} (Paper class: ${paper.studentClass})")
            appendLine("Board/Medium: ${student.boardOrMedium} (${paper.boardOrExam})")
            appendLine("Language: ${paper.language}")
            appendLine("Total Marks: ${paper.totalMarks}")
            appendLine("Total Questions: ${paper.totalQuestions}")
            appendLine("Question Types: ${paper.questionTypes}")
            appendLine("Answer Key Summary: ${paper.answerKeySummary}")
            appendLine("Extracted Questions & Answer Key:")
            paper.questions.forEach { q ->
                appendLine("Q${q.number} [${q.type}, ${q.marks}m]: ${q.text} | Correct: ${q.correctAnswer}")
            }
            appendLine()
            appendLine("Student OMR Marked Answers: $omrText")
            appendLine("Number of handwritten notebook answer sheet images attached: ${scannedBitmaps.size}")
        }

        val instruction = """
            You are a strict yet fair senior board examiner for Future Drop institute.
            Check the student's OMR answers against the answer key AND carefully read every attached handwritten notebook page image (in any language) to evaluate written answers.
            Return ONLY JSON matching the schema:
            - totalMarks: must match ${paper.totalMarks}
            - scoredMarks: accurate total score (OMR + written), between 0 and totalMarks
            - marksLost: totalMarks - scoredMarks
            - summary: 1-2 sentence constructive feedback
            - mistakes: every incorrect, incomplete, or unattempted question with questionNumber, what the student wrote/bubbled (studentAnswer), correctAnswer, short clear explanation, and marksLost
            - goodAnswers: concise praise notes for well-answered questions
            - topicPerformance: 2 to 5 topic rows with status ("Strong", "Needs Practice", or "Weak"), scorePercent (0-100), and brief note.
        """.trimIndent()

        val prompt = content {
            text(paperContext)
            scannedBitmaps.forEachIndexed { idx, bmp ->
                text("Notebook Page ${idx + 1}:")
                image(bmp)
            }
            text(instruction)
        }

        val jsonText = streamJsonWithFailover(primaryEvalModel, fallbackEvalModel, prompt)
        if (jsonText.isBlank()) {
            throw FriendlyAiException("AI returned an empty evaluation. Please retry.")
        }

        return try {
            val obj = JSONObject(jsonText)
            val totalMarks = obj.optDouble("totalMarks", paper.totalMarks.toDouble()).coerceAtLeast(1.0)
            val scoredMarks = obj.optDouble("scoredMarks", 0.0).coerceIn(0.0, totalMarks)
            val marksLost = obj.optDouble("marksLost", (totalMarks - scoredMarks).coerceAtLeast(0.0))
                .coerceAtLeast(0.0)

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
                    status = t.optString("status", "Needs Practice"),
                    scorePercent = t.optInt("scorePercent", 0).coerceIn(0, 100),
                    note = t.optString("note", "")
                )
            }

            EvaluationResult(
                totalMarks = totalMarks,
                scoredMarks = scoredMarks,
                marksLost = marksLost,
                summary = obj.optString("summary", "Evaluation complete."),
                mistakes = mistakes,
                goodAnswers = goodAnswers,
                topicPerformance = topics
            )
        } catch (e: Exception) {
            Log.e(TAG, "Invalid JSON from evaluation: $jsonText", e)
            throw FriendlyAiException("AI returned unreadable evaluation data. Please retry.", e)
        }
    }
}
