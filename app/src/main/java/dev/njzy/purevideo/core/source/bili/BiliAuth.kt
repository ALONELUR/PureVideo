package dev.njzy.purevideo.core.source.bili

import dev.njzy.purevideo.core.model.Kind
import dev.njzy.purevideo.core.model.SourceInstance
import dev.njzy.purevideo.core.source.client
import dev.njzy.purevideo.core.source.safe
import dev.njzy.purevideo.core.source.url
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import okhttp3.Cookie
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Bilibili official Web RSA-2048 public key for `correspondPath` cookie refresh. */
private const val BILI_CORRESPOND_PUBLIC_KEY_B64 =
    "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDLgd2OAkcGVtoE3ThUREbio0Eg" +
        "Uc/prcajMKXvkCKFCWhJYJcLkcM2DKKcSeFpD/j6Boy538YXnR6VhcuUJOhH2x71" +
        "nzPjfdTcqMz7djHum0qSZA0AyCBDABUqCrfNgCiJ00Ra7GmRj+YCK1NJEuewlb40" +
        "JNrRuoEUXpabUzGB8QIDAQAB"

private val REFRESH_CSRF_HTML_REGEX = Regex("""<div\s+id="1-name">([a-zA-Z0-9]+)</div>""")
private val SECURE_RANDOM = SecureRandom()

fun parseCookieMap(raw: String): LinkedHashMap<String, String> {
    val map = LinkedHashMap<String, String>()
    if (raw.isBlank()) return map
    for (part in raw.split(';')) {
        val trimmed = part.trim()
        if (trimmed.isEmpty()) continue
        val eq = trimmed.indexOf('=')
        if (eq <= 0) continue
        val key = trimmed.substring(0, eq).trim()
        val value = trimmed.substring(eq + 1).trim()
        if (key.isNotEmpty()) {
            map[key] = value
        }
    }
    return map
}

fun formatCookieMap(map: Map<String, String>): String =
    map.entries
        .filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
        .joinToString("; ") { (k, v) -> "$k=$v" }

/**
 * Merges multiple cookie strings into a single deduplicated `Cookie` header.
 * Later non-blank values override earlier keys while preserving order.
 */
fun mergeCookies(vararg cookieStrings: String): String {
    val merged = LinkedHashMap<String, String>()
    for (raw in cookieStrings) {
        if (raw.isBlank()) continue
        for ((k, v) in parseCookieMap(raw)) {
            if (v.isNotBlank() || k !in merged) {
                merged[k] = v
            }
        }
    }
    return formatCookieMap(merged)
}

/**
 * Extracts `name=value` pairs from HTTP `Set-Cookie` headers and merges them over [existing].
 */
fun mergeCookiesWithSetCookie(existing: String, setCookieHeaders: List<String>): String {
    val updates =
        setCookieHeaders
            .mapNotNull { header ->
                val pair = header.substringBefore(';').trim()
                val eq = pair.indexOf('=')
                if (eq > 0) pair else null
            }
            .joinToString("; ")
    return mergeCookies(existing, updates)
}

fun extractCookieValueRaw(cookie: String, name: String): String {
    if (cookie.isBlank() || name.isBlank()) return ""
    return parseCookieMap(cookie)[name].orEmpty()
}

/**
 * Supports both legacy raw cookie strings AND JSON-encoded [BiliCredentials] secrets.
 */
fun extractCookieValueFromSecret(secret: String, name: String): String {
    if (secret.isBlank() || name.isBlank()) return ""
    val creds = BiliCredentials.decodeSecret(secret)
    return extractCookieValueRaw(creds.cookie, name)
}

/**
 * Generates Bilibili's `b_lsid` anti-risk fingerprint: `${8 uppercase hex}_${uppercase hex timestamp}`.
 */
fun generateBiliLsid(
    nowMs: Long = System.currentTimeMillis(),
    randomHex8: String? = null,
): String {
    val prefix =
        randomHex8?.take(8)?.uppercase(Locale.US)?.padStart(8, '0')
            ?: buildString(8) {
                repeat(8) {
                    append(Integer.toHexString(SECURE_RANDOM.nextInt(16)).uppercase(Locale.US))
                }
            }
    val tsHex = java.lang.Long.toHexString(nowMs.coerceAtLeast(0L)).uppercase(Locale.US)
    return "${prefix}_$tsHex"
}

/**
 * Generates Bilibili's `_uuid` browser fingerprint (`8-4-4-4-12` + 5-digit ms + `infoc`).
 */
fun generateBiliUuid(nowMs: Long = System.currentTimeMillis()): String {
    val base = UUID.randomUUID().toString().uppercase(Locale.US)
    val suffix = String.format(Locale.US, "%05d", Math.floorMod(nowMs, 100_000L))
    return "${base}${suffix}infoc"
}

fun generateFallbackBuvid3(): String = "${UUID.randomUUID().toString().uppercase(Locale.US)}infoc"

