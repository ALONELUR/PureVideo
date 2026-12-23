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

class Failure(val label: String) : IOException()

fun safe(s: String) = s.toHttpUrl().also { require(it.username.isEmpty() && it.password.isEmpty()) }

fun HttpUrl.same(b: HttpUrl) = scheme == b.scheme && host == b.host && port == b.port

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
            listOf("Cookie", "Authorization", "X-Emby-Token", "X-Emby-Authorization")
                .forEach { b.removeHeader(it) }
        }
        request = b.build()
    }
    error("redirect")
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

fun SourceInstance.auth() =
    when (kind) {
        Kind.EMBY ->
            mapOf(
                "X-Emby-Authorization" to
                    "MediaBrowser Client=\"PureVideo\", Device=\"PICO Space Pro\", DeviceId=\"$id\", Version=\"1.0.36\""
            ) + if (secret.isBlank()) emptyMap() else mapOf("X-Emby-Token" to secret)
        Kind.JELLYFIN -> {
            val tokenPart = if (secret.isBlank()) "" else ", Token=\"$secret\""
            mapOf(
                "Authorization" to
                    "MediaBrowser Client=\"PureVideo\", Device=\"PICO Space Pro\", DeviceId=\"$id\", Version=\"1.0.36\"$tokenPart"
            ) + if (secret.isBlank()) emptyMap() else mapOf("X-Emby-Token" to secret)
        }
        Kind.DAV ->
            if (user.isEmpty()) emptyMap()
            else mapOf("Authorization" to Credentials.basic(user, secret, Charsets.UTF_8))
        else -> emptyMap()
    }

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
            h + mapOf("Content-Type" to "application/json"),
            if (body == null) "GET" else "POST",
            body.toString(),
        )
        .use { JSONObject(it.body!!.string()) }

fun jsonArray(url: String, h: Map<String, String>) =
    request(url, h + mapOf("Content-Type" to "application/json"), "GET").use {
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
