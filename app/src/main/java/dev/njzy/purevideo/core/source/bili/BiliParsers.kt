package dev.njzy.purevideo.core.source.bili

import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.source.Failure
import dev.njzy.purevideo.core.source.child
import dev.njzy.purevideo.core.source.rows
import dev.njzy.purevideo.core.source.safe
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class Dan(val at: Long, val mode: Int, val size: Int, val color: Int, val text: String)

data class DanmakuStreamWindow(
    val items: List<Dan>,
    val activeIndex: Int,
)

data class CommentSegment(
    val text: String,
    val timestampMs: Long? = null,
)

private val COMMENT_TIMESTAMP_REGEX =
    Regex("""(?<![0-9A-Za-z])(?:(\d{1,2})[:：])?(\d{1,2})[:：](\d{2})(?![0-9A-Za-z])""")

private val HTML_TAG_REGEX = Regex("<[^>]*>")
private val BV_EXACT_REGEX = Regex("^BV[a-zA-Z0-9]{10}$")
private val AV_EXACT_REGEX = Regex("^(?i)av(\\d+)$")
private val EP_EXACT_REGEX = Regex("^(?i)ep:?(\\d+)$")
private val SS_EXACT_REGEX = Regex("^(?i)ss:?(\\d+)$")
private val BANGUMI_EP_PATH_REGEX = Regex("/bangumi/play/ep(\\d+)")
private val BANGUMI_SS_PATH_REGEX = Regex("/bangumi/play/ss(\\d+)")

/**
 * Fault-tolerant Bilibili DmSegMobileReply protobuf parser:
 * Safely returns an empty list on empty payload, JSON/HTML risk-control responses,
 * truncated frames, or unknown wire types instead of throwing.
 */
fun parseDanmakuProtobuf(bytes: ByteArray): List<Dan> {
    if (bytes.isEmpty()) return emptyList()
    // Guard against JSON (`{"code":-352...}`) or HTML WAF error pages masquerading as seg.so
    val first = bytes[0].toInt() and 0xFF
    if (first == '{'.code || first == '['.code || first == '<'.code) {
        return emptyList()
    }
    return runCatching {
        var p = 0
        fun number(end: Int): Long {
            var n = 0L
            for (i in 0..63 step 7) {
                if (p >= end) error("eof")
                val b = bytes[p++].toInt()
                n = n or ((b.toLong() and 127L) shl i)
                if (b >= 0) return n
            }
            error("varint")
        }

        fun fields(end: Int, visit: (Int, Long, Int, Int) -> Unit) {
            while (p < end) {
                val tag = number(end).toInt()
                val wire = tag and 7
                val value = if (wire == 0) number(end) else 0L
                val len =
                    when (wire) {
                        0 -> 0
                        1 -> 8
                        2 -> number(end).toInt()
                        5 -> 4
                        else -> error("wire")
                    }
                if (len < 0 || len > end - p) error("bounds")
                val stop = p + len
                visit(tag ushr 3, value, p, stop)
                p = stop
            }
        }

        val out = mutableListOf<Dan>()
        fields(bytes.size) { f, _, _, end ->
            if (f == 1) {
                var at = 0L
                var mode = 1
                var size = 25
                var color = 0xffffff
                var text = ""
                fields(end) { k, v, start, last ->
                    when (k) {
                        2 -> at = v
                        3 -> mode = v.toInt()
                        4 -> size = v.toInt()
                        5 -> color = v.toInt()
                        7 -> text = String(bytes, start, last - start, Charsets.UTF_8)
                    }
                }
                if (mode in 1..5 && text.isNotBlank() && at >= 0L) {
                    out += Dan(at, mode, size, color, text.take(150))
                }
            }
        }
        out.sortedBy { it.at }
    }.getOrDefault(emptyList())
}

