package dev.njzy.purevideo.core.source.bili

import dev.njzy.purevideo.core.source.rows
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.Inflater
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject

const val LIVE_WS_HEADER_LEN = 16
const val LIVE_PROTO_JSON = 0
const val LIVE_PROTO_INT = 1
const val LIVE_PROTO_ZLIB = 2
const val LIVE_OP_HEARTBEAT = 2
const val LIVE_OP_HEARTBEAT_REPLY = 3
const val LIVE_OP_MESSAGE = 5
const val LIVE_OP_AUTH = 7
const val LIVE_OP_AUTH_REPLY = 8

data class LiveWsPacket(
    val protoVer: Int,
    val operation: Int,
    val body: ByteArray,
)

data class BiliLiveDanmuHost(
    val host: String,
    val wssPort: Int = 443,
)

data class BiliLiveDanmuInfo(
    val token: String,
    val hosts: List<BiliLiveDanmuHost>,
)

/**
 * Pure JVM parser for `xlive/web-room/v1/index/getDanmuInfo`.
 */
fun parseBiliLiveDanmuInfo(data: JSONObject): BiliLiveDanmuInfo {
    val token = data.optString("token").trim()
    val hosts =
        data.rows("host_list").mapNotNull { h ->
            val host = h.optString("host").trim()
            val wssPort = h.optInt("wss_port", 443).takeIf { it > 0 } ?: 443
            if (host.isBlank()) null else BiliLiveDanmuHost(host, wssPort)
        }
    return BiliLiveDanmuInfo(
        token = token,
        hosts = hosts.ifEmpty { listOf(BiliLiveDanmuHost("broadcastlv.chat.bilibili.com", 443)) },
    )
}

/**
 * Encodes a single Bilibili Live binary WebSocket frame with 16-byte Big-Endian header.
 */
fun encodeLiveWsPacket(
    protoVer: Int,
    operation: Int,
    body: ByteArray,
    sequence: Int = 1,
): ByteArray {
    val totalLen = LIVE_WS_HEADER_LEN + body.size
    val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.BIG_ENDIAN)
    buf.putInt(totalLen)
    buf.putShort(LIVE_WS_HEADER_LEN.toShort())
    buf.putShort(protoVer.toShort())
    buf.putInt(operation)
    buf.putInt(sequence)
    buf.put(body)
    return buf.array()
}

/**
 * Builds the `op=7` authentication packet for a Bilibili live room (`protover=2` zlib).
 */
fun encodeLiveAuthPacket(
    roomId: Long,
    uid: Long = 0L,
    token: String = "",
    buvid: String = "",
): ByteArray {
    val payload =
        JSONObject()
            .put("uid", uid.coerceAtLeast(0L))
            .put("roomid", roomId)
            .put("protover", LIVE_PROTO_ZLIB)
            .put("buvid", buvid)
            .put("platform", "web")
            .put("type", 2)
            .apply { if (token.isNotBlank()) put("key", token) }
            .toString()
            .toByteArray(Charsets.UTF_8)
    return encodeLiveWsPacket(LIVE_PROTO_INT, LIVE_OP_AUTH, payload, sequence = 1)
}

/**
 * Builds the `op=2` 30-second keep-alive heartbeat packet.
 */
fun encodeLiveHeartbeatPacket(): ByteArray =
    encodeLiveWsPacket(
        protoVer = LIVE_PROTO_INT,
        operation = LIVE_OP_HEARTBEAT,
        body = "[object Object]".toByteArray(Charsets.UTF_8),
        sequence = 1,
    )

private fun inflateZlibBounded(compressed: ByteArray, maxOutputBytes: Int = 4 * 1024 * 1024): ByteArray {
    val inflater = Inflater()
    try {
        inflater.setInput(compressed)
        val out = ByteArrayOutputStream(compressed.size * 2)
        val buf = ByteArray(4096)
        while (!inflater.finished() && out.size() < maxOutputBytes) {
            val n = inflater.inflate(buf)
            if (n > 0) {
                out.write(buf, 0, n)
            } else if (inflater.needsInput() || inflater.needsDictionary()) {
                break
            } else {
                break
            }
        }
        return out.toByteArray()
    } finally {
        inflater.end()
    }
}