/**
 * Encrypts `"refresh_<timestampMs>"` with Bilibili's RSA-OAEP (SHA-256 + MGF1-SHA256) public key
 * and returns the lowercase hex `correspondPath`.
 */
fun generateCorrespondPath(timestampMs: Long): String {
    val keyBytes = Base64.getDecoder().decode(BILI_CORRESPOND_PUBLIC_KEY_B64)
    val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
    val cipher = Cipher.getInstance("RSA/ECB/OAEPPadding")
    val oaepSpec =
        OAEPParameterSpec(
            "SHA-256",
            "MGF1",
            MGF1ParameterSpec.SHA256,
            PSource.PSpecified.DEFAULT,
        )
    cipher.init(Cipher.ENCRYPT_MODE, publicKey, oaepSpec)
    val encrypted = cipher.doFinal("refresh_$timestampMs".toByteArray(Charsets.UTF_8))
    return buildString(encrypted.size * 2) {
        for (b in encrypted) {
            append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
        }
    }
}

fun parseRefreshCsrfFromHtml(html: String): String =
    REFRESH_CSRF_HTML_REGEX.find(html)?.groupValues?.getOrNull(1).orEmpty()

sealed interface CookieRefreshOutcome {
    data object Skipped : CookieRefreshOutcome
    data class Valid(val checkedAtMs: Long) : CookieRefreshOutcome
    data class Refreshed(val updatedCredentials: BiliCredentials) : CookieRefreshOutcome
    data object Expired : CookieRefreshOutcome
    data class Failed(val reason: String) : CookieRefreshOutcome
}

private const val COOKIE_CHECK_INTERVAL_MS = 24L * 3600L * 1000L

object BiliAuth {
    private fun getRaw(targetUrl: String, headers: Map<String, String>): Pair<Int, String> {
        val b = Request.Builder().url(safe(targetUrl)).get()
        headers.forEach { (k, v) -> b.header(k, v) }
        client.newCall(b.build()).execute().use { r ->
            return r.code to (r.body?.string().orEmpty())
        }
    }

