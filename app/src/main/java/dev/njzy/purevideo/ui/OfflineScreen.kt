package dev.njzy.purevideo.ui

import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.SpatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.hover.spatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.tween
import dev.njzy.purevideo.core.model.Entry
import dev.njzy.purevideo.core.offline.OfflineStatus
import dev.njzy.purevideo.core.offline.OfflineTask
import dev.njzy.purevideo.core.offline.computeProgressPercent
import dev.njzy.purevideo.core.offline.formatNotificationBody
import dev.njzy.purevideo.core.offline.formatOfflineBytes
import dev.njzy.purevideo.core.offline.formatOfflineSpeed

/**
 * Restrained monochrome dark-glass circular download trigger & status indicator:
 * - Idle: monochrome `↓` icon.
 * - Downloading / Queued: miniature circular progress ring around the orb.
 * - Paused / Failed: muted ring with resume/retry affordance.
 * - Completed: restrained monochrome checkmark.
 */
@Composable
internal fun OfflineDownloadStatusOrb(
    task: OfflineTask?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconSize: Dp = 17.dp,
    subtle: Boolean = false,
    idleLabel: String = "离线缓存",
) {
    val group = remember { SpatialHoverEffectGroup.obtain() }
    val status = task?.status
    val pct =
        if (task != null && task.totalBytes > 0L) computeProgressPercent(task.downloadedBytes, task.totalBytes)
        else 0
    val label =
        when (status) {
            OfflineStatus.DOWNLOADING -> "下载中 $pct% · 查看离线任务"
            OfflineStatus.QUEUED -> "排队缓存中 · 查看离线任务"
            OfflineStatus.PAUSED -> "已暂停 $pct% · 点击继续或查看"
            OfflineStatus.FAILED -> "缓存失败 · 点击重试"
            OfflineStatus.COMPLETED -> "已离线缓存 · 查看离线缓存"
            null -> idleLabel
        }

    Box(
        modifier
            .size(size)
            .spatialHoverEffectGroup(group)
            .silentClick(label, onClick)
            .spatialHoverEffect {
                animation(tween(durationMillis = 140, easing = FastOutSlowInEasing)) {
                    scale(if (it.isActive) 1.05f else 1f)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (!subtle) {
            Box(
                Modifier.matchParentSize()
                    .obsidianGlass(CircleShape)
                    .let {
                        if (status == OfflineStatus.COMPLETED)
                            it.background(Color.White.copy(alpha = 0.12f), CircleShape)
                        else it
                    }
            )
        } else {
            Box(
                Modifier.matchParentSize()
                    .clip(CircleShape)
                    .background(
                        if (status == OfflineStatus.COMPLETED) Color.White.copy(alpha = 0.10f)
                        else Color.White.copy(alpha = 0.04f)
                    )
                    .border(
                        0.5.dp,
                        Color.White.copy(alpha = if (status == OfflineStatus.COMPLETED) 0.22f else 0.10f),
                        CircleShape,
                    )
            )
        }
        Box(
            Modifier.matchParentSize()
                .spatialHoverEffect {
                    animation(tween(durationMillis = 135, easing = FastOutSlowInEasing)) {
                        alpha(if (it.isActive) 1f else 0f)
                    }
                }
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
        )

        if (status == OfflineStatus.DOWNLOADING || status == OfflineStatus.QUEUED || status == OfflineStatus.PAUSED) {
            val frac =
                if (task.totalBytes > 0L)
                    (task.downloadedBytes.toFloat() / task.totalBytes.toFloat()).coerceIn(0.04f, 1f)
                else 0.22f
            val ringColor =
                when (status) {
                    OfflineStatus.DOWNLOADING -> PVColors.accent
                    OfflineStatus.QUEUED -> Color.White.copy(alpha = 0.72f)
                    else -> Color.White.copy(alpha = 0.48f)
                }
            Canvas(Modifier.matchParentSize().padding(2.5.dp)) {
                val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color = Color.White.copy(alpha = 0.14f), style = stroke)
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * frac,
                    useCenter = false,
                    style = stroke,
                )
            }
        }

        val icon =
            when (status) {
                OfflineStatus.COMPLETED -> icons.Check
                OfflineStatus.FAILED -> icons.Refresh
                else -> PVIcons.Download
            }
        val tint =
            when (status) {
                OfflineStatus.COMPLETED -> Color.White.copy(alpha = 0.94f)
                OfflineStatus.DOWNLOADING -> PVColors.accent
                OfflineStatus.FAILED -> PVColors.gold
                else -> Color.White.copy(alpha = if (subtle) 0.72f else 0.90f)
            }
        Glyph(icon, label = label, color = tint, size = iconSize)
    }
}

