package dev.njzy.purevideo.core.source.bili

import dev.njzy.purevideo.core.model.BiliReply
import dev.njzy.purevideo.core.model.EntryInteractionState
import dev.njzy.purevideo.core.model.FavoriteFolderOption
import dev.njzy.purevideo.core.model.InteractionAction
import dev.njzy.purevideo.core.source.rows
import org.json.JSONObject

/**
 * Standardized outcome returned by every Bilibili write interaction (`BiliActions`).
 * Protocol-agnostic UI callers inspect [ok], [message], and [requiresLogin] without ever touching
 * Bilibili CSRF/API internals.
 */
data class BiliActionResult(
    val ok: Boolean,
    val message: String = "",
    val requiresLogin: Boolean = false,
    val code: Int = 0,
    val tripleLike: Boolean = false,
    val tripleCoin: Boolean = false,
    val tripleFav: Boolean = false,
    val tripleMultiply: Int = 0,
)

/**
 * Pure JVM parser for `GET /x/web-interface/archive/relation?bvid=...`.
 * Accepts both integer (`0/1/2`) and boolean representations for `coin`/`like`/`favorite`/`attention`.
 */
fun parseBiliArchiveRelation(data: JSONObject?): EntryInteractionState {
    if (data == null) return EntryInteractionState()
    val liked =
        data.optBoolean("like", false) ||
            data.optInt("like", 0) == 1
    val coinRaw = data.opt("coin")
    val coins =
        when (coinRaw) {
            is Number -> coinRaw.toInt().coerceIn(0, 2)
            is Boolean -> if (coinRaw) 1 else 0
            is String -> coinRaw.toIntOrNull()?.coerceIn(0, 2) ?: 0
            else -> 0
        }
    val favorited =
        data.optBoolean("favorite", false) ||
            data.optInt("favorite", 0) == 1
    val following =
        data.optBoolean("attention", false) ||
            data.optInt("attention", 0) == 1
    return EntryInteractionState(
        liked = liked,
        coins = coins,
        favorited = favorited,
        following = following,
    )
}

/**
 * Pure JVM parser for `GET /x/v3/fav/folder/created/list-all?up_mid=...&rid=<aid>&type=2`.
 * Preserves server `fav_state == 1` as [FavoriteFolderOption.selected].
 */
fun parseBiliFavFoldersForEntry(data: JSONObject?): List<FavoriteFolderOption> {
    if (data == null) return emptyList()
    return data.rows("list").mapNotNull { item ->
        val id = item.optLong("id", 0L)
        val title = item.optString("title").trim()
        if (id <= 0L || title.isBlank()) return@mapNotNull null
        FavoriteFolderOption(
            id = id.toString(),
            title = title,
            count = item.optInt("media_count", 0).coerceAtLeast(0),
            selected = item.optInt("fav_state", 0) == 1,
        )
    }
}

/**
 * Computes exact `(addMediaIds, delMediaIds)` diff for `POST /x/v3/fav/resource/deal`.
 * Deterministic order follows [initial]; unchanged folders are excluded from both lists.
 */
fun computeFavoriteFolderDiff(
    initial: List<FavoriteFolderOption>,
    selectedIds: Set<String>,
): Pair<List<String>, List<String>> {
    val addIds = mutableListOf<String>()
    val delIds = mutableListOf<String>()
    for (folder in initial) {
        val wasSelected = folder.selected
        val nowSelected = folder.id in selectedIds
        if (!wasSelected && nowSelected) {
            addIds += folder.id
        } else if (wasSelected && !nowSelected) {
            delIds += folder.id
        }
    }
    return addIds to delIds
}

/**
 * Pre-flight guard ensuring every mutating Bilibili request has an active login session and `bili_jct` CSRF token.
 * Returns `null` when valid, or an error [BiliActionResult] prompting login/refresh when missing.
 */
fun validateBiliActionCsrf(isLoggedIn: Boolean, csrf: String): BiliActionResult? {
    if (!isLoggedIn) {
        return BiliActionResult(
            ok = false,
            message = "请先扫码登录哔哩哔哩账号",
            requiresLogin = true,
            code = -101,
        )
    }
    if (csrf.isBlank()) {
        return BiliActionResult(
            ok = false,
            message = "缺少安全校验凭证（bili_jct），请刷新登录态或重新扫码",
            requiresLogin = true,
            code = -111,
        )
    }
    return null
}

