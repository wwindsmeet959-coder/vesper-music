package com.vesper.music.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.vesper.music.data.TrackSource
import io.ymusic.dynamicengine.DynamicEngineManager
import io.ymusic.dynamicengine.embeddedEngineJsSource
import io.ymusic.mse.MseVideoSurface
import io.ymusic.player.LocalPlayerContext
import io.ymusic.player.PlayableItem
import io.ymusic.player.PlayerEngines
import io.ymusic.player.createLocalPlayer
import io.ymusic.player.createPlayer
import io.ymusic.player.media3.Media3PlayerAdapter
import io.ymusic.player.mse.MsePlayer
import io.ymusic.settings.InMemorySettingsStore
import kmphttp.KmpHttpClient
import kmphttp.create
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow

private data class NotificationLyric(val title: String, val artist: String, val text: String?)

/** Shared audio-only YMusic SABR engine, exposed to Android MediaSession through Media3. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class YMusicPlayerRuntime(context: Context, appVersion: Int) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engineReady = CompletableDeferred<Unit>()
    private val notificationLyric = MutableStateFlow<NotificationLyric?>(null)
    private val surface = MseVideoSurface()
    private val settings = InMemorySettingsStore()
    private val client = KmpHttpClient.create { }
    private val dynamicEngine = DynamicEngineManager(
        client = client,
        appVersion = appVersion,
        settings = settings,
        jsSource = embeddedEngineJsSource(),
    )
    private val youtubeEngine = MsePlayer.create(
        client = client,
        appVersion = appVersion,
        settings = settings,
        videoSurface = surface,
        main = dynamicEngine,
    )
    private val facade = createPlayer(
        PlayerEngines(
            local = { createLocalPlayer(LocalPlayerContext(context.applicationContext)) },
            youtube = { youtubeEngine },
        ),
    )

    val media3Player: Player = Media3PlayerAdapter(
        player = facade,
        describe = { item ->
            val line = notificationLyric.value?.takeIf {
                it.title == item.displayTitle && it.artist == item.displaySubtitle
            }?.text
            MediaMetadata.Builder()
                .setTitle(item.displayTitle)
                .setArtist(item.displaySubtitle)
                .setArtworkUri(item.displayThumbnailUrl?.let(Uri::parse))
                .setDescription(line?.let { "♪ $it" })
                .setIsPlayable(true)
                .build()
        },
        extraInvalidations = notificationLyric,
        applyMediaItems = { target, items, startIndex, startPositionMs ->
            scope.launch {
                val playable = items.mapNotNull(::toPlayableItem)
                if (playable.isEmpty()) return@launch
                if (playable.any { it is PlayableItem.YtMedia }) runCatching { engineReady.await() }
                target.setQueue(
                    items = playable,
                    playIndex = startIndex.coerceIn(playable.indices),
                    startPositionMs = startPositionMs.coerceAtLeast(0L),
                    playWhenReady = true,
                )
            }
        },
    )

    val audioSessionId: Int get() = facade.audioSessionId.value

    fun updateNotificationLyric(title: String, artist: String, text: String?) {
        notificationLyric.value = NotificationLyric(title, artist, text)
    }

    init {
        facade.setAudioOnly(true)
        scope.launch {
            runCatching { dynamicEngine.start() }
                .onSuccess { engineReady.complete(Unit) }
                .onFailure { engineReady.completeExceptionally(it) }
        }
    }

    fun close() {
        scope.launch {
            runCatching { dynamicEngine.close() }
            scope.cancel()
        }
    }

    private fun toPlayableItem(item: MediaItem): PlayableItem? {
        val metadata = item.mediaMetadata
        val extras = metadata.extras
        val source = runCatching { TrackSource.valueOf(extras?.getString(KEY_SOURCE).orEmpty()) }.getOrNull()
        val durationMs = extras?.getInt(KEY_DURATION, 0)?.takeIf { it > 0 }?.times(1_000L)
        val title = metadata.title?.toString()
        val artist = metadata.artist?.toString()
        val album = metadata.albumTitle?.toString()
        val artwork = metadata.artworkUri?.toString()
        if (source == TrackSource.YOUTUBE) {
            return PlayableItem.YtMedia(
                videoId = item.mediaId.removePrefix("yt:"),
                title = title,
                artist = artist,
                thumbnailUrl = artwork,
                durationMs = durationMs,
            )
        }
        val uri = item.localConfiguration?.uri?.toString()
            ?: extras?.getString(KEY_LOCAL_URI)
            ?: return null
        return PlayableItem.LocalMedia(
            uri = uri,
            title = title,
            artist = artist,
            album = album,
            thumbnailUrl = artwork,
            durationMs = durationMs,
        )
    }

    private companion object {
        const val KEY_SOURCE = "source"
        const val KEY_DURATION = "duration"
        const val KEY_LOCAL_URI = "localUri"
    }
}
