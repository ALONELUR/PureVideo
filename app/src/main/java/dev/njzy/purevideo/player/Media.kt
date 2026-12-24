package dev.njzy.purevideo.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.*
import androidx.media3.common.util.*
import androidx.media3.datasource.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.*
import androidx.media3.extractor.*
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.ts.*
import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.source.*
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

class SpeedTransferListener(private val meter: TransferSpeedMeter) : TransferListener {
    override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}

    override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}

    override fun onBytesTransferred(
        source: DataSource,
        dataSpec: DataSpec,
        isNetwork: Boolean,
        bytesTransferred: Int,
    ) {
        if (isNetwork && bytesTransferred > 0) {
            meter.onBytes(bytesTransferred)
        }
    }

    override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
}

/**
 * Refreshes a PlaybackTarget when auto-retrying after mid-stream failure or expired 302/signed link:
 * - Emby: re-fetches fresh play URL & PlaySessionId via Emby(source).play(item), preserving selected ISO title
 * - Bilibili: re-fetches fresh signed DASH/MP4 stream URL via Bili.play(item)
 * - WebDAV / direct HTTP(S) / local: creates a fresh PlaybackTarget session so AuthReader/OkHttp reconnect cleanly
 */
fun refreshPlaybackTarget(
    current: PlaybackTarget,
    embyFetcher: (SourceInstance, Entry) -> PlaybackTarget = { src, item -> Emby(src).play(item) },
    biliFetcher: (SourceInstance, Entry) -> PlaybackTarget = { src, item ->
        Bili(src).play(item, current.selectedVideoQn, current.selectedAudioId)
    },
): PlaybackTarget =
    when (current.source.kind) {
        Kind.EMBY,
        Kind.JELLYFIN -> {
            val fresh = embyFetcher(current.source, current.item)
            PlaybackTarget(
                source = fresh.source,
                item = fresh.item.copy(iso = fresh.item.iso || current.item.iso),
                url = fresh.url,
                headers = fresh.headers,
                audio = fresh.audio,
                titles = current.titles,
                title = current.title,
                externalSubs = fresh.externalSubs,
                episodeQueue = current.episodeQueue.ifEmpty { fresh.episodeQueue },
                seriesSeasons = current.seriesSeasons.ifEmpty { fresh.seriesSeasons },
                selectedSeasonId = current.selectedSeasonId.ifBlank { fresh.selectedSeasonId },
            )
        }
        Kind.BILI -> biliFetcher(current.source, current.item)
        else ->
            PlaybackTarget(
                source = current.source,
                item = current.item,
                url = current.url,
                headers = current.headers,
                audio = current.audio,
                titles = current.titles,
                title = current.title,
                videoOptions = current.videoOptions,
                audioOptions = current.audioOptions,
                selectedVideoQn = current.selectedVideoQn,
                selectedAudioId = current.selectedAudioId,
                externalSubs = current.externalSubs,
                episodeQueue = current.episodeQueue,
                seriesSeasons = current.seriesSeasons,
                selectedSeasonId = current.selectedSeasonId,
                videoUrls = current.videoUrls,
                audioUrls = current.audioUrls,
                videoSegments = current.videoSegments,
                chunkedRange = current.chunkedRange,
                isPreview = current.isPreview,
                previewNotice = current.previewNotice,
                isLive = current.isLive,
                liveRoomId = current.liveRoomId,
            )
    }

private class GraphicReader(val language: String?) : ElementaryStreamReader {
    lateinit var output: TrackOutput
    private val data = ByteArrayOutputStream()
    private var pts = 0L

    override fun createTracks(out: ExtractorOutput, ids: TsPayloadReader.TrackIdGenerator) {
        ids.generateNewId()
        output = out.track(ids.trackId, C.TRACK_TYPE_TEXT)
        output.format(
            Format.Builder()
                .setId(ids.formatId)
                .setLanguage(language)
                .setSampleMimeType(MimeTypes.APPLICATION_PGS)
                .build()
        )
    }

    override fun seek() {
        data.reset()
    }

