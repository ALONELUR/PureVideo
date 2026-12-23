package dev.njzy.purevideo.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.PicoTheme
import dev.njzy.purevideo.player.HdrBadgeKind

private val cinemaBadgeShape = RoundedCornerShape(4.5.dp)
private val cinemaBadgeBg = Color.White.copy(alpha = 0.06f)
private val cinemaBadgeBorder = Color.White.copy(alpha = 0.24f)
private val cinemaBadgeFg = Color.White.copy(alpha = 0.88f)

/**
 * Pure Apple TV+ / Infuse / VisionOS-grade monochrome cinema technical micro-badge:
 * Uniform 18dp height, 4.5dp corner radius, restrained 6% translucent fill, 0.75dp 24% hairline,
 * and crisp silver-white typography — zero gaudy saturated boxes.
 */
@Composable
fun CinemaResolutionBadge(label: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(18.dp)
            .clip(cinemaBadgeShape)
            .background(cinemaBadgeBg)
            .border(0.75.dp, cinemaBadgeBorder, cinemaBadgeShape)
            .padding(horizontal = 5.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        PVText(
            label,
            style =
                PicoTheme.typography.labelMedium.copy(
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.55.sp,
                    fontFeatureSettings = "tnum",
                ),
            color = cinemaBadgeFg,
        )
    }
}

/** Cinema-grade monochrome HDR / Dolby Vision micro-badge with official-proportion solid Double-D. */
@Composable
fun CinemaHdrBadge(kind: HdrBadgeKind, modifier: Modifier = Modifier) {
    if (kind == HdrBadgeKind.NONE) return
    when (kind) {
        HdrBadgeKind.DOLBY_VISION -> {
            val fg = Color.White.copy(alpha = 0.90f)
            Row(
                modifier
                    .height(18.dp)
                    .clip(cinemaBadgeShape)
                    .background(cinemaBadgeBg)
                    .border(0.75.dp, cinemaBadgeBorder, cinemaBadgeShape)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Image(
                    imageVector = PVIcons.DolbyDoubleD,
                    contentDescription = "Dolby Vision",
                    colorFilter = ColorFilter.tint(fg),
                    modifier = Modifier.size(13.5.dp, 8.5.dp),
                )
                PVText(
                    "VISION",
                    style =
                        PicoTheme.typography.labelMedium.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.7.sp,
                        ),
                    color = fg,
                )
            }
        }
        HdrBadgeKind.HDR_VIVID -> {
            Row(
                modifier
                    .height(18.dp)
                    .clip(cinemaBadgeShape)
                    .background(cinemaBadgeBg)
                    .border(0.75.dp, cinemaBadgeBorder, cinemaBadgeShape)
                    .padding(horizontal = 5.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.5.dp),
            ) {
                PVText(
                    "HDR",
                    style =
                        PicoTheme.typography.labelMedium.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.45.sp,
                        ),
                    color = cinemaBadgeFg,
                )
                PVText(
                    "Vivid",
                    style =
                        PicoTheme.typography.labelMedium.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            fontStyle = FontStyle.Italic,
                            letterSpacing = 0.25.sp,
                        ),
                    color = Color.White.copy(alpha = 0.80f),
                )
            }
        }
        HdrBadgeKind.HDR10_PLUS -> CinemaResolutionBadge("HDR10+", modifier)
        HdrBadgeKind.HDR10 -> CinemaResolutionBadge("HDR10", modifier)
        HdrBadgeKind.HLG -> CinemaResolutionBadge("HLG", modifier)
        HdrBadgeKind.NONE -> Unit
    }
}

/** Cinema-grade monochrome Dolby Atmos micro-badge with solid Double-D mark. */
@Composable
fun CinemaAtmosBadge(modifier: Modifier = Modifier) {
    val fg = Color.White.copy(alpha = 0.90f)
    Row(
        modifier
            .height(18.dp)
            .clip(cinemaBadgeShape)
            .background(cinemaBadgeBg)
            .border(0.75.dp, cinemaBadgeBorder, cinemaBadgeShape)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Image(
            imageVector = PVIcons.DolbyDoubleD,
            contentDescription = "Dolby Atmos",
            colorFilter = ColorFilter.tint(fg),
            modifier = Modifier.size(13.5.dp, 8.5.dp),
        )
        PVText(
            "ATMOS",
            style =
                PicoTheme.typography.labelMedium.copy(
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.7.sp,
                ),
            color = fg,
        )
    }
}

