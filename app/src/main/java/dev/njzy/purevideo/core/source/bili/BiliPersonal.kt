package dev.njzy.purevideo.core.source.bili

import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.source.child
import dev.njzy.purevideo.core.source.rows
import java.util.Locale
import org.json.JSONObject

val BILI_UP_SPACE_SORTS: List<NavigationNode> =
    listOf(
        NavigationNode("pubdate", "最新发布"),
        NavigationNode("click", "最多播放"),
        NavigationNode("stow", "最多收藏"),
    )

fun formatBiliCompactCount(v: Long): String =
    when {
        v >= 100_000_000L -> String.format(Locale.US, "%.1f亿", v / 100_000_000.0)
        v >= 10_000L -> String.format(Locale.US, "%.1f万", v / 10_000.0)
        v > 0L -> "$v"
        else -> "0"
    }

fun formatBiliCoins(raw: Double): String {
    if (!raw.isFinite() || raw < 0.0) return "0"
    return if (kotlin.math.abs(raw - raw.toLong()) < 0.05) "${raw.toLong()}"
    else String.format(Locale.US, "%.1f", raw)
}

/**
 * Pure JVM parser for `x/web-interface/nav` + `x/web-interface/nav/stat`.
 */
fun parseBiliProfileHeader(
    navData: JSONObject,
    statData: JSONObject = JSONObject(),
    loginExpired: Boolean = false,
): AccountProfileHeader {
    val isLogin = navData.optBoolean("isLogin", false) && !loginExpired
    if (!isLogin) {
        return AccountProfileHeader(
            isLoggedIn = false,
            loginExpired = loginExpired,
        )
    }
    val mid = navData.optLong("mid", 0L).takeIf { it > 0L }?.toString()
        ?: navData.optString("mid")
    val uname = navData.optString("uname").ifBlank { "B 站用户" }
    val face = normalizeBiliPic(navData.optString("face"))
    val level = navData.child("level_info").optInt("current_level", 0)
    val vipStatus = navData.optInt("vipStatus", 0)
    val vipLabelText = navData.child("vip_label").optString("text").trim()
    val vipLabel =
        when {
            vipStatus != 1 -> ""
            vipLabelText.isNotBlank() -> vipLabelText
            navData.optInt("vipType", 0) == 2 -> "年度大会员"
            else -> "大会员"
        }
    val coins = formatBiliCoins(navData.optDouble("money", 0.0))
    val following = statData.optLong("following", 0L).coerceAtLeast(0L)
    val follower = statData.optLong("follower", 0L).coerceAtLeast(0L)
    return AccountProfileHeader(
        mid = mid,
        name = uname,
        avatar = face,
        level = level,
        vipLabel = vipLabel,
        coins = coins,
        followingCount = following,
        followerCount = follower,
        isLoggedIn = true,
        loginExpired = false,
        isUpSpace = false,
    )
}

/**
 * Pure JVM parser for subscribed folders & UGC seasons (`x/v3/fav/folder/collected/list`).
 */
fun parseBiliCollectedFolders(data: JSONObject): List<NavigationNode> =
    data.rows("list").mapNotNull { item ->
        val id = item.optLong("id", 0L)
        val title = item.optString("title").trim()
        if (id <= 0L || title.isBlank()) return@mapNotNull null
        val count = item.optInt("media_count", 0)
        val type = item.optInt("type", 11)
        val isSeason = type == 21
        val prefix = if (isSeason) "sub_season:" else "sub_fav:"
        val tag = if (isSeason) "合集" else "订阅"
        val label = if (count > 0) "$title ($count)" else "$title · $tag"
        NavigationNode(
            id = "$prefix$id",
            name = label,
            type = if (isSeason) "sub_season" else "sub_fav",
        )
    }

/**
 * Pure JVM parser for subscribed UGC season items (`x/space/fav/season/list`).
 */