    override fun packetStarted(time: Long, flags: Int) {
        if (data.size() == 0) pts = time
    }

    override fun consume(b: ParsableByteArray) {
        val count = b.bytesLeft()
        if (data.size() + count > 8 * 1024 * 1024) data.reset()
        data.write(b.data, b.position, count)
        b.skipBytes(count)
    }

    override fun packetFinished(last: Boolean) {
        val a = data.toByteArray()
        var i = 0
        while (i + 3 <= a.size) {
            val kind = a[i].toInt() and 255
            i += 3 + ((a[i + 1].toInt() and 255) * 256 + (a[i + 2].toInt() and 255))
            if (kind == 128 && i <= a.size) {
                output.sampleData(ParsableByteArray(a), i)
                output.sampleMetadata(pts, C.BUFFER_FLAG_KEY_FRAME, i, 0, null)
                data.reset()
                data.write(a, i, a.size - i)
                break
            }
        }
    }
}

private class BluRayReaders : TsPayloadReader.Factory {
    val base =
        DefaultTsPayloadReaderFactory(
            DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS
        )

    override fun createInitialPayloadReaders() = base.createInitialPayloadReaders()

    override fun createPayloadReader(type: Int, info: TsPayloadReader.EsInfo): TsPayloadReader? =
        when (type) {
            0x90 -> PesReader(GraphicReader(info.language))
            0x85,
            0x86 -> base.createPayloadReader(TsExtractor.TS_STREAM_TYPE_DTS_HD, info)
            0x83 -> PesReader(TrueHd(info.language))
            0x84 -> PesReader(Ac3Reader(info.language.orEmpty()))
            else -> base.createPayloadReader(type, info)
        }
}

