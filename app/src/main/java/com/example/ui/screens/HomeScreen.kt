package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.ExamAttemptRecord
import com.example.data.formatMarks
import com.example.ui.components.FutureDropCrest
import com.example.ui.components.GoldPillBadge
import com.example.ui.components.NavyCard
import com.example.ui.components.PremiumNavyBackground
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MetallicGold
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.RoyalNavy
import com.example.ui.theme.SlateBlueText
import java.io.File

@Composable
fun HomeScreen(
    history: List<ExamAttemptRecord>,
    userDisplayName: String = "",
    onStartExam: () -> Unit,
    onOpenRecord: (ExamAttemptRecord) -> Unit,
    onDeleteRecord: (String) -> Unit,
    onSignOut: (() -> Unit)? = null
) {
    var recordToDelete by remember { mutableStateOf<ExamAttemptRecord?>(null) }
    var showSignOutConfirm by remember { mutableStateOf(false) }

    PremiumNavyBackground {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 16.dp,
                bottom = 36.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Top Brand Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        FutureDropCrest(size = 52.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.displayMedium.copy(
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = BrightGold
                            )
                            Text(
                                text = if (userDisplayName.isNotBlank()) {
                                    "Cloud synced • $userDisplayName"
                                } else {
                                    stringResource(R.string.brand_institute_tagline)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = SlateBlueText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GoldPillBadge(text = "LIVE AI")
                        if (onSignOut != null) {
                            Spacer(Modifier.width(4.dp))
                            IconButton(
                                onClick = { showSignOutConfirm = true },
                                modifier = Modifier.testTag("home_sign_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Logout,
                                    contentDescription = "Sign out",
                                    tint = BrightGold,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Center Start Hero Card
            item {
                NavyCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MetallicGold.copy(alpha = 0.55f),
                    containerColor = RoyalNavy.copy(alpha = 0.95f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Ready for your timed exam?",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Upload any question paper PDF, answer on a locked OMR sheet, scan your notebook, and earn your golden certificate.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateBlueText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(26.dp))

                        // Big prominent circular-glow Start Button
                        Box(
                            modifier = Modifier
                                .size(144.dp)
                                .shadow(20.dp, CircleShape, ambientColor = MetallicGold.copy(alpha = 0.5f))
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(BrightGold, MetallicGold, AntiqueGold)
                                    )
                                )
                                .border(3.dp, BrightGold.copy(alpha = 0.9f), CircleShape)
                                .clickable(onClick = onStartExam)
                                .testTag("home_start_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.action_start),
                                    tint = MidnightNavy,
                                    modifier = Modifier.size(46.dp)
                                )
                                Text(
                                    text = stringResource(R.string.action_start).uppercase(),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 2.sp
                                    ),
                                    color = MidnightNavy
                                )
                            }
                        }

                        Spacer(Modifier.height(22.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FeatureChip("3h 20m Timer")
                            FeatureChip("Auto-Scan")
                            FeatureChip("Gold Certificate")
                        }
                    }
                }
            }

            // History Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MetallicGold,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.home_history_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    if (history.isNotEmpty()) {
                        Text(
                            text = "${history.size} saved",
                            style = MaterialTheme.typography.labelMedium,
                            color = SlateBlueText
                        )
                    }
                }
            }

            // History Empty State or Saved Items
            if (history.isEmpty()) {
                item {
                    NavyCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = NavyOutline.copy(alpha = 0.55f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 26.dp, horizontal = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(ElevatedNavy),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = MetallicGold.copy(alpha = 0.85f),
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = stringResource(R.string.home_history_empty),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Your completed exams, AI evaluations, and golden certificates will appear right here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateBlueText,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(history, key = { it.id }) { record ->
                    HistoryAttemptCard(
                        record = record,
                        onOpen = { onOpenRecord(record) },
                        onDelete = { recordToDelete = record }
                    )
                }
            }

            item {
                Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
            }
        }
    }

    recordToDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { recordToDelete = null },
            containerColor = RoyalNavy,
            title = { Text("Delete Exam Record?", color = MaterialTheme.colorScheme.onBackground) },
            text = {
                Text(
                    "Remove ${record.paperAnalysis.subject} (${record.formattedDate}) from your cloud and local history?",
                    color = SlateBlueText
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteRecord(record.id)
                        recordToDelete = null
                    }
                ) {
                    Text("Delete", color = CrimsonAlert, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { recordToDelete = null }) {
                    Text("Cancel", color = BrightGold)
                }
            }
        )
    }

    if (showSignOutConfirm && onSignOut != null) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            containerColor = RoyalNavy,
            title = { Text("Sign out of Google?", color = MaterialTheme.colorScheme.onBackground) },
            text = {
                Text(
                    "Your exam history stays safely backed up in your Google account.",
                    color = SlateBlueText
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutConfirm = false
                        onSignOut()
                    }
                ) {
                    Text("Sign out", color = BrightGold, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text("Cancel", color = SlateBlueText)
                }
            }
        )
    }
}

@Composable
private fun FeatureChip(label: String) {
    Surface(
        shape = RoundedCornerShape(50.dp),
        color = ElevatedNavy.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, NavyOutline.copy(alpha = 0.7f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = BrightGold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun HistoryAttemptCard(
    record: ExamAttemptRecord,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val pct = record.evaluationResult.percentage
    val scoreColor = when {
        pct >= 75 -> EmeraldSuccess
        pct >= 50 -> MetallicGold
        else -> CrimsonAlert
    }

    NavyCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_item_${record.id}"),
        borderColor = MetallicGold.copy(alpha = 0.35f),
        onClick = onOpen
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Certificate Thumbnail (16:9)
            val certFile = record.certificateImagePath?.let { File(it) }?.takeIf { it.exists() }
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, MetallicGold.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                    .background(Color(0xFFF5E2AA)),
                contentAlignment = Alignment.Center
            ) {
                if (certFile != null) {
                    Image(
                        painter = rememberAsyncImagePainter(certFile),
                        contentDescription = stringResource(R.string.cd_certificate_thumbnail),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.WorkspacePremium,
                        contentDescription = stringResource(R.string.cd_certificate_thumbnail),
                        tint = AntiqueGold,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.paperAnalysis.subject,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${record.formattedDate}  •  ${record.studentDetails.fullName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateBlueText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = scoreColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "${formatMarks(record.evaluationResult.scoredMarks)} / ${formatMarks(record.evaluationResult.totalMarks)} ($pct%)",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = scoreColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_history_${record.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete record",
                    tint = SlateBlueText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
