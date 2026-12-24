package com.vesper.music.ui

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vesper.music.data.VesperPresets
import com.vesper.music.data.VesperTrack
import com.vesper.music.player.HzPanelTab
import com.vesper.music.player.LyricsStyle
import com.vesper.music.player.RepeatMode as PlayerRepeatMode
import com.vesper.music.player.VesperArtwork
import com.vesper.music.player.VesperUiState
import com.vesper.music.player.VtDrawerMode

@Composable
fun PlayerOverlay(
    ui: VesperUiState,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSeekSeconds: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleSleep: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onToggleLike: (VesperTrack) -> Unit,
    onSelectHzTab: (HzPanelTab) -> Unit,
    onSelectLyricsStyle: (LyricsStyle) -> Unit,
    onToggleVtDrawer: (VtDrawerMode) -> Unit,
    onCloseVtDrawer: () -> Unit,
    onPlayQueue: (List<VesperTrack>, Int) -> Unit,
    onApplyEqPreset: (String) -> Unit,
    onSetEqBand: (Int, Int) -> Unit,
    onAddToPlaylist: (String, VesperTrack) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onSetLyricsOffset: (Long) -> Unit,
    onCycleAbLoop: () -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    // A landscape phone has little vertical room; reserve the wider tablet layout
    // for windows that can actually support it.
    val isTabletLandscape = isLandscape && (
        configuration.smallestScreenWidthDp >= 600 ||
            (configuration.screenWidthDp >= 840 && configuration.screenHeightDp >= 500)
        )
    var showAddPlDialog by remember { mutableStateOf(false) }
    var artworkPalette by remember(ui.currentTrack?.id) { mutableStateOf<List<Color>?>(null) }
    val playerPalette = artworkPalette ?: VesperColors.paletteFor(ui.currentTrack?.id).let { listOf(it.first, it.second, it.third) }

    AnimatedVisibility(
        visible = ui.playerOpen,
        enter = slideInVertically(initialOffsetY = { it }, animationSpec = spring(dampingRatio = 0.85f, stiffness = 260f)) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(260)) + fadeOut(),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
            ) { /* Keep taps on the player surface from reaching the screen behind it. */ },
        ) {
            AuroraBackdrop(ui.currentTrack?.id, playerPalette, reduceMotion = ui.persisted.reduceMotion)
            VesperArtwork(
                url = ui.currentTrack?.imageUrl,
                fallbackTitle = ui.currentTrack?.title ?: "Vesper",
                modifier = Modifier.size(1.dp).alpha(0f),
                onPalette = { artworkPalette = it },
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0x55060711), Color(0xBB060711)))),
            )

            Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
                // Orientation-driven header (NO manual Vertical/Horizontal toggle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures { _, drag -> if (drag > 22f) onClose() }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    HeaderBtn("⌄", onClose)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "NOW PLAYING",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                        )
                        Text("Vesper", color = VesperColors.TextDim, fontFamily = VesperFonts.Serif, fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val track = ui.currentTrack
                        val liked = track != null && ui.persisted.likes.any { it.id == track.id }
                        HeaderBtn(if (liked) "♥" else "♡") { track?.let(onToggleLike) }
                        HeaderBtn("↗") {
                            val t = ui.currentTrack ?: return@HeaderBtn
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Listening to \"${t.title}\" by ${t.artist} on Vesper")
                            }
                            context.startActivity(Intent.createChooser(send, "Share Track"))
                        }
                        HeaderBtn("+") { if (ui.currentTrack != null) showAddPlDialog = true }
                    }
                }

                // Pure Orientation Switch
                if (isTabletLandscape) {
                    HorizontalPlayerStage(
                        ui = ui,
                        artworkPalette = playerPalette,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrev = onPrev,
                        onSeekFraction = onSeekFraction,
                        onSeekSeconds = onSeekSeconds,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        onCycleSpeed = onCycleSpeed,
                        onCycleSleep = onCycleSleep,
                        onSetVolume = onSetVolume,
                        onToggleLike = onToggleLike,
                        onSelectTab = onSelectHzTab,
                        onSelectLyricsStyle = onSelectLyricsStyle,
                        onPlayQueue = onPlayQueue,
                        onApplyEqPreset = onApplyEqPreset,
                        onSetEqBand = onSetEqBand,
                        onMoveQueueItem = onMoveQueueItem,
                        onRemoveQueueItem = onRemoveQueueItem,
                        onClearQueue = onClearQueue,
                        onSetLyricsOffset = onSetLyricsOffset,
                        onCycleAbLoop = onCycleAbLoop,
                    )
                } else if (isLandscape) {
                    PhoneLandscapePlayerStage(
                        ui = ui,
                        artworkPalette = playerPalette,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrev = onPrev,
                        onSeekFraction = onSeekFraction,
                        onSeekSeconds = onSeekSeconds,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        onCycleSpeed = onCycleSpeed,
                        onCycleSleep = onCycleSleep,
                        onSetVolume = onSetVolume,
                        onToggleLike = onToggleLike,
                        onSelectTab = onSelectHzTab,
                        onSelectLyricsStyle = onSelectLyricsStyle,
                        onPlayQueue = onPlayQueue,
                        onApplyEqPreset = onApplyEqPreset,
                        onSetEqBand = onSetEqBand,
                        onMoveQueueItem = onMoveQueueItem,
                        onRemoveQueueItem = onRemoveQueueItem,
                        onClearQueue = onClearQueue,
                        onSetLyricsOffset = onSetLyricsOffset,
                        onCycleAbLoop = onCycleAbLoop,
                    )
                } else {
                    VerticalPlayerStage(
                        ui = ui,
                        artworkPalette = playerPalette,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrev = onPrev,
                        onSeekFraction = onSeekFraction,
                        onSeekSeconds = onSeekSeconds,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        onCycleSpeed = onCycleSpeed,
                        onCycleSleep = onCycleSleep,
                        onToggleLike = onToggleLike,
                        onToggleDrawer = onToggleVtDrawer,
                        onSelectLyricsStyle = onSelectLyricsStyle,
                        onCloseDrawer = onCloseVtDrawer,
                        onPlayQueue = onPlayQueue,
                        onApplyEqPreset = onApplyEqPreset,
                        onSetEqBand = onSetEqBand,
                        onMoveQueueItem = onMoveQueueItem,
                        onRemoveQueueItem = onRemoveQueueItem,
                        onClearQueue = onClearQueue,
                        onSetLyricsOffset = onSetLyricsOffset,
                        onCycleAbLoop = onCycleAbLoop,
                    )
                }
            }
        }
    }

    if (showAddPlDialog && ui.currentTrack != null) {
        val track = ui.currentTrack
        AlertDialog(
            onDismissRequest = { showAddPlDialog = false },
            containerColor = Color(0xFF14162C),
            title = { Text("Add to Playlist", color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ui.persisted.playlists.isEmpty()) {
                        Text("Create a custom playlist in Library first.", color = VesperColors.TextDim, fontSize = 13.sp)
                    } else {
                        ui.persisted.playlists.forEach { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable {
                                        onAddToPlaylist(pl.id, track)
                                        showAddPlDialog = false
                                    }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(pl.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text("${pl.tracks.size} tracks", color = VesperColors.TextDim, fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddPlDialog = false }) { Text("Close", color = VesperColors.Violet) }
            },
        )
    }
}

@Composable
private fun HeaderBtn(glyph: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

// =========================================================
// PHONE LANDSCAPE: COMPACT ARTWORK / CONTROLS + DEDICATED LYRICS PANEL
// =========================================================
@Composable
private fun PhoneLandscapePlayerStage(
    ui: VesperUiState,
    artworkPalette: List<Color>,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSeekSeconds: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleSleep: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onToggleLike: (VesperTrack) -> Unit,
    onSelectTab: (HzPanelTab) -> Unit,
    onSelectLyricsStyle: (LyricsStyle) -> Unit,
    onPlayQueue: (List<VesperTrack>, Int) -> Unit,
    onApplyEqPreset: (String) -> Unit,
    onSetEqBand: (Int, Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onSetLyricsOffset: (Long) -> Unit,
    onCycleAbLoop: () -> Unit,
) {
    val track = ui.currentTrack
    val liked = track != null && ui.persisted.likes.any { it.id == track.id }
    val progress = if (ui.durationMs > 0) (ui.positionMs.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f

    Row(
        Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(0.43f).fillMaxHeight().padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val artworkSize = minOf(maxHeight * 0.40f, maxWidth * 0.62f).coerceAtMost(152.dp)
                Box(
                    Modifier.size(artworkSize)
                        .liquidGlass(cornerRadius = 22.dp, alphaBoost = 0.85f, elevation = 12.dp)
                        .border(1.dp, artworkPalette.first().copy(alpha = 0.28f), RoundedCornerShape(22.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    VesperArtwork(
                        url = track?.imageUrl,
                        fallbackTitle = track?.title ?: "Vesper",
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
                    )
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(track?.title ?: "Ready to play", color = VesperColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track?.artist ?: "Pick any song", color = VesperColors.TextDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            SeekRow(progress, ui.positionMs, ui.durationMs, onSeekFraction, compact = true)
            TransportRow(ui, onToggleShuffle, onPrev, onTogglePlay, onNext, onCycleRepeat, compact = true)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                MiniMetaPill(if (liked) "♥" else "♡", liked) { track?.let(onToggleLike) }
                MiniMetaPill("${ui.speed}x", ui.speed != 1f, onCycleSpeed)
                MiniMetaPill(if (ui.sleepMinutes > 0) "${ui.sleepMinutes}m" else "Timer", ui.sleepMinutes > 0, onCycleSleep)
            }
        }

        Column(
            Modifier.weight(0.57f).fillMaxHeight().frostedRoughPanel(cornerRadius = 24.dp).padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HzPanelTab.entries.forEach { tab ->
                    val selected = ui.hzTab == tab
                    Box(
                        Modifier.weight(1f).clip(CircleShape)
                            .background(if (selected) VesperColors.Sky.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable { onSelectTab(tab) }.padding(horizontal = 3.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(tab.label, color = if (selected) VesperColors.Text else VesperColors.TextDim, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (ui.hzTab) {
                    HzPanelTab.LYRICS -> LyricsPaneContent(ui, onSeekSeconds, onSelectLyricsStyle, onSetLyricsOffset)
                    HzPanelTab.CONTROLS -> Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        DecorativeWaveform(ui.isPlaying, bars = 22, modifier = Modifier.fillMaxWidth().height(25.dp))
                        AbLoopButton(ui, onCycleAbLoop)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Volume", color = VesperColors.TextDim, fontSize = 10.sp)
                            Slider(value = ui.volume, onValueChange = onSetVolume, modifier = Modifier.weight(1f),
                                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = VesperColors.Violet, inactiveTrackColor = Color.White.copy(alpha = 0.2f)))
                            Text("${(ui.volume * 100).toInt()}%", color = VesperColors.TextDim, fontSize = 10.sp)
                        }
                    }
                    HzPanelTab.QUEUE -> QueuePaneContent(ui, onPlayQueue, onToggleLike, onMoveQueueItem, onRemoveQueueItem, onClearQueue)
                    HzPanelTab.EQ -> EqPaneContent(ui, onApplyEqPreset, onSetEqBand)
                }
            }
        }
    }
}

// =========================================================
// TABLET LANDSCAPE: ROOMIER ARTWORK / PANEL PLAYER
// =========================================================
@Composable
private fun HorizontalPlayerStage(
    ui: VesperUiState,
    artworkPalette: List<Color>,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSeekSeconds: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleSleep: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onToggleLike: (VesperTrack) -> Unit,
    onSelectTab: (HzPanelTab) -> Unit,
    onSelectLyricsStyle: (LyricsStyle) -> Unit,
    onPlayQueue: (List<VesperTrack>, Int) -> Unit,
    onApplyEqPreset: (String) -> Unit,
    onSetEqBand: (Int, Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onSetLyricsOffset: (Long) -> Unit,
    onCycleAbLoop: () -> Unit,
) {
    val track = ui.currentTrack
    val liked = track != null && ui.persisted.likes.any { it.id == track.id }
    val progress = if (ui.durationMs > 0) (ui.positionMs.toFloat() / ui.durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val inf = rememberInfiniteTransition(label = "vinyl")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(13_000, easing = LinearEasing)), label = "spin")
    val tonearmAngle by animateFloatAsState(
        targetValue = if (ui.isPlaying) 22f else -16f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 180f),
        label = "tonearm",
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // LEFT: Real Liquid Glass Square + Spinning Vinyl Disc + Animated Tonearm
        Column(
            modifier = Modifier.weight(0.38f).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .aspectRatio(1f)
                    .liquidGlass(cornerRadius = 34.dp, alphaBoost = 1.25f, elevation = 24.dp)
                    .clickable(onClick = onTogglePlay)
                    .padding(18.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Conic rainbow halo behind disc
                if (ui.isPlaying) {
                    Canvas(modifier = Modifier.fillMaxSize(0.92f).graphicsLayer { rotationZ = spin * 0.5f }) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(artworkPalette[0].copy(alpha = 0.42f), artworkPalette[1].copy(alpha = 0.34f), artworkPalette[2].copy(alpha = 0.4f), artworkPalette[0].copy(alpha = 0.42f)),
                            ),
                        )
                    }
                }
                // Spinning vinyl disc
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { if (ui.isPlaying) rotationZ = spin }
                        .clip(CircleShape)
                        .background(Color(0xFF0A0B14)),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val rMax = size.minDimension / 2f
                        var r = rMax * 0.48f
                        while (r < rMax * 0.96f) {
                            drawCircle(Color.White.copy(alpha = 0.06f), radius = r, style = Stroke(width = 1f))
                            r += 5.5f
                        }
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(Color.Transparent, Color.White.copy(alpha = 0.14f), Color.Transparent, Color.White.copy(alpha = 0.1f), Color.Transparent),
                            ),
                            radius = rMax,
                        )
                    }
                    VesperArtwork(
                        url = track?.imageUrl,
                        fallbackTitle = track?.title ?: "Vesper",
                        modifier = Modifier
                            .fillMaxSize(0.40f)
                            .clip(CircleShape)
                            .border(2.5.dp, Color.White.copy(alpha = 0.38f), CircleShape),
                    )
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(VesperColors.Bg)
                            .border(1.5.dp, Color.White.copy(alpha = 0.8f), CircleShape),
                    )
                }

                // Animated Tonearm
                Canvas(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(width = 24.dp, height = 104.dp)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, 0.12f)
                            rotationZ = tonearmAngle
                        },
                ) {
                    val cx = size.width / 2f
                    drawCircle(Color(0xFFE2E8F0), radius = 10.dp.toPx(), center = Offset(cx, 12.dp.toPx()))
                    drawCircle(Color(0xFF111322), radius = 4.dp.toPx(), center = Offset(cx, 12.dp.toPx()))
                    drawLine(Color.White.copy(alpha = 0.9f), Offset(cx, 20.dp.toPx()), Offset(cx, size.height - 14.dp.toPx()), strokeWidth = 4.dp.toPx())
                    drawRoundRect(
                        color = Color(0xFFF8FAFC),
                        topLeft = Offset(cx - 5.dp.toPx(), size.height - 16.dp.toPx()),
                        size = Size(10.dp.toPx(), 15.dp.toPx()),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    )
                    drawCircle(VesperColors.Pink, radius = 2.5.dp.toPx(), center = Offset(cx, size.height - 2.dp.toPx()))
                }

                // Quality pill bottom-left
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.36f))
                        .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(ui.currentBadge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(track?.title ?: "Ready to play", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track?.artist ?: "Pick any song", color = VesperColors.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MiniMetaPill(if (liked) "♥ Liked" else "♡ Like", liked) { track?.let(onToggleLike) }
                MiniMetaPill("${ui.speed}x", ui.speed != 1f, onCycleSpeed)
                MiniMetaPill(if (ui.sleepMinutes > 0) "${ui.sleepMinutes}m" else "Timer", ui.sleepMinutes > 0, onCycleSleep)
            }
        }

        // RIGHT: Highly Frosted Roughed Glass Panel (Lyrics / Controls / Queue / EQ)
        Column(
            modifier = Modifier
                .weight(0.62f)
                .fillMaxHeight()
                .frostedRoughPanel(cornerRadius = 30.dp)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    HzPanelTab.entries.forEach { tab ->
                        val active = ui.hzTab == tab
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) Color.White.copy(alpha = 0.24f) else Color.Transparent)
                                .clickable { onSelectTab(tab) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(tab.label, color = if (active) Color.White else VesperColors.TextDim, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Text(
                    text = if (ui.lyricsLoading) "Searching…" else if (ui.lyrics.synced) "Synced" else if (ui.lyrics.found) "Lyrics" else "No lyrics",
                    color = VesperColors.Violet,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Spacer(Modifier.height(10.dp))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (ui.hzTab) {
                    HzPanelTab.LYRICS -> LyricsPaneContent(ui, onSeekSeconds, onSelectLyricsStyle, onSetLyricsOffset)
                    HzPanelTab.CONTROLS -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceEvenly,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (!ui.lyrics.found && !ui.lyricsLoading) {
                                Text(
                                    "No lyrics found — enjoy the frosted control deck.",
                                    color = VesperColors.Sky,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color(0xFF38BDF8).copy(alpha = 0.14f))
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                )
                            }
                            DecorativeWaveform(ui.isPlaying, bars = 36, modifier = Modifier.fillMaxWidth().height(54.dp))
                            SeekRow(progress, ui.positionMs, ui.durationMs, onSeekFraction)
                            TransportRow(ui, onToggleShuffle, onPrev, onTogglePlay, onNext, onCycleRepeat)
                            AbLoopButton(ui, onCycleAbLoop)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Text("🔊", fontSize = 14.sp)
                                Slider(
                                    value = ui.volume,
                                    onValueChange = onSetVolume,
                                    modifier = Modifier.weight(1f),
                                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = VesperColors.Violet, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
                                )
                                Text("${(ui.volume * 100).toInt()}%", color = VesperColors.TextDim, fontSize = 11.sp)
                            }
                        }
                    }
                    HzPanelTab.QUEUE -> QueuePaneContent(ui, onPlayQueue, onToggleLike, onMoveQueueItem, onRemoveQueueItem, onClearQueue)
                    HzPanelTab.EQ -> EqPaneContent(ui, onApplyEqPreset, onSetEqBand)
                }
            }

            if (ui.hzTab != HzPanelTab.CONTROLS) {
                Spacer(Modifier.height(6.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    SeekRow(progress, ui.positionMs, ui.durationMs, onSeekFraction, compact = true)
                    TransportRow(ui, onToggleShuffle, onPrev, onTogglePlay, onNext, onCycleRepeat, compact = true)
                }
            }
        }
    }
}