fun media(
    ctx: Context,
    t: PlaybackTarget,
    transferListener: TransferListener? = null,
    onDiscOpened: ((Disc?) -> Unit)? = null,
    assSession: AssSubtitleSession? = null,
): MediaSource {
    if (t.title != null) {
        val extractors = ExtractorsFactory {
            arrayOf(
                TsExtractor(
                    TsExtractor.MODE_SINGLE_PMT,
                    0,
                    DefaultSubtitleParserFactory(),
                    TimestampAdjuster(0),
                    BluRayReaders(),
                    1128000,
                )
            )
        }
        return ProgressiveMediaSource.Factory(
                DataSource.Factory { DiscStream(ctx, t, onDiscOpened) },
                extractors,
            )
            .createMediaSource(MediaItem.fromUri("disc:///title.ts"))
    }
    val isLocalFile =
        t.url.startsWith("file:", ignoreCase = true) ||
            t.url.startsWith("/") ||
            t.url.startsWith("content:", ignoreCase = true)
    val allTargetUrls =
        buildList {
            if (t.url.isNotBlank()) add(t.url)
            if (t.audio.isNotBlank()) add(t.audio)
            addAll(t.videoUrls)
            addAll(t.audioUrls)
            t.videoSegments.forEach { addAll(it) }
        }
    val parsedAllowedUrls =
        allTargetUrls.mapNotNull { u -> runCatching { safe(u) }.getOrNull() }
    val effectiveHeaders =
        when {
            isLocalFile -> emptyMap()
            t.source.isMediaServer || t.source.kind == Kind.DAV -> {
                val base =
                    t.source.headersForUrl(runCatching { safe(t.url) }.getOrNull())
                base + t.headers
            }
            else -> t.headers
        }
    val scoped =
        if (isLocalFile) {
            client
        } else {
            buildScopedSourceHttpClient(
                base = client,
                source = t.source,
                allowedOriginUrls = parsedAllowedUrls,
                hasInitialAuthHeaders = effectiveHeaders.isNotEmpty(),
            )
        }
    val http =
        OkHttpDataSource.Factory(scoped)
            .setDefaultRequestProperties(effectiveHeaders)
            .apply { if (transferListener != null) setTransferListener(transferListener) }

    // Live HLS stream path (e.g. Bilibili Live `http_hls` fmp4 / ts): uses HlsMediaSource directly
    // with full Referer / Origin / UA / Cookie headers and zero Range chunk wrapping.
    if (t.isLive && !isLocalFile) {
        val cleanPath = t.url.substringBefore('?').lowercase()
        return if (".m3u8" in cleanPath || ".flv" !in cleanPath) {
            HlsMediaSource.Factory(http)
                .setAllowChunklessPreparation(true)
                .createMediaSource(MediaItem.fromUri(t.url))
        } else {
            val baseExt = DefaultExtractorsFactory().experimentalSetTextTrackTranscodingEnabled(false)
            DefaultMediaSourceFactory(http, baseExt)
                .experimentalParseSubtitlesDuringExtraction(false)
                .createMediaSource(MediaItem.fromUri(t.url))
        }
    }

    // Protocol-agnostic per-track candidate routing so video, audio, and multi-segment tracks
    // maintain isolated backup_url failover queues and sticky healthy node indices.
    val useResilientChunked =
        !isLocalFile &&
            !t.isLive &&
            t.source.kind != Kind.SMB &&
            (t.chunkedRange ||
                t.videoUrls.size > 1 ||
                t.audioUrls.size > 1 ||
                t.videoSegments.size > 1 ||
                t.source.kind == Kind.BILI)
    val trackCandidates: Map<String, Pair<List<String>, AtomicInteger>> =
        if (useResilientChunked) {
            buildMap {
                if (t.url.isNotBlank()) {
                    put(t.url, t.videoUrls.ifEmpty { listOf(t.url) } to AtomicInteger(0))
                }
                if (t.audio.isNotBlank()) {
                    put(t.audio, t.audioUrls.ifEmpty { listOf(t.audio) } to AtomicInteger(0))
                }
                t.videoSegments.forEach { segUrls ->
                    val primary = segUrls.firstOrNull().orEmpty()
                    if (primary.isNotBlank()) {
                        put(primary, segUrls to AtomicInteger(0))
                    }
                }
            }
        } else emptyMap()

    val rawFactory: DataSource.Factory =
        when {
            isLocalFile -> DefaultDataSource.Factory(ctx, http)
            useResilientChunked ->
                DataSource.Factory {
                    ResilientChunkedDataSource(
                        upstream = http.createDataSource(),
                        candidateResolver = { uri ->
                            val key = uri.toString()
                            trackCandidates[key] ?: (listOf(key) to AtomicInteger(0))
                        },
                    )
                }
            t.source.kind == Kind.SMB ->
                DataSource.Factory {
                    SmbDataSource(t.source).apply {
                        if (transferListener != null) addTransferListener(transferListener)
                    }
                }
            else -> DefaultDataSource.Factory(ctx, http)
        }
    val ds =
        DataSource.Factory {
            val mainDs = rawFactory.createDataSource()
            val subDs = if (useResilientChunked) http.createDataSource() else mainDs
            SubtitleTranscodingDataSource(upstream = mainDs, subtitleUpstream = subDs)
        }
    val builder = MediaItem.Builder().setUri(t.url)

    val subtitleConfigs = buildList {
        // 1. Server-advertised external subtitles (Emby / Jellyfin)
        t.externalSubs.forEach { ext ->
            val mime =
                ext.mimeType.ifBlank { guessSubtitleMimeType(ext.url, ext.codec) }
            add(
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(ext.url))
                    .setId("ext:${ext.url}")
                    .setLabel(ext.label)
                    .setLanguage(ext.language.ifBlank { null })
                    .setMimeType(mime)
                    .setSelectionFlags(
                        (if (ext.isDefault) C.SELECTION_FLAG_DEFAULT else 0) or
                            (if (ext.isForced) C.SELECTION_FLAG_FORCED else 0)
                    )
                    .build()
            )
        }
        // 2. Sidecar files alongside WebDAV / SAF local / SMB videos (.srt/.vtt/.ass/.ssa)
        if (t.source.caps.files && t.item.subs.isNotEmpty()) {
            val primaryIdx = selectPrimarySidecarIndex(t.item.subs)
            t.item.subs.forEachIndexed { idx, u ->
                val name = Uri.parse(u).lastPathSegment.orEmpty().substringAfterLast('/')
                val lower = name.lowercase()
                val flags =
                    (if (idx == primaryIdx) C.SELECTION_FLAG_DEFAULT else 0) or
                        (if (".forced." in lower || "_forced." in lower) C.SELECTION_FLAG_FORCED else 0)
                add(
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(u))
                        .setId("ext:$u")
                        .setLabel(name.ifBlank { "外挂字幕" })
                        .setLanguage(inferSubtitleLanguage(name))
                        .setMimeType(guessSubtitleMimeType(name, ""))
                        .setSelectionFlags(flags)
                        .build()
                )
            }
        }
    }
    if (subtitleConfigs.isNotEmpty()) {
        builder.setSubtitleConfigurations(subtitleConfigs)
    }

    val baseExtractors: ExtractorsFactory =
        DefaultExtractorsFactory().experimentalSetTextTrackTranscodingEnabled(false)
    val extractorsFactory: ExtractorsFactory =
        if (assSession != null) AssCapturingExtractorsFactory(baseExtractors, assSession)
        else baseExtractors
    val factory =
        DefaultMediaSourceFactory(ds, extractorsFactory)
            .experimentalParseSubtitlesDuringExtraction(false)
    val main: MediaSource =
        if (t.videoSegments.size > 1) {
            val concatBuilder = ConcatenatingMediaSource2.Builder()
            t.videoSegments.forEach { segUrls ->
                val segUri = segUrls.firstOrNull().orEmpty()
                if (segUri.isNotBlank()) {
                    concatBuilder.add(
                        factory.createMediaSource(MediaItem.fromUri(segUri)),
                        60_000L,
                    )
                }
            }
            concatBuilder.build()
        } else {
            factory.createMediaSource(builder.build())
        }
    return if (t.audio.isBlank()) main
    else MergingMediaSource(true, true, main, factory.createMediaSource(MediaItem.fromUri(t.audio)))
}

