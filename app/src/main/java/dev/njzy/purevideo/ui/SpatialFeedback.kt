package dev.njzy.purevideo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween as composeTween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.foundation.layout.zOffset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Distinct spatial action archetypes for true stereo Z-depth micro-feedback on PICO Space Pro. */
enum class SpatialActionKind {
    FAVORITE_HEART,
    LIKE_THUMB,
    COIN_GOLD,
    STAR_COLLECT,
    TRIPLE_COMBO,
}

data class SpatialCoinPose(
    val offsetYDp: Float,
    val zDp: Float,
    val rotationYDeg: Float,
    val scale: Float,
    val alpha: Float,
)

data class SpatialParticlePose(
    val offsetXPx: Float,
    val offsetYPx: Float,
    val radiusPx: Float,
    val alpha: Float,
    val rotationDeg: Float,
    val isStar: Boolean,
)

/** Pure JVM easing: fast spring rise along +Z toward viewer's eyes, then smooth elastic settle to 0. */
fun computeSpatialZPopDp(progress: Float, peakDp: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    if (t <= 0f || t >= 1f) return 0f
    return if (t < 0.34f) {
        val u = t / 0.34f
        val easeOut = 1f - (1f - u) * (1f - u) * (1f - u)
        peakDp * easeOut
    } else {
        val u = (t - 0.34f) / 0.66f
        val settle = (1f - u) * (1f - u)
        peakDp * settle
    }
}

/** Pure JVM spring scale curve with subtle tactile overshoot (`1.0 -> peakScale -> 0.96 -> 1.0`). */
fun computeSpatialIconScale(progress: Float, peakScale: Float = 1.32f): Float {
    val t = progress.coerceIn(0f, 1f)
    if (t <= 0f || t >= 1f) return 1f
    val amp = (peakScale - 1f).coerceAtLeast(0.04f)
    return when {
        t < 0.30f -> {
            val u = t / 0.30f
            1f + amp * sin(u * (PI / 2.0)).toFloat()
        }
        t < 0.68f -> {
            val u = (t - 0.30f) / 0.38f
            val v = cos(u * PI).toFloat() // 1 -> -1
            1f + amp * (0.5f + 0.5f * v) - 0.045f * sin(u * PI).toFloat()
        }
        else -> {
            val u = (t - 0.68f) / 0.32f
            1f - 0.03f * (1f - u) * sin(u * PI).toFloat()
        }
    }
}

/** Pure JVM 3D parabolic golden coin toss trajectory (`-Y` arc, `+Z` stereo pop, `540°` Y-spin). */
fun computeSpatialCoinArc(
    progress: Float,
    peakYDp: Float = 44f,
    peakZDp: Float = 42f,
): SpatialCoinPose {
    val t = progress.coerceIn(0f, 1f)
    if (t <= 0f || t >= 1f) return SpatialCoinPose(0f, 0f, 0f, 0f, 0f)
    val arc = sin(t * PI).toFloat()
    val offsetY = -peakYDp * arc
    val z = peakZDp * (0.35f + 0.65f * arc)
    val rotY = 540f * (1f - (1f - t) * (1f - t))
    val scale =
        when {
            t < 0.16f -> 0.45f + 0.65f * (t / 0.16f)
            t > 0.78f -> (1.10f * (1f - (t - 0.78f) / 0.22f)).coerceAtLeast(0f)
            else -> 1.10f - 0.08f * ((t - 0.16f) / 0.62f)
        }
    val alpha =
        when {
            t < 0.10f -> t / 0.10f
            t > 0.76f -> ((1f - t) / 0.24f).coerceIn(0f, 1f)
            else -> 1f
        }
    return SpatialCoinPose(
        offsetYDp = offsetY,
        zDp = z,
        rotationYDeg = rotY,
        scale = scale,
        alpha = alpha,
    )
}