/**
 * Built-in zero-network「离线缓存」page:
 * - Instant 0 ms render in Airplane Mode / zero network.
 * - Storage overview (used GB · device available GB), active download tasks with live progress
 *   & EMA speed, and completed offline library with local posters, badges, play, and delete.
 */
@Composable
internal fun OfflineBrowseView(l: Library, winW: Dp) {
    val tasks by l.offline.tasks.collectAsState()
    val notice by l.offline.notice.collectAsState()
    val summary = remember(tasks) { l.offline.storageSummary() }
    val activeTasks =
        remember(tasks) {
            tasks
                .filter { it.status != OfflineStatus.COMPLETED }
                .sortedWith(
                    compareBy<OfflineTask> {
                        when (it.status) {
                            OfflineStatus.DOWNLOADING -> 0
                            OfflineStatus.QUEUED -> 1
                            OfflineStatus.PAUSED -> 2
                            OfflineStatus.FAILED -> 3
                            OfflineStatus.COMPLETED -> 4
                        }
                    }.thenByDescending { it.updatedAtMs }
                )
        }
    val completedTasks =
        remember(tasks) {
            tasks
                .filter { it.status == OfflineStatus.COMPLETED }
                .sortedByDescending { it.completedAtMs }
        }
    val listState = l.frame.scroll

    LaunchedEffect(l.focusedOfflineTaskId) {
        if (l.focusedOfflineTaskId.isNotBlank()) {
            runCatching { listState.animateScrollToItem(0) }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 24.dp, bottom = 42.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Storage overview header card
        item(key = "offline_storage_header") {
            val cardShape = RoundedCornerShape(18.dp)
            val totalPool = (summary.usedBytes + summary.availableBytes).coerceAtLeast(1L)
            val usedFrac = (summary.usedBytes.toDouble() / totalPool.toDouble()).toFloat().coerceIn(0f, 1f)
            Column(
                Modifier.fillMaxWidth()
                    .clip(cardShape)
                    .background(Color.White.copy(alpha = 0.055f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.11f), cardShape)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Glyph(PVIcons.BrandOffline, color = Color.White.copy(alpha = 0.92f), size = 21.dp)
                        PVText(
                            "离线缓存",
                            style =
                                PicoTheme.typography.headlineMedium.copy(
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.25).sp,
                                ),
                        )
                        val countTag =
                            buildList {
                                if (summary.completedCount > 0) add("已缓存 ${summary.completedCount} 部")
                                if (activeTasks.isNotEmpty()) add("${activeTasks.size} 项任务")
                            }.joinToString(" · ")
                        if (countTag.isNotBlank()) {
                            PVText(
                                countTag,
                                style =
                                    PicoTheme.typography.labelMedium.copy(
                                        fontSize = 12.5.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                color = PVColors.textTertiary,
                            )
                        }
                    }
                    PVText(
                        "已占用 ${formatOfflineBytes(summary.usedBytes)}  ·  机身剩余 ${formatOfflineBytes(summary.availableBytes)}",
                        style =
                            PicoTheme.typography.labelLarge.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                            ),
                        color = PVColors.textSecondary,
                    )
                }

                Box(
                    Modifier.fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                ) {
                    if (usedFrac > 0.002f) {
                        Box(
                            Modifier.fillMaxHeight()
                                .fillMaxWidth(usedFrac.coerceAtLeast(0.012f))
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.72f))
                        )
                    }
                }

                PVText(
                    "无网 / 高铁 / 飞行模式即点即播 · 自动保留至少 2.00 GB 机身安全空间",
                    style = PicoTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = PVColors.textTertiary,
                )
            }
        }

        // Optional notice banner (e.g. insufficient storage space)
        if (notice.isNotBlank()) {
            item(key = "offline_notice") {
                val shape = RoundedCornerShape(14.dp)
                Row(
                    Modifier.fillMaxWidth()
                        .clip(shape)
                        .background(Color.White.copy(alpha = 0.07f))
                        .border(0.75.dp, PVColors.gold.copy(alpha = 0.36f), shape)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PVText(
                        notice,
                        modifier = Modifier.weight(1f),
                        style = PicoTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                        color = PVColors.gold,
                        maxLines = 2,
                    )
                    GlassIconButton(
                        icon = icons.Close,
                        label = "关闭提示",
                        size = 30.dp,
                        iconSize = 15.dp,
                        subtle = true,
                    ) {
                        l.offline.clearNotice()
                    }
                }
            }
        }

        // 2. Active Download Tasks Section
        if (activeTasks.isNotEmpty()) {
            item(key = "section_active_header") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PVText(
                        "下载任务",
                        style =
                            PicoTheme.typography.headlineMedium.copy(
                                fontSize = 17.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                    )
                    PVText(
                        "${activeTasks.size} 项",
                        style =
                            PicoTheme.typography.labelMedium.copy(
                                fontSize = 12.5.sp,
                                fontFeatureSettings = "tnum",
                            ),
                        color = PVColors.textTertiary,
                    )
                }
            }

            items(activeTasks, key = { "active_${it.taskId}" }) { task ->
                OfflineActiveTaskCard(
                    task = task,
                    focused = task.taskId == l.focusedOfflineTaskId,
                    onPause = { l.offline.pause(task.taskId) },
                    onResume = { l.offline.resume(task.taskId) },
                    onCancel = { l.offline.cancel(task.taskId) },
                )
            }
        }

        // 3. Completed Offline Movies / Episodes Section
        if (completedTasks.isNotEmpty()) {
            item(key = "section_completed_header") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PVText(
                        "已缓存影片",
                        style =
                            PicoTheme.typography.headlineMedium.copy(
                                fontSize = 17.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                    )
                    PVText(
                        "${completedTasks.size} 部",
                        style =
                            PicoTheme.typography.labelMedium.copy(
                                fontSize = 12.5.sp,
                                fontFeatureSettings = "tnum",
                            ),
                        color = PVColors.textTertiary,
                    )
                }
            }

            items(completedTasks, key = { "done_${it.taskId}" }) { task ->
                OfflineCompletedCard(
                    l = l,
                    task = task,
                    focused = task.taskId == l.focusedOfflineTaskId,
                    onPlay = { l.playOfflineTask(task) },
                    onDelete = { l.offline.delete(task.taskId) },
                )
            }
        }

        // Empty state when nothing downloaded or active
        if (activeTasks.isEmpty() && completedTasks.isEmpty()) {
            item(key = "offline_empty_state") {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 76.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(64.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Glyph(PVIcons.BrandOffline, color = Color.White.copy(alpha = 0.56f), size = 28.dp)
                    }
                    PVText(
                        "暂无离线缓存影片",
                        style = PicoTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        color = PVColors.textPrimary,
                    )
                    PVText(
                        "在 Emby、Jellyfin、SMB 或 WebDAV 中点击右上角或行尾的 ↓ 图标即可缓存至本机",
                        style = PicoTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                        color = PVColors.textTertiary,
                    )
                }
            }
        }
    }
}

