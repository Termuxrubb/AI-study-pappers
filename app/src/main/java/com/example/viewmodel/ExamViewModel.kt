package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppConfig
import com.example.data.ApiKeyManager
import com.example.data.EvaluationResult
import com.example.data.ExamAttemptRecord
import com.example.data.ExamMistake
import com.example.data.ExamScreen
import com.example.data.QuestionPaperAnalysis
import com.example.data.ScannedPage
import com.example.data.StudentDetails
import com.example.data.UploadedPaperFile
import com.example.data.formatMarks
import com.example.data.local.AppDatabase
import com.example.data.local.ExamRepository
import com.example.service.FriendlyAiException
import com.example.service.GeminiExamService
import com.example.service.NetworkMonitor
import com.example.utils.ImageAndPdfUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed interface PaperValidationUiState {
    data object Idle : PaperValidationUiState
    data object Checking : PaperValidationUiState
    data class Accepted(val analysis: QuestionPaperAnalysis) : PaperValidationUiState
    data class Rejected(val reason: String) : PaperValidationUiState
    data class Error(val message: String) : PaperValidationUiState
}

sealed interface EvaluationUiState {
    data object Idle : EvaluationUiState
    data object Evaluating : EvaluationUiState
    data class Error(val message: String) : EvaluationUiState
}

data class OmrExamState(
    val totalQuestions: Int = AppConfig.DEFAULT_QUESTION_COUNT,
    val lockedAnswers: Map<Int, String> = emptyMap(),
    val elapsedSeconds: Int = 0,
    val pausesRemaining: Int = AppConfig.MAX_EMERGENCY_PAUSES,
    val isPaused: Boolean = false,
    val pauseRemainingSeconds: Int = 0,
    val isTimeUpAlertActive: Boolean = false,
    val backgroundViolations: Int = 0,
    val showBackgroundWarning: Boolean = false,
    val isOmrPermanentlyLocked: Boolean = false
) {
    val remainingSeconds: Int
        get() = (AppConfig.EXAM_TOTAL_SECONDS - elapsedSeconds).coerceAtLeast(0)
}

data class ScannerUiState(
    val pages: List<ScannedPage> = emptyList(),
    val statusMessage: String = "Point rear camera at a handwritten notebook page",
    val isBlurry: Boolean = false,
    val isAiChecking: Boolean = false,
    val showSuccessTick: Boolean = false,
    val showReviewStep: Boolean = false,
    val errorMessage: String? = null
)

data class FutureDropUiState(
    val currentScreen: ExamScreen = ExamScreen.WELCOME,
    val isOnline: Boolean = true,
    val apiKey: String = "",
    val primaryModel: String = AppConfig.GEMINI_PRIMARY_MODEL,
    val fallbackModel: String = AppConfig.GEMINI_FALLBACK_MODEL,
    val isKeyTesting: Boolean = false,
    val keyTestResult: String? = null,
    val uploadedFile: UploadedPaperFile? = null,
    val uploadPreviewBitmap: Bitmap? = null,
    val uploadError: String? = null,
    val paperAnalysisProgress: String = "",
    val paperValidation: PaperValidationUiState = PaperValidationUiState.Idle,
    val activePaper: QuestionPaperAnalysis? = null,
    val studentDetails: StudentDetails = StudentDetails(),
    val omrState: OmrExamState = OmrExamState(),
    val scannerState: ScannerUiState = ScannerUiState(),
    val evaluationUiState: EvaluationUiState = EvaluationUiState.Idle,
    val activeRecord: ExamAttemptRecord? = null,
    val viewingFromHistory: Boolean = false,
    val activeToastMessage: String? = null
)

class ExamViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val db = AppDatabase.getInstance(context)
    private val repository = ExamRepository(context, db.examRecordDao())
    private val networkMonitor = NetworkMonitor(context)

    private var currentApiKey = ""
    private var currentPrimaryModel = AppConfig.GEMINI_PRIMARY_MODEL
    private var currentFallbackModel = AppConfig.GEMINI_FALLBACK_MODEL

    private val geminiService = GeminiExamService(
        apiKeyProvider = { currentApiKey },
        primaryModelProvider = { currentPrimaryModel },
        fallbackModelProvider = { currentFallbackModel }
    )

    var pdfRendererHolder: ImageAndPdfUtils.PdfRendererHolder? = null
        private set

    val historyRecords: StateFlow<List<ExamAttemptRecord>> = repository.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val _uiState = MutableStateFlow(
        FutureDropUiState(
            currentScreen = ExamScreen.WELCOME,
            isOnline = networkMonitor.isOnline.value
        )
    )
    val uiState: StateFlow<FutureDropUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var pauseTimerJob: Job? = null
    private var currentAttemptId: String = UUID.randomUUID().toString()
    private var lastAutoScanAttemptMs = 0L
    private var wentBackgroundAtExam = false

    init {
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
        viewModelScope.launch {
            ApiKeyManager.getSettingsFlow(context).collect { settings ->
                currentApiKey = settings.apiKey
                currentPrimaryModel = settings.primaryModel
                currentFallbackModel = settings.fallbackModel
                _uiState.update {
                    it.copy(
                        apiKey = settings.apiKey,
                        primaryModel = settings.primaryModel,
                        fallbackModel = settings.fallbackModel
                    )
                }
            }
        }
    }

    fun saveSettings(key: String, primary: String, fallback: String) {
        viewModelScope.launch {
            ApiKeyManager.saveSettings(context, key, primary, fallback)
            showToast("Settings saved successfully.")
        }
    }

    fun saveApiKey(key: String) {
        saveSettings(key, currentPrimaryModel, currentFallbackModel)
    }

    fun testApiKey(keyToTest: String, modelToTest: String) {
        val key = keyToTest.trim()
        if (key.isBlank()) {
            _uiState.update { it.copy(keyTestResult = "API key cannot be empty.") }
            return
        }
        _uiState.update { it.copy(isKeyTesting = true, keyTestResult = null) }
        viewModelScope.launch {
            val result = geminiService.testApiKey(key, modelToTest.ifBlank { currentPrimaryModel })
            _uiState.update {
                it.copy(
                    isKeyTesting = false,
                    keyTestResult = if (result.isSuccess) "Success! Model and API key are valid." else "Failed: ${result.exceptionOrNull()?.localizedMessage}"
                )
            }
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(currentScreen = ExamScreen.SETTINGS, keyTestResult = null) }
    }

    fun closeSettings() {
        val next = if (repository.hasSeenIntro()) ExamScreen.HOME else ExamScreen.WELCOME
        _uiState.update { it.copy(currentScreen = next) }
    }

    fun recheckInternet() {
        val online = networkMonitor.recheck()
        _uiState.update { it.copy(isOnline = online) }
        if (!online) {
            showToast("Still offline. Please check connection.")
        }
    }

    fun showToast(message: String?) {
        _uiState.update { it.copy(activeToastMessage = message) }
    }

    fun onWelcomeFinished() {
        val nextScreen = if (repository.hasSeenIntro()) ExamScreen.HOME else ExamScreen.INTRO
        _uiState.update { it.copy(currentScreen = nextScreen) }
    }

    fun onIntroCompleted() {
        repository.markIntroSeen()
        _uiState.update { it.copy(currentScreen = ExamScreen.HOME) }
    }

    fun startNewExamFlow() {
        if (currentApiKey.isBlank()) {
            openSettings()
            showToast("Please enter your free Gemini API key first.")
            return
        }
        stopExamTimers()
        currentAttemptId = UUID.randomUUID().toString()
        pdfRendererHolder?.close()
        pdfRendererHolder = null

        _uiState.update {
            it.copy(
                currentScreen = ExamScreen.UPLOAD_PAPER,
                uploadedFile = null,
                uploadPreviewBitmap = null,
                uploadError = null,
                paperAnalysisProgress = "",
                paperValidation = PaperValidationUiState.Idle,
                activePaper = null,
                studentDetails = StudentDetails(),
                omrState = OmrExamState(),
                scannerState = ScannerUiState(),
                evaluationUiState = EvaluationUiState.Idle,
                activeRecord = null,
                viewingFromHistory = false
            )
        }
    }

    fun navigateBackIfAllowed() {
        val current = _uiState.value.currentScreen
        when (current) {
            ExamScreen.SETTINGS -> _uiState.update { it.copy(currentScreen = ExamScreen.HOME) }
            ExamScreen.UPLOAD_PAPER -> _uiState.update { it.copy(currentScreen = ExamScreen.HOME) }
            ExamScreen.PAPER_VALIDATION -> {
                if (_uiState.value.paperValidation !is PaperValidationUiState.Checking) {
                    _uiState.update { it.copy(currentScreen = ExamScreen.UPLOAD_PAPER) }
                }
            }
            ExamScreen.STUDENT_DETAILS -> _uiState.update { it.copy(currentScreen = ExamScreen.PAPER_VALIDATION) }
            ExamScreen.RESULT -> {
                if (_uiState.value.viewingFromHistory) {
                    _uiState.update { it.copy(currentScreen = ExamScreen.HOME, viewingFromHistory = false) }
                }
            }
            ExamScreen.CERTIFICATE -> {
                _uiState.update { it.copy(currentScreen = ExamScreen.RESULT) }
            }
            else -> Unit
        }
    }

    fun onPaperFileSelected(uri: Uri) {
        viewModelScope.launch {
            val meta = withContext(Dispatchers.IO) {
                ImageAndPdfUtils.readUploadedFileMeta(context, uri)
            }
            if (!ImageAndPdfUtils.isSupportedPaperMime(meta.mimeType, meta.fileName)) {
                _uiState.update {
                    it.copy(
                        uploadedFile = null,
                        uploadPreviewBitmap = null,
                        uploadError = "Unsupported file type. Please pick a PDF or image."
                    )
                }
                return@launch
            }
            if (meta.sizeBytes > AppConfig.MAX_UPLOAD_BYTES) {
                _uiState.update {
                    it.copy(
                        uploadedFile = null,
                        uploadPreviewBitmap = null,
                        uploadError = "File exceeds 18 MB limit."
                    )
                }
                return@launch
            }

            val preview = withContext(Dispatchers.IO) {
                if (meta.mimeType == "application/pdf" || meta.fileName.lowercase().endsWith(".pdf")) {
                    ImageAndPdfUtils.renderPdfFirstPagePreview(context, uri)
                } else {
                    ImageAndPdfUtils.decodeSampledBitmap(context, uri, 800)
                }
            }

            _uiState.update {
                it.copy(
                    uploadedFile = meta,
                    uploadPreviewBitmap = preview,
                    uploadError = null
                )
            }

            // Initialize PDF Renderer holder in background for fast loading
            if (meta.mimeType == "application/pdf" || meta.fileName.lowercase().endsWith(".pdf")) {
                pdfRendererHolder?.close()
                pdfRendererHolder = withContext(Dispatchers.IO) {
                    ImageAndPdfUtils.PdfRendererHolder(context, uri)
                }
            }

            // Kick off background paper analysis immediately as requested
            startBackgroundPaperAnalysis(uri, meta)
        }
    }

    private fun startBackgroundPaperAnalysis(uri: Uri, meta: UploadedPaperFile) {
        _uiState.update {
            it.copy(
                paperValidation = PaperValidationUiState.Checking,
                paperAnalysisProgress = "Reading document..."
            )
        }

        viewModelScope.launch {
            try {
                val (bytes, sendMime) = withContext(Dispatchers.IO) {
                    if (meta.mimeType.startsWith("image/")) {
                        val bmp = ImageAndPdfUtils.decodeSampledBitmap(context, uri, 1400)
                            ?: throw FriendlyAiException("Could not read image file.")
                        val out = java.io.ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
                        out.toByteArray() to "image/jpeg"
                    } else {
                        val raw = ImageAndPdfUtils.readFileBytes(context, uri)
                            ?: throw FriendlyAiException("Could not read PDF file.")
                        raw to "application/pdf"
                    }
                }

                val analysis = geminiService.validateAndExtractPaper(bytes, sendMime, meta.fileName) { progress ->
                    _uiState.update { it.copy(paperAnalysisProgress = progress) }
                }

                if (analysis.isQuestionPaper) {
                    _uiState.update {
                        it.copy(
                            activePaper = analysis,
                            paperValidation = PaperValidationUiState.Accepted(analysis),
                            paperAnalysisProgress = "Analysis complete."
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            activePaper = null,
                            paperValidation = PaperValidationUiState.Rejected(
                                analysis.rejectionReason.ifBlank { "This does not look like a question paper." }
                            ),
                            paperAnalysisProgress = ""
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e("ExamViewModel", "Background paper analysis failed", e)
                _uiState.update {
                    it.copy(
                        paperValidation = PaperValidationUiState.Error(
                            e.localizedMessage ?: "Failed to analyse question paper. Please retry."
                        ),
                        paperAnalysisProgress = ""
                    )
                }
            }
        }
    }

    fun clearUploadedFile() {
        pdfRendererHolder?.close()
        pdfRendererHolder = null
        _uiState.update {
            it.copy(
                uploadedFile = null,
                uploadPreviewBitmap = null,
                uploadError = null,
                paperAnalysisProgress = "",
                paperValidation = PaperValidationUiState.Idle,
                currentScreen = ExamScreen.UPLOAD_PAPER
            )
        }
    }

    fun analyseUploadedPaper() {
        val file = _uiState.value.uploadedFile ?: return
        if (_uiState.value.paperValidation is PaperValidationUiState.Accepted) return
        startBackgroundPaperAnalysis(Uri.parse(file.uriString), file)
    }

    fun proceedToStudentDetails() {
        val paper = _uiState.value.activePaper ?: return
        _uiState.update {
            it.copy(
                currentScreen = ExamScreen.STUDENT_DETAILS,
                studentDetails = it.studentDetails.copy(
                    studentClass = it.studentDetails.studentClass.ifBlank {
                        paper.studentClass.filter { ch -> ch.isDigit() }
                    },
                    boardOrMedium = it.studentDetails.boardOrMedium.ifBlank {
                        listOf(paper.boardOrExam, paper.language).filter { s -> s.isNotBlank() }.joinToString(" / ")
                    }
                )
            )
        }
    }

    fun updateStudentDetails(update: (StudentDetails) -> StudentDetails) {
        _uiState.update { it.copy(studentDetails = update(it.studentDetails)) }
    }

    fun startOmrExam() {
        val details = _uiState.value.studentDetails
        if (!details.isComplete()) {
            showToast("Please fill in every required field.")
            return
        }
        val paper = _uiState.value.activePaper ?: return
        val qCount = paper.totalQuestions.takeIf { it in 1..200 } ?: AppConfig.DEFAULT_QUESTION_COUNT

        currentAttemptId = UUID.randomUUID().toString()
        wentBackgroundAtExam = false

        _uiState.update {
            it.copy(
                currentScreen = ExamScreen.OMR_EXAM,
                omrState = OmrExamState(
                    totalQuestions = qCount,
                    lockedAnswers = emptyMap(),
                    elapsedSeconds = 0,
                    pausesRemaining = AppConfig.MAX_EMERGENCY_PAUSES,
                    isPaused = false,
                    pauseRemainingSeconds = 0,
                    isTimeUpAlertActive = false,
                    backgroundViolations = 0,
                    showBackgroundWarning = false,
                    isOmrPermanentlyLocked = false
                )
            )
        }
        startExamTimerLoop()
    }

    private fun startExamTimerLoop() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1_000L)
                val state = _uiState.value
                if (state.currentScreen != ExamScreen.OMR_EXAM) break
                if (state.omrState.isOmrPermanentlyLocked || state.omrState.isPaused) continue

                val nextElapsed = state.omrState.elapsedSeconds + 1
                val warningActive = nextElapsed >= AppConfig.EXAM_WARNING_ELAPSED_SECONDS
                _uiState.update {
                    it.copy(
                        omrState = it.omrState.copy(
                            elapsedSeconds = nextElapsed,
                            isTimeUpAlertActive = warningActive
                        )
                    )
                }

                if (nextElapsed >= AppConfig.EXAM_TOTAL_SECONDS) {
                    submitOmrAndLock(autoSubmitted = true)
                    break
                }
            }
        }
    }

    fun lockOmrAnswer(questionNumber: Int, option: String) {
        _uiState.update { state ->
            val omr = state.omrState
            if (omr.isOmrPermanentlyLocked || omr.isPaused) return@update state
            if (omr.lockedAnswers.containsKey(questionNumber)) return@update state
            state.copy(
                omrState = omr.copy(
                    lockedAnswers = omr.lockedAnswers + (questionNumber to option)
                )
            )
        }
    }

    fun requestEmergencyPause() {
        val omr = _uiState.value.omrState
        if (omr.isPaused || omr.isOmrPermanentlyLocked) return
        if (omr.pausesRemaining <= 0) {
            showToast("All 3 emergency pauses have been used.")
            return
        }

        _uiState.update {
            it.copy(
                omrState = it.omrState.copy(
                    isPaused = true,
                    pausesRemaining = (it.omrState.pausesRemaining - 1).coerceAtLeast(0),
                    pauseRemainingSeconds = AppConfig.MAX_PAUSE_DURATION_SECONDS
                )
            )
        }

        pauseTimerJob?.cancel()
        pauseTimerJob = viewModelScope.launch {
            while (true) {
                delay(1_000L)
                val current = _uiState.value.omrState
                if (!current.isPaused || current.isOmrPermanentlyLocked) break
                val next = current.pauseRemainingSeconds - 1
                if (next <= 0) {
                    resumeFromEmergencyPause()
                    break
                } else {
                    _uiState.update {
                        it.copy(omrState = it.omrState.copy(pauseRemainingSeconds = next))
                    }
                }
            }
        }
    }

    fun resumeFromEmergencyPause() {
        pauseTimerJob?.cancel()
        _uiState.update {
            it.copy(
                omrState = it.omrState.copy(
                    isPaused = false,
                    pauseRemainingSeconds = 0
                )
            )
        }
    }

    fun onAppBackgroundedDuringExam() {
        val state = _uiState.value
        if (state.currentScreen == ExamScreen.OMR_EXAM &&
            !state.omrState.isPaused &&
            !state.omrState.isOmrPermanentlyLocked
        ) {
            wentBackgroundAtExam = true
        }
    }

    fun onAppResumedDuringExam() {
        if (wentBackgroundAtExam && _uiState.value.currentScreen == ExamScreen.OMR_EXAM) {
            wentBackgroundAtExam = false
            _uiState.update {
                it.copy(
                    omrState = it.omrState.copy(
                        backgroundViolations = it.omrState.backgroundViolations + 1,
                        showBackgroundWarning = true
                    )
                )
            }
        }
    }

    fun dismissBackgroundWarning() {
        _uiState.update {
            it.copy(omrState = it.omrState.copy(showBackgroundWarning = false))
        }
    }

    fun submitOmrAndLock(autoSubmitted: Boolean = false) {
        stopExamTimers()
        val lockedAnswers = _uiState.value.omrState.lockedAnswers
        repository.saveLockedOmrSnapshot(currentAttemptId, lockedAnswers)

        _uiState.update {
            it.copy(
                omrState = it.omrState.copy(
                    isOmrPermanentlyLocked = true,
                    isPaused = false,
                    isTimeUpAlertActive = false
                ),
                scannerState = ScannerUiState(),
                currentScreen = ExamScreen.NOTEBOOK_SCANNER,
                activeToastMessage = if (autoSubmitted) {
                    "3h 20m reached. OMR auto-submitted and locked."
                } else {
                    "OMR locked. Now scan your notebook pages."
                }
            )
        }
    }

    private fun stopExamTimers() {
        timerJob?.cancel()
        timerJob = null
        pauseTimerJob?.cancel()
        pauseTimerJob = null
    }

    fun processAutoScanFrame(frameBitmap: Bitmap) {
        val state = _uiState.value
        if (state.currentScreen != ExamScreen.NOTEBOOK_SCANNER) return
        if (state.scannerState.showReviewStep || state.scannerState.isAiChecking) return
        if (!state.isOnline) return

        val sharpness = ImageAndPdfUtils.computeLaplacianSharpness(frameBitmap)
        if (sharpness < AppConfig.MIN_SHARPNESS_SCORE) {
            _uiState.update {
                it.copy(
                    scannerState = it.scannerState.copy(
                        isBlurry = true,
                        statusMessage = "Hold steady, image is blurry"
                    )
                )
            }
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastAutoScanAttemptMs < AppConfig.AUTO_SCAN_POLL_INTERVAL_MS) {
            _uiState.update {
                it.copy(
                    scannerState = it.scannerState.copy(
                        isBlurry = false,
                        statusMessage = "Sharp frame detected — verifying page..."
                    )
                )
            }
            return
        }

        lastAutoScanAttemptMs = now
        val safeBitmap = ImageAndPdfUtils.downscaleBitmap(frameBitmap, 1200)
        _uiState.update {
            it.copy(
                scannerState = it.scannerState.copy(
                    isBlurry = false,
                    isAiChecking = true,
                    statusMessage = "AI verifying full notebook page...",
                    errorMessage = null
                )
            )
        }

        viewModelScope.launch {
            try {
                val (isClearPage, feedback) = geminiService.verifyNotebookPage(safeBitmap)
                if (isClearPage) {
                    saveCapturedNotebookPage(safeBitmap, sharpness)
                } else {
                    _uiState.update {
                        it.copy(
                            scannerState = it.scannerState.copy(
                                isAiChecking = false,
                                statusMessage = feedback.ifBlank { "Fit full handwritten page inside frame" }
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        scannerState = it.scannerState.copy(
                            isAiChecking = false,
                            errorMessage = e.localizedMessage ?: "Scan check paused. Hold steady to retry.",
                            statusMessage = "Ready to retry scan check"
                        )
                    )
                }
            }
        }
    }

    fun captureManualPage(rawBitmap: Bitmap) {
        val sharpness = ImageAndPdfUtils.computeLaplacianSharpness(rawBitmap)
        if (sharpness < AppConfig.MIN_SHARPNESS_SCORE * 0.65) {
            _uiState.update {
                it.copy(
                    scannerState = it.scannerState.copy(
                        isBlurry = true,
                        statusMessage = "Hold steady, image is blurry"
                    )
                )
            }
            showToast("Image looks too blurry. Hold steady and capture again.")
            return
        }
        viewModelScope.launch {
            val safeBitmap = ImageAndPdfUtils.downscaleBitmap(rawBitmap, 1280)
            saveCapturedNotebookPage(safeBitmap, sharpness)
        }
    }

    private suspend fun saveCapturedNotebookPage(bitmap: Bitmap, sharpness: Double) {
        val nextNum = _uiState.value.scannerState.pages.size + 1
        val savedFile = withContext(Dispatchers.IO) {
            ImageAndPdfUtils.saveBitmapToInternalFile(
                context = context,
                bitmap = bitmap,
                subDir = "scans/$currentAttemptId",
                fileName = "page_${nextNum}_${System.currentTimeMillis()}.jpg",
                format = Bitmap.CompressFormat.JPEG,
                quality = 86
            )
        }
        val page = ScannedPage(
            pageNumber = nextNum,
            filePath = savedFile.absolutePath,
            sharpnessScore = sharpness
        )
        _uiState.update {
            it.copy(
                scannerState = it.scannerState.copy(
                    pages = it.scannerState.pages + page,
                    isAiChecking = false,
                    isBlurry = false,
                    showSuccessTick = true,
                    statusMessage = "Page $nextNum captured! Point at next page.",
                    errorMessage = null
                )
            )
        }
        delay(950L)
        _uiState.update {
            it.copy(scannerState = it.scannerState.copy(showSuccessTick = false))
        }
    }

    fun deleteScannedPage(pageId: String) {
        _uiState.update { state ->
            val filtered = state.scannerState.pages.filterNot { it.id == pageId }
                .mapIndexed { idx, p -> p.copy(pageNumber = idx + 1) }
            state.copy(
                scannerState = state.scannerState.copy(
                    pages = filtered,
                    showReviewStep = if (filtered.isEmpty()) false else state.scannerState.showReviewStep,
                    statusMessage = if (filtered.isEmpty()) {
                        "Point rear camera at a handwritten notebook page"
                    } else {
                        "${filtered.size} page(s) captured"
                    }
                )
            )
        }
    }

    fun setScannerReviewStep(showReview: Boolean) {
        if (showReview && _uiState.value.scannerState.pages.isEmpty()) return
        _uiState.update {
            it.copy(scannerState = it.scannerState.copy(showReviewStep = showReview))
        }
    }

    fun startAiEvaluation() {
        val state = _uiState.value
        val paper = state.activePaper ?: return
        if (state.scannerState.pages.isEmpty()) {
            showToast("Capture at least 1 notebook page before continuing.")
            return
        }
        if (!networkMonitor.recheck()) {
            _uiState.update { it.copy(isOnline = false) }
            return
        }

        _uiState.update {
            it.copy(
                currentScreen = ExamScreen.EVALUATION_WAITING,
                evaluationUiState = EvaluationUiState.Evaluating
            )
        }

        viewModelScope.launch {
            try {
                // Part C: Exact OMR grading in plain code (zero AI quota for MCQ)
                val omrAnswers = state.omrState.lockedAnswers
                var omrScoredMarks = 0.0
                val omrMistakes = mutableListOf<ExamMistake>()

                val mcqQuestions = paper.questions.filter { it.type.contains("MCQ", true) }
                val writtenQuestions = paper.questions.filter { !it.type.contains("MCQ", true) }

                mcqQuestions.forEach { q ->
                    val studentAns = omrAnswers[q.number]?.trim() ?: ""
                    val correctAns = q.correctAnswer.trim()
                    if (studentAns.isNotBlank() && studentAns.equals(correctAns, ignoreCase = true)) {
                        omrScoredMarks += q.marks.toDouble()
                    } else {
                        omrMistakes.add(
                            ExamMistake(
                                questionNumber = q.number.toString(),
                                studentAnswer = studentAns.ifBlank { "Not attempted" },
                                correctAnswer = correctAns,
                                explanation = "Correct option was $correctAns.",
                                marksLost = q.marks.toDouble()
                            )
                        )
                    }
                }

                // Send only written questions + notebook pages to AI for evaluation
                val bitmaps = withContext(Dispatchers.IO) {
                    state.scannerState.pages.mapNotNull { page ->
                        ImageAndPdfUtils.decodeBitmapFromFile(page.filePath, maxDim = 1280)
                    }
                }

                val writtenResult = geminiService.evaluateWrittenAnswers(
                    paper = paper,
                    writtenQuestions = writtenQuestions,
                    scannedBitmaps = bitmaps
                )

                val totalPossible = paper.totalMarks.toDouble()
                val totalScored = (omrScoredMarks + writtenResult.scoredMarks).coerceIn(0.0, totalPossible)
                val totalLost = (totalPossible - totalScored).coerceAtLeast(0.0)

                val combinedMistakes = omrMistakes + writtenResult.mistakes
                val combinedGoodAnswers = (listOf("Accurate OMR grading completed.") + writtenResult.goodAnswers).distinct()

                val finalResult = EvaluationResult(
                    totalMarks = totalPossible,
                    scoredMarks = totalScored,
                    marksLost = totalLost,
                    summary = "OMR score: ${formatMarks(omrScoredMarks)} | Written score: ${formatMarks(writtenResult.scoredMarks)}. ${writtenResult.summary}",
                    mistakes = combinedMistakes,
                    goodAnswers = combinedGoodAnswers,
                    topicPerformance = writtenResult.topicPerformance
                )

                val now = System.currentTimeMillis()
                val formattedDate = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date(now))
                val record = ExamAttemptRecord(
                    id = currentAttemptId,
                    timestampMillis = now,
                    formattedDate = formattedDate,
                    paperAnalysis = paper,
                    studentDetails = state.studentDetails,
                    omrAnswers = omrAnswers,
                    scannedPagePaths = state.scannerState.pages.map { it.filePath },
                    evaluationResult = finalResult,
                    certificateImagePath = null
                )

                repository.saveAttempt(record)

                // Close PDF renderer when exam evaluation finishes
                pdfRendererHolder?.close()
                pdfRendererHolder = null

                _uiState.update {
                    it.copy(
                        activeRecord = record,
                        evaluationUiState = EvaluationUiState.Idle,
                        currentScreen = ExamScreen.RESULT,
                        viewingFromHistory = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: FriendlyAiException) {
                _uiState.update {
                    it.copy(evaluationUiState = EvaluationUiState.Error(e.message ?: "Evaluation failed."))
                }
            } catch (e: Exception) {
                Log.e("ExamViewModel", "Evaluation failed", e)
                _uiState.update {
                    it.copy(
                        evaluationUiState = EvaluationUiState.Error(
                            e.localizedMessage ?: "Failed to evaluate exam. Please retry."
                        )
                    )
                }
            }
        }
    }

    fun openCertificateScreen() {
        if (_uiState.value.activeRecord == null) return
        _uiState.update { it.copy(currentScreen = ExamScreen.CERTIFICATE) }
    }

    fun saveCertificateAndHistory(
        alsoSaveToGallery: Boolean,
        onComplete: (savedFile: File?, gallerySuccess: Boolean) -> Unit
    ) {
        val record = _uiState.value.activeRecord ?: run {
            onComplete(null, false)
            return
        }

        viewModelScope.launch {
            val (certFile, galleryOk) = withContext(Dispatchers.IO) {
                val bitmap = ImageAndPdfUtils.renderCertificateBitmap(context, record)
                val safeFileName = "future_drop_cert_${record.id}"
                val file = ImageAndPdfUtils.saveBitmapToInternalFile(
                    context = context,
                    bitmap = bitmap,
                    subDir = "certificates",
                    fileName = "$safeFileName.png",
                    format = Bitmap.CompressFormat.PNG,
                    quality = 100
                )
                val updated = record.copy(certificateImagePath = file.absolutePath)
                repository.saveAttempt(updated)
                val savedGallery = if (alsoSaveToGallery) {
                    ImageAndPdfUtils.saveBitmapToGallery(context, bitmap, safeFileName)
                } else {
                    false
                }
                _uiState.update { it.copy(activeRecord = updated) }
                file to savedGallery
            }
            onComplete(certFile, galleryOk)
        }
    }

    fun finishCertificateToHome() {
        val record = _uiState.value.activeRecord
        if (record != null && record.certificateImagePath == null) {
            saveCertificateAndHistory(alsoSaveToGallery = false) { _, _ ->
                _uiState.update {
                    it.copy(
                        currentScreen = ExamScreen.HOME,
                        viewingFromHistory = false
                    )
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    currentScreen = ExamScreen.HOME,
                    viewingFromHistory = false
                )
            }
        }
    }

    fun openHistoryRecord(record: ExamAttemptRecord) {
        _uiState.update {
            it.copy(
                activeRecord = record,
                viewingFromHistory = true,
                currentScreen = ExamScreen.RESULT
            )
        }
    }

    fun deleteHistoryRecord(recordId: String) {
        viewModelScope.launch {
            repository.deleteAttempt(recordId)
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopExamTimers()
        pdfRendererHolder?.close()
        pdfRendererHolder = null
        networkMonitor.unregister()
    }
}