/** Pure JVM deterministic multi-particle radial burst pose for stereoscopic foreground sparks. */
fun computeSpatialParticlePose(
    progress: Float,
    index: Int,
    count: Int,
    maxRadiusPx: Float,
): SpatialParticlePose {
    val t = progress.coerceIn(0f, 1f)
    if (t <= 0f || t >= 1f || count <= 0) {
        return SpatialParticlePose(0f, 0f, 0f, 0f, 0f, false)
    }
    val eased = 1f - (1f - t) * (1f - t) * (1f - t)
    val angleRad = (index.toDouble() / count.toDouble()) * 2.0 * PI - PI / 2.0 +
        if (index % 2 == 0) 0.0 else 0.16
    val distScale = if (index % 2 == 0) 1.0f else 0.76f
    val dist = maxRadiusPx * distScale * (0.22f + 0.78f * eased)
    val liftY = -maxRadiusPx * 0.12f * t
    val alpha =
        when {
            t < 0.14f -> t / 0.14f
            t > 0.56f -> ((1f - t) / 0.44f).coerceIn(0f, 1f)
            else -> 1f
        }
    val baseRadius = if (index % 2 == 0) 3.4f else 2.3f
    val radius = baseRadius * (1.15f - 0.55f * t)
    return SpatialParticlePose(
        offsetXPx = (cos(angleRad) * dist).toFloat(),
        offsetYPx = (sin(angleRad) * dist).toFloat() + liftY,
        radiusPx = radius.coerceAtLeast(0.5f),
        alpha = alpha,
        rotationDeg = (index * 37f) + 95f * eased,
        isStar = index % 2 == 0,
    )
}

internal data class SpatialActionPalette(
    val primary: Color,
    val secondary: Color,
    val glow: Color,
    val peakZDp: Float,
    val durationMs: Int,
)

internal fun paletteForSpatialAction(kind: SpatialActionKind): SpatialActionPalette =
    when (kind) {
        SpatialActionKind.FAVORITE_HEART ->
            SpatialActionPalette(
                primary = Color(0xFFFF6384),
                secondary = Color(0xFFFFB27A),
                glow = Color(0xFFFF7A96),
                peakZDp = 28f,
                durationMs = 540,
            )
        SpatialActionKind.LIKE_THUMB ->
            SpatialActionPalette(
                primary = Color(0xFFFF6E9B),
                secondary = Color(0xFF72CEFF),
                glow = Color(0xFFFF88AD),
                peakZDp = 26f,
                durationMs = 480,
            )
        SpatialActionKind.COIN_GOLD ->
            SpatialActionPalette(
                primary = Color(0xFFFFCA45),
                secondary = Color(0xFFFFF0A8),
                glow = Color(0xFFFFB72B),
                peakZDp = 32f,
                durationMs = 680,
            )
        SpatialActionKind.STAR_COLLECT ->
            SpatialActionPalette(
                primary = Color(0xFFFFC847),
                secondary = Color(0xFF8BE2FF),
                glow = Color(0xFFFFDA75),
                peakZDp = 30f,
                durationMs = 580,
            )
        SpatialActionKind.TRIPLE_COMBO ->
            SpatialActionPalette(
                primary = Color(0xFFFF6B9D),
                secondary = Color(0xFFFFCE4E),
                glow = Color(0xFFFFA566),
                peakZDp = 36f,
                durationMs = 740,
            )
    }

/**
 * Icon wrapper that pops forward along true stereoscopic `+Z` (`zOffset`) with elastic 3D tilt/spin
 * whenever `triggerSeq` increments, without disturbing sibling layout or clipping hover bounds.
 */
@Composable
fun SpatialActionIcon(
    icon: ImageVector,
    color: Color,
    size: Dp,
    kind: SpatialActionKind,
    triggerSeq: Int,
    delayMs: Long = 0L,
    contentDescription: String? = null,
) {
    val palette = remember(kind) { paletteForSpatialAction(kind) }
    val anim = remember { Animatable(0f) }
    var animating by remember { mutableStateOf(false) }

    LaunchedEffect(triggerSeq) {
        if (triggerSeq <= 0) return@LaunchedEffect
        if (delayMs > 0L) delay(delayMs)
        animating = true
        anim.snapTo(0f)
        anim.animateTo(
            targetValue = 1f,
            animationSpec = composeTween(durationMillis = palette.durationMs, easing = LinearEasing),
        )
        animating = false
    }

    val p = if (animating) anim.value else 0f
    val zDp = if (animating) computeSpatialZPopDp(p, palette.peakZDp) else 0f
    val scale = if (animating) computeSpatialIconScale(p, peakScale = if (kind == SpatialActionKind.TRIPLE_COMBO) 1.40f else 1.32f) else 1f
    val rotZ =
        when {
            !animating -> 0f
            kind == SpatialActionKind.LIKE_THUMB -> (-18f * sin(p * PI * 1.5).toFloat() * (1f - p))
            kind == SpatialActionKind.FAVORITE_HEART -> (-10f * sin(p * PI * 2.0).toFloat() * (1f - p))
            kind == SpatialActionKind.STAR_COLLECT -> 360f * (1f - (1f - p) * (1f - p) * (1f - p))
            else -> 0f
        }
    val rotY =
        when {
            !animating -> 0f
            kind == SpatialActionKind.COIN_GOLD -> 360f * (1f - (1f - p) * (1f - p))
            kind == SpatialActionKind.TRIPLE_COMBO -> 360f * (1f - (1f - p) * (1f - p) * (1f - p))
            else -> 0f
        }

    // Reserve non-clipping 12dp inner halo only while zOffset is active; keep layout size strictly `size`.
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier.requiredSize(size + 22.dp)
                .let { base ->
                    if (zDp > 0.25f) base.zOffset { zDp.dp.toPx() } else base
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    rotationZ = rotZ
                    rotationY = rotY
                    cameraDistance = 14f * density
                },
            contentAlignment = Alignment.Center,
        ) {
            Glyph(icon, contentDescription, color, size)
        }
    }
}

