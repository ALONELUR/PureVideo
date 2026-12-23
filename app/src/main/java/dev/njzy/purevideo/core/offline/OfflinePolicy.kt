package dev.njzy.purevideo.core.offline

import dev.njzy.purevideo.core.model.digest
import java.util.Locale
import kotlin.math.roundToInt

const val OFFLINE_SAFETY_MARGIN_BYTES: Long = 2L * 1024L * 1024L * 1024L // 2 GiB

const val EXTRA_OPEN_OFFLINE_DOWNLOADS = "dev.njzy.purevideo.EXTRA_OPEN_OFFLINE_DOWNLOADS"
const val EXTRA_OFFLINE_TASK_ID = "dev.njzy.purevideo.EXTRA_OFFLINE_TASK_ID"

const val OFFLINE_PROGRESS_CHANNEL_ID = "purevideo_offline_downloads"
const val OFFLINE_DONE_CHANNEL_ID = "purevideo_offline_done"

data class StorageSpaceCheck(
    val allowed: Boolean,
    val requiredBytes: Long,
    val availableBytes: Long,
    val deficitBytes: Long,
    val message: String,
)

enum class HttpRangeAction {
    APPEND_PARTIAL,
    RESTART_FROM_ZERO,
    REFRESH_URL_AND_RETRY,
    COMPLETE_ALREADY,
    FAIL,
}

data class ParsedContentRange(
    val start: Long,
    val end: Long,
    val total: Long, // -1 if '*'
)

data class HttpRangeDecision(
    val action: HttpRangeAction,
    val resolvedTotalBytes: Long,
    val message: String = "",
)

data class OfflineDeepLink(
    val openOfflineDownloads: Boolean,
    val taskId: String = "",
)

fun offlineTaskId(sourceId: String, itemId: String, versionId: String = ""): String =
    digest("offline:${sourceId.trim()}|${itemId.trim()}|${versionId.trim()}").take(24)

/**
 * Enforces the 2 GiB safety margin storage gate before starting or resuming an offline download.
 */
fun checkOfflineStorageSpace(
    remainingDownloadBytes: Long,
    availableBytes: Long,
    safetyMarginBytes: Long = OFFLINE_SAFETY_MARGIN_BYTES,
): StorageSpaceCheck {
    val safeRemaining = remainingDownloadBytes.coerceAtLeast(0L)
    val safeAvail = availableBytes.coerceAtLeast(0L)
    val safeMargin = safetyMarginBytes.coerceAtLeast(0L)
    val required = safeRemaining + safeMargin
    val deficit = (required - safeAvail).coerceAtLeast(0L)
    val allowed = safeAvail >= required
    val msg =
        if (allowed) ""
        else
            "机身剩余空间不足（可用 ${formatOfflineBytes(safeAvail)}，需预留 ${formatOfflineBytes(required)} 含 2 GB 安全余量）"
    return StorageSpaceCheck(
        allowed = allowed,
        requiredBytes = required,
        availableBytes = safeAvail,
        deficitBytes = deficit,
        message = msg,
    )
}

private val CONTENT_RANGE_REGEX =
    Regex("""(?i)bytes\s+(\d+)-(\d+)/(\d+|\*)""")
private val CONTENT_RANGE_UNSATISFIABLE_REGEX =
    Regex("""(?i)bytes\s+\*/(\d+)""")

fun parseContentRange(header: String?): ParsedContentRange? {
    val raw = header?.trim().orEmpty()
    if (raw.isEmpty()) return null
    CONTENT_RANGE_REGEX.find(raw)?.let { m ->
        val start = m.groupValues[1].toLongOrNull() ?: return null
        val end = m.groupValues[2].toLongOrNull() ?: return null
        val total = if (m.groupValues[3] == "*") -1L else (m.groupValues[3].toLongOrNull() ?: -1L)
        return ParsedContentRange(start = start, end = end, total = total)
    }
    CONTENT_RANGE_UNSATISFIABLE_REGEX.find(raw)?.let { m ->
        val total = m.groupValues[1].toLongOrNull() ?: return null
        return ParsedContentRange(start = -1L, end = -1L, total = total)
    }
    return null
}

/**
 * Pure JVM HTTP Range 206 / 200 / 401-403-410 / 416 decision engine:
 * - 401 / 403 / 410 -> refresh direct download URL (e.g. expired 115 / Emby 302 link) & resume from current byte.
 * - 206 Partial Content -> append when Content-Range start matches requested offset; restart if server returned 0 unexpectedly.
 * - 200 OK -> server ignored Range header; truncate `.part` and write from byte 0 cleanly.
 * - 416 -> complete if offset already matches total, else restart from 0.
 */