fun guessSubtitleMimeType(pathOrUrl: String, codecHint: String = ""): String {
    val clean = pathOrUrl.substringBefore('?').lowercase()
    val codec = codecHint.trim().lowercase()
    return when {
        clean.endsWith(".ass") || clean.endsWith(".ssa") || codec in setOf("ass", "ssa") ->
            MimeTypes.TEXT_SSA
        clean.endsWith(".vtt") || codec in setOf("vtt", "webvtt") -> MimeTypes.TEXT_VTT
        clean.endsWith(".ttml") || clean.endsWith(".dfxp") || codec in setOf("ttml", "dfxp") ->
            MimeTypes.APPLICATION_TTML
        clean.endsWith(".sup") || codec in setOf("hdmv_pgs_subtitle", "pgssub", "pgs", "sup") ->
            MimeTypes.APPLICATION_PGS
        else -> MimeTypes.APPLICATION_SUBRIP
    }
}

fun inferSubtitleLanguage(fileName: String): String? {
    val lower = fileName.substringBeforeLast('.').lowercase()
    val tokens = lower.split('.', '_', '-', ' ', '[', ']', '(', ')').filter { it.isNotEmpty() }
    return when {
        tokens.any { it in setOf("zh", "zho", "chi", "chs", "cht", "sc", "tc", "cn", "zh-cn", "zh-tw", "zh-hans", "zh-hant") } ||
            listOf("简", "繁", "中", "双语").any { it in fileName } -> "zh"
        tokens.any { it in setOf("en", "eng", "english") } -> "en"
        tokens.any { it in setOf("ja", "jp", "jpn", "japanese") } -> "ja"
        tokens.any { it in setOf("ko", "kr", "kor", "korean") } -> "ko"
        else -> null
    }
}

/**
 * Picks the best sidecar subtitle to mark `SELECTION_FLAG_DEFAULT` for SMB / WebDAV / SAF playback:
 * prioritizes `.default.`, then Chinese `.ass/.ssa`, then any `.ass/.ssa`, then Chinese `.srt/.vtt`,
 * falling back to index 0 so sidecar files next to videos activate automatically on Frame 0.
 */
