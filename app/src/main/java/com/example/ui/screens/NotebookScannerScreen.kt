package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.ui.components.BottomActionDock
import com.example.ui.components.GoldPillBadge
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.NavySecondaryButton
import com.example.ui.components.PremiumNavyBackground
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MetallicGold
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.RoyalNavy
import com.example.ui.theme.SlateBlueText
import com.example.utils.AlertFeedbackUtils
import com.example.utils.KeepScreenOn
import com.example.viewmodel.ScannerUiState
import java.io.File
import java.util.concurrent.Executors

@Composable
fun NotebookScannerScreen(
    scannerState: ScannerUiState,
    onFrameForAutoScan: (Bitmap) -> Unit,
    onManualCapture: (Bitmap) -> Unit,
    onDeletePage: (String) -> Unit,
    onContinueToReview: () -> Unit,
    onBackToCamera: () -> Unit,
    onStartEvaluation: () -> Unit
) {
    // Locked: student can NEVER navigate back to the locked OMR sheet
    BackHandler(enabled = true) {
        if (scannerState.showReviewStep) onBackToCamera()
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    KeepScreenOn()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(scannerState.showSuccessTick) {
        if (scannerState.showSuccessTick) {
            AlertFeedbackUtils.vibrateQuickTap(context)
        }
    }

    if (scannerState.showReviewStep) {
        ScannerReviewScreen(
            scannerState = scannerState,
            onDeletePage = onDeletePage,
            onAddMorePages = onBackToCamera,
            onNext = onStartEvaluation
        )
        return
    }

    if (!hasCameraPermission) {
        PremiumNavyBackground {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(RoyalNavy)
                        .border(2.dp, MetallicGold, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = BrightGold,
                        modifier = Modifier.size(40.dp)
                    )
                }
                Spacer(Modifier.height(22.dp))
                Text(
                    text = "Camera permission needed",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Allow rear camera access so Future Drop can auto-scan your written notebook answer pages.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = SlateBlueText,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(28.dp))
                GoldPrimaryButton(
                    text = "Grant Camera Access",
                    icon = Icons.Rounded.CameraAlt,
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.fillMaxWidth(0.85f),
                    testTag = "scanner_grant_permission_button"
                )
            }
        }
        return
    }

    val previewView = remember { PreviewView(context) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { analyzerExecutor.shutdown() }
    }

    LaunchedEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val cameraProvider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { imgAnalysis ->
                        imgAnalysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                            try {
                                val bmp = imageProxyToBitmap(imageProxy)
                                if (bmp != null) {
                                    onFrameForAutoScan(bmp)
                                }
                            } catch (e: Exception) {
                                Log.w("NotebookScanner", "Frame analysis skipped", e)
                            } finally {
                                imageProxy.close()
                            }
                        }
                    }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture,
                    analysis
                )
            }.onFailure { err ->
                Log.e("NotebookScanner", "Failed to bind CameraX", err)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Live Rear Camera Feed
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Scanning Reticle Frame (QR-like crisp guide)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 26.dp, vertical = 132.dp)
                .border(
                    width = 2.5.dp,
                    color = when {
                        scannerState.showSuccessTick -> EmeraldSuccess
                        scannerState.isBlurry -> AmberWarning
                        scannerState.isAiChecking -> BrightGold
                        else -> MetallicGold.copy(alpha = 0.85f)
                    },
                    shape = RoundedCornerShape(22.dp)
                )
        )

        // Quick Success Tick Flash
        AnimatedVisibility(
            visible = scannerState.showSuccessTick,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                color = EmeraldSuccess.copy(alpha = 0.92f),
                shape = CircleShape
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Page captured",
                    tint = Color.White,
                    modifier = Modifier
                        .padding(16.dp)
                        .size(64.dp)
                )
            }
        }

        // Top Overlay Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(MidnightNavy.copy(alpha = 0.78f))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.DocumentScanner,
                        contentDescription = null,
                        tint = BrightGold,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Notebook Auto-Scan",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                }
                GoldPillBadge(
                    text = if (scannerState.pages.isEmpty()) "0 Pages" else "Page ${scannerState.pages.size} captured"
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (scannerState.isAiChecking) {
                    CircularProgressIndicator(
                        color = BrightGold,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = scannerState.statusMessage,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = when {
                        scannerState.isBlurry -> AmberWarning
                        scannerState.showSuccessTick -> EmeraldSuccess
                        else -> BrightGold
                    },
                    textAlign = TextAlign.Center
                )
            }
            if (!scannerState.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = scannerState.errorMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = CrimsonAlert,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Bottom Thumbnails + Capture + Continue Dock
        Surface(
            color = MidnightNavy.copy(alpha = 0.9f),
            border = BorderStroke(1.dp, MetallicGold.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (scannerState.pages.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(scannerState.pages, key = { it.id }) { page ->
                            Box(
                                modifier = Modifier
                                    .width(68.dp)
                                    .height(84.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.2.dp, MetallicGold, RoundedCornerShape(10.dp))
                            ) {
                                Image(
                                    painter = rememberAsyncImagePainter(File(page.filePath)),
                                    contentDescription = "Page ${page.pageNumber}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    color = MidnightNavy.copy(alpha = 0.8f),
                                    shape = RoundedCornerShape(bottomEnd = 8.dp),
                                    modifier = Modifier.align(Alignment.TopStart)
                                ) {
                                    Text(
                                        text = "${page.pageNumber}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BrightGold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeletePage(page.id) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .testTag("delete_scan_page_${page.pageNumber}")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(CrimsonAlert),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.cd_delete_page),
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Manual shutter fallback for dim rooms / emulators
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = RoyalNavy,
                        border = BorderStroke(1.5.dp, MetallicGold),
                        modifier = Modifier
                            .height(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                imageCapture.takePicture(
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageCapturedCallback() {
                                        override fun onCaptureSuccess(image: ImageProxy) {
                                            val bmp = imageProxyToBitmap(image)
                                            image.close()
                                            if (bmp != null) onManualCapture(bmp)
                                        }

                                        override fun onError(exception: ImageCaptureException) {
                                            Log.e("NotebookScanner", "Manual capture error", exception)
                                        }
                                    }
                                )
                            }
                            .testTag("scanner_manual_capture_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = "Capture page",
                                tint = BrightGold,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Capture",
                                style = MaterialTheme.typography.labelLarge,
                                color = BrightGold
                            )
                        }
                    }

                    if (scannerState.pages.isNotEmpty()) {
                        GoldPrimaryButton(
                            text = stringResource(R.string.action_continue),
                            icon = Icons.AutoMirrored.Rounded.ArrowForward,
                            onClick = onContinueToReview,
                            modifier = Modifier.weight(1f),
                            height = 54.dp,
                            testTag = "scanner_continue_button"
                        )
                    } else {
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Auto-captures sharp pages",
                                style = MaterialTheme.typography.labelMedium,
                                color = SlateBlueText,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerReviewScreen(
    scannerState: ScannerUiState,
    onDeletePage: (String) -> Unit,
    onAddMorePages: () -> Unit,
    onNext: () -> Unit
) {
    PremiumNavyBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Scanned Notebook Pages",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${scannerState.pages.size} page(s) ready for AI examiner grading",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateBlueText
                    )
                }
                GoldPillBadge(text = "${scannerState.pages.size}")
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(scannerState.pages, key = { it.id }) { page ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.75f)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.2.dp, MetallicGold.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                    ) {
                        Image(
                            painter = rememberAsyncImagePainter(File(page.filePath)),
                            contentDescription = "Scanned page ${page.pageNumber}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            color = MidnightNavy.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(bottomEnd = 12.dp),
                            modifier = Modifier.align(Alignment.TopStart)
                        ) {
                            Text(
                                text = "Page ${page.pageNumber}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = BrightGold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        IconButton(
                            onClick = { onDeletePage(page.id) },
                            modifier = Modifier.align(Alignment.TopEnd)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(CrimsonAlert.copy(alpha = 0.92f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.cd_delete_page),
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            BottomActionDock {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NavySecondaryButton(
                        text = "Scan More",
                        icon = Icons.Rounded.AddAPhoto,
                        onClick = onAddMorePages,
                        modifier = Modifier.weight(1f),
                        testTag = "scanner_scan_more_button"
                    )
                    GoldPrimaryButton(
                        text = stringResource(R.string.action_next),
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        enabled = scannerState.pages.isNotEmpty(),
                        onClick = onNext,
                        modifier = Modifier.weight(1f),
                        testTag = "scanner_next_eval_button"
                    )
                }
            }
        }
    }
}

private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
    return runCatching {
        val raw = image.toBitmap()
        val rotation = image.imageInfo.rotationDegrees
        if (rotation != 0) {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        } else {
            raw
        }
    }.getOrNull()
}
