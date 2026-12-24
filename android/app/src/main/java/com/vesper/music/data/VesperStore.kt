package com.vesper.music.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class VesperPersistedState(
    val userName: String = "Vesper Listener",
    val quality: String = "auto",
    val streakCount: Int = 1,
    val streakLastDate: String = LocalDate.now().toString(),
    val totalPlays: Int = 0,
    val totalSeconds: Long = 0L,
    val recent: List<VesperTrack> = emptyList(),
    val likes: List<VesperTrack> = emptyList(),
    val offlineTracks: List<VesperTrack> = emptyList(),
    val playlists: List<VesperPlaylist> = emptyList(),
    val playCounts: Map<String, Pair<Int, VesperTrack>> = emptyMap(),
    val artistStats: Map<String, ArtistStat> = emptyMap(),
    val dailyActivity: Map<String, Long> = emptyMap(),
    val lyricsStyle: String = "VERSE",
    val showLyricsInNotification: Boolean = true,
    val reduceMotion: Boolean = false,
    val dynamicArtworkTheme: Boolean = true,
    val themeTransition: String = "smooth",
    val themeAtmosphere: String = "balanced",
    val glassIntensity: String = "balanced",
    val eqPresetId: String = "flat",
    val eqGainsDb: List<Int> = listOf(0, 0, 0, 0, 0),
    val historyEnabled: Boolean = true,
    val recentSearches: List<String> = emptyList(),
    val lastQueue: List<VesperTrack> = emptyList(),
    val lastQueueIndex: Int = -1,
    val lastPositionMs: Long = 0L,
    val lyricsOffsetMs: Long = 0L,
    val autoUpdateDelayMinutes: Int = 0,
    val hasSeenIntro: Boolean = false,
    val pendingInstallVersionCode: Int = 0,
    val pendingInstallVersionName: String = "",
    val pendingInstallNotes: String = "",
    val lastLaunchedVersionCode: Int = 0,
)

/** Local JSON persistence backed by SharedPreferences. */
class VesperStore(context: Context) {
    private val prefs = context.getSharedPreferences("vesper_store_v1", Context.MODE_PRIVATE)