fun selectPrimarySidecarIndex(subUrls: List<String>): Int {
    if (subUrls.isEmpty()) return -1
    var bestIdx = 0
    var bestScore = Int.MIN_VALUE
    subUrls.forEachIndexed { idx, raw ->
        val decoded =
            runCatching { java.net.URLDecoder.decode(raw.substringBefore('?'), "UTF-8") }
                .getOrDefault(raw)
        val leaf = decoded.substringAfterLast('/')
        val lower = leaf.lowercase()
        var score = 0
        if (".default." in lower || "_default." in lower) score += 100
        if (lower.endsWith(".ass") || lower.endsWith(".ssa")) score += 30
        if (inferSubtitleLanguage(leaf) == "zh") score += 20
        if (".forced." in lower || "_forced." in lower) score -= 10
        if (score > bestScore) {
            bestScore = score
            bestIdx = idx
        }
    }
    return bestIdx
}

/**
 * Pure JVM status exception for testable/protocol-agnostic chunked streaming failover.
 */
class ChunkHttpStatusException(
    val responseCode: Int,
    message: String = "HTTP $responseCode",
) : IOException(message)

data class ChunkOpenResult(
    val bytesReturned: Long,
    val responseHeaders: Map<String, List<String>>,
)

interface ChunkStreamUpstream {
    fun open(url: String, position: Long, length: Long): ChunkOpenResult

    fun read(buffer: ByteArray, offset: Int, length: Int): Int

    fun close()
}

private val FAILOVER_HTTP_CODES = setOf(403, 404, 410, 416, 500, 502, 503, 504, 567)

fun isChunkFailoverEligible(error: Throwable): Boolean {
    var cur: Throwable? = error
    var depth = 0
    while (cur != null && depth < 5) {
        when (cur) {
            is HttpDataSource.InvalidResponseCodeException ->
                return cur.responseCode in FAILOVER_HTTP_CODES
            is ChunkHttpStatusException ->
                return cur.responseCode in FAILOVER_HTTP_CODES
            is SocketTimeoutException,
            is ConnectException,
            is UnknownHostException,
            is SSLHandshakeException,
            is SSLException,
            is ProtocolException,
            is EOFException,
            is SocketException -> return true
            is HttpDataSource.HttpDataSourceException -> {
                // Any non-InvalidResponseCode HttpDataSourceException (e.g. HTTP/2 stream reset, TLS/IO failure) is eligible
                if (cur.cause == null || cur.cause !is HttpDataSource.InvalidResponseCodeException) {
                    return true
                }
            }
        }
        cur = cur.cause
        depth++
    }
    return false
}

/**
 * Pure JVM bounded-Range chunking & multi-CDN hot-failover engine:
 * - Fixes HTTP 200 premature EOF: parses `Content-Range` total first; when a node responds with
 *   HTTP 200 (only `Content-Length`, no `Content-Range`), computes `total = currentPos + contentLength`
 *   so playback never terminates early at 2 MiB.
 * - Mid-stream & open-time hot failover: if any chunk hits HTTP 403/404/410/416/500/502/503/504/567
 *   or socket/TLS/EOF error, switches seamlessly to the next candidate URL at the exact `currentPos`
 *   byte offset without dropping or duplicating bytes or rebuilding `ExoPlayer`.
 * - Persists the healthy candidate index in [activeIndexHolder] across seeks within the session.
 */
