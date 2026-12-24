package dev.njzy.purevideo.core.source

import android.content.Context
import dev.njzy.purevideo.core.model.*
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*

open class Failure(val label: String) : IOException()

fun safe(s: String) = s.toHttpUrl().also { require(it.username.isEmpty() && it.password.isEmpty()) }

fun HttpUrl.same(b: HttpUrl) = scheme == b.scheme && host == b.host && port == b.port

@Volatile var pureVideoAppVersion: String = DEFAULT_PUREVIDEO_VERSION

val SENSITIVE_AUTH_HEADER_NAMES: List<String> =
    listOf("Cookie", "Authorization", "X-Emby-Token", "X-Emby-Authorization")

fun isSensitiveAuthHeader(name: String): Boolean =
    SENSITIVE_AUTH_HEADER_NAMES.any { it.equals(name, ignoreCase = true) }

private val secureRedirectInterceptor = Interceptor { chain ->
    var request = chain.request()
    var hops = 0
    while (true) {
        val res = chain.proceed(request)
        if (!res.isRedirect) return@Interceptor res
        res.close()
        val u = request.url
        val next = u.resolve(res.header("Location").orEmpty()) ?: throw IOException()
        if (
            ++hops > 5 ||
                u.isHttps && !next.isHttps ||
                next.username.isNotEmpty() ||
                next.password.isNotEmpty()
        )
            throw IOException()
        val b = request.newBuilder().url(next)
        if (!u.same(next)) {
            if (request.method != "GET") throw IOException()
            SENSITIVE_AUTH_HEADER_NAMES.forEach { b.removeHeader(it) }
        }
        request = b.build()
    }
    error("redirect")
}

/**
 * Shared OkHttpClient builder for streaming players (ExoPlayer / DetailThemeAudioPlayer) that
 * enforces cross-origin credential stripping while always preserving `User-Agent`, and injects
 * same-origin Emby/Jellyfin/WebDAV headers for requests targeting `source.root` (e.g., when a
 * primary video lives on a cross-origin CDN while external subtitles remain on the media server).
 */
fun buildScopedSourceHttpClient(
    base: OkHttpClient,
    source: SourceInstance?,
    allowedOriginUrls: List<HttpUrl>,
    hasInitialAuthHeaders: Boolean,
    appVersion: String = pureVideoAppVersion,
): OkHttpClient {
    val rootHttp =
        source?.root?.takeIf { it.isNotBlank() }?.let { runCatching { safe(it) }.getOrNull() }
    val allAllowed =
        if (rootHttp != null && allowedOriginUrls.none { it.same(rootHttp) }) {
            allowedOriginUrls + rootHttp
        } else {
            allowedOriginUrls
        }
    return base
        .newBuilder()
        .addNetworkInterceptor { chain ->
            val req = chain.request()
            val allowed = !hasInitialAuthHeaders || allAllowed.any { req.url.same(it) }
            val b = req.newBuilder()
            if (!allowed) {
                SENSITIVE_AUTH_HEADER_NAMES.forEach { b.removeHeader(it) }
            }
            if (source != null && (source.isMediaServer || source.kind == Kind.DAV)) {
                val isSameRoot = rootHttp != null && req.url.same(rootHttp)
                val resolved = source.mediaHeaders(sameOrigin = isSameRoot, appVersion = appVersion)
                resolved["User-Agent"]?.let { ua ->
                    if (req.header("User-Agent").isNullOrBlank()) {
                        b.header("User-Agent", ua)
                    }
                }
                if (isSameRoot) {
                    resolved.forEach { (k, v) ->
                        if (isSensitiveAuthHeader(k) && req.header(k).isNullOrBlank()) {
                            b.header(k, v)
                        }
                    }
                }
            }
            chain.proceed(b.build())
        }
        .build()
}

val client =
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(secureRedirectInterceptor)
        .build()

@Volatile private var artHttpClient: OkHttpClient? = null

/** Dedicated high-concurrency image loader HTTP client (16 reqs/host + 96 MiB disk cache). */
fun artClient(ctx: Context): OkHttpClient {
    artHttpClient?.let { return it }
    return synchronized(client) {
        artHttpClient?.let { return@synchronized it }
        val disp =
            Dispatcher().apply {
                maxRequests = 48
                maxRequestsPerHost = 16
            }
        val cacheDir = File(ctx.cacheDir, "pv_art_cache")
        OkHttpClient.Builder()
            .dispatcher(disp)
            .connectionPool(ConnectionPool(16, 2, TimeUnit.MINUTES))
            .cache(Cache(cacheDir, 96L * 1024 * 1024))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(secureRedirectInterceptor)
            .build()
            .also { artHttpClient = it }
    }
}

