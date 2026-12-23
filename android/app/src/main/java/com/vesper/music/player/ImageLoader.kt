package com.vesper.music.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as NativeColor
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object VesperImageCache {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt() / 8
    private val cache = object : LruCache<String, Bitmap>(maxKb.coerceAtLeast(8192)) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    suspend fun load(url: String): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(url)?.let { return@withContext it }
        runCatching {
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
                    }
                } else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    fun palette(bitmap: Bitmap): List<Color> {
        val bins = IntArray(12)
        val satTotals = FloatArray(12)
        val valueTotals = FloatArray(12)
        val xStep = (bitmap.width / 32).coerceAtLeast(1)
        val yStep = (bitmap.height / 32).coerceAtLeast(1)
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val hsv = FloatArray(3)
                NativeColor.colorToHSV(pixel, hsv)
                if (NativeColor.alpha(pixel) > 160 && hsv[1] > 0.22f && hsv[2] in 0.14f..0.92f) {
                    val bucket = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
                    bins[bucket]++
                    satTotals[bucket] += hsv[1]
                    valueTotals[bucket] += hsv[2]
                }
                x += xStep
            }
            y += yStep
        }
        val dominant = bins.indices.maxByOrNull { bins[it] } ?: 0
        val saturation = if (bins[dominant] == 0) 0.56f else (satTotals[dominant] / bins[dominant]).coerceIn(0.42f, 0.82f)
        val value = if (bins[dominant] == 0) 0.70f else (valueTotals[dominant] / bins[dominant]).coerceIn(0.52f, 0.78f)
        val hue = dominant * 30f
        return listOf(hue, (hue + 38f) % 360f, (hue + 322f) % 360f).mapIndexed { index, nextHue ->
            val hsv = floatArrayOf(nextHue, (saturation - index * 0.08f).coerceAtLeast(0.35f), (value - index * 0.06f).coerceAtLeast(0.42f))
            Color(NativeColor.HSVToColor(hsv))
        }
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
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(url) {
        if (url.isNullOrBlank()) {
            bitmap = null
            return@LaunchedEffect
        }
        val loaded = VesperImageCache.load(url)
        bitmap = loaded?.asImageBitmap()
        if (loaded != null) onPalette?.invoke(VesperImageCache.palette(loaded))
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
