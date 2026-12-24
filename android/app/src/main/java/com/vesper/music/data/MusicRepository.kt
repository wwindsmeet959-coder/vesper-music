package com.vesper.music.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.text.Normalizer

/** Triple-source dynamic music repository combining JioSaavn + Audius + YouTube + LRCLIB. */
class MusicRepository(
    val jioSaavn: JioSaavnClient = JioSaavnClient(),
    val audius: AudiusClient = AudiusClient(),
    val youtube: YouTubeClient = YouTubeClient(),
    val lyrics: LyricsClient = LyricsClient(),
) {
    private fun norm(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKD)
        .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
        .lowercase()
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()

    private fun coreTitle(s: String): String =
        norm(s.replace(Regex("""\([^)]*\)|\[[^]]*]"""), " ").split(" - ").firstOrNull().orEmpty())

    // Lists are priority order: earlier sources win duplicates, later ones fill the gaps
    // (a song missing from one platform still shows from another).
    private fun mergeDynamic(lists: List<List<VesperTrack>>, maxTotal: Int = 32): List<VesperTrack> {
        val out = mutableListOf<VesperTrack>()
        val seen = HashSet<String>()
        fun push(t: VesperTrack) {
            if (out.size >= maxTotal) return
            // YouTube rows carry the channel as "artist", so title+artist dedupe misses the
            // same song already found on JioSaavn/Audius. Dedupe those by core title + duration.
            if (t.source == TrackSource.YOUTUBE) {
                val tCore = coreTitle(t.title)
                val tDur = t.durationSec
                val dup = out.any { e ->
                    val eCore = coreTitle(e.title)
                    val eDur = e.durationSec
                    eCore.isNotEmpty() && eCore == tCore &&
                        (eDur == null || tDur == null || kotlin.math.abs(eDur - tDur) <= 20)
                }
                if (dup) return
            }
            val primary = t.artist.split(Regex(""",|&|\bfeat\.?\b|\bft\.?\b""", RegexOption.IGNORE_CASE)).firstOrNull().orEmpty()
            val key = "${norm(t.title)}::${norm(primary)}"
            if (!seen.add(t.id) || (key != "::" && !seen.add(key))) return
            out.add(t)
        }
        lists.forEach { list -> list.forEach(::push) }
        return out
    }

    private fun JioSaavnTrack.toVesper(): VesperTrack = VesperTrack(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationSec = durationSec,
        imageUrl = imageUrl,
        supports320 = supports320,
        source = TrackSource.JIOSAAVN,
    )

    suspend fun loadHomeFeed(): HomeFeed = coroutineScope {
        val latestDef = async { runCatching { jioSaavn.searchSongs("latest hindi songs 2025 2026", 14).map { it.toVesper() } }.getOrDefault(emptyList()) }
        val trendDef = async { runCatching { jioSaavn.searchSongs("top trending songs india", 14).map { it.toVesper() } }.getOrDefault(emptyList()) }
        val globalDef = async { runCatching { jioSaavn.searchSongs("english pop hits", 12).map { it.toVesper() } }.getOrDefault(emptyList()) }
        val chillDef = async { runCatching { jioSaavn.searchSongs("late night lofi chill vibes", 12).map { it.toVesper() } }.getOrDefault(emptyList()) }
        val punjabiDef = async { runCatching { jioSaavn.searchSongs("ap dhillon karan aujla diljit", 12).map { it.toVesper() } }.getOrDefault(emptyList()) }
        val arijitDef = async { runCatching { jioSaavn.searchSongs("arijit singh best songs", 12).map { it.toVesper() } }.getOrDefault(emptyList()) }
        val audiusDef = async { runCatching { audius.getTrending(12) }.getOrDefault(emptyList()) }

        val latest = latestDef.await().distinctBy { it.id }.take(12)
        val trending = trendDef.await().distinctBy { it.id }
        val global = globalDef.await().distinctBy { it.id }
        val chill = chillDef.await().distinctBy { it.id }.take(10)
        val punjabi = punjabiDef.await().distinctBy { it.id }.take(10)
        val arijit = arijitDef.await().distinctBy { it.id }.take(10)
        val audiusTrend = audiusDef.await()

        val playlists = listOf(
            VesperPlaylist(
                id = "pl-midnight-glass",
                title = "Midnight Glass",
                subtitle = "Velvet beats & late-night echoes",
                mood = "CHILL",
                colorStart = 0xFF2B1D5E,
                colorEnd = 0xFF5B2C82,
                tracks = chill,
            ),
            VesperPlaylist(
                id = "pl-audius-wave",
                title = "Audius Underground",
                subtitle = "Fresh indie, phonk & global drops",
                mood = "AUDIUS",
                colorStart = 0xFF4C1D95,
                colorEnd = 0xFF7E22CE,
                tracks = audiusTrend,
            ),
            VesperPlaylist(
                id = "pl-arijit-gold",
                title = "Arijit After Hours",
                subtitle = "Timeless vocals & soul melodies",
                mood = "ROMANCE",
                colorStart = 0xFF7F1D44,
                colorEnd = 0xFFB84A62,
                tracks = arijit,
            ),
            VesperPlaylist(
                id = "pl-punjabi-pulse",
                title = "Punjabi Pulse",
                subtitle = "Bass-forward anthems & fresh heat",
                mood = "ENERGY",
                colorStart = 0xFF134E5E,
                colorEnd = 0xFF2B7A78,
                tracks = punjabi,
            ),
            VesperPlaylist(
                id = "pl-global-prism",
                title = "Global Prism",
                subtitle = "Pop, R&B & worldwide charts",
                mood = "GLOBAL",
                colorStart = 0xFF1D3557,
                colorEnd = 0xFF457B9D,
                tracks = mergeDynamic(listOf(global, audiusTrend), 12),
            ),
        )

        HomeFeed(
            latest = latest,
            trending = mergeDynamic(listOf(trending, audiusTrend.take(4)), 14),
            global = mergeDynamic(listOf(global, audiusTrend.take(8)), 14),
            chill = chill,
            playlists = playlists,
            audiusOnline = audiusTrend.isNotEmpty(),
        )
    }

    suspend fun search(query: String, limit: Int = 24): SearchResponse = coroutineScope {
        val jioDef = async { runCatching { jioSaavn.searchSongs(query, limit).map { it.toVesper() } }.getOrDefault(emptyList()) }
        val audDef = async { runCatching { audius.searchTracks(query, (limit * 0.65f).toInt().coerceIn(10, 18)) }.getOrDefault(emptyList()) }
        val ytDef = async { runCatching { youtube.searchTracks(query, (limit * 0.65f).toInt().coerceIn(10, 18)) }.getOrDefault(emptyList()) }
        // Dynamic union, priority JioSaavn -> Audius -> YouTube.
        val merged = mergeDynamic(
            listOf(jioDef.await(), audDef.await(), ytDef.await()),
            maxTotal = limit.coerceAtLeast(28),
        )
        SearchResponse(
            results = merged,
            jioCount = merged.count { it.source == TrackSource.JIOSAAVN },
            audiusCount = merged.count { it.source == TrackSource.AUDIUS },
            youtubeCount = merged.count { it.source == TrackSource.YOUTUBE },
        )
    }

    suspend fun resolveStreamUrl(track: VesperTrack, qualityPref: String): Pair<String, String>? {
        return when (track.source) {
            TrackSource.OFFLINE -> track.localUri?.let { it to "Offline" }
            TrackSource.AUDIUS -> {
                val url = track.streamUrl ?: audius.getStreamUrl(track.id)
                url to "Unavailable"
            }
            TrackSource.YOUTUBE -> {
                val (url, kbps) = youtube.resolveStreamUrl(track.id) ?: return null
                url to (kbps?.let { "$it kbps" } ?: "Unavailable")
            }
            TrackSource.JIOSAAVN -> {
                val q = when (qualityPref) {
                    "320" -> JioSaavnClient.Quality.KBPS_320
                    "160" -> JioSaavnClient.Quality.KBPS_160
                    "96" -> JioSaavnClient.Quality.KBPS_96
                    else -> JioSaavnClient.Quality.AUTO
                }
                val stream = jioSaavn.resolveById(track.id, q) ?: return null
                stream.url to (stream.bitrateKbps?.let { "$it kbps" } ?: "Unavailable")
            }
        }
    }

    /**
     * Same song on another platform: Audius first (existing behaviour for JioSaavn failures),
     * then YouTube, then JioSaavn — whichever the failed track isn't already on. Used when a
     * stream can't be resolved or playback errors, so one platform missing/breaking a song
     * doesn't stop it playing.
     */
    suspend fun findFallback(track: VesperTrack): VesperTrack? {
        if (track.source == TrackSource.OFFLINE) return null
        val query = "${track.title} ${track.artist}"
        val bySource: List<suspend () -> List<VesperTrack>> = listOf(
            { if (track.source == TrackSource.AUDIUS) emptyList() else runCatching { audius.searchTracks(query, 8) }.getOrDefault(emptyList()) },
            { if (track.source == TrackSource.YOUTUBE) emptyList() else runCatching { youtube.searchTracks(query, 8) }.getOrDefault(emptyList()) },
            {
                if (track.source == TrackSource.JIOSAAVN) emptyList()
                else runCatching { jioSaavn.searchSongs(query, 8).map { it.toVesper() } }.getOrDefault(emptyList())
            },
        )
        val titleWords = norm(track.title).split(' ').filter { it.length > 2 }.toSet()
        fun bestOf(candidates: List<VesperTrack>): VesperTrack? =
            candidates.maxByOrNull { candidate ->
                val candidateWords = norm(candidate.title).split(' ').toSet()
                (titleWords intersect candidateWords).size
            }?.takeIf { candidate ->
                val candidateWords = norm(candidate.title).split(' ').toSet()
                titleWords.isNotEmpty() && (titleWords intersect candidateWords).size >= minOf(2, titleWords.size)
            }
        for (candidatesOf in bySource) {
            bestOf(candidatesOf())?.let { return it }
        }
        return null
    }
}
