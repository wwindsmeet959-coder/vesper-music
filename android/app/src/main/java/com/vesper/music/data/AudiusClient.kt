package com.vesper.music.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Zero-dependency Audius Public API client.
 * Dynamically discovers a healthy host from api.audius.co and provides
 * search, weekly trending, and direct stream URLs.
 */
class AudiusClient {
    companion object {
        private const val APP_NAME = "vesper_music"
        private const val DEFAULT_HOST = "https://discoveryprovider.audius.co"
        private const val HOST_TTL_MS = 30 * 60_000L
    }

    @Volatile
    private var cachedHost: String = DEFAULT_HOST
    @Volatile
    private var hostFetchedAt: Long = 0L

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private suspend fun getHost(): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (now - hostFetchedAt < HOST_TTL_MS && cachedHost.isNotBlank()) return@withContext cachedHost
        runCatching {
            val text = httpGet("https://api.audius.co", 5_000) ?: return@runCatching
            val arr = JSONObject(text).optJSONArray("data") ?: return@runCatching
            for (i in 0 until arr.length()) {
                val u = arr.optString(i)
                if (u.startsWith("https://")) {
                    cachedHost = u.trimEnd('/')
                    hostFetchedAt = now
                    break
                }
            }
        }
        cachedHost
    }

    suspend fun searchTracks(query: String, limit: Int = 18): List<VesperTrack> = withContext(Dispatchers.IO) {
        val host = getHost()
        val url = "$host/v1/tracks/search?query=${enc(query)}&app_name=$APP_NAME&limit=$limit"
        parseTrackList(httpGet(url, 8_000), host)
    }

    suspend fun getTrending(limit: Int = 12): List<VesperTrack> = withContext(Dispatchers.IO) {
        val host = getHost()
        val url = "$host/v1/tracks/trending?app_name=$APP_NAME&time=week&limit=$limit"
        parseTrackList(httpGet(url, 8_000), host)
    }

    suspend fun getStreamUrl(trackId: String): String {
        val rawId = trackId.removePrefix("audius:")
        val host = getHost()
        return "$host/v1/tracks/${enc(rawId)}/stream?app_name=$APP_NAME"
    }

    private fun parseTrackList(body: String?, host: String): List<VesperTrack> {
        if (body.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val id = item.optString("id").ifBlank { continue }
                    val user = item.optJSONObject("user")
                    val artwork = item.optJSONObject("artwork")
                    val img = artwork?.optString("480x480")?.ifBlank { null }
                        ?: artwork?.optString("1000x1000")?.ifBlank { null }
                        ?: artwork?.optString("150x150")?.ifBlank { null }
                    add(
                        VesperTrack(
                            id = "audius:$id",
                            title = item.optString("title").ifBlank { "Untitled" }.trim(),
                            artist = user?.optString("name")?.ifBlank { null }
                                ?: user?.optString("handle")?.ifBlank { null }
                                ?: "Audius Artist",
                            album = item.optString("genre").ifBlank { "Audius" },
                            durationSec = item.optInt("duration", 0).takeIf { it > 0 },
                            imageUrl = img,
                            supports320 = false,
                            source = TrackSource.AUDIUS,
                            streamUrl = "$host/v1/tracks/${enc(id)}/stream?app_name=$APP_NAME",
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun httpGet(url: String, timeoutMs: Int): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "VesperMusic/1.0")
        }
        try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
