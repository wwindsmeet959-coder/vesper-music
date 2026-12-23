package com.vesper.music.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.io.File
import java.security.MessageDigest
import java.net.URLEncoder
import java.net.URL

/** LRCLIB synced lyrics client with exact lookup + search fallback. */
class LyricsClient(private val context: Context? = null) {
    private val lineRe = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]""")
    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    suspend fun fetchLyrics(track: VesperTrack): LyricsResult {
        val cacheFile = context?.cacheDir?.let { File(it, "lyrics/${track.id.cacheKey()}.json") }
        val cached = cacheFile?.takeIf { it.isFile }?.let { file -> withContext(Dispatchers.IO) {
            runCatching {
                val obj = JSONObject(file.readText())
                val lines = obj.optJSONArray("lines")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { LyricLine(it.optDouble("time").toFloat(), it.optString("text")) } }
                }.orEmpty()
                LyricsResult(obj.optBoolean("found"), obj.optBoolean("synced"), lines, obj.optString("plain").takeIf { it.isNotBlank() })
            }.getOrNull()
        } }
        if (cached != null) return cached
        return fetchRemote(track).also { result ->
            if (cacheFile != null && result.found) withContext(Dispatchers.IO) {
                runCatching {
                    cacheFile.parentFile?.mkdirs()
                    cacheFile.writeText(JSONObject().apply {
                        put("found", result.found)
                        put("synced", result.synced)
                        put("plain", result.plain ?: "")
                        put("lines", JSONArray().apply { result.lines.forEach { line -> put(JSONObject().put("time", line.timeSec).put("text", line.text)) } })
                    }.toString())
                }
            }
        }
    }

    private suspend fun fetchRemote(track: VesperTrack): LyricsResult = withContext(Dispatchers.IO) {
        if (track.source == TrackSource.OFFLINE) return@withContext LyricsResult()
        val cleanTitle = track.title.replace(Regex("""\([^)]*\)|\[[^\]]*]"""), "").trim().ifBlank { track.title }
        val primaryArtist = track.artist.split(Regex(""",|&|\bfeat\.?\b|\bft\.?\b""", RegexOption.IGNORE_CASE))
            .firstOrNull()?.trim().orEmpty().ifBlank { track.artist }

        // 1) Exact match
        val exactParams = buildString {
            append("track_name=").append(enc(cleanTitle))
            append("&artist_name=").append(enc(primaryArtist))
            if (track.album.isNotBlank()) append("&album_name=").append(enc(track.album))
            if (track.durationSec != null && track.durationSec > 0) append("&duration=").append(track.durationSec)
        }
        httpGet("https://lrclib.net/api/get?$exactParams")?.let { body ->
            runCatching {
                val obj = JSONObject(body)
                val synced = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
                val plain = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
                if (synced != null || plain != null) {
                    return@withContext LyricsResult(
                        found = true,
                        synced = synced != null,
                        lines = synced?.let { parseLrc(it) } ?: emptyList(),
                        plain = plain,
                    )
                }
            }
        }

        // 2) Search fallback
        val q = "$cleanTitle $primaryArtist".trim()
        httpGet("https://lrclib.net/api/search?q=${enc(q)}")?.let { body ->
            runCatching {
                val arr = JSONArray(body)
                var plainPick: String? = null
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val synced = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
                    if (synced != null) {
                        return@withContext LyricsResult(
                            found = true,
                            synced = true,
                            lines = parseLrc(synced),
                            plain = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" },
                        )
                    }
                    if (plainPick == null) {
                        plainPick = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
                    }
                }
                if (plainPick != null) {
                    return@withContext LyricsResult(found = true, synced = false, plain = plainPick)
                }
            }
        }

        LyricsResult()
    }

    private fun String.cacheKey(): String = MessageDigest.getInstance("SHA-256")
        .digest(toByteArray()).joinToString("") { "%02x".format(it) }

    private fun parseLrc(lrc: String): List<LyricLine> {
        val out = mutableListOf<LyricLine>()
        for (raw in lrc.lineSequence()) {
            val text = raw.replace(lineRe, "").trim()
            if (text.isEmpty()) continue
            for (m in lineRe.findAll(raw)) {
                val min = m.groupValues[1].toIntOrNull() ?: continue
                val sec = m.groupValues[2].toIntOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val frac = if (fracRaw.isNotEmpty()) fracRaw.padEnd(3, '0').take(3).toFloat() / 1000f else 0f
                out.add(LyricLine(min * 60f + sec + frac, text))
            }
        }
        return out.sortedBy { it.timeSec }
    }

    private fun httpGet(url: String): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "VesperMusic/1.0")
        }
        try {
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