@Composable
private fun OfflineActiveTaskCard(
    task: OfflineTask,
    focused: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val pct = computeProgressPercent(task.downloadedBytes, task.totalBytes)
    val ratio =
        if (task.totalBytes > 0L) (task.downloadedBytes.toFloat() / task.totalBytes.toFloat()).coerceIn(0f, 1f)
        else 0f
    val statusText =
        when (task.status) {
            OfflineStatus.DOWNLOADING -> "正在下载"
            OfflineStatus.QUEUED -> "排队中"
            OfflineStatus.PAUSED -> "已暂停"
            OfflineStatus.FAILED -> "下载失败"
            OfflineStatus.COMPLETED -> "已完成"
        }
    val statusColor =
        when (task.status) {
            OfflineStatus.DOWNLOADING -> PVColors.accent
            OfflineStatus.FAILED -> PVColors.gold
            else -> PVColors.textSecondary
        }
    val metricLine =
        when (task.status) {
            OfflineStatus.FAILED ->
                task.errorMessage.ifBlank { "下载中断，请重试" }
            OfflineStatus.QUEUED ->
                if (task.totalBytes > 0L) "等待队列开始 · 共 ${formatOfflineBytes(task.totalBytes)}"
                else "等待队列开始"
            OfflineStatus.PAUSED ->
                formatNotificationBody(task.downloadedBytes, task.totalBytes, 0L, paused = true)
            OfflineStatus.DOWNLOADING ->
                formatNotificationBody(task.downloadedBytes, task.totalBytes, task.speedBytesPerSec, paused = false)
            OfflineStatus.COMPLETED -> formatOfflineBytes(task.effectiveBytes)
        }

    Column(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = if (focused) 0.095f else 0.055f))
            .border(
                if (focused) 1.dp else 0.75.dp,
                if (focused) PVColors.accent.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.11f),
                shape,
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f).padding(end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = task.title,
                        color = Color.White.copy(alpha = 0.95f),
                        style =
                            PicoTheme.typography.titleMedium.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box(
                        Modifier.clip(RoundedCornerShape(6.dp))
                            .background(statusColor.copy(alpha = 0.14f))
                            .border(0.5.dp, statusColor.copy(alpha = 0.34f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        PVText(
                            statusText,
                            style = PicoTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = statusColor,
                        )
                    }
                }
                PVText(
                    metricLine,
                    style =
                        PicoTheme.typography.bodySmall.copy(
                            fontSize = 12.5.sp,
                            fontFeatureSettings = "tnum",
                        ),
                    color = if (task.status == OfflineStatus.FAILED) PVColors.gold else PVColors.textSecondary,
                    maxLines = 2,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (task.status) {
                    OfflineStatus.DOWNLOADING,
                    OfflineStatus.QUEUED -> {
                        Pill("暂停", icons.Pause, compact = true, go = onPause)
                    }
                    OfflineStatus.PAUSED -> {
                        Pill("继续", icons.PlayArrow, white = true, compact = true, go = onResume)
                    }
                    OfflineStatus.FAILED -> {
                        Pill("重试", icons.Refresh, white = true, compact = true, go = onResume)
                    }
                    OfflineStatus.COMPLETED -> Unit
                }
                GlassIconButton(
                    icon = icons.Close,
                    label = "取消下载 ${task.title}",
                    size = 34.dp,
                    iconSize = 16.dp,
                    subtle = true,
                    onClick = onCancel,
                )
            }
        }

        // Crisp progress track
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.weight(1f)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
            ) {
                if (ratio > 0f) {
                    Box(
                        Modifier.fillMaxHeight()
                            .fillMaxWidth(ratio.coerceAtLeast(0.015f))
                            .clip(CircleShape)
                            .background(
                                if (task.status == OfflineStatus.DOWNLOADING) PVColors.accent
                                else Color.White.copy(alpha = 0.62f)
                            )
                    )
                }
            }
            PVText(
                if (task.totalBytes > 0L) "$pct%" else formatOfflineSpeed(task.speedBytesPerSec).ifBlank { "…" },
                style =
                    PicoTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                color = PVColors.textSecondary,
            )
        }
    }
}