/**
 * Pure JVM decoder for Bilibili live WebSocket frames:
 * - Splits concatenated frames cleanly
 * - Decompresses `protoVer == 2` (zlib) frames recursively into inner JSON message packets
 * - Guards against malformed/truncated packets without throwing
 */
fun decodeLiveWsPackets(raw: ByteArray, depth: Int = 0): List<LiveWsPacket> {
    if (raw.size < LIVE_WS_HEADER_LEN || depth > 3) return emptyList()
    val out = mutableListOf<LiveWsPacket>()
    val buf = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
    var offset = 0
    while (offset + LIVE_WS_HEADER_LEN <= raw.size) {
        val packetLen = buf.getInt(offset)
        val headerLen = buf.getShort(offset + 4).toInt() and 0xFFFF
        val protoVer = buf.getShort(offset + 6).toInt() and 0xFFFF
        val operation = buf.getInt(offset + 8)
        if (packetLen < headerLen || headerLen < LIVE_WS_HEADER_LEN || offset + packetLen > raw.size) {
            break
        }
        val bodyStart = offset + headerLen
        val bodyLen = packetLen - headerLen
        val body =
            if (bodyLen > 0) raw.copyOfRange(bodyStart, bodyStart + bodyLen) else ByteArray(0)
        if (protoVer == LIVE_PROTO_ZLIB && body.isNotEmpty()) {
            val inflated = runCatching { inflateZlibBounded(body) }.getOrNull()
            if (inflated != null && inflated.isNotEmpty()) {
                out += decodeLiveWsPackets(inflated, depth + 1)
            }
        } else {
            out += LiveWsPacket(protoVer = protoVer, operation = operation, body = body)
        }
        offset += packetLen
    }
    return out
}

/**
 * Pure JVM parser extracting a [Dan] from a live `DANMU_MSG` JSON notification.
 */
fun parseLiveDanmuMessage(jsonText: String, timestampMs: Long): Dan? {
    if (jsonText.isBlank()) return null
    val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
    val cmd = obj.optString("cmd")
    if (cmd != "DANMU_MSG" && !cmd.startsWith("DANMU_MSG:")) return null
    val info = obj.optJSONArray("info") ?: return null
    val text = info.optString(1).trim()
    if (text.isBlank()) return null
    val meta = info.optJSONArray(0)
    val rawMode = meta?.optInt(1, 1) ?: 1
    val mode = if (rawMode in 1..5) rawMode else 1
    val size = (meta?.optInt(2, 25) ?: 25).coerceIn(16, 32)
    val color = (meta?.optInt(3, 0xFFFFFF) ?: 0xFFFFFF) and 0xFFFFFF
    return Dan(
        at = timestampMs.coerceAtLeast(0L),
        mode = mode,
        size = size,
        color = color,
        text = text.take(150),
    )
}

/**
 * Extracts all `DANMU_MSG` items from a raw WebSocket binary frame (including zlib `ver=2` batches).
 */
fun extractLiveDanmakuFromFrame(raw: ByteArray, timestampMs: Long): List<Dan> {
    val packets = decodeLiveWsPackets(raw)
    if (packets.isEmpty()) return emptyList()
    val out = mutableListOf<Dan>()
    for (pkt in packets) {
        if (pkt.operation == LIVE_OP_MESSAGE && pkt.body.isNotEmpty()) {
            val json = String(pkt.body, Charsets.UTF_8)
            parseLiveDanmuMessage(json, timestampMs)?.let { out += it }
        }
    }
    return out
}

/**
 * Lifecycle-safe OkHttp WebSocket live danmaku client:
 * - Fetches WBI-signed `getDanmuInfo`
 * - Connects via WSS, sends `op=7` auth + 30s `op=2` heartbeat
 * - Decodes `ver=0` & `ver=2` zlib `DANMU_MSG` packets in real time
 * - Cleanly closes socket & cancels heartbeat timer on `close()` with zero leaks
 */