/** Pure JVM form builders for every Phase 3 write endpoint. */
fun buildBiliLikeForm(
    bvid: String,
    like: Boolean,
    csrf: String,
    aid: String = "",
): Map<String, String> =
    linkedMapOf<String, String>().apply {
        val cleanAid = aid.trim()
        if (cleanAid.isNotBlank() && cleanAid.all { it.isDigit() }) {
            put("aid", cleanAid)
        }
        val cleanBvid = bvid.trim()
        if (cleanBvid.isNotBlank()) {
            put("bvid", cleanBvid)
        }
        put("like", if (like) "1" else "2")
        put("eab_x", "2")
        put("ramval", "0")
        put("source", "web_normal")
        put("ga", "1")
        put("csrf", csrf.trim())
    }

fun buildBiliCoinForm(
    bvid: String,
    multiply: Int,
    selectLike: Boolean,
    csrf: String,
    aid: String = "",
): Map<String, String> =
    linkedMapOf<String, String>().apply {
        val cleanAid = aid.trim()
        if (cleanAid.isNotBlank() && cleanAid.all { it.isDigit() }) {
            put("aid", cleanAid)
        }
        val cleanBvid = bvid.trim()
        if (cleanBvid.isNotBlank()) {
            put("bvid", cleanBvid)
        }
        put("multiply", multiply.coerceIn(1, 2).toString())
        put("select_like", if (selectLike) "1" else "0")
        put("cross_domain", "true")
        put("eab_x", "2")
        put("ramval", "0")
        put("source", "web_normal")
        put("ga", "1")
        put("csrf", csrf.trim())
    }

fun buildBiliFavoriteDealForm(
    aid: String,
    addMediaIds: List<String>,
    delMediaIds: List<String>,
    csrf: String,
): Map<String, String> =
    linkedMapOf(
        "rid" to aid.trim(),
        "type" to "2",
        "add_media_ids" to addMediaIds.filter { it.isNotBlank() }.joinToString(","),
        "del_media_ids" to delMediaIds.filter { it.isNotBlank() }.joinToString(","),
        "csrf" to csrf.trim(),
    )

fun buildBiliTripleForm(
    bvid: String,
    csrf: String,
    aid: String = "",
): Map<String, String> =
    linkedMapOf<String, String>().apply {
        val cleanAid = aid.trim()
        if (cleanAid.isNotBlank() && cleanAid.all { it.isDigit() }) {
            put("aid", cleanAid)
        }
        val cleanBvid = bvid.trim()
        if (cleanBvid.isNotBlank()) {
            put("bvid", cleanBvid)
        }
        put("eab_x", "2")
        put("ramval", "0")
        put("source", "web_normal")
        put("ga", "1")
        put("spmid", "333.788.0.0")
        put("statistics", "{\"appId\":100,\"platform\":5}")
        put("csrf", csrf.trim())
    }

fun buildBiliRelationForm(mid: String, follow: Boolean, csrf: String): Map<String, String> =
    linkedMapOf(
        "fid" to mid.removePrefix("up:").trim(),
        "act" to if (follow) "1" else "2",
        "re_src" to "11",
        "csrf" to csrf.trim(),
    )

fun buildBiliPgcFollowForm(seasonId: String, csrf: String): Map<String, String> =
    linkedMapOf(
        "season_id" to seasonId.removePrefix("ss:").trim(),
        "csrf" to csrf.trim(),
    )

fun buildBiliReplyLikeForm(
    aid: String,
    rpid: Long,
    like: Boolean,
    csrf: String,
): Map<String, String> =
    linkedMapOf(
        "type" to "1",
        "oid" to aid.trim(),
        "rpid" to rpid.toString(),
        "action" to if (like) "1" else "0",
        "csrf" to csrf.trim(),
    )

/**
 * Pure JVM optimistic UI state transition for entry-level interactions.
 * Pairs with [resolveInteractionOutcome] for deterministic rollback on failure.
 */