fun computeDanmakuStreamWindow(
    danmaku: List<Dan>,
    currentTimeMs: Long,
    lookBehindMs: Long = 180_000L,
    lookAheadMs: Long = 2_000L,
    maxItems: Int = 180,
): DanmakuStreamWindow {
    if (danmaku.isEmpty()) return DanmakuStreamWindow(emptyList(), -1)
    val cutoffHi = currentTimeMs + lookAheadMs.coerceAtLeast(0L)
    val cutoffLo = (currentTimeMs - lookBehindMs.coerceAtLeast(0L)).coerceAtLeast(0L)

    var lo = 0
    var hi = danmaku.size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (danmaku[mid].at <= cutoffHi) lo = mid + 1 else hi = mid
    }
    val endExclusive = lo
    if (endExclusive == 0) {
        val preview = danmaku.take(minOf(maxItems, 24))
        return DanmakuStreamWindow(preview, -1)
    }

    lo = 0
    hi = endExclusive
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (danmaku[mid].at < cutoffLo) lo = mid + 1 else hi = mid
    }
    val startInclusive = maxOf(lo, (endExclusive - maxItems).coerceAtLeast(0))
    val slice = danmaku.subList(startInclusive, endExclusive)
    val activeIdx = slice.indexOfLast { it.at <= currentTimeMs }
    return DanmakuStreamWindow(slice, activeIdx)
}

fun parseCommentTimestamps(text: String, maxDurationMs: Long = 0L): List<CommentSegment> {
    if (text.isEmpty()) return emptyList()
    val out = mutableListOf<CommentSegment>()
    var cursor = 0
    for (match in COMMENT_TIMESTAMP_REGEX.findAll(text)) {
        val hStr = match.groupValues[1]
        val mStr = match.groupValues[2]
        val sStr = match.groupValues[3]
        val hours = if (hStr.isNotEmpty()) hStr.toLongOrNull() ?: continue else 0L
        val mins = mStr.toLongOrNull() ?: continue
        val secs = sStr.toLongOrNull() ?: continue
        val valid =
            if (hStr.isNotEmpty()) mins in 0..59 && secs in 0..59 && hours in 0..23
            else secs in 0..59 && mins in 0..599
        if (!valid) continue
        val ms = ((hours * 3600L) + (mins * 60L) + secs) * 1000L
        if (maxDurationMs > 0L && ms > maxDurationMs) continue

        if (match.range.first > cursor) {
            out += CommentSegment(text.substring(cursor, match.range.first), null)
        }
        out += CommentSegment(match.value, ms)
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        out += CommentSegment(text.substring(cursor), null)
    }
    return out
}

fun parseBiliDurationText(text: String): Long {
    val parts = text.trim().split(':').mapNotNull { it.trim().toLongOrNull() }
    val secs =
        when (parts.size) {
            2 -> parts[0] * 60L + parts[1]
            3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
            else -> 0L
        }
    return secs.coerceAtLeast(0L) * 1000L
}

fun normalizeBiliPic(raw: String): String {
    val https = raw.trim().replaceFirst("http://", "https://")
    return if (https.startsWith("//")) "https:$https" else https
}

fun formatBiliViewsCount(v: Long): String =
    when {
        v >= 100_000_000L -> String.format(Locale.US, "%.1f亿播放", v / 100_000_000.0)
        v >= 10_000L -> String.format(Locale.US, "%.1f万播放", v / 10_000.0)
        v > 0L -> "${v}播放"
        else -> ""
    }

fun formatBiliPlayText(raw: String): String {
    val clean = raw.trim()
    if (clean.isBlank()) return ""
    clean.toLongOrNull()?.let { return formatBiliViewsCount(it) }
    return if (clean.endsWith("播放")) clean else "${clean}播放"
}

fun formatBiliShortClock(ms: Long): String {
    val s = ms.coerceAtLeast(0L) / 1000L
    return if (s < 3600L) String.format(Locale.US, "%02d:%02d", s / 60L, s % 60L)
    else String.format(Locale.US, "%d:%02d:%02d", s / 3600L, (s / 60L) % 60L, s % 60L)
}

fun stripHtmlTags(raw: String): String = raw.replace(HTML_TAG_REGEX, "").trim()

/**
 * Parses a card from recommend / popular / region / search feeds, admitting BOTH UGC (`BV...`)
 * and PGC (`ogv` / `bangumi` / `/bangumi/play/ep|ss`) items instead of silently dropping PGC.
 */
