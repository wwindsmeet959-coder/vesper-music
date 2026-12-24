package com.vesper.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vesper.music.data.TrackSource
import com.vesper.music.data.VesperTrack
import com.vesper.music.player.VesperArtwork
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Classical Glass palette — ink, ivory and gold.
 * The adaptive artwork palette is still exposed through Violet/Sky/Pink so existing
 * artwork-reactive code paths keep working while the UI shifts to warm classical tones.
 */
object VesperColors {
    val Ink = Color(0xFF070812)
    val InkDeep = Color(0xFF04050B)
    val Ink2 = Color(0xFF0D0F1E)
    val Bg = Ink
    val Text = Color(0xFFF4EFE4)
    val Ivory = Text
    val TextDim = Color(0xFFA9A58F)
    val Dim = TextDim
    val TextFaint = Color(0xFF6F6C5E)
    val Faint = TextFaint
    val Gold = Color(0xFFC9A86A)
    val Gold2 = Color(0xFFE8CF9A)
    val Violet get() = adaptivePalette.getOrElse(0) { Gold }
    val Sky get() = adaptivePalette.getOrElse(1) { Gold2 }
    val Pink get() = adaptivePalette.getOrElse(2) { Color(0xFF9B7048) }
    val Emerald = Color(0xFF43E08A)
    val Amber = Color(0xFFE8CF9A)
    val Line = Color(0x1FF4EFE4)
    val Line2 = Color(0x38F4EFE4)
    val InkOnGold = Color(0xFF171207)
    val DefaultPalette = listOf(Color(0xFFC9A86A), Color(0xFF9B7048), Color(0xFF30251D))
    private var adaptivePalette by mutableStateOf(DefaultPalette)
    private var glassAlphaState by mutableStateOf(0.82f)
    private var atmosphereAlphaState by mutableStateOf(0.72f)
    private var transitionMsState by mutableStateOf(650)

    fun updateArtworkPalette(palette: List<Color>?, glass: String, atmosphere: String, transition: String) {
        adaptivePalette = palette?.takeIf { it.size >= 3 }?.take(3) ?: DefaultPalette
        glassAlphaState = when (glass) { "low" -> 0.58f; "high" -> 1f; else -> 0.82f }
        atmosphereAlphaState = when (atmosphere) { "minimal" -> 0.42f; "immersive" -> 0.82f; else -> 0.62f }
        transitionMsState = when (transition) { "instant" -> 0; "fast" -> 220; else -> 650 }
    }

    val GlassAlpha get() = glassAlphaState
    val AtmosphereAlpha get() = atmosphereAlphaState
    val TransitionMs get() = transitionMsState

    fun paletteFor(@Suppress("UNUSED_PARAMETER") id: String?): Triple<Color, Color, Color> =
        Triple(adaptivePalette[0], adaptivePalette[1], adaptivePalette[2])
}

object VesperFonts {
    val Serif = FontFamily.Serif
    val Sans = FontFamily.SansSerif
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
 * Classical Glass panel: ink-tinted glass with an ivory fill, gold Fresnel rim and a
 * quiet top specular sheen. Keeps the existing adaptive intensity/transition settings.
 */
fun Modifier.liquidGlass(
    cornerRadius: Dp = 24.dp,
    alphaBoost: Float = 1f,
    elevation: Dp = 14.dp,
): Modifier = composed {
    val shape = RoundedCornerShape(cornerRadius)
    val auraColor by animateColorAsState(VesperColors.Sky, tween(VesperColors.TransitionMs), label = "glassAura")
    val goldColor by animateColorAsState(VesperColors.Gold, tween(VesperColors.TransitionMs), label = "glassGold")
    val intensity = VesperColors.GlassAlpha
    this
        .shadow(elevation = elevation, shape = shape, ambientColor = Color.Black, spotColor = Color.Black)
        .clip(shape)
        .background(
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFF4EFE4).copy(alpha = 0.105f * alphaBoost * intensity),
                    0.48f to Color(0xFFF4EFE4).copy(alpha = 0.052f * alphaBoost * intensity),
                    1.0f to Color(0xFF0D0F1E).copy(alpha = 0.58f),
                )
            )
        )
        .drawWithContent {
            drawContent()
            val cr = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
            // Warm top specular sheen
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0f to Color(0xFFFFF6E4).copy(alpha = 0.20f * alphaBoost),
                    0.3f to Color.Transparent,
                ),
                cornerRadius = cr,
            )
            // Classical gold/ivory rim with a touch of aurora violet
            drawRoundRect(
                brush = Brush.sweepGradient(
                    0.0f to VesperColors.Gold2.copy(alpha = 0.60f),
                    0.18f to auraColor.copy(alpha = 0.24f),
                    0.36f to Color(0xFFF4EFE4).copy(alpha = 0.16f),
                    0.52f to goldColor.copy(alpha = 0.40f),
                    0.70f to Color(0xFFF4EFE4).copy(alpha = 0.20f),
                    0.84f to auraColor.copy(alpha = 0.22f),
                    1.0f to VesperColors.Gold2.copy(alpha = 0.60f),
                ),
                cornerRadius = cr,
                style = Stroke(width = 1.dp.toPx()),
            )
        }
}

