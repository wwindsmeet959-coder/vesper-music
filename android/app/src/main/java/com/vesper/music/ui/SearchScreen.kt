package com.vesper.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vesper.music.data.VesperTrack
import com.vesper.music.player.VesperUiState

private val QUICK_CHIPS = listOf("Arijit Singh", "The Weeknd", "AP Dhillon", "Pritam", "Lofi", "Phonk", "Karan Aujla", "Billie Eilish")

private val MOODS = listOf(
    Triple("Velvet Romance", "Soft & timeless", "romantic hindi hits" to listOf(Color(0xFF7F1D44), Color(0xFFB84A62))),
    Triple("Midnight Chill", "Float away", "midnight chill lofi" to listOf(Color(0xFF2B1D5E), Color(0xFF4C3575))),
    Triple("High Energy", "Pure adrenaline", "gym workout phonk bass" to listOf(Color(0xFF134E5E), Color(0xFF2B7A78))),
    Triple("Global Prism", "Worldwide charts", "english pop hits" to listOf(Color(0xFF1D3557), Color(0xFF457B9D))),
)

@Composable
fun SearchScreen(
    ui: VesperUiState,
    onQueryChange: (String) -> Unit,
    onPlayQueue: (List<VesperTrack>, Int) -> Unit,
    onToggleLike: (VesperTrack) -> Unit,
) {
    val likedIds = ui.persisted.likes.map { it.id }.toSet()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 132.dp, bottom = 154.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column {
                Text("Discover", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text("Live cross-search across JioSaavn, Audius & YMusic Audio.", color = VesperColors.TextDim, fontSize = 13.sp)
            }
        }

        // Glass search input pill
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .liquidGlass(cornerRadius = 99.dp, alphaBoost = 1.15f)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("⌕", color = VesperColors.TextDim, fontSize = 19.sp)
                Box(modifier = Modifier.weight(1f)) {
                    if (ui.searchQuery.isEmpty()) {
                        Text("Search songs, artists, remixes…", color = VesperColors.TextFaint, fontSize = 15.sp)
                    }
                    BasicTextField(
                        value = ui.searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                        cursorBrush = SolidColor(VesperColors.Violet),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (ui.searchQuery.isNotEmpty()) {
                    Text(
                        text = "×",
                        color = Color.White,
                        fontSize = 18.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable { onQueryChange("") }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }

        // Quick search chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(QUICK_CHIPS) { chip ->
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.09f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                            .clickable { onQueryChange(chip) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(chip, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        if (ui.searchQuery.isBlank() && ui.persisted.recentSearches.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Recent searches", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ui.persisted.recentSearches) { query ->
                            Box(
                                modifier = Modifier.clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.09f))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                    .clickable { onQueryChange(query) }
                                    .padding(horizontal = 13.dp, vertical = 7.dp),
                            ) { Text(query, color = Color.White, fontSize = 12.sp) }
                        }
                    }
                }
            }
        }

        if (ui.searchLoading) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = VesperColors.Violet)
                }
            }
        } else if (ui.searchQuery.isNotBlank()) {
            item {
                val srcInfo = buildString {
                    append("${ui.searchResults.size} results")
                    val parts = mutableListOf<String>()
                    if (ui.searchJioCount > 0) parts.add("JioSaavn")
                    if (ui.searchAudiusCount > 0) parts.add("Audius")
                    if (ui.searchYoutubeCount > 0) parts.add("YMusic Audio")
                    if (parts.isNotEmpty()) append(" · ${parts.joinToString(" + ")}")
                }
                Text(srcInfo, color = VesperColors.TextDim, fontSize = 12.5.sp)
            }
            if (ui.searchResults.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(cornerRadius = 24.dp)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        ui.searchResults.forEachIndexed { idx, t ->
                            TrackRowItem(
                                track = t,
                                isPlaying = ui.currentTrack?.id == t.id,
                                isLiked = t.id in likedIds,
                                onPlay = { onPlayQueue(ui.searchResults, idx) },
                                onLike = { onToggleLike(t) },
                            )
                        }
                    }
                }
            } else {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().liquidGlass(cornerRadius = 22.dp).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text("No tracks found", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Try a shorter title, artist name, or one of the mood chips above.", color = VesperColors.TextDim, fontSize = 12.sp)
                    }
                }
            }
        } else {
            item {
                Text("Explore Moods", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MOODS.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            pair.forEach { (title, sub, payload) ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(106.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(Brush.linearGradient(payload.second))
                                        .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(22.dp))
                                        .clickable { onQueryChange(payload.first) }
                                        .padding(16.dp),
                                    contentAlignment = Alignment.BottomStart,
                                ) {
                                    Column {
                                        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                        Text(sub, color = Color.White.copy(alpha = 0.8f), fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { CreatorFooterCard() }
    }
}