fun parseBiliFeedCard(j: JSONObject): Entry? {
    val gotoType = j.optString("goto", "").lowercase(Locale.US)
    val uri = j.optString("uri")
    val bvid = j.optString("bvid")

    // Check explicit PGC / OGV card first
    if (gotoType in setOf("ogv", "bangumi", "pgc") || (!bvid.startsWith("BV") && "/bangumi/play/" in uri)) {
        val epMatch = BANGUMI_EP_PATH_REGEX.find(uri)?.groupValues?.getOrNull(1)
        val ssMatch = BANGUMI_SS_PATH_REGEX.find(uri)?.groupValues?.getOrNull(1)
        val ogvInfo = j.optJSONObject("ogv_info")
        val seasonId =
            ssMatch
                ?: ogvInfo?.optString("season_id")?.takeIf { it.isNotBlank() && it != "0" }
                ?: j.optString("season_id").takeIf { it.isNotBlank() && it != "0" }
                ?: j.optString("param").takeIf { gotoType == "ogv" && it.all(Char::isDigit) && it.isNotBlank() }
        val entryId =
            when {
                !epMatch.isNullOrBlank() -> "ep:$epMatch"
                !seasonId.isNullOrBlank() -> "ss:$seasonId"
                else -> return null
            }
        val itemType = if (entryId.startsWith("ep:")) "bili_pgc_ep" else "bili_pgc_season"
        val pic = normalizeBiliPic(j.optString("pic").ifEmpty { j.optString("cover") })
        val badge = j.child("rcmd_reason").optString("content").ifBlank { j.optString("badge") }
        val views = j.child("stat").optLong("view").takeIf { it > 0L } ?: j.optLong("play")
        val note = listOf(badge, formatBiliViewsCount(views)).filter { it.isNotBlank() }.joinToString(" · ")
        return Entry(
            id = entryId,
            name = stripHtmlTags(j.optString("title")),
            art = pic,
            note = note,
            seriesId = seasonId.orEmpty(),
            itemType = itemType,
        )
    }

    if (!bvid.startsWith("BV")) return null
    val pic = normalizeBiliPic(j.optString("pic").ifEmpty { j.optString("cover") })
    val who =
        j.child("owner").optString("name").ifBlank {
            j.child("author").optString("name").ifBlank { j.optString("author") }
        }
    val views = j.child("stat").optLong("view").takeIf { it > 0L } ?: j.optLong("play")
    val meta = listOf(who, formatBiliViewsCount(views)).filter { it.isNotBlank() }.joinToString(" · ")
    val durVal = j.opt("duration")
    val durationMs =
        when (durVal) {
            is Number -> durVal.toLong().coerceAtLeast(0L) * 1000L
            is String -> parseBiliDurationText(durVal)
            else -> 0L
        }
    return Entry(
        id = bvid,
        name = stripHtmlTags(j.optString("title")),
        art = pic,
        note = meta,
        aid = j.optString("aid", j.optString("id")),
        duration = durationMs,
    )
}

/**
 * Parses Bilibili dynamic feed (`polymer/web-dynamic/v1/feed/all`), supporting BOTH UGC `major.archive`
 * and PGC `major.pgc` updates.
 */
