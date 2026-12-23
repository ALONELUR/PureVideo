package dev.njzy.purevideo.core.source

import dev.njzy.purevideo.core.model.*
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject

private const val HOME = "https://www.bilibili.com/"
private const val API = "https://api.bilibili.com/x/"
private const val QR = "https://passport.bilibili.com/x/passport-login/web/qrcode/"
val browser =
    mapOf(
        "User-Agent" to
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        "Referer" to HOME,
    )

val BILI_HOME_FILTERS =
    listOf(
        NavigationNode("home", "全部推荐"),
        NavigationNode("zone:1012", "科技"),
        NavigationNode("zone:1001", "影视"),
        NavigationNode("zone:1010", "知识"),
        NavigationNode("zone:1005", "动画"),
        NavigationNode("zone:1008", "游戏"),
        NavigationNode("zone:1003", "音乐"),
    )

fun mix(k: String) =
    listOf(
            46,
            47,
            18,
            2,
            53,
            8,
            23,
            32,
            15,
            50,
            10,
            31,
            58,
            3,
            45,
            35,
            27,
            43,
            5,
            49,
            33,
            9,
            42,
            19,
            29,
            28,
            14,
            39,
            12,
            38,
            41,
            13,
        )
        .map { k[it] }
        .joinToString("")

fun signed(
    params: Map<String, Any>,
    key: String,
    time: Long = System.currentTimeMillis() / 1000,
): String {
    val q =
        (params + ("wts" to time)).toSortedMap().entries.joinToString("&") { (k, v) ->
            k +
                "=" +
                URLEncoder.encode(v.toString().replace(Regex("[!'()*]"), ""), "UTF-8")
                    .replace("+", "%20")
                    .replace("%7E", "~")
        }
    return q + "&w_rid=" + digest(q + key, "MD5")
}

fun JSONObject.stream(): String {
    val base = optString("baseUrl").ifBlank { optString("base_url") }
    if (base.isBlank()) return ""
    // Prefer stable UPOS CDN over PCDN (mcdn / szbdyd) when a backup UPOS URL is provided
    val isPcdn = "mcdn.bilivideo" in base || "szbdyd.com" in base
    if (isPcdn) {
        val backups =
            (optJSONArray("backupUrl") ?: optJSONArray("backup_url"))?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { u -> u.isNotBlank() } }
            }.orEmpty()
        backups.firstOrNull { "mcdn.bilivideo" !in it && "szbdyd.com" !in it }?.let { return it }
    }
    return base
}

fun extractCookieValue(cookie: String, name: String): String {
    if (cookie.isBlank() || name.isBlank()) return ""
    return cookie
        .split(';')
        .map { it.trim() }
        .firstOrNull { it.startsWith("$name=") }
        ?.substringAfter('=')
        ?.trim()
        .orEmpty()
}

fun biliQualityLabels(qn: Int): Pair<String, String> =
    when (qn) {
        127 -> "8K 超高清" to "8K"
        126 -> "杜比视界" to "杜比视界"
        125 -> "HDR 真彩" to "HDR"
        120 -> "4K 超清" to "4K"
        116 -> "1080P60" to "1080P60"
        112 -> "1080P+" to "1080P+"
        80 -> "1080P" to "1080P"
        64 -> "720P" to "720P"
        32 -> "480P" to "480P"
        16 -> "360P" to "360P"
        else -> "${qn}P" to "${qn}P"
    }

private fun biliCodecPriority(codecs: String, codecId: Int): Int {
    val c = codecs.lowercase(Locale.US)
    return when {
        c.startsWith("dvh") || c.startsWith("dvhe") || c.startsWith("hvc1") || c.startsWith("hev1") || codecId == 12 -> 3
        c.startsWith("avc") || codecId == 7 -> 2
        c.startsWith("av01") || codecId == 13 -> 1
        else -> 0
    }
}

private fun biliCodecLabel(codecs: String, codecId: Int): String {
    val c = codecs.lowercase(Locale.US)
    return when {
        c.startsWith("dvh") || c.startsWith("dvhe") -> "Dolby Vision"
        c.startsWith("hvc1") || c.startsWith("hev1") || codecId == 12 -> "HEVC"
        c.startsWith("avc") || codecId == 7 -> "AVC"
        c.startsWith("av01") || codecId == 13 -> "AV1"
        else -> codecs.substringBefore('.').uppercase(Locale.US).ifBlank { "VIDEO" }
    }
}

private fun formatBitrate(bps: Long): String =
    when {
        bps >= 1_000_000L -> String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)
        bps >= 1_000L -> "${bps / 1_000L} kbps"
        else -> ""
    }

