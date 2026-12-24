@file:Suppress("DeprecatedApi")

package com.vesper.music.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/** Monochrome Vesper glass-mark reveal with a restrained moving specular highlight. */
@Composable
fun SplashScreen(onFinished: () -> Unit, reduceMotion: Boolean = false) {
    var started by remember { mutableStateOf(false) }
    val reveal by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 120 else 620, easing = FastOutSlowInEasing),
        label = "markReveal",
    )
    val wordmark by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 100 else 460, delayMillis = if (reduceMotion) 0 else 240),
        label = "wordmarkReveal",
    )
    val transition = rememberInfiniteTransition(label = "quietWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(if (reduceMotion) 4200 else 2100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wavePhase",
    )

    LaunchedEffect(Unit) {
        started = true
        delay(if (reduceMotion) 700 else 1900)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VesperColors.InkDeep)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Canvas(Modifier.size(164.dp).scale(0.96f + reveal * 0.04f).alpha(reveal)) {
                val left = Offset(size.width * 0.24f, size.height * 0.25f)
                val bottom = Offset(size.width * 0.50f, size.height * 0.78f)
                val right = Offset(size.width * 0.76f, size.height * 0.25f)
                val stroke = size.width * 0.075f
                val shimmer = if (reduceMotion) 0.72f else 0.48f + 0.42f * ((sin(phase) + 1f) / 2f)
                drawCircle(
                    color = Color.White.copy(alpha = 0.035f * reveal),
                    radius = size.width * (0.47f + shimmer * 0.015f),
                    style = Stroke(width = size.width * 0.006f),
                )
                drawLine(Color.White.copy(alpha = 0.24f * reveal), left, bottom, strokeWidth = stroke * 1.9f, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.24f * reveal), bottom, right, strokeWidth = stroke * 1.9f, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.96f * reveal), left, bottom, strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.96f * reveal), bottom, right, strokeWidth = stroke, cap = StrokeCap.Round)
                val glintX = size.width * (0.24f + 0.52f * ((sin(phase) + 1f) / 2f))
                drawCircle(Color.White.copy(alpha = shimmer * reveal), radius = size.width * 0.025f, center = Offset(glintX, size.height * 0.42f))
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = "VESPER",
                color = VesperColors.Gold2.copy(alpha = wordmark),
                fontFamily = VesperFonts.Serif,
                fontSize = 38.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 6.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "MUSIC, IN PURE FORM",
                color = VesperColors.Text.copy(alpha = wordmark * 0.52f),
                fontFamily = VesperFonts.Serif,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.6.sp,
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp)
                .size(width = 44.dp, height = 2.dp)
                .alpha(wordmark * 0.5f)
                .background(VesperColors.Gold2, CircleShape),
        )
    }
}
