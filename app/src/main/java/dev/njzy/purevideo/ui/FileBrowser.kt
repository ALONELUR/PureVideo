package dev.njzy.purevideo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween as composeTween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.SpatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.hover.spatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.tween
import dev.njzy.purevideo.core.model.Entry
import dev.njzy.purevideo.core.model.FileViewMode
import dev.njzy.purevideo.core.offline.OfflineTask
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

internal fun formatDisplayFileName(rawName: String, isFolder: Boolean): String {
    val trimmed = rawName.trim()
    if (trimmed.isEmpty()) return trimmed
    val base =
        if (isFolder) trimmed
        else trimmed.substringBeforeLast('.').ifBlank { trimmed }
    // Replace underscores and dots with spaces so long release names wrap cleanly
    // while preserving audio/version decimals (e.g. 5.1, 7.1, 2.0) and H.264 / H.265.
    val spaced =
        base
            .replace('_', ' ')
            .replace(Regex("""(?<!\b\d)\.(?!\d\b)|(?<=\b\d)\.(?!\d\b)|(?<!\b\d)\.(?=\d\b)"""), " ")
            .replace(Regex("""(?i)\b([Hh])\s+(26[45])\b"""), "$1.$2")
            .replace(Regex("""\s+"""), " ")
            .trim()
    return spaced.ifBlank { base }
}

private fun formatFileSize(bytes: Long): String =
    when {
        bytes >= 1073741824L -> String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1048576L -> "${bytes / 1048576L} MB"
        bytes >= 1024L -> "${bytes / 1024L} KB"
        bytes > 0L -> "$bytes B"
        else -> ""
    }

internal fun formatFileDate(timeMs: Long): String {
    if (timeMs <= 0L) return ""
    return runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timeMs))
    }.getOrDefault("")
}

private val FILE_3D_NAME_REGEX =
    Regex("""(?i)(?:^|[.\s_\-\[(])(3D|MVC|HSBS|FSBS|HOU|FOU)(?:[.\s_\-\])]|$)""")

internal fun detectFileBadges(e: Entry): List<String> {
    if (e.folder) return emptyList()
    val out = ArrayList<String>(2)
    if (FILE_3D_NAME_REGEX.containsMatchIn(e.name)) out += "3D"
    val ext = e.name.substringAfterLast('.', "").uppercase(Locale.US)
    if (e.iso || ext == "ISO") {
        out += "ISO"
    } else if (ext.isNotBlank() && ext.length <= 5) {
        out += ext
    }
    return out.distinct().take(2)
}

internal fun computeFileGridColumns(windowWidthDp: Float): Int =
    ((windowWidthDp - 64f) / 255f).toInt().coerceIn(2, 6)

/** Pure JVM pagination trigger guard shared by Bilibili and Media Server infinite scrolling. */
internal fun shouldTriggerAutoLoadMore(
    lastVisibleRowIndex: Int,
    totalRowCount: Int,
    hasMore: Boolean,
    loadingMore: Boolean,
    refreshing: Boolean,
    busy: Boolean,
    loadMoreError: Boolean,
    prefetchAheadRows: Int = 2,
): Boolean {
    if (!hasMore || loadingMore || refreshing || busy || loadMoreError) return false
    if (totalRowCount <= 0 || lastVisibleRowIndex < 0) return false
    val threshold = (totalRowCount - 1 - prefetchAheadRows.coerceAtLeast(1)).coerceAtLeast(0)
    return lastVisibleRowIndex >= threshold
}

/** Pure JVM pull-to-refresh progress [0f..1f] mapper. */
internal fun computePullIndicatorProgress(pullPx: Float, triggerPx: Float): Float {
    if (!pullPx.isFinite() || !triggerPx.isFinite() || triggerPx <= 1f) return 0f
    return (pullPx / triggerPx).coerceIn(0f, 1f)
}

