package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Class
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.StudentDetails
import com.example.ui.components.BottomActionDock
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.NavyCard
import com.example.ui.components.PremiumNavyBackground
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.MetallicGold
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.NavyOutline
import com.example.ui.theme.SlateBlueText
import com.example.viewmodel.PaperValidationUiState

@Composable
fun StudentDetailsScreen(
    details: StudentDetails,
    paperValidation: PaperValidationUiState = PaperValidationUiState.Idle,
    analysisProgress: String = "",
    onRetryAnalysis: () -> Unit = {},
    onUpdate: ((StudentDetails) -> StudentDetails) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val focusManager = LocalFocusManager.current
    var showErrors by remember { mutableStateOf(false) }

    val trySubmit = {
        focusManager.clearFocus()
        if (details.isComplete()) {
            onSubmit()
        } else {
            showErrors = true
        }
    }

    PremiumNavyBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("details_back_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = BrightGold
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Student Details",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Enter your exact candidate details. These will be printed on your Future Drop golden certificate.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = SlateBlueText
                )

                when (paperValidation) {
                    is PaperValidationUiState.Checking -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ElevatedNavy.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, MetallicGold.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = BrightGold,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = analysisProgress.ifBlank { "Analysing question paper in background..." },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = BrightGold
                                )
                            }
                        }
                    }

                    is PaperValidationUiState.Accepted -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = EmeraldContainer.copy(alpha = 0.8f),
                            border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = EmeraldSuccess,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Paper verified (${paperValidation.analysis.subject}) — ready to start",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EmeraldSuccess
                                )
                            }
                        }
                    }

                    is PaperValidationUiState.Error,
                    is PaperValidationUiState.Rejected -> {
                        val msg = when (paperValidation) {
                            is PaperValidationUiState.Error -> paperValidation.message
                            is PaperValidationUiState.Rejected -> paperValidation.reason
                            else -> ""
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ElevatedNavy.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = CrimsonAlert,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f)
                                )
                                if (paperValidation is PaperValidationUiState.Error) {
                                    TextButton(onClick = onRetryAnalysis) {
                                        Text("Retry", color = BrightGold)
                                    }
                                }
                            }
                        }
                    }

                    else -> Unit
                }

                NavyCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MetallicGold.copy(alpha = 0.45f)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        // 1. Full Name
                        StudentField(
                            value = details.fullName,
                            onValueChange = { text -> onUpdate { it.copy(fullName = text) } },
                            label = "Full Name",
                            placeholder = "Enter your full name",
                            icon = Icons.Rounded.Person,
                            isError = showErrors && details.fullName.isBlank(),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            testTag = "input_full_name"
                        )

                        // 2. Class (numbers only)
                        StudentField(
                            value = details.studentClass,
                            onValueChange = { text ->
                                val digitsOnly = text.filter { it.isDigit() }
                                onUpdate { it.copy(studentClass = digitsOnly) }
                            },
                            label = "Class",
                            placeholder = "e.g. 10",
                            icon = Icons.Rounded.Class,
                            isError = showErrors && details.studentClass.isBlank(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            testTag = "input_class"
                        )

                        // 3. Roll Number (numbers only)
                        StudentField(
                            value = details.rollNumber,
                            onValueChange = { text ->
                                val digitsOnly = text.filter { it.isDigit() }
                                onUpdate { it.copy(rollNumber = digitsOnly) }
                            },
                            label = "Roll Number",
                            placeholder = "e.g. 24015",
                            icon = Icons.Rounded.Numbers,
                            isError = showErrors && details.rollNumber.isBlank(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            testTag = "input_roll_number"
                        )

                        // 4. School Name
                        StudentField(
                            value = details.schoolName,
                            onValueChange = { text -> onUpdate { it.copy(schoolName = text) } },
                            label = "School Name",
                            placeholder = "Enter your school or institute",
                            icon = Icons.Rounded.School,
                            isError = showErrors && details.schoolName.isBlank(),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            testTag = "input_school_name"
                        )

                        // 5. Board / Medium (Done submits)
                        StudentField(
                            value = details.boardOrMedium,
                            onValueChange = { text -> onUpdate { it.copy(boardOrMedium = text) } },
                            label = "Board / Medium",
                            placeholder = "e.g. CBSE / English",
                            icon = Icons.Rounded.Badge,
                            isError = showErrors && details.boardOrMedium.isBlank(),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { trySubmit() }
                            ),
                            testTag = "input_board_medium"
                        )
                    }
                }

                if (showErrors && !details.isComplete()) {
                    Text(
                        text = "Please complete all fields before starting the exam.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CrimsonAlert,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                Spacer(Modifier.height(12.dp))
            }

            BottomActionDock {
                GoldPrimaryButton(
                    text = stringResource(R.string.action_start_exam),
                    icon = Icons.Rounded.PlayArrow,
                    onClick = trySubmit,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "start_exam_button"
                )
            }
        }
    }
}

@Composable
private fun StudentField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    icon: ImageVector,
    isError: Boolean,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    testTag: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder, color = SlateBlueText.copy(alpha = 0.65f)) },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isError) CrimsonAlert else MetallicGold
            )
        },
        singleLine = true,
        isError = isError,
        supportingText = if (isError) {
            { Text("Required field", color = CrimsonAlert) }
        } else {
            null
        },
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MetallicGold,
            unfocusedBorderColor = NavyOutline,
            focusedLabelColor = BrightGold,
            unfocusedLabelColor = SlateBlueText,
            focusedTextColor = MaterialTheme.colorScheme.onBackground,
            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
            cursorColor = MetallicGold,
            focusedContainerColor = ElevatedNavy.copy(alpha = 0.5f),
            unfocusedContainerColor = ElevatedNavy.copy(alpha = 0.25f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}
