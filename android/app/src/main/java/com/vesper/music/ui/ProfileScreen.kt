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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vesper.music.data.VesperTrack
import com.vesper.music.player.VesperArtwork
import com.vesper.music.player.VesperUiState
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun ProfileScreen(
    ui: VesperUiState,
    onPlayQueue: (List<VesperTrack>, Int) -> Unit,
    onToggleLike: (VesperTrack) -> Unit,
    onUpdateName: (String) -> Unit,
    onUpdateQuality: (String) -> Unit,
    onHistoryEnabled: (Boolean) -> Unit,
    onNotificationLyrics: (Boolean) -> Unit,
    onReduceMotion: (Boolean) -> Unit,
    onDynamicTheme: (Boolean) -> Unit,
    onThemeTransition: (String) -> Unit,
    onThemeAtmosphere: (String) -> Unit,
    onGlassIntensity: (String) -> Unit,
    onClearHistory: () -> Unit,
    onUpdateDelay: (Int) -> Unit,
    onCheckUpdates: () -> Unit,
) {
    var showEditName by remember { mutableStateOf(false) }
    var draftName by remember(ui.persisted.userName) { mutableStateOf(ui.persisted.userName) }

    val likedIds = ui.persisted.likes.map { it.id }.toSet()
    val artistsSorted = ui.persisted.artistStats.values.sortedByDescending { it.count }
    val topArtist = artistsSorted.firstOrNull()
    val topTracks = ui.persisted.playCounts.values.sortedByDescending { it.first }.take(10)
    val avatar = ui.persisted.userName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "V"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 132.dp, bottom = 154.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Big Artist Poster Hero
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(232.dp)
                    .liquidGlass(cornerRadius = 30.dp, alphaBoost = 1.1f),
            ) {
                if (topArtist?.imageUrl != null) {
                    VesperArtwork(topArtist.imageUrl, topArtist.name, Modifier.fillMaxSize())
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0x330A0C18), Color(0xE8070812)))),
                )
                Column(
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.36f))
                            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        Text("● MOST LISTENED ARTIST", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Brush.linearGradient(listOf(Color(0xFFC4B5FD).copy(alpha = 0.6f), Color(0xFF38BDF8).copy(alpha = 0.5f))))
                                .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(avatar, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ui.persisted.userName, color = Color.White.copy(alpha = 0.8f), fontSize = 12.5.sp)
                            Text(
                                text = topArtist?.name ?: "Start Listening",
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = topArtist?.let { "${it.count} plays · Your #1 artist on Vesper" }
                                    ?: "Play songs to unlock your big artist poster.",
                                color = VesperColors.TextDim,
                                fontSize = 12.sp,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                                .clickable { showEditName = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("✎", color = Color.White, fontSize = 15.sp)
                        }
                    }
                }
            }
        }

        // Streak + Stats Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StatCard("🔥", "${ui.persisted.streakCount}", "Day Streak", VesperColors.Amber, Modifier.weight(1f))
                    StatCard("◷", "${ui.persisted.totalSeconds / 60L}", "Minutes Played", VesperColors.Sky, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StatCard("♫", "${ui.persisted.totalPlays}", "Total Plays", VesperColors.Pink, Modifier.weight(1f))
                    StatCard("♥", "${ui.persisted.likes.size}", "Liked Songs", VesperColors.Violet, Modifier.weight(1f))
                }
            }
        }

        // 7-Day Listening Pulse
        item {
            val today = LocalDate.now()
            val days = (6 downTo 0).map { offset ->
                val d = today.minusDays(offset.toLong())
                val sec = ui.persisted.dailyActivity[d.toString()] ?: 0L
                Triple(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), sec, offset == 0)
            }
            val maxSec = maxOf(60L, days.maxOfOrNull { it.second } ?: 60L)
            Column(
                modifier = Modifier.fillMaxWidth().liquidGlass(cornerRadius = 24.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("7-Day Listening Pulse", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("Keep the flame alive", color = VesperColors.TextFaint, fontSize = 11.sp)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    days.forEach { (label, sec, isToday) ->
                        val frac = (sec.toFloat() / maxSec.toFloat()).coerceIn(0.1f, 1f)
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .width(28.dp)
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .padding(3.dp),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(frac)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Brush.verticalGradient(listOf(VesperColors.Amber, VesperColors.Pink))),
                                )
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(label, color = if (isToday) Color.White else VesperColors.TextFaint, fontSize = 10.sp, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }
        }

        // Top Artists
        if (artistsSorted.isNotEmpty()) {
            item {
                Text("Top Artists", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(artistsSorted.take(10)) { a ->
                        Column(
                            modifier = Modifier
                                .width(106.dp)
                                .liquidGlass(cornerRadius = 22.dp, alphaBoost = 0.9f)
                                .padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            VesperArtwork(
                                a.imageUrl,
                                a.name,
                                Modifier.size(64.dp).clip(CircleShape).border(2.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                            )
                            Spacer(Modifier.height(7.dp))
                            Text(a.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${a.count} plays", color = VesperColors.TextFaint, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        // Mostly Listened Songs
        if (topTracks.isNotEmpty()) {
            item {
                Text("Mostly Listened Songs", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                val tracks = topTracks.map { it.second }
                Column(
                    modifier = Modifier.fillMaxWidth().liquidGlass(cornerRadius = 24.dp).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    topTracks.forEachIndexed { i, (count, t) ->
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

        // Quality Preferences
        item {
            Column(
                modifier = Modifier.fillMaxWidth().liquidGlass(cornerRadius = 24.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Streaming Quality", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to "Auto", "320" to "320k", "160" to "160k", "96" to "96k").forEach { (id, label) ->
                        val active = ui.persisted.quality == id
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f))
                                .border(1.dp, if (active) Color.White.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.14f), CircleShape)
                                .clickable { onUpdateQuality(id) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().liquidGlass(cornerRadius = 24.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("Listening & playback", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                PreferenceRow("Listening history", "Personalize your recents and insights", ui.persisted.historyEnabled, onHistoryEnabled)
                PreferenceRow("Lyrics in media controls", "Show the current line on supported controls", ui.persisted.showLyricsInNotification, onNotificationLyrics)
                PreferenceRow("Dynamic artwork theme", "Sample the current cover and tint the app atmosphere", ui.persisted.dynamicArtworkTheme, onDynamicTheme)
                ThemeChoiceRow("Theme transition", ui.persisted.themeTransition, listOf("smooth", "fast", "instant"), onThemeTransition)
                ThemeChoiceRow("Atmosphere", ui.persisted.themeAtmosphere, listOf("minimal", "balanced", "immersive"), onThemeAtmosphere)
                ThemeChoiceRow("Glass intensity", ui.persisted.glassIntensity, listOf("low", "balanced", "high"), onGlassIntensity)
                PreferenceRow("Reduce motion", "Use calmer artwork and screen transitions", ui.persisted.reduceMotion, onReduceMotion)
                Text("Automatic update download", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                Text("Downloads the signed APK after the timer. Android still asks before installing it.", color = VesperColors.TextFaint, fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf(0 to "Off", 5 to "5 min", 15 to "15 min", 30 to "30 min").forEach { (minutes, label) ->
                        val active = ui.persisted.autoUpdateDelayMinutes == minutes
                        Box(
                            modifier = Modifier.clip(CircleShape)
                                .background(if (active) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.07f))
                                .border(1.dp, Color.White.copy(alpha = if (active) 0.4f else 0.12f), CircleShape)
                                .clickable { onUpdateDelay(minutes) }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) { Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
                TextButton(onClick = onCheckUpdates) { Text("Check for updates", color = VesperColors.Violet) }
                TextButton(onClick = onClearHistory) { Text("Clear listening history", color = VesperColors.Violet) }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().liquidGlass(cornerRadius = 24.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Eyebrow("About Vesper")
                Text(
                    "A music player with artwork-led glass, five lyric styles, and a private offline vault. Your likes, playlists, streaks, and listening history stay on this device.",
                    color = VesperColors.TextDim,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
        }

        item { CreatorFooterCard() }
    }

    if (showEditName) {
        AlertDialog(
            onDismissRequest = { showEditName = false },
            containerColor = Color(0xFF14162C),
            title = { Text("Edit Listener Name", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateName(draftName)
                    showEditName = false
                }) { Text("Save", color = VesperColors.Violet) }
            },
            dismissButton = {
                TextButton(onClick = { showEditName = false }) { Text("Cancel", color = VesperColors.TextDim) }
            },
        )
    }
}

@Composable
private fun PreferenceRow(title: String, detail: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChecked(!checked) }.padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = VesperColors.TextFaint, fontSize = 10.sp)
        }
        Text(if (checked) "ON" else "OFF", color = if (checked) VesperColors.Violet else VesperColors.TextFaint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ThemeChoiceRow(title: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option ->
                val active = selected == option
                Box(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                        .background(if (active) VesperColors.Violet.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.045f))
                        .border(1.dp, if (active) VesperColors.Violet.copy(alpha = 0.44f) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .clickable { onSelect(option) }.padding(horizontal = 7.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(option.replaceFirstChar { it.uppercase() }, color = if (active) VesperColors.Violet else VesperColors.TextDim, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun StatCard(icon: String, value: String, label: String, tint: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .liquidGlass(cornerRadius = 22.dp)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(tint.copy(alpha = 0.2f))
                .border(1.dp, tint.copy(alpha = 0.36f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(icon, color = tint, fontSize = 17.sp)
        }
        Column {
            Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(label, color = VesperColors.TextDim, fontSize = 11.sp)
        }
    }
}