@Composable
private fun OfflineCompletedCard(
    l: Library,
    task: OfflineTask,
    focused: Boolean,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    val group = remember { SpatialHoverEffectGroup.obtain() }
    val shape = RoundedCornerShape(16.dp)
    val thumbShape = RoundedCornerShape(11.dp)
    val posterUri = remember(task.taskId, task.posterFileName) {
        l.offline.posterFile(task)?.let { Uri.fromFile(it).toString() }.orEmpty()
    }
    val subMeta =
        remember(task) {
            buildList {
                if (task.sourceName.isNotBlank()) add(task.sourceName)
                if (task.durationMs > 0L) add(clock(task.durationMs))
                add(formatOfflineBytes(task.effectiveBytes))
                if (task.localSubs.isNotEmpty()) add("字幕 ×${task.localSubs.size}")
            }.joinToString("  ·  ")
        }

    Box(
        Modifier.fillMaxWidth()
            .spatialHoverEffectGroup(group)
            .silentClick("播放离线缓存 ${task.title}", onPlay)
    ) {
        Box(
            Modifier.matchParentSize()
                .clip(shape)
                .background(Color.White.copy(alpha = if (focused) 0.095f else 0.05f))
                .border(
                    if (focused) 1.dp else 0.75.dp,
                    if (focused) PVColors.accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.10f),
                    shape,
                )
        )
        Box(
            Modifier.matchParentSize()
                .spatialHoverEffect {
                    animation(tween(durationMillis = 140, easing = FastOutSlowInEasing)) {
                        alpha(if (it.isActive) 1f else 0f)
                    }
                }
                .clip(shape)
                .background(Color.White.copy(alpha = 0.07f))
                .border(BorderStroke(1.dp, cardHoverRimBrush), shape)
        )

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                Modifier.width(124.dp)
                    .height(72.dp)
                    .clip(thumbShape)
                    .border(0.5.dp, PVColors.cardRim, thumbShape),
                contentAlignment = Alignment.Center,
            ) {
                Art(
                    s = l.offlineSource,
                    url = posterUri,
                    m = Modifier.fillMaxSize(),
                    wideCard = true,
                )
            }

            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = task.title,
                    color = Color.White.copy(alpha = 0.96f),
                    style =
                        PicoTheme.typography.titleMedium.copy(
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val badges =
                        if (task.tags.isNotEmpty()) task.tags.take(4)
                        else if (task.isIso) listOf("BD ISO")
                        else emptyList()
                    badges.forEach { FormatBadge(it) }
                    PVText(
                        subMeta,
                        style =
                            PicoTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                        color = PVColors.textSecondary,
                        maxLines = 1,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Pill("播放", icons.PlayArrow, white = true, compact = true, go = onPlay)
                GlassIconButton(
                    icon = icons.Delete,
                    label = "删除 ${task.title}",
                    size = 36.dp,
                    iconSize = 17.dp,
                    subtle = true,
                    onClick = onDelete,
                )
            }
        }
    }
}