// =========================================================
// VERTICAL (PORTRAIT): ARTWORK-LED WEB PLAYER + SWIPE SWITCH + GLASS PANELS
// =========================================================
@Composable
private fun VerticalPlayerStage(
    ui: VesperUiState,
    artworkPalette: List<Color>,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSeekSeconds: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleSleep: () -> Unit,
    onToggleLike: (VesperTrack) -> Unit,
    onToggleDrawer: (VtDrawerMode) -> Unit,
    onSelectLyricsStyle: (LyricsStyle) -> Unit,
    onCloseDrawer: () -> Unit,
    onPlayQueue: (List<VesperTrack>, Int) -> Unit,
    onApplyEqPreset: (String) -> Unit,
    onSetEqBand: (Int, Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onSetLyricsOffset: (Long) -> Unit,
    onCycleAbLoop: () -> Unit,
) {
    val track = ui.currentTrack
    val progress = if (ui.durationMs > 0) (ui.positionMs.toFloat() / ui.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }

    val animDragX by animateFloatAsState(dragX, spring(dampingRatio = 0.72f, stiffness = 320f), label = "cardDrag")
    val cardScale by animateFloatAsState(if (ui.isPlaying) 1f else 0.98f, spring(dampingRatio = 0.72f, stiffness = 320f), label = "cardScale")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Artwork Carousel OR Highly Frosted Roughed Glass Drawer (Lyrics / Queue / EQ)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 280.dp, max = 360.dp),
            contentAlignment = Alignment.Center,
        ) {
            val artworkSize = minOf(maxWidth * 0.88f, maxHeight * 0.9f)
            if (ui.vtDrawer != VtDrawerMode.NONE) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 8.dp)
                        .frostedRoughPanel(cornerRadius = 28.dp)
                        .padding(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = when (ui.vtDrawer) {
                                VtDrawerMode.LYRICS -> if (ui.lyrics.synced) "Synced Lyrics" else "Lyrics"
                                VtDrawerMode.QUEUE -> "Up Next Queue"
                                VtDrawerMode.EQ -> "Equalizer & FX"
                                VtDrawerMode.NONE -> ""
                            },
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        HeaderBtn("×", onCloseDrawer)
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        when (ui.vtDrawer) {
                            VtDrawerMode.LYRICS -> LyricsPaneContent(ui, onSeekSeconds, onSelectLyricsStyle, onSetLyricsOffset)
                            VtDrawerMode.QUEUE -> QueuePaneContent(ui, onPlayQueue, onToggleLike, onMoveQueueItem, onRemoveQueueItem, onClearQueue)
                            VtDrawerMode.EQ -> EqPaneContent(ui, onApplyEqPreset, onSetEqBand)
                            VtDrawerMode.NONE -> {}
                        }
                    }
                }
            } else {
                // Active swipeable artwork card
                Box(
                    modifier = Modifier
                        .size(artworkSize)
                        .graphicsLayer {
                            translationX = animDragX
                            rotationZ = animDragX * 0.04f
                            scaleX = cardScale
                            scaleY = cardScale
                        }
                        .liquidGlass(cornerRadius = 32.dp, alphaBoost = 1.1f, elevation = 24.dp)
                        .border(1.dp, Brush.sweepGradient(artworkPalette.map { it.copy(alpha = 0.62f) }), RoundedCornerShape(32.dp))
                        .pointerInput(ui.queue, ui.queueIndex, ui.lyrics.found) {
                            detectDragGestures(
                                onDragEnd = {
                                    if (dragX < -130f) onNext()
                                    else if (dragX > 130f) onPrev()
                                    else if (dragY < -130f) onToggleDrawer(VtDrawerMode.LYRICS)
                                    else if (dragY > 130f) onToggleDrawer(VtDrawerMode.QUEUE)
                                    dragX = 0f
                                    dragY = 0f
                                },
                                onDragCancel = { dragX = 0f; dragY = 0f },
                                onDrag = { change, delta ->
                                    change.consume()
                                    if (kotlin.math.abs(delta.x) >= kotlin.math.abs(delta.y)) dragX = (dragX + delta.x).coerceIn(-240f, 240f)
                                    else dragY = (dragY + delta.y).coerceIn(-240f, 240f)
                                },
                            )
                        },
                ) {
                    VesperArtwork(track?.imageUrl, track?.title ?: "Vesper", Modifier.fillMaxSize())
                    Box(
                        modifier = Modifier.align(Alignment.BottomStart).padding(14.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text("STREAM", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Live single-line synced lyric preview pill
        if (ui.lyrics.synced && ui.lyrics.lines.isNotEmpty() && ui.vtDrawer == VtDrawerMode.NONE) {
            val line = ui.lyrics.lines.getOrNull(ui.activeLyricIndex.coerceAtLeast(0))?.text.orEmpty()
            if (line.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .liquidGlass(cornerRadius = 99.dp, alphaBoost = 0.9f, elevation = 8.dp)
                        .clickable { onToggleDrawer(VtDrawerMode.LYRICS) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(line, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        // Match the web player's centered editorial title and tracked artist line.
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                track?.title ?: "Ready to play",
                color = Color.White,
                fontFamily = VesperFonts.Serif,
                fontSize = 24.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                (track?.artist ?: "Select a song to begin").uppercase(),
                color = VesperColors.TextDim,
                fontSize = 10.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        DecorativeWaveform(ui.isPlaying, bars = 32, modifier = Modifier.fillMaxWidth().height(34.dp).padding(vertical = 2.dp))

        SeekRow(progress, ui.positionMs, ui.durationMs, onSeekFraction, centerBadge = ui.currentBadge)

        TransportRow(ui, onToggleShuffle, onPrev, onTogglePlay, onNext, onCycleRepeat)
        AbLoopButton(ui, onCycleAbLoop)

        Spacer(Modifier.height(6.dp))

        // Five actions mirror the mobile web player's fixed dock.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(cornerRadius = 22.dp, alphaBoost = 1.0f, elevation = 12.dp)
                .padding(6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            DockAction("≡", "Lyrics", ui.vtDrawer == VtDrawerMode.LYRICS) { onToggleDrawer(VtDrawerMode.LYRICS) }
            DockAction("≋", "EQ", ui.vtDrawer == VtDrawerMode.EQ) { onToggleDrawer(VtDrawerMode.EQ) }
            DockAction("${ui.speed}×", "Speed", ui.speed != 1f, onCycleSpeed)
            DockAction("☾", if (ui.sleepMinutes > 0) "${ui.sleepMinutes}m" else "Timer", ui.sleepMinutes > 0, onCycleSleep)
            DockAction("⋮≡", "Queue", ui.vtDrawer == VtDrawerMode.QUEUE) { onToggleDrawer(VtDrawerMode.QUEUE) }
        }
        Spacer(Modifier.height(6.dp))
        val nextTrack = when {
            track == null || ui.queue.isEmpty() -> null
            ui.repeatMode == PlayerRepeatMode.ONE -> track
            ui.queueIndex + 1 < ui.queue.size -> ui.queue[ui.queueIndex + 1]
            ui.repeatMode == PlayerRepeatMode.ALL -> ui.queue.firstOrNull()
            else -> null
        }
        if (nextTrack != null) {
            Row(
                modifier = Modifier.fillMaxWidth().liquidGlass(cornerRadius = 18.dp).clickable { onNext() }.padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VesperArtwork(nextTrack.imageUrl, nextTrack.title, Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)))
                Column(Modifier.weight(1f)) {
                    Eyebrow("Up next", fontSize = 8)
                    Text(nextTrack.title, color = VesperColors.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(nextTrack.artist, color = VesperColors.TextDim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("⏭", color = VesperColors.Gold, fontSize = 17.sp)
            }
        }
    }
}

@Composable
private fun LyricsPaneContent(ui: VesperUiState, onSeekSeconds: (Float) -> Unit, onSelectStyle: (LyricsStyle) -> Unit, onSetOffset: (Long) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(ui.activeLyricIndex) {
        if (ui.activeLyricIndex >= 0 && ui.lyrics.synced) {
            runCatching { listState.animateScrollToItem((ui.activeLyricIndex - 2).coerceAtLeast(0)) }
        }
    }
    Column(Modifier.fillMaxSize()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            items(LyricsStyle.entries) { style ->
                val selected = style == ui.lyricsStyle
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) VesperColors.Gold.copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.14f))
                        .border(1.dp, if (selected) VesperColors.Violet.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.12f), CircleShape)
                        .clickable { onSelectStyle(style) }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                ) {
                    Text(style.label, color = if (selected) Color.White else VesperColors.TextDim, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Sync", color = VesperColors.TextFaint, fontSize = 10.sp)
            Slider(
                value = ui.lyricsOffsetMs / 1000f,
                onValueChange = { onSetOffset((it * 1000).toLong()) },
                valueRange = -5f..5f,
                modifier = Modifier.weight(1f).height(24.dp),
            )
            Text("${if (ui.lyricsOffsetMs >= 0) "+" else ""}${ui.lyricsOffsetMs / 1000f}s", color = VesperColors.TextDim, fontSize = 10.sp)
        }
        Spacer(Modifier.height(7.dp))
        if (ui.lyricsStyle == LyricsStyle.WAVE && ui.isPlaying) {
            DecorativeWaveform(true, bars = 24, modifier = Modifier.fillMaxWidth().height(22.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (ui.lyricsStyle == LyricsStyle.CONSTELLATION) {
                Canvas(Modifier.fillMaxSize()) {
                    val points = listOf(Offset(.12f, .18f), Offset(.32f, .08f), Offset(.53f, .22f), Offset(.76f, .10f), Offset(.88f, .36f), Offset(.64f, .54f), Offset(.38f, .44f), Offset(.17f, .69f), Offset(.48f, .84f), Offset(.81f, .76f))
                    val links = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6, 6 to 2, 6 to 7, 7 to 8, 8 to 9, 9 to 5)
                    links.forEach { (a, b) -> drawLine(VesperColors.Gold.copy(alpha = 0.22f), Offset(points[a].x * size.width, points[a].y * size.height), Offset(points[b].x * size.width, points[b].y * size.height), strokeWidth = 1.dp.toPx()) }
                    points.forEachIndexed { idx, point ->
                        val active = ui.activeLyricIndex >= 0 && idx == ui.activeLyricIndex % points.size
                        drawCircle(if (active) VesperColors.Gold2 else Color.White.copy(alpha = 0.42f), radius = if (active) 3.dp.toPx() else 1.6.dp.toPx(), center = Offset(point.x * size.width, point.y * size.height))
                    }
                }
            }
            when {
                ui.lyricsLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Finding your words…", color = VesperColors.TextDim, fontSize = 13.sp) }
                ui.lyrics.synced && ui.lyrics.lines.isNotEmpty() -> {
                    LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(if (ui.lyricsStyle == LyricsStyle.MINIMAL) 8.dp else 12.dp), modifier = Modifier.fillMaxSize()) {
                        itemsIndexed(ui.lyrics.lines) { idx, line ->
                            val active = idx == ui.activeLyricIndex
                            val lyricDistance = if (ui.activeLyricIndex >= 0) kotlin.math.abs(idx - ui.activeLyricIndex) else 1
                            val nearbyOpacity = (0.54f - (lyricDistance - 1).coerceAtLeast(0) * 0.075f).coerceAtLeast(0.16f)
                            val activeColor = when (ui.lyricsStyle) {
                                LyricsStyle.VERSE -> VesperColors.Gold2
                                LyricsStyle.WAVE -> VesperColors.Gold
                                LyricsStyle.HALO -> VesperColors.Gold2
                                LyricsStyle.CONSTELLATION -> VesperColors.Gold2
                                LyricsStyle.MINIMAL -> Color.White
                            }
                            Text(
                                text = if (active && ui.lyricsStyle == LyricsStyle.WAVE) "♪  ${line.text}" else line.text,
                                color = if (active) activeColor else Color.White.copy(alpha = when (ui.lyricsStyle) {
                                    LyricsStyle.HALO -> nearbyOpacity * 0.72f
                                    LyricsStyle.MINIMAL -> nearbyOpacity
                                    else -> nearbyOpacity * 0.9f
                                }),
                                fontSize = when (ui.lyricsStyle) {
                                    LyricsStyle.VERSE -> if (active) 24.sp else 16.sp
                                    LyricsStyle.WAVE -> if (active) 23.sp else 16.sp
                                    LyricsStyle.HALO -> if (active) 28.sp else 15.sp
                                    LyricsStyle.CONSTELLATION -> if (active) 21.sp else 15.sp
                                    LyricsStyle.MINIMAL -> if (active) 19.sp else 16.sp
                                },
                                fontFamily = if (ui.lyricsStyle == LyricsStyle.VERSE || ui.lyricsStyle == LyricsStyle.HALO) VesperFonts.Serif else VesperFonts.Sans,
                                fontWeight = if (active && ui.lyricsStyle != LyricsStyle.MINIMAL) FontWeight.Bold else FontWeight.Medium,
                                lineHeight = if (active) 31.sp else 24.sp,
                                textAlign = if (ui.lyricsStyle in setOf(LyricsStyle.CONSTELLATION, LyricsStyle.WAVE, LyricsStyle.HALO)) TextAlign.Center else TextAlign.Start,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .scale(if (active && ui.lyricsStyle == LyricsStyle.VERSE) 1.02f else 1f)
                                    .then(if (active && ui.lyricsStyle == LyricsStyle.HALO) Modifier.background(Brush.radialGradient(listOf(VesperColors.Gold.copy(alpha = 0.20f), Color.Transparent))) else Modifier)
                                    .clickable { onSeekSeconds(line.timeSec) }
                                    .padding(vertical = if (ui.lyricsStyle == LyricsStyle.HALO) 5.dp else 2.dp),
                            )
                        }
                    }
                }
                !ui.lyrics.plain.isNullOrBlank() -> {
                    val lines = remember(ui.lyrics.plain) { ui.lyrics.plain.lines().filter { it.isNotBlank() } }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                        items(lines) { line -> Text(line, color = Color.White.copy(alpha = 0.82f), fontSize = if (ui.lyricsStyle == LyricsStyle.MINIMAL) 14.sp else 16.sp, fontFamily = if (ui.lyricsStyle == LyricsStyle.VERSE || ui.lyricsStyle == LyricsStyle.HALO) VesperFonts.Serif else VesperFonts.Sans, textAlign = if (ui.lyricsStyle in setOf(LyricsStyle.CONSTELLATION, LyricsStyle.HALO, LyricsStyle.WAVE)) TextAlign.Center else TextAlign.Start, modifier = Modifier.fillMaxWidth()) }
                    }
                }
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No lyrics available for this track.", color = VesperColors.TextDim, fontSize = 13.sp, textAlign = TextAlign.Center) }
            }
        }
    }
}

@Composable
private fun QueuePaneContent(
    ui: VesperUiState,
    onPlayQueue: (List<VesperTrack>, Int) -> Unit,
    onToggleLike: (VesperTrack) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onClearQueue: () -> Unit,
) {
    val likedIds = ui.persisted.likes.map { it.id }.toSet()
    if (ui.queue.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Queue is empty.", color = VesperColors.TextDim, fontSize = 13.sp)
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.End) {
                Text("Clear queue", color = VesperColors.Violet, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onClearQueue).padding(8.dp))
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            itemsIndexed(ui.queue) { idx, t ->
                TrackRowItem(
                    track = t,
                    rank = idx + 1,
                    isPlaying = t.id == ui.currentTrack?.id,
                    isLiked = t.id in likedIds,
                    onPlay = { onPlayQueue(ui.queue, idx) },
                    onLike = { onToggleLike(t) },
                    trailingAction = {
                        Row {
                            Text("↑", color = Color.White.copy(alpha = if (idx > 0) 0.8f else 0.25f), modifier = Modifier.clickable(enabled = idx > 0) { onMoveQueueItem(idx, idx - 1) }.padding(3.dp))
                            Text("↓", color = Color.White.copy(alpha = if (idx < ui.queue.lastIndex) 0.8f else 0.25f), modifier = Modifier.clickable(enabled = idx < ui.queue.lastIndex) { onMoveQueueItem(idx, idx + 1) }.padding(3.dp))
                            Text("×", color = VesperColors.TextDim, modifier = Modifier.clickable { onRemoveQueueItem(idx) }.padding(3.dp))
                        }
                    },
                )
            }
            }
        }
    }
}

@Composable
private fun AbLoopButton(ui: VesperUiState, onCycle: () -> Unit) {
    val label = when {
        ui.loopPointA == null -> "A–B loop off · tap to set A"
        ui.loopPointB == null -> "A set · tap to set B"
        else -> "A–B loop active · tap to clear"
    }
    Box(
        modifier = Modifier.clip(CircleShape)
            .background(Color.White.copy(alpha = if (ui.loopPointB != null) 0.2f else 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
            .clickable(onClick = onCycle)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) { Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun EqPaneContent(
    ui: VesperUiState,
    onApplyPreset: (String) -> Unit,
    onSetBand: (Int, Int) -> Unit,
) {
    val labels = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(VesperPresets.eqPresets) { preset ->
                val active = ui.eqPresetId == preset.id
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f))
                        .border(1.dp, if (active) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable { onApplyPreset(preset.id) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(preset.label, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Text(
            text = when (ui.eqAvailable) {
                true -> "Using the device audio equalizer"
                false -> "Equalizer processing is unavailable for this audio session"
                null -> "Equalizer status is checked when playback starts"
            },
            color = VesperColors.TextFaint,
            fontSize = 10.sp,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            labels.forEachIndexed { idx, label ->
                val gain = ui.eqGainsDb.getOrElse(idx) { 0 }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = VesperColors.TextDim, fontSize = 11.sp, modifier = Modifier.width(46.dp))
                    Slider(
                        value = gain.toFloat(),
                        onValueChange = { onSetBand(idx, it.toInt()) },
                        valueRange = -12f..12f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = VesperColors.Violet, inactiveTrackColor = Color.White.copy(alpha = 0.16f)),
                    )
                    Text("${if (gain > 0) "+" else ""}${gain}dB", color = Color.White, fontSize = 10.sp, modifier = Modifier.width(38.dp), textAlign = TextAlign.End)
                }
            }
        }
    }
}

@Composable
private fun SeekRow(
    progress: Float,
    posMs: Long,
    durMs: Long,
    onSeek: (Float) -> Unit,
    centerBadge: String? = null,
    compact: Boolean = false,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = progress,
            onValueChange = onSeek,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
            modifier = Modifier.height(if (compact) 24.dp else 32.dp),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(formatMs(posMs), color = VesperColors.TextDim, fontSize = 11.sp)
            if (centerBadge != null) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.1f))
                        .padding(horizontal = 9.dp, vertical = 2.dp),
                ) {
                    Text(centerBadge, color = VesperColors.Violet, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text(formatMs(durMs), color = VesperColors.TextDim, fontSize = 11.sp)
        }
    }
}