fun parseBiliSubSeasonResources(data: JSONObject): Pair<List<Entry>, Boolean> {
    val entries =
        data.rows("medias").mapNotNull { m ->
            val bvid = m.optString("bvid")
            if (!bvid.startsWith("BV")) return@mapNotNull null
            val upper = m.child("upper")
            val who = upper.optString("name")
            val face = normalizeBiliPic(upper.optString("face"))
            val cnt = m.child("cnt_info")
            val playCount = cnt.optLong("play", 0L)
            val dmCount = cnt.optLong("danmaku", 0L)
            val viewText = formatBiliWatchCount(playCount)
            val dmText = formatBiliDanmakuCount(dmCount)
            val note = listOf(who, formatBiliViewsCount(playCount)).filter { it.isNotBlank() }.joinToString(" · ")
            Entry(
                id = bvid,
                name = stripHtmlTags(m.optString("title")),
                art = normalizeBiliPic(m.optString("cover")),
                note = note,
                aid = m.optString("id"),
                duration = m.optLong("duration", 0L) * 1000L,
                authorName = who,
                authorAvatar = face,
                authorMid = upper.optString("mid"),
                viewText = viewText,
                danmakuText = dmText,
            )
        }
    return entries to data.optBoolean("has_more", false)
}

/**
 * Pure JVM parser for `x/space/bangumi/follow/list?type=1|2` (追番 / 追剧).
 * Produces 2:3 vertical poster cards linking straight to `ss:<season_id>` PGC detail pages.
 */
fun parseBiliBangumiFollowList(data: JSONObject): Pair<List<Entry>, Boolean> {
    val entries =
        data.rows("list").mapNotNull { item ->
            val seasonId = item.optLong("season_id", 0L)
            if (seasonId <= 0L) return@mapNotNull null
            val title = stripHtmlTags(item.optString("title"))
            if (title.isBlank()) return@mapNotNull null
            val cover = normalizeBiliPic(item.optString("cover"))
            val progress = item.optString("progress").trim()
            val indexShow = item.child("new_ep").optString("index_show").trim()
            val badge = item.optString("badge").trim()
            val subtitle =
                when {
                    progress.isNotBlank() -> progress
                    indexShow.isNotBlank() -> indexShow
                    else -> item.optString("season_type_name").trim()
                }
            val note =
                listOf(progress, indexShow)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(" · ")
            Entry(
                id = "ss:$seasonId",
                name = title,
                art = cover,
                banner = cover,
                note = note,
                subtitle = subtitle,
                badge = badge,
                seriesId = seasonId.toString(),
                itemType = "bili_pgc_season",
                fav = true,
            )
        }
    val pn = data.optInt("pn", 1)
    val ps = data.optInt("ps", 18).coerceAtLeast(1)
    val total = data.optInt("total", entries.size)
    val hasMore = entries.isNotEmpty() && pn * ps < total
    return entries to hasMore
}

/**
 * Pure JVM parser for `x/relation/followings` (关注 UP 主列表).
 */
fun parseBiliFollowings(data: JSONObject): Pair<List<Entry>, Boolean> {
    val entries =
        data.rows("list").mapNotNull { item ->
            val mid = item.optLong("mid", 0L)
            val uname = item.optString("uname").trim()
            if (mid <= 0L || uname.isBlank()) return@mapNotNull null
            val face = normalizeBiliPic(item.optString("face"))
            val sign = item.optString("sign").trim()
            val official = item.child("official_verify").optString("desc").trim()
            Entry(
                id = "up:$mid",
                name = uname,
                art = face,
                banner = face,
                note = sign.ifBlank { official },
                subtitle = official,
                folder = true,
                authorName = uname,
                authorAvatar = face,
                authorMid = mid.toString(),
                itemType = "bili_up",
            )
        }
    val total = data.optInt("total", entries.size)
    val hasMore = entries.isNotEmpty() && entries.size >= 20 && total > entries.size
    return entries to hasMore
}

/**
 * Pure JVM parser for UP Space header (`x/space/wbi/acc/info` + `x/relation/stat`).
 */