/**
 * Restrained Neutral Smoked Glass sheet for Series Detail offline episode caching:
 * - Triggered by the single monochrome `↓` icon at the far right of the Season Switcher row.
 * - Supports one-tap「缓存本季」plus individual episode selection & status tracking.
 */
@Composable
internal fun SeasonOfflineSheet(
    l: Library,
    seriesTitle: String,
    seasonId: String,
    seasonName: String,
    episodes: List<Entry>,
    onDismiss: () -> Unit,
) {
    val tasks by l.offline.tasks.collectAsState()
    val src = l.s
    val taskByEp =
        remember(tasks, src.id, episodes) {
            episodes.associate { ep ->
                ep.id to tasks.firstOrNull {
                    it.sourceId == src.id &&
                        it.itemId == ep.id &&
                        (it.versionId == ep.version || ep.version.isBlank() || it.versionId.isBlank())
                }
            }
        }
    val uncachedCount = episodes.count { taskByEp[it.id]?.status != OfflineStatus.COMPLETED }

    ObsidianSheet(
        title = "离线缓存 · ${seasonName.ifBlank { "本季剧集" }}",
        onDismissRequest = onDismiss,
        width = 504.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 580.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    PVText(
                        seriesTitle,
                        style = PicoTheme.typography.titleSmall.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                        color = PVColors.textPrimary,
                        maxLines = 1,
                    )
                    PVText(
                        "共 ${episodes.size} 集 · 已缓存 ${episodes.size - uncachedCount} 集",
                        style =
                            PicoTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontFeatureSettings = "tnum",
                            ),
                        color = PVColors.textTertiary,
                    )
                }
                if (uncachedCount > 0) {
                    Pill("缓存本季", PVIcons.Download, white = true, compact = true) {
                        episodes.forEach { ep ->
                            val existing = taskByEp[ep.id]
                            if (existing == null || existing.status == OfflineStatus.PAUSED || existing.status == OfflineStatus.FAILED) {
                                l.enqueueEmbyDownload(
                                    entry = ep,
                                    seriesName = seriesTitle,
                                    seasonId = seasonId,
                                    seasonName = seasonName,
                                )
                            }
                        }
                    }
                } else {
                    Pill("查看离线缓存", PVIcons.BrandOffline, compact = true) {
                        onDismiss()
                        l.openOfflineDownloads()
                    }
                }
            }

            HairlineHorizontalDivider()

            Column(
                Modifier.fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                episodes.forEachIndexed { idx, ep ->
                    if (idx > 0) {
                        HairlineHorizontalDivider(Modifier.padding(horizontal = 8.dp))
                    }
                    val t = taskByEp[ep.id]
                    val statusLabel =
                        when (t?.status) {
                            OfflineStatus.COMPLETED -> "已缓存"
                            OfflineStatus.DOWNLOADING -> "下载中 ${computeProgressPercent(t.downloadedBytes, t.totalBytes)}%"
                            OfflineStatus.QUEUED -> "排队中"
                            OfflineStatus.PAUSED -> "已暂停 ${computeProgressPercent(t.downloadedBytes, t.totalBytes)}%"
                            OfflineStatus.FAILED -> "失败 · 重试"
                            null -> if (ep.size > 0L) formatOfflineBytes(ep.size) else "点击缓存"
                        }
                    val epCode = ep.subtitle.ifBlank { "第 ${idx + 1} 集" }
                    val group = remember { SpatialHoverEffectGroup.obtain() }
                    val rowShape = RoundedCornerShape(12.dp)
                    Box(
                        Modifier.fillMaxWidth()
                            .spatialHoverEffectGroup(group)
                            .silentClick("$epCode ${ep.name} $statusLabel") {
                                when (t?.status) {
                                    null ->
                                        l.enqueueEmbyDownload(
                                            entry = ep,
                                            seriesName = seriesTitle,
                                            seasonId = seasonId,
                                            seasonName = seasonName,
                                        )
                                    OfflineStatus.PAUSED,
                                    OfflineStatus.FAILED -> l.offline.resume(t.taskId)
                                    OfflineStatus.DOWNLOADING,
                                    OfflineStatus.QUEUED -> l.offline.pause(t.taskId)
                                    OfflineStatus.COMPLETED -> {
                                        onDismiss()
                                        l.openOfflineDownloads(t.taskId)
                                    }
                                }
                            }
                    ) {
                        Box(
                            Modifier.matchParentSize()
                                .spatialHoverEffect {
                                    animation(tween(durationMillis = 135, easing = FastOutSlowInEasing)) {
                                        alpha(if (it.isActive) 1f else 0f)
                                    }
                                }
                                .clip(rowShape)
                                .background(Color.White.copy(alpha = 0.09f))
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            PVText(
                                epCode,
                                modifier = Modifier.widthIn(min = 56.dp),
                                style =
                                    PicoTheme.typography.labelMedium.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                color = PVColors.textSecondary,
                            )
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                PVText(
                                    ep.name,
                                    style =
                                        PicoTheme.typography.titleSmall.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    maxLines = 1,
                                )
                                PVText(
                                    statusLabel,
                                    style =
                                        PicoTheme.typography.bodySmall.copy(
                                            fontSize = 11.5.sp,
                                            fontFeatureSettings = "tnum",
                                        ),
                                    color =
                                        when (t?.status) {
                                            OfflineStatus.DOWNLOADING -> PVColors.accent
                                            OfflineStatus.COMPLETED -> Color.White.copy(alpha = 0.78f)
                                            OfflineStatus.FAILED -> PVColors.gold
                                            else -> PVColors.textTertiary
                                        },
                                )
                            }
                            Glyph(
                                when (t?.status) {
                                    OfflineStatus.COMPLETED -> icons.Check
                                    OfflineStatus.DOWNLOADING,
                                    OfflineStatus.QUEUED -> icons.Pause
                                    OfflineStatus.FAILED -> icons.Refresh
                                    else -> PVIcons.Download
                                },
                                color =
                                    when (t?.status) {
                                        OfflineStatus.COMPLETED -> Color.White
                                        OfflineStatus.DOWNLOADING -> PVColors.accent
                                        OfflineStatus.FAILED -> PVColors.gold
                                        else -> PVColors.textSecondary
                                    },
                                size = 18.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}
