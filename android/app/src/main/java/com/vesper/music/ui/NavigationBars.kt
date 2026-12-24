package com.vesper.music.ui

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxSize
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
import kotlin.math.roundToInt

/** Classical Glass floating top bar: gold monogram, serif wordmark, quiet glass actions. */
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
            .height(58.dp)
            .liquidGlass(cornerRadius = 99.dp, alphaBoost = 1.05f, elevation = 16.dp)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onBrandClick)
                .padding(end = 12.dp, start = 2.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(VesperColors.Gold2, VesperColors.Gold)))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("V", color = VesperColors.InkOnGold, fontFamily = VesperFonts.Serif, fontWeight = FontWeight.Black, fontSize = 17.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "VESPER",
                    color = VesperColors.Text,
                    fontFamily = VesperFonts.Serif,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 4.sp,
                )
                Text(
                    text = "JIOSAAVN · AUDIUS · YOUR VAULT",
                    color = VesperColors.TextFaint,
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            TopCircleBtn("⌕", onSearchClick)
            TopCircleBtn("◎", onOpenPlayer)
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(VesperColors.Gold2, VesperColors.Gold)))
                    .border(1.dp, Color.White.copy(alpha = 0.38f), CircleShape)
                    .clickable(onClick = onProfileClick),
                contentAlignment = Alignment.Center,
            ) {
                Text(avatarLetter, color = VesperColors.InkOnGold, fontFamily = VesperFonts.Serif, fontWeight = FontWeight.Black, fontSize = 15.sp)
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
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, VesperColors.Line2, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, color = VesperColors.Text.copy(alpha = 0.9f), fontSize = 16.sp)
    }
}

/**
 * Floating translucent glass bottom navigation pill with a morphing ivory lens.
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
            .liquidGlass(cornerRadius = 99.dp, alphaBoost = 1.15f, elevation = 22.dp)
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

        // Classical lens pill indicator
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
                            VesperColors.Text.copy(alpha = if (dragging) 0.26f else 0.17f),
                            VesperColors.Text.copy(alpha = if (dragging) 0.11f else 0.07f),
                            VesperColors.Gold.copy(alpha = if (dragging) 0.18f else 0.10f),
                        )
                    )
                ),
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val r = size.height / 2f
                // Warm top meniscus specular reflection
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to VesperColors.Gold2.copy(alpha = if (dragging) 0.60f else 0.40f),
                        0.5f to Color.Transparent,
                    ),
                    topLeft = Offset(size.width * 0.1f + lensShift * 0.3f, 2f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.8f, size.height * 0.46f),
                    cornerRadius = CornerRadius(r, r),
                )
                // Gold/ivory curved rim
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        0f to VesperColors.Gold2.copy(alpha = if (dragging) 0.68f else 0.42f),
                        0.5f to VesperColors.Text.copy(alpha = if (dragging) 0.72f else 0.46f),
                        1f to VesperColors.Gold.copy(alpha = if (dragging) 0.66f else 0.40f),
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
                        color = if (isSelected) VesperColors.Gold2 else VesperColors.TextDim.copy(alpha = 0.72f),
                        fontSize = if (isSelected) 20.sp else 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.scale(if (isSelected) 1.06f else 1f),
                    )
                    Text(
                        text = tab.label.uppercase(),
                        color = if (isSelected) VesperColors.Text else VesperColors.TextDim.copy(alpha = 0.72f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp,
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
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .liquidGlass(cornerRadius = 24.dp, alphaBoost = 1.12f, elevation = 16.dp)
            .clickable(onClick = onExpand),
    ) {
        // Bottom gold progress hairline
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(2.5.dp)
                .background(Brush.horizontalGradient(listOf(VesperColors.Gold, VesperColors.Gold2))),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Brush.linearGradient(listOf(VesperColors.Sky.copy(alpha = 0.35f), VesperColors.Ink2, VesperColors.Gold.copy(alpha = 0.28f))))
                    .border(1.dp, VesperColors.Line2, RoundedCornerShape(13.dp)),
            ) {
                VesperArtwork(
                    url = track.imageUrl,
                    fallbackTitle = track.title,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = VesperColors.Text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = VesperColors.TextDim, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                text = if (isLiked) "♥" else "♡",
                color = if (isLiked) VesperColors.Pink else VesperColors.Text.copy(alpha = 0.8f),
                fontSize = 19.sp,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onLike).padding(8.dp),
            )
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(VesperColors.Gold2, VesperColors.Gold)))
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (isPlaying) "❚❚" else "▶", color = VesperColors.InkOnGold, fontSize = if (isPlaying) 11.sp else 13.sp, fontWeight = FontWeight.Black)
            }
            Text(
                text = "⏭",
                color = VesperColors.Text.copy(alpha = 0.84f),
                fontSize = 16.sp,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onNext).padding(8.dp),
            )
        }
    }
}
