package com.vesper.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vesper.music.data.TrackSource
import com.vesper.music.data.VesperPresets
import com.vesper.music.data.VesperTrack
import com.vesper.music.player.VesperArtwork
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object VesperColors {
    val Bg = Color(0xFF050609)
    val Text = Color(0xFFF6F7FB)
    val TextDim = Color(0xB3EBEEFC)
    val TextFaint = Color(0x6CEBEEFC)
    val Violet = Color(0xFFC4B5FD)
    val Sky = Color(0xFF7DD3FC)
    val Pink = Color(0xFFF472B6)
    val Emerald = Color(0xFF34D399)
    val Amber = Color(0xFFFDBA74)

    val palettes = listOf(
        Triple(Color(0xFF8B5CF6), Color(0xFF38BDF8), Color(0xFFF472B6)),
        Triple(Color(0xFFEC4899), Color(0xFF8B5CF6), Color(0xFFFB7185)),
        Triple(Color(0xFF0EA5E9), Color(0xFF6366F1), Color(0xFF2DD4BF)),
        Triple(Color(0xFFF97316), Color(0xFFEC4899), Color(0xFFA855F7)),
        Triple(Color(0xFF10B981), Color(0xFF3B82F6), Color(0xFF8B5CF6)),
    )

    fun paletteFor(id: String?): Triple<Color, Color, Color> {
        if (id.isNullOrBlank()) return palettes[0]
        var h = 0
        for (c in id) h = h * 31 + c.code
        return palettes[kotlin.math.abs(h) % palettes.size]
    }
}

fun formatDuration(sec: Int?): String {
    if (sec == null || sec <= 0) return ""
    return "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
}

fun formatMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val total = ms / 1000L
    return "${total / 60L}:${(total % 60L).toString().padStart(2, '0')}"
}

/**
 * Real curved liquid glass surface with prismatic Fresnel rim dispersion,
 * zenith top specular sheen, and subtle opposite-side bounce reflection.
 */
fun Modifier.liquidGlass(
    cornerRadius: Dp = 24.dp,
    alphaBoost: Float = 1f,
    elevation: Dp = 14.dp,
): Modifier = composed {
    val shape = RoundedCornerShape(cornerRadius)
    this
        .shadow(elevation = elevation, shape = shape, ambientColor = Color.Black, spotColor = Color.Black)
        .clip(shape)
        .background(
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFB9C1D8).copy(alpha = 0.095f * alphaBoost),
                    0.48f to Color(0xFFBAC3D8).copy(alpha = 0.028f * alphaBoost),
                    1.0f to Color(0xFFBAC3D8).copy(alpha = 0.065f * alphaBoost),
                )
            )
        )
        .drawWithContent {
            drawContent()
            val cr = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
            // Zenith top specular highlight arc
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.22f * alphaBoost),
                    0.28f to Color.Transparent,
                ),
                cornerRadius = cr,
            )
            // Curved prismatic Fresnel rim (cyan -> white -> rose -> violet)
            drawRoundRect(
                brush = Brush.sweepGradient(
                    0.0f to Color.White.copy(alpha = 0.56f),
                    0.16f to Color(0xFFBAE6FD).copy(alpha = 0.34f),
                    0.33f to Color.White.copy(alpha = 0.08f),
                    0.50f to Color(0xFFF472B6).copy(alpha = 0.26f),
                    0.68f to Color.White.copy(alpha = 0.36f),
                    0.84f to Color(0xFFC4B5FD).copy(alpha = 0.26f),
                    1.0f to Color.White.copy(alpha = 0.56f),
                ),
                cornerRadius = cr,
                style = Stroke(width = 1.2.dp.toPx()),
            )
        }
}

/**
 * Highly frosted, sandblasted roughed glass panel for Lyrics & Queue.
 * Models heavy background scattering (milky wash), procedural etched micro-grain,
 * broad GGX diffuse light lobes, and a softened thick bevel rim.
 */
