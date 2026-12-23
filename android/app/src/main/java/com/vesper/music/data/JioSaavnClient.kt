package com.vesper.music.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * JioSaavn catalogue + stream resolver for Android, using only the platform
 * HTTP stack (HttpURLConnection) and org.json — no OkHttp/Retrofit needed.
 *
 * Talks to the same internal endpoint the JioSaavn website uses:
 *   https://www.jiosaavn.com/api.php?__call=...&_format=json&api_version=4
 * It is unofficial and can change or block clients at any time. Responses are
 * untrusted JSON and are parsed leniently; failures return null/empty instead
 * of throwing (except cancellation), so callers can fall back gracefully.
 *
 * Usage:
 *   val client = JioSaavnClient()
 *   val results = client.searchSongs("Kesariya Arijit Singh")
 *   val stream = client.resolveStream(title = "Kesariya", artist = "Arijit Singh",
 *                                      durationSec = 268, quality = JioSaavnClient.Quality.KBPS_320)
 *   stream?.let { exoPlayer.setMediaItem(MediaItem.fromUri(it.url)) } // apply it.requestHeaders
 *
 * Requires kotlinx-coroutines on the classpath (already in most Android apps).
 */
class JioSaavnClient {

    enum class Quality(val kbps: Int?) {
        AUTO(null), KBPS_320(320), KBPS_160(160), KBPS_96(96), KBPS_48(48)
    }

    companion object {
        private const val BASE_URL = "https://www.jiosaavn.com/api.php"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
        private val HEADERS = mapOf(
            "User-Agent" to USER_AGENT,
            "Accept" to "application/json",
            "Accept-Language" to "en-IN,en;q=0.9",
            "X-Requested-With" to "XMLHttpRequest",
            "Referer" to "https://www.jiosaavn.com/",
            "Origin" to "https://www.jiosaavn.com",
            "Cookie" to "explicit_content=1",
        )
        private val RENDITION = Regex("_(48|96|160|320)\\.(mp4|aac|mp3)(?=[?#]|$)", RegexOption.IGNORE_CASE)
    }

    // ------------------------------------------------------------------ API

    /** Search songs by free text. Empty list on any failure. */
    suspend fun searchSongs(query: String, limit: Int = 40): List<JioSaavnTrack> {
        if (query.isBlank()) return emptyList()
        val url = "$BASE_URL?__call=search.getResults&_format=json&_marker=0&api_version=4" +
            "&ctx=wap6dot0&q=${enc(query)}&p=1&n=$limit"
        val root = requestJson(url) ?: return emptyList()
        val results = root.optJSONArray("results")
            ?: root.optJSONObject("results")?.optJSONArray("results")
            ?: root.optJSONArray("songs")
            ?: JSONArray()
        return (0 until results.length()).mapNotNull { results.optJSONObject(it) }
            .map { toTrack(it) }.filter { it.id.isNotBlank() }
    }

    /** Full details for one song id, or null. */
    suspend fun getSong(songId: String): JioSaavnTrack? {
        val url = "$BASE_URL?__call=song.getDetails&_format=json&_marker=0&api_version=4" +
            "&ctx=android&pids=${enc(songId)}"
        val root = requestJson(url) ?: return null
        val song = root.optJSONArray("songs")?.optJSONObject(0)
            ?: root.optJSONObject("songs")?.let { songs ->
                songs.optJSONObject(songId)
                    ?: if (songs.length() == 1) songs.optJSONObject(songs.keys().next()) else null
            }
            ?: root.optJSONObject(songId)
            ?: root.takeIf { it.has("more_info") }
            ?: return null
        return toTrack(song)
    }

    /** Direct stream lookup for a known JioSaavn song id (used when user taps a hit). */
    suspend fun resolveById(songId: String, quality: Quality = Quality.AUTO): JioSaavnStream? {
        val track = getSong(songId) ?: return null
        val raw = mediaUrlOfRaw(track)
        val (url, bitrate) = selectRendition(track, raw, quality) ?: return null
        return JioSaavnStream(
            track = track,
            url = url,
            bitrateKbps = bitrate,
            requestHeaders = REQUEST_HEADERS,
        )
    }

