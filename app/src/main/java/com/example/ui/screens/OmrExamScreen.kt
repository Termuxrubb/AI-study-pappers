package com.example.ui.screens

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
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
import com.example.ui.theme.OmrBubbleFilledRed
import com.example.ui.theme.OmrBubbleFilledRedDark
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.min

private data class PendingOmrChange(
    val questionNumber: Int,
    val fromOption: String,
    val toOption: String
)

@Composable
fun OmrExamScreen(
    subjectTitle: String,
    omrState: OmrExamState,
    rendererHolder: ImageAndPdfUtils.PdfRendererHolder?,
    onSelectAnswer: (questionNumber: Int, option: String) -> Unit,
    onTabChanged: (Int) -> Unit = {},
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
    var pendingChange by remember { mutableStateOf<PendingOmrChange?>(null) }

    val pagerState = rememberPagerState(
        initialPage = omrState.selectedTab.coerceIn(0, 1),
        pageCount = { 2 }
    )
    val coroutineScope = rememberCoroutineScope()
    var isPagerScrollEnabled by remember { mutableStateOf(true) }

    // Keep PDF/OMR scroll and zoom state alive across tab switches
    val omrListState = rememberLazyListState()
    val pdfListState = rememberLazyListState()
    var pdfScale by remember { mutableFloatStateOf(1f) }
    var pdfOffsetX by remember { mutableFloatStateOf(0f) }
    var pdfOffsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page -> onTabChanged(page) }
    }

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
                    border = BorderStroke(
                        1.dp,
                        if (omrState.isTimeUpAlertActive) CrimsonAlert else MetallicGold.copy(alpha = 0.45f)
                    ),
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
                                border = BorderStroke(
                                    1.dp,
                                    if (canPause) AmberWarning.copy(alpha = 0.7f) else NavyOutline
                                ),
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

                // Tab Bar for OMR Sheet | Question Paper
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
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                        testTag = "omr_tab_sheet"
                    )
                    Spacer(Modifier.width(16.dp))
                    TabButton(
                        title = "Question Paper",
                        selected = pagerState.currentPage == 1,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                        testTag = "omr_tab_paper"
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

                // HorizontalPager between OMR Sheet and Question Paper
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    userScrollEnabled = isPagerScrollEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { page ->
                    if (page == 0) {
                        LazyColumn(
                            state = omrListState,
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
                                        text = "Tap a bubble to fill in red. You get 1 change per question before it locks permanently.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MutedInkText,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFFF0E9D8), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Q#",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = DeepNavy,
                                            modifier = Modifier.width(62.dp)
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
                                    }
                                }
                            }

                            items(questions, key = { it }) { qNum ->
                                val selectedOption = omrState.lockedAnswers[qNum]
                                val changesUsed = omrState.omrChangeCounts[qNum] ?: 0
                                val isPermanentlyLocked = selectedOption != null &&
                                    changesUsed >= AppConfig.MAX_OMR_CHANGES_PER_QUESTION
                                val hasOneChangeLeft = selectedOption != null && !isPermanentlyLocked

                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 6.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.width(62.dp),
                                            horizontalAlignment = Alignment.Start
                                        ) {
                                            Text(
                                                text = qNum.toString().padStart(2, '0'),
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = DarkInkText
                                            )
                                            if (hasOneChangeLeft) {
                                                Text(
                                                    text = "Change left",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = OmrBubbleFilledRedDark
                                                )
                                            } else if (isPermanentlyLocked) {
                                                Text(
                                                    text = "Locked",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = MutedInkText
                                                )
                                            }
                                        }

                                        options.forEach { opt ->
                                            val isFilled = selectedOption == opt
                                            val canTap = !isPermanentlyLocked && !isFilled
                                            RedOmrBubble(
                                                option = opt,
                                                isFilled = isFilled,
                                                isPermanentlyLocked = isPermanentlyLocked,
                                                enabled = canTap,
                                                testTag = "omr_q${qNum}_$opt",
                                                modifier = Modifier.weight(1f),
                                                onClick = {
                                                    AlertFeedbackUtils.vibrateQuickTap(context)
                                                    if (selectedOption == null) {
                                                        onSelectAnswer(qNum, opt)
                                                    } else if (selectedOption != opt && !isPermanentlyLocked) {
                                                        pendingChange = PendingOmrChange(
                                                            questionNumber = qNum,
                                                            fromOption = selectedOption,
                                                            toOption = opt
                                                        )
                                                    }
                                                }
                                            )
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
                        PdfViewerContent(
                            rendererHolder = rendererHolder,
                            listState = pdfListState,
                            scale = pdfScale,
                            offsetX = pdfOffsetX,
                            offsetY = pdfOffsetY,
                            onTransform = { newScale, newOffsetX, newOffsetY ->
                                pdfScale = newScale
                                pdfOffsetX = newOffsetX
                                pdfOffsetY = newOffsetY
                                isPagerScrollEnabled = newScale <= 1.05f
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

    pendingChange?.let { change ->
        val qLabel = change.questionNumber.toString().padStart(2, '0')
        AlertDialog(
            onDismissRequest = { pendingChange = null },
            containerColor = RoyalNavy,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = AmberWarning
                )
            },
            title = {
                Text(
                    "Use your only change for Q$qLabel?",
                    color = MaterialTheme.colorScheme.onBackground
                )
            },
            text = {
                Text(
                    "Change Q$qLabel from ${change.fromOption} to ${change.toOption}? This is the only change available — after confirming, Q$qLabel will be permanently locked.",
                    color = SlateBlueText
                )
            },
            confirmButton = {
                GoldPrimaryButton(
                    text = "Confirm Change",
                    onClick = {
                        pendingChange = null
                        onSelectAnswer(change.questionNumber, change.toOption)
                    },
                    height = 48.dp,
                    testTag = "omr_confirm_change_button"
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingChange = null }) {
                    Text("Keep ${change.fromOption}", color = BrightGold)
                }
            }
        )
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
private fun RedOmrBubble(
    option: String,
    isFilled: Boolean,
    isPermanentlyLocked: Boolean,
    enabled: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val fillScale by animateFloatAsState(
        targetValue = if (isFilled) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "omr_fill_scale"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isFilled -> OmrBubbleFilledRedDark
            isPermanentlyLocked -> OmrBubbleIdle.copy(alpha = 0.55f)
            else -> DeepNavy.copy(alpha = 0.6f)
        },
        animationSpec = tween(220),
        label = "omr_border_color"
    )
    val textColor by animateColorAsState(
        targetValue = when {
            isFilled -> Color.White
            isPermanentlyLocked -> MutedInkText.copy(alpha = 0.4f)
            else -> DarkInkText
        },
        animationSpec = tween(180),
        label = "omr_text_color"
    )
    val rowAlpha = if (isPermanentlyLocked && !isFilled) 0.5f else 1f

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(rowAlpha)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color.White)
                .border(
                    width = if (isFilled) 2.5.dp else 1.5.dp,
                    color = borderColor,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (fillScale > 0.01f) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .scale(fillScale)
                        .clip(CircleShape)
                        .background(OmrBubbleFilledRed)
                )
            }
            Text(
                text = option,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = textColor
            )
            if (isFilled && isPermanentlyLocked) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Answer locked",
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .size(10.dp)
                )
            }
        }
    }
}