fun applyOptimisticInteraction(
    current: EntryInteractionState,
    action: InteractionAction,
    coinMultiply: Int = 1,
    coinSelectLike: Boolean = true,
    favoriteTarget: Boolean? = null,
): EntryInteractionState =
    when (action) {
        InteractionAction.LIKE ->
            if (current.liked) current
            else current.copy(liked = true, likeCount = current.likeCount + 1L)

        InteractionAction.UNLIKE ->
            if (!current.liked) current
            else current.copy(liked = false, likeCount = (current.likeCount - 1L).coerceAtLeast(0L))

        InteractionAction.COIN -> {
            val remaining = (2 - current.coins).coerceAtLeast(0)
            val addCoins = coinMultiply.coerceIn(1, 2).coerceAtMost(remaining)
            val shouldLike = coinSelectLike && !current.liked
            current.copy(
                coins = (current.coins + addCoins).coerceAtMost(2),
                coinCount = current.coinCount + addCoins,
                liked = if (shouldLike) true else current.liked,
                likeCount = if (shouldLike) current.likeCount + 1L else current.likeCount,
            )
        }

        InteractionAction.FAVORITE -> {
            val target = favoriteTarget ?: !current.favorited
            val delta =
                when {
                    target && !current.favorited -> 1L
                    !target && current.favorited -> -1L
                    else -> 0L
                }
            current.copy(
                favorited = target,
                favCount = (current.favCount + delta).coerceAtLeast(0L),
            )
        }

        InteractionAction.TRIPLE -> {
            val addLike = if (!current.liked) 1L else 0L
            val addCoins = (2 - current.coins).coerceAtLeast(0)
            val addFav = if (!current.favorited) 1L else 0L
            current.copy(
                liked = true,
                coins = (current.coins + addCoins).coerceAtMost(2),
                favorited = true,
                likeCount = current.likeCount + addLike,
                coinCount = current.coinCount + addCoins,
                favCount = current.favCount + addFav,
            )
        }

        InteractionAction.FOLLOW_CREATOR -> current.copy(following = true)
        InteractionAction.UNFOLLOW_CREATOR -> current.copy(following = false)
        InteractionAction.FOLLOW_SERIES -> current.copy(followedSeries = true)
        InteractionAction.UNFOLLOW_SERIES -> current.copy(followedSeries = false)
        InteractionAction.LIKE_COMMENT,
        InteractionAction.UNLIKE_COMMENT -> current
    }

/**
 * Reconciles an optimistic state transition against the server [result]:
 * - On idempotent server state codes (`34005` coin cap reached, `65006` already liked, `65004` not liked),
 *   synchronizes local state to match server truth instead of falsely resetting to empty.
 * - On other failures (`!result.ok`), rolls back deterministically to [previous].
 * - On `TRIPLE` success, reconciles exact flags returned by `/x/web-interface/archive/like/triple`.
 */
fun resolveInteractionOutcome(
    previous: EntryInteractionState,
    optimistic: EntryInteractionState,
    result: BiliActionResult,
    action: InteractionAction,
): EntryInteractionState {
    if (!result.ok) {
        return when {
            action == InteractionAction.COIN && result.code == 34005 ->
                previous.copy(coins = maxOf(previous.coins, 2))
            action == InteractionAction.LIKE && result.code == 65006 ->
                previous.copy(liked = true)
            action == InteractionAction.UNLIKE && result.code == 65004 ->
                previous.copy(liked = false)
            else -> previous
        }
    }
    if (action != InteractionAction.TRIPLE) return optimistic

    val finalLiked = previous.liked || result.tripleLike
    val addedCoins =
        if (result.tripleCoin) result.tripleMultiply.coerceIn(1, 2)
        else 0
    val finalCoins = (previous.coins + addedCoins).coerceIn(previous.coins, 2)
    val finalFav = previous.favorited || result.tripleFav
    return previous.copy(
        liked = finalLiked,
        coins = finalCoins,
        favorited = finalFav,
        likeCount = previous.likeCount + if (finalLiked && !previous.liked) 1L else 0L,
        coinCount = previous.coinCount + (finalCoins - previous.coins).coerceAtLeast(0),
        favCount = previous.favCount + if (finalFav && !previous.favorited) 1L else 0L,
    )
}