fun parseBiliDynamicFeed(data: JSONObject): Pair<List<Entry>, String> {
    val items = data.rows("items")
    val entries =
        items.mapNotNull { item ->
            val mods = item.child("modules")
            val author = mods.child("module_author")
            val major = mods.child("module_dynamic").child("major")
            val who = author.optString("name")
            val pub = author.optString("pub_time")

            val archive = major.optJSONObject("archive")
            if (archive != null && archive.optString("bvid").startsWith("BV")) {
                val bvid = archive.optString("bvid")
                val play = formatBiliPlayText(archive.child("stat").optString("play"))
                val rightMeta = listOf(play, pub).filter { it.isNotBlank() }.joinToString(" · ")
                val note = listOf(who, rightMeta).filter { it.isNotBlank() }.joinToString(" · ")
                return@mapNotNull Entry(
                    id = bvid,
                    name = stripHtmlTags(archive.optString("title")),
                    art = normalizeBiliPic(archive.optString("cover")),
                    note = note,
                    aid = archive.optString("aid"),
                    duration = parseBiliDurationText(archive.optString("duration_text")),
                )
            }

            val pgc = major.optJSONObject("pgc")
            if (pgc != null) {
                val epid = pgc.optLong("epid", 0L).takeIf { it > 0L }?.toString().orEmpty()
                val jumpUrl = pgc.optString("jump_url")
                val resolvedEpId =
                    epid.ifBlank { BANGUMI_EP_PATH_REGEX.find(jumpUrl)?.groupValues?.getOrNull(1).orEmpty() }
                if (resolvedEpId.isNotBlank()) {
                    val seasonId = pgc.optLong("season_id", 0L).takeIf { it > 0L }?.toString().orEmpty()
                    val play = formatBiliPlayText(pgc.child("stat").optString("play"))
                    val badge = pgc.child("badge").optString("text")
                    val rightMeta = listOf(badge, play, pub).filter { it.isNotBlank() }.joinToString(" · ")
                    val note = listOf(who, rightMeta).filter { it.isNotBlank() }.joinToString(" · ")
                    return@mapNotNull Entry(
                        id = "ep:$resolvedEpId",
                        name = stripHtmlTags(pgc.optString("title")),
                        art = normalizeBiliPic(pgc.optString("cover")),
                        note = note,
                        seriesId = seasonId,
                        itemType = "bili_pgc_ep",
                    )
                }
            }
            null
        }
    val hasMore = data.optBoolean("has_more", false)
    val nextOffset = if (hasMore) data.optString("offset") else ""
    return entries to nextOffset
}

/**
 * Parses Bilibili cloud history (`web-interface/history/cursor`), supporting BOTH UGC `archive`
 * and PGC `pgc` entries with accurate resume progress.
 */
fun parseBiliHistoryFeed(data: JSONObject): Pair<List<Entry>, String> {
    val list = data.rows("list")
    val entries =
        list.mapNotNull { item ->
            val hist = item.child("history")
            val business = hist.optString("business", "archive")
            val bvid = hist.optString("bvid")
            val epid = hist.optLong("epid", 0L)
            val durSec = item.optLong("duration").coerceAtLeast(0L)
            val rawProg = item.optLong("progress", 0L)
            val finished = rawProg < 0L
            val progMs = if (rawProg > 0L) rawProg * 1000L else 0L
            val durMs = durSec * 1000L
            val resumeLabel =
                when {
                    finished -> "已看完"
                    progMs > 0L -> "续播 ${formatBiliShortClock(progMs)}"
                    else -> ""
                }

            if (business == "pgc" || (!bvid.startsWith("BV") && epid > 0L)) {
                if (epid <= 0L) return@mapNotNull null
                val seasonId = hist.optString("oid").takeIf { it != "0" }.orEmpty()
                val showTitle = item.optString("show_title").trim()
                val baseTitle = stripHtmlTags(item.optString("title"))
                val fullTitle =
                    if (showTitle.isNotBlank() && showTitle !in baseTitle) "$baseTitle · $showTitle"
                    else baseTitle
                val badge = item.optString("badge").ifBlank { item.optString("tag_name") }
                val note = listOf(badge, resumeLabel).filter { it.isNotBlank() }.joinToString(" · ")
                return@mapNotNull Entry(
                    id = "ep:$epid",
                    name = fullTitle,
                    art = normalizeBiliPic(item.optString("cover")),
                    note = note,
                    version = hist.optString("cid").takeIf { it != "0" }.orEmpty(),
                    progress = progMs,
                    duration = durMs,
                    seriesId = seasonId,
                    subtitle = resumeLabel,
                    itemType = "bili_pgc_ep",
                )
            }

            if (!bvid.startsWith("BV")) return@mapNotNull null
            val who = item.optString("author_name")
            val note = listOf(who, resumeLabel).filter { it.isNotBlank() }.joinToString(" · ")
            Entry(
                id = bvid,
                name = stripHtmlTags(item.optString("title")),
                art = normalizeBiliPic(item.optString("cover")),
                note = note,
                version = hist.optString("cid").takeIf { it != "0" }.orEmpty(),
                progress = progMs,
                duration = durMs,
                aid = hist.optString("oid").takeIf { it != "0" }.orEmpty(),
                subtitle = resumeLabel,
            )
        }
    val cur = data.child("cursor")
    val max = cur.optLong("max", 0L)
    val viewAt = cur.optLong("view_at", 0L)
    val business = cur.optString("business", "archive").ifBlank { "archive" }
    val nextCursor = if (entries.isNotEmpty() && max > 0L) "$max|$viewAt|$business" else ""
    return entries to nextCursor
}

