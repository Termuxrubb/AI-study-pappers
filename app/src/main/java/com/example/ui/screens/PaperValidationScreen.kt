package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.QuestionPaperAnalysis
import com.example.ui.components.BottomActionDock
import com.example.ui.components.GoldPillBadge
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.NavyCard
import com.example.ui.components.NavySecondaryButton
import com.example.ui.components.PremiumNavyBackground
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MetallicGold
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.SlateBlueText
import com.example.viewmodel.PaperValidationUiState

@Composable
fun PaperValidationScreen(
    state: PaperValidationUiState,
    progressMessage: String = "",
    onContinueToDetails: () -> Unit,
    onUploadAnother: () -> Unit,
    onRetry: () -> Unit
) {
    BackHandler(enabled = state is PaperValidationUiState.Checking) { /* block back while checking */ }
    BackHandler(enabled = state !is PaperValidationUiState.Checking) { onUploadAnother() }

    PremiumNavyBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            when (state) {
                is PaperValidationUiState.Idle,
                is PaperValidationUiState.Checking -> {
                    val infinite = rememberInfiniteTransition(label = "checking_spin")
                    val angle by infinite.animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(3200, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "angle"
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
                                modifier = Modifier.size(116.dp),
                                color = MetallicGold,
                                trackColor = NavyOutline.copy(alpha = 0.35f),
                                strokeWidth = 4.dp
                            )
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = BrightGold,
                                modifier = Modifier
                                    .size(44.dp)
                                    .rotate(angle)
                            )
                        }
                        Spacer(Modifier.height(28.dp))
                        Text(
                            text = if (progressMessage.isNotBlank()) progressMessage else stringResource(R.string.paper_checking_message),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Verifying exam structure, detecting language, counting questions, and preparing your answer key...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = SlateBlueText,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                is PaperValidationUiState.Rejected -> {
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
                                .size(92.dp)
                                .clip(CircleShape)
                                .background(CrimsonContainer)
                                .border(2.dp, CrimsonAlert, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cancel,
                                contentDescription = null,
                                tint = CrimsonAlert,
                                modifier = Modifier.size(46.dp)
                            )
                        }
                        Spacer(Modifier.height(22.dp))
                        Text(
                            text = stringResource(R.string.paper_rejected_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = state.reason,
                            style = MaterialTheme.typography.bodyLarge,
                            color = SlateBlueText,
                            textAlign = TextAlign.Center
                        )
                    }
                    BottomActionDock {
                        GoldPrimaryButton(
                            text = stringResource(R.string.action_upload_another),
                            icon = Icons.Rounded.UploadFile,
                            onClick = onUploadAnother,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "validation_upload_another_button"
                        )
                    }
                }

                is PaperValidationUiState.Error -> {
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
                                .size(86.dp)
                                .clip(CircleShape)
                                .background(CrimsonContainer)
                                .border(2.dp, CrimsonAlert, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cancel,
                                contentDescription = null,
                                tint = CrimsonAlert,
                                modifier = Modifier.size(42.dp)
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = "Could not verify paper",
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            NavySecondaryButton(
                                text = "Change File",
                                onClick = onUploadAnother,
                                modifier = Modifier.weight(1f)
                            )
                            GoldPrimaryButton(
                                text = stringResource(R.string.action_retry),
                                icon = Icons.Rounded.Refresh,
                                onClick = onRetry,
                                modifier = Modifier.weight(1f),
                                testTag = "validation_retry_button"
                            )
                        }
                    }
                }

                is PaperValidationUiState.Accepted -> {
                    AcceptedPaperView(
                        analysis = state.analysis,
                        onContinue = onContinueToDetails,
                        onUploadAnother = onUploadAnother,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun AcceptedPaperView(
    analysis: QuestionPaperAnalysis,
    onContinue: () -> Unit,
    onUploadAnother: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(78.dp)
                    .clip(CircleShape)
                    .background(EmeraldContainer)
                    .border(2.dp, EmeraldSuccess, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Paper verified",
                    tint = EmeraldSuccess,
                    modifier = Modifier.size(44.dp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GoldPillBadge(
                    text = "QUESTION PAPER VERIFIED",
                    containerColor = EmeraldContainer,
                    contentColor = EmeraldSuccess,
                    borderColor = EmeraldSuccess.copy(alpha = 0.6f)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = analysis.subject,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Answer key & OMR sheet are ready.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateBlueText
                )
            }

            NavyCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = MetallicGold.copy(alpha = 0.5f)
            ) {
                DetailRow("Class", analysis.studentClass.ifBlank { "General" })
                DetailRow("Board / Exam", analysis.boardOrExam.ifBlank { "Auto-detected" })
                DetailRow("Language", analysis.language)
                DetailRow("Total Marks", "${analysis.totalMarks}")
                DetailRow("Total Questions", "${analysis.totalQuestions}")
                DetailRow("Question Types", analysis.questionTypes, showDivider = false)
            }

            if (analysis.questions.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MetallicGold.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, MetallicGold.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = BrightGold,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "AI extracted ${analysis.questions.size} structured question(s) and generated the hidden answer key for grading.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = BrightGold
                        )
                    }
                }
            }

            NavySecondaryButton(
                text = stringResource(R.string.action_upload_another),
                icon = Icons.Rounded.UploadFile,
                onClick = onUploadAnother,
                modifier = Modifier.fillMaxWidth()
            )
        }

        BottomActionDock {
            GoldPrimaryButton(
                text = stringResource(R.string.action_continue),
                icon = Icons.AutoMirrored.Rounded.ArrowForward,
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
                testTag = "validation_continue_button"
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, showDivider: Boolean = true) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = SlateBlueText
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = BrightGold,
                textAlign = TextAlign.End
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(NavyOutline.copy(alpha = 0.45f))
            )
        }
    }
}