fun parseBiliVideoOptions(dash: JSONObject): List<BiliVideoOption> {
    val raw = dash.rows("video").filter { it.stream().isNotBlank() && it.optInt("id") > 0 }
    if (raw.isEmpty()) return emptyList()
    return raw
        .groupBy { it.optInt("id") }
        .mapNotNull { (qn, candidates) ->
            val best =
                candidates.maxWithOrNull(
                    compareBy<JSONObject> {
                            biliCodecPriority(it.optString("codecs"), it.optInt("codecid"))
                        }
                        .thenBy { it.optLong("bandwidth") }
                ) ?: return@mapNotNull null
            val (label, shortLabel) = biliQualityLabels(qn)
            val codecs = best.optString("codecs")
            val codecId = best.optInt("codecid")
            val fpsRaw = best.optString("frameRate").ifBlank { best.optString("frame_rate") }
            val fps =
                fpsRaw.toDoubleOrNull()?.let { f ->
                    when {
                        f >= 55.0 -> "60fps"
                        f >= 45.0 -> "50fps"
                        f >= 28.0 -> "30fps"
                        f >= 22.0 -> "24fps"
                        else -> "${f.toInt()}fps"
                    }
                } ?: ""
            BiliVideoOption(
                qn = qn,
                label = label,
                shortLabel = shortLabel,
                width = best.optInt("width"),
                height = best.optInt("height"),
                fps = fps,
                codecs = codecs,
                codecLabel = biliCodecLabel(codecs, codecId),
                bandwidth = best.optLong("bandwidth"),
                url = best.stream(),
            )
        }
        .sortedByDescending { it.qn }
}

fun parseBiliAudioOptions(dash: JSONObject): List<BiliAudioOption> {
    val out = mutableListOf<BiliAudioOption>()

    // 1. Hi-Res lossless FLAC (`dash.flac.audio` is a JSONObject in real Bilibili responses)
    val flacObj = dash.optJSONObject("flac")
    val flacAudio = flacObj?.optJSONObject("audio")
    if (flacAudio != null && flacAudio.stream().isNotBlank()) {
        val bw = flacAudio.optLong("bandwidth")
        val id = flacAudio.optInt("id", 30251)
        val br = formatBitrate(bw)
        out +=
            BiliAudioOption(
                id = id,
                label = "Hi-Res 无损",
                detail = listOf("FLAC", br).filter { it.isNotBlank() }.joinToString(" · "),
                codecs = flacAudio.optString("codecs", "fLaC"),
                bandwidth = bw,
                url = flacAudio.stream(),
            )
    }

    // 2. Dolby Atmos / Digital Plus (`dash.dolby.audio` is a JSONArray)
    val dolbyObj = dash.optJSONObject("dolby")
    val dolbyAudio =
        dolbyObj
            ?.rows("audio")
            ?.filter { it.stream().isNotBlank() }
            ?.maxByOrNull { it.optLong("bandwidth") }
    if (dolbyAudio != null) {
        val bw = dolbyAudio.optLong("bandwidth")
        val id = dolbyAudio.optInt("id", 30250)
        val codecs = dolbyAudio.optString("codecs", "ec-3")
        val br = formatBitrate(bw)
        out +=
            BiliAudioOption(
                id = id,
                label = "杜比全景声",
                detail =
                    listOf(if ("ec-3" in codecs.lowercase(Locale.US)) "E-AC-3" else codecs.uppercase(Locale.US), br)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                codecs = codecs,
                bandwidth = bw,
                url = dolbyAudio.stream(),
            )
    }

    // 3. Standard DASH AAC streams (30280 / 30232 / 30216)
    val aacRows = dash.rows("audio").filter { it.stream().isNotBlank() }
    val groupedAac =
        aacRows
            .groupBy { it.optInt("id", 30280) }
            .mapValues { (_, list) -> list.maxBy { it.optLong("bandwidth") } }
            .values
            .sortedWith(compareByDescending<JSONObject> { it.optInt("id") }.thenByDescending { it.optLong("bandwidth") })
    groupedAac.forEachIndexed { idx, a ->
        val id = a.optInt("id", 30280 - idx)
        val bw = a.optLong("bandwidth")
        val label =
            when (id) {
                30280 -> "高码率 AAC"
                30232 -> "标准 AAC"
                30216 -> "流畅 AAC"
                else -> if (idx == 0) "高码率 AAC" else "AAC"
            }
        val br = formatBitrate(bw)
        out +=
            BiliAudioOption(
                id = id,
                label = label,
                detail = listOf("AAC", br).filter { it.isNotBlank() }.joinToString(" · "),
                codecs = a.optString("codecs", "mp4a.40.2"),
                bandwidth = bw,
                url = a.stream(),
            )
    }

    return out.distinctBy { it.id }
}