    /**
     * Best confident match for a known recording, then its playable stream.
     * Title/artist identity and duration are verified before anything is
     * returned, so a wrong recording is never handed to the player.
     */
    suspend fun resolveStream(
        title: String,
        artist: String,
        album: String? = null,
        durationSec: Int? = null,
        quality: Quality = Quality.AUTO,
        timeoutMs: Long = 12_000L,
    ): JioSaavnStream? {
        if (title.isBlank() || artist.isBlank()) return null
        return withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.IO) {
                try {
                    val want = Want(title.trim(), artist.trim(), album?.trim(), durationSec)
                    val seen = LinkedHashMap<String, JioSaavnTrack>()

                    fun collect(tracks: List<JioSaavnTrack>) {
                        for (t in tracks) seen.putIfAbsent(t.id, t)
                    }

                    fun best(): Pair<JioSaavnTrack, Double>? =
                        seen.values.mapNotNull { t -> scoreMatch(want, t)?.let { t to it } }
                            .maxByOrNull { it.second }

                    collect(searchSongs("$title $artist"))
                    var match = best()
                    if (match == null || match.second < 55.0) {
                        collect(searchSongs(title))
                        match = best()
                    }
                    val (track, _) = match ?: return@withContext null

                    val details = getSong(track.id)
                    // The details payload sometimes lacks artist; keep the search hit's fields then.
                    val full = details?.copy(
                        artist = details.artist.ifBlank { track.artist },
                        title = details.title.ifBlank { track.title },
                        durationSec = details.durationSec ?: track.durationSec,
                    ) ?: track
                    val rawUrl = mediaUrlOfRaw(full).ifBlank { mediaUrlOfRaw(track) }
                    return@withContext selectRendition(full, rawUrl, quality)?.let { (url, kbps) ->
                        JioSaavnStream(full, url, kbps, HEADERS)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    // ------------------------------------------------------------- internals

    private class Want(val title: String, val artist: String, val album: String?, val durationSec: Int?)

    // Encrypted/plain media URL as delivered by the API (not part of the public model).
    private val rawUrls = HashMap<String, Pair<String, String>>()

    private fun toTrack(song: JSONObject): JioSaavnTrack {
        val mi = song.optJSONObject("more_info") ?: JSONObject()
        val id = song.optString("id")
        val encrypted = mi.optString("encrypted_media_url").ifBlank { song.optString("encrypted_media_url") }
        val direct = mi.optString("media_url").ifBlank { song.optString("media_url") }
        if (id.isNotBlank()) synchronized(rawUrls) { rawUrls[id] = encrypted to direct }
        val image = song.optString("image").replace("150x150", "500x500").replace("50x50", "500x500")
        return JioSaavnTrack(
            id = id,
            title = decodeHtml(song.optString("title")),
            artist = decodeHtml(
                mi.optString("singers").ifBlank { mi.optString("primary_artists") }
                    .ifBlank { song.optString("subtitle") }
            ),
            album = decodeHtml(mi.optString("album")),
            durationSec = (mi.optString("duration").toIntOrNull() ?: song.optString("duration").toIntOrNull()),
            imageUrl = image.ifBlank { null },
            language = song.optString("language").ifBlank { null },
            supports320 = mi.optString("320kbps").equals("true", ignoreCase = true),
        )
    }

    private fun mediaUrlOfRaw(track: JioSaavnTrack): String {
        val (encrypted, direct) = synchronized(rawUrls) { rawUrls[track.id] } ?: return ""
        return if (encrypted.isNotBlank()) JioSaavnDes.decryptMediaUrl(encrypted) else direct
    }

    private fun selectRendition(track: JioSaavnTrack, rawUrl: String, quality: Quality): Pair<String, Int?>? {
        if (rawUrl.isBlank()) return null
        val parsed = runCatching { URI.create(rawUrl).toURL() }.getOrNull() ?: return null
        if (!parsed.protocol.equals("https", true) ||
            !parsed.host.lowercase(Locale.ROOT).endsWith(".saavncdn.com")
        ) return null
        val m = RENDITION.find(rawUrl) ?: return rawUrl to null
        val original = m.groupValues[1].toInt()
        val ext = m.groupValues[2]
        val ceiling = if (track.supports320) 320 else if (original == 320) 160 else original
        val target = when (quality) {
            Quality.AUTO -> if (track.supports320) 320 else original
            else -> minOf(quality.kbps ?: original, ceiling)
        }
        return if (target != original) {
            rawUrl.replaceRange(m.range, "_$target.$ext") to target
        } else {
            rawUrl to original
        }
    }

    private suspend fun requestJson(url: String): JSONObject? = withContext(Dispatchers.IO) {
        var attempt = 0
        while (attempt < 2) {
            try {
                val conn = (URI.create(url).toURL().openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    instanceFollowRedirects = true
                    HEADERS.forEach { (k, v) -> setRequestProperty(k, v) }
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    if (attempt == 0 && (code == 408 || code == 429 || code >= 500)) {
                        kotlinx.coroutines.delay(300)
                        attempt++
                        continue
                    }
                    return@withContext null
                }
                val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                conn.disconnect()
                return@withContext runCatching { JSONObject(body) }.getOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (attempt == 0) {
                    kotlinx.coroutines.delay(300)
                    attempt++
                    continue
                }
                return@withContext null
            }
        }
        null
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun decodeHtml(s: String): String = s
        .replace("&amp;", "&", ignoreCase = true)
        .replace(Regex("&#0*39;|&apos;", RegexOption.IGNORE_CASE), "'")
        .replace("&quot;", "\"", ignoreCase = true)
        .replace("&lt;", "<", ignoreCase = true)
        .replace("&gt;", ">", ignoreCase = true)

    // -------------------------------------------------------------- matching

    private fun norm(raw: String): String =
        Normalizer.normalize(decodeHtml(raw), Normalizer.Form.NFKD)
            .replace(Regex("[\\u0300-\\u036f]"), "")
            .lowercase(Locale.ROOT)
            .replace("&", " and ")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    private fun coreTitle(raw: String): String = norm(
        raw.replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
            .substringBefore(" - ")
            .replace(Regex("\\s(?:feat|ft)\\.?\\s.*$", RegexOption.IGNORE_CASE), "")
    )

    private val versionTerms = listOf(
        "live", "remix", "cover", "karaoke", "instrumental", "slowed", "reverb",
        "sped", "nightcore", "8d", "lofi", "lo fi", "tribute", "version",
        "female", "male", "mashup", "acoustic", "radio edit", "extended",
    )

    private fun hasTerm(text: String, term: String): Boolean =
        Regex("(?:^|\\s)${Regex.escape(norm(term))}(?:\\s|$)").containsMatchIn(text)

    /**
     * Same-title + shared-artist + version/duration guards. Returns a score
     * (>= 55 is trusted) or null for "not this recording".
     */
    private fun scoreMatch(want: Want, track: JioSaavnTrack): Double? {
        val title = norm(track.title)
        val artist = norm(track.artist)
        if (title.isBlank() || artist.isBlank()) return null

        val sameTitle = (coreTitle(want.title).isNotBlank() && coreTitle(want.title) == coreTitle(track.title)) ||
            norm(want.title) == title
        if (!sameTitle) return null

        val artistWords = artist.split(" ").toSet()
        val sameArtist = want.artist
            .split(Regex("\\s*(?:,|&|/|\\bx\\b|\\band\\b|feat\\.?|ft\\.?|with)\\s*", RegexOption.IGNORE_CASE))
            .map { norm(it) }
            .filter { it.isNotBlank() }
            .any { name -> name.split(" ").all { w -> w.length < 2 || w in artistWords } }
        if (!sameArtist) return null

        val wantIdentity = norm("${want.title} ${want.album.orEmpty()}")
        val candIdentity = norm("${track.title} ${track.album}")
        if (versionTerms.any { t -> !hasTerm(wantIdentity, t) && hasTerm(candIdentity, t) }) return null
        if (versionTerms.any { t -> hasTerm(norm(want.title), t) && !hasTerm(candIdentity, t) }) return null

        var score = 50.0
        val a = want.durationSec
        val b = track.durationSec
        if (a != null && a > 0 && b != null && b > 0) {
            val delta = abs(a - b)
            if (delta > 15) return null // different edit/recording
            score += when {
                delta <= 5 -> 10.0
                delta <= 12 -> 4.0
                else -> -5.0
            }
        }
        if (!want.album.isNullOrBlank() && norm(want.album) == norm(track.album)) score += 12.0
        return score
    }
}