class ResilientChunkedStreamEngine(
    private val upstream: ChunkStreamUpstream,
    private val candidateUrls: List<String>,
    private val chunkSizeBytes: Long = 2L * 1024L * 1024L,
    private val activeIndexHolder: AtomicInteger = AtomicInteger(0),
) {
    private var urls: List<String> = candidateUrls.filter { it.isNotBlank() }
    private var currentPos: Long = 0L
    private var totalResourceSize: Long = C.LENGTH_UNSET.toLong()
    private var remainingRequested: Long = C.LENGTH_UNSET.toLong()
    private var upstreamOpen: Boolean = false
    private var chunkBytesRemaining: Long = C.LENGTH_UNSET.toLong()
    private var lastResponseHeaders: Map<String, List<String>> = emptyMap()
    private var activeUrl: String = urls.firstOrNull().orEmpty()

    val currentActiveUrl: String
        get() = activeUrl

    val responseHeaders: Map<String, List<String>>
        get() = lastResponseHeaders

    fun open(primaryUrl: String, position: Long, length: Long): Long {
        close()
        if (urls.isEmpty() && primaryUrl.isNotBlank()) {
            urls = listOf(primaryUrl)
        }
        currentPos = position.coerceAtLeast(0L)
        totalResourceSize = C.LENGTH_UNSET.toLong()
        remainingRequested = length
        chunkBytesRemaining = C.LENGTH_UNSET.toLong()

        val openedLen = openNextChunkWithFailover()
        if (openedLen == 0L) return 0L
        return if (remainingRequested != C.LENGTH_UNSET.toLong()) {
            remainingRequested
        } else if (totalResourceSize != C.LENGTH_UNSET.toLong()) {
            (totalResourceSize - currentPos).coerceAtLeast(0L)
        } else {
            C.LENGTH_UNSET.toLong()
        }
    }

    private fun parseContentRangeTotal(headers: Map<String, List<String>>): Long {
        val header =
            headers.entries
                .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value
                ?.firstOrNull()
                ?: return C.LENGTH_UNSET.toLong()
        val slash = header.lastIndexOf('/')
        if (slash < 0 || slash + 1 >= header.length) return C.LENGTH_UNSET.toLong()
        return header.substring(slash + 1).trim().toLongOrNull() ?: C.LENGTH_UNSET.toLong()
    }

    private fun parseContentLength(headers: Map<String, List<String>>): Long {
        val header =
            headers.entries
                .firstOrNull { it.key.equals("Content-Length", ignoreCase = true) }
                ?.value
                ?.firstOrNull()
                ?: return C.LENGTH_UNSET.toLong()
        return header.trim().toLongOrNull()?.takeIf { it >= 0L } ?: C.LENGTH_UNSET.toLong()
    }

    private fun computeChunkRequestLength(): Long {
        if (totalResourceSize != C.LENGTH_UNSET.toLong() && currentPos >= totalResourceSize) {
            return 0L
        }
        if (remainingRequested == 0L) return 0L
        var reqLen = chunkSizeBytes
        if (remainingRequested != C.LENGTH_UNSET.toLong()) {
            reqLen = minOf(reqLen, remainingRequested)
        }
        if (totalResourceSize != C.LENGTH_UNSET.toLong()) {
            reqLen = minOf(reqLen, (totalResourceSize - currentPos).coerceAtLeast(0L))
        }
        return reqLen.coerceAtLeast(0L)
    }

    private fun openNextChunkWithFailover(excludeFirstIdx: Int = -1): Long {
        if (upstreamOpen) {
            runCatching { upstream.close() }
            upstreamOpen = false
        }
        val reqLen = computeChunkRequestLength()
        if (reqLen <= 0L) return 0L
        if (urls.isEmpty()) throw IOException("No stream URL available")

        val totalCandidates = urls.size
        var idx = Math.floorMod(activeIndexHolder.get(), totalCandidates)
        if (excludeFirstIdx >= 0 && totalCandidates > 1 && idx == excludeFirstIdx) {
            idx = (idx + 1) % totalCandidates
            activeIndexHolder.set(idx)
        }

        var lastError: IOException? = null
        val maxAttempts = if (excludeFirstIdx >= 0 && totalCandidates > 1) totalCandidates - 1 else totalCandidates

        for (attempt in 0 until maxAttempts) {
            val candidateIdx = (idx + attempt) % totalCandidates
            val url = urls[candidateIdx]
            try {
                val res = upstream.open(url, currentPos, reqLen)
                upstreamOpen = true
                activeUrl = url
                activeIndexHolder.set(candidateIdx)
                lastResponseHeaders = res.responseHeaders

                val rangeTotal = parseContentRangeTotal(res.responseHeaders)
                if (rangeTotal > 0L) {
                    totalResourceSize = rangeTotal
                } else if (totalResourceSize == C.LENGTH_UNSET.toLong()) {
                    // HTTP 200 fallback: server omitted Content-Range -> derive total from Content-Length
                    val contentLen = parseContentLength(res.responseHeaders)
                    if (contentLen > 0L) {
                        totalResourceSize = currentPos + contentLen
                    }
                }

                if (totalResourceSize != C.LENGTH_UNSET.toLong() && remainingRequested != C.LENGTH_UNSET.toLong()) {
                    val avail = (totalResourceSize - currentPos).coerceAtLeast(0L)
                    remainingRequested = minOf(remainingRequested, avail)
                }

                val chunkLen =
                    when {
                        res.bytesReturned != C.LENGTH_UNSET.toLong() -> res.bytesReturned
                        totalResourceSize != C.LENGTH_UNSET.toLong() ->
                            minOf(reqLen, (totalResourceSize - currentPos).coerceAtLeast(0L))
                        else -> reqLen
                    }
                chunkBytesRemaining = chunkLen
                return chunkLen
            } catch (e: IOException) {
                runCatching { upstream.close() }
                upstreamOpen = false
                lastError = e
                runCatching {
                    val host = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
                    val codeTag =
                        (e as? HttpDataSource.InvalidResponseCodeException)?.responseCode?.let { " HTTP $it" }
                            ?: (e as? ChunkHttpStatusException)?.responseCode?.let { " HTTP $it" }
                            ?: ""
                    Log.w(
                        "PureVideoChunk",
                        "chunk fail host=$host pos=$currentPos req=$reqLen attempt=${attempt + 1}/$maxAttempts$codeTag err=${e.javaClass.simpleName}",
                    )
                }
                val hasNext = attempt + 1 < maxAttempts
                if (!hasNext || !isChunkFailoverEligible(e)) {
                    throw e
                }
            }
        }
        throw lastError ?: IOException("All CDN candidates failed")
    }

    fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remainingRequested == 0L) return C.RESULT_END_OF_INPUT
        if (totalResourceSize != C.LENGTH_UNSET.toLong() && currentPos >= totalResourceSize) {
            return C.RESULT_END_OF_INPUT
        }

        var readFailovers = 0
        while (true) {
            if (!upstreamOpen) {
                val opened = openNextChunkWithFailover()
                if (opened <= 0L) return C.RESULT_END_OF_INPUT
            }
            val maxRead =
                if (remainingRequested != C.LENGTH_UNSET.toLong())
                    minOf(length.toLong(), remainingRequested).toInt()
                else length
            val n =
                try {
                    upstream.read(buffer, offset, maxRead)
                } catch (e: IOException) {
                    runCatching { upstream.close() }
                    upstreamOpen = false
                    if (urls.size > 1 && readFailovers + 1 < urls.size && isChunkFailoverEligible(e)) {
                        val failedIdx = Math.floorMod(activeIndexHolder.get(), urls.size)
                        readFailovers++
                        val opened = openNextChunkWithFailover(excludeFirstIdx = failedIdx)
                        if (opened <= 0L) return C.RESULT_END_OF_INPUT
                        continue
                    }
                    throw e
                }
            if (n > 0) {
                currentPos += n
                if (remainingRequested != C.LENGTH_UNSET.toLong()) {
                    remainingRequested = (remainingRequested - n).coerceAtLeast(0L)
                }
                if (chunkBytesRemaining != C.LENGTH_UNSET.toLong()) {
                    chunkBytesRemaining = (chunkBytesRemaining - n).coerceAtLeast(0L)
                }
                return n
            }

            // Current chunk drained — detect unexpected mid-chunk truncation on a dying CDN node
            val truncatedMidChunk =
                chunkBytesRemaining > 0L &&
                    (totalResourceSize == C.LENGTH_UNSET.toLong() || currentPos < totalResourceSize)
            runCatching { upstream.close() }
            upstreamOpen = false
            if (truncatedMidChunk && urls.size > 1 && readFailovers + 1 < urls.size) {
                val failedIdx = Math.floorMod(activeIndexHolder.get(), urls.size)
                readFailovers++
                val opened = openNextChunkWithFailover(excludeFirstIdx = failedIdx)
                if (opened <= 0L) return C.RESULT_END_OF_INPUT
                continue
            }

            if (remainingRequested == 0L) return C.RESULT_END_OF_INPUT
            if (totalResourceSize != C.LENGTH_UNSET.toLong() && currentPos >= totalResourceSize) {
                return C.RESULT_END_OF_INPUT
            }
            if (totalResourceSize == C.LENGTH_UNSET.toLong() && remainingRequested == C.LENGTH_UNSET.toLong()) {
                return C.RESULT_END_OF_INPUT
            }
        }
    }

    fun close() {
        if (upstreamOpen) {
            runCatching { upstream.close() }
            upstreamOpen = false
        }
        chunkBytesRemaining = C.LENGTH_UNSET.toLong()
    }
}