/**
 * Unified HTTP request header resolver for all non-Bilibili HTTP sources (`EMBY`, `JELLYFIN`, `DAV`).
 * - Always emits a consistent `User-Agent` (same-origin AND cross-origin 302 CDN hops).
 * - Only emits sensitive auth headers (`X-Emby-Authorization` / `Authorization` / `X-Emby-Token`)
 *   when `sameOrigin == true`.
 * - Explicitly returns `emptyMap()` for `Kind.BILI` so Bilibili's own browser/AppSign headers remain untouched.
 */
fun SourceInstance.mediaHeaders(
    sameOrigin: Boolean,
    appVersion: String = pureVideoAppVersion,
): Map<String, String> =
    when (kind) {
        Kind.EMBY -> {
            val idInfo = resolveMediaServerIdentity(this, appVersion)
            val base = linkedMapOf("User-Agent" to idInfo.userAgent)
            if (sameOrigin) {
                val tokenPart = if (secret.isBlank()) "" else ", Token=\"$secret\""
                base["X-Emby-Authorization"] =
                    "MediaBrowser Client=\"${idInfo.clientName}\", Device=\"${idInfo.deviceName}\", DeviceId=\"$id\", Version=\"${idInfo.clientVersion}\"$tokenPart"
                if (secret.isNotBlank()) base["X-Emby-Token"] = secret
            }
            base
        }
        Kind.JELLYFIN -> {
            val idInfo = resolveMediaServerIdentity(this, appVersion)
            val base = linkedMapOf("User-Agent" to idInfo.userAgent)
            if (sameOrigin) {
                val tokenPart = if (secret.isBlank()) "" else ", Token=\"$secret\""
                base["Authorization"] =
                    "MediaBrowser Client=\"${idInfo.clientName}\", Device=\"${idInfo.deviceName}\", DeviceId=\"$id\", Version=\"${idInfo.clientVersion}\"$tokenPart"
                if (secret.isNotBlank()) base["X-Emby-Token"] = secret
            }
            base
        }
        Kind.DAV -> {
            val base = linkedMapOf("User-Agent" to defaultPureVideoUserAgent(appVersion))
            if (sameOrigin && user.isNotEmpty()) {
                base["Authorization"] = Credentials.basic(user, secret, Charsets.UTF_8)
            }
            base
        }
        else -> emptyMap()
    }

fun SourceInstance.headersForUrl(
    targetUrl: HttpUrl?,
    appVersion: String = pureVideoAppVersion,
): Map<String, String> {
    val rootHttp = root.takeIf { it.isNotBlank() }?.let { runCatching { safe(it) }.getOrNull() }
    val sameOrigin = targetUrl != null && rootHttp != null && targetUrl.same(rootHttp)
    return mediaHeaders(sameOrigin = sameOrigin, appVersion = appVersion)
}

fun SourceInstance.auth(appVersion: String = pureVideoAppVersion): Map<String, String> =
    mediaHeaders(sameOrigin = true, appVersion = appVersion)

fun request(
    url: String,
    h: Map<String, String> = emptyMap(),
    method: String = "GET",
    body: String = "",
): Response {
    val builder = Request.Builder().url(safe(url))
    h.forEach { (k, v) -> builder.header(k, v) }
    val r =
        client
            .newCall(
                builder
                    .method(
                        method,
                        if (method in listOf("GET", "HEAD")) null else body.toRequestBody(),
                    )
                    .build()
            )
            .execute()
    if (!r.isSuccessful) {
        r.close()
        throw Failure(
            when (r.code) {
                401,
                403 -> "认证失败或无访问权限"
                404 -> "资源不存在"
                412 -> "访问受限，请稍后再试"
                else -> "连接失败 · HTTP ${r.code}"
            }
        )
    }
    return r
}

fun json(url: String, h: Map<String, String>, body: JSONObject? = null) =
    request(
            url,
            if (body == null) h else h + mapOf("Content-Type" to "application/json"),
            if (body == null) "GET" else "POST",
            body?.toString().orEmpty(),
        )
        .use { JSONObject(it.body!!.string()) }

fun jsonArray(url: String, h: Map<String, String>) =
    request(url, h, "GET").use {
        val text = it.body!!.string().trim()
        if (text.startsWith("[")) JSONArray(text)
        else JSONObject(text).optJSONArray("Items") ?: JSONArray()
    }

fun JSONObject.rows(k: String) =
    optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

fun JSONObject.child(k: String) = optJSONObject(k) ?: JSONObject()

fun url(base: String, vararg params: Pair<String, Any>) =
    safe(base)
        .newBuilder()
        .apply { params.forEach { addQueryParameter(it.first, it.second.toString()) } }
        .build()
        .toString()