fun decideHttpRangeResponse(
    statusCode: Int,
    requestedOffset: Long,
    contentLength: Long,
    contentRangeHeader: String? = null,
): HttpRangeDecision {
    val offset = requestedOffset.coerceAtLeast(0L)
    val safeLen = contentLength.coerceAtLeast(-1L)
    return when (statusCode) {
        401, 403, 410 ->
            HttpRangeDecision(
                action = HttpRangeAction.REFRESH_URL_AND_RETRY,
                resolvedTotalBytes = -1L,
                message = "下载直链已过期（HTTP $statusCode），正在刷新续传",
            )
        206 -> {
            val cr = parseContentRange(contentRangeHeader)
            val total =
                when {
                    cr != null && cr.total > 0L -> cr.total
                    safeLen > 0L -> offset + safeLen
                    else -> -1L
                }
            if (offset > 0L && cr != null && cr.start >= 0L && cr.start != offset) {
                if (cr.start == 0L) {
                    HttpRangeDecision(
                        action = HttpRangeAction.RESTART_FROM_ZERO,
                        resolvedTotalBytes = total,
                        message = "服务器从 0 字节返回，重新写入",
                    )
                } else {
                    HttpRangeDecision(
                        action = HttpRangeAction.FAIL,
                        resolvedTotalBytes = total,
                        message = "断点偏移不匹配（期望 $offset，实际 ${cr.start}）",
                    )
                }
            } else {
                HttpRangeDecision(
                    action = HttpRangeAction.APPEND_PARTIAL,
                    resolvedTotalBytes = total,
                )
            }
        }
        200 ->
            HttpRangeDecision(
                action = HttpRangeAction.RESTART_FROM_ZERO,
                resolvedTotalBytes = safeLen,
            )
        416 -> {
            val cr = parseContentRange(contentRangeHeader)
            if (cr != null && cr.total > 0L && offset == cr.total) {
                HttpRangeDecision(
                    action = HttpRangeAction.COMPLETE_ALREADY,
                    resolvedTotalBytes = cr.total,
                )
            } else {
                HttpRangeDecision(
                    action = HttpRangeAction.RESTART_FROM_ZERO,
                    resolvedTotalBytes = cr?.total ?: -1L,
                    message = "断点范围越界，从头重新下载",
                )
            }
        }
        else ->
            HttpRangeDecision(
                action = HttpRangeAction.FAIL,
                resolvedTotalBytes = -1L,
                message = "下载失败 · HTTP $statusCode",
            )
    }
}

/**
 * Exponential Moving Average (EMA) download speed smoother in bytes/second.
 */
class EmaSpeedCalculator(
    private val alpha: Double = 0.28,
) {
    private var lastSampleAtMs: Long = -1L
    private var bytesSinceSample: Long = 0L
    private var emaBps: Double = 0.0

    fun reset(nowMs: Long = -1L) {
        lastSampleAtMs = nowMs
        bytesSinceSample = 0L
        emaBps = 0.0
    }

    fun recordBytes(bytes: Long, nowMs: Long): Long {
        if (bytes > 0L) bytesSinceSample += bytes
        if (lastSampleAtMs < 0L) {
            lastSampleAtMs = nowMs
            return emaBps.toLong()
        }
        val dtMs = nowMs - lastSampleAtMs
        if (dtMs >= 300L) {
            val instantBps = (bytesSinceSample.toDouble() * 1000.0) / dtMs.toDouble()
            emaBps =
                if (emaBps <= 0.0) instantBps
                else alpha * instantBps + (1.0 - alpha) * emaBps
            bytesSinceSample = 0L
            lastSampleAtMs = nowMs
        }
        return emaBps.toLong().coerceAtLeast(0L)
    }

    fun currentBytesPerSec(): Long = emaBps.toLong().coerceAtLeast(0L)
}

fun computeProgressPercent(downloadedBytes: Long, totalBytes: Long): Int {
    if (totalBytes <= 0L) return 0
    return ((downloadedBytes.coerceAtLeast(0L).toDouble() / totalBytes.toDouble()) * 100.0)
        .roundToInt()
        .coerceIn(0, 100)
}

fun formatOfflineBytes(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L)
    val gib = 1024.0 * 1024.0 * 1024.0
    val mib = 1024.0 * 1024.0
    val kib = 1024.0
    return when {
        b >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", b / gib)
        b >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", b / mib)
        b >= 1024L -> "${(b / kib).roundToInt()} KB"
        else -> "$b B"
    }
}

fun formatOfflineSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return ""
    val mib = 1024.0 * 1024.0
    val kib = 1024.0
    return when {
        bytesPerSec >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / mib)
        bytesPerSec >= 1024L -> "${(bytesPerSec / kib).roundToInt()} KB/s"
        else -> "$bytesPerSec B/s"
    }
}

fun formatNotificationTitle(title: String, queuedCount: Int, paused: Boolean = false): String {
    val cleanTitle = title.trim().ifBlank { "离线视频" }
    val prefix = if (paused) "已暂停 · " else "正在下载 · "
    val suffix = if (queuedCount > 0) " (+$queuedCount 项排队)" else ""
    return "$prefix$cleanTitle$suffix"
}

