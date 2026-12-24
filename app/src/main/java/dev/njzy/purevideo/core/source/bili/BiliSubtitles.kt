package dev.njzy.purevideo.core.source.bili

import androidx.media3.common.MimeTypes
import dev.njzy.purevideo.core.model.ExternalSubtitle
import dev.njzy.purevideo.core.source.child
import dev.njzy.purevideo.core.source.rows
import java.util.Locale
import kotlin.math.roundToLong
import org.json.JSONArray
import org.json.JSONObject

/**
 * Fetches Bilibili video CC / AI-generated external subtitles via `x/player/wbi/v2`
 * and converts Bilibili's BCC JSON format into standard WebVTT for Media3 playback.
 */
fun normalizeBiliSubtitleUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""
    return when {
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("http://", ignoreCase = true) ->
            "https://${trimmed.removePrefix("http://").removePrefix("HTTP://")}"
        else -> trimmed
    }
}

fun normalizeBiliSubtitleLanguage(lan: String): String {
    val lower = lan.trim().lowercase(Locale.US)
    if (lower.isBlank()) return ""
    val stripped = lower.removePrefix("ai-")
    return when {
        stripped.startsWith("zh") -> "zh"
        stripped.startsWith("en") -> "en"
        stripped.startsWith("ja") || stripped.startsWith("jp") -> "ja"
        stripped.startsWith("ko") || stripped.startsWith("kr") -> "ko"
        else -> stripped.substringBefore('-')
    }
}

fun isBiliAiSubtitle(lan: String, type: Int): Boolean =
    type == 1 || lan.trim().lowercase(Locale.US).startsWith("ai-")

/**
 * Parses `data.subtitle.subtitles` from `x/player/wbi/v2` into protocol-agnostic [ExternalSubtitle]
 * tracks backed by `MimeTypes.TEXT_VTT` (transcoded lazily from Bilibili BCC JSON in
 * `SubtitleTranscodingDataSource`).
 *
 * Default selection matches official Bilibili behavior:
 * - Manual CC Chinese subtitles (`type == 0`, non-`ai-*`) are marked `isDefault = true`
 * - AI-generated subtitles (`ai-*` / `type == 1`) stay selectable (`isDefault = false`) so they do
 *   not double-stack on videos that already have burned-in Chinese captions.
 */
fun parseBiliSubtitles(playerV2Data: JSONObject): List<ExternalSubtitle> {
    val rows = playerV2Data.child("subtitle").rows("subtitles")
    if (rows.isEmpty()) return emptyList()

    data class RawSub(
        val url: String,
        val lan: String,
        val langCode: String,
        val label: String,
        val isAi: Boolean,
    )

    val parsed =
        rows.mapNotNull { row ->
            val url = normalizeBiliSubtitleUrl(row.optString("subtitle_url"))
            if (url.isBlank()) return@mapNotNull null
            val lan = row.optString("lan").trim()
            val lanDoc = row.optString("lan_doc").trim()
            val type = row.optInt("type", 0)
            val isAi = isBiliAiSubtitle(lan, type)
            val langCode = normalizeBiliSubtitleLanguage(lan)
            val label =
                when {
                    lanDoc.isNotBlank() -> lanDoc
                    lan.isNotBlank() -> lan
                    else -> "B 站字幕"
                }
            RawSub(url = url, lan = lan, langCode = langCode, label = label, isAi = isAi)
        }
    if (parsed.isEmpty()) return emptyList()

    // Order: manual Chinese CC -> other manual CC -> AI Chinese -> other AI
    val ordered =
        parsed.sortedWith(
            compareBy<RawSub> { it.isAi }
                .thenBy { if (it.langCode == "zh") 0 else 1 }
        )

    // Auto-default ONLY when a manual Chinese CC track exists
    val defaultUrl =
        ordered.firstOrNull { !it.isAi && it.langCode == "zh" }?.url

    return ordered.map { sub ->
        ExternalSubtitle(
            url = sub.url,
            label = sub.label,
            language = sub.langCode,
            mimeType = MimeTypes.TEXT_VTT,
            codec = "bili-bcc",
            isDefault = defaultUrl != null && sub.url == defaultUrl,
            isForced = false,
        )
    }
}

fun formatWebVttTimestamp(seconds: Double): String {
    val safeMs = (seconds.coerceAtLeast(0.0) * 1000.0).roundToLong()
    val hours = safeMs / 3_600_000L
    val minutes = (safeMs % 3_600_000L) / 60_000L
    val secs = (safeMs % 60_000L) / 1000L
    val millis = safeMs % 1000L
    return String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, minutes, secs, millis)
}

/**
 * Converts Bilibili BCC JSON (`{"body":[{"from":1.2,"to":3.5,"content":"..."}]}`) into a clean
 * standard WebVTT document. Returns `null` if the input is not valid BCC JSON.
 */
fun convertBiliBccJsonToWebVtt(rawJson: String): String? {
    val trimmed = rawJson.trim().removePrefix("\uFEFF")
    if (!trimmed.startsWith("{")) return null
    val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
    val body: JSONArray = root.optJSONArray("body") ?: return null

    val sb = StringBuilder(trimmed.length.coerceAtLeast(128))
    sb.append("WEBVTT\n\n")
    for (i in 0 until body.length()) {
        val cue = body.optJSONObject(i) ?: continue
        val from = cue.optDouble("from", -1.0)
        val to = cue.optDouble("to", -1.0)
        if (!from.isFinite() || !to.isFinite() || from < 0.0 || to <= from) continue
        val text =
            cue.optString("content")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace("-->", "->")
                .trim()
        if (text.isEmpty()) continue
        sb.append(formatWebVttTimestamp(from))
        sb.append(" --> ")
        sb.append(formatWebVttTimestamp(to))
        sb.append('\n')
        sb.append(text)
        sb.append("\n\n")
    }
    return sb.toString()
}

fun fetchBiliSubtitles(
    client: BiliClient,
    aid: String = "",
    bvid: String = "",
    cid: String = "",
    epId: String = "",
    referer: String = BILI_HOME,
): List<ExternalSubtitle> {
    if (cid.isBlank() || (aid.isBlank() && bvid.isBlank())) return emptyList()
    val params =
        buildMap<String, Any> {
            if (aid.isNotBlank()) put("aid", aid)
            if (bvid.isNotBlank()) put("bvid", bvid)
            put("cid", cid)
            if (epId.isNotBlank()) put("ep_id", epId)
        }
    return runCatching {
        val data = client.apiData("player/wbi/v2", params, referer)
        parseBiliSubtitles(data)
    }.getOrDefault(emptyList())
}
