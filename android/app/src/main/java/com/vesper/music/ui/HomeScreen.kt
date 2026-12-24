package com.vesper.music.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vesper.music.data.VesperTrack
import com.vesper.music.player.VesperArtwork
import com.vesper.music.player.VesperUiState
import java.time.LocalTime
import kotlin.random.Random

@Composable
fun HomeScreen(
    ui: VesperUiState,
    onPlayQueue: (List<VesperTrack>, Int) -> Unit,
    onToggleLike: (VesperTrack) -> Unit,
    onClearRecent: () -> Unit,
    onRefresh: () -> Unit,
) {
    val hr = LocalTime.now().hour
    val greeting = if (hr < 12) "GOOD MORNING" else if (hr < 17) "GOOD AFTERNOON" else "GOOD EVENING"
    val likedIds = ui.persisted.likes.map { it.id }.toSet()
    val frequent = ui.persisted.playCounts.values.sortedByDescending { it.first }.take(6)
    val tasteMix = (ui.persisted.likes + frequent.map { it.second } + ui.persisted.recent + ui.homeFeed.latest)
        .distinctBy { it.id }.take(12)

    val inf = rememberInfiniteTransition(label = "heroSpin")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(15_000, easing = LinearEasing)), label = "spin")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 132.dp, bottom = 154.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Hero Card
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 30.dp, alphaBoost = 1.1f)
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(modifier = Modifier.weight(1.3f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.1f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(greeting, color = VesperColors.Violet, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    }
                    Text(
                        text = "Sound, refracted through liquid glass.",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 26.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.92f))
                                .clickable {
                                    val list = ui.homeFeed.latest.ifEmpty { ui.persisted.offlineTracks }
                                    if (list.isNotEmpty()) onPlayQueue(list, 0)
                                }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        ) {
                            Text("▶ Play", color = VesperColors.Bg, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .clickable {
                                    val pool = ui.homeFeed.trending + ui.homeFeed.latest
                                    if (pool.isNotEmpty()) onPlayQueue(pool, Random.nextInt(pool.size))
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) {
                            Text("Shuffle", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(0.75f)
                        .aspectRatio(1f)
                        .liquidGlass(cornerRadius = 26.dp, alphaBoost = 1.2f)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    VesperArtwork(
                        url = ui.currentTrack?.imageUrl ?: ui.homeFeed.latest.firstOrNull()?.imageUrl,
                        fallbackTitle = "Featured",
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { if (ui.isPlaying) rotationZ = spin }
                            .clip(CircleShape)
                            .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    )
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(VesperColors.Bg)
                            .border(1.5.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                    )
                }
            }
        }

        // One-tap listening modes build a queue from music already available in this session.
        item {
            val vibes = listOf(
                VibeMix("YOUR ROTATION", "Made from your listening", "✦", tasteMix, VesperColors.Violet),
                VibeMix("LATE NIGHT", "Easy, slower picks", "☾", ui.homeFeed.chill, VesperColors.Sky),
                VibeMix("FRESH FINDS", "New and trending", "↗", ui.homeFeed.trending + ui.homeFeed.latest, VesperColors.Pink),
                VibeMix("GLOBAL PULSE", "Sounds from everywhere", "◎", ui.homeFeed.global, VesperColors.Emerald),
            ).map { it.copy(tracks = it.tracks.distinctBy(VesperTrack::id)) }.filter { it.tracks.isNotEmpty() }
            if (vibes.isNotEmpty()) {
                SectionHeader("Pick a vibe", "Shuffle") {
                    val pool = vibes.flatMap(VibeMix::tracks).distinctBy(VesperTrack::id).shuffled()
                    if (pool.isNotEmpty()) onPlayQueue(pool, 0)
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(vibes) { _, vibe ->
                        VibeMixCard(vibe) {
                            val queue = vibe.tracks.shuffled()
                            if (queue.isNotEmpty()) onPlayQueue(queue, 0)
                        }
                    }
                }
            }
        }

        // Recently Listened
        if (ui.persisted.recent.isNotEmpty()) {
            item {
                SectionHeader("Recently Listened", "Clear", onClearRecent)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(ui.persisted.recent.take(12)) { i, t ->
                        SongCardItem(
                            track = t,
                            isPlaying = ui.currentTrack?.id == t.id,
                            onClick = { onPlayQueue(ui.persisted.recent, i) },
                            modifier = Modifier.width(142.dp),
                        )
                    }
                }
            }
        }

        // Latest Releases
        item {
            SectionHeader("Latest Releases", "Refresh", onRefresh)
            Spacer(Modifier.height(10.dp))
            if (ui.homeLoading && ui.homeFeed.latest.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = VesperColors.Violet)
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(ui.homeFeed.latest) { i, t ->
                        SongCardItem(
                            track = t,
                            isPlaying = ui.currentTrack?.id == t.id,
                            onClick = { onPlayQueue(ui.homeFeed.latest, i) },
                            modifier = Modifier.width(148.dp),
                        )
                    }
                }
            }
        }

        if (tasteMix.isNotEmpty()) {
            item {
                SectionHeader("Your Vesper Mix", "Play mix") { onPlayQueue(tasteMix, 0) }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(tasteMix) { i, track ->
                        SongCardItem(
                            track = track,
                            isPlaying = ui.currentTrack?.id == track.id,
                            onClick = { onPlayQueue(tasteMix, i) },
                            modifier = Modifier.width(142.dp),
                        )
                    }
                }
            }
        }

        // Frequently Listened
        if (frequent.isNotEmpty()) {
            item {
                SectionHeader("Frequently Listened")
                Spacer(Modifier.height(10.dp))
                val tracks = frequent.map { it.second }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(cornerRadius = 24.dp)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    frequent.forEachIndexed { i, (count, t) ->
                        TrackRowItem(
                            track = t,
                            rank = i + 1,
                            playCountText = "$count plays",
                            isPlaying = ui.currentTrack?.id == t.id,
                            isLiked = t.id in likedIds,
                            onPlay = { onPlayQueue(tracks, i) },
                            onLike = { onToggleLike(t) },
                        )
                    }
                }
            }
        }

        // Trending Now
        if (ui.homeFeed.trending.isNotEmpty()) {
            item {
                SectionHeader("Trending Right Now")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(ui.homeFeed.trending) { i, t ->
                        SongCardItem(
                            track = t,
                            isPlaying = ui.currentTrack?.id == t.id,
                            onClick = { onPlayQueue(ui.homeFeed.trending, i) },
                            modifier = Modifier.width(142.dp),
                        )
                    }
                }
            }
        }

        // Global & Late Night (blended JioSaavn + Audius)
        if (ui.homeFeed.global.isNotEmpty() || ui.homeFeed.chill.isNotEmpty()) {
            item {
                val mix = ui.homeFeed.global + ui.homeFeed.chill
                SectionHeader("Global & Late Night")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(mix) { i, t ->
                        SongCardItem(
                            track = t,
                            isPlaying = ui.currentTrack?.id == t.id,
                            onClick = { onPlayQueue(mix, i) },
                            modifier = Modifier.width(142.dp),
                        )
                    }
                }
            }
        }

        item { CreatorFooterCard() }
    }
}

@Composable
private fun SectionHeader(title: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                color = VesperColors.Violet,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

private data class VibeMix(
    val title: String,
    val subtitle: String,
    val glyph: String,
    val tracks: List<VesperTrack>,
    val accent: Color,
)

@Composable
private fun VibeMixCard(vibe: VibeMix, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(188.dp)
            .liquidGlass(cornerRadius = 22.dp, alphaBoost = 1.05f, elevation = 8.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).background(vibe.accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) { Text(vibe.glyph, color = vibe.accent, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            Column {
                Text(vibe.title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                Text("${vibe.tracks.size} tracks", color = VesperColors.TextFaint, fontSize = 10.sp)
            }
        }
        Text(vibe.subtitle, color = VesperColors.TextDim, fontSize = 11.sp, maxLines = 1)
    }
}