fun Modifier.frostedRoughPanel(cornerRadius: Dp = 28.dp): Modifier = composed {
    val shape = RoundedCornerShape(cornerRadius)
    this
        .shadow(elevation = 20.dp, shape = shape, ambientColor = Color.Black, spotColor = Color.Black)
        .clip(shape)
        .background(
            Brush.linearGradient(
                0f to Color(0xFFF5F8FF).copy(alpha = 0.20f),
                0.46f to Color(0xFFDDE5F5).copy(alpha = 0.13f),
                1f to Color(0xFFCDD6EC).copy(alpha = 0.17f),
            )
        )
        .drawBehind {
            // Broad high-roughness diffuse light lobe (top-left warm/white scatter)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.05f), Color.Transparent),
                    center = Offset(size.width * 0.25f, size.height * 0.14f),
                    radius = size.maxDimension * 0.85f,
                ),
            )
            // Opposite-side subsurface violet/sky bounce
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFC4B5FD).copy(alpha = 0.12f), Color(0xFFBAE6FD).copy(alpha = 0.05f), Color.Transparent),
                    center = Offset(size.width * 0.82f, size.height * 0.88f),
                    radius = size.maxDimension * 0.72f,
                ),
            )
            // Procedural sandblasted micro-rough etched grain
            val step = 12f
            var y = 0f
            var row = 0
            while (y < size.height) {
                var x = (row % 2) * (step / 2f)
                while (x < size.width) {
                    val hash = ((x.toInt() * 73856093) xor (y.toInt() * 19349663)) and 0xFF
                    if (hash < 92) {
                        val a = 0.018f + (hash / 92f) * 0.042f
                        drawCircle(
                            color = if (hash % 3 == 0) Color.White.copy(alpha = a) else Color.Black.copy(alpha = a * 0.65f),
                            radius = 1.15f,
                            center = Offset(x, y),
                        )
                    }
                    x += step
                }
                y += step
                row++
            }
        }
        .drawWithContent {
            drawContent()
            val cr = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
            // Soft thick etched bevel edge
            drawRoundRect(
                brush = Brush.sweepGradient(
                    0.0f to Color.White.copy(alpha = 0.44f),
                    0.22f to Color(0xFFE2E8F0).copy(alpha = 0.22f),
                    0.50f to Color(0xFFFBCFE8).copy(alpha = 0.20f),
                    0.78f to Color(0xFFBFDBFE).copy(alpha = 0.24f),
                    1.0f to Color.White.copy(alpha = 0.44f),
                ),
                cornerRadius = cr,
                style = Stroke(width = 1.6.dp.toPx()),
            )
        }
}

@Composable
fun AuroraBackdrop(trackId: String?, artworkPalette: List<Color>? = null, modifier: Modifier = Modifier, reduceMotion: Boolean = false) {
    val fallback = VesperColors.paletteFor(trackId)
    val p1 = artworkPalette?.getOrNull(0) ?: fallback.first
    val p2 = artworkPalette?.getOrNull(1) ?: fallback.second
    val p3 = artworkPalette?.getOrNull(2) ?: fallback.third
    val c1 by animateColorAsState(p1, tween(1200), label = "c1")
    val c2 by animateColorAsState(p2, tween(1200), label = "c2")
    val c3 by animateColorAsState(p3, tween(1200), label = "c3")

    val inf = rememberInfiniteTransition(label = "aurora")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(20_000, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )

    Canvas(modifier = modifier.fillMaxSize().background(VesperColors.Bg)) {
        val w = size.width
        val h = size.height
        val motion = if (reduceMotion) 0f else 1f
        val o1 = Offset(w * (0.18f + 0.14f * motion * cos(phase)), h * (0.14f + 0.09f * motion * sin(phase)))
        val o2 = Offset(w * (0.84f + 0.12f * motion * sin(phase)), h * (0.80f + 0.10f * motion * cos(phase)))
        val o3 = Offset(w * (0.50f + 0.18f * motion * cos(phase * 0.8f + 1.2f)), h * (0.45f + 0.12f * motion * sin(phase * 0.7f)))

        drawCircle(Brush.radialGradient(listOf(c1.copy(alpha = 0.34f), Color.Transparent), o1, w * 0.78f), center = o1, radius = w * 0.78f)
        drawCircle(Brush.radialGradient(listOf(c2.copy(alpha = 0.30f), Color.Transparent), o2, w * 0.74f), center = o2, radius = w * 0.74f)
        drawCircle(Brush.radialGradient(listOf(c3.copy(alpha = 0.20f), Color.Transparent), o3, w * 0.62f), center = o3, radius = w * 0.62f)
    }
}

