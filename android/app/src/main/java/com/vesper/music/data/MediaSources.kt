package com.vesper.music.data

/** Content type is separate from the service that supplies it. Vesper currently plays music only. */
enum class MediaKind { AUDIO, VIDEO }

interface MusicSourceProvider {
    val source: TrackSource
    val displayName: String
    val mediaKind: MediaKind get() = MediaKind.AUDIO

    suspend fun search(query: String, limit: Int): List<VesperTrack>
    suspend fun resolve(track: VesperTrack, quality: String): Pair<String, String>?
}

/** Reserved extension point. No video providers are registered in the music app. */
interface VideoSourceProvider {
    val id: String
    val mediaKind: MediaKind get() = MediaKind.VIDEO
    suspend fun searchVideos(query: String, limit: Int): List<VesperTrack>
}

object FutureVideoSourceSlot {
    val providers: List<VideoSourceProvider> = emptyList()
}

private fun JioSaavnTrack.asVesperTrack() = VesperTrack(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationSec = durationSec,
    imageUrl = imageUrl,
    supports320 = supports320,
    source = TrackSource.JIOSAAVN,
    mediaKind = MediaKind.AUDIO,
)

class JioSaavnMusicProvider(private val client: JioSaavnClient) : MusicSourceProvider {
    override val source = TrackSource.JIOSAAVN
    override val displayName = "JioSaavn"

    override suspend fun search(query: String, limit: Int): List<VesperTrack> =
        client.searchSongs(query, limit).map { it.asVesperTrack() }

    override suspend fun resolve(track: VesperTrack, quality: String): Pair<String, String>? {
        val selected = when (quality) {
            "320" -> JioSaavnClient.Quality.KBPS_320
            "160" -> JioSaavnClient.Quality.KBPS_160
            "96" -> JioSaavnClient.Quality.KBPS_96
            else -> JioSaavnClient.Quality.AUTO
        }
        val stream = client.resolveById(track.id, selected) ?: return null
        return stream.url to (stream.bitrateKbps?.let { "$it kbps" } ?: "Unavailable")
    }
}

class AudiusMusicProvider(private val client: AudiusClient) : MusicSourceProvider {
    override val source = TrackSource.AUDIUS
    override val displayName = "Audius"

    override suspend fun search(query: String, limit: Int): List<VesperTrack> = client.searchTracks(query, limit)

    override suspend fun resolve(track: VesperTrack, quality: String): Pair<String, String> =
        (track.streamUrl ?: client.getStreamUrl(track.id)) to "Unavailable"
}

/** YMusic source is audio-only. SABR-only playback requires the YMusic engine, not another provider. */
class YMusicAudioProvider(private val client: YouTubeClient) : MusicSourceProvider {
    override val source = TrackSource.YOUTUBE
    override val displayName = "YMusic Audio"

    override suspend fun search(query: String, limit: Int): List<VesperTrack> =
        client.searchTracks(query, limit).filter { it.mediaKind == MediaKind.AUDIO }

    override suspend fun resolve(track: VesperTrack, quality: String): Pair<String, String>? {
        if (track.mediaKind != MediaKind.AUDIO) return null
        val (url, bitrate) = client.resolveStreamUrl(track.id) ?: return null
        return url to (bitrate?.let { "$it kbps" } ?: "Unavailable")
    }
}
