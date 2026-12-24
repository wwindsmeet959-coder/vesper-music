package com.vesper.music.player

import android.app.Application
import android.app.DownloadManager
import android.content.ComponentName
import android.content.Intent
import android.media.audiofx.Equalizer
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.os.Environment
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.vesper.music.data.ArtistStat
import com.vesper.music.data.HomeFeed
import com.vesper.music.data.LyricsResult
import com.vesper.music.data.LyricsClient
import com.vesper.music.data.MediaKind
import com.vesper.music.data.MusicRepository
import com.vesper.music.data.TrackSource
import com.vesper.music.data.VesperPersistedState
import com.vesper.music.data.VesperPlaylist
import com.vesper.music.data.VesperPresets
import com.vesper.music.data.VesperStore
import com.vesper.music.data.VesperTrack
import com.vesper.music.data.VesperUpdate
import com.vesper.music.data.VesperUpdateClient
import com.vesper.music.BuildConfig
import com.vesper.music.VesperMusicWidgetProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.guava.await
import java.time.LocalDate
import kotlin.random.Random

enum class NavTab(val label: String) { HOME("Home"), SEARCH("Search"), LIBRARY("Library"), PROFILE("Profile") }
enum class RepeatMode { OFF, ALL, ONE }
enum class HzPanelTab(val label: String) { LYRICS("Lyrics"), CONTROLS("Controls"), QUEUE("Queue"), EQ("EQ") }
enum class LyricsStyle(val label: String) { VERSE("Verse"), WAVE("Wave"), HALO("Halo"), CONSTELLATION("Constellation"), MINIMAL("Minimal") }
enum class VtDrawerMode { NONE, LYRICS, QUEUE, EQ }
enum class UpdateDownloadStatus { QUEUED, DOWNLOADING, READY, FAILED }

data class UpdateDownloadState(
    val update: VesperUpdate,
    val downloadId: Long? = null,
    val status: UpdateDownloadStatus = UpdateDownloadStatus.QUEUED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val error: String? = null,
)

data class VesperUiState(
    val showSplash: Boolean = true,
    val activeTab: NavTab = NavTab.HOME,
    val libOfflineTab: Boolean = false,
    val homeLoading: Boolean = true,
    val homeFeed: HomeFeed = HomeFeed(),
    val searchQuery: String = "",
    val searchLoading: Boolean = false,
    val searchResults: List<VesperTrack> = emptyList(),
    val searchJioCount: Int = 0,
    val searchAudiusCount: Int = 0,
    val searchYoutubeCount: Int = 0,
    val persisted: VesperPersistedState = VesperPersistedState(),
    val queue: List<VesperTrack> = emptyList(),
    val queueIndex: Int = -1,
    val currentTrack: VesperTrack? = null,
    val currentBadge: String = "Unavailable",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val loopPointA: Long? = null,
    val loopPointB: Long? = null,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val speed: Float = 1f,
    val sleepMinutes: Int = 0,
    val volume: Float = 1f,
    val playerOpen: Boolean = false,
    val switchDirection: Int = 0, // +1 next, -1 prev
    val switchSeq: Int = 0,
    val lyrics: LyricsResult = LyricsResult(),
    val lyricsStyle: LyricsStyle = LyricsStyle.VERSE,
    val lyricsOffsetMs: Long = 0L,
    val lyricsLoading: Boolean = false,
    val activeLyricIndex: Int = -1,
    val hzTab: HzPanelTab = HzPanelTab.LYRICS,
    val hzAutoMode: Boolean = true,
    val vtDrawer: VtDrawerMode = VtDrawerMode.NONE,
    val eqPresetId: String = "flat",
    val eqGainsDb: List<Int> = listOf(0, 0, 0, 0, 0),
    val eqAvailable: Boolean? = null,
    val toast: String? = null,
    val availableUpdate: VesperUpdate? = null,
    val showUpdatePrompt: Boolean = false,
    val updateDownload: UpdateDownloadState? = null,
    val showUpdateDownload: Boolean = false,
    val showWhatsNew: Boolean = false,
    val currentReleaseName: String = "",
    val currentReleaseNotes: String = "",
    val showWelcomeGuide: Boolean = false,
)

class VesperViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = MusicRepository(lyrics = LyricsClient(app))
    private val store = VesperStore(app)
    private val updateClient = VesperUpdateClient()
    private val exoPlayer: Player = VesperPlaybackService.obtainPlayer(app)
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var equalizer: Equalizer? = null

    private val initialState = store.load()
    private val _ui = MutableStateFlow(VesperUiState(
        persisted = initialState,
        queue = initialState.lastQueue,
        queueIndex = initialState.lastQueueIndex.coerceIn(-1, initialState.lastQueue.lastIndex),
        currentTrack = initialState.lastQueue.getOrNull(initialState.lastQueueIndex),
        positionMs = initialState.lastPositionMs,
        lyricsStyle = when (initialState.lyricsStyle.uppercase()) {
            "KARAOKE", "VERSE" -> LyricsStyle.VERSE
            "WAVES", "WAVE" -> LyricsStyle.WAVE
            "HALO" -> LyricsStyle.HALO
            "CONSTELLATION" -> LyricsStyle.CONSTELLATION
            "MINIMAL" -> LyricsStyle.MINIMAL
            else -> LyricsStyle.VERSE
        },
        lyricsOffsetMs = initialState.lyricsOffsetMs,
        eqPresetId = initialState.eqPresetId,
        eqGainsDb = initialState.eqGainsDb,
    ))
    val ui: StateFlow<VesperUiState> = _ui.asStateFlow()

    private var searchJob: Job? = null
    private var lyricsJob: Job? = null
    private var sleepJob: Job? = null
    private var toastJob: Job? = null
    private var statAccumulator = 0L
    private var lastQueueSaveMs = 0L
    private var lastWidgetTrackId: String? = null
    private var queueRefillJob: Job? = null

    init {
        updateStreak()
        viewModelScope.launch {
            runCatching {
                val token = SessionToken(app, ComponentName(app, VesperPlaybackService::class.java))
                val future = MediaController.Builder(app, token).buildAsync()
                controllerFuture = future
                mediaController = future.await()
            }
        }
        exoPlayer.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val id = mediaItem?.mediaId ?: return
                val current = _ui.value
                if (current.currentTrack?.id == id || current.currentTrack?.id?.removePrefix("yt:") == id) return
                val index = current.queue.indexOfFirst { it.id == id || it.id.removePrefix("yt:") == id }
                    .takeIf { it >= 0 }
                    ?: exoPlayer.currentMediaItemIndex.takeIf { it in current.queue.indices }
                    ?: return
                val next = current.queue.getOrNull(index) ?: return
                _ui.update {
                    it.copy(
                        currentTrack = next,
                        queueIndex = index,
                        positionMs = 0L,
                        durationMs = (next.durationSec ?: 0) * 1000L,
                        lyrics = LyricsResult(),
                        lyricsLoading = true,
                        activeLyricIndex = -1,
                    )
                }
                fetchLyrics(next)
                recordPlay(next)
                refillDiscoveryQueueIfNeeded()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _ui.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                val dur = exoPlayer.duration.takeIf { it > 0 } ?: 0L
                _ui.update { it.copy(isBuffering = buffering, durationMs = if (dur > 0) dur else it.durationMs) }
                if (playbackState == Player.STATE_ENDED) onTrackEnded()
            }

            override fun onPlayerError(error: PlaybackException) {
                val failed = _ui.value.currentTrack ?: return
                if (failed.source == TrackSource.YOUTUBE) {
                    showToast("This audio stream could not be played. Try another result.")
                    return
                }
                viewModelScope.launch {
                    val alternative = if (failed.source == TrackSource.OFFLINE) null else repo.findFallback(failed)
                    if (alternative == null || _ui.value.currentTrack?.id != failed.id) {
                        showToast("Couldn't play this track. Try another song.")
                        return@launch
                    }
                    val queue = _ui.value.queue.toMutableList()
                    val index = _ui.value.queueIndex
                    if (index in queue.indices) queue[index] = alternative
                    _ui.update { it.copy(queue = queue, currentTrack = alternative) }
                    showToast("Trying another stream for this track")
                    startTrack(alternative, direction = 0)
                }
            }
        })

        // Ticker for smooth seekbar, synced lyrics, and listening minutes
        viewModelScope.launch {
            while (true) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.takeIf { it > 0 } ?: _ui.value.durationMs
                val st = _ui.value
                if (st.loopPointB != null && pos >= st.loopPointB) {
                    exoPlayer.seekTo(st.loopPointA ?: 0L)
                }
                val lyricIdx = findActiveLyricIndex(st.lyrics, pos / 1000f + st.lyricsOffsetMs / 1000f)
                if (pos != st.positionMs || lyricIdx != st.activeLyricIndex || dur != st.durationMs) {
                    _ui.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            activeLyricIndex = lyricIdx,
                        )
                    }
                }
                if (lyricIdx != st.activeLyricIndex) syncMediaMetadata()
                if (System.currentTimeMillis() - lastQueueSaveMs >= 5_000L && st.currentTrack != null) {
                    lastQueueSaveMs = System.currentTimeMillis()
                    persistQueue(pos)
                }
                if (st.isPlaying) {
                    statAccumulator += 300L
                    if (statAccumulator >= 4_000L) {
                        val deltaSec = statAccumulator / 1000L
                        statAccumulator = 0L
                        addListeningTime(deltaSec)
                    }
                }
                delay(300L)
            }
        }

        loadHomeFeed()
        restorePlaybackPosition()
        checkForUpdate()
    }

    private fun updateStreak() {
        if (!_ui.value.persisted.historyEnabled) return
        val today = LocalDate.now().toString()
        val yesterday = LocalDate.now().minusDays(1).toString()
        val cur = _ui.value.persisted
        if (cur.streakLastDate == today) return
        val nextCount = if (cur.streakLastDate == yesterday) cur.streakCount + 1 else 1
        val updated = cur.copy(streakCount = nextCount, streakLastDate = today)
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
    }

    private fun addListeningTime(seconds: Long) {
        if (!_ui.value.persisted.historyEnabled) return
        val today = LocalDate.now().toString()
        val cur = _ui.value.persisted
        val daily = cur.dailyActivity.toMutableMap()
        daily[today] = (daily[today] ?: 0L) + seconds
        val updated = cur.copy(totalSeconds = cur.totalSeconds + seconds, dailyActivity = daily)
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _ui.update { it.copy(toast = message) }
        toastJob = viewModelScope.launch {
            delay(2200)
            _ui.update { it.copy(toast = null) }
        }
    }

    fun dismissSplash() {
        val previous = _ui.value.persisted
        val installedUpdate = previous.pendingInstallVersionCode in 1..BuildConfig.VERSION_CODE ||
            (previous.hasSeenIntro && previous.lastLaunchedVersionCode < BuildConfig.VERSION_CODE)
        val updated = previous.copy(lastLaunchedVersionCode = BuildConfig.VERSION_CODE)
        store.save(updated)
        _ui.update {
            it.copy(
                persisted = updated,
                showSplash = false,
                showWhatsNew = installedUpdate,
                showWelcomeGuide = !installedUpdate && !updated.hasSeenIntro,
                showUpdatePrompt = !installedUpdate && updated.hasSeenIntro && it.availableUpdate != null,
            )
        }
    }
    fun dismissWhatsNew() {
        val updated = _ui.value.persisted.copy(pendingInstallVersionCode = 0, pendingInstallVersionName = "", pendingInstallNotes = "")
        store.save(updated)
        _ui.update { it.copy(persisted = updated, showWhatsNew = false, showUpdatePrompt = it.availableUpdate != null && updated.hasSeenIntro) }
    }
    fun dismissWelcomeGuide() {
        val updated = _ui.value.persisted.copy(hasSeenIntro = true)
        store.save(updated)
        _ui.update { it.copy(persisted = updated, showWelcomeGuide = false, showUpdatePrompt = it.availableUpdate != null) }
    }
    fun replaySplash() = _ui.update { it.copy(showSplash = true) }
    fun setTab(tab: NavTab) = _ui.update { it.copy(activeTab = tab) }
    fun setLibOfflineTab(offline: Boolean) = _ui.update { it.copy(libOfflineTab = offline) }
    fun setPlayerOpen(open: Boolean) = _ui.update { it.copy(playerOpen = open) }
    fun setHzTab(tab: HzPanelTab) = _ui.update { it.copy(hzTab = tab, hzAutoMode = tab == HzPanelTab.LYRICS) }
    fun setLyricsStyle(style: LyricsStyle) {
        val updated = _ui.value.persisted.copy(lyricsStyle = style.name)
        store.save(updated)
        _ui.update { it.copy(lyricsStyle = style, persisted = updated) }
    }

    fun setLyricsOffsetMs(offsetMs: Long) {
        val bounded = offsetMs.coerceIn(-5_000L, 5_000L)
        val updated = _ui.value.persisted.copy(lyricsOffsetMs = bounded)
        store.save(updated)
        _ui.update { it.copy(lyricsOffsetMs = bounded, persisted = updated) }
    }

    private fun persistQueue(position: Long = exoPlayer.currentPosition.coerceAtLeast(0L)) {
        val st = _ui.value
        if (st.currentTrack == null) return
        val updated = st.persisted.copy(lastQueue = st.queue, lastQueueIndex = st.queueIndex, lastPositionMs = position)
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
        if (lastWidgetTrackId != st.currentTrack.id) {
            lastWidgetTrackId = st.currentTrack.id
            VesperMusicWidgetProvider.refresh(getApplication())
        }
    }

    private fun restorePlaybackPosition() {
        val track = _ui.value.currentTrack ?: return
        if (exoPlayer.currentMediaItem != null) return
        viewModelScope.launch {
            val resolved = if (track.source == TrackSource.YOUTUBE) {
                "" to "STREAM"
            } else {
                repo.resolveStreamUrl(track, _ui.value.persisted.quality)
            } ?: return@launch
            val (url, badge) = resolved
            val metadata = MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album)
                .setArtworkUri(track.imageUrl?.let(Uri::parse)).setSubtitle(if (track.source == TrackSource.OFFLINE) "Offline" else "Vesper").setIsPlayable(true)
                .setExtras(trackExtras(track)).build()
            exoPlayer.setMediaItem(
                MediaItem.Builder().setMediaId(track.id).setMediaMetadata(metadata)
                    .apply { if (url.isNotBlank()) setUri(url) }
                    .build(),
            )
            exoPlayer.prepare()
            exoPlayer.seekTo(_ui.value.persisted.lastPositionMs)
            _ui.update { it.copy(currentBadge = badge, durationMs = (track.durationSec ?: 0) * 1000L, isPlaying = false) }
            fetchLyrics(track)
        }
    }

    fun setHistoryEnabled(enabled: Boolean) = updatePreferences { copy(historyEnabled = enabled) }
    fun setNotificationLyrics(enabled: Boolean) = updatePreferences { copy(showLyricsInNotification = enabled) }
    fun setReduceMotion(enabled: Boolean) = updatePreferences { copy(reduceMotion = enabled) }
    fun setDynamicArtworkTheme(enabled: Boolean) = updatePreferences { copy(dynamicArtworkTheme = enabled) }
    fun setThemeTransition(value: String) = updatePreferences { copy(themeTransition = value.takeIf { it in setOf("smooth", "fast", "instant") } ?: "smooth") }
    fun setThemeAtmosphere(value: String) = updatePreferences { copy(themeAtmosphere = value.takeIf { it in setOf("minimal", "balanced", "immersive") } ?: "balanced") }
    fun setGlassIntensity(value: String) = updatePreferences { copy(glassIntensity = value.takeIf { it in setOf("low", "balanced", "high") } ?: "balanced") }
    fun setAutoUpdateDelay(minutes: Int) {
        val updated = _ui.value.persisted.copy(autoUpdateDelayMinutes = minutes.coerceIn(0, 30))
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
        updateJob?.cancel()
        if (updated.autoUpdateDelayMinutes > 0) {
            _ui.value.availableUpdate?.let { release ->
                updateJob = viewModelScope.launch {
                    delay(updated.autoUpdateDelayMinutes * 60_000L)
                    downloadUpdate(release)
                }
            }
        }
        showToast(if (updated.autoUpdateDelayMinutes == 0) "Automatic update downloads off" else "Updates download after ${updated.autoUpdateDelayMinutes} minutes")
    }

    private var updateJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var eqPersistJob: Job? = null
    private var installAfterPermissionGranted = false
    private var updateCheckStarted = false
    fun checkForUpdate(force: Boolean = false) {
        if (updateCheckStarted && !force) return
        updateCheckStarted = true
        viewModelScope.launch {
            val latest = updateClient.latest()
            if (latest == null) {
                if (force) showToast("Couldn't check GitHub for updates")
                return@launch
            }
            if (latest.versionCode <= BuildConfig.VERSION_CODE) {
                _ui.update { it.copy(currentReleaseName = latest.versionName, currentReleaseNotes = latest.notes) }
                if (force) showToast("Vesper is up to date")
                return@launch
            }
            _ui.update { it.copy(availableUpdate = latest, showUpdatePrompt = !it.showSplash && !it.showWelcomeGuide && it.persisted.hasSeenIntro) }
            val delayMinutes = _ui.value.persisted.autoUpdateDelayMinutes
            if (delayMinutes > 0) {
                updateJob?.cancel()
                updateJob = viewModelScope.launch {
                    delay(delayMinutes * 60_000L)
                    downloadUpdate(latest)
                }
            }
        }
    }

    fun dismissUpdatePrompt() = _ui.update { it.copy(showUpdatePrompt = false) }

    fun downloadAvailableUpdate() {
        updateJob?.cancel()
        _ui.value.availableUpdate?.let { downloadUpdate(it, showProgress = true) }
        dismissUpdatePrompt()
    }

    private fun downloadUpdate(update: VesperUpdate, showProgress: Boolean = true) {
        val manager = getApplication<Application>().getSystemService(DownloadManager::class.java)
        _ui.update { it.copy(updateDownload = UpdateDownloadState(update), showUpdateDownload = showProgress) }
        runCatching {
            val request = DownloadManager.Request(Uri.parse(update.apkUrl))
                .setTitle(update.versionName)
                .setDescription("Downloading update inside Vesper")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Vesper-${update.versionCode}-${System.currentTimeMillis()}.apk")
            manager.enqueue(request)
        }.onSuccess { id ->
            _ui.update { it.copy(updateDownload = UpdateDownloadState(update, id, UpdateDownloadStatus.DOWNLOADING)) }
            updateDownloadJob?.cancel()
            updateDownloadJob = viewModelScope.launch { watchUpdateDownload(manager, id, update) }
        }.onFailure {
            _ui.update { it.copy(updateDownload = UpdateDownloadState(update, status = UpdateDownloadStatus.FAILED, error = "Couldn't start the download. Check your connection and try again.")) }
        }
    }

    private suspend fun watchUpdateDownload(manager: DownloadManager, id: Long, update: VesperUpdate) {
        while (true) {
            val snapshot = runCatching {
                manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
                    if (cursor == null || !cursor.moveToFirst()) null
                    else {
                        val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                        Triple(status, downloaded to total, reason)
                    }
                }
            }.getOrNull()
            if (snapshot == null) {
                _ui.update { it.copy(updateDownload = UpdateDownloadState(update, id, UpdateDownloadStatus.FAILED, error = "Download status is unavailable. Try downloading again.")) }
                return
            }
            val (status, sizes, reason) = snapshot
            val (downloaded, total) = sizes
            when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    _ui.update { it.copy(updateDownload = UpdateDownloadState(update, id, UpdateDownloadStatus.READY, downloaded, total)) }
                    return
                }
                DownloadManager.STATUS_FAILED -> {
                    _ui.update { it.copy(updateDownload = UpdateDownloadState(update, id, UpdateDownloadStatus.FAILED, downloaded, total, "Download failed ($reason). Check your connection and retry.")) }
                    return
                }
                else -> _ui.update { it.copy(updateDownload = UpdateDownloadState(update, id, UpdateDownloadStatus.DOWNLOADING, downloaded, total)) }
            }
            delay(500L)
        }
    }

    fun closeUpdateDownload() = _ui.update { it.copy(showUpdateDownload = false) }

    fun retryUpdateDownload() {
        val update = _ui.value.updateDownload?.update ?: return
        updateDownloadJob?.cancel()
        _ui.update { it.copy(updateDownload = null) }
        downloadUpdate(update, showProgress = true)
    }

    fun installDownloadedUpdate() {
        val download = _ui.value.updateDownload ?: return
        val id = download.downloadId ?: return
        if (download.status != UpdateDownloadStatus.READY) return
        val app = getApplication<Application>()
        if (!app.packageManager.canRequestPackageInstalls()) {
            installAfterPermissionGranted = true
            val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(settingsIntent)
            return
        }
        launchDownloadedInstaller(app.getSystemService(DownloadManager::class.java), id, download.update)
    }

    fun onHostResume() {
        if (!installAfterPermissionGranted) return
        installAfterPermissionGranted = false
        val app = getApplication<Application>()
        if (!app.packageManager.canRequestPackageInstalls()) return
        val download = _ui.value.updateDownload ?: return
        val id = download.downloadId ?: return
        launchDownloadedInstaller(app.getSystemService(DownloadManager::class.java), id, download.update)
    }

    private fun launchDownloadedInstaller(manager: DownloadManager, id: Long, update: VesperUpdate) {
        val app = getApplication<Application>()
        val apkUri = manager.getUriForDownloadedFile(id)
        if (apkUri == null) {
            _ui.update { it.copy(updateDownload = it.updateDownload?.copy(status = UpdateDownloadStatus.FAILED, error = "The downloaded APK is missing. Download it again.")) }
            return
        }
        val updated = _ui.value.persisted.copy(
            pendingInstallVersionCode = update.versionCode,
            pendingInstallVersionName = update.versionName,
            pendingInstallNotes = update.notes.take(3_000),
        )
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
        val installIntent = Intent(Intent.ACTION_INSTALL_PACKAGE)
            .setDataAndType(apkUri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(installIntent) }.onFailure {
            _ui.update { state -> state.copy(updateDownload = state.updateDownload?.copy(error = "Android couldn't open the installer. Tap Install to try again.")) }
        }
    }
    private fun updatePreferences(change: VesperPersistedState.() -> VesperPersistedState) {
        val updated = _ui.value.persisted.change()
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
    }
    fun clearListeningHistory() {
        val updated = _ui.value.persisted.copy(recent = emptyList(), playCounts = emptyMap(), artistStats = emptyMap(), dailyActivity = emptyMap(), totalPlays = 0, totalSeconds = 0L)
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
        showToast("Listening history cleared")
    }
    fun setVtDrawer(mode: VtDrawerMode) = _ui.update { it.copy(vtDrawer = if (it.vtDrawer == mode) VtDrawerMode.NONE else mode) }
    fun closeVtDrawer() = _ui.update { it.copy(vtDrawer = VtDrawerMode.NONE) }

    fun loadHomeFeed() {
        viewModelScope.launch {
            _ui.update { it.copy(homeLoading = true) }
            val feed = repo.loadHomeFeed()
            _ui.update { it.copy(homeFeed = feed, homeLoading = false) }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _ui.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _ui.update { it.copy(searchResults = emptyList(), searchLoading = false, searchJioCount = 0, searchAudiusCount = 0, searchYoutubeCount = 0) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            val recentSearches = (listOf(query.trim()) + _ui.value.persisted.recentSearches.filterNot { it.equals(query.trim(), true) }).take(10)
            val saved = _ui.value.persisted.copy(recentSearches = recentSearches)
            store.save(saved)
            _ui.update { it.copy(persisted = saved) }
            _ui.update { it.copy(searchLoading = true) }
            val res = repo.search(query.trim())
            _ui.update {
                it.copy(
                    searchResults = res.results,
                    searchJioCount = res.jioCount,
                    searchAudiusCount = res.audiusCount,
                    searchYoutubeCount = res.youtubeCount,
                    searchLoading = false,
                )
            }
        }
    }

    fun playQueue(tracks: List<VesperTrack>, index: Int, openPlayer: Boolean = true, mixArtists: Boolean = false) {
        if (tracks.isEmpty()) return
        val safeIdx = index.coerceIn(tracks.indices)
        val rotated = tracks.drop(safeIdx) + tracks.take(safeIdx)
        val queue = if (mixArtists) buildDiscoveryQueue(rotated.first(), rotated) else {
            val unique = mutableListOf<VesperTrack>()
            for (candidate in rotated) {
                val title = candidate.title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
                val duplicate = unique.any { existing ->
                    val oldTitle = existing.title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
                    title.isNotBlank() && title == oldTitle && (candidate.durationSec == null || existing.durationSec == null || kotlin.math.abs(candidate.durationSec - existing.durationSec) <= 20)
                }
                if (!duplicate) unique += candidate
            }
            unique
        }
        if (queue.isEmpty()) return
        val track = queue.first()
        _ui.update {
            it.copy(
                queue = queue,
                queueIndex = 0,
                playerOpen = openPlayer || it.playerOpen,
            )
        }
        startTrack(track, direction = 0)
        persistQueue(0L)
    }

    private fun buildDiscoveryQueue(seed: VesperTrack, selected: List<VesperTrack>): List<VesperTrack> {
        fun titleKey(track: VesperTrack): String = track.title
            .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
        fun artistKey(track: VesperTrack): String = track.artist
            .split(Regex(",|&|\\bfeat\\.?|\\bft\\.?", RegexOption.IGNORE_CASE))
            .firstOrNull().orEmpty().trim().lowercase()

        val seedTitle = titleKey(seed)
        val seedArtist = artistKey(seed)
        val feed = _ui.value.homeFeed
        val state = _ui.value.persisted
        val pool = (selected + feed.latest + feed.trending + feed.global + feed.chill +
            feed.playlists.flatMap { it.tracks } + state.likes + state.recent + state.playCounts.values.map { it.second })
            .filter { it.mediaKind == MediaKind.AUDIO && it.source != TrackSource.AUDIUS }
            .filterNot { Regex("\\b(instrumental|karaoke|backing track|no vocals?|only[\\s-]*vocals?|vocals?[\\s-]*only|a cappella|acapella)\\b", RegexOption.IGNORE_CASE).containsMatchIn("${it.title} ${it.album}") }
            .distinctBy { it.id }
            .filter { it.id != seed.id && titleKey(it).isNotBlank() && titleKey(it) != seedTitle && artistKey(it).isNotBlank() && artistKey(it) != seedArtist }
            .groupBy(::artistKey)
            .values
            .map { it.shuffled().toMutableList() }
            .shuffled()
            .toMutableList()

        val picks = mutableListOf<VesperTrack>()
        while (pool.isNotEmpty() && picks.size < 24) {
            val bucket = pool.removeAt(0)
            if (bucket.isNotEmpty()) picks += bucket.removeAt(0)
            if (bucket.isNotEmpty()) pool += bucket
        }
        if (picks.isEmpty()) return listOf(seed)

        return buildList {
            add(seed)
            picks.forEachIndexed { index, track ->
                add(track)
                if ((index + 1) % 3 == 0 && index != picks.lastIndex) add(seed)
            }
        }
    }

    private fun refillDiscoveryQueueIfNeeded() {
        val snapshot = _ui.value
        if (snapshot.currentTrack == null || snapshot.queue.size - snapshot.queueIndex > 4 || queueRefillJob?.isActive == true) return
        queueRefillJob = viewModelScope.launch {
            val seed = _ui.value.currentTrack ?: return@launch
            val add = buildDiscoveryQueue(seed, emptyList()).drop(1)
            if (add.isEmpty()) return@launch
            _ui.update { state ->
                if (state.queue.size - state.queueIndex > 4) state
                else state.copy(queue = state.queue + add)
            }
            persistQueue()
        }
    }

    private fun startTrack(track: VesperTrack, direction: Int) {
        if (track.source == TrackSource.AUDIUS) {
            showToast("This saved stream is no longer available. Search for the track again.")
            return
        }
        if (track.mediaKind != MediaKind.AUDIO) {
            showToast("Video sources are not enabled in this music app")
            return
        }
        val st = _ui.value
        _ui.update {
            it.copy(
                currentTrack = track,
                positionMs = 0L,
                durationMs = (track.durationSec ?: 0) * 1000L,
                isBuffering = true,
                switchDirection = direction,
                switchSeq = it.switchSeq + 1,
                lyrics = LyricsResult(),
                lyricsLoading = true,
                activeLyricIndex = -1,
                loopPointA = null,
                loopPointB = null,
                hzAutoMode = true,
            )
        }
        viewModelScope.launch {
            val resolved = if (track.source == TrackSource.YOUTUBE) {
                "" to "STREAM"
            } else {
                repo.resolveStreamUrl(track, st.persisted.quality)
            }
            if (resolved == null) {
                _ui.update { it.copy(isBuffering = false, isPlaying = false) }
                showToast(
                    if (track.source == TrackSource.YOUTUBE) {
                        "Couldn't prepare this audio stream. Try another result."
                    } else {
                        "Couldn't stream \"${track.title}\"."
                    },
                )
                return@launch
            }
            val (url, badge) = resolved
            exoPlayer.setMediaItem(
                MediaItem.Builder()
                    .setMediaId(track.id)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(track.title)
                            .setArtist(track.artist)
                            .setAlbumTitle(track.album)
                            .setArtworkUri(track.imageUrl?.let(Uri::parse))
                            .setSubtitle(if (track.source == TrackSource.OFFLINE) "Offline" else "Vesper")
                            .setIsPlayable(true)
                            .setExtras(trackExtras(track))
                            .build(),
                    )
                    .apply { if (url.isNotBlank()) setUri(url) }
                    .build(),
            )
            exoPlayer.prepare()
            exoPlayer.playbackParameters = PlaybackParameters(st.speed)
            exoPlayer.volume = st.volume
            exoPlayer.play()
            applyEqualizer()
            _ui.update { it.copy(currentBadge = badge, isPlaying = true) }
            syncMediaMetadata()
            recordPlay(track)
            fetchLyrics(track)
        }
    }


    private fun fetchLyrics(track: VesperTrack) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            val result = repo.lyrics.fetchLyrics(track)
            if (_ui.value.currentTrack?.id != track.id) return@launch
            _ui.update { cur ->
                val nextHzTab = if (cur.hzAutoMode) {
                    if (result.found) HzPanelTab.LYRICS else HzPanelTab.CONTROLS
                } else cur.hzTab
                cur.copy(lyrics = result, lyricsLoading = false, hzTab = nextHzTab)
            }
            syncMediaMetadata()
        }
    }

    private fun findActiveLyricIndex(lyrics: LyricsResult, timeSec: Float): Int {
        if (!lyrics.synced || lyrics.lines.isEmpty()) return -1
        var idx = -1
        for (i in lyrics.lines.indices) {
            if (timeSec >= lyrics.lines[i].timeSec - 0.15f) idx = i else break
        }
        return idx
    }

    private fun recordPlay(track: VesperTrack) {
        val cur = _ui.value.persisted
        if (!cur.historyEnabled) return
        val newRecent = (listOf(track) + cur.recent.filterNot { it.id == track.id }).take(24)
        val counts = cur.playCounts.toMutableMap()
        val prev = counts[track.id]
        counts[track.id] = ((prev?.first ?: 0) + 1) to track

        val primaryArtist = track.artist.split(Regex(""",|&|\bfeat\.?\b|\bft\.?\b""", RegexOption.IGNORE_CASE))
            .firstOrNull()?.trim().orEmpty()
        val artists = cur.artistStats.toMutableMap()
        if (primaryArtist.isNotBlank() && primaryArtist != "Local Artist") {
            val aPrev = artists[primaryArtist]
            artists[primaryArtist] = ArtistStat(
                name = primaryArtist,
                count = (aPrev?.count ?: 0) + 1,
                imageUrl = track.imageUrl ?: aPrev?.imageUrl,
            )
        }
        val updated = cur.copy(
            totalPlays = cur.totalPlays + 1,
            recent = newRecent,
            playCounts = counts,
            artistStats = artists,
        )
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
    }

    fun togglePlay() {
        val cur = _ui.value
        if (cur.currentTrack == null) {
            val first = cur.homeFeed.latest.firstOrNull() ?: cur.persisted.offlineTracks.firstOrNull()
            if (first != null) playQueue(cur.homeFeed.latest.ifEmpty { cur.persisted.offlineTracks }, 0, openPlayer = false)
            return
        }
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    private fun syncMediaMetadata() {
        val track = _ui.value.currentTrack ?: return
        val lyric = if (_ui.value.persisted.showLyricsInNotification) _ui.value.lyrics.lines.getOrNull(_ui.value.activeLyricIndex)?.text else null
        VesperPlaybackService.updateNotificationLyric(track, lyric)
    }

    private fun trackExtras(track: VesperTrack) = Bundle().apply {
        putString("source", track.source.name)
        putInt("duration", track.durationSec ?: 0)
        putString("localUri", track.localUri)
    }

    fun seekToFraction(fraction: Float) {
        val dur = _ui.value.durationMs
        if (dur > 0) exoPlayer.seekTo((dur * fraction.coerceIn(0f, 1f)).toLong())
    }

    fun seekToSeconds(sec: Float) {
        exoPlayer.seekTo((sec * 1000f).toLong().coerceAtLeast(0L))
    }

    fun cycleAbLoop() {
        val st = _ui.value
        when {
            st.loopPointA == null -> {
                _ui.update { it.copy(loopPointA = exoPlayer.currentPosition.coerceAtLeast(0L), loopPointB = null) }
                showToast("A–B loop: point A set")
            }
            st.loopPointB == null -> {
                val b = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (b <= st.loopPointA + 500L) {
                    _ui.update { it.copy(loopPointA = null, loopPointB = null) }
                    showToast("Point B must follow point A")
                } else {
                    _ui.update { it.copy(loopPointB = b) }
                    showToast("A–B loop active")
                }
            }
            else -> {
                _ui.update { it.copy(loopPointA = null, loopPointB = null) }
                showToast("A–B loop off")
            }
        }
    }

    fun nextTrack() {
        val cur = _ui.value
        if (cur.queue.isEmpty()) return
        val nextIdx = if (cur.shuffle && cur.queue.size > 1) {
            var r: Int
            do { r = Random.nextInt(cur.queue.size) } while (r == cur.queueIndex)
            r
        } else {
            val n = cur.queueIndex + 1
            if (n >= cur.queue.size) {
                if (cur.repeatMode == RepeatMode.ALL) 0 else return
            } else n
        }
        _ui.update { it.copy(queueIndex = nextIdx) }
        startTrack(cur.queue[nextIdx], direction = 1)
    }

    fun prevTrack() {
        val cur = _ui.value
        if (cur.queue.isEmpty()) return
        if (exoPlayer.currentPosition > 3000L) {
            exoPlayer.seekTo(0L)
            return
        }
        val prevIdx = if (cur.queueIndex - 1 < 0) cur.queue.lastIndex else cur.queueIndex - 1
        _ui.update { it.copy(queueIndex = prevIdx) }
        startTrack(cur.queue[prevIdx], direction = -1)
    }

    private fun onTrackEnded() {
        if (_ui.value.repeatMode == RepeatMode.ONE) {
            exoPlayer.seekTo(0L)
            exoPlayer.play()
        } else {
            val before = _ui.value
            if (before.queueIndex < before.queue.lastIndex) {
                nextTrack()
            } else {
                val seed = before.currentTrack ?: return
                val nextQueue = buildDiscoveryQueue(seed, emptyList())
                if (nextQueue.size > 1) {
                    _ui.update { it.copy(queue = nextQueue, queueIndex = 0) }
                    startTrack(nextQueue.first(), direction = 1)
                    persistQueue(0L)
                }
            }
        }
    }

    fun toggleShuffle() {
        val next = !_ui.value.shuffle
        _ui.update { it.copy(shuffle = next) }
        showToast(if (next) "Shuffle on" else "Shuffle off")
    }

    fun cycleRepeat() {
        val next = when (_ui.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _ui.update { it.copy(repeatMode = next) }
        showToast("Repeat: ${next.name.lowercase()}")
    }

    fun cycleSpeed() {
        val speeds = listOf(1f, 1.25f, 1.5f, 0.75f)
        val curIdx = speeds.indexOf(_ui.value.speed).takeIf { it >= 0 } ?: 0
        val next = speeds[(curIdx + 1) % speeds.size]
        exoPlayer.playbackParameters = PlaybackParameters(next)
        _ui.update { it.copy(speed = next) }
        showToast("Speed ${next}x")
    }

    fun cycleSleepTimer() {
        sleepJob?.cancel()
        val steps = listOf(0, 15, 30, 60)
        val curIdx = steps.indexOf(_ui.value.sleepMinutes).takeIf { it >= 0 } ?: 0
        val next = steps[(curIdx + 1) % steps.size]
        _ui.update { it.copy(sleepMinutes = next) }
        if (next > 0) {
            sleepJob = viewModelScope.launch {
                delay((next * 60_000L - 10_000L).coerceAtLeast(0L))
                val startVolume = _ui.value.volume
                repeat(20) { step ->
                    if (exoPlayer.isPlaying) exoPlayer.volume = startVolume * (1f - (step + 1) / 20f)
                    delay(500L)
                }
                exoPlayer.pause()
                exoPlayer.volume = startVolume
                _ui.update { it.copy(sleepMinutes = 0) }
                showToast("Sleep timer paused playback")
            }
            showToast("Sleep timer: $next min")
        } else {
            showToast("Sleep timer off")
        }
    }

    fun setVolume(vol: Float) {
        val clamped = vol.coerceIn(0f, 1f)
        exoPlayer.volume = clamped
        _ui.update { it.copy(volume = clamped) }
    }

    fun applyEqPreset(presetId: String) {
        val preset = VesperPresets.eqPresets.firstOrNull { it.id == presetId } ?: return
        eqPersistJob?.cancel()
        val persisted = _ui.value.persisted.copy(eqPresetId = preset.id, eqGainsDb = preset.gainsDb)
        store.save(persisted)
        _ui.update { it.copy(eqPresetId = preset.id, eqGainsDb = preset.gainsDb, persisted = persisted) }
        applyEqualizer()
        showToast("EQ: ${preset.label}")
    }

    fun setEqBand(bandIdx: Int, gainDb: Int) {
        val next = _ui.value.eqGainsDb.toMutableList()
        if (bandIdx in next.indices) next[bandIdx] = gainDb.coerceIn(-12, 12)
        val persisted = _ui.value.persisted.copy(eqPresetId = "custom", eqGainsDb = next)
        _ui.update { it.copy(eqPresetId = "custom", eqGainsDb = next, persisted = persisted) }
        eqPersistJob?.cancel()
        eqPersistJob = viewModelScope.launch {
            delay(350)
            store.save(_ui.value.persisted)
        }
        applyEqualizer()
    }

    private fun applyEqualizer() {
        val session = VesperPlaybackService.currentAudioSessionId()
        if (session <= 0) {
            _ui.update { it.copy(eqAvailable = false) }
            return
        }
        runCatching {
            if (equalizer == null) {
                equalizer = Equalizer(0, session).apply { enabled = true }
            }
            val eq = equalizer ?: return
            val bands = eq.numberOfBands.toInt()
            val gains = _ui.value.eqGainsDb
            val range = eq.bandLevelRange
            for (b in 0 until minOf(bands, gains.size)) {
                val mb = (gains[b] * 100).coerceIn(range[0].toInt(), range[1].toInt()).toShort()
                eq.setBandLevel(b.toShort(), mb)
            }
        }.onSuccess { _ui.update { it.copy(eqAvailable = true) } }
            .onFailure { _ui.update { it.copy(eqAvailable = false) } }
    }

    fun toggleLike(track: VesperTrack) {
        val cur = _ui.value.persisted
        val exists = cur.likes.any { it.id == track.id }
        val nextLikes = if (exists) cur.likes.filterNot { it.id == track.id } else listOf(track) + cur.likes
        val updated = cur.copy(likes = nextLikes)
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
        showToast(if (exists) "Removed from Liked Songs" else "Added to Liked Songs")
    }

    fun clearRecent() {
        val updated = _ui.value.persisted.copy(recent = emptyList())
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
        showToast("Recently listened cleared")
    }

    fun createPlaylist(title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val cur = _ui.value.persisted
        val pl = VesperPlaylist(
            id = "pl-${System.currentTimeMillis()}",
            title = clean,
            subtitle = "0 tracks",
            mood = "CUSTOM",
            colorStart = 0xFF1E3A8A,
            colorEnd = 0xFF4C1D95,
            tracks = emptyList(),
            isCustom = true,
        )
        val updated = cur.copy(playlists = listOf(pl) + cur.playlists)
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
        showToast("Created \"$clean\"")
    }

    fun exportPlaylists(uri: Uri) {
        runCatching {
            getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                it.write(store.exportPlaylists(_ui.value.persisted))
            } ?: error("Couldn't open export file")
        }.onSuccess { showToast("Playlists exported") }
            .onFailure { showToast("Playlist export failed") }
    }

    fun importPlaylists(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val json = getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Couldn't read playlist file")
                val imported = store.importPlaylists(json)
                val updated = _ui.value.persisted.copy(playlists = imported + _ui.value.persisted.playlists)
                store.save(updated)
                _ui.update { it.copy(persisted = updated) }
                imported.size
            }.onSuccess { count -> showToast("Imported $count playlist${if (count == 1) "" else "s"}") }
                .onFailure { showToast("Playlist import failed: ${it.message ?: "invalid file"}") }
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: VesperTrack) {
        val cur = _ui.value.persisted
        val updatedList = cur.playlists.map { pl ->
            if (pl.id != playlistId || pl.tracks.any { it.id == track.id }) pl
            else pl.copy(tracks = pl.tracks + track, subtitle = "${pl.tracks.size + 1} tracks")
        }
        val updated = cur.copy(playlists = updatedList)
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
        showToast("Added to playlist")
    }

    fun importOfflineUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val resolver = getApplication<Application>().contentResolver
        val added = buildList {
            for (uri in uris) {
                runCatching {
                    resolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                var displayName = "Local Track"
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) displayName = c.getString(0) ?: displayName
                }
                val base = displayName.replace(Regex("""\.[^.]+$"""), "").replace('_', ' ')
                val parts = base.split(" - ")
                val artist = if (parts.size > 1) parts[0].trim() else "Local Artist"
                val title = if (parts.size > 1) parts.drop(1).joinToString(" - ").trim() else base.trim()
                add(
                    VesperTrack(
                        id = "local-${System.currentTimeMillis()}-${Random.nextInt(1000, 9999)}",
                        title = title.ifBlank { "Untitled Track" },
                        artist = artist.ifBlank { "Local Artist" },
                        album = "Offline Vault",
                        source = TrackSource.OFFLINE,
                        localUri = uri.toString(),
                    )
                )
            }
        }
        if (added.isNotEmpty()) {
            val cur = _ui.value.persisted
            val updated = cur.copy(offlineTracks = added + cur.offlineTracks)
            store.save(updated)
            _ui.update { it.copy(persisted = updated) }
            showToast("Saved ${added.size} offline track${if (added.size == 1) "" else "s"}")
        }
    }

    fun removeOfflineTrack(id: String) {
        val cur = _ui.value.persisted
        val updated = cur.copy(offlineTracks = cur.offlineTracks.filterNot { it.id == id })
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
        showToast("Removed from Offline Vault")
    }

    fun updateUserName(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val updated = _ui.value.persisted.copy(userName = clean)
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
        showToast("Profile updated")
    }

    fun updateQuality(quality: String) {
        val updated = _ui.value.persisted.copy(quality = quality)
        store.save(updated)
        _ui.update { it.copy(persisted = updated) }
        showToast("Quality: $quality")
    }

    fun moveQueueItem(from: Int, to: Int) {
        val current = _ui.value
        if (from !in current.queue.indices || to !in current.queue.indices || from == to) return
        val next = current.queue.toMutableList().apply { add(to, removeAt(from)) }
        val idx = when {
            current.queueIndex == from -> to
            from < to && current.queueIndex in (from + 1)..to -> current.queueIndex - 1
            from > to && current.queueIndex in to until from -> current.queueIndex + 1
            else -> current.queueIndex
        }
        _ui.update { it.copy(queue = next, queueIndex = idx) }
        persistQueue()
    }

    fun removeQueueItem(index: Int) {
        val current = _ui.value
        if (index !in current.queue.indices) return
        val next = current.queue.toMutableList().apply { removeAt(index) }
        val nextIndex = if (next.isEmpty()) -1 else when {
            index < current.queueIndex -> current.queueIndex - 1
            index == current.queueIndex -> index.coerceAtMost(next.lastIndex)
            else -> current.queueIndex
        }
        _ui.update { it.copy(queue = next, queueIndex = nextIndex) }
        persistQueue()
    }

    fun clearQueue() {
        _ui.update { it.copy(queue = emptyList(), queueIndex = -1) }
        persistQueue()
    }

    override fun onCleared() {
        mediaController?.release()
        controllerFuture?.cancel(false)
        equalizer?.release()
        super.onCleared()
    }
}
