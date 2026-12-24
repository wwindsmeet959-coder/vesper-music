package com.vesper.music.data

enum class TrackSource { JIOSAAVN, AUDIUS, YOUTUBE, OFFLINE }

data class VesperTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationSec: Int? = null,
    val imageUrl: String? = null,
    val supports320: Boolean = false,
    val source: TrackSource = TrackSource.JIOSAAVN,
    val streamUrl: String? = null,
    val localUri: String? = null,
    val mediaKind: MediaKind = MediaKind.AUDIO,
)

data class LyricLine(
    val timeSec: Float,
    val text: String,
)

data class LyricsResult(
    val found: Boolean = false,
    val synced: Boolean = false,
    val lines: List<LyricLine> = emptyList(),
    val plain: String? = null,
)

data class VesperPlaylist(
    val id: String,
    val title: String,
    val subtitle: String,
    val mood: String,
    val colorStart: Long,
    val colorEnd: Long,
    val tracks: List<VesperTrack>,
    val isCustom: Boolean = false,
)

data class HomeFeed(
    val latest: List<VesperTrack> = emptyList(),
    val trending: List<VesperTrack> = emptyList(),
    val global: List<VesperTrack> = emptyList(),
    val chill: List<VesperTrack> = emptyList(),
    val playlists: List<VesperPlaylist> = emptyList(),
    val audiusOnline: Boolean = false,
)

data class SearchResponse(
    val results: List<VesperTrack>,
    val jioCount: Int,
    val audiusCount: Int,
    val youtubeCount: Int = 0,
)

data class ArtistStat(
    val name: String,
    val count: Int,
    val imageUrl: String? = null,
)

data class EqPreset(
    val id: String,
    val label: String,
    val gainsDb: List<Int>, // 5 bands: 60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz
)

object VesperPresets {
    val creatorName = "Your Name Here"
    val creatorRole = "Creator & Builder of Vesper"
    val creatorBio =
        "Built with love for music, motion, and liquid glass craft. Send your details anytime and this card will display your story and links."

    val eqPresets = listOf(
        EqPreset("flat", "Flat", listOf(0, 0, 0, 0, 0)),
        EqPreset("bass", "Bass Boost", listOf(7, 4, 0, 1, 2)),
        EqPreset("vocal", "Vocal", listOf(-2, 1, 5, 4, 1)),
        EqPreset("night", "Late Night", listOf(4, 2, 0, -2, -3)),
        EqPreset("hall", "Concert", listOf(5, 2, -1, 3, 5)),
        EqPreset("electronic", "Electronic", listOf(6, 3, 0, 4, 6)),
    )
}