data class BiliStreamSelection(
    val videoUrl: String,
    val audioUrl: String,
    val selectedQn: Int,
    val selectedAudioId: Int,
    val videoOptions: List<BiliVideoOption>,
    val audioOptions: List<BiliAudioOption>,
)

fun selectBiliStreams(
    d: JSONObject,
    m: JSONObject,
    preferredQn: Int = 0,
    preferredAudioId: Int = 0,
): BiliStreamSelection {
    val dash = d.child("dash")
    val videoOptions = parseBiliVideoOptions(dash)
    val audioOptions = parseBiliAudioOptions(dash)
    val mp4 = m.rows("durl").singleOrNull()?.optString("url").orEmpty()
    val mp4Qn = m.optInt("quality")

    val chosenVideo =
        if (videoOptions.isEmpty()) null
        else if (preferredQn > 0) {
            videoOptions.firstOrNull { it.qn == preferredQn }
                ?: videoOptions.firstOrNull { it.qn <= preferredQn }
                ?: videoOptions.first()
        } else {
            videoOptions.first()
        }

    val chosenAudio =
        if (audioOptions.isEmpty()) null
        else if (preferredAudioId > 0) {
            audioOptions.firstOrNull { it.id == preferredAudioId } ?: audioOptions.first()
        } else {
            audioOptions.first()
        }

    if (
        mp4.isNotBlank() &&
            (chosenVideo == null ||
                chosenAudio == null ||
                (preferredQn == 0 && mp4Qn >= chosenVideo.qn))
    ) {
        val (lbl, shortLbl) = biliQualityLabels(mp4Qn)
        val fallbackOpt =
            BiliVideoOption(
                qn = mp4Qn,
                label = lbl,
                shortLabel = shortLbl,
                width = 0,
                height = 0,
                fps = "",
                codecs = "avc1",
                codecLabel = "MP4",
                bandwidth = 0L,
                url = mp4,
            )
        val mergedOptions =
            when {
                videoOptions.isEmpty() -> listOf(fallbackOpt)
                videoOptions.any { it.qn == mp4Qn } -> videoOptions
                else -> (videoOptions + fallbackOpt).sortedByDescending { it.qn }
            }
        return BiliStreamSelection(
            videoUrl = mp4,
            audioUrl = "",
            selectedQn = mp4Qn,
            selectedAudioId = 0,
            videoOptions = mergedOptions,
            audioOptions = audioOptions,
        )
    }

    if (chosenVideo == null || chosenAudio == null) throw Failure("当前账号没有可用的音视频轨")

    return BiliStreamSelection(
        videoUrl = chosenVideo.url,
        audioUrl = chosenAudio.url,
        selectedQn = chosenVideo.qn,
        selectedAudioId = chosenAudio.id,
        videoOptions = videoOptions,
        audioOptions = audioOptions,
    )
}

fun selectTracks(d: JSONObject, m: JSONObject): Triple<String, String, Int> {
    val sel = selectBiliStreams(d, m)
    return Triple(sel.videoUrl, sel.audioUrl, sel.selectedQn)
}

data class Dan(val at: Long, val mode: Int, val size: Int, val color: Int, val text: String)

fun danmaku(bytes: ByteArray): List<Dan> {
    var p = 0
    fun number(): Long {
        var n = 0L
        for (i in 0..63 step 7) {
            val b = bytes[p++].toInt()
            n = n or ((b.toLong() and 127) shl i)
            if (b >= 0) return n
        }
        error("protobuf")
    }
    fun fields(end: Int, visit: (Int, Long, Int, Int) -> Unit) {
        while (p < end) {
            val tag = number().toInt()
            val wire = tag and 7
            val value = if (wire == 0) number() else 0
            val len =
                when (wire) {
                    0 -> 0
                    1 -> 8
                    2 -> number().toInt()
                    5 -> 4
                    else -> error("wire")
                }
            require(len in 0..end - p)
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
            if (mode in 1..5 && text.isNotBlank() && at >= 0)
                out += Dan(at, mode, size, color, text.take(150))
        }
    }
    return out.sortedBy { it.at }
}

data class DanmakuStreamWindow(
    val items: List<Dan>,
    val activeIndex: Int,
)

/**
 * Computes a fast, bounded sliding window of sorted danmaku around [currentTimeMs]
 * for smooth 90fps sidebar streaming even on dense videos with thousands of comments.
 */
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

    // Find upper bound (first index with at > cutoffHi)
    var lo = 0
    var hi = danmaku.size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (danmaku[mid].at <= cutoffHi) lo = mid + 1 else hi = mid
    }
    val endExclusive = lo
    if (endExclusive == 0) {
        // Video just started before first danmaku: show upcoming preview
        val preview = danmaku.take(minOf(maxItems, 24))
        return DanmakuStreamWindow(preview, -1)
    }

    // Find lower bound (first index with at >= cutoffLo)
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

