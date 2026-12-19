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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ExamScreen
import com.example.service.configureAppCheck
import com.example.service.signOutGoogleAccount
import com.example.ui.components.NoInternetScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CertificateScreen
import com.example.ui.screens.EvaluationWaitingScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.IntroScreens
import com.example.ui.screens.NotebookScannerScreen
import com.example.ui.screens.OmrExamScreen
import com.example.ui.screens.PaperValidationScreen
import com.example.ui.screens.ResultScreen
import com.example.ui.screens.StudentDetailsScreen
import com.example.ui.screens.UploadPaperScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.FutureDropTheme
import com.example.utils.LockScreenOrientation
import com.example.viewmodel.ExamViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Step 1: Configure Firebase App Check with launch intent BEFORE Compose UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            FutureDropTheme {
                FutureDropRoot()
            }
        }
    }
}

private enum class StartupGate {
    WELCOME,
    INTRO,
    READY
}

@Composable
fun FutureDropRoot() {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences("future_drop_prefs", Context.MODE_PRIVATE)
    }

    var startupGate by remember { mutableStateOf(StartupGate.WELCOME) }
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    when (startupGate) {
        StartupGate.WELCOME -> {
            WelcomeScreen(
                onFinished = {
                    val seenIntro = prefs.getBoolean("intro_seen", false)
                    startupGate = if (seenIntro) StartupGate.READY else StartupGate.INTRO
                }
            )
        }

        StartupGate.INTRO -> {
            IntroScreens(
                onComplete = {
                    prefs.edit().putBoolean("intro_seen", true).apply()
                    startupGate = StartupGate.READY
                }
            )
        }

        StartupGate.READY -> {
            val signedInUser = currentUser
            if (signedInUser == null) {
                AuthScreen(
                    onAuthSuccess = { currentUser = Firebase.auth.currentUser }
                )
            } else {
                val uid = signedInUser.uid
                val app = context.applicationContext as Application
                key(uid) {
                    val vm: ExamViewModel = viewModel(
                        key = uid,
                        factory = viewModelFactory {
                            addInitializer(ExamViewModel::class) {
                                ExamViewModel(application = app, currentUserId = uid)
                            }
                        }
                    )
                    FutureDropApp(
                        viewModel = vm,
                        userDisplayName = signedInUser.displayName ?: signedInUser.email.orEmpty()
                    )
                }
            }
        }
    }
}

@Composable
fun FutureDropApp(
    viewModel: ExamViewModel,
    userDisplayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val history by viewModel.historyRecords.collectAsStateWithLifecycle()
    val cloudSyncError by viewModel.cloudSyncError.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.activeToastMessage) {
        val msg = uiState.activeToastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.showToast(null)
        }
    }

    LaunchedEffect(cloudSyncError) {
        val err = cloudSyncError
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
        }
    }

    val performSignOut = {
        signOutGoogleAccount(
            credentialManager = credentialManager,
            scope = scope
        )
    }

    // Keep portrait orientation everywhere except the dedicated Landscape Certificate screen
    if (uiState.currentScreen != ExamScreen.CERTIFICATE) {
        LockScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Offline gate: Future Drop strictly requires internet (no offline mode)
        if (!uiState.isOnline && uiState.currentScreen != ExamScreen.WELCOME && uiState.currentScreen != ExamScreen.CERTIFICATE) {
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
                            userDisplayName = userDisplayName,
                            onStartExam = viewModel::startNewExamFlow,
                            onOpenRecord = viewModel::openHistoryRecord,
                            onDeleteRecord = viewModel::deleteHistoryRecord,
                            onSignOut = performSignOut
                        )
                    }

                    ExamScreen.UPLOAD_PAPER -> {
                        UploadPaperScreen(
                            uploadedFile = uiState.uploadedFile,
                            previewBitmap = uiState.uploadPreviewBitmap,
                            errorMessage = uiState.uploadError,
                            onFileSelected = viewModel::onPaperFileSelected,
                            onClearFile = viewModel::clearUploadedFile,
                            onAnalyse = viewModel::analyseUploadedPaper,
                            onBack = viewModel::navigateBackIfAllowed
                        )
                    }

                    ExamScreen.PAPER_VALIDATION -> {
                        PaperValidationScreen(
                            state = uiState.paperValidation,
                            onContinueToDetails = viewModel::proceedToStudentDetails,
                            onUploadAnother = viewModel::clearUploadedFile,
                            onRetry = viewModel::analyseUploadedPaper
                        )
                    }

                    ExamScreen.STUDENT_DETAILS -> {
                        StudentDetailsScreen(
                            details = uiState.studentDetails,
                            onUpdate = viewModel::updateStudentDetails,
                            onSubmit = viewModel::startOmrExam,
                            onBack = viewModel::navigateBackIfAllowed
                        )
                    }

                    ExamScreen.OMR_EXAM -> {
                        OmrExamScreen(
                            subjectTitle = uiState.activePaper?.subject ?: "Exam",
                            omrState = uiState.omrState,
                            onSelectAnswer = viewModel::lockOmrAnswer,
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
                            onRetry = viewModel::startAiEvaluation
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
                                userDisplayName = userDisplayName,
                                onStartExam = viewModel::startNewExamFlow,
                                onOpenRecord = viewModel::openHistoryRecord,
                                onDeleteRecord = viewModel::deleteHistoryRecord,
                                onSignOut = performSignOut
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
                                userDisplayName = userDisplayName,
                                onStartExam = viewModel::startNewExamFlow,
                                onOpenRecord = viewModel::openHistoryRecord,
                                onDeleteRecord = viewModel::deleteHistoryRecord,
                                onSignOut = performSignOut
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