@Composable
private fun TabButton(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (selected) MetallicGold else ElevatedNavy,
        border = BorderStroke(1.dp, if (selected) BrightGold else NavyOutline),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                color = if (selected) MidnightNavy else Color.White
            ),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
        )
    }
}

@Composable
fun PdfViewerContent(
    rendererHolder: ImageAndPdfUtils.PdfRendererHolder?,
    listState: androidx.compose.foundation.lazy.LazyListState,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
    onTransform: (scale: Float, offsetX: Float, offsetY: Float) -> Unit
) {
    val pageCount = rendererHolder?.pageCount ?: 0

    if (pageCount == 0) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(OmrPaperBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No PDF question paper pages available.",
                style = MaterialTheme.typography.bodyLarge,
                color = DarkInkText
            )
        }
        return
    }

    val visibleRange by remember(listState, pageCount) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) {
                0..min(2, pageCount - 1)
            } else {
                val first = (visibleItems.first().index - 1).coerceAtLeast(0)
                val last = (visibleItems.last().index + 1).coerceAtMost(pageCount - 1)
                first..last
            }
        }
    }

    val screenWidthPx = LocalContext.current.resources.displayMetrics.widthPixels.coerceAtLeast(720)
    val quantizedZoom = remember(scale) {
        when {
            scale >= 2.5f -> 3
            scale >= 1.5f -> 2
            else -> 1
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFE7E2D6))
            .pointerInput(scale, offsetX, offsetY) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                    if (newScale <= 1.02f) {
                        onTransform(1f, 0f, 0f)
                    } else {
                        val maxOffsetX = (size.width * (newScale - 1f)) / 2f
                        val maxOffsetY = (size.height * (newScale - 1f)) / 2f
                        val nextX = (offsetX + pan.x).coerceIn(-maxOffsetX, maxOffsetX)
                        val nextY = (offsetY + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                        onTransform(newScale, nextX, nextY)
                    }
                }
            }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY
                ),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(pageCount, key = { it }) { pageIndex ->
                PdfPageCard(
                    rendererHolder = rendererHolder,
                    pageIndex = pageIndex,
                    screenWidthPx = screenWidthPx,
                    quantizedZoom = quantizedZoom,
                    shouldRender = pageIndex in visibleRange
                )
            }
        }
    }
}

