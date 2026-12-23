package com.vesper.music.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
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

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    var entered by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (entered) 1f else 0.4f, spring(dampingRatio = 0.58f, stiffness = 220f), label = "s")
    val alpha by animateFloatAsState(if (entered) 1f else 0f, tween(550), label = "a")
    val progress by animateFloatAsState(if (entered) 1f else 0f, tween(1750, delayMillis = 350, easing = FastOutSlowInEasing), label = "p")

    val inf = rememberInfiniteTransition(label = "splash")
    val orbit by inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(3400, easing = LinearEasing)), label = "orb")
    val barWave by inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "bars")

    LaunchedEffect(Unit) {
        entered = true
        delay(2350)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF1D1844), Color(0xFF070812), Color(0xFF030308))))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onFinished),
        contentAlignment = Alignment.Center,
    ) {
        // Concentric glass rings + orbiting orbs
        Canvas(modifier = Modifier.size(340.dp)) {
            val c = center
            listOf(92.dp.toPx(), 132.dp.toPx(), 164.dp.toPx()).forEachIndexed { idx, r ->
                drawCircle(
                    color = Color.White.copy(alpha = 0.16f - idx * 0.04f),
                    radius = r * scale,
                    center = c,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            val orb1 = Offset(c.x + cos(orbit) * 114.dp.toPx(), c.y + sin(orbit) * 114.dp.toPx())
            val orb2 = Offset(c.x + cos(orbit + PI.toFloat()) * 144.dp.toPx(), c.y + sin(orbit + PI.toFloat()) * 144.dp.toPx())
            drawCircle(Color.White, radius = 5.dp.toPx(), center = orb1)
            drawCircle(Color(0xFFC4B5FD).copy(alpha = 0.45f), radius = 14.dp.toPx(), center = orb1)
            drawCircle(Color(0xFFFBCFE8), radius = 4.dp.toPx(), center = orb2)
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.alpha(alpha),
        ) {
            Box(
                modifier = Modifier
                    .size(122.dp)
                    .scale(scale)
                    .liquidGlass(cornerRadius = 34.dp, alphaBoost = 1.35f, elevation = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(64.dp)) {
                    val heights = listOf(0.45f, 0.85f, 1.0f, 0.72f, 0.38f)
                    val bw = 6.dp.toPx()
                    val gap = (size.width - bw * heights.size) / (heights.size - 1)
                    heights.forEachIndexed { i, base ->
                        val pulse = (0.72f + 0.28f * sin(barWave + i * 0.9f)).coerceIn(0.35f, 1.08f)
                        val h = size.height * base * pulse
                        drawRoundRect(
                            brush = Brush.verticalGradient(listOf(Color(0xFFE9D5FF), Color(0xFF7DD3FC), Color(0xFFF472B6))),
                            topLeft = Offset(i * (bw + gap), (size.height - h) / 2f),
                            size = Size(bw, h),
                            cornerRadius = CornerRadius(bw / 2f, bw / 2f),
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Text("Vesper", color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.5).sp)
            Text("PURE LIQUID SOUND", color = VesperColors.TextDim, fontSize = 12.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(24.dp))
            Box(
                modifier = Modifier
                    .width(156.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress)
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(Color(0xFFC4B5FD), Color(0xFF60A5FA), Color(0xFFF472B6)))),
                )
            }
        }

        Text(
            text = "TAP TO ENTER",
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 11.sp,
            letterSpacing = 2.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 30.dp),
        )
    }
}
