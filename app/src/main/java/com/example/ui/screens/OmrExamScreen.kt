package com.example.ui.screens

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.AppConfig
import com.example.R
import com.example.ui.components.BottomActionDock
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.PremiumNavyBackground
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.DarkInkText
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MetallicGold
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.MutedInkText
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.OmrBubbleFilled
import com.example.ui.theme.OmrBubbleIdle
import com.example.ui.theme.OmrGridLine
import com.example.ui.theme.OmrPaperBg
import com.example.ui.theme.RoyalNavy
import com.example.ui.theme.SlateBlueText
import com.example.utils.AlertFeedbackUtils
import com.example.utils.ImageAndPdfUtils
import com.example.utils.ImmersiveFocusMode
import com.example.utils.KeepScreenOn
import com.example.utils.LockScreenOrientation
import com.example.utils.findActivity
import com.example.utils.tryStartScreenPinning
import com.example.utils.tryStopScreenPinning
import com.example.viewmodel.OmrExamState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun OmrExamScreen(
    subjectTitle: String,
    omrState: OmrExamState,
    rendererHolder: ImageAndPdfUtils.PdfRendererHolder?,
    onSelectAnswer: (questionNumber: Int, option: String) -> Unit,
    onRequestPause: () -> Unit,
    onResumeFromPause: () -> Unit,
    onSubmitOmr: () -> Unit,
    onAppBackgrounded: () -> Unit,
    onAppResumed: () -> Unit,
    onDismissBackgroundWarning: () -> Unit
) {
    BackHandler(enabled = true) { /* Focus lock active */ }

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var showSubmitConfirm by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(pageCount = { 2 })
    val coroutineScope = rememberCoroutineScope()
    var isPagerScrollEnabled by remember { mutableStateOf(true) }

    LockScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
    KeepScreenOn()
    ImmersiveFocusMode(enabled = !omrState.isPaused)

    DisposableEffect(activity) {
        tryStartScreenPinning(activity)
        onDispose { tryStopScreenPinning(activity) }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> onAppBackgrounded()
                Lifecycle.Event.ON_START -> onAppResumed()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(omrState.isTimeUpAlertActive, omrState.isPaused) {
        while (omrState.isTimeUpAlertActive && !omrState.isPaused) {
            AlertFeedbackUtils.triggerTimeUpPulse(context)
            delay(3_800L)
        }
    }

    val questions = remember(omrState.totalQuestions) { (1..omrState.totalQuestions).toList() }
    val options = remember { listOf("A", "B", "C", "D") }

    PremiumNavyBackground {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                // Focus Lock Header + Giant Countdown Timer
                Surface(
                    color = MidnightNavy.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, if (omrState.isTimeUpAlertActive) CrimsonAlert else MetallicGold.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "Focus Lock Active",
                                    tint = MetallicGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "FOCUS LOCK  •  $subjectTitle",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = BrightGold,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = "${omrState.lockedAnswers.size}/${omrState.totalQuestions} filled",
                                style = MaterialTheme.typography.labelMedium,
                                color = SlateBlueText
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Timer,
                                    contentDescription = null,
                                    tint = if (omrState.isTimeUpAlertActive) CrimsonAlert else BrightGold,
                                    modifier = Modifier.size(26.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = ImageAndPdfUtils.formatDurationHms(omrState.remainingSeconds),
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (omrState.isTimeUpAlertActive) CrimsonAlert else BrightGold,
                                    modifier = Modifier.testTag("omr_countdown_timer")
                                )
                            }

                            val canPause = omrState.pausesRemaining > 0 && !omrState.isTimeUpAlertActive
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (canPause) ElevatedNavy else NavyOutline.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, if (canPause) AmberWarning.copy(alpha = 0.7f) else NavyOutline),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = canPause, onClick = onRequestPause)
                                    .testTag("omr_pause_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (canPause) Icons.Rounded.PauseCircle else Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = if (canPause) AmberWarning else SlateBlueText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Pauses: ${omrState.pausesRemaining}/${AppConfig.MAX_EMERGENCY_PAUSES}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (canPause) MaterialTheme.colorScheme.onBackground else SlateBlueText
                                    )
                                }
                            }
                        }
                    }
                }

                // Part A: Tab Bar for OMR Sheet | Question Paper
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MidnightNavy)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    TabButton(
                        title = "OMR Sheet",
                        selected = pagerState.currentPage == 0,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } }
                    )
                    Spacer(Modifier.width(16.dp))
                    TabButton(
                        title = "Question Paper",
                        selected = pagerState.currentPage == 1,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } }
                    )
                }

                // Loud 3h 15m TIME'S UP Full-Width Alert Banner
                AnimatedVisibility(visible = omrState.isTimeUpAlertActive) {
                    Surface(
                        color = CrimsonAlert,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("omr_time_up_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "TIME'S UP! Submit your OMR sheet immediately.",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = Color.White
                            )
                        }
                    }
                }

                // Part A: HorizontalPager between OMR Sheet and Question Paper
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = isPagerScrollEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { page ->
                    if (page == 0) {
                        // Page 0: OMR Sheet
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(OmrPaperBg)
                                .border(1.5.dp, MetallicGold.copy(alpha = 0.7f), RoundedCornerShape(18.dp)),
                            contentPadding = PaddingValues(vertical = 12.dp, horizontal = 12.dp)
                        ) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "FUTURE DROP OMR ANSWER SHEET",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 1.sp
                                        ),
                                        color = DeepNavy
                                    )
                                    Text(
                                        text = "Tap a bubble to fill. Each selection is permanently locked.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MutedInkText
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFFF0E9D8), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Q#",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = DeepNavy,
                                            modifier = Modifier.width(44.dp)
                                        )
                                        options.forEach { opt ->
                                            Text(
                                                text = opt,
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = DeepNavy,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Spacer(Modifier.width(26.dp))
                                    }
                                }
                            }

                            items(questions, key = { it }) { qNum ->
                                val selectedOption = omrState.lockedAnswers[qNum]
                                val isRowLocked = selectedOption != null

                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 6.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = qNum.toString().padStart(2, '0'),
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = DarkInkText,
                                            modifier = Modifier.width(44.dp)
                                        )
                                        options.forEach { opt ->
                                            val isFilled = selectedOption == opt
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .minimumInteractiveComponentSize()
                                                    .clip(CircleShape)
                                                    .clickable(enabled = !isRowLocked) {
                                                        AlertFeedbackUtils.vibrateQuickTap(context)
                                                        onSelectAnswer(qNum, opt)
                                                    }
                                                    .testTag("omr_q${qNum}_$opt"),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(38.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            when {
                                                                isFilled -> OmrBubbleFilled
                                                                isRowLocked -> Color(0xFFEEE8DA)
                                                                else -> Color.White
                                                            }
                                                        )
                                                        .border(
                                                            width = if (isFilled) 2.5.dp else 1.5.dp,
                                                            color = when {
                                                                isFilled -> MetallicGold
                                                                isRowLocked -> OmrBubbleIdle.copy(alpha = 0.7f)
                                                                else -> DeepNavy.copy(alpha = 0.55f)
                                                            },
                                                            shape = CircleShape
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = opt,
                                                        style = MaterialTheme.typography.labelLarge.copy(
                                                            fontWeight = FontWeight.Bold
                                                        ),
                                                        color = when {
                                                            isFilled -> BrightGold
                                                            isRowLocked -> MutedInkText.copy(alpha = 0.55f)
                                                            else -> DarkInkText
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        Box(
                                            modifier = Modifier.width(26.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isRowLocked) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Lock,
                                                    contentDescription = "Answer locked",
                                                    tint = MutedInkText,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .background(OmrGridLine)
                                    )
                                }
                            }
                        }
                    } else {
                        // Page 1: Question Paper PDF Viewer
                        PdfViewerContent(
                            rendererHolder = rendererHolder,
                            onZoomChanged = { isZoomed ->
                                isPagerScrollEnabled = !isZoomed
                            }
                        )
                    }
                }

                BottomActionDock {
                    GoldPrimaryButton(
                        text = stringResource(R.string.action_submit_omr),
                        icon = Icons.Rounded.TaskAlt,
                        onClick = { showSubmitConfirm = true },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "omr_submit_button"
                    )
                }
            }

            // Emergency Pause Fullscreen Overlay
            if (omrState.isPaused) {
                Surface(
                    color = MidnightNavy.copy(alpha = 0.96f),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PauseCircle,
                            contentDescription = null,
                            tint = AmberWarning,
                            modifier = Modifier.size(74.dp)
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = "Emergency Pause Active",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Exam timer is frozen. Pauses left: ${omrState.pausesRemaining}/${AppConfig.MAX_EMERGENCY_PAUSES}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = SlateBlueText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(26.dp))
                        Text(
                            text = ImageAndPdfUtils.formatDurationMs(omrState.pauseRemainingSeconds),
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 52.sp
                            ),
                            color = BrightGold
                        )
                        Spacer(Modifier.height(32.dp))
                        GoldPrimaryButton(
                            text = "Resume Exam",
                            icon = Icons.Rounded.PlayArrow,
                            onClick = onResumeFromPause,
                            modifier = Modifier.fillMaxWidth(0.8f),
                            testTag = "omr_resume_button"
                        )
                    }
                }
            }
        }
    }

    if (showSubmitConfirm) {
        AlertDialog(
            onDismissRequest = { showSubmitConfirm = false },
            containerColor = RoyalNavy,
            title = { Text("Submit & Lock OMR Sheet?", color = MaterialTheme.colorScheme.onBackground) },
            text = {
                Text(
                    "You have answered ${omrState.lockedAnswers.size} of ${omrState.totalQuestions} questions. Once submitted, your OMR sheet is locked forever.",
                    color = SlateBlueText
                )
            },
            confirmButton = {
                GoldPrimaryButton(
                    text = "Submit Now",
                    onClick = {
                        showSubmitConfirm = false
                        onSubmitOmr()
                    },
                    height = 48.dp,
                    testTag = "omr_confirm_submit_button"
                )
            },
            dismissButton = {
                TextButton(onClick = { showSubmitConfirm = false }) {
                    Text("Keep Answering", color = BrightGold)
                }
            }
        )
    }

    if (omrState.showBackgroundWarning) {
        AlertDialog(
            onDismissRequest = onDismissBackgroundWarning,
            containerColor = CrimsonContainer,
            icon = { Icon(imageVector = Icons.Rounded.Warning, contentDescription = null, tint = AmberWarning) },
            title = { Text("Focus Mode Warning", color = MaterialTheme.colorScheme.onBackground) },
            text = {
                Text(
                    "You left the exam screen (Violation #${omrState.backgroundViolations}). Please stay inside Future Drop until you submit.",
                    color = MaterialTheme.colorScheme.onBackground
                )
            },
            confirmButton = {
                TextButton(onClick = onDismissBackgroundWarning) {
                    Text("Return to Exam", color = BrightGold, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun TabButton(title: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (selected) MetallicGold else ElevatedNavy,
        border = BorderStroke(1.dp, if (selected) BrightGold else NavyOutline),
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                color = if (selected) MidnightNavy else Color.White
            ),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
        )
    }
}

@Composable
fun PdfViewerContent(
    rendererHolder: ImageAndPdfUtils.PdfRendererHolder?,
    onZoomChanged: (Boolean) -> Unit
) {
    val pageCount = rendererHolder?.pageCount ?: 0
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    if (pageCount == 0) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(OmrPaperBg),
            contentAlignment = Alignment.Center
        ) {
            Text("No PDF pages available.", color = DarkInkText)
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OmrPaperBg)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 4f)
                    val isZ = scale > 1.05f
                    onZoomChanged(isZ)
                    if (scale == 1f) {
                        offsetX = 0f
                        offsetY = 0f
                    } else {
                        offsetX += pan.x
                        offsetY += pan.y
                    }
                }
            }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY
                ),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(pageCount, key = { it }) { pageIndex ->
                PdfPageCard(rendererHolder = rendererHolder, pageIndex = pageIndex)
            }
        }
    }
}

