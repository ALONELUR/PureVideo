package dev.njzy.purevideo.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.common.util.*
import androidx.media3.datasource.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.source.*
import androidx.media3.extractor.*
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.ts.*
import dev.njzy.purevideo.core.model.*
import dev.njzy.purevideo.core.source.*
import java.io.ByteArrayOutputStream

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
                externalSubs = current.externalSubs,
                episodeQueue = current.episodeQueue,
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
    val scoped =
        if (isLocalFile) {
            client
        } else {
            client
                .newBuilder()
                .addNetworkInterceptor { chain ->
                    val req = chain.request()
                    val allowed = t.headers.isEmpty() || req.url.same(safe(t.url))
                    val b = req.newBuilder()
                    if (!allowed) {
                        b.removeHeader("Authorization")
                            .removeHeader("Cookie")
                            .removeHeader("X-Emby-Token")
                            .removeHeader("X-Emby-Authorization")
                    }
                    chain.proceed(b.build())
                }
                .build()
        }
    val http =
        OkHttpDataSource.Factory(scoped)
            .setDefaultRequestProperties(if (isLocalFile) emptyMap() else t.headers)
            .apply { if (transferListener != null) setTransferListener(transferListener) }
    val rawFactory: DataSource.Factory =
        when {
            isLocalFile -> DefaultDataSource.Factory(ctx, http)
            t.source.kind == Kind.BILI -> DataSource.Factory { BiliChunkedDataSource(http.createDataSource()) }
            t.source.kind == Kind.SMB ->
                DataSource.Factory {
                    SmbDataSource(t.source).apply {
                        if (transferListener != null) addTransferListener(transferListener)
                    }
                }
            else -> DefaultDataSource.Factory(ctx, http)
        }
    val ds = DataSource.Factory { SubtitleTranscodingDataSource(rawFactory.createDataSource()) }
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
    val main = factory.createMediaSource(builder.build())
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
 * Bounded Range chunking DataSource for Bilibili DASH streams.
 *
 * Bilibili UPOS/Akamai CDNs reject plain GET without Range (HTTP 567) AND reject open-ended
 * `Range: bytes=0-` (HTTP 403 on Akamai), while accepting bounded Range chunks (`bytes=start-end`)
 * with HTTP 206 Partial Content + `Content-Range: bytes start-end/total`.
 */
class BiliChunkedDataSource(
    private val upstream: HttpDataSource,
    private val chunkSizeBytes: Long = 2L * 1024L * 1024L,
) : DataSource {
    private var currentUri: Uri? = null
    private var baseSpec: DataSpec? = null
    private var currentPos: Long = 0L
    private var totalResourceSize: Long = C.LENGTH_UNSET.toLong()
    private var remainingRequested: Long = C.LENGTH_UNSET.toLong()
    private var upstreamOpen: Boolean = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        close()
        baseSpec = dataSpec
        currentUri = dataSpec.uri
        currentPos = dataSpec.position
        totalResourceSize = C.LENGTH_UNSET.toLong()
        remainingRequested = dataSpec.length

        val openedLen = openNextChunk()
        if (openedLen == 0L) return 0L
        return if (remainingRequested != C.LENGTH_UNSET.toLong()) {
            remainingRequested
        } else if (totalResourceSize != C.LENGTH_UNSET.toLong()) {
            (totalResourceSize - currentPos).coerceAtLeast(0L)
        } else {
            C.LENGTH_UNSET.toLong()
        }
    }

    private fun parseTotalFromHeaders(headers: Map<String, List<String>>): Long {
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

    private fun openNextChunk(): Long {
        if (upstreamOpen) {
            runCatching { upstream.close() }
            upstreamOpen = false
        }
        val spec = baseSpec ?: return 0L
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
        if (reqLen <= 0L) return 0L

        val chunkSpec =
            spec.buildUpon().setPosition(currentPos).setLength(reqLen).build()
        val resolved = upstream.open(chunkSpec)
        upstreamOpen = true
        val parsedTotal = parseTotalFromHeaders(upstream.responseHeaders)
        if (parsedTotal > 0L) {
            totalResourceSize = parsedTotal
            if (remainingRequested != C.LENGTH_UNSET.toLong()) {
                val avail = (totalResourceSize - currentPos).coerceAtLeast(0L)
                remainingRequested = minOf(remainingRequested, avail)
            }
        }
        return if (resolved == C.LENGTH_UNSET.toLong()) reqLen else resolved
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remainingRequested == 0L) return C.RESULT_END_OF_INPUT
        if (totalResourceSize != C.LENGTH_UNSET.toLong() && currentPos >= totalResourceSize) {
            return C.RESULT_END_OF_INPUT
        }

        while (true) {
            if (!upstreamOpen) {
                val opened = openNextChunk()
                if (opened <= 0L) return C.RESULT_END_OF_INPUT
            }
            val maxRead =
                if (remainingRequested != C.LENGTH_UNSET.toLong())
                    minOf(length.toLong(), remainingRequested).toInt()
                else length
            val n = upstream.read(buffer, offset, maxRead)
            if (n > 0) {
                currentPos += n
                if (remainingRequested != C.LENGTH_UNSET.toLong()) {
                    remainingRequested = (remainingRequested - n).coerceAtLeast(0L)
                }
                return n
            }
            // Current chunk drained — close and advance to next bounded chunk if more data exists
            runCatching { upstream.close() }
            upstreamOpen = false
            if (remainingRequested == 0L) return C.RESULT_END_OF_INPUT
            if (totalResourceSize != C.LENGTH_UNSET.toLong() && currentPos >= totalResourceSize) {
                return C.RESULT_END_OF_INPUT
            }
            if (totalResourceSize == C.LENGTH_UNSET.toLong() && remainingRequested == C.LENGTH_UNSET.toLong()) {
                return C.RESULT_END_OF_INPUT
            }
        }
    }

    override fun getUri(): Uri? = upstream.uri ?: currentUri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        if (upstreamOpen) {
            runCatching { upstream.close() }
            upstreamOpen = false
        }
        baseSpec = null
        currentUri = null
    }
}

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