/**
 * Heavy frosted panel for Lyrics, Queue and EQ — warm ivory scatter, etched grain and a
 * thick classical bevel rim.
 */
fun Modifier.frostedRoughPanel(cornerRadius: Dp = 28.dp): Modifier = composed {
    val shape = RoundedCornerShape(cornerRadius)
    val intensity = VesperColors.GlassAlpha
    this
        .shadow(elevation = 20.dp, shape = shape, ambientColor = Color.Black, spotColor = Color.Black)
        .clip(shape)
        .background(
            Brush.linearGradient(
                0f to Color(0xFFF4EFE4).copy(alpha = 0.18f * intensity),
                0.46f to Color(0xFFE9E2D2).copy(alpha = 0.11f * intensity),
                1f to Color(0xFF1A1610).copy(alpha = 0.52f),
            )
        )
        .drawBehind {
            // Warm parchment diffuse lobe (top-left)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFF4DC).copy(alpha = 0.20f), Color(0xFFFFF4DC).copy(alpha = 0.05f), Color.Transparent),
                    center = Offset(size.width * 0.24f, size.height * 0.12f),
                    radius = size.maxDimension * 0.86f,
                ),
            )
            // Opposite gold/violet subsurface bounce
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(VesperColors.Gold.copy(alpha = 0.14f), VesperColors.Sky.copy(alpha = 0.06f), Color.Transparent),
                    center = Offset(size.width * 0.84f, size.height * 0.9f),
                    radius = size.maxDimension * 0.74f,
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
                        val a = 0.018f + (hash / 92f) * 0.04f
                        drawCircle(
                            color = if (hash % 3 == 0) Color.White.copy(alpha = a) else Color.Black.copy(alpha = a * 0.6f),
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
            drawRoundRect(
                brush = Brush.sweepGradient(
                    0.0f to VesperColors.Gold2.copy(alpha = 0.52f),
                    0.22f to Color(0xFFF4EFE4).copy(alpha = 0.30f),
                    0.50f to VesperColors.Gold.copy(alpha = 0.26f),
                    0.78f to VesperColors.Sky.copy(alpha = 0.24f),
                    1.0f to VesperColors.Gold2.copy(alpha = 0.52f),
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
    val c1 by animateColorAsState(p1, tween(VesperColors.TransitionMs), label = "c1")
    val c2 by animateColorAsState(p2, tween(VesperColors.TransitionMs), label = "c2")
    val c3 by animateColorAsState(p3, tween(VesperColors.TransitionMs), label = "c3")

    val inf = rememberInfiniteTransition(label = "aurora")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(20_000, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )

    Canvas(modifier = modifier.fillMaxSize().background(VesperColors.InkDeep)) {
        val w = size.width
        val h = size.height
        val motion = if (reduceMotion) 0f else 1f
        val o1 = Offset(w * (0.15f + 0.10f * motion * cos(phase)), h * (0.02f + 0.06f * motion * sin(phase)))
        val o2 = Offset(w * (0.94f + 0.10f * motion * sin(phase)), h * (0.96f + 0.06f * motion * cos(phase)))
        val o3 = Offset(w * (0.50f + 0.18f * motion * cos(phase * 0.8f + 1.2f)), h * (0.45f + 0.12f * motion * sin(phase * 0.7f)))

        drawCircle(Brush.radialGradient(listOf(c1.copy(alpha = 0.26f * VesperColors.AtmosphereAlpha), Color.Transparent), o1, w * 0.80f), center = o1, radius = w * 0.80f)
        drawCircle(Brush.radialGradient(listOf(c2.copy(alpha = 0.20f * VesperColors.AtmosphereAlpha), Color.Transparent), o2, w * 0.78f), center = o2, radius = w * 0.78f)
        drawCircle(Brush.radialGradient(listOf(c3.copy(alpha = 0.14f * VesperColors.AtmosphereAlpha), Color.Transparent), o3, w * 0.64f), center = o3, radius = w * 0.64f)
    }
}

@Composable
fun Eyebrow(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = VesperColors.Gold,
    fontSize: Int = 10,
) {
    Text(
        text = text.uppercase(),
        color = color,
        fontFamily = VesperFonts.Sans,
        fontSize = fontSize.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 2.2.sp,
        modifier = modifier,
    )
}

/** Web-style section rule: serif title, thin fading rule, optional gold action. */
@Composable
fun SectionRuleHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            color = VesperColors.Text,
            fontFamily = VesperFonts.Serif,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(Brush.horizontalGradient(listOf(VesperColors.Line2, Color.Transparent))),
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel.uppercase(),
                color = VesperColors.Gold,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun GoldPillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(VesperColors.Gold2, VesperColors.Gold)))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = VesperColors.InkOnGold, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun GhostPillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, VesperColors.Line2, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = VesperColors.Text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun GlassIconBtn(
    glyph: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyphColor: Color = VesperColors.Text,
    glyphSize: Int = 17,
) {
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, VesperColors.Line2, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, color = glyphColor, fontSize = glyphSize.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Gold classical switch used across Profile preferences. */
@Composable
fun VesperToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val thumbX by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 380f),
        label = "toggleThumb",
    )
    Box(
        modifier = modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(CircleShape)
            .background(
                if (checked) Brush.linearGradient(listOf(VesperColors.Gold2, VesperColors.Gold))
                else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.09f)))
            )
            .border(1.dp, if (checked) VesperColors.Gold2.copy(alpha = 0.55f) else VesperColors.Line2, CircleShape)
            .clickable { onCheckedChange(!checked) }
            .padding(2.dp),
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbX)
                .size(24.dp)
                .clip(CircleShape)
                .background(if (checked) VesperColors.InkOnGold else VesperColors.Text),
        )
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
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(VesperColors.Sky.copy(alpha = 0.35f), VesperColors.Ink2, VesperColors.Gold.copy(alpha = 0.30f))))
                .border(1.dp, VesperColors.Line, RoundedCornerShape(18.dp)),
        ) {
            VesperArtwork(track.imageUrl, track.title, Modifier.fillMaxSize())
            if (isPlaying) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC0A0A12))
                        .border(1.dp, VesperColors.Gold2.copy(alpha = 0.56f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("▶", color = VesperColors.Gold2, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            text = track.title,
            color = if (isPlaying) VesperColors.Gold2 else VesperColors.Text,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        Text(
            text = track.artist,
            color = VesperColors.TextDim,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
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
                if (isPlaying) Brush.horizontalGradient(listOf(VesperColors.Gold.copy(alpha = 0.20f), VesperColors.Sky.copy(alpha = 0.07f), Color.Transparent))
                else Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.025f), Color.Transparent))
            )
            .border(
                width = 1.dp,
                color = if (isPlaying) VesperColors.Gold.copy(alpha = 0.42f) else Color.Transparent,
                shape = rowShape,
            )
            .clickable(onClick = onPlay)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            Text(
                text = rank.toString(),
                color = if (isPlaying) VesperColors.Gold2 else VesperColors.Gold.copy(alpha = 0.75f),
                fontFamily = VesperFonts.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(24.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(VesperColors.Sky.copy(alpha = 0.35f), VesperColors.Ink2, VesperColors.Gold.copy(alpha = 0.28f)))),
        ) {
            VesperArtwork(
                url = track.imageUrl,
                fallbackTitle = track.title,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isPlaying) VesperColors.Gold2 else VesperColors.Text,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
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
        when (track.source) {
            TrackSource.AUDIUS -> SourceBadge("AUDIUS", VesperColors.Sky)
            TrackSource.YOUTUBE -> SourceBadge("YMUSIC", Color(0xFFFF8A8A))
            TrackSource.OFFLINE -> SourceBadge("OFF", VesperColors.TextDim)
            TrackSource.JIOSAAVN -> SourceBadge("JIO", VesperColors.Gold)
        }
        val dur = formatDuration(track.durationSec)
        if (dur.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(dur, color = VesperColors.TextFaint, fontSize = 11.sp)
        }
        Spacer(Modifier.width(4.dp))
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
            .background(tint.copy(alpha = 0.16f))
            .border(1.dp, tint.copy(alpha = 0.42f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(label, color = tint, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
    }
}

@Composable
fun CreatorFooterCard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp)
            .liquidGlass(cornerRadius = 24.dp, alphaBoost = 0.75f, elevation = 5.dp)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(VesperColors.Gold2, VesperColors.Gold)))
                    .border(1.dp, Color.White.copy(alpha = 0.34f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("V", color = VesperColors.InkOnGold, fontFamily = VesperFonts.Serif, fontSize = 19.sp, fontWeight = FontWeight.Black)
            }
            Column(modifier = Modifier.weight(1f)) {
                Eyebrow("Your music, your moment", fontSize = 9)
                Text(
                    "Made personal with Vesper",
                    color = VesperColors.Text,
                    fontFamily = VesperFonts.Serif,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Classical Glass · JioSaavn · Audius · YMusic",
                    color = VesperColors.TextDim,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