    fun load(): VesperPersistedState {
        val raw = prefs.getString("state", null) ?: return VesperPersistedState()
        return runCatching {
            val o = JSONObject(raw)
            fun currentAudio(list: List<VesperTrack>) = list.filter { it.source != TrackSource.AUDIUS }
            val recent = currentAudio(o.optJSONArray("recent").toTrackList())
            val likes = currentAudio(o.optJSONArray("likes").toTrackList())
            val offline = currentAudio(o.optJSONArray("offlineTracks").toTrackList())
            val playlists = buildList {
                val arr = o.optJSONArray("playlists") ?: return@buildList
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    val tracks = currentAudio(p.optJSONArray("tracks").toTrackList())
                    add(
                        VesperPlaylist(
                            id = p.optString("id"),
                            title = p.optString("title"),
                            subtitle = "${tracks.size} tracks",
                            mood = "CUSTOM",
                            colorStart = 0xFF1E3A8A,
                            colorEnd = 0xFF4C1D95,
                            tracks = tracks,
                            isCustom = true,
                        )
                    )
                }
            }
            val counts = buildMap {
                val obj = o.optJSONObject("playCounts") ?: return@buildMap
                obj.keys().forEach { k ->
                    val entry = obj.optJSONObject(k) ?: return@forEach
                    val t = entry.optJSONObject("track")?.toTrack() ?: return@forEach
                    if (t.source != TrackSource.AUDIUS) put(k, entry.optInt("count", 1) to t)
                }
            }
            val artists = buildMap {
                val obj = o.optJSONObject("artistStats") ?: return@buildMap
                obj.keys().forEach { k ->
                    val entry = obj.optJSONObject(k) ?: return@forEach
                    put(k, ArtistStat(k, entry.optInt("count", 1), entry.optString("image").ifBlank { null }))
                }
            }
            val daily = buildMap {
                val obj = o.optJSONObject("dailyActivity") ?: return@buildMap
                obj.keys().forEach { k -> put(k, obj.optLong(k, 0L)) }
            }
            VesperPersistedState(
                userName = o.optString("userName", "Vesper Listener").ifBlank { "Vesper Listener" },
                quality = o.optString("quality", "auto").ifBlank { "auto" },
                streakCount = o.optInt("streakCount", 1).coerceAtLeast(1),
                streakLastDate = o.optString("streakLastDate", LocalDate.now().toString()),
                totalPlays = o.optInt("totalPlays", 0),
                totalSeconds = o.optLong("totalSeconds", 0L),
                recent = recent,
                likes = likes,
                offlineTracks = offline,
                playlists = playlists,
                playCounts = counts,
                artistStats = artists,
                dailyActivity = daily,
                lyricsStyle = o.optString("lyricsStyle", "VERSE"),
                showLyricsInNotification = o.optBoolean("showLyricsInNotification", true),
                reduceMotion = o.optBoolean("reduceMotion", false),
                dynamicArtworkTheme = o.optBoolean("dynamicArtworkTheme", true),
                themeTransition = o.optString("themeTransition", "smooth").takeIf { it in setOf("smooth", "fast", "instant") } ?: "smooth",
                themeAtmosphere = o.optString("themeAtmosphere", "balanced").takeIf { it in setOf("minimal", "balanced", "immersive") } ?: "balanced",
                glassIntensity = o.optString("glassIntensity", "balanced").takeIf { it in setOf("low", "balanced", "high") } ?: "balanced",
                eqPresetId = o.optString("eqPresetId", "flat").ifBlank { "flat" },
                eqGainsDb = o.optJSONArray("eqGainsDb")?.let { arr ->
                    (0 until 5).map { i -> arr.optInt(i, 0).coerceIn(-12, 12) }
                } ?: listOf(0, 0, 0, 0, 0),
                historyEnabled = o.optBoolean("historyEnabled", true),
                recentSearches = (o.optJSONArray("recentSearches")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } } ?: emptyList()).take(10),
                lastQueue = currentAudio(o.optJSONArray("lastQueue").toTrackList()),
                lastQueueIndex = o.optInt("lastQueueIndex", -1),
                lastPositionMs = o.optLong("lastPositionMs", 0L).coerceAtLeast(0L),
                lyricsOffsetMs = o.optLong("lyricsOffsetMs", 0L).coerceIn(-10_000L, 10_000L),
                autoUpdateDelayMinutes = o.optInt("autoUpdateDelayMinutes", 0).coerceIn(0, 30),
                hasSeenIntro = o.optBoolean("hasSeenIntro", false),
                pendingInstallVersionCode = o.optInt("pendingInstallVersionCode", 0).coerceAtLeast(0),
                pendingInstallVersionName = o.optString("pendingInstallVersionName", ""),
                pendingInstallNotes = o.optString("pendingInstallNotes", "").take(3_000),
                lastLaunchedVersionCode = o.optInt("lastLaunchedVersionCode", 0).coerceAtLeast(0),
            )
        }.getOrDefault(VesperPersistedState())
    }

    fun save(state: VesperPersistedState) {
        val o = JSONObject().apply {
            put("userName", state.userName)
            put("quality", state.quality)
            put("streakCount", state.streakCount)
            put("streakLastDate", state.streakLastDate)
            put("totalPlays", state.totalPlays)
            put("totalSeconds", state.totalSeconds)
            put("lyricsStyle", state.lyricsStyle)
            put("showLyricsInNotification", state.showLyricsInNotification)
            put("reduceMotion", state.reduceMotion)
            put("dynamicArtworkTheme", state.dynamicArtworkTheme)
            put("themeTransition", state.themeTransition)
            put("themeAtmosphere", state.themeAtmosphere)
            put("glassIntensity", state.glassIntensity)
            put("eqPresetId", state.eqPresetId)
            put("eqGainsDb", JSONArray(state.eqGainsDb.take(5)))
            put("historyEnabled", state.historyEnabled)
            put("recentSearches", JSONArray(state.recentSearches.take(10)))
            put("lastQueue", state.lastQueue.take(100).toJsonArray())
            put("lastQueueIndex", state.lastQueueIndex)
            put("lastPositionMs", state.lastPositionMs)
            put("lyricsOffsetMs", state.lyricsOffsetMs)
            put("autoUpdateDelayMinutes", state.autoUpdateDelayMinutes)
            put("hasSeenIntro", state.hasSeenIntro)
            put("pendingInstallVersionCode", state.pendingInstallVersionCode)
            put("pendingInstallVersionName", state.pendingInstallVersionName)
            put("pendingInstallNotes", state.pendingInstallNotes.take(3_000))
            put("lastLaunchedVersionCode", state.lastLaunchedVersionCode)
            put("recent", state.recent.take(24).toJsonArray())
            put("likes", state.likes.toJsonArray())
            put("offlineTracks", state.offlineTracks.toJsonArray())
            put("playlists", JSONArray().apply {
                state.playlists.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("title", p.title)
                        put("tracks", p.tracks.toJsonArray())
                    })
                }
            })
            put("playCounts", JSONObject().apply {
                state.playCounts.forEach { (k, pair) ->
                    put(k, JSONObject().apply {
                        put("count", pair.first)
                        put("track", pair.second.toJson())
                    })
                }
            })
            put("artistStats", JSONObject().apply {
                state.artistStats.forEach { (k, stat) ->
                    put(k, JSONObject().apply {
                        put("count", stat.count)
                        put("image", stat.imageUrl ?: "")
                    })
                }
            })
            put("dailyActivity", JSONObject().apply {
                state.dailyActivity.forEach { (k, v) -> put(k, v) }
            })
        }
        prefs.edit().putString("state", o.toString()).apply()
    }

    fun exportPlaylists(state: VesperPersistedState): String = JSONObject().apply {
        put("format", "vesper-playlists-v1")
        put("playlists", JSONArray().apply {
            state.playlists.forEach { playlist ->
                put(JSONObject().put("id", playlist.id).put("title", playlist.title).put("tracks", playlist.tracks.toJsonArray()))
            }
        })
    }.toString(2)

    fun importPlaylists(json: String): List<VesperPlaylist> {
        val root = JSONObject(json)
        require(root.optString("format") == "vesper-playlists-v1") { "Unsupported playlist file" }
        val items = root.optJSONArray("playlists") ?: JSONArray()
        return buildList {
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val title = item.optString("title").trim()
                if (title.isBlank()) continue
                val tracks = item.optJSONArray("tracks").toTrackList()
                add(VesperPlaylist(
                    id = "import-${System.currentTimeMillis()}-$i",
                    title = title,
                    subtitle = "${tracks.size} tracks",
                    mood = "CUSTOM",
                    colorStart = 0xFF1E3A8A,
                    colorEnd = 0xFF4C1D95,
                    tracks = tracks,
                    isCustom = true,
                ))
            }
        }
    }

    private fun VesperTrack.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("album", album)
        put("durationSec", durationSec ?: 0)
        put("imageUrl", imageUrl ?: "")
        put("supports320", supports320)
        put("source", source.name)
        put("streamUrl", streamUrl ?: "")
        put("localUri", localUri ?: "")
        put("mediaKind", mediaKind.name)
    }

    private fun JSONObject.toTrack(): VesperTrack = VesperTrack(
        id = optString("id"),
        title = optString("title"),
        artist = optString("artist"),
        album = optString("album"),
        durationSec = optInt("durationSec", 0).takeIf { it > 0 },
        imageUrl = optString("imageUrl").ifBlank { null },
        supports320 = optBoolean("supports320", false),
        source = runCatching { TrackSource.valueOf(optString("source")) }.getOrDefault(TrackSource.JIOSAAVN),
        streamUrl = optString("streamUrl").ifBlank { null },
        localUri = optString("localUri").ifBlank { null },
        mediaKind = runCatching { MediaKind.valueOf(optString("mediaKind")) }.getOrDefault(MediaKind.AUDIO),
    )

    private fun List<VesperTrack>.toJsonArray(): JSONArray = JSONArray().apply {
        forEach { put(it.toJson()) }
    }

    private fun JSONArray?.toTrackList(): List<VesperTrack> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) optJSONObject(i)?.toTrack()?.let(::add)
        }
    }
}
