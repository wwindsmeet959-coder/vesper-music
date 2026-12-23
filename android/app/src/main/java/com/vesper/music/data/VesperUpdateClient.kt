package com.vesper.music.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class VesperUpdate(
    val versionCode: Int,
    val versionName: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String,
)

class VesperUpdateClient {
    suspend fun latest(): VesperUpdate? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL("https://api.github.com/repos/wwindsmeet959-coder/vesper-music/releases/latest").openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "VesperMusic-Android")
            }
            try {
                if (connection.responseCode !in 200..299) return@withContext null
                val release = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                val versionCode = release.optString("tag_name").substringAfterLast('-').toIntOrNull() ?: return@withContext null
                val assets = release.optJSONArray("assets") ?: return@withContext null
                val apk = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk") } ?: return@withContext null
                VesperUpdate(
                    versionCode = versionCode,
                    versionName = release.optString("name", "Vesper update"),
                    notes = release.optString("body").take(3_000),
                    pageUrl = release.optString("html_url"),
                    apkUrl = apk.optString("browser_download_url"),
                )
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }
}
