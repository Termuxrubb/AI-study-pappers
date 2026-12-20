package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.BottomActionDock
import com.example.ui.components.GoldPillBadge
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.NavyCard
import com.example.ui.components.PremiumNavyBackground
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.MetallicGold
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.SlateBlueText
import androidx.compose.material.icons.rounded.CameraAlt
import com.example.ui.components.NavySecondaryButton
import com.example.viewmodel.EvaluationUiState
import kotlinx.coroutines.delay

@Composable
fun EvaluationWaitingScreen(
    state: EvaluationUiState,
    scannedCount: Int,
    progressMessage: String = "",
    onRetry: () -> Unit,
    onScanNotebookPages: (() -> Unit)? = null
) {
    // Locked waiting page — do not allow back navigation
    BackHandler(enabled = true) { /* blocked */ }

    val progressNotes = remember {
        listOf(
            "Matching your locked OMR bubbles against the answer key...",
            "Reading handwritten notebook pages carefully...",
            "Grading step-by-step solutions like an examiner...",
            "Preparing mistake breakdown & topic strengths..."
        )
    }
    var stepIdx by remember { mutableIntStateOf(0) }
    LaunchedEffect(state) {
        if (state is EvaluationUiState.Evaluating) {
            while (true) {
                delay(4_500L)
                stepIdx = (stepIdx + 1) % progressNotes.size
            }
        }
    }

    PremiumNavyBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            when (state) {
                is EvaluationUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(90.dp)
                                .clip(CircleShape)
                                .background(CrimsonContainer)
                                .border(2.dp, CrimsonAlert, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = CrimsonAlert,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                        Spacer(Modifier.height(22.dp))
                        Text(
                            text = "Evaluation paused",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyLarge,
                            color = SlateBlueText,
                            textAlign = TextAlign.Center
                        )
                    }
                    BottomActionDock {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (onScanNotebookPages != null) {
                                NavySecondaryButton(
                                    text = "Scan / Add Notebook Pages",
                                    icon = Icons.Rounded.CameraAlt,
                                    onClick = onScanNotebookPages,
                                    modifier = Modifier.fillMaxWidth(),
                                    testTag = "eval_scan_pages_button"
                                )
                            }
                            GoldPrimaryButton(
                                text = stringResource(R.string.action_retry),
                                icon = Icons.Rounded.Refresh,
                                onClick = onRetry,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "eval_retry_button"
                            )
                        }
                    }
                }

                else -> {
                    val infinite = rememberInfiniteTransition(label = "eval_spin")
                    val rotation by infinite.animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(4200, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "rotation"
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(144.dp),
                                color = MetallicGold,
                                trackColor = NavyOutline.copy(alpha = 0.3f),
                                strokeWidth = 4.dp
                            )
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(106.dp)
                                    .rotate(-rotation),
                                color = BrightGold.copy(alpha = 0.7f),
                                trackColor = NavyOutline.copy(alpha = 0.15f),
                                strokeWidth = 3.dp
                            )
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = BrightGold,
                                modifier = Modifier.size(40.dp)
                            )
                        }

                        Spacer(Modifier.height(30.dp))
                        GoldPillBadge(text = "EXAMINER REVIEW  •  $scannedCount PAGES")
                        Spacer(Modifier.height(16.dp))

                        Text(
                            text = stringResource(R.string.eval_waiting_message),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(20.dp))
                        NavyCard(
                            modifier = Modifier.fillMaxWidth(),
                            borderColor = MetallicGold.copy(alpha = 0.4f)
                        ) {
                            Text(
                                text = progressMessage.ifBlank { progressNotes[stepIdx] },
                                style = MaterialTheme.typography.bodyLarge,
                                color = BrightGold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Please keep Future Drop open while evaluation completes.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateBlueText,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