/** Compact smoked-glass List / Grid segmented icon toggle for SMB / WebDAV / SAF file browsers. */
@Composable
internal fun FileViewModeToggle(
    mode: FileViewMode,
    onSelect: (FileViewMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            Triple(FileViewMode.LIST, PVIcons.ViewList, "列表视图"),
            Triple(FileViewMode.GRID, PVIcons.ViewGrid, "网格视图"),
        ).forEach { (itemMode, icon, label) ->
            val selected = mode == itemMode
            val segShape = RoundedCornerShape(8.dp)
            val group = remember { SpatialHoverEffectGroup.obtain() }
            Box(
                Modifier.size(width = 36.dp, height = 30.dp)
                    .spatialHoverEffectGroup(group)
                    .silentClick(label) { onSelect(itemMode) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.matchParentSize()
                        .clip(segShape)
                        .background(if (selected) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                        .let {
                            if (selected) it.border(0.5.dp, Color.White.copy(alpha = 0.22f), segShape)
                            else it
                        }
                )
                if (!selected) {
                    Box(
                        Modifier.matchParentSize()
                            .spatialHoverEffect {
                                animation(tween(durationMillis = 135, easing = FastOutSlowInEasing)) {
                                    alpha(if (it.isActive) 1f else 0f)
                                }
                            }
                            .clip(segShape)
                            .background(Color.White.copy(alpha = 0.10f))
                    )
                }
                Glyph(
                    icon,
                    label = label,
                    color = Color.White.copy(alpha = if (selected) 0.96f else 0.56f),
                    size = 16.dp,
                )
            }
        }
    }
}

@Composable
internal fun FileListRow(
    e: Entry,
    showTopDivider: Boolean,
    offlineTask: OfflineTask? = null,
    onDownload: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val rowGroup = remember { SpatialHoverEffectGroup.obtain() }
    val rowShape = RoundedCornerShape(13.dp)
    val badges = remember(e.name, e.iso, e.folder) { detectFileBadges(e) }
    val dateText = remember(e.time) { formatFileDate(e.time) }
    val sizeText = remember(e.size) { formatFileSize(e.size) }
    val is3d = !e.folder && "3D" in badges

    Column(Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            HairlineHorizontalDivider(Modifier.padding(horizontal = 44.dp))
        }
        Box(
            Modifier.padding(horizontal = 32.dp, vertical = 2.dp)
                .fillMaxWidth()
                .spatialHoverEffectGroup(rowGroup)
                .silentClick(e.name, onClick)
        ) {
            Box(
                Modifier.matchParentSize()
                    .spatialHoverEffect {
                        animation(tween(durationMillis = 140, easing = FastOutSlowInEasing)) {
                            alpha(if (it.isActive) 1f else 0f)
                        }
                    }
                    .clip(rowShape)
                    .background(Color.White.copy(alpha = 0.09f))
            )
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    Modifier.size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            when {
                                e.folder -> PVColors.accentSoft
                                e.iso || is3d -> Color.White.copy(alpha = 0.11f)
                                else -> Color.White.copy(alpha = 0.07f)
                            }
                        )
                        .border(
                            0.5.dp,
                            when {
                                e.folder -> PVColors.accent.copy(alpha = 0.24f)
                                else -> Color.White.copy(alpha = 0.10f)
                            },
                            RoundedCornerShape(11.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(
                        when {
                            e.folder -> icons.Folder
                            e.iso -> PVIcons.DiscIso
                            else -> icons.PlayArrow
                        },
                        color =
                            when {
                                e.folder -> PVColors.accent
                                else -> Color.White.copy(alpha = 0.90f)
                            },
                        size = 20.dp,
                    )
                }
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    PVText(
                        formatDisplayFileName(e.name, e.folder),
                        style =
                            PicoTheme.typography.titleMedium.copy(
                                fontSize = 14.5.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        maxLines = 2,
                    )
                    if (!e.folder && e.subs.isNotEmpty()) {
                        PVText(
                            "含 ${e.subs.size} 个同目录外挂字幕",
                            style = PicoTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                            color = PVColors.textTertiary,
                        )
                    }
                }
                if (!e.folder) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        badges.forEach { FormatBadge(it) }
                    }
                    if (dateText.isNotBlank()) {
                        PVText(
                            dateText,
                            modifier = Modifier.widthIn(min = 78.dp),
                            style =
                                PicoTheme.typography.bodySmall.copy(
                                    fontSize = 12.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                            color = PVColors.textTertiary,
                            textAlign = TextAlign.End,
                        )
                    }
                    if (sizeText.isNotBlank()) {
                        PVText(
                            sizeText,
                            modifier = Modifier.widthIn(min = 74.dp),
                            style =
                                PicoTheme.typography.bodySmall.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                ),
                            color = PVColors.textSecondary,
                            textAlign = TextAlign.End,
                        )
                    }
                    if (onDownload != null) {
                        OfflineDownloadStatusOrb(
                            task = offlineTask,
                            onClick = onDownload,
                            size = 30.dp,
                            iconSize = 14.dp,
                            subtle = true,
                            idleLabel = "离线缓存 ${e.name}",
                        )
                    }
                } else {
                    if (dateText.isNotBlank()) {
                        PVText(
                            dateText,
                            style =
                                PicoTheme.typography.bodySmall.copy(
                                    fontSize = 12.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                            color = PVColors.textTertiary,
                        )
                    }
                    Glyph(
                        icons.KeyboardArrowRight,
                        color = PVColors.textTertiary,
                        size = 18.dp,
                    )
                }
            }
        }
    }
}