/**
 * Pure JVM optimistic toggle for comment likes (used by both detail comments overlay and cinema right wing).
 */
fun applyOptimisticReplyLike(reply: BiliReply, targetLiked: Boolean): BiliReply {
    if (reply.liked == targetLiked) return reply
    val delta = if (targetLiked) 1 else -1
    return reply.copy(
        liked = targetLiked,
        likes = (reply.likes + delta).coerceAtLeast(0),
    )
}

/**
 * Translates Bilibili interaction API error codes into concise, friendly Chinese messages.
 */
fun translateBiliActionError(
    code: Int,
    rawMessage: String,
    action: InteractionAction,
): String {
    val msg = rawMessage.trim()
    return when (code) {
        -101 -> "账号登录已失效，请重新扫码登录"
        -111 -> "安全校验失效，请刷新登录态后重试"
        -104 -> "硬币余额不足"
        -403 -> "触发 B 站安全校验（-403），请稍后再试"
        34005 -> "已达到本视频投币上限（最多 2 枚）"
        34002, 34003 -> "暂不支持给该稿件投币"
        65006 -> "已经点过赞了"
        65004 -> "暂未点赞该视频"
        22001, 22002, 22003 -> "无法关注该 UP 主"
        22014 -> "已达到关注数量上限"
        12002, 12009 -> "当前评论暂不支持点赞"
        else -> {
            val defaultLabel =
                when (action) {
                    InteractionAction.LIKE -> "点赞失败"
                    InteractionAction.UNLIKE -> "取消点赞失败"
                    InteractionAction.COIN -> "投币失败"
                    InteractionAction.FAVORITE -> "收藏更新失败"
                    InteractionAction.TRIPLE -> "一键三连失败"
                    InteractionAction.FOLLOW_CREATOR -> "关注失败"
                    InteractionAction.UNFOLLOW_CREATOR -> "取消关注失败"
                    InteractionAction.FOLLOW_SERIES -> "追番失败"
                    InteractionAction.UNFOLLOW_SERIES -> "取消追番失败"
                    InteractionAction.LIKE_COMMENT -> "评论点赞失败"
                    InteractionAction.UNLIKE_COMMENT -> "取消评论点赞失败"
                }
            if (msg.isNotBlank() && msg.length <= 36) "$defaultLabel：$msg"
            else "$defaultLabel，请稍后重试"
        }
    }
}

/**
 * Dedicated Bilibili interaction repository (`core/source/bili/BiliActions.kt`).
 * Encapsulates all relation queries and CSRF-authenticated write endpoints:
 * - Archive relation status (`archive/relation`)
 * - Created favorite folders with item state (`v3/fav/folder/created/list-all`)
 * - Like / unlike (`archive/like`)
 * - Coin (`coin/add`)
 * - Multi-folder favorite deal (`v3/fav/resource/deal`)
 * - One-click triple (`archive/like/triple`)
 * - Follow / unfollow creator (`relation/modify`)
 * - Follow / unfollow PGC season (`pgc/web/follow/add` & `del`)
 * - Comment like / unlike (`v2/reply/action`)
 */
class BiliActions(private val client: BiliClient) {
    private fun requireCsrf(): Pair<String?, BiliActionResult?> {
        val csrf = client.csrf
        val err = validateBiliActionCsrf(client.isLoggedIn, csrf)
        return if (err != null) null to err else csrf to null
    }

    private fun parsePostResult(
        resp: JSONObject,
        action: InteractionAction,
        successMessage: String,
    ): BiliActionResult {
        val code = resp.optInt("code", -1)
        if (code == 0) {
            return BiliActionResult(ok = true, message = successMessage, code = 0)
        }
        val rawMsg = resp.optString("message").ifBlank { resp.optString("msg") }
        return BiliActionResult(
            ok = false,
            message = translateBiliActionError(code, rawMsg, action),
            requiresLogin = code == -101 || code == -111,
            code = code,
        )
    }

    fun fetchArchiveRelation(bvid: String, aid: String = ""): EntryInteractionState =
        fetchArchiveRelationOrNull(bvid, aid) ?: EntryInteractionState()

