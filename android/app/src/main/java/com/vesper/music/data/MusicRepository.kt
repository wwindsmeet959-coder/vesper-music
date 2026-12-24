package com.vesper.music.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.text.Normalizer

/** Audio-only provider registry combining JioSaavn, Audius, and the YMusic audio source. */
class MusicRepository(
    val jioSaavn: JioSaavnClient = JioSaavnClient(),
    val audius: AudiusClient = AudiusClient(),
    val youtube: YouTubeClient = YouTubeClient(),
    val lyrics: LyricsClient = LyricsClient(),
) {
    private val musicProviders: List<MusicSourceProvider> = listOf(
        JioSaavnMusicProvider(jioSaavn),
        AudiusMusicProvider(audius),
        YMusicAudioProvider(youtube),
    )

    /** Future video integrations are intentionally kept outside this music provider list. */
    val videoProviderSlots: List<VideoSourceProvider> get() = FutureVideoSourceSlot.providers

    private fun norm(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKD)
        .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
        .lowercase()
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()

    private fun coreTitle(s: String): String =
        norm(s.replace(Regex("""\([^)]*\)|\[[^]]*]"""), " ").split(" - ").firstOrNull().orEmpty())

    private val specialAudio = Regex("\\b(instrumental|karaoke|backing track|no vocals?|only[\\s-]*vocals?|vocals?[\\s-]*only|a cappella|acapella)\\b", RegexOption.IGNORE_CASE)

    /** Keep special vocal-free/solo-vocal edits out of normal song discovery. */
    private fun filterAudioIntent(query: String, tracks: List<VesperTrack>): List<VesperTrack> {
        val wantsInstrumental = Regex("instrumental|karaoke|backing track|no vocals?", RegexOption.IGNORE_CASE).containsMatchIn(query)
        val wantsVocalOnly = Regex("only[\\s-]*vocals?|vocals?[\\s-]*only|a cappella|acapella", RegexOption.IGNORE_CASE).containsMatchIn(query)
        return tracks.filter { track ->
            val label = "${track.title} ${track.album}"
            if (!specialAudio.containsMatchIn(label)) true
            else (wantsInstrumental && Regex("instrumental|karaoke|backing track|no vocals?", RegexOption.IGNORE_CASE).containsMatchIn(label)) ||
                (wantsVocalOnly && Regex("only[\\s-]*vocals?|vocals?[\\s-]*only|a cappella|acapella", RegexOption.IGNORE_CASE).containsMatchIn(label))
        }
    }

    // Lists are priority order: earlier sources win duplicates, later ones fill the gaps
    // (a song missing from one platform still shows from another).
    private fun mergeDynamic(lists: List<List<VesperTrack>>, maxTotal: Int = 32): List<VesperTrack> {
        val out = mutableListOf<VesperTrack>()
        val seen = HashSet<String>()
        fun push(t: VesperTrack) {
            if (out.size >= maxTotal) return
            if (specialAudio.containsMatchIn("${t.title} ${t.album}")) return
            // YMusic rows carry the channel as "artist", so title+artist dedupe misses the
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

    /** Keep cross-provider search visible and balanced instead of letting JioSaavn fill the cap. */
    private fun mergeSearchResults(lists: List<List<VesperTrack>>, maxTotal: Int): List<VesperTrack> {
        val out = mutableListOf<VesperTrack>()
        val seenByProvider = HashSet<String>()
        var index = 0
        while (out.size < maxTotal && lists.any { index < it.size }) {
            for (list in lists) {
                val track = list.getOrNull(index) ?: continue
                val title = norm(track.title)
                val artist = norm(track.artist)
                val key = "${track.source}:$title::$artist"
                if (title.isNotBlank() && seenByProvider.add(key)) out.add(track)
                if (out.size >= maxTotal) break
            }
            index++
        }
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
        val latestDef = async { runCatching { filterAudioIntent("latest hindi songs", jioSaavn.searchSongs("latest hindi songs 2025 2026", 14).map { it.toVesper() }) }.getOrDefault(emptyList()) }
        val trendDef = async { runCatching { filterAudioIntent("top trending songs", jioSaavn.searchSongs("top trending songs india", 14).map { it.toVesper() }) }.getOrDefault(emptyList()) }
        val globalDef = async { runCatching { filterAudioIntent("english pop hits", jioSaavn.searchSongs("english pop hits", 12).map { it.toVesper() }) }.getOrDefault(emptyList()) }
        val chillDef = async { runCatching { filterAudioIntent("late night chill vibes", jioSaavn.searchSongs("late night lofi chill vibes", 12).map { it.toVesper() }) }.getOrDefault(emptyList()) }
        val punjabiDef = async { runCatching { filterAudioIntent("punjabi hits", jioSaavn.searchSongs("ap dhillon karan aujla diljit", 12).map { it.toVesper() }) }.getOrDefault(emptyList()) }
        val arijitDef = async { runCatching { filterAudioIntent("arijit singh songs", jioSaavn.searchSongs("arijit singh best songs", 12).map { it.toVesper() }) }.getOrDefault(emptyList()) }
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
        val perSourceLimit = (limit * 0.65f).toInt().coerceIn(10, 18)
        val responses = musicProviders.map { provider ->
            async {
                runCatching { provider.search(query, if (provider.source == TrackSource.JIOSAAVN) limit else perSourceLimit) }
                    .getOrDefault(emptyList())
                    .filter { it.mediaKind == MediaKind.AUDIO }
                    .let { filterAudioIntent(query, it) }
            }
        }.awaitAll()
        // Dynamic audio-only union. Providers fill gaps according to their registry order.
        val merged = mergeSearchResults(responses, maxTotal = limit.coerceAtLeast(28))
        SearchResponse(
            results = merged,
            jioCount = merged.count { it.source == TrackSource.JIOSAAVN },
            audiusCount = merged.count { it.source == TrackSource.AUDIUS },
            youtubeCount = merged.count { it.source == TrackSource.YOUTUBE },
        )
    }

    suspend fun resolveStreamUrl(track: VesperTrack, qualityPref: String): Pair<String, String>? {
        if (track.mediaKind != MediaKind.AUDIO) return null
        if (track.source == TrackSource.OFFLINE) return track.localUri?.let { it to "Offline" }
        return musicProviders.firstOrNull { it.source == track.source }?.resolve(track, qualityPref)
    }

    /**
     * Same song on another platform: Audius first (existing behaviour for JioSaavn failures),
     * then YMusic Audio, then JioSaavn — whichever the failed track isn't already on. Used when a
     * stream can't be resolved or playback errors, so one platform missing/breaking a song
     * doesn't stop it playing.
     */
    suspend fun findFallback(track: VesperTrack): VesperTrack? {
        if (track.source == TrackSource.OFFLINE) return null
        val query = "${track.title} ${track.artist}"
        val titleWords = norm(track.title).split(' ').filter { it.length > 2 }.toSet()
        fun bestOf(candidates: List<VesperTrack>): VesperTrack? =
            candidates.maxByOrNull { candidate ->
                val candidateWords = norm(candidate.title).split(' ').toSet()
                (titleWords intersect candidateWords).size
            }?.takeIf { candidate ->
                val candidateWords = norm(candidate.title).split(' ').toSet()
                titleWords.isNotEmpty() && (titleWords intersect candidateWords).size >= minOf(2, titleWords.size)
            }
        for (provider in musicProviders.filter { it.source != track.source }) {
            val candidates = runCatching { provider.search(query, 8) }.getOrDefault(emptyList())
                .filter { it.mediaKind == MediaKind.AUDIO }
            bestOf(candidates)?.let { return it }
        }
        return null
    }
}