fun parseBiliFavFolders(data: JSONObject): List<NavigationNode> {
    val folders =
        data.rows("list").mapNotNull { f ->
            val id = f.optLong("id", 0L)
            val title = f.optString("title").trim()
            if (id <= 0L || title.isBlank()) null
            else {
                val count = f.optInt("media_count", 0)
                val label = if (count > 0) "$title ($count)" else title
                NavigationNode("fav:$id", label, type = if (count > 0) "nonempty" else "empty")
            }
        }
    return listOf(NavigationNode("toview", "稍后再看")) + folders
}

/**
 * Parses Bilibili favorite folder resources (`v3/fav/resource/list`), supporting BOTH UGC videos
 * and OGV/PGC bangumi/movie entries (`type == 24` or `ogv.season_id` or `/bangumi/play/` link).
 */
fun parseBiliFavResources(data: JSONObject): Pair<List<Entry>, Boolean> {
    val entries =
        data.rows("medias").mapNotNull { m ->
            val attr = m.optInt("attr", 0)
            val title = m.optString("title")
            if (attr == 9 || title == "已失效视频") return@mapNotNull null

            val bvid = m.optString("bvid")
            val who = m.child("upper").optString("name")
            val cnt = m.child("cnt_info")
            val play = formatBiliViewsCount(cnt.optLong("play", 0L))
            val note = listOf(who, play).filter { it.isNotBlank() }.joinToString(" · ")

            if (bvid.startsWith("BV")) {
                return@mapNotNull Entry(
                    id = bvid,
                    name = stripHtmlTags(title),
                    art = normalizeBiliPic(m.optString("cover")),
                    note = note,
                    aid = m.optString("id"),
                    duration = m.optLong("duration", 0L) * 1000L,
                )
            }

            // OGV / PGC favorite entry
            val ogv = m.optJSONObject("ogv")
            val link = m.optString("link")
            val ogvSeasonId =
                ogv?.optLong("season_id", 0L)?.takeIf { it > 0L }?.toString()
                    ?: BANGUMI_SS_PATH_REGEX.find(link)?.groupValues?.getOrNull(1)
            val ogvEpId = BANGUMI_EP_PATH_REGEX.find(link)?.groupValues?.getOrNull(1)
            val entryId =
                when {
                    !ogvEpId.isNullOrBlank() -> "ep:$ogvEpId"
                    !ogvSeasonId.isNullOrBlank() -> "ss:$ogvSeasonId"
                    m.optInt("type", 0) == 24 && m.optLong("id", 0L) > 0L -> "ep:${m.optLong("id")}"
                    else -> return@mapNotNull null
                }
            val itemType = if (entryId.startsWith("ep:")) "bili_pgc_ep" else "bili_pgc_season"
            Entry(
                id = entryId,
                name = stripHtmlTags(title),
                art = normalizeBiliPic(m.optString("cover")),
                note = note.ifBlank { ogv?.optString("type_name").orEmpty() },
                seriesId = ogvSeasonId.orEmpty(),
                duration = m.optLong("duration", 0L) * 1000L,
                itemType = itemType,
            )
        }
    return entries to data.optBoolean("has_more", false)
}