    fun fetchArchiveRelationOrNull(bvid: String, aid: String = ""): EntryInteractionState? {
        val cleanBvid = bvid.trim()
        if (!client.isLoggedIn || !cleanBvid.startsWith("BV")) return null
        val ref = "${BILI_HOME}video/$cleanBvid"
        val primary =
            runCatching {
                val raw =
                    client.apiRaw(
                        "web-interface/archive/relation",
                        mapOf("bvid" to cleanBvid),
                        referer = ref,
                        includeOrigin = true,
                    )
                raw.optJSONObject("data")
            }.getOrNull()
        if (primary != null && (primary.has("like") || primary.has("coin") || primary.has("favorite"))) {
            return parseBiliArchiveRelation(primary)
        }
        // Fallback to Bilibili's 3 individual read endpoints if archive/relation is unavailable
        val hasLikeRaw =
            runCatching {
                client.apiRaw("web-interface/archive/has/like", mapOf("bvid" to cleanBvid), referer = ref, includeOrigin = true)
            }.getOrNull()
        val coinsRaw =
            runCatching {
                client.apiRaw("web-interface/archive/coins", mapOf("bvid" to cleanBvid), referer = ref, includeOrigin = true)
            }.getOrNull()
        val cleanAid = aid.trim().takeIf { it.isNotBlank() && it.all { ch -> ch.isDigit() } }.orEmpty()
        val favRaw =
            if (cleanAid.isNotBlank()) {
                runCatching {
                    client.apiRaw("v2/fav/video/favoured", mapOf("aid" to cleanAid), referer = ref, includeOrigin = true)
                }.getOrNull()
            } else null
        if (hasLikeRaw == null && coinsRaw == null && favRaw == null) return null
        val liked = hasLikeRaw?.optInt("data", 0) == 1
        val coins = coinsRaw?.optJSONObject("data")?.optInt("multiply", 0)?.coerceIn(0, 2) ?: 0
        val favorited = favRaw?.optJSONObject("data")?.optBoolean("favoured", false) == true
        return EntryInteractionState(liked = liked, coins = coins, favorited = favorited)
    }

    private fun resolveNumericAid(bvid: String, aid: String): String {
        val cleanAid = aid.trim()
        if (cleanAid.isNotBlank() && cleanAid.all { it.isDigit() }) return cleanAid
        return runCatching {
            client.apiData("web-interface/view", mapOf("bvid" to bvid), "${BILI_HOME}video/$bvid")
                .optString("aid")
                .trim()
                .takeIf { it.isNotBlank() && it.all { ch -> ch.isDigit() } }
                .orEmpty()
        }.getOrDefault("")
    }

    fun fetchFavoriteFolders(aid: String): List<FavoriteFolderOption> {
        val cleanAid = aid.trim()
        if (!client.isLoggedIn || cleanAid.isBlank()) return emptyList()
        val mid = client.mid
        if (mid.isBlank()) return emptyList()
        val data =
            client.apiData(
                "v3/fav/folder/created/list-all",
                mapOf(
                    "up_mid" to mid,
                    "rid" to cleanAid,
                    "type" to 2,
                ),
                BILI_HOME,
            )
        return parseBiliFavFoldersForEntry(data)
    }

