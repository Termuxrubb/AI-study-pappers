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
import com.example.data.local.ActiveExamEntity
import com.example.data.local.AppDatabase
import com.example.data.local.ExamRepository
import com.example.data.omrIntMapFromJson
import com.example.data.omrIntMapToJson
import com.example.data.omrMapFromJson
import com.example.data.omrMapToJson
import com.example.data.pathsListFromJson
import com.example.data.pathsListToJson
import com.example.service.ExamAlarmScheduler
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
    val omrChangeCounts: Map<Int, Int> = emptyMap(),
    val selectedTab: Int = 0,
    val elapsedSeconds: Int = 0,
    val pausesRemaining: Int = AppConfig.MAX_EMERGENCY_PAUSES,
    val isPaused: Boolean = false,
    val pauseRemainingSeconds: Int = 0,
    val isTimeUpAlertActive: Boolean = false,
    val backgroundViolations: Int = 0,
    val showBackgroundWarning: Boolean = false,
    val isOmrPermanentlyLocked: Boolean = false,
    val pendingAutoSubmit: Boolean = false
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
    val savedPdfPath: String? = null,
    val uploadPreviewBitmap: Bitmap? = null,
    val uploadError: String? = null,
    val paperAnalysisProgress: String = "",
    val paperValidation: PaperValidationUiState = PaperValidationUiState.Idle,
    val activePaper: QuestionPaperAnalysis? = null,
    val studentDetails: StudentDetails = StudentDetails(),
    val omrState: OmrExamState = OmrExamState(),
    val scannerState: ScannerUiState = ScannerUiState(),
    val evaluationUiState: EvaluationUiState = EvaluationUiState.Idle,
    val evaluationProgress: String = "",
    val activeRecord: ExamAttemptRecord? = null,
    val viewingFromHistory: Boolean = false,
    val activeToastMessage: String? = null,
    val isExamRestored: Boolean = false
)

class ExamViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val db = AppDatabase.getInstance(context)
    private val repository = ExamRepository(context, db.examRecordDao(), db.activeExamDao())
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
    private var analysisJob: Job? = null
    private var currentAttemptId: String = UUID.randomUUID().toString()
    private var lastAutoScanAttemptMs = 0L
    private var wentBackgroundAtExam = false

    // Persisted monotonic + wall timestamps for active exam
    private var examStartWallTimeMs: Long = 0L
    private var examStartElapsedMs: Long = 0L
    private var totalPausedDurationMs: Long = 0L
    private var pauseStartWallTimeMs: Long = 0L
    private var pauseStartElapsedMs: Long = 0L
    private var currentSavedPdfPath: String? = null
    private var currentSavedPdfFileName: String = ""

    @Volatile
    private var restoreChecked = false

    @Volatile
    private var restoredIntoExamFlow = false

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
        restoreActiveExamIfAny()
    }

    private fun computeDurationMs(
        startWallMs: Long,
        startElapsedMs: Long,
        nowWallMs: Long,
        nowElapsedMs: Long
    ): Long {
        if (startElapsedMs > 0L && nowElapsedMs >= startElapsedMs) {
            return (nowElapsedMs - startElapsedMs).coerceAtLeast(0L)
        }
        return if (startWallMs > 0L) (nowWallMs - startWallMs).coerceAtLeast(0L) else 0L
    }

    private fun computeCurrentElapsedSeconds(
        nowWallMs: Long = System.currentTimeMillis(),
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ): Int {
        val rawTotalMs = if (_uiState.value.omrState.isPaused && pauseStartWallTimeMs > 0L) {
            computeDurationMs(examStartWallTimeMs, examStartElapsedMs, pauseStartWallTimeMs, pauseStartElapsedMs)
        } else {
            computeDurationMs(examStartWallTimeMs, examStartElapsedMs, nowWallMs, nowElapsedMs)
        }
        val activeMs = (rawTotalMs - totalPausedDurationMs).coerceAtLeast(0L)
        return (activeMs / 1000L).toInt().coerceIn(0, AppConfig.EXAM_TOTAL_SECONDS)
    }

    private fun scheduleAlarmForRemainingExam() {
        val remainingSec = (AppConfig.EXAM_TOTAL_SECONDS - computeCurrentElapsedSeconds()).coerceAtLeast(0)
        if (remainingSec > 0 && !_uiState.value.omrState.isPaused && !_uiState.value.omrState.isOmrPermanentlyLocked) {
            ExamAlarmScheduler.scheduleExamEndAlarm(
                context = context,
                triggerAtWallTimeMs = System.currentTimeMillis() + remainingSec * 1000L
            )
        }
    }

    private fun restoreActiveExamIfAny() {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { repository.getActiveExam() }.getOrNull()
            }
            if (saved == null) {
                restoreChecked = true
                return@launch
            }

            val paper = runCatching { QuestionPaperAnalysis.fromJsonString(saved.paperJson) }.getOrNull()
            val student = runCatching { StudentDetails.fromJsonString(saved.studentJson) }.getOrNull()
            if (paper == null || student == null) {
                withContext(Dispatchers.IO) { repository.clearActiveExam() }
                restoreChecked = true
                return@launch
            }

            val answers = omrMapFromJson(saved.omrAnswersJson)
            val changeCounts = omrIntMapFromJson(saved.omrChangeCountsJson)
            val scannedPaths = pathsListFromJson(saved.scannedPathsJson)
                .filter { File(it).exists() }
            val scannedPages = scannedPaths.mapIndexed { idx, path ->
                ScannedPage(pageNumber = idx + 1, filePath = path, sharpnessScore = 100.0)
            }

            currentAttemptId = saved.attemptId
            examStartWallTimeMs = saved.examStartWallTimeMs
            examStartElapsedMs = saved.examStartElapsedMs
            totalPausedDurationMs = saved.totalPausedDurationMs
            pauseStartWallTimeMs = saved.pauseStartWallTimeMs
            pauseStartElapsedMs = saved.pauseStartElapsedMs
            currentSavedPdfPath = saved.savedPdfPath?.takeIf { File(it).exists() }
            currentSavedPdfFileName = saved.savedPdfFileName

            val displayWidthPx = context.resources.displayMetrics.widthPixels.coerceAtLeast(720)
            if (saved.phase == ActiveExamEntity.PHASE_OMR_EXAM && currentSavedPdfPath != null) {
                pdfRendererHolder?.close()
                pdfRendererHolder = withContext(Dispatchers.IO) {
                    ImageAndPdfUtils.PdfRendererHolder.fromFile(File(currentSavedPdfPath!!))
                }
                pdfRendererHolder?.let { holder ->
                    viewModelScope.launch(Dispatchers.IO) {
                        holder.preRenderFirstPages(displayWidthPx)
                    }
                }
            }

            val nowWall = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            var restoredPaused = saved.isPaused
            var restoredPauseRemainingSec = 0

            if (restoredPaused) {
                val pausedMs = computeDurationMs(pauseStartWallTimeMs, pauseStartElapsedMs, nowWall, nowElapsed)
                val maxPauseMs = AppConfig.MAX_PAUSE_DURATION_SECONDS * 1000L
                if (pausedMs >= maxPauseMs) {
                    // Pause expired while app was closed
                    totalPausedDurationMs += maxPauseMs
                    restoredPaused = false
                    pauseStartWallTimeMs = 0L
                    pauseStartElapsedMs = 0L
                    restoredPauseRemainingSec = 0
                } else {
                    restoredPauseRemainingSec = ((maxPauseMs - pausedMs) / 1000L).toInt().coerceAtLeast(1)
                }
            }

            val rawTotalMs = if (restoredPaused && pauseStartWallTimeMs > 0L) {
                computeDurationMs(examStartWallTimeMs, examStartElapsedMs, pauseStartWallTimeMs, pauseStartElapsedMs)
            } else {
                computeDurationMs(examStartWallTimeMs, examStartElapsedMs, nowWall, nowElapsed)
            }
            val elapsedSec = ((rawTotalMs - totalPausedDurationMs).coerceAtLeast(0L) / 1000L)
                .toInt()
                .coerceIn(0, AppConfig.EXAM_TOTAL_SECONDS)

            val expired = elapsedSec >= AppConfig.EXAM_TOTAL_SECONDS || saved.pendingAutoSubmit
            val baseOmr = OmrExamState(
                totalQuestions = saved.totalQuestions.coerceIn(1, 200),
                lockedAnswers = answers,
                omrChangeCounts = changeCounts,
                selectedTab = saved.selectedTab.coerceIn(0, 1),
                elapsedSeconds = elapsedSec,
                pausesRemaining = saved.pausesRemaining.coerceIn(0, AppConfig.MAX_EMERGENCY_PAUSES),
                isPaused = restoredPaused,
                pauseRemainingSeconds = restoredPauseRemainingSec,
                isTimeUpAlertActive = elapsedSec >= AppConfig.EXAM_WARNING_ELAPSED_SECONDS,
                backgroundViolations = saved.backgroundViolations,
                showBackgroundWarning = false,
                isOmrPermanentlyLocked = saved.phase != ActiveExamEntity.PHASE_OMR_EXAM || expired,
                pendingAutoSubmit = saved.pendingAutoSubmit || expired
            )

            val restoredUploaded = currentSavedPdfPath?.let { path ->
                val f = File(path)
                UploadedPaperFile(
                    uriString = Uri.fromFile(f).toString(),
                    fileName = currentSavedPdfFileName.ifBlank { f.name },
                    mimeType = "application/pdf",
                    sizeBytes = f.length()
                )
            }

            restoredIntoExamFlow = true
            restoreChecked = true

            when {
                saved.phase == ActiveExamEntity.PHASE_EVALUATION_WAITING || (saved.phase == ActiveExamEntity.PHASE_OMR_EXAM && expired) -> {
                    ExamAlarmScheduler.cancelExamEndAlarm(context)
                    val message = if (scannedPages.isEmpty() && paper.questions.any { !it.type.contains("MCQ", true) }) {
                        if (expired) {
                            "3h 20m ended while the app was closed. Your OMR answers are saved. Scan notebook pages or tap Evaluate to continue."
                        } else {
                            "Your answers are saved. Scan notebook pages or tap Evaluate to continue."
                        }
                    } else if (expired) {
                        "3h 20m ended while the app was closed. Your answers are saved. Tap Evaluate to get your result."
                    } else {
                        "Your answers and ${scannedPages.size} scanned page(s) are saved. Tap Evaluate to continue."
                    }
                    _uiState.update {
                        it.copy(
                            currentScreen = ExamScreen.EVALUATION_WAITING,
                            activePaper = paper,
                            paperValidation = PaperValidationUiState.Accepted(paper),
                            studentDetails = student,
                            uploadedFile = restoredUploaded,
                            savedPdfPath = currentSavedPdfPath,
                            omrState = baseOmr.copy(
                                isPaused = false,
                                isTimeUpAlertActive = false,
                                isOmrPermanentlyLocked = true,
                                pendingAutoSubmit = true
                            ),
                            scannerState = ScannerUiState(
                                pages = scannedPages,
                                showReviewStep = scannedPages.isNotEmpty(),
                                statusMessage = "${scannedPages.size} saved page(s)"
                            ),
                            evaluationUiState = EvaluationUiState.Error(message),
                            evaluationProgress = "",
                            isExamRestored = true,
                            activeToastMessage = "Unfinished exam restored."
                        )
                    }
                    persistActiveExam(phaseOverride = ActiveExamEntity.PHASE_EVALUATION_WAITING, pendingAutoSubmitOverride = true)
                }

                saved.phase == ActiveExamEntity.PHASE_NOTEBOOK_SCANNER -> {
                    ExamAlarmScheduler.cancelExamEndAlarm(context)
                    _uiState.update {
                        it.copy(
                            currentScreen = ExamScreen.NOTEBOOK_SCANNER,
                            activePaper = paper,
                            paperValidation = PaperValidationUiState.Accepted(paper),
                            studentDetails = student,
                            uploadedFile = restoredUploaded,
                            savedPdfPath = currentSavedPdfPath,
                            omrState = baseOmr.copy(
                                isPaused = false,
                                isTimeUpAlertActive = false,
                                isOmrPermanentlyLocked = true
                            ),
                            scannerState = ScannerUiState(
                                pages = scannedPages,
                                statusMessage = if (scannedPages.isEmpty()) {
                                    "Point rear camera at a handwritten notebook page"
                                } else {
                                    "${scannedPages.size} saved page(s) ready"
                                }
                            ),
                            isExamRestored = true,
                            activeToastMessage = "Restored your notebook scan session."
                        )
                    }
                }

                else -> {
                    _uiState.update {
                        it.copy(
                            currentScreen = ExamScreen.OMR_EXAM,
                            activePaper = paper,
                            paperValidation = PaperValidationUiState.Accepted(paper),
                            studentDetails = student,
                            uploadedFile = restoredUploaded,
                            savedPdfPath = currentSavedPdfPath,
                            omrState = baseOmr,
                            isExamRestored = true,
                            activeToastMessage = "Exam restored right where you left off."
                        )
                    }
                    if (restoredPaused) {
                        startPauseCountdownLoop()
                    } else {
                        scheduleAlarmForRemainingExam()
                    }
                    startExamTimerLoop()
                    persistActiveExam(phaseOverride = ActiveExamEntity.PHASE_OMR_EXAM)
                }
            }
        }
    }

    private fun phaseForScreen(screen: ExamScreen): String? = when (screen) {
        ExamScreen.OMR_EXAM -> ActiveExamEntity.PHASE_OMR_EXAM
        ExamScreen.NOTEBOOK_SCANNER -> ActiveExamEntity.PHASE_NOTEBOOK_SCANNER
        ExamScreen.EVALUATION_WAITING -> ActiveExamEntity.PHASE_EVALUATION_WAITING
        else -> null
    }

    private fun persistActiveExam(
        phaseOverride: String? = null,
        pendingAutoSubmitOverride: Boolean? = null
    ) {
        val state = _uiState.value
        val paper = state.activePaper ?: return
        val phase = phaseOverride ?: phaseForScreen(state.currentScreen) ?: return
        val snapshot = ActiveExamEntity(
            id = ActiveExamEntity.SINGLETON_ID,
            attemptId = currentAttemptId,
            phase = phase,
            paperJson = paper.toJsonString(),
            studentJson = state.studentDetails.toJsonString(),
            savedPdfPath = currentSavedPdfPath,
            savedPdfFileName = currentSavedPdfFileName,
            omrAnswersJson = omrMapToJson(state.omrState.lockedAnswers),
            omrChangeCountsJson = omrIntMapToJson(state.omrState.omrChangeCounts),
            examStartWallTimeMs = examStartWallTimeMs,
            examStartElapsedMs = examStartElapsedMs,
            totalPausedDurationMs = totalPausedDurationMs,
            isPaused = state.omrState.isPaused,
            pauseStartWallTimeMs = pauseStartWallTimeMs,
            pauseStartElapsedMs = pauseStartElapsedMs,
            pausesRemaining = state.omrState.pausesRemaining,
            backgroundViolations = state.omrState.backgroundViolations,
            selectedTab = state.omrState.selectedTab,
            scannedPathsJson = pathsListToJson(state.scannerState.pages.map { it.filePath }),
            totalQuestions = state.omrState.totalQuestions,
            pendingAutoSubmit = pendingAutoSubmitOverride ?: state.omrState.pendingAutoSubmit,
            updatedAtMillis = System.currentTimeMillis()
        )
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.saveActiveExam(snapshot) }
                .onFailure { Log.e("ExamViewModel", "Failed to save active exam", it) }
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
                    keyTestResult = if (result.isSuccess) {
                        "Success! Model and API key are valid."
                    } else {
                        "Failed: ${result.exceptionOrNull()?.localizedMessage}"
                    }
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
        if (restoredIntoExamFlow) return
        if (!restoreChecked) {
            viewModelScope.launch {
                while (!restoreChecked) {
                    delay(40L)
                }
                if (!restoredIntoExamFlow && _uiState.value.currentScreen == ExamScreen.WELCOME) {
                    val nextScreen = if (repository.hasSeenIntro()) ExamScreen.HOME else ExamScreen.INTRO
                    _uiState.update { it.copy(currentScreen = nextScreen) }
                }
            }
            return
        }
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
        analysisJob?.cancel()
        ExamAlarmScheduler.cancelExamEndAlarm(context)
        currentAttemptId = UUID.randomUUID().toString()
        pdfRendererHolder?.close()
        pdfRendererHolder = null
        deleteSavedPdfFile()
        examStartWallTimeMs = 0L
        examStartElapsedMs = 0L
        totalPausedDurationMs = 0L
        pauseStartWallTimeMs = 0L
        pauseStartElapsedMs = 0L
        currentSavedPdfFileName = ""

        _uiState.update {
            it.copy(
                currentScreen = ExamScreen.UPLOAD_PAPER,
                uploadedFile = null,
                savedPdfPath = null,
                uploadPreviewBitmap = null,
                uploadError = null,
                paperAnalysisProgress = "",
                paperValidation = PaperValidationUiState.Idle,
                activePaper = null,
                studentDetails = StudentDetails(),
                omrState = OmrExamState(),
                scannerState = ScannerUiState(),
                evaluationUiState = EvaluationUiState.Idle,
                evaluationProgress = "",
                activeRecord = null,
                viewingFromHistory = false,
                isExamRestored = false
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
            ExamScreen.STUDENT_DETAILS -> {
                val target = if (_uiState.value.paperValidation is PaperValidationUiState.Accepted) {
                    ExamScreen.PAPER_VALIDATION
                } else {
                    ExamScreen.UPLOAD_PAPER
                }
                _uiState.update { it.copy(currentScreen = target) }
            }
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
        analysisJob?.cancel()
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

            val isPdf = meta.mimeType == "application/pdf" || meta.fileName.lowercase().endsWith(".pdf")

            // Copy PDF to private storage immediately so it survives tab switches & app restarts
            val copiedPdfFile: File? = if (isPdf) {
                withContext(Dispatchers.IO) {
                    deleteSavedPdfFile()
                    ImageAndPdfUtils.copyPdfToPrivateStorage(context, uri, currentAttemptId)
                }
            } else {
                null
            }
            currentSavedPdfPath = copiedPdfFile?.absolutePath
            currentSavedPdfFileName = meta.fileName

            val preview = withContext(Dispatchers.IO) {
                if (isPdf) {
                    val sourceUri = copiedPdfFile?.let { Uri.fromFile(it) } ?: uri
                    ImageAndPdfUtils.renderPdfFirstPagePreview(context, sourceUri)
                } else {
                    ImageAndPdfUtils.decodeSampledBitmap(context, uri, 800)
                }
            }

            _uiState.update {
                it.copy(
                    uploadedFile = meta,
                    savedPdfPath = currentSavedPdfPath,
                    uploadPreviewBitmap = preview,
                    uploadError = null
                )
            }

            // Open PdfRenderer once in background and pre-render first 2 pages before exam starts
            if (isPdf) {
                pdfRendererHolder?.close()
                val displayWidthPx = context.resources.displayMetrics.widthPixels.coerceAtLeast(720)
                pdfRendererHolder = withContext(Dispatchers.IO) {
                    copiedPdfFile?.let { ImageAndPdfUtils.PdfRendererHolder.fromFile(it) }
                        ?: ImageAndPdfUtils.PdfRendererHolder.fromUri(context, uri, currentAttemptId)
                }
                pdfRendererHolder?.let { holder ->
                    viewModelScope.launch(Dispatchers.IO) {
                        holder.preRenderFirstPages(displayWidthPx)
                    }
                }
            } else {
                pdfRendererHolder?.close()
                pdfRendererHolder = null
            }

            // Start AI paper analysis immediately in background while student can enter details
            startBackgroundPaperAnalysis(copiedPdfFile?.let { Uri.fromFile(it) } ?: uri, meta)
        }
    }

    private fun startBackgroundPaperAnalysis(uri: Uri, meta: UploadedPaperFile) {
        if (!networkMonitor.recheck()) {
            _uiState.update {
                it.copy(
                    paperValidation = PaperValidationUiState.Error("No internet connection. Connect to analyse the paper."),
                    paperAnalysisProgress = ""
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                paperValidation = PaperValidationUiState.Checking,
                paperAnalysisProgress = "Reading document..."
            )
        }

        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            try {
                val (bytes, sendMime) = withContext(Dispatchers.IO) {
                    if (meta.mimeType.startsWith("image/")) {
                        val bmp = ImageAndPdfUtils.decodeSampledBitmap(context, uri, 1600)
                            ?: throw FriendlyAiException("Could not read image file.")
                        val out = java.io.ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
                        out.toByteArray() to "image/jpeg"
                    } else {
                        val localPath = currentSavedPdfPath
                        val raw = if (!localPath.isNullOrBlank() && File(localPath).exists()) {
                            File(localPath).readBytes()
                        } else {
                            ImageAndPdfUtils.readFileBytes(context, uri)
                        } ?: throw FriendlyAiException("Could not read PDF file.")
                        raw to "application/pdf"
                    }
                }

                val analysis = geminiService.validateAndExtractPaper(bytes, sendMime, meta.fileName) { progress ->
                    _uiState.update { it.copy(paperAnalysisProgress = progress) }
                }

                if (analysis.isQuestionPaper) {
                    _uiState.update { state ->
                        state.copy(
                            activePaper = analysis,
                            paperValidation = PaperValidationUiState.Accepted(analysis),
                            paperAnalysisProgress = "Paper verified & answer key ready.",
                            studentDetails = state.studentDetails.copy(
                                studentClass = state.studentDetails.studentClass.ifBlank {
                                    analysis.studentClass.filter { ch -> ch.isDigit() }
                                },
                                boardOrMedium = state.studentDetails.boardOrMedium.ifBlank {
                                    listOf(analysis.boardOrExam, analysis.language)
                                        .filter { s -> s.isNotBlank() }
                                        .joinToString(" / ")
                                }
                            )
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
            } catch (e: CancellationException) {
                throw e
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
        analysisJob?.cancel()
        pdfRendererHolder?.close()
        pdfRendererHolder = null
        deleteSavedPdfFile()
        currentSavedPdfFileName = ""
        _uiState.update {
            it.copy(
                uploadedFile = null,
                savedPdfPath = null,
                uploadPreviewBitmap = null,
                uploadError = null,
                paperAnalysisProgress = "",
                paperValidation = PaperValidationUiState.Idle,
                activePaper = null,
                currentScreen = ExamScreen.UPLOAD_PAPER
            )
        }
    }

    fun analyseUploadedPaper() {
        val file = _uiState.value.uploadedFile ?: return
        val currentVal = _uiState.value.paperValidation
        _uiState.update { it.copy(currentScreen = ExamScreen.PAPER_VALIDATION) }
        if (currentVal is PaperValidationUiState.Accepted || currentVal is PaperValidationUiState.Checking) {
            return
        }
        val sourceUri = currentSavedPdfPath?.takeIf { File(it).exists() }?.let { Uri.fromFile(File(it)) }
            ?: Uri.parse(file.uriString)
        startBackgroundPaperAnalysis(sourceUri, file)
    }

    fun proceedToDetailsFromUpload() {
        if (_uiState.value.uploadedFile == null) return
        _uiState.update { it.copy(currentScreen = ExamScreen.STUDENT_DETAILS) }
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

    fun retryBackgroundPaperAnalysis() {
        val file = _uiState.value.uploadedFile ?: return
        val sourceUri = currentSavedPdfPath?.takeIf { File(it).exists() }?.let { Uri.fromFile(File(it)) }
            ?: Uri.parse(file.uriString)
        startBackgroundPaperAnalysis(sourceUri, file)
    }

    fun startOmrExam() {
        val details = _uiState.value.studentDetails
        if (!details.isComplete()) {
            showToast("Please fill in every required field.")
            return
        }
        val paper = _uiState.value.activePaper
        if (paper == null) {
            if (_uiState.value.paperValidation is PaperValidationUiState.Checking) {
                _uiState.update { it.copy(currentScreen = ExamScreen.PAPER_VALIDATION) }
                showToast("Finishing paper verification before starting exam...")
            } else {
                analyseUploadedPaper()
            }
            return
        }
        val qCount = paper.totalQuestions.takeIf { it in 1..200 } ?: AppConfig.DEFAULT_QUESTION_COUNT

        wentBackgroundAtExam = false
        examStartWallTimeMs = System.currentTimeMillis()
        examStartElapsedMs = SystemClock.elapsedRealtime()
        totalPausedDurationMs = 0L
        pauseStartWallTimeMs = 0L
        pauseStartElapsedMs = 0L

        _uiState.update {
            it.copy(
                currentScreen = ExamScreen.OMR_EXAM,
                omrState = OmrExamState(
                    totalQuestions = qCount,
                    lockedAnswers = emptyMap(),
                    omrChangeCounts = emptyMap(),
                    selectedTab = 0,
                    elapsedSeconds = 0,
                    pausesRemaining = AppConfig.MAX_EMERGENCY_PAUSES,
                    isPaused = false,
                    pauseRemainingSeconds = 0,
                    isTimeUpAlertActive = false,
                    backgroundViolations = 0,
                    showBackgroundWarning = false,
                    isOmrPermanentlyLocked = false,
                    pendingAutoSubmit = false
                )
            )
        }
        scheduleAlarmForRemainingExam()
        persistActiveExam(phaseOverride = ActiveExamEntity.PHASE_OMR_EXAM, pendingAutoSubmitOverride = false)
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

                val nextElapsed = computeCurrentElapsedSeconds()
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

    fun setExamTab(tabIndex: Int) {
        val safeTab = tabIndex.coerceIn(0, 1)
        if (_uiState.value.omrState.selectedTab == safeTab) return
        _uiState.update {
            it.copy(omrState = it.omrState.copy(selectedTab = safeTab))
        }
        persistActiveExam()
    }

    /**
     * One-change-per-question OMR rule:
     * - First tap selects the bubble with changeCount = 0 ("Change left").
     * - Tapping the already-selected option does nothing and does NOT consume the change.
     * - Changing to a different option when changeCount == 0 updates the answer and sets changeCount = 1 ("Locked").
     * - Once changeCount >= MAX_OMR_CHANGES_PER_QUESTION, the row is permanently locked.
     */
    fun lockOmrAnswer(questionNumber: Int, option: String) {
        var didChange = false
        _uiState.update { state ->
            val omr = state.omrState
            if (omr.isOmrPermanentlyLocked || omr.isPaused) return@update state
            val currentOption = omr.lockedAnswers[questionNumber]
            val currentChanges = omr.omrChangeCounts[questionNumber] ?: 0
            if (currentChanges >= AppConfig.MAX_OMR_CHANGES_PER_QUESTION) return@update state

            if (currentOption == null) {
                didChange = true
                state.copy(
                    omrState = omr.copy(
                        lockedAnswers = omr.lockedAnswers + (questionNumber to option),
                        omrChangeCounts = omr.omrChangeCounts + (questionNumber to 0)
                    )
                )
            } else if (currentOption.equals(option, ignoreCase = true)) {
                state
            } else {
                didChange = true
                state.copy(
                    omrState = omr.copy(
                        lockedAnswers = omr.lockedAnswers + (questionNumber to option),
                        omrChangeCounts = omr.omrChangeCounts + (questionNumber to (currentChanges + 1))
                    )
                )
            }
        }
        if (didChange) {
            persistActiveExam()
        }
    }

    fun requestEmergencyPause() {
        val omr = _uiState.value.omrState
        if (omr.isPaused || omr.isOmrPermanentlyLocked) return
        if (omr.pausesRemaining <= 0) {
            showToast("All ${AppConfig.MAX_EMERGENCY_PAUSES} emergency pauses have been used.")
            return
        }

        pauseStartWallTimeMs = System.currentTimeMillis()
        pauseStartElapsedMs = SystemClock.elapsedRealtime()
        ExamAlarmScheduler.cancelExamEndAlarm(context)

        _uiState.update {
            it.copy(
                omrState = it.omrState.copy(
                    isPaused = true,
                    pausesRemaining = (it.omrState.pausesRemaining - 1).coerceAtLeast(0),
                    pauseRemainingSeconds = AppConfig.MAX_PAUSE_DURATION_SECONDS
                )
            )
        }
        persistActiveExam()
        startPauseCountdownLoop()
    }

    private fun startPauseCountdownLoop() {
        pauseTimerJob?.cancel()
        pauseTimerJob = viewModelScope.launch {
            while (true) {
                delay(1_000L)
                val current = _uiState.value.omrState
                if (!current.isPaused || current.isOmrPermanentlyLocked) break
                val pausedMs = computeDurationMs(
                    pauseStartWallTimeMs,
                    pauseStartElapsedMs,
                    System.currentTimeMillis(),
                    SystemClock.elapsedRealtime()
                )
                val remaining = (AppConfig.MAX_PAUSE_DURATION_SECONDS - (pausedMs / 1000L).toInt()).coerceAtLeast(0)
                if (remaining <= 0) {
                    resumeFromEmergencyPause()
                    break
                } else {
                    _uiState.update {
                        it.copy(omrState = it.omrState.copy(pauseRemainingSeconds = remaining))
                    }
                }
            }
        }
    }

    fun resumeFromEmergencyPause() {
        pauseTimerJob?.cancel()
        if (_uiState.value.omrState.isPaused && pauseStartWallTimeMs > 0L) {
            val pausedMs = computeDurationMs(
                pauseStartWallTimeMs,
                pauseStartElapsedMs,
                System.currentTimeMillis(),
                SystemClock.elapsedRealtime()
            ).coerceAtMost(AppConfig.MAX_PAUSE_DURATION_SECONDS * 1000L)
            totalPausedDurationMs += pausedMs
        }
        pauseStartWallTimeMs = 0L
        pauseStartElapsedMs = 0L

        _uiState.update {
            it.copy(
                omrState = it.omrState.copy(
                    isPaused = false,
                    pauseRemainingSeconds = 0,
                    elapsedSeconds = computeCurrentElapsedSeconds()
                )
            )
        }
        scheduleAlarmForRemainingExam()
        persistActiveExam()
    }

    fun onAppBackgroundedDuringExam() {
        val state = _uiState.value
        if (state.currentScreen == ExamScreen.OMR_EXAM &&
            !state.omrState.isPaused &&
            !state.omrState.isOmrPermanentlyLocked
        ) {
            wentBackgroundAtExam = true
            persistActiveExam()
        }
    }

    fun onAppResumedDuringExam() {
        val state = _uiState.value
        if (state.currentScreen != ExamScreen.OMR_EXAM) return

        // Refresh timer immediately in case device slept or wall clock changed
        val currentElapsed = computeCurrentElapsedSeconds()
        if (!state.omrState.isPaused && currentElapsed >= AppConfig.EXAM_TOTAL_SECONDS) {
            submitOmrAndLock(autoSubmitted = true)
            return
        }

        if (wentBackgroundAtExam && !state.omrState.isPaused && !state.omrState.isOmrPermanentlyLocked) {
            wentBackgroundAtExam = false
            _uiState.update {
                it.copy(
                    omrState = it.omrState.copy(
                        elapsedSeconds = currentElapsed,
                        backgroundViolations = it.omrState.backgroundViolations + 1,
                        showBackgroundWarning = true
                    )
                )
            }
            persistActiveExam()
        } else {
            _uiState.update {
                it.copy(omrState = it.omrState.copy(elapsedSeconds = currentElapsed))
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
        ExamAlarmScheduler.cancelExamEndAlarm(context)
        val lockedAnswers = _uiState.value.omrState.lockedAnswers
        repository.saveLockedOmrSnapshot(currentAttemptId, lockedAnswers)

        val nextScreen = if (autoSubmitted && _uiState.value.scannerState.pages.isEmpty() &&
            (_uiState.value.activePaper?.questions?.none { !it.type.contains("MCQ", true) } == true)
        ) {
            ExamScreen.EVALUATION_WAITING
        } else {
            ExamScreen.NOTEBOOK_SCANNER
        }

        _uiState.update {
            it.copy(
                omrState = it.omrState.copy(
                    isOmrPermanentlyLocked = true,
                    isPaused = false,
                    isTimeUpAlertActive = false,
                    pendingAutoSubmit = autoSubmitted
                ),
                currentScreen = nextScreen,
                evaluationUiState = if (nextScreen == ExamScreen.EVALUATION_WAITING) {
                    EvaluationUiState.Error("3h 20m reached. Your OMR answers are saved. Tap Evaluate to get your result.")
                } else {
                    it.evaluationUiState
                },
                activeToastMessage = if (autoSubmitted) {
                    "3h 20m reached. OMR auto-submitted and locked."
                } else {
                    "OMR locked. Now scan your notebook pages."
                }
            )
        }
        persistActiveExam(
            phaseOverride = phaseForScreen(nextScreen),
            pendingAutoSubmitOverride = autoSubmitted
        )
    }

    fun goToScannerFromEvaluation() {
        _uiState.update {
            it.copy(
                currentScreen = ExamScreen.NOTEBOOK_SCANNER,
                evaluationUiState = EvaluationUiState.Idle,
                scannerState = it.scannerState.copy(showReviewStep = false)
            )
        }
        persistActiveExam(phaseOverride = ActiveExamEntity.PHASE_NOTEBOOK_SCANNER)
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
        val safeBitmap = ImageAndPdfUtils.downscaleBitmap(frameBitmap, 1600)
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
            val safeBitmap = ImageAndPdfUtils.downscaleBitmap(rawBitmap, 1600)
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
                quality = 80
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
        persistActiveExam(phaseOverride = ActiveExamEntity.PHASE_NOTEBOOK_SCANNER)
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
        persistActiveExam(phaseOverride = ActiveExamEntity.PHASE_NOTEBOOK_SCANNER)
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
        val writtenQuestions = paper.questions.filter { !it.type.contains("MCQ", true) }
        if (writtenQuestions.isNotEmpty() && state.scannerState.pages.isEmpty() && !state.omrState.pendingAutoSubmit) {
            showToast("Capture at least 1 notebook page before continuing.")
            return
        }
        if (writtenQuestions.isNotEmpty() && state.scannerState.pages.isNotEmpty() && !networkMonitor.recheck()) {
            _uiState.update {
                it.copy(
                    isOnline = false,
                    currentScreen = ExamScreen.EVALUATION_WAITING,
                    evaluationUiState = EvaluationUiState.Error(
                        "No internet connection. Your answers and notebook pages are saved — connect and tap Retry."
                    )
                )
            }
            persistActiveExam(phaseOverride = ActiveExamEntity.PHASE_EVALUATION_WAITING)
            return
        }

        _uiState.update {
            it.copy(
                currentScreen = ExamScreen.EVALUATION_WAITING,
                evaluationUiState = EvaluationUiState.Evaluating,
                evaluationProgress = "Grading OMR answers with exact answer key..."
            )
        }
        persistActiveExam(phaseOverride = ActiveExamEntity.PHASE_EVALUATION_WAITING)

        viewModelScope.launch {
            try {
                // Grade MCQs purely in code using normalized option letters (zero AI quota)
                val omrAnswers = state.omrState.lockedAnswers
                var omrScoredMarks = 0.0
                val omrMistakes = mutableListOf<ExamMistake>()

                val mcqQuestions = paper.questions.filter { it.type.contains("MCQ", true) }

                mcqQuestions.forEach { q ->
                    val studentNorm = GeminiExamService.normalizeMcqOption(omrAnswers[q.number].orEmpty())
                    val correctNorm = GeminiExamService.normalizeMcqOption(q.correctAnswer)
                    if (studentNorm.isNotBlank() && studentNorm == correctNorm) {
                        omrScoredMarks += q.marks.toDouble()
                    } else {
                        val displayStudent = studentNorm.ifBlank { omrAnswers[q.number]?.trim().orEmpty() }.ifBlank { "Not attempted" }
                        val displayCorrect = correctNorm.ifBlank { q.correctAnswer.trim() }
                        omrMistakes.add(
                            ExamMistake(
                                questionNumber = q.number.toString(),
                                studentAnswer = displayStudent,
                                correctAnswer = displayCorrect,
                                explanation = "Correct option was $displayCorrect.",
                                marksLost = q.marks.toDouble()
                            )
                        )
                    }
                }

                // Decode scanned pages at max 1600px JPEG-ready resolution for written evaluation
                val bitmaps = withContext(Dispatchers.IO) {
                    state.scannerState.pages.mapNotNull { page ->
                        ImageAndPdfUtils.decodeBitmapFromFile(page.filePath, maxDim = 1600)
                    }
                }

                val writtenResult = geminiService.evaluateWrittenAnswers(
                    paper = paper,
                    writtenQuestions = writtenQuestions,
                    scannedBitmaps = bitmaps
                ) { progressMsg ->
                    _uiState.update { it.copy(evaluationProgress = progressMsg) }
                }

                val totalPossible = paper.totalMarks.toDouble().coerceAtLeast(1.0)
                val totalScored = (omrScoredMarks + writtenResult.scoredMarks).coerceIn(0.0, totalPossible)
                val totalLost = (totalPossible - totalScored).coerceAtLeast(0.0)

                val combinedMistakes = omrMistakes + writtenResult.mistakes
                val combinedGoodAnswers = (
                    listOf("OMR section graded accurately (${formatMarks(omrScoredMarks)} marks).") +
                        writtenResult.goodAnswers
                    ).distinct()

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

                // Save final record to history FIRST, then clear active_exam!
                repository.saveAttempt(record)
                repository.clearActiveExam()
                ExamAlarmScheduler.cancelExamEndAlarm(context)

                pdfRendererHolder?.close()
                pdfRendererHolder = null
                deleteSavedPdfFile()

                _uiState.update {
                    it.copy(
                        activeRecord = record,
                        savedPdfPath = null,
                        evaluationUiState = EvaluationUiState.Idle,
                        evaluationProgress = "",
                        currentScreen = ExamScreen.RESULT,
                        viewingFromHistory = false,
                        isExamRestored = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: FriendlyAiException) {
                _uiState.update {
                    it.copy(
                        evaluationUiState = EvaluationUiState.Error(
                            (e.message ?: "Evaluation failed.") + " Your answers are safely saved — tap Retry anytime."
                        ),
                        evaluationProgress = ""
                    )
                }
            } catch (e: Exception) {
                Log.e("ExamViewModel", "Evaluation failed", e)
                _uiState.update {
                    it.copy(
                        evaluationUiState = EvaluationUiState.Error(
                            (e.localizedMessage ?: "Failed to evaluate exam.") + " Your answers are safely saved — tap Retry anytime."
                        ),
                        evaluationProgress = ""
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

    private fun deleteSavedPdfFile() {
        val path = currentSavedPdfPath
        if (!path.isNullOrBlank()) {
            runCatching { File(path).delete() }
        }
        currentSavedPdfPath = null
    }

    override fun onCleared() {
        super.onCleared()
        stopExamTimers()
        analysisJob?.cancel()
        pdfRendererHolder?.close()
        pdfRendererHolder = null
        networkMonitor.unregister()
    }
}
