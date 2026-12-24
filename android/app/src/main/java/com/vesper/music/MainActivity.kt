package com.vesper.music

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.vesper.music.player.NavTab
import com.vesper.music.player.UpdateDownloadStatus
import com.vesper.music.player.VesperViewModel
import com.vesper.music.player.VesperImageCache
import com.vesper.music.ui.AuroraBackdrop
import com.vesper.music.ui.FloatingGlassNavDock
import com.vesper.music.ui.FloatingGlassTopBar
import com.vesper.music.ui.FloatingMiniPlayer
import com.vesper.music.ui.HomeScreen
import com.vesper.music.ui.LibraryScreen
import com.vesper.music.ui.PlayerOverlay
import com.vesper.music.ui.ProfileScreen
import com.vesper.music.ui.SearchScreen
import com.vesper.music.ui.SplashScreen
import com.vesper.music.ui.VesperColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val vm: VesperViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VesperApp(vm)
        }
        handleWidgetAction(intent.action)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetAction(intent.action)
    }

    override fun onResume() {
        super.onResume()
        vm.onHostResume()
    }

    private fun handleWidgetAction(action: String?) {
        when (action) {
            VesperMusicWidgetProvider.ACTION_OPEN -> vm.setPlayerOpen(true)
            VesperMusicWidgetProvider.ACTION_TOGGLE -> vm.togglePlay()
            VesperMusicWidgetProvider.ACTION_NEXT -> vm.nextTrack()
        }
    }
}

