package com.example

import android.app.Application
import android.content.Context
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ExamScreen
import com.example.ui.components.NoInternetScreen
import com.example.ui.screens.CertificateScreen
import com.example.ui.screens.EvaluationWaitingScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.IntroScreens
import com.example.ui.screens.NotebookScannerScreen
import com.example.ui.screens.OmrExamScreen
import com.example.ui.screens.PaperValidationScreen
import com.example.ui.screens.ResultScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudentDetailsScreen
import com.example.ui.screens.UploadPaperScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.FutureDropTheme
import com.example.utils.LockScreenOrientation
import com.example.viewmodel.ExamViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FutureDropTheme {
                FutureDropRoot()
            }
        }
    }
}

@Composable
fun FutureDropRoot() {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val viewModel: ExamViewModel = viewModel(
        factory = viewModelFactory {
            addInitializer(ExamViewModel::class) {
                ExamViewModel(application = app)
            }
        }
    )
    FutureDropApp(viewModel = viewModel)
}

@Composable
fun FutureDropApp(viewModel: ExamViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val history by viewModel.historyRecords.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.activeToastMessage) {
        val msg = uiState.activeToastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.showToast(null)
        }
    }

    if (uiState.currentScreen != ExamScreen.CERTIFICATE) {
        LockScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
    }

    val requiresLiveInternet = when (uiState.currentScreen) {
        ExamScreen.PAPER_VALIDATION -> uiState.paperValidation is com.example.viewmodel.PaperValidationUiState.Checking
        else -> false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (!uiState.isOnline && requiresLiveInternet) {
            NoInternetScreen(onRetry = viewModel::recheckInternet)
        } else {
            Crossfade(
                targetState = uiState.currentScreen,
                animationSpec = tween(260),
                label = "future_drop_screen_transition"
            ) { screen ->
                when (screen) {
                    ExamScreen.WELCOME -> {
                        WelcomeScreen(onFinished = viewModel::onWelcomeFinished)
                    }

                    ExamScreen.INTRO -> {
                        IntroScreens(onComplete = viewModel::onIntroCompleted)
                    }

                    ExamScreen.HOME -> {
                        HomeScreen(
                            history = history,
                            hasApiKey = uiState.apiKey.isNotBlank(),
                            onStartExam = viewModel::startNewExamFlow,
                            onOpenSettings = viewModel::openSettings,
                            onOpenRecord = viewModel::openHistoryRecord,
                            onDeleteRecord = viewModel::deleteHistoryRecord
                        )
                    }

                    ExamScreen.SETTINGS -> {
                        SettingsScreen(
                            currentApiKey = uiState.apiKey,
                            currentPrimaryModel = uiState.primaryModel,
                            currentFallbackModel = uiState.fallbackModel,
                            isTesting = uiState.isKeyTesting,
                            testResult = uiState.keyTestResult,
                            onSaveSettings = viewModel::saveSettings,
                            onTestKey = viewModel::testApiKey,
                            onBack = viewModel::closeSettings
                        )
                    }

                    ExamScreen.UPLOAD_PAPER -> {
                        UploadPaperScreen(
                            uploadedFile = uiState.uploadedFile,
                            previewBitmap = uiState.uploadPreviewBitmap,
                            errorMessage = uiState.uploadError,
                            paperValidation = uiState.paperValidation,
                            analysisProgress = uiState.paperAnalysisProgress,
                            onFileSelected = viewModel::onPaperFileSelected,
                            onClearFile = viewModel::clearUploadedFile,
                            onAnalyse = viewModel::analyseUploadedPaper,
                            onContinueToDetails = viewModel::proceedToDetailsFromUpload,
                            onBack = viewModel::navigateBackIfAllowed
                        )
                    }

                    ExamScreen.PAPER_VALIDATION -> {
                        PaperValidationScreen(
                            state = uiState.paperValidation,
                            progressMessage = uiState.paperAnalysisProgress,
                            onContinueToDetails = viewModel::proceedToStudentDetails,
                            onUploadAnother = viewModel::clearUploadedFile,
                            onRetry = viewModel::analyseUploadedPaper
                        )
                    }

                    ExamScreen.STUDENT_DETAILS -> {
                        StudentDetailsScreen(
                            details = uiState.studentDetails,
                            paperValidation = uiState.paperValidation,
                            analysisProgress = uiState.paperAnalysisProgress,
                            onRetryAnalysis = viewModel::retryBackgroundPaperAnalysis,
                            onUpdate = viewModel::updateStudentDetails,
                            onSubmit = viewModel::startOmrExam,
                            onBack = viewModel::navigateBackIfAllowed
                        )
                    }

                    ExamScreen.OMR_EXAM -> {
                        OmrExamScreen(
                            subjectTitle = uiState.activePaper?.subject ?: "Exam",
                            omrState = uiState.omrState,
                            rendererHolder = viewModel.pdfRendererHolder,
                            onSelectAnswer = viewModel::lockOmrAnswer,
                            onTabChanged = viewModel::setExamTab,
                            onRequestPause = viewModel::requestEmergencyPause,
                            onResumeFromPause = viewModel::resumeFromEmergencyPause,
                            onSubmitOmr = { viewModel.submitOmrAndLock(autoSubmitted = false) },
                            onAppBackgrounded = viewModel::onAppBackgroundedDuringExam,
                            onAppResumed = viewModel::onAppResumedDuringExam,
                            onDismissBackgroundWarning = viewModel::dismissBackgroundWarning
                        )
                    }

                    ExamScreen.NOTEBOOK_SCANNER -> {
                        NotebookScannerScreen(
                            scannerState = uiState.scannerState,
                            onFrameForAutoScan = viewModel::processAutoScanFrame,
                            onManualCapture = viewModel::captureManualPage,
                            onDeletePage = viewModel::deleteScannedPage,
                            onContinueToReview = { viewModel.setScannerReviewStep(true) },
                            onBackToCamera = { viewModel.setScannerReviewStep(false) },
                            onStartEvaluation = viewModel::startAiEvaluation
                        )
                    }

                    ExamScreen.EVALUATION_WAITING -> {
                        EvaluationWaitingScreen(
                            state = uiState.evaluationUiState,
                            scannedCount = uiState.scannerState.pages.size,
                            progressMessage = uiState.evaluationProgress,
                            onRetry = viewModel::startAiEvaluation,
                            onScanNotebookPages = viewModel::goToScannerFromEvaluation
                        )
                    }

                    ExamScreen.RESULT -> {
                        val record = uiState.activeRecord
                        if (record != null) {
                            ResultScreen(
                                record = record,
                                fromHistory = uiState.viewingFromHistory,
                                onBackToHome = viewModel::navigateBackIfAllowed,
                                onNextCertificate = viewModel::openCertificateScreen
                            )
                        } else {
                            HomeScreen(
                                history = history,
                                hasApiKey = uiState.apiKey.isNotBlank(),
                                onStartExam = viewModel::startNewExamFlow,
                                onOpenSettings = viewModel::openSettings,
                                onOpenRecord = viewModel::openHistoryRecord,
                                onDeleteRecord = viewModel::deleteHistoryRecord
                            )
                        }
                    }

                    ExamScreen.CERTIFICATE -> {
                        val record = uiState.activeRecord
                        if (record != null) {
                            CertificateScreen(
                                record = record,
                                onSaveCertificate = viewModel::saveCertificateAndHistory,
                                onDoneToHome = viewModel::finishCertificateToHome,
                                onShowMessage = viewModel::showToast
                            )
                        } else {
                            HomeScreen(
                                history = history,
                                hasApiKey = uiState.apiKey.isNotBlank(),
                                onStartExam = viewModel::startNewExamFlow,
                                onOpenSettings = viewModel::openSettings,
                                onOpenRecord = viewModel::openHistoryRecord,
                                onDeleteRecord = viewModel::deleteHistoryRecord
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}
