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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A short portal-to-signal brand reveal. Tap anywhere to skip. */
@Composable
fun SplashScreen(onFinished: () -> Unit, reduceMotion: Boolean = false) {
    var started by remember { mutableStateOf(false) }
    val reveal by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 120 else 760, easing = FastOutSlowInEasing),
        label = "portalReveal",
    )
    val logoScale by animateFloatAsState(
        targetValue = if (started) 1f else 0.52f,
        animationSpec = tween(if (reduceMotion) 120 else 920, delayMillis = if (reduceMotion) 0 else 220, easing = FastOutSlowInEasing),
        label = "signalScale",
    )
    val wordmarkAlpha by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 100 else 620, delayMillis = if (reduceMotion) 0 else 680),
        label = "wordmarkReveal",
    )
    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 100 else 1500, delayMillis = if (reduceMotion) 0 else 250, easing = FastOutSlowInEasing),
        label = "loadingTrace",
    )
    val loop = rememberInfiniteTransition(label = "signalField")
    val phase by loop.animateFloat(
        0f, (2f * PI).toFloat(),
        infiniteRepeatable(tween(if (reduceMotion) 5000 else 2800, easing = LinearEasing), RepeatMode.Restart),
        label = "signalPhase",
    )
    LaunchedEffect(Unit) {
        started = true
        delay(if (reduceMotion) 800 else 2450)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF030407))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onFinished),
        contentAlignment = Alignment.Center,
    ) {
        // Soft, offset light fields give depth without competing with the mark.
        Box(Modifier.size(300.dp).align(Alignment.Center).blur(78.dp).background(Brush.radialGradient(listOf(Color(0xFF5B36C9).copy(alpha = 0.36f * reveal), Color.Transparent))))
        Box(Modifier.size(240.dp).align(Alignment.Center).padding(start = 115.dp, top = 130.dp).blur(65.dp).background(Brush.radialGradient(listOf(Color(0xFF0787A8).copy(alpha = 0.28f * reveal), Color.Transparent))))

        Canvas(Modifier.size(340.dp).alpha(reveal)) {
            val c = center
            val scale = size.minDimension / 340.dp.toPx()
            val base = 70.dp.toPx() * scale
            // Portal rings open at different speeds; the sweep gives a brief lens flare.
            listOf(1f to 0.20f, 1.42f to 0.13f, 1.92f to 0.075f).forEachIndexed { i, (factor, a) ->
                val r = base * factor * (0.82f + reveal * 0.18f) + sin(phase + i) * 2.dp.toPx()
                drawCircle(Color(0xFFC9B9FF).copy(alpha = a * reveal), r, c, style = Stroke(width = (if (i == 0) 1.5f else 1f) * scale))
            }
            val rayRadius = 158.dp.toPx() * scale
            repeat(32) { i ->
                val angle = i * (2f * PI.toFloat() / 32f) + phase * 0.12f
                val inner = 98.dp.toPx() * scale
                val strength = (0.12f + 0.5f * ((sin(phase * 1.7f + i * 0.8f) + 1f) / 2f)) * reveal
                drawLine(
                    color = listOf(Color(0xFFBFA9FF), Color(0xFF70DAFF), Color(0xFFFF88D1))[i % 3].copy(alpha = strength),
                    start = Offset(c.x + cos(angle) * inner, c.y + sin(angle) * inner),
                    end = Offset(c.x + cos(angle) * rayRadius, c.y + sin(angle) * rayRadius),
                    strokeWidth = (if (i % 4 == 0) 1.5f else 0.7f) * scale,
                )
            }
            // Bright arc marks the lens opening, then settles into the Vesper orbit.
            val sweep = 105f + reveal * 235f
            drawArc(
                brush = Brush.sweepGradient(listOf(Color.Transparent, Color(0xFF8DEBFF), Color(0xFFE6D7FF), Color(0xFFFF86D4), Color.Transparent), center = c),
                startAngle = phase * 30f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(c.x - base * 1.42f, c.y - base * 1.42f),
                size = Size(base * 2.84f, base * 2.84f),
                style = Stroke(width = 2.5.dp.toPx() * scale),
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(
                modifier = Modifier
                    .size(126.dp)
                    .scale(logoScale)
                    .liquidGlass(cornerRadius = 38.dp, alphaBoost = 1.4f, elevation = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(64.dp)) {
                    val heights = listOf(0.36f, 0.72f, 1f, 0.78f, 0.48f)
                    val bw = size.width * 0.105f
                    val gap = (size.width - bw * heights.size) / (heights.size - 1)
                    heights.forEachIndexed { i, base ->
                        val pulse = if (reduceMotion) 0.92f else 0.66f + 0.34f * ((sin(phase * 2f + i * 0.8f) + 1f) / 2f)
                        val h = size.height * base * pulse
                        drawRoundRect(
                            brush = Brush.verticalGradient(listOf(Color(0xFFF3EFFF), Color(0xFF83E8FF), Color(0xFFD38CFF))),
                            topLeft = Offset(i * (bw + gap), (size.height - h) / 2f),
                            size = Size(bw, h),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw, bw),
                        )
                    }
                }
            }
            Spacer(Modifier.height(25.dp))
            Text("VESPER", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = 7.sp, modifier = Modifier.alpha(wordmarkAlpha))
            Spacer(Modifier.height(7.dp))
            Text("SOUND IN A NEW LIGHT", color = Color(0xFFD2D0E4).copy(alpha = wordmarkAlpha * 0.82f), fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 3.1.sp)
            Spacer(Modifier.height(28.dp))
            Box(Modifier.size(width = 112.dp, height = 2.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    scaleX = progress
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                }.background(Brush.horizontalGradient(listOf(Color(0xFF78E7FF), Color(0xFFC8A6FF), Color(0xFFFF82CE)))))
            }
        }
        Text(
            "TAP TO ENTER",
            color = Color.White.copy(alpha = 0.44f),
            fontSize = 10.sp,
            letterSpacing = 2.3.sp,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 30.dp),
        )
    }
}