@Composable
private fun TransportRow(
    ui: VesperUiState,
    onShuffle: () -> Unit,
    onPrev: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onRepeat: () -> Unit,
    compact: Boolean = false,
) {
    val orbSize = if (compact) 46.dp else 66.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⇄", color = if (ui.shuffle) VesperColors.Violet else Color.White.copy(alpha = 0.72f), fontSize = if (compact) 16.sp else 20.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onShuffle).padding(8.dp))
        Text("⏮", color = Color.White, fontSize = if (compact) 20.sp else 26.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onPrev).padding(8.dp))
        Box(
            modifier = Modifier
                .size(orbSize)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFE0E7FF))))
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (ui.isPlaying) "❚❚" else "▶", color = VesperColors.Bg, fontSize = if (compact) 16.sp else 23.sp, fontWeight = FontWeight.Bold)
        }
        Text("⏭", color = Color.White, fontSize = if (compact) 20.sp else 26.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onNext).padding(8.dp))
        Box(modifier = Modifier.clip(CircleShape).clickable(onClick = onRepeat).padding(8.dp)) {
            Text(
                text = if (ui.repeatMode == PlayerRepeatMode.ONE) "↻¹" else "↻",
                color = if (ui.repeatMode != PlayerRepeatMode.OFF) VesperColors.Violet else Color.White.copy(alpha = 0.72f),
                fontSize = if (compact) 16.sp else 20.sp,
            )
        }
    }
}

