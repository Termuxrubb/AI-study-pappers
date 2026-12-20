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
import com.example.data.TopicPerformance
import com.example.utils.ImageAndPdfUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

private const val TAG = "GeminiExamService"

private const val EXAMINER_SYSTEM_INSTRUCTION =
    "You are a strict but fair senior examiner for Future Drop institute. " +
        "Use only what is clearly visible in the provided document or images. " +
        "Never invent text, numbers, options, or student answers. " +
        "If handwriting or text is unreadable, explicitly state that it is unreadable instead of guessing. " +
        "Always reply with valid JSON that strictly follows the requested schema."

open class FriendlyAiException(message: String, cause: Throwable? = null) : Exception(message, cause)

class ModelNotFoundException(modelName: String) : FriendlyAiException(
    "Model '$modelName' was not found (HTTP 404). Please open Settings and update your Gemini model name."
)

class GeminiExamService(
    private val apiKeyProvider: () -> String,
    private val primaryModelProvider: () -> String,
    private val fallbackModelProvider: () -> String
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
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
        val downscaled = ImageAndPdfUtils.downscaleBitmap(bitmap, 1600)
        downscaled.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
        return Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
    }

    private fun systemInstructionJson(): JSONObject = JSONObject().apply {
        put("parts", JSONArray().put(JSONObject().put("text", EXAMINER_SYSTEM_INSTRUCTION)))
    }

    private fun paperAnalysisResponseSchema(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put("properties", JSONObject().apply {
            put("isQuestionPaper", JSONObject().put("type", "BOOLEAN"))
            put("rejectionReason", JSONObject().put("type", "STRING"))
            put("subject", JSONObject().put("type", "STRING"))
            put("studentClass", JSONObject().put("type", "STRING"))
            put("boardOrExam", JSONObject().put("type", "STRING"))
            put("language", JSONObject().put("type", "STRING"))
            put("totalMarks", JSONObject().put("type", "INTEGER"))
            put("totalQuestions", JSONObject().put("type", "INTEGER"))
            put("questionTypes", JSONObject().put("type", "STRING"))
            put("answerKeySummary", JSONObject().put("type", "STRING"))
            put("questions", JSONObject().apply {
                put("type", "ARRAY")
                put("items", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("number", JSONObject().put("type", "INTEGER"))
                        put("text", JSONObject().put("type", "STRING"))
                        put("type", JSONObject().put("type", "STRING"))
                        put("marks", JSONObject().put("type", "INTEGER"))
                        put("correctAnswer", JSONObject().put("type", "STRING"))
                        put("options", JSONObject().apply {
                            put("type", "ARRAY")
                            put("items", JSONObject().put("type", "STRING"))
                        })
                    })
                    put("required", JSONArray(listOf("number", "text", "type", "marks", "correctAnswer")))
                })
            })
        })
        put(
            "required",
            JSONArray(listOf("isQuestionPaper", "subject", "language", "totalMarks", "totalQuestions", "questionTypes", "questions"))
        )
    }

    private fun scanCheckResponseSchema(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put("properties", JSONObject().apply {
            put("isClearNotebookPage", JSONObject().put("type", "BOOLEAN"))
            put("feedback", JSONObject().put("type", "STRING"))
        })
        put("required", JSONArray(listOf("isClearNotebookPage", "feedback")))
    }

    private fun writtenEvaluationResponseSchema(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put("properties", JSONObject().apply {
            put("summary", JSONObject().put("type", "STRING"))
            put("questionGrades", JSONObject().apply {
                put("type", "ARRAY")
                put("items", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("questionNumber", JSONObject().put("type", "STRING"))
                        put("transcription", JSONObject().put("type", "STRING"))
                        put("awardedMarks", JSONObject().put("type", "NUMBER"))
                        put("maxMarks", JSONObject().put("type", "NUMBER"))
                        put("reason", JSONObject().put("type", "STRING"))
                        put("strengths", JSONObject().put("type", "STRING"))
                        put("missingPoints", JSONObject().put("type", "STRING"))
                        put("improvementTip", JSONObject().put("type", "STRING"))
                    })
                    put(
                        "required",
                        JSONArray(
                            listOf(
                                "questionNumber",
                                "transcription",
                                "awardedMarks",
                                "maxMarks",
                                "reason",
                                "strengths",
                                "missingPoints",
                                "improvementTip"
                            )
                        )
                    )
                })
            })
            put("topicPerformance", JSONObject().apply {
                put("type", "ARRAY")
                put("items", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("topic", JSONObject().put("type", "STRING"))
                        put("status", JSONObject().put("type", "STRING"))
                        put("scorePercent", JSONObject().put("type", "INTEGER"))
                        put("note", JSONObject().put("type", "STRING"))
                    })
                    put("required", JSONArray(listOf("topic", "status", "scorePercent", "note")))
                })
            })
        })
        put("required", JSONArray(listOf("summary", "questionGrades")))
    }

    private suspend fun callGeminiRest(modelName: String, jsonBody: JSONObject): String {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isBlank()) {
            throw FriendlyAiException("Gemini API key is missing. Please add your free API key in Settings.")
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
                                val parts = candidates.getJSONObject(0)
                                    .optJSONObject("content")
                                    ?.optJSONArray("parts")
                                if (parts != null && parts.length() > 0) {
                                    return@withContext parts.getJSONObject(0).optString("text", "")
                                }
                            }
                            throw FriendlyAiException("Empty response received from Gemini API.")
                        }

                        val code = response.code
                        if (code == 404) {
                            // Never retry a missing/retired model repeatedly
                            throw ModelNotFoundException(modelName)
                        }
                        if ((code == 429 || code == 503 || code == 504) && attempt < AppConfig.MAX_RATE_LIMIT_RETRIES) {
                            attempt++
                            val backoff = 3_000L * attempt
                            Log.w(TAG, "Transient HTTP $code on $modelName, retrying in ${backoff}ms (attempt $attempt)")
                            delay(backoff)
                            continue
                        }

                        val errorMsg = runCatching {
                            JSONObject(responseBodyString).optJSONObject("error")?.optString("message")
                        }.getOrNull().orEmpty().ifBlank { "HTTP $code error" }

                        when (code) {
                            400 -> throw FriendlyAiException("Invalid request (HTTP 400): $errorMsg")
                            401, 403 -> throw FriendlyAiException("Invalid or unauthorized API key (HTTP $code). Check your key in Settings.")
                            429 -> throw FriendlyAiException("Free-tier rate limit or quota reached (HTTP 429). Please wait a minute and tap Retry.")
                            503, 504 -> throw FriendlyAiException("Gemini model is busy right now (HTTP $code). Please retry shortly.")
                            else -> throw FriendlyAiException("AI error (HTTP $code): $errorMsg")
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
                    throw FriendlyAiException("Network error contacting Gemini API. Check internet and tap Retry.", e)
                }
            }
            @Suppress("UNREACHABLE_CODE")
            ""
        }
    }

    private suspend fun requestWithFailover(buildJson: (String) -> JSONObject): String {
        return enqueueRateLimited {
            val primary = primaryModelProvider().ifBlank { AppConfig.GEMINI_PRIMARY_MODEL }
            val fallback = fallbackModelProvider().ifBlank { AppConfig.GEMINI_FALLBACK_MODEL }
            try {
                withTimeout(AppConfig.PRIMARY_TIMEOUT_MS) {
                    callGeminiRest(primary, buildJson(primary))
                }
            } catch (e: CancellationException) {
                if (e is kotlinx.coroutines.TimeoutCancellationException) {
                    Log.w(TAG, "Primary model $primary timed out; trying fallback $fallback")
                } else {
                    throw e
                }
                if (fallback == primary) {
                    throw FriendlyAiException("AI request timed out on '$primary'. Please retry.", e)
                }
                withTimeout(AppConfig.FALLBACK_TIMEOUT_MS) {
                    callGeminiRest(fallback, buildJson(fallback))
                }
            } catch (e: ModelNotFoundException) {
                if (fallback == primary) throw e
                Log.w(TAG, "Primary model $primary returned 404; trying fallback $fallback")
                try {
                    withTimeout(AppConfig.FALLBACK_TIMEOUT_MS) {
                        callGeminiRest(fallback, buildJson(fallback))
                    }
                } catch (_: ModelNotFoundException) {
                    throw FriendlyAiException(
                        "Neither '$primary' nor fallback '$fallback' was found (HTTP 404). Please update both model names in Settings."
                    )
                }
            } catch (e: FriendlyAiException) {
                if (e.message?.contains("API key", ignoreCase = true) == true ||
                    e.message?.contains("HTTP 401") == true ||
                    e.message?.contains("HTTP 403") == true
                ) {
                    throw e
                }
                if (fallback == primary) throw e
                Log.w(TAG, "Primary model $primary failed (${e.message}); trying fallback $fallback")
                withTimeout(AppConfig.FALLBACK_TIMEOUT_MS) {
                    callGeminiRest(fallback, buildJson(fallback))
                }
            }
        }
    }

    /**
     * Parses and validates JSON output. If broken or missing required fields, retries once with a repair prompt.
     */
    private suspend fun <T> parseWithSingleRepair(
        rawText: String,
        schema: JSONObject,
        parseAndValidate: (JSONObject) -> T
    ): T {
        val cleaned = cleanJsonFence(rawText)
        val firstError = try {
            val obj = JSONObject(cleaned)
            return parseAndValidate(obj)
        } catch (e: Exception) {
            e
        }

        Log.w(TAG, "Initial JSON validation failed (${firstError.message}); attempting single repair call")
        val repairedText = requestWithFailover { _ ->
            JSONObject().apply {
                put("system_instruction", systemInstructionJson())
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray().put(
                        JSONObject().put(
                            "text",
                            "Repair the following malformed JSON so that it strictly matches the response schema and fixes this error: ${firstError.message}.\n" +
                                "Output ONLY valid JSON with no markdown.\nRaw text:\n$cleaned"
                        )
                    ))
                }))
                put("generationConfig", JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("responseSchema", schema)
                    put("temperature", 0.0)
                    put("maxOutputTokens", 8192)
                })
            }
        }
        val repairedClean = cleanJsonFence(repairedText)
        return try {
            parseAndValidate(JSONObject(repairedClean))
        } catch (e: Exception) {
            Log.e(TAG, "JSON repair also failed", e)
            throw FriendlyAiException("AI returned invalid structured data. Please tap Retry.", e)
        }
    }

    private fun cleanJsonFence(raw: String): String {
        return raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }

    suspend fun testApiKey(apiKey: String, model: String): Result<Unit> {
        return withContext(Dispatchers.IO) {
            try {
                val safeModel = model.trim().ifBlank { AppConfig.GEMINI_PRIMARY_MODEL }
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent?key=${apiKey.trim()}"
                val json = JSONObject().apply {
                    put("system_instruction", systemInstructionJson())
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", "Respond with {\"status\":\"ok\"}")))
                    }))
                    put("generationConfig", JSONObject().apply {
                        put("responseMimeType", "application/json")
                        put("temperature", 0.0)
                        put("maxOutputTokens", 64)
                    })
                }
                val req = Request.Builder()
                    .url(url)
                    .post(json.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        Result.success(Unit)
                    } else if (resp.code == 404) {
                        Result.failure(ModelNotFoundException(safeModel))
                    } else {
                        val body = resp.body?.string().orEmpty()
                        val msg = runCatching {
                            JSONObject(body).optJSONObject("error")?.optString("message")
                        }.getOrNull().orEmpty().ifBlank { body.take(180) }
                        Result.failure(Exception("HTTP ${resp.code}: $msg"))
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
        fileName: String,
        progressCallback: (String) -> Unit = {}
    ): QuestionPaperAnalysis {
        progressCallback("Reading document...")
        val base64Data = Base64.encodeToString(fileBytes, Base64.NO_WRAP)

        progressCallback("Finding questions...")
        val instruction = """
            Inspect the attached document (file name hint: $fileName).
            Determine if it is an exam question paper (previous year, model, sample paper, MCQ test, any class/board/language).
            If NOT a question paper, set isQuestionPaper=false and give a concise rejectionReason.
            If IT IS a question paper, set isQuestionPaper=true and extract:
            - subject, studentClass, boardOrExam, language, totalMarks, totalQuestions, questionTypes ("MCQ", "Written", or "Both")
            - questions: list each question with exact number, visible text, type ("MCQ" or "WRITTEN"), marks, options (for MCQ), and correctAnswer (for MCQ put ONLY the single letter A, B, C, or D; for WRITTEN give concise marking points).
            - answerKeySummary: concise summary such as "Q1:B, Q2:D".
            Do not invent missing questions or unreadable text.
        """.trimIndent()

        val schema = paperAnalysisResponseSchema()
        val jsonText = requestWithFailover { _ ->
            JSONObject().apply {
                put("system_instruction", systemInstructionJson())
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
                    put("responseSchema", schema)
                    put("temperature", 0.1)
                    put("maxOutputTokens", 8192)
                })
            }
        }

        progressCallback("Building answer key...")
        return parseWithSingleRepair(jsonText, schema) { obj ->
            require(obj.has("isQuestionPaper")) { "Missing required field: isQuestionPaper" }
            val isPaper = obj.getBoolean("isQuestionPaper")
            val qArr = obj.optJSONArray("questions") ?: JSONArray()
            val questions = (0 until qArr.length()).map { i ->
                val q = qArr.getJSONObject(i)
                val optArr = q.optJSONArray("options") ?: JSONArray()
                val options = (0 until optArr.length()).map { optArr.getString(it) }
                val rawType = q.optString("type", "MCQ").uppercase()
                val normalizedType = if (rawType.contains("MCQ")) "MCQ" else "WRITTEN"
                val rawAns = q.optString("correctAnswer", "").trim()
                val cleanAns = if (normalizedType == "MCQ") normalizeMcqOption(rawAns) else rawAns
                PaperQuestion(
                    number = q.optInt("number", i + 1),
                    text = q.optString("text", "Question ${i + 1}"),
                    type = normalizedType,
                    marks = q.optInt("marks", 1).coerceAtLeast(1),
                    correctAnswer = cleanAns,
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
        }
    }

    suspend fun verifyNotebookPage(frameBitmap: Bitmap): Pair<Boolean, String> {
        val base64Img = bitmapToBase64(frameBitmap)
        val schema = scanCheckResponseSchema()
        val instruction =
            "Inspect this camera frame. Set isClearNotebookPage=true only if it is a sharp, well-lit, fully visible handwritten notebook or answer sheet page. Provide short 3-6 word feedback."

        val jsonText = requestWithFailover { _ ->
            JSONObject().apply {
                put("system_instruction", systemInstructionJson())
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
                    put("responseSchema", schema)
                    put("temperature", 0.1)
                    put("maxOutputTokens", 512)
                })
            }
        }

        return try {
            parseWithSingleRepair(jsonText, schema) { obj ->
                val ok = obj.getBoolean("isClearNotebookPage")
                val feedback = obj.optString("feedback", if (ok) "Clear page detected" else "Hold steady and align page")
                ok to feedback
            }
        } catch (_: Exception) {
            false to "Please steady camera and retry"
        }
    }

    /**
     * Evaluates only written/long answers against scanned notebook pages in small batches
     * (max 3 pages per request) to stay fast and under free-tier limits.
     * Step per question: transcribe -> grade against question/marking points -> partial credit + feedback.
     */
    suspend fun evaluateWrittenAnswers(
        paper: QuestionPaperAnalysis,
        writtenQuestions: List<PaperQuestion>,
        scannedBitmaps: List<Bitmap>,
        progressCallback: (String) -> Unit = {}
    ): EvaluationResult {
        if (writtenQuestions.isEmpty()) {
            return EvaluationResult(
                totalMarks = 0.0,
                scoredMarks = 0.0,
                marksLost = 0.0,
                summary = "All questions were objectively graded via OMR.",
                mistakes = emptyList(),
                goodAnswers = emptyList(),
                topicPerformance = emptyList()
            )
        }

        val maxWrittenMarks = writtenQuestions.sumOf { it.marks }.toDouble().coerceAtLeast(1.0)
        if (scannedBitmaps.isEmpty()) {
            val unattempted = writtenQuestions.map { q ->
                ExamMistake(
                    questionNumber = q.number.toString(),
                    studentAnswer = "No notebook pages attached.",
                    correctAnswer = q.correctAnswer,
                    explanation = "Upload or scan handwritten notebook pages to grade this written answer.",
                    marksLost = q.marks.toDouble()
                )
            }
            return EvaluationResult(
                totalMarks = maxWrittenMarks,
                scoredMarks = 0.0,
                marksLost = maxWrittenMarks,
                summary = "Written answers could not be graded because no notebook pages were attached.",
                mistakes = unattempted,
                goodAnswers = emptyList(),
                topicPerformance = listOf(
                    TopicPerformance("Written Section", "Weak", 0, "No answer sheet pages provided.")
                )
            )
        }

        val batches = scannedBitmaps.chunked(AppConfig.NOTEBOOK_BATCH_SIZE)
        val bestByQuestion = linkedMapOf<String, GradedWrittenItem>()
        val summaries = mutableListOf<String>()
        val topicMap = linkedMapOf<String, TopicPerformance>()
        val schema = writtenEvaluationResponseSchema()

        val questionsBlock = buildString {
            appendLine("Subject: ${paper.subject} (${paper.language})")
            appendLine("Written Questions & Marking Scheme:")
            writtenQuestions.forEach { q ->
                appendLine("Q${q.number} [max ${q.marks} marks]: ${q.text} | Key points: ${q.correctAnswer}")
            }
        }

        batches.forEachIndexed { batchIdx, batchPages ->
            progressCallback("Grading notebook batch ${batchIdx + 1} of ${batches.size}...")
            val instruction = """
                You are examining handwritten answer batch ${batchIdx + 1} of ${batches.size}.
                For every visible written question attempted in these images:
                1. First transcribe EXACTLY what the student wrote into `transcription`. If handwriting is unreadable, write "Unreadable handwriting" — never guess or invent words.
                2. Grade the transcription fairly against the question and marking points. Award partial marks for partially correct steps.
                3. Provide `reason`, `strengths`, `missingPoints`, and one concise `improvementTip`.
                Do NOT deduct marks for questions that clearly belong to another batch/page; only list questions visible in this batch.
            """.trimIndent()

            val jsonText = requestWithFailover { _ ->
                JSONObject().apply {
                    put("system_instruction", systemInstructionJson())
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", questionsBlock))
                            batchPages.forEachIndexed { pageIdx, bmp ->
                                put(JSONObject().put("text", "Notebook page (batch ${batchIdx + 1}, image ${pageIdx + 1}):"))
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
                        put("responseSchema", schema)
                        put("temperature", 0.2)
                        put("maxOutputTokens", 8192)
                    })
                }
            }

            parseWithSingleRepair(jsonText, schema) { obj ->
                val summary = obj.optString("summary", "").trim()
                if (summary.isNotBlank()) summaries.add(summary)

                val gradesArr = obj.optJSONArray("questionGrades") ?: JSONArray()
                for (i in 0 until gradesArr.length()) {
                    val g = gradesArr.getJSONObject(i)
                    val qKey = g.optString("questionNumber", "${i + 1}").trim().removePrefix("Q").removePrefix("q")
                    val maxM = g.optDouble("maxMarks", 1.0).coerceAtLeast(0.5)
                    val awarded = g.optDouble("awardedMarks", 0.0).coerceIn(0.0, maxM)
                    val item = GradedWrittenItem(
                        questionNumber = qKey,
                        transcription = g.optString("transcription", "Not visible"),
                        awardedMarks = awarded,
                        maxMarks = maxM,
                        reason = g.optString("reason", ""),
                        strengths = g.optString("strengths", ""),
                        missingPoints = g.optString("missingPoints", ""),
                        improvementTip = g.optString("improvementTip", "")
                    )
                    val existing = bestByQuestion[qKey]
                    if (existing == null || item.awardedMarks > existing.awardedMarks) {
                        bestByQuestion[qKey] = item
                    }
                }

                val topicArr = obj.optJSONArray("topicPerformance") ?: JSONArray()
                for (i in 0 until topicArr.length()) {
                    val t = topicArr.getJSONObject(i)
                    val name = t.optString("topic", "Written Section").ifBlank { "Written Section" }
                    topicMap[name] = TopicPerformance(
                        topic = name,
                        status = t.optString("status", "Needs Practice"),
                        scorePercent = t.optInt("scorePercent", 0).coerceIn(0, 100),
                        note = t.optString("note", "")
                    )
                }
            }
        }

        var scoredTotal = 0.0
        val mistakes = mutableListOf<ExamMistake>()
        val goodAnswers = mutableListOf<String>()

        writtenQuestions.forEach { q ->
            val key = q.number.toString()
            val graded = bestByQuestion[key]
            if (graded == null) {
                mistakes.add(
                    ExamMistake(
                        questionNumber = key,
                        studentAnswer = "Not found in scanned pages",
                        correctAnswer = q.correctAnswer,
                        explanation = "No visible answer was found for Q$key. Ensure the page was scanned clearly.",
                        marksLost = q.marks.toDouble()
                    )
                )
            } else {
                val cappedAward = graded.awardedMarks.coerceIn(0.0, q.marks.toDouble())
                scoredTotal += cappedAward
                val lost = (q.marks.toDouble() - cappedAward).coerceAtLeast(0.0)
                if (lost > 0.0) {
                    val explanation = buildString {
                        if (graded.reason.isNotBlank()) append(graded.reason)
                        if (graded.missingPoints.isNotBlank()) {
                            if (isNotEmpty()) append(" ")
                            append("Missing: ${graded.missingPoints}.")
                        }
                        if (graded.improvementTip.isNotBlank()) {
                            if (isNotEmpty()) append(" ")
                            append("Tip: ${graded.improvementTip}")
                        }
                    }
                    mistakes.add(
                        ExamMistake(
                            questionNumber = key,
                            studentAnswer = "Transcribed: ${graded.transcription}",
                            correctAnswer = q.correctAnswer,
                            explanation = explanation.ifBlank { "Partial or incomplete written response." },
                            marksLost = lost
                        )
                    )
                } else {
                    val praise = buildString {
                        append("Q$key (${formatShort(cappedAward)}/${q.marks}): ")
                        append(graded.strengths.ifBlank { graded.reason.ifBlank { "Complete and accurate answer." } })
                    }
                    goodAnswers.add(praise)
                }
            }
        }

        return EvaluationResult(
            totalMarks = maxWrittenMarks,
            scoredMarks = scoredTotal.coerceIn(0.0, maxWrittenMarks),
            marksLost = (maxWrittenMarks - scoredTotal).coerceAtLeast(0.0),
            summary = summaries.joinToString(" ").ifBlank { "Written answers evaluated." },
            mistakes = mistakes,
            goodAnswers = goodAnswers,
            topicPerformance = topicMap.values.toList()
        )
    }

    private fun formatShort(v: Double): String =
        if (v % 1.0 == 0.0) v.toInt().toString() else String.format("%.1f", v)

    private data class GradedWrittenItem(
        val questionNumber: String,
        val transcription: String,
        val awardedMarks: Double,
        val maxMarks: Double,
        val reason: String,
        val strengths: String,
        val missingPoints: String,
        val improvementTip: String
    )

    companion object {
        fun normalizeMcqOption(raw: String): String {
            val trimmed = raw.trim().uppercase()
            if (trimmed.isEmpty()) return ""
            val match = Regex("^\\(?([A-D])\\)?(?:[\\s.:\\-]|$)").find(trimmed)
            return match?.groupValues?.get(1) ?: trimmed.firstOrNull { it in 'A'..'D' }?.toString().orEmpty()
        }
    }
}