@Composable
internal fun FileGridCard(
    e: Entry,
    modifier: Modifier = Modifier,
    offlineTask: OfflineTask? = null,
    onDownload: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val hoverGroup = remember { SpatialHoverEffectGroup.obtain() }
    val cardShape = RoundedCornerShape(16.dp)
    val badges = remember(e.name, e.iso, e.folder) { detectFileBadges(e) }
    val dateText = remember(e.time) { formatFileDate(e.time) }
    val sizeText = remember(e.size) { formatFileSize(e.size) }

    Box(
        modifier
            .spatialHoverEffectGroup(hoverGroup)
            .silentClick(e.name, onClick)
            .padding(3.dp)
            .spatialHoverEffect {
                animation(tween(durationMillis = 155, easing = FastOutSlowInEasing)) {
                    scale(if (it.isActive) 1.035f else 1f)
                }
            }
    ) {
        Column(
            Modifier.fillMaxWidth()
                .clip(cardShape)
                .background(Color.White.copy(alpha = 0.055f))
                .border(0.75.dp, PVColors.cardRim, cardShape)
        ) {
            // Top cinema visual stage
            Box(
                Modifier.fillMaxWidth()
                    .height(114.dp)
                    .background(
                        Brush.linearGradient(
                            if (e.folder) listOf(Color(0xFF141C24), Color(0xFF0C1016))
                            else listOf(Color(0xFF17181E), Color(0xFF0B0C10))
                        )
                    )
            ) {
                Box(
                    Modifier.size(52.dp)
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(15.dp))
                        .background(
                            if (e.folder) PVColors.accent.copy(alpha = 0.16f)
                            else Color.White.copy(alpha = 0.08f)
                        )
                        .border(
                            0.75.dp,
                            if (e.folder) PVColors.accent.copy(alpha = 0.30f)
                            else Color.White.copy(alpha = 0.16f),
                            RoundedCornerShape(15.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(
                        when {
                            e.folder -> icons.Folder
                            e.iso -> PVIcons.DiscIso
                            else -> icons.PlayArrow
                        },
                        color = if (e.folder) PVColors.accent else Color.White.copy(alpha = 0.92f),
                        size = 26.dp,
                    )
                }
                if (badges.isNotEmpty()) {
                    Row(
                        Modifier.align(Alignment.TopStart).padding(9.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        badges.forEach { FormatBadge(it) }
                    }
                }
                val cornerTag = if (e.folder) "文件夹" else sizeText
                if (cornerTag.isNotBlank()) {
                    Box(
                        Modifier.align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xB808090B))
                            .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.5.dp)
                    ) {
                        PVText(
                            cornerTag,
                            style =
                                PicoTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                ),
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }
                }
            }

            // Bottom metadata block
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = formatDisplayFileName(e.name, e.folder),
                    color = Color.White.copy(alpha = 0.94f),
                    style =
                        PicoTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 18.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val subMeta =
                    buildList {
                        if (dateText.isNotBlank()) add(dateText)
                        if (!e.folder && e.subs.isNotEmpty()) add("外挂字幕 ×${e.subs.size}")
                    }.joinToString(" · ")
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PVText(
                        subMeta.ifBlank { if (e.folder) "点击进入目录" else "视频文件" },
                        modifier = Modifier.weight(1f),
                        style =
                            PicoTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontFeatureSettings = "tnum",
                            ),
                        color = PVColors.textTertiary,
                        maxLines = 1,
                    )
                    if (!e.folder && onDownload != null) {
                        OfflineDownloadStatusOrb(
                            task = offlineTask,
                            onClick = onDownload,
                            size = 24.dp,
                            iconSize = 12.5.dp,
                            subtle = true,
                            idleLabel = "离线缓存 ${e.name}",
                        )
                    }
                }
            }
        }
        // Specular eye-gaze hover rim matching card corner radius
        Box(
            Modifier.matchParentSize()
                .spatialHoverEffect {
                    animation(tween(durationMillis = 150, easing = FastOutSlowInEasing)) {
                        alpha(if (it.isActive) 1f else 0f)
                    }
                }
                .clip(cardShape)
                .border(BorderStroke(1.5.dp, cardHoverRimBrush), cardShape)
        )
    }
}