fun parseBiliUpSpaceHeader(
    infoData: JSONObject,
    statData: JSONObject = JSONObject(),
): AccountProfileHeader {
    val mid = infoData.optLong("mid", 0L).takeIf { it > 0L }?.toString()
        ?: infoData.optString("mid")
    val name = infoData.optString("name").ifBlank { "UP 主" }
    val face = normalizeBiliPic(infoData.optString("face"))
    val sign = infoData.optString("sign").trim()
    val level = infoData.optInt("level", 0)
    val vipLabel = infoData.child("vip").child("label").optString("text").trim()
    val follower = statData.optLong("follower", 0L).coerceAtLeast(0L)
    val following = statData.optLong("following", 0L).coerceAtLeast(0L)
    val isFollowed = infoData.optBoolean("is_followed", false)
    return AccountProfileHeader(
        mid = mid,
        name = name,
        avatar = face,
        sign = sign,
        level = level,
        vipLabel = vipLabel,
        followingCount = following,
        followerCount = follower,
        isLoggedIn = true,
        isUpSpace = true,
        isFollowing = isFollowed,
    )
}

/**
 * Pure JVM parser for UP Space video list (`x/space/wbi/arc/search`).
 */
fun parseBiliUpSpaceVideos(data: JSONObject): Pair<List<Entry>, Boolean> {
    val vlist = data.child("list").rows("vlist")
    val entries = vlist.mapNotNull { parseBiliFeedCard(it) }
    val page = data.child("page")
    val pn = page.optInt("pn", 1)
    val ps = page.optInt("ps", 18).coerceAtLeast(1)
    val count = page.optInt("count", entries.size)
    val hasMore = entries.isNotEmpty() && pn * ps < count
    return entries to hasMore
}

class BiliPersonal(private val client: BiliClient) {
    @Volatile private var cachedProfile: AccountProfileHeader? = null
    @Volatile private var cachedFavTabs: List<NavigationNode>? = null

    fun clearCaches() {
        cachedProfile = null
        cachedFavTabs = null
    }

    fun fetchProfileHeader(forceRefresh: Boolean = false): AccountProfileHeader {
        if (!client.isLoggedIn) {
            return AccountProfileHeader(isLoggedIn = false)
        }
        if (!forceRefresh) {
            cachedProfile?.let { return it }
        }
        return try {
            val navData = client.apiData("web-interface/nav")
            val statData = runCatching { client.apiData("web-interface/nav/stat") }.getOrDefault(JSONObject())
            parseBiliProfileHeader(navData, statData).also { cachedProfile = it }
        } catch (ex: BiliApiException) {
            if (ex.code == -101) {
                AccountProfileHeader(isLoggedIn = false, loginExpired = true).also { cachedProfile = it }
            } else {
                cachedProfile ?: AccountProfileHeader(isLoggedIn = true)
            }
        } catch (_: Exception) {
            cachedProfile ?: AccountProfileHeader(isLoggedIn = true)
        }
    }

    fun refreshLoginStatus(): Pair<CookieRefreshOutcome, AccountProfileHeader> {
        val outcome = runCatching { client.refreshSessionNow() }.getOrElse { CookieRefreshOutcome.Failed("error") }
        val profile = fetchProfileHeader(forceRefresh = true)
        return outcome to profile
    }

    private fun loadFavAndSubFolders(forceRefresh: Boolean = false): List<NavigationNode> {
        if (!forceRefresh) {
            cachedFavTabs?.let { return it }
        }
        val mid = client.mid
        if (mid.isBlank()) return emptyList()
        val created =
            runCatching {
                val data = client.apiData("v3/fav/folder/created/list-all", mapOf("up_mid" to mid))
                parseBiliFavFolders(data).filter { it.id.startsWith("fav:") }
            }.getOrDefault(emptyList())
        val collected =
            runCatching {
                val data =
                    client.apiData(
                        "v3/fav/folder/collected/list",
                        mapOf("up_mid" to mid, "pn" to 1, "ps" to 20, "platform" to "web"),
                    )
                parseBiliCollectedFolders(data)
            }.getOrDefault(emptyList())
        return (created + collected).also { cachedFavTabs = it }
    }