fun parseBiliToView(data: JSONObject): List<Entry> =
    data.rows("list").mapNotNull { item ->
        val bvid = item.optString("bvid")
        if (!bvid.startsWith("BV")) return@mapNotNull null
        val who = item.child("owner").optString("name")
        val progSec = item.optLong("progress", 0L)
        val progMs = if (progSec > 0L) progSec * 1000L else 0L
        val play = formatBiliViewsCount(item.child("stat").optLong("view", 0L))
        val right = if (progMs > 0L) "续播 ${formatBiliShortClock(progMs)}" else play
        val note = listOf(who, right).filter { it.isNotBlank() }.joinToString(" · ")
        Entry(
            id = bvid,
            name = stripHtmlTags(item.optString("title")),
            art = normalizeBiliPic(item.optString("pic")),
            note = note,
            version = item.optString("cid").takeIf { it != "0" }.orEmpty(),
            progress = progMs,
            duration = item.optLong("duration", 0L) * 1000L,
            aid = item.optString("aid"),
        )
    }

private fun formatReplyTime(ctimeSec: Long, timeDesc: String): String {
    if (timeDesc.isNotBlank()) return timeDesc.removeSuffix("发布")
    if (ctimeSec <= 0L) return ""
    val diff = (System.currentTimeMillis() / 1000L - ctimeSec).coerceAtLeast(0L)
    return when {
        diff < 60L -> "刚刚"
        diff < 3600L -> "${diff / 60L}分钟前"
        diff < 86400L -> "${diff / 3600L}小时前"
        diff < 30L * 86400L -> "${diff / 86400L}天前"
        else -> SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ctimeSec * 1000L))
    }
}

fun parseBiliReply(j: JSONObject, pinned: Boolean = false): BiliReply? {
    val rpid = j.optLong("rpid", 0L)
    val content = j.child("content")
    val msg = content.optString("message").trim()
    if (rpid <= 0L || msg.isBlank()) return null
    val member = j.child("member")
    val rc = j.child("reply_control")
    val upAction = j.child("up_action")
    val previews =
        j.rows("replies").mapNotNull { sub -> parseBiliReply(sub, pinned = false) }.take(2)
    return BiliReply(
        rpid = rpid,
        uname = member.optString("uname").ifBlank { "B站用户" },
        avatar = normalizeBiliPic(member.optString("avatar")),
        timeDesc = formatReplyTime(j.optLong("ctime", 0L), rc.optString("time_desc")),
        location = rc.optString("location").removePrefix("IP属地："),
        likes = j.optInt("like", 0),
        message = msg,
        replyCount = j.optInt("rcount", 0).coerceAtLeast(j.optInt("count", 0)),
        pinned = pinned,
        upLiked = upAction.optBoolean("like", false),
        previewReplies = previews,
    )
}

fun parseBiliReplyPage(data: JSONObject): BiliReplyPage {
    val seen = HashSet<Long>()
    val list = mutableListOf<BiliReply>()
    fun addReply(obj: JSONObject?, pinned: Boolean) {
        if (obj == null) return
        val parsed = parseBiliReply(obj, pinned) ?: return
        if (seen.add(parsed.rpid)) list += parsed
    }

    data.rows("top_replies").forEach { addReply(it, pinned = true) }
    data.optJSONObject("top")?.optJSONObject("upper")?.let { addReply(it, pinned = true) }
    data.rows("replies").forEach { addReply(it, pinned = false) }

    val cursor = data.child("cursor")
    val totalCount = cursor.optInt("all_count", list.size)
    val isEnd = cursor.optBoolean("is_end", list.isEmpty())
    val nextOffset = cursor.child("pagination_reply").optString("next_offset")
    return BiliReplyPage(
        totalCount = totalCount,
        replies = list,
        nextOffset = if (isEnd) "" else nextOffset,
        isEnd = isEnd || nextOffset.isBlank(),
    )
}

fun parseBiliSubReplies(data: JSONObject): Pair<List<BiliReply>, Boolean> {
    val list = data.rows("replies").mapNotNull { parseBiliReply(it, pinned = false) }
    val page = data.child("page")
    val num = page.optInt("num", 1)
    val size = page.optInt("size", 10).coerceAtLeast(1)
    val count = page.optInt("count", list.size)
    val hasMore = num * size < count && list.isNotEmpty()
    return list to hasMore
}