/**
 * Protocol-agnostic Media3 DataSource supporting bounded Range chunking, HTTP 200 total-size
 * fallback (no 2 MiB premature EOF), and seamless mid-stream `backup_url` hot failover.
 */
class ResilientChunkedDataSource(
    private val upstream: HttpDataSource,
    private val candidateResolver: (Uri) -> Pair<List<String>, AtomicInteger> = { uri ->
        listOf(uri.toString()) to AtomicInteger(0)
    },
    private val chunkSizeBytes: Long = 2L * 1024L * 1024L,
) : DataSource {
    private var baseSpec: DataSpec? = null
    private var currentUri: Uri? = null
    private var engine: ResilientChunkedStreamEngine? = null

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        close()
        baseSpec = dataSpec
        currentUri = dataSpec.uri
        val (candidates, activeIdxHolder) = candidateResolver(dataSpec.uri)
        val adapter =
            object : ChunkStreamUpstream {
                override fun open(url: String, position: Long, length: Long): ChunkOpenResult {
                    val spec = baseSpec ?: dataSpec
                    val chunkSpec =
                        spec.buildUpon()
                            .setUri(Uri.parse(url))
                            .setPosition(position)
                            .setLength(length)
                            .build()
                    val resolved = upstream.open(chunkSpec)
                    return ChunkOpenResult(resolved, upstream.responseHeaders)
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                    upstream.read(buffer, offset, length)

                override fun close() {
                    upstream.close()
                }
            }
        val eng =
            ResilientChunkedStreamEngine(
                upstream = adapter,
                candidateUrls = candidates,
                chunkSizeBytes = chunkSizeBytes,
                activeIndexHolder = activeIdxHolder,
            )
        engine = eng
        return eng.open(dataSpec.uri.toString(), dataSpec.position, dataSpec.length)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        engine?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? =
        upstream.uri
            ?: engine?.currentActiveUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            ?: currentUri

    override fun getResponseHeaders(): Map<String, List<String>> =
        engine?.responseHeaders ?: upstream.responseHeaders

    override fun close() {
        engine?.close()
        engine = null
        baseSpec = null
        currentUri = null
    }
}

typealias BiliChunkedDataSource = ResilientChunkedDataSource

class Track(val group: Tracks.Group, val idx: Int) {
    val format = group.getTrackFormat(idx)
    val label =
        listOfNotNull(
                format.label,
                format.language,
                format.sampleMimeType?.substringAfter('/'),
                if (format.channelCount > 0) "${format.channelCount} ch" else null,
            )
            .joinToString(" · ")
    val id = "${format.id}:$idx:$label"

    fun choose(exo: ExoPlayer) {
        exo.trackSelectionParameters =
            exo.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(group.type, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, idx))
                .build()
    }
}

fun tracks(current: Tracks) =
    current.groups
        .filter { it.type == C.TRACK_TYPE_AUDIO || it.type == C.TRACK_TYPE_TEXT }
        .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { Track(g, it) } }
