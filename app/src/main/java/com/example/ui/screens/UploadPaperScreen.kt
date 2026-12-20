package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.UploadedPaperFile
import com.example.ui.components.BottomActionDock
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.NavyCard
import com.example.ui.components.NavySecondaryButton
import com.example.ui.components.PremiumNavyBackground
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.MetallicGold
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.SlateBlueText
import com.example.utils.ImageAndPdfUtils
import com.example.viewmodel.PaperValidationUiState

@Composable
fun UploadPaperScreen(
    uploadedFile: UploadedPaperFile?,
    previewBitmap: Bitmap?,
    errorMessage: String?,
    paperValidation: PaperValidationUiState = PaperValidationUiState.Idle,
    analysisProgress: String = "",
    onFileSelected: (android.net.Uri) -> Unit,
    onClearFile: () -> Unit,
    onAnalyse: () -> Unit,
    onContinueToDetails: () -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onFileSelected(uri)
    }

    val openPicker = {
        documentPicker.launch(arrayOf("application/pdf", "image/*"))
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
                IconButton(onClick = onBack, modifier = Modifier.testTag("upload_back_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = BrightGold
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.upload_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Text(
                    text = "Select a question paper PDF or photo from your phone. Works with CBSE, UP Board, MH Board, NEET, JEE, or any language.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = SlateBlueText
                )

                // Upload Dropzone Card
                if (uploadedFile == null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 250.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .border(
                                width = 1.8.dp,
                                color = MetallicGold.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(24.dp)
                            )
                            .clickable(onClick = openPicker)
                            .testTag("upload_pick_area"),
                        color = ElevatedNavy.copy(alpha = 0.45f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(CircleShape)
                                    .background(MetallicGold.copy(alpha = 0.16f))
                                    .border(1.5.dp, MetallicGold, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.UploadFile,
                                    contentDescription = "Upload PDF or image",
                                    tint = BrightGold,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Spacer(Modifier.height(18.dp))
                            Text(
                                text = "Tap to choose PDF or Image",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "PDF, JPG, PNG, or WEBP • Up to 18 MB",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateBlueText,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    NavyCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = MetallicGold.copy(alpha = 0.6f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MetallicGold.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = BrightGold,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = uploadedFile.fileName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${ImageAndPdfUtils.formatFileSize(uploadedFile.sizeBytes)} • Ready to analyse",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SlateBlueText
                                )
                            }
                            IconButton(
                                onClick = onClearFile,
                                modifier = Modifier.testTag("upload_remove_file_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove file",
                                    tint = SlateBlueText
                                )
                            }
                        }

                        if (previewBitmap != null) {
                            Spacer(Modifier.height(16.dp))
                            Image(
                                bitmap = previewBitmap.asImageBitmap(),
                                contentDescription = "Selected question paper preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 280.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, NavyOutline, RoundedCornerShape(14.dp))
                            )
                        }

                        if (paperValidation is PaperValidationUiState.Checking ||
                            paperValidation is PaperValidationUiState.Accepted ||
                            analysisProgress.isNotBlank()
                        ) {
                            Spacer(Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MetallicGold.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, MetallicGold.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (paperValidation is PaperValidationUiState.Checking) {
                                        CircularProgressIndicator(
                                            color = BrightGold,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                    }
                                    Text(
                                        text = when (paperValidation) {
                                            is PaperValidationUiState.Accepted -> "Paper verified! Ready to start."
                                            is PaperValidationUiState.Checking -> analysisProgress.ifBlank { "Reading document..." }
                                            else -> analysisProgress
                                        },
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = BrightGold
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        NavySecondaryButton(
                            text = "Choose a different file",
                            icon = Icons.Rounded.UploadFile,
                            onClick = openPicker,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "upload_change_file_button"
                        )
                    }
                }

                // Error Banner
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = CrimsonContainer,
                        border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = CrimsonAlert,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }
            }

            BottomActionDock {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (uploadedFile != null && paperValidation is PaperValidationUiState.Checking) {
                        NavySecondaryButton(
                            text = "Enter Details While Analysing",
                            onClick = onContinueToDetails,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "upload_continue_details_button"
                        )
                    }
                    GoldPrimaryButton(
                        text = if (paperValidation is PaperValidationUiState.Accepted) {
                            "View Verified Paper"
                        } else {
                            stringResource(R.string.action_analyse)
                        },
                        icon = Icons.Rounded.AutoAwesome,
                        enabled = uploadedFile != null,
                        onClick = onAnalyse,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "upload_analyse_button"
                    )
                }
            }
        }
    }
}