/**
 * Spatial overscroll pull-to-refresh container using Compose NestedScrollConnection:
 * - Zero dependency on Material3; zero conflict with TopNavBar or LazyColumn scrolling.
 * - Pull down at top of Bilibili feed to reveal a floating Neutral Smoked Glass orb with smooth
 *   progress arc; release past threshold to refresh (and fetch a fresh recommendation batch).
 */
@Composable
internal fun SpatialPullToRefreshBox(
    enabled: Boolean,
    isRefreshing: Boolean,
    refreshLabel: String,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val triggerPx = with(density) { 82.dp.toPx() }
    val maxPullPx = with(density) { 126.dp.toPx() }
    val restPx = with(density) { 56.dp.toPx() }
    val pullAnim = remember { Animatable(0f) }
    val liveEnabled by rememberUpdatedState(enabled)
    val liveRefreshing by rememberUpdatedState(isRefreshing)
    val liveOnRefresh by rememberUpdatedState(onRefresh)

    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            pullAnim.animateTo(restPx, composeTween(180, easing = FastOutSlowInEasing))
        } else {
            pullAnim.animateTo(0f, composeTween(220, easing = FastOutSlowInEasing))
        }
    }

    val nestedConnection =
        remember(triggerPx, maxPullPx, restPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (!liveEnabled || liveRefreshing || source != NestedScrollSource.UserInput) {
                        return Offset.Zero
                    }
                    // Consume upward scroll back toward 0 while indicator is currently pulled open
                    if (available.y < 0f && pullAnim.value > 0.5f) {
                        val next = (pullAnim.value + available.y * 0.55f).coerceAtLeast(0f)
                        val consumedY = (next - pullAnim.value) / 0.55f
                        scope.launch { pullAnim.snapTo(next) }
                        return Offset(0f, consumedY)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (!liveEnabled || liveRefreshing || source != NestedScrollSource.UserInput) {
                        return Offset.Zero
                    }
                    if (available.y > 0f) {
                        val next = (pullAnim.value + available.y * 0.50f).coerceIn(0f, maxPullPx)
                        scope.launch { pullAnim.snapTo(next) }
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (!liveEnabled) return Velocity.Zero
                    if (liveRefreshing) return Velocity.Zero
                    val cur = pullAnim.value
                    if (cur >= triggerPx) {
                        liveOnRefresh()
                        pullAnim.animateTo(restPx, composeTween(180, easing = FastOutSlowInEasing))
                        return Velocity(0f, available.y)
                    } else if (cur > 0.5f) {
                        pullAnim.animateTo(0f, composeTween(200, easing = FastOutSlowInEasing))
                        return Velocity(0f, available.y)
                    }
                    return Velocity.Zero
                }
            }
        }

    Box(modifier.nestedScroll(nestedConnection)) {
        content()
        val pullPx = pullAnim.value
        if (enabled && (isRefreshing || pullPx > 4f)) {
            val progress = computePullIndicatorProgress(pullPx, triggerPx)
            val offsetYDp = with(density) { (pullPx * 0.62f).coerceIn(6f, 68f).toDp() }
            val readyToRelease = progress >= 0.98f
            val hintText =
                when {
                    isRefreshing -> "正在刷新…"
                    readyToRelease -> "松手$refreshLabel"
                    else -> "下拉$refreshLabel"
                }
            Row(
                Modifier.align(Alignment.TopCenter)
                    .padding(top = offsetYDp)
                    .graphicsLayer { alpha = if (isRefreshing) 1f else (progress * 1.4f).coerceIn(0f, 1f) }
                    .obsidianGlass(CircleShape, PVColors.hudCapsuleGradient)
                    .padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isRefreshing) {
                    CometSpinner(size = 18.dp, strokeWidth = 2.dp)
                } else {
                    Canvas(Modifier.size(18.dp)) {
                        val strokePx = 2.dp.toPx()
                        drawCircle(
                            color = Color.White.copy(alpha = 0.16f),
                            style = Stroke(width = strokePx),
                        )
                        drawArc(
                            color = if (readyToRelease) PVColors.accent else Color.White.copy(alpha = 0.90f),
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }
                PVText(
                    hintText,
                    style =
                        PicoTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    color = if (readyToRelease && !isRefreshing) PVColors.accent else Color.White.copy(alpha = 0.90f),
                )
            }
        }
    }
}