@Composable
fun PdfPageCard(
    rendererHolder: ImageAndPdfUtils.PdfRendererHolder?,
    pageIndex: Int,
    screenWidthPx: Int,
    quantizedZoom: Int,
    shouldRender: Boolean
) {
    val holder = rendererHolder ?: return
    val sharpTierKey = "sharp_$quantizedZoom"

    var aspectRatio by remember(pageIndex, holder) {
        mutableFloatStateOf(holder.getCachedAspectRatio(pageIndex))
    }
    var lowEntry by remember(pageIndex, holder) {
        val cached = holder.getCachedBitmap(pageIndex, "low")
        mutableStateOf(cached?.let { "${pageIndex}_low" to it })
    }
    var sharpEntry by remember(pageIndex, sharpTierKey, holder) {
        val cached = holder.getCachedBitmap(pageIndex, sharpTierKey)
        mutableStateOf(cached?.let { "${pageIndex}_$sharpTierKey" to it })
    }
    var isLoading by remember(pageIndex, holder) { mutableStateOf(lowEntry == null && sharpEntry == null) }
    var hasError by remember(pageIndex, holder) { mutableStateOf(false) }
    var retryCounter by remember(pageIndex, holder) { mutableIntStateOf(0) }

    // Retain active bitmaps so LruCache eviction never recycles a Bitmap currently being drawn
    DisposableEffect(lowEntry?.first, holder) {
        val key = lowEntry?.first
        val bmp = lowEntry?.second
        if (key != null) holder.retainKey(key)
        onDispose {
            if (key != null) holder.releaseKey(key, bmp)
        }
    }

    DisposableEffect(sharpEntry?.first, holder) {
        val key = sharpEntry?.first
        val bmp = sharpEntry?.second
        if (key != null) holder.retainKey(key)
        onDispose {
            if (key != null) holder.releaseKey(key, bmp)
        }
    }

    LaunchedEffect(pageIndex, holder, shouldRender, sharpTierKey, retryCounter) {
        if (!shouldRender) return@LaunchedEffect

        hasError = false
        val loadedRatio = holder.loadPageAspectRatio(pageIndex)
        aspectRatio = loadedRatio

        if (lowEntry == null && sharpEntry == null) {
            isLoading = true
        }

        // Stage 1: instant low-res preview
        if (lowEntry == null) {
            val lowResult = holder.renderPage(
                pageIndex = pageIndex,
                targetWidthPx = min(420, screenWidthPx / 2),
                tierKey = "low"
            )
            if (lowResult != null) {
                lowEntry = lowResult
                isLoading = false
            }
        }

        // Stage 2: sharp render for current zoom level
        val sharpWidth = (screenWidthPx * quantizedZoom).coerceAtMost(2400)
        val sharpResult = holder.renderPage(
            pageIndex = pageIndex,
            targetWidthPx = sharpWidth,
            tierKey = sharpTierKey
        )
        if (sharpResult != null) {
            sharpEntry = sharpResult
            isLoading = false
            hasError = false
        } else if (lowEntry == null) {
            isLoading = false
            hasError = true
        }
    }

    val displayBitmap: Bitmap? = remember(sharpEntry, lowEntry) {
        val sharp = sharpEntry?.second
        val low = lowEntry?.second
        when {
            sharp != null && !sharp.isRecycled -> sharp
            low != null && !low.isRecycled -> low
            else -> null
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio),
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFFF1F1F1),
        border = BorderStroke(1.dp, NavyOutline.copy(alpha = 0.3f))
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            if (displayBitmap != null) {
                Image(
                    bitmap = displayBitmap.asImageBitmap(),
                    contentDescription = "Question paper page ${pageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (hasError) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "Could not load page ${pageIndex + 1}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CrimsonAlert,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = {
                            hasError = false
                            isLoading = true
                            retryCounter += 1
                        },
                        modifier = Modifier.testTag("pdf_retry_page_${pageIndex + 1}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = DeepNavy,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Retry", color = DeepNavy, fontWeight = FontWeight.Bold)
                    }
                }
            } else if (isLoading) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = MetallicGold,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Page ${pageIndex + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MutedInkText
                    )
                }
            } else {
                Text(
                    text = "Page ${pageIndex + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MutedInkText
                )
            }
        }
    }
}