class BiliLiveDanmakuClient(
    private val biliClient: BiliClient,
    private val roomId: Long,
    private val timestampProvider: () -> Long,
    private val onDanmaku: (List<Dan>) -> Unit,
) {
    private val closed = AtomicBoolean(false)
    private val hostIndex = AtomicInteger(0)
    private val reconnectCount = AtomicInteger(0)

    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var heartbeatFuture: ScheduledFuture<*>? = null
    @Volatile private var danmuInfo: BiliLiveDanmuInfo? = null

    private val wsHttpClient: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .build()

    private val scheduler =
        Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "bili-live-dm-$roomId").apply { isDaemon = true }
        }

    fun start() {
        if (closed.get() || roomId <= 0L) return
        scheduler.execute {
            if (closed.get()) return@execute
            val info =
                runCatching {
                    val data =
                        biliClient.liveData(
                            "xlive/web-room/v1/index/getDanmuInfo",
                            mapOf("id" to roomId, "type" to 0),
                            referer = "${BILI_LIVE_HOME}$roomId",
                            useWbi = true,
                        )
                    parseBiliLiveDanmuInfo(data)
                }.getOrElse {
                    BiliLiveDanmuInfo(
                        token = "",
                        hosts = listOf(BiliLiveDanmuHost("broadcastlv.chat.bilibili.com", 443)),
                    )
                }
            danmuInfo = info
            if (!closed.get()) {
                connectCurrentHost(info)
            }
        }
    }

    private fun connectCurrentHost(info: BiliLiveDanmuInfo) {
        if (closed.get() || info.hosts.isEmpty()) return
        val idx = Math.floorMod(hostIndex.get(), info.hosts.size)
        val target = info.hosts[idx]
        val wsUrl = "wss://${target.host}:${target.wssPort}/sub"
        val uid = if (biliClient.isLoggedIn) biliClient.mid.toLongOrNull() ?: 0L else 0L
        val buvid = runCatching { biliClient.currentBuvid3 }.getOrDefault("")
        val req =
            Request.Builder()
                .url(wsUrl)
                .header("User-Agent", BILI_USER_AGENT)
                .header("Origin", BILI_LIVE_ORIGIN)
                .build()

        val ws =
            wsHttpClient.newWebSocket(
                req,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        if (closed.get()) {
                            webSocket.close(1000, "closed")
                            return
                        }
                        reconnectCount.set(0)
                        val authBytes = encodeLiveAuthPacket(roomId, uid, info.token, buvid)
                        webSocket.send(authBytes.toByteString())
                        startHeartbeat(webSocket)
                    }

                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        if (closed.get()) return
                        val items = extractLiveDanmakuFromFrame(bytes.toByteArray(), timestampProvider())
                        if (items.isNotEmpty()) {
                            onDanmaku(items)
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        stopHeartbeat()
                        scheduleReconnect()
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        stopHeartbeat()
                    }
                },
            )
        webSocket = ws
    }

    private fun startHeartbeat(ws: WebSocket) {
        stopHeartbeat()
        if (closed.get()) return
        val hb = encodeLiveHeartbeatPacket().toByteString()
        heartbeatFuture =
            runCatching {
                scheduler.scheduleAtFixedRate(
                    {
                        if (!closed.get()) {
                            runCatching { ws.send(hb) }
                        }
                    },
                    30L,
                    30L,
                    TimeUnit.SECONDS,
                )
            }.getOrNull()
    }

    private fun stopHeartbeat() {
        heartbeatFuture?.cancel(false)
        heartbeatFuture = null
    }

    private fun scheduleReconnect() {
        if (closed.get()) return
        val attempt = reconnectCount.incrementAndGet()
        if (attempt > 3) return
        val info = danmuInfo ?: return
        hostIndex.incrementAndGet()
        runCatching {
            scheduler.schedule(
                {
                    if (!closed.get()) connectCurrentHost(info)
                },
                (attempt * 2L).coerceAtMost(6L),
                TimeUnit.SECONDS,
            )
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        stopHeartbeat()
        runCatching { webSocket?.close(1000, "leave_room") }
        runCatching { webSocket?.cancel() }
        webSocket = null
        runCatching { scheduler.shutdownNow() }
        runCatching { wsHttpClient.dispatcher.executorService.shutdown() }
        runCatching { wsHttpClient.connectionPool.evictAll() }
    }
}