fun parseBiliRelated(arr: JSONArray): List<Entry> =
    (0 until arr.length()).mapNotNull { idx ->
        val j = arr.optJSONObject(idx) ?: return@mapNotNull null
        val bvid = j.optString("bvid")
        if (!bvid.startsWith("BV")) return@mapNotNull null
        val who = j.child("owner").optString("name")
        val views = j.child("stat").optLong("view")
        val meta = listOf(who, formatBiliViewsCount(views)).filter { it.isNotBlank() }.joinToString(" · ")
        Entry(
            id = bvid,
            name = stripHtmlTags(j.optString("title")),
            art = normalizeBiliPic(j.optString("pic")),
            note = meta,
            version = j.optString("cid").takeIf { it != "0" }.orEmpty(),
            aid = j.optString("aid"),
            duration = j.optLong("duration", 0L) * 1000L,
        )
    }

/**
 * Pure JVM parser for direct Bilibili IDs and canonical web URLs (UGC BV/av + PGC ep/ss).
 */
fun parseBiliDirectRef(input: String): Entry? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return null
    if (BV_EXACT_REGEX.matches(trimmed)) return Entry(trimmed, "")
    AV_EXACT_REGEX.matchEntire(trimmed)?.let { m ->
        val aid = m.groupValues[1]
        return Entry("av$aid", "", aid = aid)
    }
    EP_EXACT_REGEX.matchEntire(trimmed)?.let { m ->
        val epId = m.groupValues[1]
        return Entry("ep:$epId", "", itemType = "bili_pgc_ep")
    }
    SS_EXACT_REGEX.matchEntire(trimmed)?.let { m ->
        val ssId = m.groupValues[1]
        return Entry("ss:$ssId", "", seriesId = ssId, itemType = "bili_pgc_season")
    }

    val link = Regex("https?://[^\\s]+").find(trimmed)?.value ?: return null
    val u = runCatching { safe(link) }.getOrNull() ?: return null
    if (!u.isHttps) return null
    if (u.host !in setOf("www.bilibili.com", "bilibili.com", "m.bilibili.com")) return null

    val segs = u.pathSegments.filter { it.isNotBlank() }
    if (segs.size >= 2 && segs[0] == "video") {
        val target = segs[1]
        val p = u.queryParameter("p").orEmpty()
        if (BV_EXACT_REGEX.matches(target)) {
            return Entry(target, "", version = p)
        }
        AV_EXACT_REGEX.matchEntire(target)?.let { m ->
            val aid = m.groupValues[1]
            return Entry("av$aid", "", version = p, aid = aid)
        }
    }
    if (segs.size >= 3 && segs[0] == "bangumi" && segs[1] == "play") {
        val target = segs[2]
        EP_EXACT_REGEX.matchEntire(target)?.let { m ->
            val epId = m.groupValues[1]
            return Entry("ep:$epId", "", itemType = "bili_pgc_ep")
        }
        SS_EXACT_REGEX.matchEntire(target)?.let { m ->
            val ssId = m.groupValues[1]
            return Entry("ss:$ssId", "", seriesId = ssId, itemType = "bili_pgc_season")
        }
    }
    return null
}

/**
 * Resolves Bilibili direct IDs, full URLs, and `b23.tv` / `bili2233.cn` short links for both
 * UGC (`BV`, `av`) and PGC (`ep`, `ss`) targets.
 */
fun resolveBiliShareInput(input: String): Entry? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return null
    parseBiliDirectRef(trimmed)?.let { return it }

    val link = Regex("https?://[^\\s]+").find(trimmed)?.value ?: return null
    var u = safe(link)
    if (!u.isHttps) return null
    val isShort = u.host in setOf("b23.tv", "bili2233.cn")
    if (!isShort) return null

    val c = OkHttpClient.Builder().followRedirects(false).build()
    c.newCall(
            Request.Builder()
                .url(u)
                .headers(
                    Headers.Builder().apply { BILI_BROWSER_HEADERS.forEach { (k, v) -> add(k, v) } }.build()
                )
                .build()
        )
        .execute()
        .use { resp ->
            val location = resp.header("Location") ?: throw Failure("短链已失效")
            u = u.resolve(location) ?: throw Failure("无效短链")
        }
    return parseBiliDirectRef(u.toString()) ?: throw Failure("短链未指向有效视频或番剧")
}