@Composable
private fun DecorativeWaveform(isPlaying: Boolean, bars: Int, modifier: Modifier = Modifier) {
    // Decorative, static waveform motif. Android does not expose reliable PCM
    // samples from this playback path, so do not present invented values as a meter.
    Canvas(modifier = modifier) {
        val gap = 4.dp.toPx()
        val bw = (size.width - gap * (bars - 1)) / bars
        for (i in 0 until bars) {
            val center = (bars - 1) / 2f
            val wave = (0.22f + 0.58f * (1f - kotlin.math.abs(i - center) / (center + 1f))) * if (isPlaying) 1f else 0.62f
            val bh = (size.height * wave).coerceAtLeast(4.dp.toPx())
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(VesperColors.Violet, VesperColors.Sky, VesperColors.Pink)),
                topLeft = Offset(i * (bw + gap), (size.height - bh) / 2f),
                size = Size(bw, bh),
                cornerRadius = CornerRadius(bw / 2f, bw / 2f),
            )
        }
    }
}

@Composable
private fun MiniMetaPill(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (active) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.09f))
            .border(1.dp, if (active) Color.White.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.16f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(label, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DockAction(icon: String, label: String, active: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) Color.White.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(icon, color = if (active) Color.White else VesperColors.TextDim, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(label, color = if (active) Color.White else VesperColors.TextFaint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}