    fun likeArchive(bvid: String, like: Boolean, aid: String = ""): BiliActionResult {
        val action = if (like) InteractionAction.LIKE else InteractionAction.UNLIKE
        val cleanBvid = bvid.trim()
        if (!cleanBvid.startsWith("BV")) {
            return BiliActionResult(ok = false, message = "无效的视频编号")
        }
        val ref = "${BILI_HOME}video/$cleanBvid/"
        return runCatching {
            val resolvedAid = resolveNumericAid(cleanBvid, aid)
            // Primary (App API when TV/HD QR access_key is available): mirrors PiliPlus `x/v2/view/like`
            if (client.accessKey.isNotBlank() && resolvedAid.isNotBlank()) {
                val appResp =
                    client.postAppForm(
                        "x/v2/view/like",
                        mapOf(
                            "aid" to resolvedAid,
                            "like" to if (like) "0" else "1",
                        ),
                    )
                if (appResp.optInt("code", -1) == 0) {
                    val toast =
                        appResp.optJSONObject("data")?.optString("toast").orEmpty().trim()
                            .ifBlank { if (like) "已点赞" else "已取消点赞" }
                    return@runCatching BiliActionResult(ok = true, message = toast, code = 0)
                }
            }
            val (csrf, err) = requireCsrf()
            if (err != null || csrf == null) return@runCatching err!!
            var resp =
                client.postForm(
                    BILI_API + "web-interface/archive/like",
                    buildBiliLikeForm(cleanBvid, like, csrf, aid = resolvedAid),
                    ref,
                )
            if (resp.optInt("code", -1) == -400) {
                resp =
                    client.postForm(
                        BILI_API + "web-interface/archive/like",
                        linkedMapOf(
                            "bvid" to cleanBvid,
                            "like" to if (like) "1" else "2",
                            "csrf" to csrf.trim(),
                        ),
                        ref,
                    )
            }
            parsePostResult(resp, action, if (like) "已点赞" else "已取消点赞")
        }.getOrElse {
            BiliActionResult(ok = false, message = if (like) "点赞失败，请稍后重试" else "取消点赞失败，请稍后重试")
        }
    }

    fun coinArchive(
        bvid: String,
        multiply: Int = 1,
        selectLike: Boolean = true,
        aid: String = "",
    ): BiliActionResult {
        val cleanBvid = bvid.trim()
        if (!cleanBvid.startsWith("BV")) {
            return BiliActionResult(ok = false, message = "无效的视频编号")
        }
        val clamped = multiply.coerceIn(1, 2)
        val ref = "${BILI_HOME}video/$cleanBvid/"
        return runCatching {
            val resolvedAid = resolveNumericAid(cleanBvid, aid)
            // Primary (App API via TV/HD QR access_key): avoids Web `/x/web-interface/coin/add` -403 risk block
            if (client.accessKey.isNotBlank() && resolvedAid.isNotBlank()) {
                val appResp =
                    client.postAppForm(
                        "x/v2/view/coin/add",
                        mapOf(
                            "aid" to resolvedAid,
                            "multiply" to clamped.toString(),
                            "select_like" to if (selectLike) "1" else "0",
                        ),
                    )
                val parsedApp =
                    parsePostResult(
                        appResp,
                        InteractionAction.COIN,
                        if (selectLike) "已投 $clamped 枚硬币并点赞" else "已投 $clamped 枚硬币",
                    )
                return@runCatching if (parsedApp.ok) {
                    val likedByCoin = appResp.optJSONObject("data")?.optBoolean("like", selectLike) ?: selectLike
                    parsedApp.copy(tripleLike = likedByCoin, tripleCoin = true, tripleMultiply = clamped)
                } else {
                    parsedApp
                }
            }
            val (csrf, err) = requireCsrf()
            if (err != null || csrf == null) return@runCatching err!!
            val primaryForm =
                if (resolvedAid.isNotBlank()) {
                    linkedMapOf(
                        "aid" to resolvedAid,
                        "multiply" to clamped.toString(),
                        "select_like" to if (selectLike) "1" else "0",
                        "cross_domain" to "true",
                        "eab_x" to "2",
                        "ramval" to "0",
                        "source" to "web_normal",
                        "ga" to "1",
                        "spmid" to "333.788.0.0",
                        "statistics" to "{\"appId\":100,\"platform\":5}",
                        "csrf" to csrf.trim(),
                    )
                } else {
                    buildBiliCoinForm(cleanBvid, clamped, selectLike, csrf)
                }
            var resp = client.postForm(BILI_API + "web-interface/coin/add", primaryForm, ref)
            if (resp.optInt("code", -1) == -400) {
                resp =
                    client.postForm(
                        BILI_API + "web-interface/coin/add",
                        linkedMapOf(
                            "bvid" to cleanBvid,
                            "multiply" to clamped.toString(),
                            "select_like" to if (selectLike) "1" else "0",
                            "cross_domain" to "true",
                            "csrf" to csrf.trim(),
                        ),
                        ref,
                    )
            }
            if (resp.optInt("code", -1) == -403 && client.accessKey.isBlank()) {
                return@runCatching BiliActionResult(
                    ok = false,
                    message = "请重新扫码登录以启用投币授权",
                    requiresLogin = true,
                    code = -403,
                )
            }
            val parsed =
                parsePostResult(
                    resp,
                    InteractionAction.COIN,
                    if (selectLike) "已投 $clamped 枚硬币并点赞" else "已投 $clamped 枚硬币",
                )
            if (parsed.ok) {
                val likedByCoin = resp.optJSONObject("data")?.optBoolean("like", selectLike) ?: selectLike
                parsed.copy(tripleLike = likedByCoin, tripleCoin = true, tripleMultiply = clamped)
            } else {
                parsed
            }
        }.getOrElse {
            BiliActionResult(ok = false, message = "投币失败，请稍后重试")
        }
    }

