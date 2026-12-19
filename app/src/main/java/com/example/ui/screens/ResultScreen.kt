package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ExamAttemptRecord
import com.example.data.ExamMistake
import com.example.data.TopicPerformance
import com.example.data.formatMarks
import com.example.ui.components.BottomActionDock
import com.example.ui.components.GoldPillBadge
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.NavyCard
import com.example.ui.components.PremiumNavyBackground
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MetallicGold
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.SlateBlueText

@Composable
fun ResultScreen(
    record: ExamAttemptRecord,
    fromHistory: Boolean,
    onBackToHome: () -> Unit,
    onNextCertificate: () -> Unit
) {
    BackHandler(enabled = true) {
        if (fromHistory) onBackToHome()
    }

    val eval = record.evaluationResult
    val pct = eval.percentage
    val gaugeColor = when {
        pct >= 75 -> EmeraldSuccess
        pct >= 50 -> MetallicGold
        else -> CrimsonAlert
    }

    PremiumNavyBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (fromHistory) {
                    IconButton(onClick = onBackToHome, modifier = Modifier.testTag("result_back_home_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Home",
                            tint = BrightGold
                        )
                    }
                } else {
                    Spacer(Modifier.width(12.dp))
                }
                Column {
                    Text(
                        text = "Exam Evaluation",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${record.paperAnalysis.subject}  •  ${record.formattedDate}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateBlueText
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Hero Score Gauge Card
                item {
                    NavyCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = MetallicGold.copy(alpha = 0.6f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier.size(152.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val stroke = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                                    drawArc(
                                        color = NavyOutline.copy(alpha = 0.45f),
                                        startAngle = -90f,
                                        sweepAngle = 360f,
                                        useCenter = false,
                                        style = stroke
                                    )
                                    drawArc(
                                        color = gaugeColor,
                                        startAngle = -90f,
                                        sweepAngle = (pct / 100f) * 360f,
                                        useCenter = false,
                                        style = stroke
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "$pct%",
                                        style = MaterialTheme.typography.displayLarge.copy(fontSize = 34.sp),
                                        color = BrightGold
                                    )
                                    Text(
                                        text = "${formatMarks(eval.scoredMarks)} / ${formatMarks(eval.totalMarks)}",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }

                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = eval.summary,
                                style = MaterialTheme.typography.bodyLarge,
                                color = SlateBlueText,
                                textAlign = TextAlign.Center
                            )

                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                StatBox(
                                    label = "Scored",
                                    value = formatMarks(eval.scoredMarks),
                                    color = EmeraldSuccess,
                                    modifier = Modifier.weight(1f)
                                )
                                StatBox(
                                    label = "Marks Lost",
                                    value = formatMarks(eval.marksLost),
                                    color = CrimsonAlert,
                                    modifier = Modifier.weight(1f)
                                )
                                StatBox(
                                    label = "Mistakes",
                                    value = "${eval.mistakes.size}",
                                    color = AmberWarning,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Topic-wise Strengths / Weaknesses
                if (eval.topicPerformance.isNotEmpty()) {
                    item {
                        SectionHeader(icon = Icons.Rounded.Insights, title = "Topic-wise Performance")
                    }
                    item {
                        NavyCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                eval.topicPerformance.forEach { topic ->
                                    TopicPerformanceRow(topic)
                                }
                            }
                        }
                    }
                }

                // Good Answers Highlights
                if (eval.goodAnswers.isNotEmpty()) {
                    item {
                        SectionHeader(icon = Icons.Rounded.CheckCircle, title = "Well-Answered Highlights")
                    }
                    item {
                        NavyCard(
                            modifier = Modifier.fillMaxWidth(),
                            borderColor = EmeraldSuccess.copy(alpha = 0.45f),
                            containerColor = EmeraldContainer.copy(alpha = 0.45f)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                eval.goodAnswers.forEach { note ->
                                    Row(verticalAlignment = Alignment.Top) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = EmeraldSuccess,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = note,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Mistakes Breakdown
                item {
                    SectionHeader(
                        icon = Icons.Rounded.ErrorOutline,
                        title = "Mistakes & Corrections (${eval.mistakes.size})"
                    )
                }

                if (eval.mistakes.isEmpty()) {
                    item {
                        NavyCard(
                            modifier = Modifier.fillMaxWidth(),
                            borderColor = EmeraldSuccess.copy(alpha = 0.5f)
                        ) {
                            Text(
                                text = "Outstanding! Zero mistakes were found across your evaluated answers.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = EmeraldSuccess,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    items(eval.mistakes) { mistake ->
                        MistakeCard(mistake)
                    }
                }

                item { Spacer(Modifier.height(10.dp)) }
            }

            BottomActionDock {
                GoldPrimaryButton(
                    text = stringResource(R.string.action_next),
                    icon = Icons.Rounded.WorkspacePremium,
                    onClick = onNextCertificate,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "result_next_certificate_button"
                )
            }
        }
    }
}

@Composable
private fun StatBox(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ElevatedNavy.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = color
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = SlateBlueText
            )
        }
    }
}

@Composable
private fun SectionHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MetallicGold,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun TopicPerformanceRow(topic: TopicPerformance) {
    val barColor = when {
        topic.status.contains("Strong", ignoreCase = true) || topic.scorePercent >= 75 -> EmeraldSuccess
        topic.status.contains("Weak", ignoreCase = true) || topic.scorePercent < 45 -> CrimsonAlert
        else -> MetallicGold
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = topic.topic,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground
            )
            GoldPillBadge(
                text = "${topic.status} • ${topic.scorePercent}%",
                containerColor = barColor.copy(alpha = 0.16f),
                contentColor = barColor,
                borderColor = barColor.copy(alpha = 0.5f)
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { topic.scorePercent / 100f },
            color = barColor,
            trackColor = NavyOutline.copy(alpha = 0.45f),
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(8.dp))
        )
        if (topic.note.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = topic.note,
                style = MaterialTheme.typography.bodyMedium,
                color = SlateBlueText
            )
        }
    }
}

@Composable
private fun MistakeCard(mistake: ExamMistake) {
    NavyCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = CrimsonAlert.copy(alpha = 0.45f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Question ${mistake.questionNumber}",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = BrightGold
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = CrimsonContainer
            ) {
                Text(
                    text = "-${formatMarks(mistake.marksLost)} marks",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = CrimsonAlert,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Your answer: ${mistake.studentAnswer}",
            style = MaterialTheme.typography.bodyMedium,
            color = CrimsonAlert.copy(alpha = 0.95f)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Correct answer: ${mistake.correctAnswer}",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = EmeraldSuccess
        )
        if (mistake.explanation.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(NavyOutline.copy(alpha = 0.4f))
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = mistake.explanation,
                style = MaterialTheme.typography.bodyMedium,
                color = SlateBlueText
            )
        }
    }
}