/** Cinema-grade monochrome 3D / 3D MVC stereoscopic micro-badge (subtle warm highlight only on eye-swap warning). */
@Composable
fun Cinema3dBadge(label: String, warning: Boolean = false, modifier: Modifier = Modifier) {
    val bg = if (warning) PVColors.gold.copy(alpha = 0.14f) else cinemaBadgeBg
    val border = if (warning) PVColors.gold.copy(alpha = 0.44f) else cinemaBadgeBorder
    val fg = if (warning) PVColors.gold else cinemaBadgeFg
    Box(
        modifier
            .height(18.dp)
            .clip(cinemaBadgeShape)
            .background(bg)
            .border(0.75.dp, border, cinemaBadgeShape)
            .padding(horizontal = 5.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        PVText(
            label,
            style =
                PicoTheme.typography.labelMedium.copy(
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5.sp,
                ),
            color = fg,
        )
    }
}

/**
 * Apple TV+ / LG OLED-inspired top-right cinema activation toast shown briefly (~4s)
 * when Dolby Vision, Dolby Atmos, HDR Vivid, HDR10+/HDR10/HLG, or 3D MVC engages.
 */
@Composable
fun CinemaActivationToast(
    hdrKind: HdrBadgeKind,
    hasAtmos: Boolean,
    isMvc3d: Boolean,
    modifier: Modifier = Modifier,
) {
    val showHdr = hdrKind != HdrBadgeKind.NONE
    val show3d = isMvc3d && !showHdr
    if (!showHdr && !hasAtmos && !show3d) return
    val shape = RoundedCornerShape(9.dp)
    val fg = Color.White.copy(alpha = 0.94f)
    Row(
        modifier
            .clip(shape)
            .background(Color(0xB807080B))
            .border(0.75.dp, Color.White.copy(alpha = 0.24f), shape)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (showHdr) {
            when (hdrKind) {
                HdrBadgeKind.DOLBY_VISION -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.5.dp),
                    ) {
                        Image(
                            imageVector = PVIcons.DolbyDoubleD,
                            contentDescription = "Dolby Vision 已激活",
                            colorFilter = ColorFilter.tint(fg),
                            modifier = Modifier.size(18.dp, 11.5.dp),
                        )
                        PVText(
                            "VISION",
                            style =
                                PicoTheme.typography.titleSmall.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.25.sp,
                                ),
                            color = fg,
                        )
                    }
                }
                HdrBadgeKind.HDR_VIVID -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                    ) {
                        PVText(
                            "HDR",
                            style =
                                PicoTheme.typography.titleSmall.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp,
                                ),
                            color = fg,
                        )
                        PVText(
                            "Vivid",
                            style =
                                PicoTheme.typography.titleSmall.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontStyle = FontStyle.Italic,
                                    letterSpacing = 0.3.sp,
                                ),
                            color = Color.White.copy(alpha = 0.84f),
                        )
                    }
                }
                HdrBadgeKind.HDR10_PLUS ->
                    PVText(
                        "HDR10+",
                        style =
                            PicoTheme.typography.titleSmall.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.75.sp,
                                fontFeatureSettings = "tnum",
                            ),
                        color = fg,
                    )
                HdrBadgeKind.HDR10 ->
                    PVText(
                        "HDR10",
                        style =
                            PicoTheme.typography.titleSmall.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.75.sp,
                                fontFeatureSettings = "tnum",
                            ),
                        color = fg,
                    )
                HdrBadgeKind.HLG ->
                    PVText(
                        "HLG",
                        style =
                            PicoTheme.typography.titleSmall.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                            ),
                        color = fg,
                    )
                HdrBadgeKind.NONE -> Unit
            }
        } else if (show3d) {
            PVText(
                "3D MVC",
                style =
                    PicoTheme.typography.titleSmall.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.85.sp,
                    ),
                color = fg,
            )
        }

        if ((showHdr || show3d) && hasAtmos) {
            Box(
                Modifier.width(0.75.dp)
                    .height(13.dp)
                    .background(Color.White.copy(alpha = 0.24f))
            )
        }

        if (hasAtmos) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Image(
                    imageVector = PVIcons.DolbyDoubleD,
                    contentDescription = "Dolby Atmos 已激活",
                    colorFilter = ColorFilter.tint(fg),
                    modifier = Modifier.size(16.5.dp, 10.5.dp),
                )
                PVText(
                    "ATMOS",
                    style =
                        PicoTheme.typography.titleSmall.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.15.sp,
                        ),
                    color = fg,
                )
            }
        }
    }
}

/**
 * Unified cinema technical micro-badge shared across Library Home Hero, Movie/Series Detail,
 * File Browser rows/cards, and Player HUD — routes recognized HDR/Atmos/3D tokens through the
 * exact same monochrome silver-white visual language.
 */
@Composable
fun FormatBadge(label: String, modifier: Modifier = Modifier) {
    val clean = label.trim()
    when (clean.uppercase()) {
        "DV",
        "DOLBY VISION" -> CinemaHdrBadge(HdrBadgeKind.DOLBY_VISION, modifier)
        "HDR VIVID" -> CinemaHdrBadge(HdrBadgeKind.HDR_VIVID, modifier)
        "HDR10+" -> CinemaHdrBadge(HdrBadgeKind.HDR10_PLUS, modifier)
        "HDR10",
        "HDR" -> CinemaHdrBadge(HdrBadgeKind.HDR10, modifier)
        "HLG" -> CinemaHdrBadge(HdrBadgeKind.HLG, modifier)
        "ATMOS",
        "DOLBY ATMOS" -> CinemaAtmosBadge(modifier)
        "3D",
        "3D MVC" -> Cinema3dBadge(clean.uppercase(), warning = false, modifier = modifier)
        else -> CinemaResolutionBadge(clean, modifier)
    }
}