    fun dealFavorite(
        aid: String,
        bvid: String,
        addMediaIds: List<String>,
        delMediaIds: List<String>,
    ): BiliActionResult {
        val (csrf, err) = requireCsrf()
        if (err != null || csrf == null) return err!!
        val cleanAid = aid.trim()
        if (cleanAid.isBlank()) {
            return BiliActionResult(ok = false, message = "缺少视频编号，无法收藏")
        }
        if (addMediaIds.isEmpty() && delMediaIds.isEmpty()) {
            return BiliActionResult(ok = true, message = "收藏夹未变更")
        }
        val ref =
            if (bvid.startsWith("BV")) "${BILI_HOME}video/$bvid"
            else BILI_HOME
        return runCatching {
            val resp =
                client.postForm(
                    BILI_API + "v3/fav/resource/deal",
                    buildBiliFavoriteDealForm(cleanAid, addMediaIds, delMediaIds, csrf),
                    ref,
                )
            val msg =
                when {
                    addMediaIds.isNotEmpty() && delMediaIds.isEmpty() -> "已收藏到指定收藏夹"
                    addMediaIds.isEmpty() && delMediaIds.isNotEmpty() -> "已从收藏夹移出"
                    else -> "已更新收藏夹"
                }
            parsePostResult(resp, InteractionAction.FAVORITE, msg)
        }.getOrElse {
            BiliActionResult(ok = false, message = "收藏更新失败，请稍后重试")
        }
    }

    fun tripleArchive(bvid: String, aid: String = ""): BiliActionResult {
        val cleanBvid = bvid.trim()
        if (!cleanBvid.startsWith("BV")) {
            return BiliActionResult(ok = false, message = "无效的视频编号")
        }
        val ref = "${BILI_HOME}video/$cleanBvid/"
        return runCatching {
            val resolvedAid = resolveNumericAid(cleanBvid, aid)
            val resp =
                if (client.accessKey.isNotBlank() && resolvedAid.isNotBlank()) {
                    client.postAppForm("x/v2/view/like/triple", mapOf("aid" to resolvedAid))
                } else {
                    val (csrf, err) = requireCsrf()
                    if (err != null || csrf == null) return@runCatching err!!
                    client.postForm(
                        BILI_API + "web-interface/archive/like/triple",
                        buildBiliTripleForm(cleanBvid, csrf, aid = resolvedAid),
                        ref,
                    )
                }
            val code = resp.optInt("code", -1)
            if (code == -403 && client.accessKey.isBlank()) {
                return@runCatching BiliActionResult(
                    ok = false,
                    message = "请重新扫码登录以启用一键三连授权",
                    requiresLogin = true,
                    code = -403,
                )
            }
            if (code != 0) {
                val rawMsg = resp.optString("message").ifBlank { resp.optString("msg") }
                return@runCatching BiliActionResult(
                    ok = false,
                    message = translateBiliActionError(code, rawMsg, InteractionAction.TRIPLE),
                    requiresLogin = code == -101 || code == -111,
                    code = code,
                )
            }
            val data = resp.optJSONObject("data") ?: JSONObject()
            val tLike = data.optBoolean("like", true)
            val tCoin = data.optBoolean("coin", true)
            val tFav = data.optBoolean("fav", true)
            val tMul = data.optInt("multiply", if (tCoin) 2 else 0).coerceIn(0, 2)
            val feedback =
                when {
                    tLike && tCoin && tFav -> "一键三连成功"
                    tLike && tFav -> "已点赞并收藏（硬币已达上限或余额不足）"
                    else -> "三连状态已同步"
                }
            BiliActionResult(
                ok = true,
                message = feedback,
                code = 0,
                tripleLike = tLike,
                tripleCoin = tCoin,
                tripleFav = tFav,
                tripleMultiply = tMul,
            )
        }.getOrElse {
            BiliActionResult(ok = false, message = "一键三连失败，请稍后重试")
        }
    }

