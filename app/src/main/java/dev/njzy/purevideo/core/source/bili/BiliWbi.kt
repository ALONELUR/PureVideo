package dev.njzy.purevideo.core.source.bili

import dev.njzy.purevideo.core.model.digest
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val WBI_MIXIN_KEY_ENC_TAB =
    intArrayOf(
        46, 47, 18, 2, 53, 8, 23, 32,
        15, 50, 10, 31, 58, 3, 45, 35,
        27, 43, 5, 49, 33, 9, 42, 19,
        29, 28, 14, 39, 12, 38, 41, 13,
    )

private val WBI_INVALID_CHARS = Regex("[!'()*]")

/** Stable browser-like WebGL/anti-bot parameters required by Bilibili WBI endpoints. */
val BILI_WBI_DM_DEFAULTS: Map<String, String> =
    mapOf(
        "dm_img_list" to "[]",
        "dm_img_str" to "V2ViR0wgMS4wIChPcGVuR0wgRVMgMi4wIENocm9taXVtKQ",
        "dm_cover_img_str" to
            "QU5HTEUgKEdvb2dsZSwgVnVsa2FuIDEuMy4wIChTd2lmdFNoYWRlciBEZXZpY2UpLCBTd2lmdFNoYWRlciBkcml2ZXIpR29vZ2xlIEluYy4gKEdvb2dsZSk",
        "dm_img_inter" to """{"ds":[],"wh":[3840,2160,64],"of":[0,0,0]}""",
    )

fun mixWbiKey(rawKey: String): String {
    require(rawKey.length >= 59) { "WBI raw key length too short: ${rawKey.length}" }
    return buildString(32) {
        for (idx in WBI_MIXIN_KEY_ENC_TAB) {
            append(rawKey[idx])
        }
    }
}

fun extractWbiKeyFromUrls(imgUrl: String, subUrl: String): String {
    val imgKey = imgUrl.substringAfterLast('/').substringBefore('.')
    val subKey = subUrl.substringAfterLast('/').substringBefore('.')
    return mixWbiKey(imgKey + subKey)
}

fun withWbiDmParams(params: Map<String, Any>): Map<String, Any> {
    val out = LinkedHashMap<String, Any>(params.size + BILI_WBI_DM_DEFAULTS.size)
    out.putAll(params)
    for ((k, v) in BILI_WBI_DM_DEFAULTS) {
        if (k !in out) out[k] = v
    }
    return out
}

fun signWbi(
    params: Map<String, Any>,
    key: String,
    timeSec: Long = System.currentTimeMillis() / 1000L,
    includeDmParams: Boolean = false,
): String {
    val effectiveParams = if (includeDmParams) withWbiDmParams(params) else params
    val query =
        (effectiveParams + ("wts" to timeSec))
            .toSortedMap()
            .entries
            .joinToString("&") { (k, v) ->
                val cleaned = v.toString().replace(WBI_INVALID_CHARS, "")
                val encoded =
                    URLEncoder.encode(cleaned, "UTF-8")
                        .replace("+", "%20")
                        .replace("%7E", "~")
                "$k=$encoded"
            }
    return "$query&w_rid=${digest(query + key, "MD5")}"
}

/**
 * Pure JVM thread-safe WBI key cache with:
 * - Bounded TTL (default 6 hours)
 * - Automatic invalidation across calendar midnight in Asia/Shanghai (UTC+8, when Bilibili rotates keys)
 * - Explicit `invalidate()` hook for -352 / -412 self-healing retries
 */
class BiliWbiKeyCache(
    private val ttlMs: Long = 6L * 3600L * 1000L,
    private val zoneId: ZoneId = ZoneId.of("Asia/Shanghai"),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val lock = Any()
    @Volatile private var cachedKey: String = ""
    @Volatile private var fetchedAtMs: Long = 0L
    @Volatile private var fetchedDay: LocalDate? = null

    fun isValid(nowMs: Long = clockMs()): Boolean {
        val key = cachedKey
        val day = fetchedDay
        if (key.isBlank() || day == null) return false
        if (nowMs < fetchedAtMs) return false
        if (nowMs - fetchedAtMs >= ttlMs) return false
        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        return today == day
    }

    fun getOrFetch(fetcher: () -> String): String {
        val now = clockMs()
        if (isValid(now)) return cachedKey
        return synchronized(lock) {
            val recheckNow = clockMs()
            if (isValid(recheckNow)) return@synchronized cachedKey
            val fresh = fetcher()
            require(fresh.isNotBlank()) { "Empty WBI key returned" }
            cachedKey = fresh
            fetchedAtMs = recheckNow
            fetchedDay = Instant.ofEpochMilli(recheckNow).atZone(zoneId).toLocalDate()
            fresh
        }
    }

    fun seed(key: String, nowMs: Long = clockMs()) {
        if (key.isBlank()) return
        synchronized(lock) {
            cachedKey = key
            fetchedAtMs = nowMs
            fetchedDay = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        }
    }

    fun invalidate() {
        synchronized(lock) {
            cachedKey = ""
            fetchedAtMs = 0L
            fetchedDay = null
        }
    }
}