    private fun postFormRaw(
        targetUrl: String,
        headers: Map<String, String>,
        form: Map<String, String>,
    ): Triple<Int, String, List<String>> {
        val body =
            form.entries.joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }
        val b = Request.Builder().url(safe(targetUrl)).post(body.toRequestBody())
        headers.forEach { (k, v) -> b.header(k, v) }
        b.header("Content-Type", "application/x-www-form-urlencoded")
        b.header("Origin", BILI_ORIGIN)
        client.newCall(b.build()).execute().use { r ->
            return Triple(r.code, r.body?.string().orEmpty(), r.headers.values("Set-Cookie"))
        }
    }

    fun generateQr(): JSONObject {
        val (_, text) = getRaw(BILI_QR_API + "generate", BILI_BROWSER_HEADERS)
        return JSONObject(text).getJSONObject("data")
    }

    fun pollQr(qrcodeKey: String): Pair<Int, SourceInstance?> {
        val pollUrl = url(BILI_QR_API + "poll", "qrcode_key" to qrcodeKey)
        val req =
            Request.Builder()
                .url(safe(pollUrl))
                .apply { BILI_BROWSER_HEADERS.forEach { (k, v) -> header(k, v) } }
                .get()
                .build()
        client.newCall(req).execute().use { r ->
            val bodyJson = JSONObject(r.body?.string().orEmpty())
            val data = bodyJson.optJSONObject("data") ?: JSONObject()
            val code = data.optInt("code", -1)
            if (code != 0) return code to null

            val parsedCookies =
                Cookie.parseAll(safe(BILI_QR_API), r.headers)
                    .joinToString("; ") { "${it.name}=${it.value}" }
            val mergedCookie = mergeCookiesWithSetCookie(parsedCookies, r.headers.values("Set-Cookie"))
            val refreshToken = data.optString("refresh_token").trim()

            val (_, navText) =
                getRaw(
                    BILI_API + "web-interface/nav",
                    BILI_BROWSER_HEADERS + ("Cookie" to mergedCookie),
                )
            val nav = JSONObject(navText).getJSONObject("data")
            check(nav.optBoolean("isLogin", false)) { "QR login nav verification failed" }

            val creds =
                BiliCredentials(
                    cookie = mergedCookie,
                    refreshToken = refreshToken,
                    lastCookieCheckMs = System.currentTimeMillis(),
                )
            return 0 to
                SourceInstance(
                    kind = Kind.BILI,
                    name = "B 站 · " + nav.optString("uname").ifBlank { "用户" },
                    secret = creds.encodeSecret(),
                    accountScope = nav.optString("mid"),
                )
        }
    }

    /**
     * Checks `passport-login/web/cookie/info` and executes silent RSA-OAEP Web Cookie rotation
     * (`correspond/1/<hex>` -> `cookie/refresh` -> `confirm/refresh`) when needed.
     * Never logs or exposes any cookie/token value.
     */
    fun checkAndRefreshCookie(
        creds: BiliCredentials,
        force: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): CookieRefreshOutcome {
        if (!creds.isLoggedIn || creds.refreshToken.isBlank()) return CookieRefreshOutcome.Skipped
        if (!force && creds.lastCookieCheckMs > 0L && nowMs - creds.lastCookieCheckMs < COOKIE_CHECK_INTERVAL_MS) {
            return CookieRefreshOutcome.Skipped
        }
        val oldCsrf = extractCookieValueRaw(creds.cookie, "bili_jct")
        if (oldCsrf.isBlank()) return CookieRefreshOutcome.Skipped

        val fullCookie = mergeCookies(creds.fingerprintCookie(), creds.cookie)
        val headers = BILI_BROWSER_HEADERS + ("Cookie" to fullCookie)

        // Step 1: Query cookie/info
        val infoUrl = url(BILI_PASSPORT_API + "cookie/info", "csrf" to oldCsrf)
        val (infoHttp, infoText) = runCatching { getRaw(infoUrl, headers) }.getOrElse {
            return CookieRefreshOutcome.Failed("network_info")
        }
        if (infoHttp !in 200..299) return CookieRefreshOutcome.Failed("http_$infoHttp")
        val infoJson = runCatching { JSONObject(infoText) }.getOrNull()
            ?: return CookieRefreshOutcome.Failed("invalid_info_json")
        val infoCode = infoJson.optInt("code", -1)
        if (infoCode == -101) return CookieRefreshOutcome.Expired
        if (infoCode != 0) return CookieRefreshOutcome.Failed("info_code_$infoCode")

        val infoData = infoJson.optJSONObject("data") ?: JSONObject()
        val needsRefresh = infoData.optBoolean("refresh", false)
        if (!needsRefresh) return CookieRefreshOutcome.Valid(nowMs)

        val timestamp = infoData.optLong("timestamp", nowMs)
        // Step 2: Generate RSA-OAEP correspondPath
        val correspondPath = runCatching { generateCorrespondPath(timestamp) }.getOrElse {
            return CookieRefreshOutcome.Failed("rsa_encrypt")
        }

        // Step 3: Fetch refresh_csrf HTML
        val correspondUrl = "https://www.bilibili.com/correspond/1/$correspondPath"
        val (corrHttp, corrHtml) = runCatching { getRaw(correspondUrl, headers) }.getOrElse {
            return CookieRefreshOutcome.Failed("network_correspond")
        }
        if (corrHttp !in 200..299) return CookieRefreshOutcome.Failed("correspond_http_$corrHttp")
        val refreshCsrf = parseRefreshCsrfFromHtml(corrHtml)
        if (refreshCsrf.isBlank()) return CookieRefreshOutcome.Failed("missing_refresh_csrf")

        // Step 4: POST cookie/refresh
        val (refHttp, refText, setCookies) =
            runCatching {
                postFormRaw(
                    BILI_PASSPORT_API + "cookie/refresh",
                    headers,
                    mapOf(
                        "csrf" to oldCsrf,
                        "refresh_csrf" to refreshCsrf,
                        "source" to "main_web",
                        "refresh_token" to creds.refreshToken,
                    ),
                )
            }.getOrElse {
                return CookieRefreshOutcome.Failed("network_refresh")
            }
        if (refHttp !in 200..299) return CookieRefreshOutcome.Failed("refresh_http_$refHttp")
        val refJson = runCatching { JSONObject(refText) }.getOrNull()
            ?: return CookieRefreshOutcome.Failed("invalid_refresh_json")
        if (refJson.optInt("code", -1) != 0) {
            return CookieRefreshOutcome.Failed("refresh_code_${refJson.optInt("code")}")
        }
        val refData = refJson.optJSONObject("data") ?: JSONObject()
        val newRefreshToken = refData.optString("refresh_token").ifBlank { creds.refreshToken }
        val newAccountCookie = mergeCookiesWithSetCookie(creds.cookie, setCookies)
        val newCsrf = extractCookieValueRaw(newAccountCookie, "bili_jct").ifBlank { oldCsrf }

        // Step 5: POST confirm/refresh using NEW cookie + OLD refresh_token
        val newHeaders =
            BILI_BROWSER_HEADERS +
                ("Cookie" to mergeCookies(creds.fingerprintCookie(), newAccountCookie))
        runCatching {
            postFormRaw(
                BILI_PASSPORT_API + "confirm/refresh",
                newHeaders,
                mapOf(
                    "csrf" to newCsrf,
                    "refresh_token" to creds.refreshToken,
                ),
            )
        }

        val updated =
            creds.copy(
                cookie = newAccountCookie,
                refreshToken = newRefreshToken,
                lastCookieCheckMs = nowMs,
            )
        return CookieRefreshOutcome.Refreshed(updated)
    }
}
