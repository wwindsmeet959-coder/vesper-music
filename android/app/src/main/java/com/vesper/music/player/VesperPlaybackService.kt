package com.vesper.music.player

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.vesper.music.data.MusicRepository
import com.vesper.music.data.TrackSource
import com.vesper.music.data.VesperStore
import com.vesper.music.data.VesperTrack
import com.vesper.music.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@UnstableApi
class VesperPlaybackService : MediaLibraryService() {
    private lateinit var session: MediaLibrarySession
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val playbackScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store by lazy { VesperStore(this) }
    private val repository by lazy { MusicRepository() }

    override fun onCreate() {
        super.onCreate()
        val player = obtainPlayer(this)
        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setMediaButtonPreferences(queueButtons())
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

    override fun onDestroy() {
        if (::session.isInitialized) session.release()
        ioScope.cancel()
        playbackScope.cancel()
        synchronized(PLAYER_LOCK) {
            sharedRuntime?.close()
            sharedRuntime = null
        }
        super.onDestroy()
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val defaults = if (controller.isTrusted) {
                MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
            } else {
                MediaSession.ConnectionResult.DEFAULT_UNTRUSTED_SESSION_AND_LIBRARY_COMMANDS
            }
            val available = defaults.buildUpon()
                .add(NEXT_QUEUE_COMMAND)
                .add(PREVIOUS_QUEUE_COMMAND)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(available)
                .setMediaButtonPreferences(queueButtons())
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                NEXT_QUEUE_ACTION -> skipQueue(1)
                PREVIOUS_QUEUE_ACTION -> skipQueue(-1)
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
            LibraryResult.ofItem(folder(ROOT_ID, "Vesper"), params),
        )

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<com.google.common.collect.ImmutableList<MediaItem>>> {
            val state = store.load()
            val items = when (parentId) {
                ROOT_ID -> listOf(
                    folder(RECENT_ID, "Recently Played"),
                    folder(LIKED_ID, "Liked Songs"),
                    folder(OFFLINE_ID, "Offline Vault"),
                ) + state.playlists.map { folder(it.id, it.title) }
                RECENT_ID -> state.recent.map(::mediaItem)
                LIKED_ID -> state.likes.map(::mediaItem)
                OFFLINE_ID -> state.offlineTracks.map(::mediaItem)
                else -> state.playlists.firstOrNull { it.id == parentId }?.tracks?.map(::mediaItem).orEmpty()
            }
            val from = (page * pageSize).coerceIn(0, items.size)
            val to = (from + pageSize).coerceAtMost(items.size)
            return Futures.immediateFuture(LibraryResult.ofItemList(items.subList(from, to), params))
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val state = store.load()
            val track = (state.recent + state.likes + state.offlineTracks + state.playlists.flatMap { it.tracks })
                .firstOrNull { it.id == mediaId }
            return Futures.immediateFuture(
                track?.let { LibraryResult.ofItem(mediaItem(it), null) }
                    ?: LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE),
            )
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<com.google.common.collect.ImmutableList<MediaItem>>> {
            val state = store.load()
            val matches = (state.recent + state.likes + state.offlineTracks + state.playlists.flatMap { it.tracks })
                .distinctBy { it.id }
                .filter { it.title.contains(query, true) || it.artist.contains(query, true) }
            val from = (page * pageSize).coerceIn(0, matches.size)
            return Futures.immediateFuture(LibraryResult.ofItemList(matches.drop(from).take(pageSize).map(::mediaItem), params))
        }

        override fun onAddMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> {
            val future = SettableFuture.create<List<MediaItem>>()
            ioScope.launch {
                try {
                    val saved = store.load()
                    val knownTracks = (saved.recent + saved.likes + saved.offlineTracks + saved.playlists.flatMap { it.tracks }).associateBy { it.id }
                    val resolved = mediaItems.map { item ->
                        if (item.localConfiguration?.uri != null) return@map item
                        val track = knownTracks[item.mediaId] ?: item.mediaMetadata.extras?.toTrack() ?: return@map item
                        val uri = if (track.source == TrackSource.YOUTUBE) {
                            null
                        } else if (track.source == TrackSource.OFFLINE && !track.localUri.isNullOrBlank()) {
                            Uri.parse(track.localUri)
                        } else {
                            repository.resolveStreamUrl(track, saved.quality)?.first?.let(Uri::parse)
                        }
                        if (uri == null) item else item.buildUpon().setUri(uri).build()
                    }
                    future.set(resolved)
                } catch (error: Exception) {
                    future.setException(error)
                }
            }
            return future
        }
    }