    /**
     * Loads the Personal Center (`我的`) page for the selected menu item.
     * `filterId` encoding:
     * - `"history"` (default)
     * - `"fav"` or `"fav|<subFolderId>"` (e.g. `"fav|fav:1234"`, `"fav|sub_fav:567"`, `"fav|sub_season:890"`)
     * - `"toview"`
     * - `"bangumi"` (追番, 2:3 vertical posters)
     * - `"cinema"` (追剧, 2:3 vertical posters)
     * - `"following"` (关注 UP 主列表)
     */
    fun personalPage(
        page: Int,
        cursor: String = "",
        filterId: String = "",
        forceRefreshProfile: Boolean = false,
    ): Page {
        val profile = fetchProfileHeader(forceRefresh = forceRefreshProfile)
        if (!profile.isLoggedIn) {
            return Page(
                sections = emptyList(),
                next = false,
                selectedFilterId = filterId.ifBlank { "history" },
                profileHeader = profile,
            )
        }

        val rawFilter = filterId.ifBlank { "history" }
        val sectionKey = rawFilter.substringBefore('|')
        val subFolderKey = rawFilter.substringAfter('|', "")

        return when (sectionKey) {
            "toview" -> {
                val entries = parseBiliToView(client.apiData("v2/history/toview/web"))
                Page(
                    sections = listOf(Section("", entries, wide = true, action = "detail", grid = true)),
                    next = false,
                    selectedFilterId = "toview",
                    profileHeader = profile,
                )
            }

            "fav" -> {
                val folders = loadFavAndSubFolders(forceRefresh = forceRefreshProfile)
                val activeFolder =
                    subFolderKey.takeIf { id -> id.isNotBlank() && folders.any { it.id == id } }
                        ?: folders.firstOrNull { it.id.startsWith("fav:") && it.type == "nonempty" }?.id
                        ?: folders.firstOrNull()?.id
                        ?: ""
                val (entries, hasMore) =
                    when {
                        activeFolder.startsWith("sub_season:") -> {
                            val seasonId = activeFolder.removePrefix("sub_season:")
                            val data =
                                client.apiData(
                                    "space/fav/season/list",
                                    mapOf("season_id" to seasonId, "pn" to page, "ps" to 18),
                                )
                            parseBiliSubSeasonResources(data)
                        }
                        activeFolder.startsWith("fav:") || activeFolder.startsWith("sub_fav:") -> {
                            val mediaId = activeFolder.substringAfter(':')
                            val data =
                                client.apiData(
                                    "v3/fav/resource/list",
                                    mapOf("media_id" to mediaId, "pn" to page, "ps" to 18),
                                )
                            parseBiliFavResources(data)
                        }
                        else -> emptyList<Entry>() to false
                    }
                val encodedSelected = if (activeFolder.isNotBlank()) "fav|$activeFolder" else "fav"
                Page(
                    sections = listOf(Section("", entries, wide = true, action = "detail", grid = true)),
                    next = hasMore,
                    filters = folders,
                    selectedFilterId = encodedSelected,
                    profileHeader = profile,
                )
            }

            "bangumi",
            "cinema" -> {
                val type = if (sectionKey == "bangumi") 1 else 2
                val mid = profile.mid.ifBlank { client.mid }
                val data =
                    client.apiData(
                        "space/bangumi/follow/list",
                        mapOf("vmid" to mid, "type" to type, "pn" to page, "ps" to 18),
                        "https://space.bilibili.com/$mid/bangumi",
                    )
                val (entries, hasMore) = parseBiliBangumiFollowList(data)
                Page(
                    sections = listOf(Section("", entries, wide = false, action = "detail", grid = true)),
                    next = hasMore,
                    selectedFilterId = sectionKey,
                    profileHeader = profile,
                )
            }

            "following" -> {
                val mid = profile.mid.ifBlank { client.mid }
                val data =
                    client.apiData(
                        "relation/followings",
                        mapOf(
                            "vmid" to mid,
                            "pn" to page,
                            "ps" to 24,
                            "order" to "desc",
                            "order_type" to "attention",
                        ),
                        "https://space.bilibili.com/$mid/fans/follow",
                    )
                val (entries, hasMore) = parseBiliFollowings(data)
                Page(
                    sections = listOf(Section("", entries, wide = true, action = "detail", grid = true)),
                    next = hasMore,
                    selectedFilterId = "following",
                    profileHeader = profile,
                )
            }

            else -> {
                // Default: history (mixed UGC + PGC)
                val params =
                    buildMap<String, Any> {
                        put("type", "all")
                        put("ps", 18)
                        if (page > 1 && cursor.isNotBlank()) {
                            val parts = cursor.split('|')
                            if (parts.size >= 3) {
                                put("max", parts[0])
                                put("view_at", parts[1])
                                put("business", parts[2])
                            }
                        }
                    }
                val data =
                    client.apiData(
                        "web-interface/history/cursor",
                        params,
                        "https://www.bilibili.com/account/history",
                    )
                val (entries, nextCur) = parseBiliHistoryFeed(data)
                Page(
                    sections = listOf(Section("", entries, wide = true, action = "play", grid = true)),
                    next = nextCur.isNotBlank(),
                    cursor = nextCur,
                    selectedFilterId = "history",
                    profileHeader = profile,
                )
            }
        }
    }