@Composable
fun SongCardItem(
    track: VesperTrack,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .liquidGlass(cornerRadius = 22.dp, alphaBoost = if (isPlaying) 1.35f else 0.9f, elevation = 10.dp)
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(15.dp)),
        ) {
            VesperArtwork(track.imageUrl, track.title, Modifier.fillMaxSize())
            if (isPlaying) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("▶", color = VesperColors.Bg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = track.title,
            color = VesperColors.Text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = track.artist,
            color = VesperColors.TextDim,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun TrackRowItem(
    track: VesperTrack,
    rank: Int? = null,
    playCountText: String? = null,
    isPlaying: Boolean = false,
    isLiked: Boolean = false,
    onPlay: () -> Unit,
    onLike: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val rowShape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(
                if (isPlaying) Brush.horizontalGradient(listOf(Color(0xFF8B5CF6).copy(alpha = 0.28f), Color(0xFF38BDF8).copy(alpha = 0.14f)))
                else Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.03f), Color.White.copy(alpha = 0.02f)))
            )
            .border(
                width = 1.dp,
                color = if (isPlaying) VesperColors.Violet.copy(alpha = 0.38f) else Color.White.copy(alpha = 0.06f),
                shape = rowShape,
            )
            .clickable(onClick = onPlay)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            Text(
                text = rank.toString(),
                color = if (isPlaying) VesperColors.Violet else VesperColors.TextFaint,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(22.dp),
            )
        }
        VesperArtwork(
            url = track.imageUrl,
            fallbackTitle = track.title,
            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isPlaying) Color.White else VesperColors.Text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (playCountText != null) "${track.artist} · $playCountText" else track.artist,
                color = VesperColors.TextDim,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        when {
            track.source == TrackSource.AUDIUS -> SourceBadge("AUDIUS", Color(0xFFC084FC))
            track.source == TrackSource.OFFLINE -> SourceBadge("OFF", Color(0xFF7DD3FC))
            track.supports320 -> SourceBadge("320", Color(0xFF7DD3FC))
        }
        val dur = formatDuration(track.durationSec)
        if (dur.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(dur, color = VesperColors.TextFaint, fontSize = 11.sp)
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (isLiked) "♥" else "♡",
            color = if (isLiked) VesperColors.Pink else VesperColors.TextDim,
            fontSize = 18.sp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onLike)
                .padding(6.dp),
        )
        trailingAction?.invoke()
    }
}

@Composable
fun SourceBadge(label: String, tint: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(tint.copy(alpha = 0.2f))
            .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(label, color = tint, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
    }
}

@Composable
fun CreatorFooterCard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 6.dp)
            .liquidGlass(cornerRadius = 26.dp)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF8B5CF6), Color(0xFFF472B6))))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("★", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Column {
                Text(VesperPresets.creatorRole.uppercase(), color = VesperColors.Violet, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                Text(VesperPresets.creatorName, color = VesperColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(VesperPresets.creatorBio, color = VesperColors.TextDim, fontSize = 12.sp, lineHeight = 17.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Creator Info Coming Soon", "Liquid Glass Edition").forEach { tag ->
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(tag, color = VesperColors.Text, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