    fun modifyRelation(mid: String, follow: Boolean): BiliActionResult {
        val action = if (follow) InteractionAction.FOLLOW_CREATOR else InteractionAction.UNFOLLOW_CREATOR
        val (csrf, err) = requireCsrf()
        if (err != null || csrf == null) return err!!
        val cleanMid = mid.removePrefix("up:").trim()
        if (cleanMid.isBlank()) {
            return BiliActionResult(ok = false, message = "缺少 UP 主编号")
        }
        return runCatching {
            val resp =
                client.postForm(
                    BILI_API + "relation/modify",
                    buildBiliRelationForm(cleanMid, follow, csrf),
                    "https://space.bilibili.com/$cleanMid",
                )
            parsePostResult(resp, action, if (follow) "已关注 UP 主" else "已取消关注")
        }.getOrElse {
            BiliActionResult(ok = false, message = if (follow) "关注失败，请稍后重试" else "取消关注失败，请稍后重试")
        }
    }

    fun followPgcSeason(seasonId: String, follow: Boolean): BiliActionResult {
        val action = if (follow) InteractionAction.FOLLOW_SERIES else InteractionAction.UNFOLLOW_SERIES
        val (csrf, err) = requireCsrf()
        if (err != null || csrf == null) return err!!
        val cleanSid = seasonId.removePrefix("ss:").trim()
        if (cleanSid.isBlank()) {
            return BiliActionResult(ok = false, message = "缺少番剧编号")
        }
        val endpoint = if (follow) "web/follow/add" else "web/follow/del"
        return runCatching {
            val resp =
                client.postForm(
                    BILI_PGC_API + endpoint,
                    buildBiliPgcFollowForm(cleanSid, csrf),
                    "${BILI_HOME}bangumi/play/ss$cleanSid",
                )
            val code = resp.optInt("code", -1)
            if (code == 0) {
                val toast =
                    resp.optJSONObject("result")?.optString("toast").orEmpty().trim()
                        .ifBlank { if (follow) "已加入追番" else "已取消追番" }
                BiliActionResult(ok = true, message = toast, code = 0)
            } else {
                val rawMsg = resp.optString("message").ifBlank { resp.optString("msg") }
                BiliActionResult(
                    ok = false,
                    message = translateBiliActionError(code, rawMsg, action),
                    requiresLogin = code == -101 || code == -111,
                    code = code,
                )
            }
        }.getOrElse {
            BiliActionResult(ok = false, message = if (follow) "追番失败，请稍后重试" else "取消追番失败，请稍后重试")
        }
    }

    fun likeReply(aid: String, bvid: String, rpid: Long, like: Boolean): BiliActionResult {
        val action = if (like) InteractionAction.LIKE_COMMENT else InteractionAction.UNLIKE_COMMENT
        val (csrf, err) = requireCsrf()
        if (err != null || csrf == null) return err!!
        val cleanAid = aid.trim()
        if (cleanAid.isBlank() || rpid <= 0L) {
            return BiliActionResult(ok = false, message = "评论信息不完整")
        }
        val ref =
            when {
                bvid.startsWith("ep:") -> "${BILI_HOME}bangumi/play/ep${bvid.removePrefix("ep:")}"
                bvid.startsWith("BV") -> "${BILI_HOME}video/$bvid"
                else -> BILI_HOME
            }
        return runCatching {
            val resp =
                client.postForm(
                    BILI_API + "v2/reply/action",
                    buildBiliReplyLikeForm(cleanAid, rpid, like, csrf),
                    ref,
                )
            parsePostResult(resp, action, if (like) "已赞评论" else "已取消赞")
        }.getOrElse {
            BiliActionResult(ok = false, message = if (like) "评论点赞失败" else "取消点赞失败")
        }
    }
}