@Composable
fun PdfPageCard(rendererHolder: ImageAndPdfUtils.PdfRendererHolder?, pageIndex: Int) {
    var bitmap by remember(pageIndex) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(pageIndex) { mutableStateOf(true) }
    var hasError by remember(pageIndex) { mutableStateOf(false) }

    LaunchedEffect(pageIndex, rendererHolder) {
        isLoading = true
        hasError = false
        val bmp = withContext(Dispatchers.IO) {
            rendererHolder?.renderPage(pageIndex, 1080, 1440)
        }
        if (bmp != null) {
            bitmap = bmp
            isLoading = false
        } else {
            hasError = true
            isLoading = false
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.75f),
        shape = RoundedCornerShape(8.dp),
        color = Color.White,
        border = BorderStroke(1.dp, NavyOutline.copy(alpha = 0.4f))
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PDF Page ${pageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isLoading) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = MetallicGold, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Loading page ${pageIndex + 1}...", style = MaterialTheme.typography.labelMedium, color = MutedInkText)
                }
            } else if (hasError) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Failed to render page ${pageIndex + 1}", color = CrimsonAlert)
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = {
                        isLoading = true
                        hasError = false
                    }) {
                        Text("Retry", color = BrightGold)
                    }
                }
            }
        }
    }
}
