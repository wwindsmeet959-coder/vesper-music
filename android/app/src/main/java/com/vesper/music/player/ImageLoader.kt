package com.vesper.music.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as NativeColor
import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.vesper.music.ui.VesperColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.io.File
import java.security.MessageDigest

object VesperImageCache {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt() / 8
    private val cache = object : LruCache<String, Bitmap>(maxKb.coerceAtLeast(8192)) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val paletteCache = object : LinkedHashMap<String, List<Color>>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Color>>?): Boolean = size > 128
    }

    suspend fun load(context: Context, url: String): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(url)?.let { return@withContext it }
        runCatching {
            val disk = File(context.cacheDir, "artwork/${url.sha256()}.img")
            if (disk.isFile) {
                BitmapFactory.decodeFile(disk.absolutePath)?.also { cache.put(url, it) }?.let { return@withContext it }
            }
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "Mozilla/5.0 VesperMusic/1.0")
            }
            try {
                if (conn.responseCode in 200..299) {
                    val bytes = conn.inputStream.use { it.readBytes() }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { bmp ->
                        cache.put(url, bmp)
                        runCatching {
                            disk.parentFile?.mkdirs()
                            disk.writeBytes(bytes)
                            val files = disk.parentFile?.listFiles().orEmpty().sortedBy { it.lastModified() }
                            files.take((files.size - 160).coerceAtLeast(0)).forEach(File::delete)
                        }
                    }
                } else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun String.sha256(): String = MessageDigest.getInstance("SHA-256")
        .digest(toByteArray()).joinToString("") { "%02x".format(it) }

    fun palette(key: String, bitmap: Bitmap): List<Color> = synchronized(paletteCache) {
        paletteCache[key]?.let { return@synchronized it }
        data class Bin(var count: Int = 0, var hue: Float = 0f, var saturation: Float = 0f, var value: Float = 0f)
        val bins = Array(24) { Bin() }
        val xStep = (bitmap.width / 40).coerceAtLeast(1)
        val yStep = (bitmap.height / 40).coerceAtLeast(1)
        val xInset = (bitmap.width * 0.05f).toInt()
        val yInset = (bitmap.height * 0.05f).toInt()
        val hsv = FloatArray(3)
        var y = yInset
        while (y < bitmap.height - yInset) {
            var x = xInset
            while (x < bitmap.width - xInset) {
                val pixel = bitmap.getPixel(x, y)
                NativeColor.colorToHSV(pixel, hsv)
                if (NativeColor.alpha(pixel) > 160 && hsv[1] > 0.2f && hsv[2] in 0.12f..0.93f) {
                    val bin = bins[(hsv[0] / 15f).toInt().coerceIn(0, 23)]
                    bin.count++
                    bin.hue += hsv[0]
                    bin.saturation += hsv[1]
                    bin.value += hsv[2]
                }
                x += xStep
            }
            y += yStep
        }
        val ranked = bins.filter { it.count > 0 }.sortedByDescending { it.count }
        if (ranked.isEmpty()) return@synchronized VesperColors.DefaultPalette
        val chosen = mutableListOf(ranked.first())
        ranked.drop(1).forEach { bin ->
            if (chosen.size < 3 && chosen.all { prior ->
                    val a = prior.hue / prior.count
                    val b = bin.hue / bin.count
                    val diff = kotlin.math.abs(a - b)
                    minOf(diff, 360f - diff) > 26f
                }) chosen += bin
        }
        val firstHue = chosen.first().hue / chosen.first().count
        val picked = (chosen + List((3 - chosen.size).coerceAtLeast(0)) { ranked.first() }).take(3)
        val result = picked.mapIndexed { index, bin ->
            val sampledHue = if (index < chosen.size) bin.hue / bin.count else (firstHue + 42f) % 360f
            val sat = (bin.saturation / bin.count).coerceIn(0.38f, 0.82f)
            val value = if (index == 0) 0.74f else if (index == 1) 0.66f else 0.58f
            Color(NativeColor.HSVToColor(floatArrayOf(sampledHue, sat, value)))
        }
        paletteCache[key] = result
        result
    }
}

@Composable
fun VesperArtwork(
    url: String?,
    fallbackTitle: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    onPalette: ((List<Color>) -> Unit)? = null,
) {
    val context = LocalContext.current.applicationContext
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(url) {
        if (url.isNullOrBlank()) {
            bitmap = null
            return@LaunchedEffect
        }
        val loaded = VesperImageCache.load(context, url)
        bitmap = loaded?.asImageBitmap()
        if (loaded != null) {
            val colors = withContext(Dispatchers.Default) { VesperImageCache.palette(url, loaded) }
            onPalette?.invoke(colors)
        }
    }

    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                listOf(Color(0xFF312E81), Color(0xFF5B21B6), Color(0xFFBE185D))
            )
        ),
        contentAlignment = Alignment.Center,
    ) {
        val img = bitmap
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = fallbackTitle,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = "♪",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
