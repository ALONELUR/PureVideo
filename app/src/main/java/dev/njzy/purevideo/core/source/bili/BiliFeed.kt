package dev.njzy.purevideo.core.source.bili

import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.source.Failure
import dev.njzy.purevideo.core.source.child
import dev.njzy.purevideo.core.source.rows
import dev.njzy.purevideo.core.source.url
import org.json.JSONArray
import org.json.JSONObject

class BiliFeed(
    private val client: BiliClient,
    private val pgc: BiliPgc,
) {
    @Volatile private var cachedFavFolders: List<NavigationNode>? = null

    fun clearFavCache() {
        cachedFavFolders = null
    }

    fun feed(
        n: String,
        page: Int,
        previous: List<Entry>,
        cursor: String = "",
        filterId: String = "",
        refreshSeq: Int = 0,
    ): Page {
        val web = "web-interface/"

        // Logged-in Dynamic feed (UGC + PGC)
        if (n == "dynamic") {
            val params =
                buildMap<String, Any> {
                    put("type", "video")
                    if (page > 1 && cursor.isNotBlank()) put("offset", cursor)
                }
            val data = client.apiData("polymer/web-dynamic/v1/feed/all", params, "https://t.bilibili.com/")
            val (entries, nextOffset) = parseBiliDynamicFeed(data)
            return Page(
                sections = listOf(Section("", entries)),
                next = nextOffset.isNotBlank(),
                cursor = nextOffset,
            )
        }

        // Logged-in Cloud History (UGC + PGC) with resume progress
        if (n == "history") {
            val params =
                buildMap<String, Any> {
                    put("type", "all")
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
            val data = client.apiData(web + "history/cursor", params, "https://www.bilibili.com/account/history")
            val (entries, nextCur) = parseBiliHistoryFeed(data)
            return Page(
                sections = listOf(Section("", entries, action = "play")),
                next = nextCur.isNotBlank(),
                cursor = nextCur,
            )
        }

        // Logged-in Favorites + Watch Later (supports UGC + OGV/PGC)
        if (n == "fav") {
            val folders =
                cachedFavFolders
                    ?: runCatching {
                            val mid = client.mid
                            parseBiliFavFolders(
                                client.apiData("v3/fav/folder/created/list-all", mapOf("up_mid" to mid))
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
                val entries = parseBiliToView(client.apiData("v2/history/toview/web"))
                Page(
                    sections = listOf(Section("", entries)),
                    next = false,
                    filters = folders,
                    selectedFilterId = activeFilter,
                )
            } else {
                val mediaId = activeFilter.removePrefix("fav:")
                val data =
                    client.apiData(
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

        // Home feed supports inline zone filtering for logged-in accounts
        val effectiveNode =
            if (n == "home" && client.source.isLoggedInBili && filterId.startsWith("zone:")) filterId else n
        val homeFilters =
            if (n == "home" && client.source.isLoggedInBili) BILI_DEFAULT_HOME_FILTERS else emptyList()
        val activeHomeFilter =
            if (homeFilters.isNotEmpty())
                filterId.takeIf { id -> homeFilters.any { it.id == id } } ?: "home"
            else ""

        val rawRows =
            when {
                effectiveNode == "hot" ->
                    client.apiData(web + "popular", mapOf("pn" to page, "ps" to 12)).rows("list")
                effectiveNode.startsWith("zone") ->
                    client.apiData(
                            web + "region/feed/rcmd",
                            mapOf(
                                "from_region" to effectiveNode.substringAfter(':'),
                                "display_id" to (page + refreshSeq).coerceAtLeast(1),
                                "request_cnt" to 12,
                            ),
                        )
                        .rows("archives")
                effectiveNode.startsWith("q:") ->
                    client.apiData(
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
                    client.apiData(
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
                    val prevAids = previous.filter { it.aid.isNotBlank() }.takeLast(12)
                    client.apiData(
                            web + "wbi/index/top/feed/rcmd",
                            mapOf(
                                "fresh_type" to if (page == 1 && refreshSeq > 0) 4 else 3,
                                "feed_version" to "V8",
                                "ps" to 12,
                                "fresh_idx" to freshIdx,
                                "fresh_idx_1h" to freshIdx,
                            ) +
                                if ((page > 1 || refreshSeq > 0) && prevAids.isNotEmpty())
                                    mapOf(
                                        "last_showlist" to
                                            prevAids.joinToString(",") { "av_" + it.aid }
                                    )
                                else emptyMap(),
                        )
                        .rows("item")
                }
            }

        val entries = rawRows.mapNotNull { parseBiliFeedCard(it) }
        return Page(
            sections = listOf(Section("", entries)),
            next = rawRows.isNotEmpty(),
            filters = homeFilters,
            selectedFilterId = activeHomeFilter,
        )
    }

    /**
     * Resolves UGC (`BV...` / `av<aid>`) and PGC (`ss:<id>` / `ep:<id>` / `redirect_url`) detail pages.
     */
    fun detail(e: Entry, selectedSeasonId: String = ""): Page {
        if (
            selectedSeasonId.startsWith("ss:") ||
                e.id.startsWith("ss:") ||
                e.id.startsWith("ep:") ||
                e.itemType == "bili_pgc_season" ||
                e.itemType == "bili_pgc_ep"
        ) {
            return pgc.detailPage(e, selectedSeasonId)
        }

        val isAv = e.id.startsWith("av", ignoreCase = true)
        val params =
            when {
                isAv -> mapOf("aid" to e.id.drop(2))
                Regex("BV[a-zA-Z0-9]{10}").matches(e.id) -> mapOf("bvid" to e.id)
                else -> throw Failure("无效的 B 站视频编号：${e.id}")
            }

        val d = client.apiData("web-interface/view", params)
        // Seamlessly route copyrighted BV items that redirect to PGC bangumi/movies/docs
        val redirectEpId = extractRedirectEpId(d.optString("redirect_url"))
        if (redirectEpId != null) {
            return pgc.detailPage(Entry("ep:$redirectEpId", e.name, itemType = "bili_pgc_ep"))
        }

        val baseCard =
            parseBiliFeedCard(d)
                ?: Entry(
                    id = d.optString("bvid").ifBlank { e.id },
                    name = stripHtmlTags(d.optString("title")),
                    art = normalizeBiliPic(d.optString("pic")),
                    aid = d.optString("aid"),
                    duration = d.optLong("duration", 0L) * 1000L,
                )
        val hero =
            baseCard.copy(
                note = d.optString("desc"),
                version = d.optString("cid"),
                progress = e.progress,
            )
        val parts =
            d.rows("pages").map {
                hero.copy(
                    version = it.optString("cid"),
                    name = "P${it.optInt("page")}  ${it.optString("part")}",
                    duration = it.optLong("duration", 0L) * 1000L,
                    progress = 0L,
                )
            }
        val season =
            d.child("ugc_season").rows("sections").map { group ->
                Section(
                    group.optString("title"),
                    group
                        .rows("episodes")
                        .filter { it.optString("bvid").startsWith("BV") }
                        .map {
                            Entry(
                                id = it.optString("bvid"),
                                name = stripHtmlTags(it.optString("title")),
                                art = normalizeBiliPic(it.child("arc").optString("pic")),
                                version = it.optString("cid").takeIf { c -> c != "0" }.orEmpty(),
                                aid = it.optString("aid"),
                                duration = it.child("arc").optLong("duration", 0L) * 1000L,
                            )
                        },
                )
            }
        val up = d.child("owner")
        return Page(
            sections =
                listOf(Section("分 P", parts, action = "play")) +
                    season +
                    Section(
                        "UP 主",
                        listOf(
                            Entry(
                                id = "up:" + up.optString("mid"),
                                name = up.optString("name"),
                                art = normalizeBiliPic(up.optString("face")),
                                folder = true,
                            )
                        ),
                    ),
            hero =
                hero.copy(
                    version =
                        parts.getOrNull(e.version.toIntOrNull()?.minus(1) ?: 0)?.version
                            ?: e.version.takeIf { it.length > 4 }
                            ?: hero.version
                ),
        )
    }

    fun comments(e: Entry, segmentIndex: Long): List<Dan> {
        if (e.version.isBlank()) return emptyList()
        val segUrl =
            url(
                BILI_API + "v2/dm/web/seg.so",
                "type" to 1,
                "oid" to e.version,
                "pid" to e.aid,
                "segment_index" to segmentIndex,
            )
        val ref =
            if (e.id.startsWith("ep:")) "${BILI_HOME}bangumi/play/ep${e.id.removePrefix("ep:")}"
            else "${BILI_HOME}video/${e.id}"
        return parseDanmakuProtobuf(client.rawBytes(segUrl, ref))
    }

    fun replies(
        aid: String,
        bvid: String,
        mode: Int = 3,
        nextOffset: String = "",
    ): BiliReplyPage {
        if (aid.isBlank()) return BiliReplyPage(0, emptyList(), "", true)
        val pag = JSONObject().put("offset", nextOffset).toString()
        val ref =
            if (bvid.startsWith("ep:")) "${BILI_HOME}bangumi/play/ep${bvid.removePrefix("ep:")}"
            else "${BILI_HOME}video/$bvid"
        val data =
            client.apiData(
                "v2/reply/wbi/main",
                mapOf(
                    "type" to 1,
                    "oid" to aid,
                    "mode" to mode,
                    "pagination_str" to pag,
                ),
                ref,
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
        val ref =
            if (bvid.startsWith("ep:")) "${BILI_HOME}bangumi/play/ep${bvid.removePrefix("ep:")}"
            else "${BILI_HOME}video/$bvid"
        val data =
            client.apiData(
                "v2/reply/reply",
                mapOf(
                    "type" to 1,
                    "oid" to aid,
                    "root" to rootRpid,
                    "pn" to page,
                    "ps" to 10,
                ),
                ref,
            )
        return parseBiliSubReplies(data)
    }

    fun related(bvid: String): List<Entry> {
        if (bvid.isBlank() || !bvid.startsWith("BV")) return emptyList()
        val raw =
            client.apiRaw(
                "web-interface/archive/related",
                mapOf("bvid" to bvid),
                "${BILI_HOME}video/$bvid",
            )
        val arr = raw.optJSONArray("data") ?: JSONArray()
        return parseBiliRelated(arr)
    }

    /**
     * Unified UGC + PGC progress heartbeat (`x/click-interface/web/heartbeat`):
     * - UGC: `type=3`, `aid`, `bvid`, `cid`, `played_time` (-1 when finished)
     * - PGC: `type=4`, `sub_type`, `sid`, `epid`, `aid`, `cid`, `played_time`
     */
    fun reportProgress(e: Entry, progressSec: Long, finished: Boolean = false) {
        if (!client.isLoggedIn) return
        val csrf = client.csrf
        if (csrf.isBlank() || e.version.isBlank()) return
        val isPgc = e.id.startsWith("ep:") || e.itemType == "bili_pgc_ep"
        val played = if (finished) -1L else progressSec.coerceAtLeast(0L)
        val nowSec = System.currentTimeMillis() / 1000L
        val form =
            buildMap {
                if (e.aid.isNotBlank()) put("aid", e.aid)
                if (!isPgc && e.id.startsWith("BV")) put("bvid", e.id)
                put("cid", e.version)
                put("played_time", played.toString())
                put("realtime", progressSec.coerceAtLeast(0L).toString())
                put("start_ts", nowSec.toString())
                put("dt", "2")
                put("play_type", "0")
                put("csrf", csrf)
                if (isPgc) {
                    val epId = e.id.removePrefix("ep:")
                    val sid = e.seriesId.removePrefix("ss:")
                    put("type", "4")
                    put("sub_type", pgc.seasonTypeFor(sid).toString())
                    if (sid.isNotBlank()) put("sid", sid)
                    if (epId.isNotBlank()) put("epid", epId)
                } else {
                    put("type", "3")
                }
            }
        val ref =
            if (isPgc) "${BILI_HOME}bangumi/play/ep${e.id.removePrefix("ep:")}"
            else "${BILI_HOME}video/${e.id}"
        runCatching {
            client.postForm(BILI_API + "click-interface/web/heartbeat", form, ref)
        }
    }
}
