package com.example.data.remote

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.data.EvaluationResult
import com.example.data.ExamAttemptRecord
import com.example.data.ExamMistake
import com.example.data.PaperQuestion
import com.example.data.QuestionPaperAnalysis
import com.example.data.StudentDetails
import com.example.data.TopicPerformance
import com.example.service.OperationType
import com.example.service.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Cloud Firestore repository bound to the provisioned named database ID.
 * Never self-authenticates; relies strictly on UI-layer Google Sign-In.
 */
class CloudExamRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    suspend fun upsertUserProfile(user: FirebaseUser): Result<Unit> {
        val docPath = "users/${user.uid}"
        return try {
            val uid = requireUserId()
            require(uid == user.uid) { "Authenticated user mismatch." }
            val docRef = db.collection("users").document(uid)
            val existingSnap = docRef.get().await()
            val displayName = (user.displayName ?: "Student").take(120)
            val email = user.email?.take(200)

            if (existingSnap.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "displayName" to displayName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (email != null) updates["email"] = email
                docRef.update(updates).await()
            } else {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to displayName,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (email != null) payload["email"] = email
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeExams(expectedUid: String): Flow<List<ExamAttemptRecord>> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank() || uid != expectedUid) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/exams"
        emitAll(
            db.collection("users").document(uid).collection("exams")
                .orderBy("timestampMillis", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        runCatching { doc.toExamAttemptRecord() }.getOrNull()
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val logErr = firestoreError ?: (error as? Exception)
                    if (logErr != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(logErr, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveExam(record: ExamAttemptRecord): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/exams/${record.id}"
        return try {
            val uid = requireUserId()
            require(record.id.isNotBlank()) { "Exam ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("exams").document(record.id)
            docPath = docRef.path

            val existing = docRef.get().await()
            val paperMap = mapOf(
                "subject" to record.paperAnalysis.subject.ifBlank { "General Exam" }.take(150),
                "studentClass" to record.paperAnalysis.studentClass.take(40),
                "boardOrExam" to record.paperAnalysis.boardOrExam.take(120),
                "language" to record.paperAnalysis.language.take(60),
                "totalMarks" to record.paperAnalysis.totalMarks.coerceIn(1, 10_000),
                "totalQuestions" to record.paperAnalysis.totalQuestions.coerceIn(1, 500),
                "questionTypes" to record.paperAnalysis.questionTypes.take(60),
                "answerKeySummary" to record.paperAnalysis.answerKeySummary.take(4000),
                "questions" to record.paperAnalysis.questions.take(200).map { q ->
                    mapOf(
                        "number" to q.number,
                        "text" to q.text.take(600),
                        "type" to q.type.take(20),
                        "marks" to q.marks.coerceAtLeast(1),
                        "correctAnswer" to q.correctAnswer.take(400),
                        "options" to q.options.take(10).map { it.take(250) }
                    )
                }
            )
            val studentMap = mapOf(
                "fullName" to record.studentDetails.fullName.take(120),
                "studentClass" to record.studentDetails.studentClass.take(30),
                "rollNumber" to record.studentDetails.rollNumber.take(40),
                "schoolName" to record.studentDetails.schoolName.take(160),
                "boardOrMedium" to record.studentDetails.boardOrMedium.take(120)
            )
            val omrMap = record.omrAnswers.entries.take(250)
                .associate { (q, opt) -> q.toString() to opt.take(10) }
            val evaluationMap = mapOf(
                "totalMarks" to record.evaluationResult.totalMarks.coerceIn(1.0, 10_000.0),
                "scoredMarks" to record.evaluationResult.scoredMarks.coerceIn(0.0, 10_000.0),
                "marksLost" to record.evaluationResult.marksLost.coerceIn(0.0, 10_000.0),
                "summary" to record.evaluationResult.summary.take(2000),
                "mistakes" to record.evaluationResult.mistakes.take(200).map { m ->
                    mapOf(
                        "questionNumber" to m.questionNumber.take(30),
                        "studentAnswer" to m.studentAnswer.take(500),
                        "correctAnswer" to m.correctAnswer.take(500),
                        "explanation" to m.explanation.take(800),
                        "marksLost" to m.marksLost.coerceAtLeast(0.0)
                    )
                },
                "goodAnswers" to record.evaluationResult.goodAnswers.take(100).map { it.take(400) },
                "topicPerformance" to record.evaluationResult.topicPerformance.take(40).map { t ->
                    mapOf(
                        "topic" to t.topic.take(120),
                        "status" to t.status.take(40),
                        "scorePercent" to t.scorePercent.coerceIn(0, 100),
                        "note" to t.note.take(400)
                    )
                }
            )

            val commonFields = mapOf(
                "formattedDate" to record.formattedDate.take(60),
                "subject" to record.paperAnalysis.subject.ifBlank { "General Exam" }.take(150),
                "scoredMarks" to record.evaluationResult.scoredMarks.coerceIn(0.0, 10_000.0),
                "totalMarks" to record.evaluationResult.totalMarks.coerceIn(1.0, 10_000.0),
                "timestampMillis" to record.timestampMillis.coerceAtLeast(0L),
                "paper" to paperMap,
                "student" to studentMap,
                "omrAnswers" to omrMap,
                "evaluation" to evaluationMap,
                "updatedAt" to FieldValue.serverTimestamp()
            )

            if (existing.exists()) {
                // Partial update preserving immutable userId & createdAt
                docRef.update(commonFields).await()
            } else {
                val createPayload = commonFields + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteExam(examId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/exams/$examId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("exams").document(examId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun DocumentSnapshot.toExamAttemptRecord(): ExamAttemptRecord {
        val data = getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: throw IllegalStateException("Empty document")

        val studentRaw = data["student"] as? Map<String, Any?> ?: emptyMap()
        val student = StudentDetails(
            fullName = studentRaw["fullName"] as? String ?: "",
            studentClass = studentRaw["studentClass"] as? String ?: "",
            rollNumber = studentRaw["rollNumber"] as? String ?: "",
            schoolName = studentRaw["schoolName"] as? String ?: "",
            boardOrMedium = studentRaw["boardOrMedium"] as? String ?: ""
        )

        val paperRaw = data["paper"] as? Map<String, Any?> ?: emptyMap()
        val qListRaw = paperRaw["questions"] as? List<Map<String, Any?>> ?: emptyList()
        val questions = qListRaw.mapIndexed { idx, q ->
            val optList = (q["options"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            PaperQuestion(
                number = (q["number"] as? Number)?.toInt() ?: (idx + 1),
                text = q["text"] as? String ?: "",
                type = q["type"] as? String ?: "MCQ",
                marks = (q["marks"] as? Number)?.toInt() ?: 1,
                correctAnswer = q["correctAnswer"] as? String ?: "",
                options = optList
            )
        }
        val paper = QuestionPaperAnalysis(
            isQuestionPaper = true,
            subject = paperRaw["subject"] as? String ?: (data["subject"] as? String ?: "Exam"),
            studentClass = paperRaw["studentClass"] as? String ?: "",
            boardOrExam = paperRaw["boardOrExam"] as? String ?: "",
            language = paperRaw["language"] as? String ?: "English",
            totalMarks = (paperRaw["totalMarks"] as? Number)?.toInt() ?: 100,
            totalQuestions = (paperRaw["totalQuestions"] as? Number)?.toInt() ?: 20,
            questionTypes = paperRaw["questionTypes"] as? String ?: "Both",
            questions = questions,
            answerKeySummary = paperRaw["answerKeySummary"] as? String ?: ""
        )

        val omrRaw = data["omrAnswers"] as? Map<String, Any?> ?: emptyMap()
        val omrAnswers = buildMap {
            omrRaw.forEach { (k, v) ->
                val qNum = k.toIntOrNull()
                val opt = v as? String
                if (qNum != null && opt != null) put(qNum, opt)
            }
        }

        val evalRaw = data["evaluation"] as? Map<String, Any?> ?: emptyMap()
        val mistakesRaw = evalRaw["mistakes"] as? List<Map<String, Any?>> ?: emptyList()
        val mistakes = mistakesRaw.mapIndexed { idx, m ->
            ExamMistake(
                questionNumber = m["questionNumber"] as? String ?: "${idx + 1}",
                studentAnswer = m["studentAnswer"] as? String ?: "Not attempted",
                correctAnswer = m["correctAnswer"] as? String ?: "",
                explanation = m["explanation"] as? String ?: "",
                marksLost = (m["marksLost"] as? Number)?.toDouble() ?: 0.0
            )
        }
        val goodAnswers = (evalRaw["goodAnswers"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val topicsRaw = evalRaw["topicPerformance"] as? List<Map<String, Any?>> ?: emptyList()
        val topics = topicsRaw.map { t ->
            TopicPerformance(
                topic = t["topic"] as? String ?: "General",
                status = t["status"] as? String ?: "Needs Practice",
                scorePercent = (t["scorePercent"] as? Number)?.toInt() ?: 0,
                note = t["note"] as? String ?: ""
            )
        }
        val evaluation = EvaluationResult(
            totalMarks = (evalRaw["totalMarks"] as? Number)?.toDouble() ?: 100.0,
            scoredMarks = (evalRaw["scoredMarks"] as? Number)?.toDouble() ?: 0.0,
            marksLost = (evalRaw["marksLost"] as? Number)?.toDouble() ?: 0.0,
            summary = evalRaw["summary"] as? String ?: "",
            mistakes = mistakes,
            goodAnswers = goodAnswers,
            topicPerformance = topics
        )

        return ExamAttemptRecord(
            id = id,
            timestampMillis = (data["timestampMillis"] as? Number)?.toLong() ?: 0L,
            formattedDate = data["formattedDate"] as? String ?: "",
            paperAnalysis = paper,
            studentDetails = student,
            omrAnswers = omrAnswers,
            scannedPagePaths = emptyList(),
            evaluationResult = evaluation,
            certificateImagePath = null
        )
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfileDto(
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)