data class CommentSegment(
    val text: String,
    val timestampMs: Long? = null,
)

private val COMMENT_TIMESTAMP_REGEX =
    Regex("""(?<![0-9A-Za-z])(?:(\d{1,2})[:：])?(\d{1,2})[:：](\d{2})(?![0-9A-Za-z])""")

/**
 * Parses Bilibili comment text into plain segments and clickable timestamp segments.
 * Supports `03:42`, `3:42`, `1:02:15`, and fullwidth colons `03：42` / `1：02：15`.
 */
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

private fun normalizePic(raw: String): String {
    val https = raw.trim().replaceFirst("http://", "https://")
    return if (https.startsWith("//")) "https:$https" else https
}

private fun formatViewsCount(v: Long): String =
    when {
        v >= 100000000L -> String.format(Locale.US, "%.1f亿播放", v / 100000000.0)
        v >= 10000L -> String.format(Locale.US, "%.1f万播放", v / 10000.0)
        v > 0L -> "${v}播放"
        else -> ""
    }

private fun formatPlayText(raw: String): String {
    val clean = raw.trim()
    if (clean.isBlank()) return ""
    clean.toLongOrNull()?.let { return formatViewsCount(it) }
    return if (clean.endsWith("播放")) clean else "${clean}播放"
}

private fun formatShortClock(ms: Long): String {
    val s = ms.coerceAtLeast(0L) / 1000L
    return if (s < 3600L) String.format(Locale.US, "%02d:%02d", s / 60L, s % 60L)
    else String.format(Locale.US, "%d:%02d:%02d", s / 3600L, (s / 60L) % 60L, s % 60L)
}

fun parseBiliDynamicFeed(data: JSONObject): Pair<List<Entry>, String> {
    val items = data.rows("items")
    val entries =
        items.mapNotNull { item ->
            val mods = item.child("modules")
            val author = mods.child("module_author")
            val archive = mods.child("module_dynamic").child("major").child("archive")
            val bvid = archive.optString("bvid")
            if (!bvid.startsWith("BV")) return@mapNotNull null
            val who = author.optString("name")
            val pub = author.optString("pub_time")
            val play = formatPlayText(archive.child("stat").optString("play"))
            val rightMeta = listOf(play, pub).filter { it.isNotBlank() }.joinToString(" · ")
            val note = listOf(who, rightMeta).filter { it.isNotBlank() }.joinToString(" · ")
            Entry(
                id = bvid,
                name = archive.optString("title").replace(Regex("<[^>]*>"), ""),
                art = normalizePic(archive.optString("cover")),
                note = note,
                aid = archive.optString("aid"),
                duration = parseBiliDurationText(archive.optString("duration_text")),
            )
        }
    val hasMore = data.optBoolean("has_more", false)
    val nextOffset = if (hasMore) data.optString("offset") else ""
    return entries to nextOffset
}