    /** The queue lives in Vesper's store, so native media controls can skip without an Activity. */
    private fun skipQueue(direction: Int) {
        val saved = store.load()
        val queue = saved.lastQueue
        if (queue.isEmpty()) return
        val currentId = session.player.currentMediaItem?.mediaId
        val currentIndex = queue.indexOfFirst { it.id == currentId || it.id.removePrefix("yt:") == currentId }.takeIf { it >= 0 }
            ?: saved.lastQueueIndex.coerceIn(queue.indices)
        if (direction < 0 && session.player.currentPosition > 3_000L) {
            session.player.seekTo(0L)
            return
        }
        val targetIndex = currentIndex + direction
        if (targetIndex !in queue.indices) return
        val target = queue[targetIndex]
        playbackScope.launch {
            val resolved = if (target.source == TrackSource.YOUTUBE) {
                "" to "YMusic Audio"
            } else if (target.source == TrackSource.OFFLINE && !target.localUri.isNullOrBlank()) {
                target.localUri to "Offline"
            } else {
                repository.resolveStreamUrl(target, saved.quality)
            } ?: return@launch
            val item = mediaItem(target).buildUpon()
                .apply { if (resolved.first.isNotBlank()) setUri(resolved.first) }
                .setMediaMetadata(
                    mediaItem(target).mediaMetadata.buildUpon()
                        .setSubtitle(if (target.source == TrackSource.YOUTUBE) "YMusic Audio" else target.source.name)
                        .build(),
                )
                .build()
            session.player.setMediaItem(item)
            session.player.prepare()
            session.player.play()
            store.save(saved.copy(lastQueueIndex = targetIndex, lastPositionMs = 0L))
        }
    }

    private fun folder(id: String, title: String): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build(),
        )
        .build()

    private fun mediaItem(track: VesperTrack): MediaItem {
        val extras = Bundle().apply {
            putString(KEY_ID, track.id)
            putString(KEY_TITLE, track.title)
            putString(KEY_ARTIST, track.artist)
            putString(KEY_ALBUM, track.album)
            putInt(KEY_DURATION, track.durationSec ?: 0)
            putString(KEY_IMAGE, track.imageUrl)
            putBoolean(KEY_320, track.supports320)
            putString(KEY_SOURCE, track.source.name)
            putString(KEY_LOCAL_URI, track.localUri)
            putString(KEY_STREAM_URL, track.streamUrl)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.imageUrl?.let(Uri::parse))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(extras)
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setMediaMetadata(metadata)
            .apply { if (track.source == TrackSource.OFFLINE) track.localUri?.let { setUri(it) } }
            .build()
    }

    private fun Bundle.toTrack(): VesperTrack = VesperTrack(
        id = getString(KEY_ID).orEmpty(),
        title = getString(KEY_TITLE).orEmpty(),
        artist = getString(KEY_ARTIST).orEmpty(),
        album = getString(KEY_ALBUM).orEmpty(),
        durationSec = getInt(KEY_DURATION).takeIf { it > 0 },
        imageUrl = getString(KEY_IMAGE),
        supports320 = getBoolean(KEY_320),
        source = runCatching { TrackSource.valueOf(getString(KEY_SOURCE).orEmpty()) }.getOrDefault(TrackSource.JIOSAAVN),
        localUri = getString(KEY_LOCAL_URI),
        streamUrl = getString(KEY_STREAM_URL),
    )

    companion object {
        private const val ROOT_ID = "vesper-root"
        private const val RECENT_ID = "vesper-recent"
        private const val LIKED_ID = "vesper-liked"
        private const val OFFLINE_ID = "vesper-offline"
        private const val KEY_ID = "id"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_ALBUM = "album"
        private const val KEY_DURATION = "duration"
        private const val KEY_IMAGE = "image"
        private const val KEY_320 = "supports320"
        private const val KEY_SOURCE = "source"
        private const val KEY_LOCAL_URI = "localUri"
        private const val KEY_STREAM_URL = "streamUrl"
        private const val NEXT_QUEUE_ACTION = "com.vesper.music.action.NEXT_QUEUE_ITEM"
        private const val PREVIOUS_QUEUE_ACTION = "com.vesper.music.action.PREVIOUS_QUEUE_ITEM"
        private val NEXT_QUEUE_COMMAND = SessionCommand(NEXT_QUEUE_ACTION, Bundle.EMPTY)
        private val PREVIOUS_QUEUE_COMMAND = SessionCommand(PREVIOUS_QUEUE_ACTION, Bundle.EMPTY)
        private val PLAYER_LOCK = Any()
        @Volatile private var sharedRuntime: YMusicPlayerRuntime? = null

        private fun queueButtons() = listOf(
            CommandButton.Builder(CommandButton.ICON_PREVIOUS)
                .setDisplayName("Previous")
                .setSessionCommand(PREVIOUS_QUEUE_COMMAND)
                .setSlots(CommandButton.SLOT_BACK)
                .build(),
            CommandButton.Builder(CommandButton.ICON_NEXT)
                .setDisplayName("Next")
                .setSessionCommand(NEXT_QUEUE_COMMAND)
                .setSlots(CommandButton.SLOT_FORWARD)
                .build(),
        )

        fun obtainPlayer(context: Context): Player = synchronized(PLAYER_LOCK) {
            sharedRuntime?.media3Player ?: YMusicPlayerRuntime(context.applicationContext, BuildConfig.VERSION_CODE)
                .also { sharedRuntime = it }
                .media3Player
        }

        fun currentAudioSessionId(): Int = sharedRuntime?.audioSessionId ?: 0

        fun updateNotificationLyric(track: VesperTrack, text: String?) {
            val subtitle = if (track.source == TrackSource.YOUTUBE || track.album.isBlank()) {
                track.artist
            } else {
                "${track.artist} · ${track.album}"
            }
            sharedRuntime?.updateNotificationLyric(track.title, subtitle, text)
        }
    }
}
