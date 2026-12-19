package com.example.service

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.example.AppConfig
import com.example.data.EvaluationResult
import com.example.data.ExamMistake
import com.example.data.PaperQuestion
import com.example.data.QuestionPaperAnalysis
import com.example.data.StudentDetails
import com.example.data.TopicPerformance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

private const val TAG = "GeminiExamService"

class FriendlyAiException(message: String, cause: Throwable? = null) : Exception(message, cause)

class GeminiExamService(private val apiKeyProvider: () -> String) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val queueMutex = Mutex()
    private var lastRequestTimestampMs = 0L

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

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val outputStream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, outputStream)
        return Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
    }

    private suspend fun callGeminiRest(modelName: String, jsonBody: JSONObject): String {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isBlank()) {
            throw FriendlyAiException("Gemini API key is missing. Please configure your free API key in Settings.")
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey"
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val requestBody = jsonBody.toString().toRequestBody(mediaType)

        val request = Request.Builder()
            .url(url)
            .post(requestBody)
            .build()

        return withContext(Dispatchers.IO) {
            var attempt = 0
            while (true) {
                try {
                    client.newCall(request).execute().use { response ->
                        val responseBodyString = response.body?.string().orEmpty()
                        if (response.isSuccessful) {
                            val jsonResponse = JSONObject(responseBodyString)
                            val candidates = jsonResponse.optJSONArray("candidates")
                            if (candidates != null && candidates.length() > 0) {
                                val candidate = candidates.getJSONObject(0)
                                val content = candidate.optJSONObject("content")
                                val parts = content?.optJSONArray("parts")
                                if (parts != null && parts.length() > 0) {
                                    return@withContext parts.getJSONObject(0).optString("text", "")
                                }
                            }
                            throw FriendlyAiException("Empty response received from Gemini API.")
                        } else {
                            val code = response.code
                            if ((code == 429 || code == 503 || code == 504) && attempt < AppConfig.MAX_RATE_LIMIT_RETRIES) {
                                attempt++
                                val backoff = 2_500L * attempt
                                Log.w(TAG, "Transient error $code, retrying in ${backoff}ms (attempt $attempt)")
                                delay(backoff)
                                continue
                            }
                            val errorMsg = try {
                                JSONObject(responseBodyString).optJSONObject("error")?.optString("message")
                            } catch (_: Exception) {
                                null
                            } ?: responseBodyString

                            if (code == 400 || code == 401 || code == 403) {
                                throw FriendlyAiException("Invalid or unauthorized API key / request (HTTP $code). Please check your API key in Settings.")
                            }
                            if (code == 429) {
                                throw FriendlyAiException("Rate limit or quota reached (HTTP 429). Please wait a moment and retry.")
                            }
                            throw FriendlyAiException("AI error (HTTP $code): $errorMsg")
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: FriendlyAiException) {
                    throw e
                } catch (e: Exception) {
                    if (attempt < AppConfig.MAX_RATE_LIMIT_RETRIES) {
                        attempt++
                        delay(2_000L * attempt)
                        continue
                    }
                    throw FriendlyAiException("Network error contacting Gemini API: ${e.localizedMessage}", e)
                }
            }
            ""
        }
    }

    private suspend fun requestWithFailover(buildJson: (String) -> JSONObject): String {
        return enqueueRateLimited {
            try {
                callGeminiRest(AppConfig.GEMINI_PRIMARY_MODEL, buildJson(AppConfig.GEMINI_PRIMARY_MODEL))
            } catch (e: Exception) {
                if (e is FriendlyAiException && (e.message?.contains("API key") == true || e.message?.contains("HTTP 400") == true || e.message?.contains("HTTP 401") == true || e.message?.contains("HTTP 403") == true)) {
                    throw e
                }
                Log.w(TAG, "Primary model ${AppConfig.GEMINI_PRIMARY_MODEL} failed, falling back to ${AppConfig.GEMINI_FALLBACK_MODEL}", e)
                callGeminiRest(AppConfig.GEMINI_FALLBACK_MODEL, buildJson(AppConfig.GEMINI_FALLBACK_MODEL))
            }
        }
    }

    suspend fun testApiKey(apiKey: String): Result<Unit> {
        return withContext(Dispatchers.IO) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/${AppConfig.GEMINI_PRIMARY_MODEL}:generateContent?key=$apiKey"
                val json = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", "Say 'OK' in strict JSON format like {\"status\":\"ok\"}")))
                    }))
                    put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
                }
                val req = Request.Builder().url(url).post(json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        Result.success(Unit)
                    } else {
                        val body = resp.body?.string().orEmpty()
                        Result.failure(Exception("HTTP ${resp.code}: $body"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun validateAndExtractPaper(
        fileBytes: ByteArray,
        mimeType: String,
        fileName: String
    ): QuestionPaperAnalysis {
        val base64Data = Base64.encodeToString(fileBytes, Base64.NO_WRAP)
        val instruction = """
            You are an expert AI exam parser. Inspect this document (question paper, sample paper, test).
            Return STRICT JSON only (no markdown, no backticks) matching this exact schema:
            {
              "isQuestionPaper": boolean,
              "rejectionReason": string,
              "subject": string,
              "studentClass": string,
              "boardOrExam": string,
              "language": string,
              "totalMarks": integer,
              "totalQuestions": integer,
              "questionTypes": "MCQ" or "Written" or "Both",
              "answerKeySummary": string,
              "questions": [
                {
                  "number": integer,
                  "text": string,
                  "type": "MCQ" or "WRITTEN",
                  "marks": integer,
                  "correctAnswer": string,
                  "options": [string]
                }
              ]
            }
            File name: $fileName
        """.trimIndent()

        val jsonText = requestWithFailover { model ->
            JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("inline_data", JSONObject().apply {
                                put("mime_type", mimeType)
                                put("data", base64Data)
                            })
                        })
                        put(JSONObject().put("text", instruction))
                    })
                }))
                put("generationConfig", JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("maxOutputTokens", 8192)
                })
            }
        }

        val cleanedJson = jsonText.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        try {
            val obj = JSONObject(cleanedJson)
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
            return QuestionPaperAnalysis(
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
            Log.e(TAG, "Failed to parse paper analysis JSON: $cleanedJson", e)
            throw FriendlyAiException("AI returned unreadable paper analysis data. Please retry.", e)
        }
    }

    suspend fun verifyNotebookPage(frameBitmap: Bitmap): Pair<Boolean, String> {
        val base64Img = bitmapToBase64(frameBitmap)
        val instruction = """
            Inspect this camera frame. Is it a clear, sharp, well-lit handwritten notebook page?
            Return STRICT JSON only:
            {
              "isClearNotebookPage": boolean,
              "feedback": string
            }
        """.trimIndent()

        val jsonText = requestWithFailover { model ->
            JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("inline_data", JSONObject().apply {
                                put("mime_type", "image/jpeg")
                                put("data", base64Img)
                            })
                        })
                        put(JSONObject().put("text", instruction))
                    })
                }))
                put("generationConfig", JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("maxOutputTokens", 1024)
                })
            }
        }

        val cleaned = jsonText.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return try {
            val obj = JSONObject(cleaned)
            val ok = obj.optBoolean("isClearNotebookPage", false)
            val feedback = obj.optString("feedback", if (ok) "Clear page detected" else "Hold steady and align page")
            ok to feedback
        } catch (e: Exception) {
            false to "Please steady camera and retry"
        }
    }

    suspend fun evaluateExam(
        paper: QuestionPaperAnalysis,
        omrAnswers: Map<Int, String>,
        student: StudentDetails,
        scannedBitmaps: List<Bitmap>
    ): EvaluationResult {
        val omrText = if (omrAnswers.isEmpty()) "No OMR bubbles marked." else omrAnswers.toSortedMap().entries.joinToString(", ") { (q, a) -> "Q$q: $a" }
        val paperContext = buildString {
            appendLine("Subject: ${paper.subject}")
            appendLine("Class: ${student.studentClass}")
            appendLine("Board/Medium: ${student.boardOrMedium}")
            appendLine("Total Marks: ${paper.totalMarks}")
            appendLine("Answer Key Summary: ${paper.answerKeySummary}")
            paper.questions.forEach { q ->
                appendLine("Q${q.number} [${q.type}, ${q.marks}m]: ${q.text} | Correct: ${q.correctAnswer}")
            }
            appendLine("Student OMR Answers: $omrText")
        }

        val instruction = """
            Evaluate student exam performance based on OMR answers and attached handwritten notebook pages.
            Return STRICT JSON only:
            {
              "totalMarks": number,
              "scoredMarks": number,
              "marksLost": number,
              "summary": string,
              "mistakes": [
                {
                  "questionNumber": string,
                  "studentAnswer": string,
                  "correctAnswer": string,
                  "explanation": string,
                  "marksLost": number
                }
              ],
              "goodAnswers": [string],
              "topicPerformance": [
                {
                  "topic": string,
                  "status": "Strong" or "Needs Practice" or "Weak",
                  "scorePercent": integer,
                  "note": string
                }
              ]
            }
        """.trimIndent()

        val jsonText = requestWithFailover { model ->
            JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", paperContext))
                        scannedBitmaps.forEach { bmp ->
                            put(JSONObject().apply {
                                put("inline_data", JSONObject().apply {
                                    put("mime_type", "image/jpeg")
                                    put("data", bitmapToBase64(bmp))
                                })
                            })
                        }
                        put(JSONObject().put("text", instruction))
                    })
                }))
                put("generationConfig", JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("maxOutputTokens", 8192)
                })
            }
        }

        val cleaned = jsonText.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        try {
            val obj = JSONObject(cleaned)
            val totalMarks = obj.optDouble("totalMarks", paper.totalMarks.toDouble()).coerceAtLeast(1.0)
            val scoredMarks = obj.optDouble("scoredMarks", 0.0).coerceIn(0.0, totalMarks)
            val marksLost = obj.optDouble("marksLost", (totalMarks - scoredMarks).coerceAtLeast(0.0)).coerceAtLeast(0.0)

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

            return EvaluationResult(
                totalMarks = totalMarks,
                scoredMarks = scoredMarks,
                marksLost = marksLost,
                summary = obj.optString("summary", "Evaluation complete."),
                mistakes = mistakes,
                goodAnswers = goodAnswers,
                topicPerformance = topics
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse evaluation JSON: $cleaned", e)
            throw FriendlyAiException("AI returned unreadable evaluation data. Please retry.", e)
        }
    }
}