fun parseBiliHistoryFeed(data: JSONObject): Pair<List<Entry>, String> {
    val list = data.rows("list")
    val entries =
        list.mapNotNull { item ->
            val hist = item.child("history")
            val bvid = hist.optString("bvid")
            if (!bvid.startsWith("BV")) return@mapNotNull null
            val durSec = item.optLong("duration").coerceAtLeast(0L)
            val rawProg = item.optLong("progress", 0L)
            val finished = rawProg < 0L
            val progMs = if (rawProg > 0L) rawProg * 1000L else 0L
            val durMs = durSec * 1000L
            val who = item.optString("author_name")
            val resumeLabel =
                when {
                    finished -> "已看完"
                    progMs > 0L -> "续播 ${formatShortClock(progMs)}"
                    else -> ""
                }
            val note = listOf(who, resumeLabel).filter { it.isNotBlank() }.joinToString(" · ")
            Entry(
                id = bvid,
                name = item.optString("title").replace(Regex("<[^>]*>"), ""),
                art = normalizePic(item.optString("cover")),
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

fun parseBiliFavResources(data: JSONObject): Pair<List<Entry>, Boolean> {
    val entries =
        data.rows("medias").mapNotNull { m ->
            val bvid = m.optString("bvid")
            val attr = m.optInt("attr", 0)
            val title = m.optString("title")
            if (!bvid.startsWith("BV") || attr == 9 || title == "已失效视频") return@mapNotNull null
            val who = m.child("upper").optString("name")
            val cnt = m.child("cnt_info")
            val play = formatViewsCount(cnt.optLong("play", 0L))
            val note = listOf(who, play).filter { it.isNotBlank() }.joinToString(" · ")
            Entry(
                id = bvid,
                name = title.replace(Regex("<[^>]*>"), ""),
                art = normalizePic(m.optString("cover")),
                note = note,
                aid = m.optString("id"),
                duration = m.optLong("duration", 0L) * 1000L,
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
        val play = formatViewsCount(item.child("stat").optLong("view", 0L))
        val right = if (progMs > 0L) "续播 ${formatShortClock(progMs)}" else play
        val note = listOf(who, right).filter { it.isNotBlank() }.joinToString(" · ")
        Entry(
            id = bvid,
            name = item.optString("title").replace(Regex("<[^>]*>"), ""),
            art = normalizePic(item.optString("pic")),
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
        avatar = normalizePic(member.optString("avatar")),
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
        val meta = listOf(who, formatViewsCount(views)).filter { it.isNotBlank() }.joinToString(" · ")
        Entry(
            id = bvid,
            name = j.optString("title").replace(Regex("<[^>]*>"), ""),
            art = normalizePic(j.optString("pic")),
            note = meta,
            version = j.optString("cid").takeIf { it != "0" }.orEmpty(),
            aid = j.optString("aid"),
            duration = j.optLong("duration", 0L) * 1000L,
        )
    }

private data class BiliSessionInfo(
    val wbiKey: String,
    val fpCookie: String,
    val mid: String,
)

class Bili(val s: SourceInstance) {
    private val session by lazy {
        val nav = json(API + "web-interface/nav", headers()).getJSONObject("data")
        val navMid = nav.optString("mid")
        if (s.secret.isNotEmpty() && s.accountScope.isNotBlank() && navMid != s.accountScope)
            throw Failure("登录已过期，请重新扫码")
        val w = nav.getJSONObject("wbi_img")
        val k =
            mix(
                listOf("img_url", "sub_url").joinToString("") {
                    w.getString(it).substringAfterLast('/').substringBefore('.')
                }
            )
        val fp = json(API + "frontend/finger/spi", browser).getJSONObject("data")
        BiliSessionInfo(
            wbiKey = k,
            fpCookie = "buvid3=${fp.getString("b_3")}; buvid4=${fp.getString("b_4")}",
            mid = navMid.ifBlank { s.accountScope },
        )
    }

    @Volatile private var cachedFavFolders: List<NavigationNode>? = null

    fun clearFavCache() {
        cachedFavFolders = null
    }

    private fun headers(fp: String = "") =
        browser + ("Cookie" to listOf(s.secret, fp).filter { it.isNotBlank() }.joinToString("; "))

    private fun apiRaw(p: String, a: Map<String, Any>, ref: String = HOME): JSONObject {
        val sess = session
        val u =
            if ("wbi/" in p) API + p + "?" + signed(a, sess.wbiKey)
            else url(API + p, *a.toList().toTypedArray())
        val j = json(u, headers(sess.fpCookie) + ("Referer" to ref))
        when (j.optInt("code")) {
            0 -> return j
            -412,
            -352 -> throw Failure("该栏目暂时受限，可返回浏览其他内容")
            else -> throw Failure("B 站暂不可用 · ${j.optInt("code")}")
        }
    }

    private fun api(p: String, a: Map<String, Any>, ref: String = HOME): JSONObject =
        apiRaw(p, a, ref).child("data")

    fun feed(
        n: String,
        page: Int,
        previous: List<Entry>,
        cursor: String = "",
        filterId: String = "",
        refreshSeq: Int = 0,
    ): Page {
        val web = "web-interface/"

        // Logged-in Dynamic video feed
        if (n == "dynamic") {
            val params =
                buildMap<String, Any> {
                    put("type", "video")
                    if (page > 1 && cursor.isNotBlank()) put("offset", cursor)
                }
            val data = api("polymer/web-dynamic/v1/feed/all", params, "https://t.bilibili.com/")
            val (entries, nextOffset) = parseBiliDynamicFeed(data)
            return Page(
                sections = listOf(Section("", entries)),
                next = nextOffset.isNotBlank(),
                cursor = nextOffset,
            )
        }

        // Logged-in Cloud History with resume progress
        if (n == "history") {
            val params =
                buildMap<String, Any> {
                    put("type", "archive")
                    put("ps", 12)
                    if (page > 1 && cursor.isNotBlank()) {
                        val parts = cursor.split('|')
                        if (parts.size >= 3) {
                            put("max", parts[0])
                            put("view_at", parts[1])
                            put("business", parts[2])
                        }
                    }
                }
            val data = api(web + "history/cursor", params, "https://www.bilibili.com/account/history")
            val (entries, nextCur) = parseBiliHistoryFeed(data)
            return Page(
                sections = listOf(Section("", entries, action = "play")),
                next = nextCur.isNotBlank(),
                cursor = nextCur,
            )
        }

        // Logged-in Favorites + Watch Later ("稍后再看")
        if (n == "fav") {
            val folders =
                cachedFavFolders
                    ?: runCatching {
                            val mid = session.mid
                            parseBiliFavFolders(
                                api("v3/fav/folder/created/list-all", mapOf("up_mid" to mid))
                            )
                        }
                        .getOrDefault(listOf(NavigationNode("toview", "稍后再看")))
                        .also { cachedFavFolders = it }
            val activeFilter =
                filterId.takeIf { id -> id.isNotBlank() && folders.any { it.id == id } }
                    ?: folders.firstOrNull { it.id.startsWith("fav:") && it.type == "nonempty" }?.id
                    ?: folders.firstOrNull { it.id.startsWith("fav:") }?.id
                    ?: "toview"
            return if (activeFilter == "toview") {
                val entries = parseBiliToView(api("v2/history/toview/web", emptyMap()))
                Page(
                    sections = listOf(Section("", entries)),
                    next = false,
                    filters = folders,
                    selectedFilterId = activeFilter,
                )
            } else {
                val mediaId = activeFilter.removePrefix("fav:")
                val data =
                    api(
                        "v3/fav/resource/list",
                        mapOf("media_id" to mediaId, "pn" to page, "ps" to 12),
                    )
                val (entries, hasMore) = parseBiliFavResources(data)
                Page(
                    sections = listOf(Section("", entries)),
                    next = hasMore,
                    filters = folders,
                    selectedFilterId = activeFilter,
                )
            }
        }

        // Home feed for logged-in Bili supports inline zone filtering (keeps top bar uncluttered)
        val effectiveNode =
            if (n == "home" && s.isLoggedInBili && filterId.startsWith("zone:")) filterId else n
        val homeFilters = if (n == "home" && s.isLoggedInBili) BILI_HOME_FILTERS else emptyList()
        val activeHomeFilter =
            if (homeFilters.isNotEmpty())
                filterId.takeIf { id -> homeFilters.any { it.id == id } } ?: "home"
            else ""

        val data =
            when {
                effectiveNode == "hot" ->
                    api(web + "popular", mapOf("pn" to page, "ps" to 12)).rows("list")
                effectiveNode.startsWith("zone") ->
                    api(
                            web + "region/feed/rcmd",
                            mapOf(
                                "from_region" to effectiveNode.substringAfter(':'),
                                "display_id" to (page + refreshSeq).coerceAtLeast(1),
                                "request_cnt" to 12,
                            ),
                        )
                        .rows("archives")
                effectiveNode.startsWith("q:") ->
                    api(
                            web + "wbi/search/type",
                            mapOf(
                                "keyword" to effectiveNode.drop(2),
                                "search_type" to "video",
                                "page" to page,
                            ),
                            "https://search.bilibili.com/",
                        )
                        .rows("result")
                effectiveNode.startsWith("up:") ->
                    api(
                            "space/wbi/arc/search",
                            mapOf(
                                "mid" to effectiveNode.drop(3),
                                "pn" to page,
                                "ps" to 10,
                                "order" to "pubdate",
                            ),
                            "https://space.bilibili.com/" + effectiveNode.drop(3),
                        )
                        .child("list")
                        .rows("vlist")
                else -> {
                    val freshIdx = (page + refreshSeq).coerceAtLeast(1)
                    api(
                            web + "wbi/index/top/feed/rcmd",
                            mapOf(
                                "fresh_type" to if (page == 1 && refreshSeq > 0) 4 else 3,
                                "feed_version" to "V8",
                                "ps" to 12,
                                "fresh_idx" to freshIdx,
                                "fresh_idx_1h" to freshIdx,
                            ) +
                                if ((page > 1 || refreshSeq > 0) && previous.isNotEmpty())
                                    mapOf(
                                        "last_showlist" to
                                            previous.takeLast(12).joinToString(",") {
                                                "av_" + it.aid
                                            }
                                    )
                                else emptyMap(),
                        )
                        .rows("item")
                        .filter { it.optString("goto", "av") == "av" }
                }
            }
        return Page(
            listOf(
                Section("", data.filter { it.optString("bvid").startsWith("BV") }.map { card(it) })
            ),
            next = data.isNotEmpty(),
            filters = homeFilters,
            selectedFilterId = activeHomeFilter,
        )
    }

    private fun card(j: JSONObject): Entry {
        val pic = normalizePic(j.optString("pic").ifEmpty { j.optString("cover") })
        val who =
            j.child("owner").optString("name").ifBlank {
                j.child("author").optString("name").ifBlank { j.optString("author") }
            }
        val views = j.child("stat").optLong("view").takeIf { it > 0 } ?: j.optLong("play")
        val meta = listOf(who, formatViewsCount(views)).filter { it.isNotBlank() }.joinToString(" · ")
        val durVal = j.opt("duration")
        val durationMs =
            when (durVal) {
                is Number -> durVal.toLong().coerceAtLeast(0L) * 1000L
                is String -> parseBiliDurationText(durVal)
                else -> 0L
            }
        return Entry(
            j.getString("bvid"),
            j.optString("title").replace(Regex("<[^>]*>"), ""),
            pic,
            note = meta,
            aid = j.optString("aid", j.optString("id")),
            duration = durationMs,
        )
    }

    fun detail(e: Entry): Page {
        require(Regex("BV[a-zA-Z0-9]{10}").matches(e.id))
        val d = api("web-interface/view", mapOf("bvid" to e.id))
        val hero =
            card(d).copy(
                note = d.optString("desc"),
                version = d.getString("cid"),
                progress = e.progress,
            )
        val parts =
            d.rows("pages").map {
                hero.copy(
                    version = it.getString("cid"),
                    name = "P${it.optInt("page")}  ${it.optString("part")}",
                    duration = it.optLong("duration") * 1000,
                    progress = 0L,
                )
            }
        val season =
            d.child("ugc_season").rows("sections").map { group ->
                Section(
                    group.optString("title"),
                    group
                        .rows("episodes")
                        .filter { it.has("bvid") }
                        .map {
                            Entry(
                                it.getString("bvid"),
                                it.optString("title"),
                                normalizePic(it.child("arc").optString("pic")),
                                version = it.optString("cid").takeIf { c -> c != "0" }.orEmpty(),
                                aid = it.optString("aid"),
                                duration = it.child("arc").optLong("duration") * 1000L,
                            )
                        },
                )
            }
        val up = d.child("owner")
        return Page(
            listOf(Section("分 P", parts, action = "play")) +
                season +
                Section(
                    "UP 主",
                    listOf(
                        Entry(
                            "up:" + up.optString("mid"),
                            up.optString("name"),
                            normalizePic(up.optString("face")),
                            folder = true,
                        )
                    ),
                ),
            hero.copy(
                version =
                    parts.getOrNull(e.version.toIntOrNull()?.minus(1) ?: 0)?.version
                        ?: e.version.takeIf { it.length > 4 }
                        ?: hero.version
            ),
        )
    }

    fun play(
        e: Entry,
        preferredQn: Int = 0,
        preferredAudioId: Int = 0,
    ): PlaybackTarget {
        val resolved =
            if (e.version.isBlank() || e.aid.isBlank() || e.name.isBlank()) {
                val view = api("web-interface/view", mapOf("bvid" to e.id))
                e.copy(
                    name = e.name.ifBlank { view.optString("title") },
                    art = e.art.ifBlank { normalizePic(view.optString("pic")) },
                    version = e.version.ifBlank { view.optString("cid") },
                    aid = e.aid.ifBlank { view.optString("aid") },
                    duration = e.duration.takeIf { it > 0L } ?: (view.optLong("duration") * 1000L),
                )
            } else e
        val ref = HOME + "video/" + resolved.id
        fun tracks(fn: Int) =
            runCatching {
                    api(
                        "player/wbi/playurl",
                        mapOf(
                            "bvid" to resolved.id,
                            "cid" to resolved.version,
                            "qn" to 127,
                            "fourk" to 1,
                            "fnver" to 0,
                            "fnval" to fn,
                        ),
                        ref,
                    )
                }
                .getOrDefault(JSONObject())
        val sel =
            selectBiliStreams(
                d = tracks(4048),
                m = tracks(1),
                preferredQn = preferredQn,
                preferredAudioId = preferredAudioId,
            )
        return PlaybackTarget(
            source = s,
            item = resolved,
            url = sel.videoUrl,
            headers = browser + mapOf("Referer" to ref, "Origin" to "https://www.bilibili.com"),
            audio = sel.audioUrl,
            videoOptions = sel.videoOptions,
            audioOptions = sel.audioOptions,
            selectedVideoQn = sel.selectedQn,
            selectedAudioId = sel.selectedAudioId,
        )
    }

    fun comments(e: Entry, i: Long) =
        request(
                url(
                    API + "v2/dm/web/seg.so",
                    "type" to 1,
                    "oid" to e.version,
                    "pid" to e.aid,
                    "segment_index" to i,
                ),
                headers(session.fpCookie),
            )
            .use { danmaku(it.body!!.bytes()) }

    fun replies(
        aid: String,
        bvid: String,
        mode: Int = 3,
        nextOffset: String = "",
    ): BiliReplyPage {
        if (aid.isBlank()) return BiliReplyPage(0, emptyList(), "", true)
        val pag = JSONObject().put("offset", nextOffset).toString()
        val data =
            api(
                "v2/reply/wbi/main",
                mapOf(
                    "type" to 1,
                    "oid" to aid,
                    "mode" to mode,
                    "pagination_str" to pag,
                ),
                HOME + "video/" + bvid,
            )
        return parseBiliReplyPage(data)
    }

    fun subReplies(
        aid: String,
        bvid: String,
        rootRpid: Long,
        page: Int = 1,
    ): Pair<List<BiliReply>, Boolean> {
        if (aid.isBlank() || rootRpid <= 0L) return emptyList<BiliReply>() to false
        val data =
            api(
                "v2/reply/reply",
                mapOf(
                    "type" to 1,
                    "oid" to aid,
                    "root" to rootRpid,
                    "pn" to page,
                    "ps" to 10,
                ),
                HOME + "video/" + bvid,
            )
        return parseBiliSubReplies(data)
    }

    fun related(bvid: String): List<Entry> {
        if (bvid.isBlank()) return emptyList()
        val raw = apiRaw("web-interface/archive/related", mapOf("bvid" to bvid), HOME + "video/" + bvid)
        val arr = raw.optJSONArray("data") ?: JSONArray()
        return parseBiliRelated(arr)
    }

    fun reportProgress(e: Entry, progressSec: Long) {
        if (!s.isLoggedInBili) return
        val csrf = extractCookieValue(s.secret, "bili_jct")
        if (csrf.isBlank() || e.aid.isBlank() || e.version.isBlank()) return
        val body =
            "aid=${URLEncoder.encode(e.aid, "UTF-8")}" +
                "&cid=${URLEncoder.encode(e.version, "UTF-8")}" +
                "&progress=${progressSec.coerceAtLeast(0L)}" +
                "&csrf=${URLEncoder.encode(csrf, "UTF-8")}"
        runCatching {
            request(
                    url = API + "v2/history/report",
                    h =
                        headers(session.fpCookie) +
                            mapOf(
                                "Referer" to (HOME + "video/" + e.id),
                                "Content-Type" to "application/x-www-form-urlencoded",
                            ),
                    method = "POST",
                    body = body,
                )
                .close()
        }
    }
}

fun share(input: String): Entry? {
    val bv = Regex("BV[a-zA-Z0-9]{10}")
    if (bv.matches(input)) return Entry(input, "")
    val link = Regex("https?://[^\\s]+").find(input)?.value ?: return null
    var u = safe(link)
    if (!u.isHttps) return null
    val short = u.host == "b23.tv"
    if (short) {
        val c = OkHttpClient.Builder().followRedirects(false).build()
        c.newCall(
                Request.Builder()
                    .url(u)
                    .headers(
                        Headers.Builder().apply { browser.forEach { (k, v) -> add(k, v) } }.build()
                    )
                    .build()
            )
            .execute()
            .use {
                u =
                    u.resolve(it.header("Location") ?: throw Failure("短链已失效"))
                        ?: throw Failure("无效短链")
            }
    }
    if (
        u.host !in listOf("www.bilibili.com", "bilibili.com", "m.bilibili.com") ||
            !u.isHttps ||
            u.pathSegments.first() != "video"
    ) {
        if (short) throw Failure("短链未指向有效视频")
        return null
    }
    return Entry(
        u.pathSegments[1].also { require(bv.matches(it)) },
        "",
        version = u.queryParameter("p").orEmpty(),
    )
}

fun qr() = json(QR + "generate", browser).getJSONObject("data")

fun poll(key: String): Pair<Int, SourceInstance?> {
    request(url(QR + "poll", "qrcode_key" to key), browser).use { r ->
        val code = JSONObject(r.body!!.string()).getJSONObject("data").getInt("code")
        if (code != 0) return code to null
        val cookies =
            Cookie.parseAll(safe(QR), r.headers).joinToString("; ") { "${it.name}=${it.value}" }
        val nav =
            json(API + "web-interface/nav", browser + ("Cookie" to cookies)).getJSONObject("data")
        check(nav.getBoolean("isLogin"))
        return 0 to
            SourceInstance(
                Kind.BILI,
                "B 站 · " + nav.getString("uname"),
                secret = cookies,
                accountScope = nav.getString("mid"),
            )
    }
}