@Composable
private fun VesperApp(vm: VesperViewModel) {
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    val hostActivity = context as? Activity
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(ui.showSplash, ui.showWelcomeGuide) {
        if (!ui.showSplash && !ui.showWelcomeGuide && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    var lastBackPress by remember { mutableStateOf(0L) }
    BackHandler {
        when {
            ui.showSplash -> vm.dismissSplash()
            ui.playerOpen -> vm.setPlayerOpen(false)
            ui.activeTab != NavTab.HOME -> vm.setTab(NavTab.HOME)
            else -> {
                val now = SystemClock.elapsedRealtime()
                if (now - lastBackPress < 1_800L) hostActivity?.finish()
                else {
                    lastBackPress = now
                    vm.showToast("Press back again to exit")
                }
            }
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importOfflineUris(uris)
    }
    val playlistImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importPlaylists)
    }
    val playlistExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(vm::exportPlaylists)
    }

    val avatarLetter = ui.persisted.userName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "V"
    val progress = if (ui.durationMs > 0) (ui.positionMs.toFloat() / ui.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val artworkUrl = ui.currentTrack?.imageUrl.takeIf { ui.persisted.dynamicArtworkTheme }
    var artworkPalette by remember { mutableStateOf<List<Color>?>(null) }
    LaunchedEffect(artworkUrl) {
        if (artworkUrl.isNullOrBlank()) {
            artworkPalette = null
        } else {
            val bitmap = VesperImageCache.load(context.applicationContext, artworkUrl)
            if (bitmap != null) artworkPalette = withContext(Dispatchers.Default) { VesperImageCache.palette(artworkUrl, bitmap) }
            else artworkPalette = null
        }
    }
    LaunchedEffect(artworkPalette, ui.persisted.dynamicArtworkTheme, ui.persisted.glassIntensity, ui.persisted.themeAtmosphere, ui.persisted.themeTransition, ui.persisted.reduceMotion) {
        VesperColors.updateArtworkPalette(
            if (ui.persisted.dynamicArtworkTheme) artworkPalette else null,
            ui.persisted.glassIntensity,
            ui.persisted.themeAtmosphere,
            if (ui.persisted.reduceMotion) "instant" else ui.persisted.themeTransition,
        )
    }

    var topBarVisible by remember { mutableStateOf(true) }
    LaunchedEffect(ui.activeTab, ui.playerOpen) { topBarVisible = true }
    val scrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (consumed.y < -1f) topBarVisible = false
                if (consumed.y > 1f) topBarVisible = true
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().nestedScroll(scrollConnection)) {
        // Artwork-reactive ambient aurora backdrop
        AuroraBackdrop(trackId = ui.currentTrack?.id, artworkPalette = artworkPalette, reduceMotion = ui.persisted.reduceMotion)

        // Main active view
        when (ui.activeTab) {
            NavTab.HOME -> HomeScreen(
                ui = ui,
                onPlayQueue = { list, idx -> vm.playQueue(list, idx, openPlayer = true, mixArtists = true) },
                onToggleLike = vm::toggleLike,
                onClearRecent = vm::clearRecent,
                onRefresh = vm::loadHomeFeed,
            )
            NavTab.SEARCH -> SearchScreen(
                ui = ui,
                onQueryChange = vm::onSearchQueryChanged,
                onPlayQueue = { list, idx -> vm.playQueue(list, idx, openPlayer = true, mixArtists = true) },
                onToggleLike = vm::toggleLike,
            )
            NavTab.LIBRARY -> LibraryScreen(
                ui = ui,
                onSetOfflineTab = vm::setLibOfflineTab,
                onPlayQueue = { list, idx -> vm.playQueue(list, idx, openPlayer = true) },
                onToggleLike = vm::toggleLike,
                onCreatePlaylist = vm::createPlaylist,
                onImportOffline = { audioPicker.launch(arrayOf("audio/*")) },
                onRemoveOffline = vm::removeOfflineTrack,
                onImportPlaylists = { playlistImporter.launch(arrayOf("application/json", "text/*")) },
                onExportPlaylists = { playlistExporter.launch("vesper-playlists.json") },
            )
            NavTab.PROFILE -> ProfileScreen(
                ui = ui,
                onPlayQueue = { list, idx -> vm.playQueue(list, idx, openPlayer = true) },
                onToggleLike = vm::toggleLike,
                onUpdateName = vm::updateUserName,
                onUpdateQuality = vm::updateQuality,
                onHistoryEnabled = vm::setHistoryEnabled,
                onNotificationLyrics = vm::setNotificationLyrics,
                onReduceMotion = vm::setReduceMotion,
                onDynamicTheme = vm::setDynamicArtworkTheme,
                onThemeTransition = vm::setThemeTransition,
                onThemeAtmosphere = vm::setThemeAtmosphere,
                onGlassIntensity = vm::setGlassIntensity,
                onClearHistory = vm::clearListeningHistory,
                onUpdateDelay = vm::setAutoUpdateDelay,
                onCheckUpdates = { vm.checkForUpdate(force = true) },
            )
        }

        // Floating transparent glass top bar
        AnimatedVisibility(
            visible = topBarVisible && !ui.playerOpen && !ui.showSplash,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            FloatingGlassTopBar(
                avatarLetter = avatarLetter,
                onBrandClick = { vm.setTab(NavTab.HOME) },
                onSearchClick = { vm.setTab(NavTab.SEARCH) },
                onOpenPlayer = { vm.setPlayerOpen(true) },
                onProfileClick = { vm.setTab(NavTab.PROFILE) },
                modifier = Modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        // Floating mini player (sits cleanly above bottom nav pill)
        val current = ui.currentTrack
        if (current != null && !ui.playerOpen) {
            FloatingMiniPlayer(
                track = current,
                isPlaying = ui.isPlaying,
                isLiked = ui.persisted.likes.any { it.id == current.id },
                progress = progress,
                onExpand = { vm.setPlayerOpen(true) },
                onTogglePlay = vm::togglePlay,
                onNext = vm::nextTrack,
                onLike = { vm.toggleLike(current) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 86.dp),
            )
        }

        // Floating Liquid Glass bottom navigation pill with iOS morphing slider
        if (!ui.playerOpen) {
            FloatingGlassNavDock(
                activeTab = ui.activeTab,
                onSelectTab = vm::setTab,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        // Full-screen orientation-driven Player Overlay
        PlayerOverlay(
            ui = ui,
            onClose = { vm.setPlayerOpen(false) },
            onTogglePlay = vm::togglePlay,
            onNext = vm::nextTrack,
            onPrev = vm::prevTrack,
            onSeekFraction = vm::seekToFraction,
            onSeekSeconds = vm::seekToSeconds,
            onToggleShuffle = vm::toggleShuffle,
            onCycleRepeat = vm::cycleRepeat,
            onCycleSpeed = vm::cycleSpeed,
            onCycleSleep = vm::cycleSleepTimer,
            onSetVolume = vm::setVolume,
            onToggleLike = vm::toggleLike,
            onSelectHzTab = vm::setHzTab,
            onSelectLyricsStyle = vm::setLyricsStyle,
            onToggleVtDrawer = vm::setVtDrawer,
            onCloseVtDrawer = vm::closeVtDrawer,
            onPlayQueue = { list, idx -> vm.playQueue(list, idx, openPlayer = true) },
            onApplyEqPreset = vm::applyEqPreset,
            onSetEqBand = vm::setEqBand,
            onAddToPlaylist = vm::addTrackToPlaylist,
            onMoveQueueItem = vm::moveQueueItem,
            onRemoveQueueItem = vm::removeQueueItem,
            onClearQueue = vm::clearQueue,
            onSetLyricsOffset = vm::setLyricsOffsetMs,
            onCycleAbLoop = vm::cycleAbLoop,
        )

        // Toast pill
        AnimatedVisibility(
            visible = ui.toast != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 72.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xE614162A))
                    .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(ui.toast.orEmpty(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Launch Splash Animation
        AnimatedVisibility(
            visible = ui.showSplash,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            SplashScreen(onFinished = vm::dismissSplash, reduceMotion = ui.persisted.reduceMotion)
        }

        val update = ui.availableUpdate
        if (ui.showWelcomeGuide) {
            AlertDialog(
                onDismissRequest = vm::dismissWelcomeGuide,
                containerColor = Color(0xFF14162C),
                title = { Text("Welcome to Vesper", color = Color.White) },
                text = {
                    androidx.compose.foundation.layout.Column {
                        Text("Your music, shaped around you.", color = VesperColors.Violet, fontWeight = FontWeight.Bold)
                        Text("Discover and stream music, save local tracks, follow synced lyrics, and manage your queue in the player.", color = VesperColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                        Text("Vesper can show playback controls and optional lyrics in Android notifications. You can change that any time in Profile.", color = VesperColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                        Text("Likes and listening history personalize Your Vesper Mix. History tracking can be paused or cleared in Profile.", color = VesperColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                },
                confirmButton = { TextButton(onClick = vm::dismissWelcomeGuide) { Text("Get started", color = VesperColors.Violet) } },
            )
        }
        if (ui.showUpdatePrompt && update != null) {
            AlertDialog(
                onDismissRequest = vm::dismissUpdatePrompt,
                containerColor = Color(0xFF14162C),
                title = { Text("Vesper update available", color = Color.White) },
                text = {
                    androidx.compose.foundation.layout.Column {
                        Text(update.versionName, color = VesperColors.Violet, fontWeight = FontWeight.Bold)
                        if (update.notes.isNotBlank()) Text(update.notes, color = VesperColors.TextDim, fontSize = 12.sp, maxLines = 8, modifier = Modifier.padding(top = 8.dp))
                        Text("Android will ask you to confirm installation after download.", color = VesperColors.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
                    }
                },
                confirmButton = { TextButton(onClick = vm::downloadAvailableUpdate) { Text("Download update", color = VesperColors.Violet) } },
                dismissButton = { TextButton(onClick = vm::dismissUpdatePrompt) { Text("Later", color = VesperColors.TextDim) } },
            )
        }
        val download = ui.updateDownload
        if (ui.showUpdateDownload && download != null) {
            val isReady = download.status == UpdateDownloadStatus.READY
            val isFailed = download.status == UpdateDownloadStatus.FAILED
            val fraction = if (download.totalBytes > 0L) (download.downloadedBytes.toFloat() / download.totalBytes).coerceIn(0f, 1f) else 0f
            AlertDialog(
                onDismissRequest = vm::closeUpdateDownload,
                containerColor = Color(0xFF14162C),
                title = { Text(if (isReady) "Update ready" else if (isFailed) "Download stopped" else "Downloading Vesper", color = Color.White) },
                text = {
                    androidx.compose.foundation.layout.Column {
                        Text(download.update.versionName, color = VesperColors.Violet, fontWeight = FontWeight.Bold)
                        androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
                        when {
                            isReady -> Text("Download complete. Install when you’re ready.", color = VesperColors.TextDim, fontSize = 13.sp)
                            isFailed -> Text(download.error.orEmpty(), color = VesperColors.TextDim, fontSize = 13.sp)
                            else -> {
                                Text("Vesper is downloading this update. You can keep listening while it finishes.", color = VesperColors.TextDim, fontSize = 13.sp)
                                androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp))
                                if (download.totalBytes > 0L) {
                                    androidx.compose.foundation.layout.Box(
                                        Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)),
                                    ) {
                                        androidx.compose.foundation.layout.Box(
                                            Modifier.fillMaxHeight().fillMaxWidth(fraction = fraction).background(VesperColors.Violet),
                                        )
                                    }
                                    Text("${(fraction * 100).toInt()}%  ·  ${formatDownloadSize(download.downloadedBytes)} of ${formatDownloadSize(download.totalBytes)}", color = VesperColors.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp))
                                } else {
                                    CircularProgressIndicator(color = VesperColors.Violet, modifier = Modifier.padding(top = 12.dp).size(26.dp), strokeWidth = 2.dp)
                                    Text("${formatDownloadSize(download.downloadedBytes)} downloaded", color = VesperColors.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp))
                                }
                            }
                        }
                        if (isReady) Text("Android will show its install confirmation next.", color = VesperColors.TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
                    }
                },
                confirmButton = {
                    if (isReady) TextButton(onClick = vm::installDownloadedUpdate) { Text("Install", color = VesperColors.Violet) }
                    else if (isFailed) TextButton(onClick = vm::retryUpdateDownload) { Text("Retry", color = VesperColors.Violet) }
                },
                dismissButton = { TextButton(onClick = vm::closeUpdateDownload) { Text("Continue listening", color = VesperColors.TextDim) } },
            )
        }
        if (ui.showWhatsNew) {
            AlertDialog(
                onDismissRequest = vm::dismissWhatsNew,
                containerColor = Color(0xFF14162C),
                title = { Text("What’s new in Vesper", color = Color.White) },
                text = {
                    androidx.compose.foundation.layout.Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                        Text(ui.persisted.pendingInstallVersionName.ifBlank { ui.currentReleaseName.ifBlank { "Vesper ${BuildConfig.VERSION_NAME}" } }, color = VesperColors.Violet, fontWeight = FontWeight.Bold)
                        val notes = ui.persisted.pendingInstallNotes.ifBlank { ui.currentReleaseNotes }
                        Text(notes.ifBlank { "Your update is installed. Enjoy the latest Vesper experience." }, color = VesperColors.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                    }
                },
                confirmButton = { TextButton(onClick = vm::dismissWhatsNew) { Text("Let’s go", color = VesperColors.Violet) } },
            )
        }
    }
}

private fun formatDownloadSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
}