    /**
     * Full UP Space page (`up:<mid>`) with UP profile header, follower count, and sort tabs.
     */
    fun upSpacePage(mid: String, page: Int, order: String = "pubdate"): Page {
        val cleanMid = mid.removePrefix("up:").trim()
        val effectiveOrder =
            order.takeIf { id -> BILI_UP_SPACE_SORTS.any { it.id == id } } ?: "pubdate"
        val ref = "https://space.bilibili.com/$cleanMid"
        val header =
            if (page == 1) {
                runCatching {
                    val info = client.apiData("space/wbi/acc/info", mapOf("mid" to cleanMid), ref)
                    val stat =
                        runCatching { client.apiData("relation/stat", mapOf("vmid" to cleanMid), ref) }
                            .getOrDefault(JSONObject())
                    parseBiliUpSpaceHeader(info, stat)
                }.getOrNull()
            } else null

        val data =
            client.apiData(
                "space/wbi/arc/search",
                mapOf(
                    "mid" to cleanMid,
                    "pn" to page,
                    "ps" to 18,
                    "order" to effectiveOrder,
                ),
                ref,
            )
        val (entries, hasMore) = parseBiliUpSpaceVideos(data)
        return Page(
            sections = listOf(Section("", entries, wide = true, action = "detail", grid = true)),
            next = hasMore,
            filters = BILI_UP_SPACE_SORTS,
            selectedFilterId = effectiveOrder,
            profileHeader = header,
        )
    }

    fun addToView(bvid: String): Boolean {
        if (!client.isLoggedIn || bvid.isBlank()) return false
        val csrf = client.csrf
        if (csrf.isBlank()) return false
        val resp =
            client.postForm(
                BILI_API + "v2/history/toview/add",
                mapOf("bvid" to bvid, "csrf" to csrf),
                "${BILI_HOME}video/$bvid",
            )
        return resp.optInt("code", -1) == 0
    }

    fun removeFromToView(bvid: String): Boolean {
        if (!client.isLoggedIn || bvid.isBlank()) return false
        val csrf = client.csrf
        if (csrf.isBlank()) return false
        val resp =
            client.postForm(
                BILI_API + "v2/history/toview/del",
                mapOf("bvid" to bvid, "csrf" to csrf),
                "${BILI_HOME}video/$bvid",
            )
        return resp.optInt("code", -1) == 0
    }
}
