package com.vesper.music.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vesper.music.data.VesperPlaylist
import com.vesper.music.data.VesperTrack
import com.vesper.music.player.VesperUiState
import kotlin.math.roundToInt

@Composable
fun LibraryScreen(
    ui: VesperUiState,
    onSetOfflineTab: (Boolean) -> Unit,
    onPlayQueue: (List<VesperTrack>, Int) -> Unit,
    onToggleLike: (VesperTrack) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onImportOffline: () -> Unit,
    onRemoveOffline: (String) -> Unit,
    onImportPlaylists: () -> Unit,
    onExportPlaylists: () -> Unit,
) {
    var selectedPlaylist by remember { mutableStateOf<VesperPlaylist?>(null) }
    var showNewDialog by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    val likedIds = ui.persisted.likes.map { it.id }.toSet()

    val likedPlaylist = VesperPlaylist(
        id = "pl-liked",
        title = "Liked Songs",
        subtitle = "${ui.persisted.likes.size} favorites",
        mood = "FAVORITES",
        colorStart = 0xFFC9A86A,
        colorEnd = 0xFF9B7C4F,
        tracks = ui.persisted.likes,
    )
    val userPlaylists = listOf(likedPlaylist) + ui.persisted.playlists

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 128.dp, bottom = 164.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(
                        text = "The library",
                        color = VesperColors.Text,
                        fontFamily = VesperFonts.Serif,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Black,
                    )
                    Text(
                        text = "Online playlists & your offline vault.",
                        color = VesperColors.TextDim,
                        fontSize = 12.5.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, VesperColors.Line, CircleShape)
                        .clickable { showNewDialog = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("+ New", color = VesperColors.Gold2, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Import JSON" to onImportPlaylists, "Export JSON" to onExportPlaylists).forEach { (label, action) ->
                    Box(
                        modifier = Modifier.clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.03f))
                            .border(1.dp, VesperColors.Line, CircleShape)
                            .clickable(onClick = action)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text(label, color = VesperColors.Text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }

        // Classical glass sliding tab
        item {
            val density = LocalDensity.current
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .liquidGlass(cornerRadius = 99.dp)
                    .padding(4.dp),
            ) {
                val halfPx = with(density) { maxWidth.toPx() } / 2f
                val offsetX by animateFloatAsState(
                    if (ui.libOfflineTab) halfPx else 0f,
                    spring(dampingRatio = 0.65f, stiffness = 360f),
                    label = "seg",
                )
                Box(
                    modifier = Modifier
                        .offset { IntOffset(offsetX.roundToInt(), 0) }
                        .width(with(density) { halfPx.toDp() })
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(VesperColors.Text.copy(alpha = 0.26f), VesperColors.Text.copy(alpha = 0.14f))
                            )
                        )
                        .border(1.dp, VesperColors.Line, CircleShape),
                )
                Row(modifier = Modifier.fillMaxSize()) {
                    listOf("Online Playlists" to false, "Offline Vault" to true).forEach { (label, isOff) ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .clickable {
                                    selectedPlaylist = null
                                    onSetOfflineTab(isOff)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = if (ui.libOfflineTab == isOff) VesperColors.Gold2 else VesperColors.Text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        val activePl = selectedPlaylist
        if (activePl != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(cornerRadius = 28.dp)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "‹ Back",
                            color = VesperColors.Gold2,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).clickable { selectedPlaylist = null }.padding(8.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(activePl.title, color = VesperColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${activePl.tracks.size} tracks",
                                color = VesperColors.TextDim,
                                fontSize = 12.sp,
                            )
                        }
                        if (activePl.tracks.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .clickable { onPlayQueue(activePl.tracks, 0) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text("Play All", color = VesperColors.Gold2, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                    if (activePl.tracks.isEmpty()) {
                        Text(
                            text = "No tracks yet — like songs or add from the player!",
                            color = VesperColors.TextDim,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp),
                        )
                    } else {
                        activePl.tracks.forEachIndexed { idx, t ->
                            TrackRowItem(
                                track = t,
                                isPlaying = ui.currentTrack?.id == t.id,
                                isLiked = t.id in likedIds,
                                onPlay = { onPlayQueue(activePl.tracks, idx) },
                                onLike = { onToggleLike(t) },
                            )
                        }
                    }
                }
            }
        } else if (!ui.libOfflineTab) {
            item {
                Text(
                    text = "Your Collection",
                    color = VesperColors.Text,
                    fontFamily = VesperFonts.Serif,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                )
                Spacer(Modifier.height(12.dp))
                PlaylistGrid(userPlaylists) { selectedPlaylist = it }
            }
            if (ui.homeFeed.playlists.isNotEmpty()) {
                item {
                    Text(
                        text = "Curated Online Playlists",
                        color = VesperColors.Text,
                        fontFamily = VesperFonts.Serif,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                    )
                    Spacer(Modifier.height(12.dp))
                    PlaylistGrid(ui.homeFeed.playlists) { selectedPlaylist = it }
                }
            }
        } else {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(cornerRadius = 28.dp)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("⬇", color = VesperColors.Sky, fontSize = 32.sp)
                    Text(
                        text = "Add Local Songs to Offline Vault",
                        color = VesperColors.Text,
                        fontFamily = VesperFonts.Serif,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Pick MP3, M4A, WAV, FLAC, or OGG files from your device.",
                        color = VesperColors.TextDim,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(1.dp, VesperColors.Line, CircleShape)
                            .padding(horizontal = 22.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = "Choose Audio Files",
                            color = VesperColors.Gold2,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
            item {
                Text(
                    text = "Saved Offline Tracks (${ui.persisted.offlineTracks.size})",
                    color = VesperColors.Text,
                    fontFamily = VesperFonts.Serif,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                )
                Spacer(Modifier.height(12.dp))
                if (ui.persisted.offlineTracks.isEmpty()) {
                    Text(
                        text = "No offline tracks yet. Import audio above to play anytime.",
                        color = VesperColors.TextDim,
                        fontSize = 13.sp,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(cornerRadius = 24.dp)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ui.persisted.offlineTracks.forEachIndexed { idx, t ->
                            TrackRowItem(
                                track = t,
                                isPlaying = ui.currentTrack?.id == t.id,
                                isLiked = t.id in likedIds,
                                onPlay = { onPlayQueue(ui.persisted.offlineTracks, idx) },
                                onLike = { onToggleLike(t) },
                                trailingAction = {
                                    Text(
                                        text = "×",
                                        color = VesperColors.TextDim,
                                        fontSize = 16.sp,
                                        modifier = Modifier.clip(CircleShape).clickable { onRemoveOffline(t.id) }.padding(6.dp),
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        item { CreatorFooterCard() }
    }

    if (showNewDialog) {
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            containerColor = Color(0xFF0A0B12),
            title = { Text("Create Playlist", color = VesperColors.Gold2) },
            text = {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    placeholder = { Text("e.g. Late Night Drives") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onCreatePlaylist(newTitle)
                    newTitle = ""
                    showNewDialog = false
                }) { Text("Create", color = VesperColors.Gold2) }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) { Text("Cancel", color = VesperColors.TextDim) }
            },
        )
    }
}

@Composable
private fun PlaylistGrid(playlists: List<VesperPlaylist>, onOpen: (VesperPlaylist) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        playlists.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                pair.forEach { pl ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(134.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(Brush.linearGradient(listOf(VesperColors.Gold2, VesperColors.Gold)))
                            .border(1.dp, VesperColors.Line, RoundedCornerShape(28.dp))
                            .clickable { onOpen(pl) }
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.24f))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        ) {
                            Text(pl.mood, color = VesperColors.Text, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        }
                        Column {
                            Text(pl.title, color = VesperColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(pl.subtitle, color = VesperColors.TextDim, fontSize = 13.sp, maxLines = 1)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
