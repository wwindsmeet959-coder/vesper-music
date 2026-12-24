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
        colorStart = 0xFF831843,
        colorEnd = 0xFF312E81,
        tracks = ui.persisted.likes,
    )
    val userPlaylists = listOf(likedPlaylist) + ui.persisted.playlists

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 132.dp, bottom = 154.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Library", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Online playlists & your offline vault.", color = VesperColors.TextDim, fontSize = 13.sp)
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.92f))
                        .clickable { showNewDialog = true }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text("+ New", color = VesperColors.Bg, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Import JSON" to onImportPlaylists, "Export JSON" to onExportPlaylists).forEach { (label, action) ->
                    Box(
                        modifier = Modifier.clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape)
                            .clickable(onClick = action)
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                    ) { Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }

        // iOS segmented sliding glass switch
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
                        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.14f))))
                        .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape),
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
                                color = if (ui.libOfflineTab == isOff) Color.White else VesperColors.TextDim,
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
                        .liquidGlass(cornerRadius = 26.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "‹ Back",
                            color = VesperColors.Violet,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).clickable { selectedPlaylist = null }.padding(8.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(activePl.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Text("${activePl.tracks.size} tracks", color = VesperColors.TextDim, fontSize = 12.sp)
                        }
                        if (activePl.tracks.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.92f))
                                    .clickable { onPlayQueue(activePl.tracks, 0) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text("Play All", color = VesperColors.Bg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (activePl.tracks.isEmpty()) {
                        Text("No tracks yet — like songs or add from the player!", color = VesperColors.TextDim, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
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
                Text("Your Collection", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                PlaylistGrid(userPlaylists) { selectedPlaylist = it }
            }
            if (ui.homeFeed.playlists.isNotEmpty()) {
                item {
                    Text("Curated Online Playlists", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    PlaylistGrid(ui.homeFeed.playlists) { selectedPlaylist = it }
                }
            }
        } else {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(cornerRadius = 26.dp)
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("⬇", color = VesperColors.Sky, fontSize = 28.sp)
                    Text("Add Local Songs to Offline Vault", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("Pick MP3, M4A, WAV, FLAC, or OGG files from your device.", color = VesperColors.TextDim, fontSize = 12.sp)
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.92f))
                            .clickable(onClick = onImportOffline)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text("Choose Audio Files", color = VesperColors.Bg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            item {
                Text("Saved Offline Tracks (${ui.persisted.offlineTracks.size})", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                if (ui.persisted.offlineTracks.isEmpty()) {
                    Text("No offline tracks yet. Import audio above to play anytime.", color = VesperColors.TextDim, fontSize = 13.sp)
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth().liquidGlass(cornerRadius = 24.dp).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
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
                                        fontSize = 18.sp,
                                        modifier = Modifier.clip(CircleShape).clickable { onRemoveOffline(t.id) }.padding(6.dp),
                                    )
                                },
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
            containerColor = Color(0xFF14162C),
            title = { Text("Create Playlist", color = Color.White) },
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
                }) { Text("Create", color = VesperColors.Violet) }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) { Text("Cancel", color = VesperColors.TextDim) }
            },
        )
    }
}

@Composable
private fun PlaylistGrid(playlists: List<VesperPlaylist>, onOpen: (VesperPlaylist) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        playlists.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { pl ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(126.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Brush.linearGradient(listOf(Color(pl.colorStart), Color(pl.colorEnd))))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(24.dp))
                            .clickable { onOpen(pl) }
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.28f))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        ) {
                            Text(pl.mood, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        }
                        Column {
                            Text(pl.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(pl.subtitle, color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
