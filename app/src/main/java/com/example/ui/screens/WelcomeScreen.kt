package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.AppConfig
import com.example.R
import com.example.ui.components.FutureDropCrest
import com.example.ui.components.PremiumNavyBackground
import com.example.ui.theme.BrightGold
import com.example.ui.theme.MetallicGold
import com.example.ui.theme.RoyalNavy
import com.example.ui.theme.SlateBlueText
import kotlinx.coroutines.delay

@Composable
fun WelcomeScreen(
    onFinished: () -> Unit
) {
    val logoScale = remember { Animatable(0.75f) }
    val contentAlpha = remember { Animatable(0f) }

    val pulseTransition = rememberInfiniteTransition(label = "welcome_pulse")
    val haloRadiusScale by pulseTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_scale"
    )

    LaunchedEffect(Unit) {
        logoScale.animateTo(1f, animationSpec = tween(750, easing = FastOutSlowInEasing))
        contentAlpha.animateTo(1f, animationSpec = tween(600))
    }

    LaunchedEffect(Unit) {
        delay(AppConfig.WELCOME_AUTO_ADVANCE_MS)
        onFinished()
    }

    PremiumNavyBackground {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height * 0.44f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        MetallicGold.copy(alpha = 0.24f),
                        MetallicGold.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.minDimension * 0.48f * haloRadiusScale
                ),
                radius = size.minDimension * 0.48f * haloRadiusScale,
                center = center
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.scale(logoScale.value),
                contentAlignment = Alignment.Center
            ) {
                FutureDropCrest(size = 148.dp)
            }

            Spacer(Modifier.height(30.dp))

            Column(
                modifier = Modifier.alpha(contentAlpha.value),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "WELCOME TO",
                    style = MaterialTheme.typography.labelLarge.copy(
                        letterSpacing = 3.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MetallicGold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 38.sp,
                        letterSpacing = 2.sp
                    ),
                    color = BrightGold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.brand_institute_tagline),
                    style = MaterialTheme.typography.bodyLarge.copy(letterSpacing = 0.6.sp),
                    color = SlateBlueText,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(42.dp))
                LinearProgressIndicator(
                    modifier = Modifier.size(width = 120.dp, height = 3.dp),
                    color = MetallicGold,
                    trackColor = RoyalNavy
                )
            }
        }
    }
}
