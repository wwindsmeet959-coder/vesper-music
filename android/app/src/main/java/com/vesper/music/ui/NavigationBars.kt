package com.vesper.music.ui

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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vesper.music.data.VesperTrack
import com.vesper.music.player.NavTab
import com.vesper.music.player.VesperArtwork
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Transparent floating glass top navigation bar with Fresnel edge dispersion. */
@Composable
fun FloatingGlassTopBar(
    avatarLetter: String,
    onBrandClick: () -> Unit,
    onSearchClick: () -> Unit,
    onOpenPlayer: () -> Unit,
    onProfileClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .liquidGlass(cornerRadius = 99.dp, alphaBoost = 1.05f, elevation = 16.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onBrandClick)
                .padding(end = 10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFFC4B5FD).copy(alpha = 0.3f), Color(0xFF60A5FA).copy(alpha = 0.2f))))
                    .border(1.dp, Color.White.copy(alpha = 0.32f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("ılı", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            }
            Spacer(Modifier.width(9.dp))
            Text("Vesper", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            TopCircleBtn("⌕", onSearchClick)
            TopCircleBtn("◎", onOpenPlayer)
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFFC4B5FD).copy(alpha = 0.55f), Color(0xFF60A5FA).copy(alpha = 0.45f))))
                    .border(1.dp, Color.White.copy(alpha = 0.42f), CircleShape)
                    .clickable(onClick = onProfileClick),
                contentAlignment = Alignment.Center,
            ) {
                Text(avatarLetter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun TopCircleBtn(glyph: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.1f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp)
    }
}

/**
 * Floating translucent glass bottom navigation pill with iOS-style morphing lens slider.
 * Supports tap, left<->right horizontal drag, velocity-shifted internal reflection,
 * and stand/dwell auto-switching (160ms pause over any tab).
 */
