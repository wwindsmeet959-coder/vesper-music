package com.vesper.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vesper.music.data.VesperTrack
import com.vesper.music.player.VesperArtwork
import com.vesper.music.player.VesperUiState
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun HomeScreen(
    ui: VesperUiState,
    onPlayQueue: (List<VesperTrack>, Int) -> Unit,
    onToggleLike: (VesperTrack) -> Unit,
    onClearRecent: () -> Unit,
    onRefresh: () -> Unit,
) {
    val hr = LocalTime.now().hour
    val greeting = when {
        hr < 12 -> "Good morning"
        hr < 17 -> "Good afternoon"
        hr < 21 -> "Good evening"
        else -> "Good night"
    }
    val likedIds = ui.persisted.likes.map { it.id }.toSet()
    val frequent = ui.persisted.playCounts.values.sortedByDescending { it.first }.take(6)
    val tasteMix = (ui.persisted.likes + frequent.map { it.second } + ui.persisted.recent + ui.homeFeed.latest)
        .distinctBy { it.id }.take(12)

    val heroTrack = ui.homeFeed.latest.firstOrNull() ?: ui.persisted.recent.firstOrNull()
    val vibes = listOf(
        VibeMix("Your Rotation", "Made from your listening", "No. 01", tasteMix),
        VibeMix("Late Night", "Easy, slower picks", "No. 02", ui.homeFeed.chill),
        VibeMix("Fresh Finds", "New and trending", "No. 03", ui.homeFeed.trending + ui.homeFeed.latest),
        VibeMix("Global Pulse", "Sounds from everywhere", "No. 04", ui.homeFeed.global),
    ).map { it.copy(tracks = it.tracks.distinctBy(VesperTrack::id)) }.filter { it.tracks.isNotEmpty() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 128.dp, bottom = 164.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Editorial opening: eyebrow + serif headline (Classical Glass)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Eyebrow(greeting)
                Text(
                    text = "Your music,",
                    color = VesperColors.Text,
                    fontFamily = VesperFonts.Serif,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Black,
                    lineHeight = 42.sp,
                )
                Text(
                    text = "set in glass.",
                    color = VesperColors.Gold2,
                    fontFamily = VesperFonts.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 42.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Your music in one place — synced lyrics, an offline vault, and a player shaped around you.",
                    color = VesperColors.TextDim,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        }

        // Featured hero
        if (heroTrack != null) {
            item {
                val latestList = ui.homeFeed.latest.ifEmpty { listOf(heroTrack) }
                val heroIndex = latestList.indexOfFirst { it.id == heroTrack.id }.coerceAtLeast(0)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(cornerRadius = 30.dp, alphaBoost = 1.15f)
                        .clickable { onPlayQueue(latestList, heroIndex) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(15.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(112.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Brush.linearGradient(listOf(VesperColors.Sky.copy(alpha = 0.4f), VesperColors.Ink2, VesperColors.Gold.copy(alpha = 0.34f))))
                            .border(1.dp, VesperColors.Line2, RoundedCornerShape(20.dp)),
                    ) {
                        VesperArtwork(heroTrack.imageUrl, heroTrack.title, Modifier.fillMaxSize())
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Eyebrow("Featured · Latest release", fontSize = 8)
                        Text(
                            text = heroTrack.title,
                            color = VesperColors.Text,
                            fontFamily = VesperFonts.Serif,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Black,
                            lineHeight = 26.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = heroTrack.artist,
                            color = VesperColors.TextDim,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            GoldPillButton("▶ Play", onClick = { onPlayQueue(latestList, heroIndex) })
                            GhostPillButton("Shuffle", onClick = {
                                val pool = (ui.homeFeed.trending + ui.homeFeed.latest).distinctBy { it.id }
                                if (pool.isNotEmpty()) onPlayQueue(pool.shuffled(), 0)
                            })
                        }
                    }
                }
            }
        }

        // Live listening chips
        item {
            val todaySec = ui.persisted.dailyActivity[LocalDate.now().toString()] ?: 0L
            val quality = if (ui.persisted.quality == "auto") "Auto" else "${ui.persisted.quality} kbps"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HomeChip("🔥", "${ui.persisted.streakCount} day streak")
                HomeChip("♪", "${todaySec / 60L} min today")
                HomeChip("Quality", quality)
                HomeChip("Music", "Online · Offline")
            }
        }

        // Four rooms / moods
        if (vibes.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionRuleHeader("Four rooms", "Shuffle", onAction = {
                        val pool = vibes.flatMap(VibeMix::tracks).distinctBy(VesperTrack::id).shuffled()
                        if (pool.isNotEmpty()) onPlayQueue(pool, 0)
                    })
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        vibes.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                pair.forEachIndexed { idx, vibe ->
                                    VibeMixCard(
                                        vibe = vibe,
                                        tint = if ((vibes.indexOf(vibe) + idx) % 2 == 0) VesperColors.Sky else VesperColors.Gold,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        val queue = vibe.tracks.shuffled()
                                        if (queue.isNotEmpty()) onPlayQueue(queue, 0)
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Recently Listened
        if (ui.persisted.recent.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionRuleHeader("Recently listened", "Clear", onClearRecent)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(ui.persisted.recent.take(12)) { i, t ->
                            SongCardItem(
                                track = t,
                                isPlaying = ui.currentTrack?.id == t.id,
                                onClick = { onPlayQueue(ui.persisted.recent, i) },
                                modifier = Modifier.width(148.dp),
                            )
                        }
                    }
                }
            }
        }

        // Latest Releases use the same editorial track rows as the web home page.
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionRuleHeader("Latest releases", "Refresh", onRefresh)
                if (ui.homeLoading && ui.homeFeed.latest.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = VesperColors.Gold)
                    }
                } else if (ui.homeFeed.latest.isEmpty()) {
                    EmptyGlassRow("Quiet in here", "Refresh to pull the latest releases.")
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth().liquidGlass(cornerRadius = 24.dp).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        ui.homeFeed.latest.take(10).forEachIndexed { i, t ->
                            TrackRowItem(
                                track = t,
                                rank = i + 1,
                                isPlaying = ui.currentTrack?.id == t.id,
                                isLiked = t.id in likedIds,
                                onPlay = { onPlayQueue(ui.homeFeed.latest, i) },
                                onLike = { onToggleLike(t) },
                            )
                        }
                    }
                }
            }
        }

        // Airing now
        if (ui.homeFeed.trending.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionRuleHeader("Airing now", "Chart")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(cornerRadius = 24.dp)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        ui.homeFeed.trending.take(10).forEachIndexed { i, t ->
                            TrackRowItem(
                                track = t,
                                rank = i + 1,
                                isPlaying = ui.currentTrack?.id == t.id,
                                isLiked = t.id in likedIds,
                                onPlay = { onPlayQueue(ui.homeFeed.trending, i) },
                                onLike = { onToggleLike(t) },
                            )
                        }
                    }
                }
            }
        }

        // Frequently Listened
        if (frequent.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionRuleHeader("Frequently listened")
                    val tracks = frequent.map { it.second }
                    Column(
                        modifier = Modifier.fillMaxWidth().liquidGlass(cornerRadius = 24.dp).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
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
        }

        // Curated shelves
        if (ui.homeFeed.playlists.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionRuleHeader("Curated shelves")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(ui.homeFeed.playlists) { playlist ->
                            Column(
                                modifier = Modifier.width(158.dp).clip(RoundedCornerShape(22.dp))
                                    .liquidGlass(cornerRadius = 22.dp).clickable { onPlayQueue(playlist.tracks, 0) }.padding(10.dp),
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                                        .background(Brush.linearGradient(listOf(VesperColors.Sky.copy(alpha = .3f), VesperColors.Ink2, VesperColors.Gold.copy(alpha = .24f))))
                                ) {
                                    VesperArtwork(playlist.tracks.firstOrNull()?.imageUrl, playlist.title, Modifier.fillMaxSize())
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(playlist.title, color = VesperColors.Text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(playlist.subtitle, color = VesperColors.TextDim, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // Keep the personalized listening shelf after the reference home sections.
        if (tasteMix.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionRuleHeader("Your Vesper Mix", "Play mix", onAction = { onPlayQueue(tasteMix, 0) })
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(tasteMix) { i, track ->
                            SongCardItem(
                                track = track,
                                isPlaying = ui.currentTrack?.id == track.id,
                                onClick = { onPlayQueue(tasteMix, i) },
                                modifier = Modifier.width(148.dp),
                            )
                        }
                    }
                }
            }
        }

        item { CreatorFooterCard() }
    }
}

@Composable
private fun HomeChip(label: String, value: String) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, VesperColors.Line, CircleShape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(label, color = VesperColors.TextDim, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp)
        Text(value, color = VesperColors.Text, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.3.sp)
    }
}

@Composable
private fun EmptyGlassRow(title: String, detail: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 22.dp, alphaBoost = 0.8f, elevation = 6.dp)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, color = VesperColors.Text, fontFamily = VesperFonts.Serif, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(detail, color = VesperColors.TextDim, fontSize = 12.sp)
    }
}

private data class VibeMix(
    val title: String,
    val subtitle: String,
    val index: String,
    val tracks: List<VesperTrack>,
)

@Composable
private fun VibeMixCard(
    vibe: VibeMix,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .liquidGlass(cornerRadius = 22.dp, alphaBoost = 0.95f, elevation = 8.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = vibe.index,
                color = tint,
                fontFamily = VesperFonts.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Text("${vibe.tracks.size} tracks", color = VesperColors.TextFaint, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = vibe.title,
            color = VesperColors.Text,
            fontFamily = VesperFonts.Serif,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = vibe.subtitle,
            color = VesperColors.Text.copy(alpha = 0.72f),
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