/**
 * Unclipped, non-interactive stereoscopic burst layer (`+18 dp` expanding optical ring + specular
 * sweep, `+34 dp` floating stardust/sparks, and optional `+42 dp` 3D Y-spinning golden coin toss).
 * Renders ZERO nodes when idle (`triggerSeq == 0` or animation completed).
 */
@Composable
fun SpatialActionBurstLayer(
    kind: SpatialActionKind,
    triggerSeq: Int,
    coinCount: Int = 1,
    delayMs: Long = 0L,
    compact: Boolean = false,
) {
    if (triggerSeq <= 0) return
    val palette = remember(kind) { paletteForSpatialAction(kind) }
    val anim = remember { Animatable(0f) }
    var active by remember { mutableStateOf(false) }

    LaunchedEffect(triggerSeq) {
        if (delayMs > 0L) delay(delayMs)
        active = true
        anim.snapTo(0f)
        anim.animateTo(
            targetValue = 1f,
            animationSpec = composeTween(durationMillis = palette.durationMs, easing = LinearEasing),
        )
        active = false
    }

    if (!active) return
    val p = anim.value
    val canvasW = if (compact) 118.dp else 152.dp
    val canvasH = if (compact) 98.dp else 132.dp
    val particleCount =
        when (kind) {
            SpatialActionKind.TRIPLE_COMBO -> 10
            SpatialActionKind.FAVORITE_HEART,
            SpatialActionKind.STAR_COLLECT -> 8
            else -> 7
        }

    // Depth plane 1 (+18 dp): Expanding luminous optical halo ring & radial soft bloom
    Box(
        Modifier.requiredSize(canvasW, canvasH)
            .zOffset { 18.dp.toPx() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.requiredSize(canvasW, canvasH)) {
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val maxR = size.minDimension * 0.44f
            val ringEase = 1f - (1f - p) * (1f - p) * (1f - p)
            val ringR = maxR * (0.24f + 0.76f * ringEase)
            val ringAlpha = ((1f - p) * 0.85f).coerceIn(0f, 1f)
            if (ringAlpha > 0.01f) {
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    palette.glow.copy(alpha = ringAlpha * 0.34f),
                                    palette.primary.copy(alpha = ringAlpha * 0.10f),
                                    Color.Transparent,
                                ),
                            center = c,
                            radius = ringR * 1.25f,
                        ),
                    radius = ringR * 1.25f,
                    center = c,
                )
                drawCircle(
                    color = palette.primary.copy(alpha = ringAlpha),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = (2.6.dp.toPx() * (1f - 0.65f * p)).coerceAtLeast(0.7f)),
                )
                if (kind == SpatialActionKind.TRIPLE_COMBO || kind == SpatialActionKind.STAR_COLLECT) {
                    val outerR = maxR * (0.18f + 0.94f * ringEase)
                    drawCircle(
                        color = palette.secondary.copy(alpha = ringAlpha * 0.72f),
                        radius = outerR,
                        center = c,
                        style = Stroke(width = (1.5.dp.toPx() * (1f - 0.5f * p)).coerceAtLeast(0.5f)),
                    )
                }
            }
        }
    }

    // Depth plane 2 (+34 dp): Foreground stereoscopic star & ember sparks floating in front of button
    Box(
        Modifier.requiredSize(canvasW, canvasH)
            .zOffset { 34.dp.toPx() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.requiredSize(canvasW, canvasH)) {
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val maxR = size.minDimension * 0.45f
            for (idx in 0 until particleCount) {
                val pose = computeSpatialParticlePose(p, idx, particleCount, maxR)
                if (pose.alpha <= 0.02f) continue
                val pos = Offset(c.x + pose.offsetXPx, c.y + pose.offsetYPx)
                val col = if (idx % 2 == 0) palette.primary else palette.secondary
                val radPx = pose.radiusPx * density
                if (pose.isStar) {
                    rotate(degrees = pose.rotationDeg, pivot = pos) {
                        val path =
                            Path().apply {
                                val rOut = radPx * 1.35f
                                val rIn = radPx * 0.38f
                                for (k in 0 until 8) {
                                    val r = if (k % 2 == 0) rOut else rIn
                                    val a = k * (PI / 4.0)
                                    val px = pos.x + (cos(a) * r).toFloat()
                                    val py = pos.y + (sin(a) * r).toFloat()
                                    if (k == 0) moveTo(px, py) else lineTo(px, py)
                                }
                                close()
                            }
                        drawPath(path, color = col.copy(alpha = pose.alpha))
                    }
                } else {
                    drawCircle(
                        color = col.copy(alpha = pose.alpha * 0.92f),
                        radius = radPx,
                        center = pos,
                    )
                }
            }
        }
    }

    // Depth plane 3 (Dynamic +Z up to +42 dp): 3D Y-spinning golden coin toss for Coin / Triple Combo
    if (kind == SpatialActionKind.COIN_GOLD || kind == SpatialActionKind.TRIPLE_COMBO) {
        val coins = if (kind == SpatialActionKind.COIN_GOLD) coinCount.coerceIn(1, 2) else 2
        for (cIdx in 0 until coins) {
            val subStart = cIdx * 0.14f
            val subP = ((p - subStart) / (1f - subStart)).coerceIn(0f, 1f)
            if (subP <= 0.001f || subP >= 0.999f) continue
            val coinPose =
                computeSpatialCoinArc(
                    progress = subP,
                    peakYDp = if (compact) 34f else 46f,
                    peakZDp = if (compact) 34f else 44f,
                )
            val spreadXDp =
                if (coins == 1) 0f
                else (if (cIdx == 0) -14f else 14f) * sin(subP * PI * 0.85).toFloat()
            Box(
                Modifier.requiredSize(36.dp)
                    .zOffset { coinPose.zDp.dp.toPx() }
                    .graphicsLayer {
                        translationX = spreadXDp.dp.toPx()
                        translationY = coinPose.offsetYDp.dp.toPx()
                        rotationY = coinPose.rotationYDeg
                        scaleX = coinPose.scale
                        scaleY = coinPose.scale
                        alpha = coinPose.alpha
                        cameraDistance = 12f * density
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.requiredSize(22.dp)) {
                    val r = size.minDimension * 0.46f
                    val center = Offset(size.width * 0.5f, size.height * 0.5f)
                    drawCircle(
                        brush =
                            Brush.linearGradient(
                                colors = listOf(Color(0xFFFFF3B0), Color(0xFFFFC338), Color(0xFFD98A00)),
                                start = Offset(0f, 0f),
                                end = Offset(size.width, size.height),
                            ),
                        radius = r,
                        center = center,
                    )
                    drawCircle(
                        color = Color(0xFFFFFAE0).copy(alpha = 0.88f),
                        radius = r,
                        center = center,
                        style = Stroke(width = 1.6.dp.toPx()),
                    )
                    // Inner Bilibili coin emblem ring & center bar
                    drawCircle(
                        color = Color(0xFF9E5A00).copy(alpha = 0.55f),
                        radius = r * 0.62f,
                        center = center,
                        style = Stroke(width = 1.1.dp.toPx()),
                    )
                    drawLine(
                        color = Color(0xFFFFF7D1),
                        start = Offset(center.x, center.y - r * 0.34f),
                        end = Offset(center.x, center.y + r * 0.34f),
                        strokeWidth = 1.8.dp.toPx(),
                    )
                }
            }
        }
    }
}