fun formatNotificationBody(
    downloadedBytes: Long,
    totalBytes: Long,
    speedBps: Long,
    paused: Boolean = false,
): String {
    val parts = ArrayList<String>(3)
    if (paused) {
        parts += "已暂停"
    }
    if (totalBytes > 0L) {
        parts += "${computeProgressPercent(downloadedBytes, totalBytes)}%"
    }
    if (!paused) {
        val spd = formatOfflineSpeed(speedBps)
        if (spd.isNotEmpty()) parts += spd
    }
    val sizePart =
        if (totalBytes > 0L) "${formatOfflineBytes(downloadedBytes)} / ${formatOfflineBytes(totalBytes)}"
        else formatOfflineBytes(downloadedBytes)
    parts += sizePart
    return parts.joinToString(" · ")
}

fun shouldDispatchProgressNotification(
    nowMs: Long,
    lastSentMs: Long,
    percent: Int,
    lastPercent: Int,
    force: Boolean = false,
    minIntervalMs: Long = 850L,
): Boolean {
    if (force || lastSentMs <= 0L) return true
    if (nowMs - lastSentMs >= minIntervalMs) return true
    if (percent != lastPercent && kotlin.math.abs(percent - lastPercent) >= 1 && nowMs - lastSentMs >= 350L) {
        return true
    }
    return false
}

/**
 * Local cache priority hit resolver:
 * Returns the completed local [OfflineTask] when the exact (sourceId, itemId, versionId) — or
 * (sourceId, itemId) when versionId is empty — is already downloaded and verified on disk.
 */
fun findCompletedOfflineMatch(
    tasks: List<OfflineTask>,
    sourceId: String,
    itemId: String,
    versionId: String = "",
    fileExists: (OfflineTask) -> Boolean = { true },
): OfflineTask? {
    if (itemId.isBlank()) return null
    val completed = tasks.filter { it.status == OfflineStatus.COMPLETED && it.itemId == itemId }
    if (completed.isEmpty()) return null
    val bySource =
        if (sourceId.isNotBlank()) completed.filter { it.sourceId == sourceId }
        else completed
    val pool = bySource.ifEmpty { return null }
    if (versionId.isNotBlank()) {
        pool.firstOrNull { it.versionId == versionId && fileExists(it) }?.let { return it }
    }
    // If versionId is empty or single version exists with blank versionId
    if (versionId.isBlank()) {
        return pool.sortedByDescending { it.completedAtMs }.firstOrNull { fileExists(it) }
    }
    return pool.firstOrNull { it.versionId.isBlank() && fileExists(it) }
}

/**
 * Parses deep-link intent extras emitted by ongoing/completion notifications to route
 * LaunchActivity -> Library directly into the built-in「离线缓存」downloads view.
 */
fun parseOfflineDeepLink(openFlag: Boolean, taskId: String?): OfflineDeepLink? {
    if (!openFlag) return null
    return OfflineDeepLink(
        openOfflineDownloads = true,
        taskId = taskId?.trim().orEmpty(),
    )
}

private val SAFE_MEDIA_EXTS =
    setOf("iso", "mkv", "mp4", "m4v", "mov", "ts", "mts", "m2ts", "webm", "avi", "mpg", "mpeg", "flv")

fun resolveOfflineMediaExt(isIso: Boolean, pathOrUrl: String, container: String = ""): String {
    if (isIso) return "iso"
    val cleanContainer = container.trim().lowercase(Locale.US)
    if (cleanContainer in SAFE_MEDIA_EXTS) return cleanContainer
    val cleanPath = pathOrUrl.substringBefore('?').substringBefore('#')
    val leaf = cleanPath.substringAfterLast('/')
    val ext = leaf.substringAfterLast('.', "").lowercase(Locale.US)
    return if (ext in SAFE_MEDIA_EXTS) ext else "mp4"
}

private val SAFE_SUB_EXTS = setOf("ass", "ssa", "srt", "vtt", "sup", "ttml")

fun resolveOfflineSubExt(urlOrPath: String, codec: String = "", mimeType: String = ""): String {
    val c = codec.trim().lowercase(Locale.US)
    when {
        c == "ass" -> return "ass"
        c == "ssa" -> return "ssa"
        c in setOf("subrip", "srt") -> return "srt"
        c in setOf("vtt", "webvtt") -> return "vtt"
        c in setOf("hdmv_pgs_subtitle", "pgssub", "pgs", "sup") -> return "sup"
        c in setOf("ttml", "dfxp") -> return "ttml"
    }
    val m = mimeType.trim().lowercase(Locale.US)
    when {
        m.contains("ssa") -> return "ass"
        m.contains("subrip") -> return "srt"
        m.contains("vtt") -> return "vtt"
        m.contains("pgs") -> return "sup"
        m.contains("ttml") -> return "ttml"
    }
    val ext = urlOrPath.substringBefore('?').substringAfterLast('.', "").lowercase(Locale.US)
    return if (ext in SAFE_SUB_EXTS) ext else "srt"
}