@Composable
fun FloatingGlassNavDock(
    activeTab: NavTab,
    onSelectTab: (NavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = NavTab.entries
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var dragging by remember { mutableStateOf(false) }
    var dragPx by remember { mutableFloatStateOf(0f) }
    var lensShift by remember { mutableFloatStateOf(0f) }
    var hoverIndex by remember { mutableStateOf(tabs.indexOf(activeTab)) }
    var dwellJob by remember { mutableStateOf<Job?>(null) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .liquidGlass(cornerRadius = 99.dp, alphaBoost = 1.2f, elevation = 22.dp)
            .padding(5.dp),
    ) {
        val totalPx = with(density) { maxWidth.toPx() }
        val segPx = totalPx / tabs.size
        val targetPx = tabs.indexOf(activeTab) * segPx

        val animatedX by animateFloatAsState(
            targetValue = if (dragging) dragPx else targetPx,
            animationSpec = if (dragging) tween(0) else spring(dampingRatio = 0.62f, stiffness = 360f),
            label = "navX",
        )
        val scaleX by animateFloatAsState(
            targetValue = if (dragging) 1.06f else 1f,
            animationSpec = spring(dampingRatio = 0.65f, stiffness = 400f),
            label = "navSX",
        )
        val scaleY by animateFloatAsState(
            targetValue = if (dragging) 1.09f else 1f,
            animationSpec = spring(dampingRatio = 0.65f, stiffness = 400f),
            label = "navSY",
        )

        // Curved liquid glass lens pill indicator
        Box(
            modifier = Modifier
                .offset { IntOffset(animatedX.roundToInt(), 0) }
                .width(with(density) { segPx.toDp() })
                .fillMaxHeight()
                .graphicsLayer {
                    this.scaleX = scaleX
                    this.scaleY = scaleY
                }
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (dragging) 0.36f else 0.25f),
                            Color.White.copy(alpha = if (dragging) 0.16f else 0.10f),
                            Color.White.copy(alpha = if (dragging) 0.22f else 0.13f),
                        )
                    )
                ),
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val r = size.height / 2f
                // Curved top meniscus specular reflection arc
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = if (dragging) 0.65f else 0.46f),
                        0.5f to Color.Transparent,
                    ),
                    topLeft = Offset(size.width * 0.1f + lensShift * 0.3f, 2f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.8f, size.height * 0.46f),
                    cornerRadius = CornerRadius(r, r),
                )
                // Chromatic curved-edge refraction fringe (cyan left, rose right)
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        0f to Color(0xFF7DD3FC).copy(alpha = if (dragging) 0.55f else 0.32f),
                        0.5f to Color.White.copy(alpha = if (dragging) 0.72f else 0.48f),
                        1f to Color(0xFFF9A8D4).copy(alpha = if (dragging) 0.55f else 0.32f),
                    ),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.4.dp.toPx()),
                )
            }
        }

        // Interactive overlay supporting both tap and left<->right slide + dwell switch
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .pointerInput(segPx, tabs) {
                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            dragging = true
                            dragPx = (start.x - segPx / 2f).coerceIn(0f, totalPx - segPx)
                            hoverIndex = (start.x / segPx).toInt().coerceIn(0, tabs.lastIndex)
                        },
                        onDragEnd = {
                            dwellJob?.cancel()
                            dragging = false
                            lensShift = 0f
                            val idx = ((dragPx + segPx / 2f) / segPx).toInt().coerceIn(0, tabs.lastIndex)
                            onSelectTab(tabs[idx])
                        },
                        onDragCancel = {
                            dwellJob?.cancel()
                            dragging = false
                            lensShift = 0f
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            dragPx = (dragPx + dragAmount).coerceIn(0f, totalPx - segPx)
                            lensShift = (dragAmount * 1.4f).coerceIn(-16f, 16f)
                            val idx = ((dragPx + segPx / 2f) / segPx).toInt().coerceIn(0, tabs.lastIndex)
                            if (idx != hoverIndex) {
                                hoverIndex = idx
                                dwellJob?.cancel()
                                dwellJob = scope.launch {
                                    delay(160L)
                                    if (dragging && hoverIndex == idx) onSelectTab(tabs[idx])
                                }
                            }
                        },
                    )
                },
        ) {
            tabs.forEachIndexed { i, tab ->
                val isSelected = if (dragging) i == hoverIndex else tab == activeTab
                val glyph = when (tab) {
                    NavTab.HOME -> "⌂"
                    NavTab.SEARCH -> "⌕"
                    NavTab.LIBRARY -> "♫"
                    NavTab.PROFILE -> "☺"
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable { onSelectTab(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = glyph,
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.56f),
                        fontSize = if (isSelected) 19.sp else 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.scale(if (isSelected) 1.08f else 1f),
                    )
                    Text(
                        text = tab.label,
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.56f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
fun FloatingMiniPlayer(
    track: VesperTrack,
    isPlaying: Boolean,
    isLiked: Boolean,
    progress: Float,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onLike: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val inf = rememberInfiniteTransition(label = "mini")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(11_000, easing = LinearEasing)), label = "spin")

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(62.dp)
            .liquidGlass(cornerRadius = 99.dp, alphaBoost = 1.15f, elevation = 16.dp)
            .clickable(onClick = onExpand),
    ) {
        // Bottom progress hairline
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(2.5.dp)
                .background(Brush.horizontalGradient(listOf(Color(0xFFC4B5FD), Color(0xFF60A5FA), Color(0xFFF472B6)))),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VesperArtwork(
                url = track.imageUrl,
                fallbackTitle = track.title,
                modifier = Modifier
                    .size(46.dp)
                    .graphicsLayer { if (isPlaying) rotationZ = spin }
                    .clip(CircleShape)
                    .border(1.5.dp, Color.White.copy(alpha = 0.34f), CircleShape),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = VesperColors.TextDim, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                text = if (isLiked) "♥" else "♡",
                color = if (isLiked) VesperColors.Pink else Color.White.copy(alpha = 0.85f),
                fontSize = 19.sp,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onLike).padding(8.dp),
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f))
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (isPlaying) "❚❚" else "▶", color = Color.White, fontSize = if (isPlaying) 12.sp else 14.sp)
            }
            Text(
                text = "⏭",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 17.sp,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onNext).padding(8.dp),
            )
        }
    }
}
