package com.vesper.music.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * YMusic audio-only (YouTube InnerTube) third dynamic source, mirroring [AudiusClient]: search always runs in
 * parallel in [MusicRepository] and its hits fill whatever JioSaavn/Audius don't have.
 *
 * Session values (api key/clientVersion/visitorData) are scraped from youtube.com once and
 * cached, like YMusic's session bootstrap — hardcoded clientVersions go stale.
 *
 * Playback is strictly audio-only: [resolveStreamUrl] selects only audio MIME adaptive formats.
 * This direct resolver handles only responses with a direct audio URL. SABR-only results require
 * the YMusic streaming engine; callers must report that source-specific failure and must not
 * silently substitute audio from another provider. The separate [VideoSourceProvider] slot stays empty.
 */
class YouTubeClient {
    companion object {
        private const val FALLBACK_API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
        private const val ANDROID_API_KEY = "AIzaSyA8eiZmM1FaDVjRy-df2KTyQ_vz_yYM39w"
        private const val FALLBACK_CLIENT_VERSION = "2.20240726.00.00"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
        private const val SESSION_TTL_MS = 30 * 60_000L
    }

    private data class Session(val apiKey: String, val clientVersion: String, val visitorData: String)

    @Volatile
    private var cachedSession: Session? = null

    @Volatile
    private var sessionFetchedAt: Long = 0L

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private suspend fun getSession(): Session = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cachedSession?.takeIf { it.visitorData.isNotBlank() && now - sessionFetchedAt < SESSION_TTL_MS }
            ?.let { return@withContext it }
        runCatching {
            val html = httpGet("https://www.youtube.com/", 10_000, USER_AGENT) ?: return@runCatching
            fun pick(vararg patterns: String): String {
                for (p in patterns) {
                    Regex(p).find(html)?.groupValues?.getOrNull(1)?.let { if (it.isNotBlank()) return it }
                }
                return ""
            }
            val visitorData = pick(
                "\"VISITOR_DATA\"\\s*:\\s*\"([^\"]+)\"",
                "\"visitorData\"\\s*:\\s*\"([^\"]+)\"",
            )
            if (visitorData.isNotBlank()) {
                val session = Session(
                    apiKey = pick("\"INNERTUBE_API_KEY\"\\s*:\\s*\"([^\"]+)\"").ifBlank { FALLBACK_API_KEY },
                    clientVersion = pick(
                        "\"INNERTUBE_CONTEXT_CLIENT_VERSION\"\\s*:\\s*\"([^\"]+)\"",
                        "\"clientVersion\"\\s*:\\s*\"([^\"]+)\"",
                    ).ifBlank { FALLBACK_CLIENT_VERSION },
                    visitorData = visitorData,
                )
                cachedSession = session
                sessionFetchedAt = now
            }
        }
        cachedSession ?: Session(FALLBACK_API_KEY, FALLBACK_CLIENT_VERSION, "")
    }

    suspend fun searchTracks(query: String, limit: Int = 14): List<VesperTrack> = withContext(Dispatchers.IO) {
        val session = getSession()
        val body = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB")
                        .put("clientVersion", session.clientVersion)
                        .put("visitorData", session.visitorData)
                        .put("hl", "en")
                        .put("gl", "IN")
                        .put("platform", "DESKTOP"),
                ),
            )
            .put("query", query)
            .toString()
        val jsonText = httpPost(
            "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
            body,
            USER_AGENT,
            mapOf(
                "X-Goog-Api-Key" to session.apiKey,
                "X-Youtube-Client-Name" to "1",
                "X-Youtube-Client-Version" to session.clientVersion,
            ),
        ) ?: return@withContext emptyList()
        runCatching {
            val root = JSONObject(jsonText)
            val renderers = mutableListOf<JSONObject>()
            collectVideoRenderers(root, renderers)
            val seen = HashSet<String>()
            buildList {
                for (vr in renderers) {
                    val track = toTrack(vr) ?: continue
                    if (track.mediaKind != MediaKind.AUDIO) continue
                    if (!seen.add(track.id)) continue
                    add(track)
                    if (size >= limit) break
                }
            }
        }.getOrDefault(emptyList())
    }

    /** Direct audio URL + bitrate when a player response carries one; null when SABR-only. */
    suspend fun resolveStreamUrl(trackId: String): Pair<String, Int?>? = withContext(Dispatchers.IO) {
        val videoId = trackId.removePrefix("yt:")
        val session = getSession()
        data class Attempt(val apiKey: String, val ua: String, val clientNameHeader: String, val client: JSONObject)
        val attempts = listOf(
            Attempt(
                ANDROID_API_KEY,
                "com.google.android.youtube/19.29.37 (Linux; U; Android 14; en_IN; SM-G991B) gzip",
                "3",
                JSONObject()
                    .put("clientName", "ANDROID")
                    .put("clientVersion", "19.29.37")
                    .put("androidSdkVersion", 34)
                    .put("deviceMake", "Samsung")
                    .put("deviceModel", "SM-G991B")
                    .put("osName", "Android")
                    .put("osVersion", "14")
                    .put("hl", "en")
                    .put("gl", "IN"),
            ),
            Attempt(
                session.apiKey,
                USER_AGENT,
                "1",
                JSONObject()
                    .put("clientName", "WEB")
                    .put("clientVersion", session.clientVersion)
                    .put("visitorData", session.visitorData)
                    .put("hl", "en")
                    .put("gl", "IN")
                    .put("platform", "DESKTOP"),
            ),
        )
        for (attempt in attempts) {
            val body = JSONObject()
                .put("context", JSONObject().put("client", attempt.client))
                .put("videoId", videoId)
                .put(
                    "playbackContext",
                    JSONObject().put("contentPlaybackContext", JSONObject().put("vis", 0).put("splay", false)),
                )
                .put("racyCheckOk", true)
                .put("contentCheckOk", true)
                .toString()
            val text = httpPost(
                "https://www.youtube.com/youtubei/v1/player?key=${enc(attempt.apiKey)}&prettyPrint=false",
                body,
                attempt.ua,
                mapOf(
                    "X-Goog-Api-Key" to attempt.apiKey,
                    "X-Youtube-Client-Name" to attempt.clientNameHeader,
                    "X-Youtube-Client-Version" to attempt.client.optString("clientVersion"),
                ),
            ) ?: continue
            val best = runCatching {
                val formats = JSONObject(text).optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")
                    ?: return@runCatching null
                var bestUrl: String? = null
                var bestKbps: Int? = null
                var bestBitrate = -1L
                for (i in 0 until formats.length()) {
                    val f = formats.optJSONObject(i) ?: continue
                    if (!f.optString("mimeType").startsWith("audio/")) continue
                    val url = f.optString("url").ifBlank { continue }
                    val bitrate = f.optLong("bitrate", 0)
                    if (bitrate > bestBitrate) {
                        bestBitrate = bitrate
                        bestUrl = url
                        bestKbps = if (bitrate > 0) (bitrate / 1000).toInt() else null
                    }
                }
                bestUrl?.let { it to bestKbps }
            }.getOrNull()
            if (best != null) return@withContext best
        }
        null
    }

    private fun toTrack(vr: JSONObject): VesperTrack? {
        val videoId = vr.optString("videoId").ifBlank { return null }
        if (vr.optBoolean("isLiveNow")) return null
        val badges = vr.optJSONArray("badges")
        if (badges != null) {
            for (i in 0 until badges.length()) {
                val label = badges.optJSONObject(i)?.optJSONObject("metadataBadgeRenderer")
                    ?.optString("label").orEmpty()
                if (label.equals("LIVE", ignoreCase = true)) return null
            }
        }
        val durationSec = parseDuration(runsText(vr.optJSONObject("lengthText"))) ?: return null
        // Skip streams/jukeboxes/live-length dumps that pollute song search.
        if (durationSec != null && (durationSec < 30 || durationSec > 1200)) return null
        val title = runsText(vr.optJSONObject("title")).trim()
        if (title.isBlank()) return null
        return VesperTrack(
            id = "yt:$videoId",
            title = title,
            artist = runsText(vr.optJSONObject("ownerText")).trim().ifBlank { "YouTube" },
            album = "YouTube",
            durationSec = durationSec,
            imageUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
            supports320 = false,
            source = TrackSource.YOUTUBE,
            mediaKind = MediaKind.AUDIO,
        )
    }

    private fun parseDuration(text: String): Int? {
        if (text.isBlank()) return null
        val parts = text.split(":").mapNotNull { it.trim().toIntOrNull() }
        if (parts.isEmpty() || parts.size != text.split(":").size) return null
        return parts.reduce { acc, n -> acc * 60 + n }.takeIf { it > 0 }
    }

    private fun runsText(node: JSONObject?): String {
        if (node == null) return ""
        val runs = node.optJSONArray("runs")
        if (runs != null) {
            return buildString {
                for (i in 0 until runs.length()) append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }
        return node.optString("simpleText")
    }

    private fun collectVideoRenderers(node: Any?, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("videoRenderer")?.let { out.add(it) }
                val keys = node.keys()
                while (keys.hasNext()) collectVideoRenderers(node.opt(keys.next()), out)
            }
            is JSONArray -> for (i in 0 until node.length()) collectVideoRenderers(node.opt(i), out)
        }
    }

    private fun httpGet(url: String, timeoutMs: Int, userAgent: String): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Accept", "text/html")
            setRequestProperty("User-Agent", userAgent)
        }
        try {
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun httpPost(url: String, body: String, userAgent: String, headers: Map<String, String>): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 12_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Origin", "https://www.youtube.com")
            setRequestProperty("Referer", "https://www.youtube.com/")
            headers.forEach { (k, v) -> if (v.isNotBlank()) setRequestProperty(k, v) }
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
