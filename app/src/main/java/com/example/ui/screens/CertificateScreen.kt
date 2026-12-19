package com.example.ui.screens

import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.AppConfig
import com.example.R
import com.example.data.ExamAttemptRecord
import com.example.data.formatMarks
import com.example.ui.components.FutureDropCrest
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.NavySecondaryButton
import com.example.ui.components.PremiumNavyBackground
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CinzelFontFamily
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.MetallicGold
import com.example.ui.theme.RoyalNavy
import com.example.ui.theme.SlateBlueText
import com.example.utils.ImageAndPdfUtils
import com.example.utils.ImmersiveFocusMode
import com.example.utils.LockScreenOrientation
import java.io.File

@Composable
fun CertificateScreen(
    record: ExamAttemptRecord,
    onSaveCertificate: (alsoSaveToGallery: Boolean, onDone: (File?, Boolean) -> Unit) -> Unit,
    onDoneToHome: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    // Lock Certificate screen strictly to Landscape 16:9 presentation
    LockScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
    ImmersiveFocusMode(enabled = true)

    val context = LocalContext.current
    var isSaving by remember { mutableStateOf(false) }
    var savedFileForDialog by remember { mutableStateOf<File?>(null) }
    var gallerySavedFlag by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        onDoneToHome()
    }

    PremiumNavyBackground {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 16:9 Golden Certificate Canvas — ZERO instructions or extra copy on it
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                GoldenCertificateCanvas(
                    record = record,
                    modifier = Modifier
                        .aspectRatio(16f / 9f)
                        .shadow(18.dp, RoundedCornerShape(8.dp), ambientColor = MetallicGold.copy(alpha = 0.55f))
                        .testTag("golden_certificate_card")
                )
            }

            // Action Buttons Outside the Certificate Surface
            Column(
                modifier = Modifier.width(136.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GoldPrimaryButton(
                    text = if (isSaving) "Saving..." else stringResource(R.string.action_save),
                    icon = Icons.Rounded.Download,
                    enabled = !isSaving,
                    onClick = {
                        isSaving = true
                        onSaveCertificate(true) { file, galleryOk ->
                            isSaving = false
                            savedFileForDialog = file
                            gallerySavedFlag = galleryOk
                            if (galleryOk) {
                                onShowMessage("Certificate saved to History and Gallery.")
                            } else {
                                onShowMessage("Certificate saved to History.")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    height = 50.dp,
                    testTag = "certificate_save_button"
                )

                NavySecondaryButton(
                    text = stringResource(R.string.action_done),
                    icon = Icons.Rounded.Check,
                    onClick = onDoneToHome,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "certificate_done_button"
                )
            }
        }
    }

    savedFileForDialog?.let { file ->
        AlertDialog(
            onDismissRequest = { savedFileForDialog = null },
            containerColor = RoyalNavy,
            title = {
                Text("Certificate Saved", color = MaterialTheme.colorScheme.onBackground)
            },
            text = {
                Text(
                    if (gallerySavedFlag) {
                        "Your golden certificate is saved in History and your phone Gallery (Pictures/FutureDrop)."
                    } else {
                        "Your golden certificate is saved in History."
                    },
                    color = SlateBlueText
                )
            },
            confirmButton = {
                GoldPrimaryButton(
                    text = stringResource(R.string.action_share),
                    icon = Icons.Rounded.Share,
                    onClick = {
                        savedFileForDialog = null
                        ImageAndPdfUtils.shareImageFile(context, file)
                    },
                    height = 48.dp,
                    testTag = "certificate_share_button"
                )
            },
            dismissButton = {
                TextButton(onClick = { savedFileForDialog = null }) {
                    Text("Close", color = BrightGold)
                }
            }
        )
    }
}

@Composable
private fun GoldenCertificateCanvas(
    record: ExamAttemptRecord,
    modifier: Modifier = Modifier
) {
    val goldBorderBrush = Brush.linearGradient(
        listOf(
            Color(0xFF9B6B16),
            MetallicGold,
            BrightGold,
            Color(0xFFC7922A),
            Color(0xFF8D5F10)
        )
    )
    val certBgBrush = Brush.linearGradient(
        listOf(
            Color(0xFFFFFDF6),
            Color(0xFFFDF3D3),
            Color(0xFFF5E2AA),
            Color(0xFFFFFBF0)
        )
    )

    Box(
        modifier = modifier
            .background(certBgBrush, RoundedCornerShape(8.dp))
            .border(6.dp, goldBorderBrush, RoundedCornerShape(8.dp))
            .padding(10.dp)
            .border(1.5.dp, AntiqueGold, RoundedCornerShape(4.dp))
            .padding(horizontal = 24.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Logo + Institute Name + Golden Title
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FutureDropCrest(size = 42.dp)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "FUTURE DROP",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = CinzelFontFamily,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp,
                        fontSize = 11.sp
                    ),
                    color = DeepNavy
                )
                Text(
                    text = stringResource(R.string.certificate_title),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontFamily = CinzelFontFamily,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 4.sp,
                        fontSize = 30.sp,
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color(0xFF8D5F10),
                                Color(0xFFD4A12E),
                                Color(0xFF9B6B16)
                            )
                        )
                    )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(1.5.dp)
                        .background(goldBorderBrush)
                )
            }

            // Student Name & Exam Credentials
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = record.studentDetails.fullName.ifBlank { "Student" },
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = CinzelFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
                    ),
                    color = DeepNavy,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Class ${record.studentDetails.studentClass}  •  ${record.studentDetails.schoolName}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = Color(0xFF21345C),
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "${record.paperAnalysis.subject}  •  ${record.studentDetails.boardOrMedium} / ${record.paperAnalysis.language}",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    ),
                    color = DeepNavy,
                    textAlign = TextAlign.Center
                )
            }

            // Marks Badge & Date
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DeepNavy,
                    border = BorderStroke(2.dp, goldBorderBrush)
                ) {
                    Text(
                        text = "${formatMarks(record.evaluationResult.scoredMarks)} / ${formatMarks(record.evaluationResult.totalMarks)}",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = CinzelFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp
                        ),
                        color = BrightGold,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = record.formattedDate,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                    color = Color(0xFF475569)
                )
            }

            // Bottom Email in strictly lowercase
            Text(
                text = AppConfig.CERTIFICATE_FOOTER_EMAIL.lowercase(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 10.sp,
                    letterSpacing = 0.6.sp
                ),
                color = Color(0xFF6E5015)
            )
        }
    }
}
