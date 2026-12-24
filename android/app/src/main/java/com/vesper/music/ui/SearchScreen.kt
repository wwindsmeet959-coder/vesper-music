package com.vesper.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vesper.music.data.VesperTrack
import com.vesper.music.player.VesperArtwork
import com.vesper.music.player.VesperUiState

private val QUICK_CHIPS = listOf(
    "Arijit Singh",
    "The Weeknd",
    "AP Dhillon",
    "Pritam",
    "Lofi",
    "Phonk",
    "Karan Aujla",
    "Billie Eilish"
)

private val MOODS = listOf(
    Triple("Velvet Romance", "Soft & timeless", "romantic hits" to listOf(VesperColors.Gold, VesperColors.Pink)),
    Triple("Midnight Chill", "Float away", "midnight chill" to listOf(VesperColors.Sky, Color.Transparent)),
    Triple("High Energy", "Pure adrenaline", "gym workout" to listOf(VesperColors.Emerald, VesperColors.Pink)),
    Triple("Global Prism", "Worldwide charts", "english pop" to listOf(VesperColors.Violet, VesperColors.Sky)),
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
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 128.dp, bottom = 164.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Column {
                Eyebrow("Search your music")
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Find a ", color = VesperColors.Text, fontFamily = VesperFonts.Serif, fontSize = 34.sp, fontWeight = FontWeight.Black)
                    Text("song", color = VesperColors.Gold2, fontFamily = VesperFonts.Serif, fontStyle = FontStyle.Italic, fontSize = 34.sp, fontWeight = FontWeight.Medium)
                }
                Text(
                    text = "Search your music across the full catalogue.",
                    color = VesperColors.TextDim,
                    fontSize = 12.5.sp,
                )
            }
        }

        // Glass search input pill
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .liquidGlass(cornerRadius = 99.dp, alphaBoost = 1.08f)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("⌕", color = VesperColors.TextDim, fontSize = 20.sp)
                Box(modifier = Modifier.weight(1f)) {
                    if (ui.searchQuery.isEmpty()) {
                        Text(
                            text = "Songs, artists, moods…",
                            color = VesperColors.TextFaint,
                            fontSize = 14.sp,
                        )
                    }
                    BasicTextField(
                        value = ui.searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(VesperColors.Gold),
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
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { onQueryChange("") }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }

        item {
            Text("Artists", color = VesperColors.Text, fontFamily = VesperFonts.Serif, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        // Quick search chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(QUICK_CHIPS) { chip ->
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.04f))
                            .border(1.dp, VesperColors.Line, CircleShape)
                            .clickable { onQueryChange(chip) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(chip, color = VesperColors.Text, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        if (ui.searchQuery.isBlank() && ui.persisted.recentSearches.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Recent searches",
                        color = VesperColors.Text,
                        fontFamily = VesperFonts.Serif,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ui.persisted.recentSearches) { query ->
                            Box(
                                modifier = Modifier.clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.04f))
                                    .border(1.dp, VesperColors.Line, CircleShape)
                                    .clickable { onQueryChange(query) }
                                    .padding(horizontal = 13.dp, vertical = 7.dp),
                            ) { Text(query, color = VesperColors.Text, fontSize = 12.sp) }
                        }
                    }
                }
            }
        }

        if (ui.searchLoading) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = VesperColors.Gold)
                }
            }
        } else if (ui.searchQuery.isNotBlank()) {
            item {
                val srcInfo = buildString {
                    append("${ui.searchResults.size} results")
                    val parts = mutableListOf<String>()
                    if (ui.searchResults.isNotEmpty()) append(" · ready to play")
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
                        verticalArrangement = Arrangement.spacedBy(4.dp),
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
                        Text("No tracks found", color = VesperColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Try a shorter title, artist name, or one of the mood chips above.",
                            color = VesperColors.TextDim,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else {
            item {
                Text(
                    text = "Moods",
                    color = VesperColors.Text,
                    fontFamily = VesperFonts.Serif,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                )
                Spacer(Modifier.height(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    MOODS.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            pair.forEach { (title, sub, payload) ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(116.dp)
                                        .clip(RoundedCornerShape(28.dp))
                                        .background(Brush.linearGradient(payload.second))
                                        .border(1.dp, VesperColors.Line, RoundedCornerShape(28.dp))
                                        .clickable { onQueryChange(payload.first) }
                                        .padding(18.dp),
                                    contentAlignment = Alignment.BottomStart,
                                ) {
                                    Column {
                                        Text(title, color = VesperColors.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                        Text(sub, color = VesperColors.TextDim, fontSize = 13.sp)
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
