package dev.njzy.purevideo.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.text.Cue
import androidx.media3.decoder.ffmpeg.FfmpegPcmBridge
import androidx.media3.extractor.Ac3Util
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.text.pgs.PgsParser
import com.pico.spatial.audio.SpatialAudioTrackExtension
import com.pico.spatial.audio.SpatialAudioTrackExtension.SpatialAudioMode
import com.pico.spatial.core.ecs.Entity
import dev.njzy.puremvc.MvcBlockSource
import dev.njzy.puremvc.MvcDemuxedPacket
import dev.njzy.puremvc.MvcDiscEngine
import dev.njzy.puremvc.MvcEngineStats
import dev.njzy.puremvc.MvcStepResult
import dev.njzy.purevideo.core.model.PlaybackTarget
import dev.njzy.purevideo.core.model.Title
import dev.njzy.purevideo.ui.AmbientField
import dev.njzy.purevideo.ui.EdgePalette
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** Pure Kotlin Blu-ray HDMV LPCM (0x80) frame decoder -> signed 16-bit little-endian PCM. */
data class DecodedLpcm(val pcm16: ByteArray, val sampleRate: Int, val channels: Int)

fun decodeBlurayLpcm(payload: ByteArray): DecodedLpcm? {
    if (payload.size <= 4) return null
    val hdr2 = payload[2].toInt() and 0xFF
    val hdr3 = payload[3].toInt() and 0xFF
    val chCode = (hdr2 ushr 4) and 0x0F
    val srCode = hdr2 and 0x0F
    val bitsCode = (hdr3 ushr 6) and 0x03

    val channels =
        when (chCode) {
            1 -> 1
            3 -> 2
            4, 5 -> 3
            6, 7 -> 4
            8 -> 5
            9 -> 6
            10 -> 7
            11 -> 8
            else -> return null
        }
    val sampleRate =
        when (srCode) {
            1 -> 48000
            4 -> 96000
            5 -> 192000
            else -> return null
        }
    val bytesPerSample =
        when (bitsCode) {
            1 -> 2 // 16-bit
            2, 3 -> 3 // 20-bit / 24-bit
            else -> return null
        }

    val codedChannels = if (channels % 2 == 1) channels + 1 else channels
    val codedFrameBytes = codedChannels * bytesPerSample
    val avail = payload.size - 4
    val frames = avail / codedFrameBytes
    if (frames <= 0) return null

    val out = ByteArray(frames * channels * 2)
    var srcOff = 4
    var dstOff = 0
    for (f in 0 until frames) {
        for (c in 0 until codedChannels) {
            if (c < channels) {
                // Big-endian (MSB=src[0], LSB=src[1]) -> Little-endian signed 16-bit
                out[dstOff++] = payload[srcOff + 1]
                out[dstOff++] = payload[srcOff]
            }
            srcOff += bytesPerSample
        }
    }
    return DecodedLpcm(out, sampleRate, channels)
}

/**
 * Strips interleaved AC-3 core frames from Blu-ray 0x83 streams and yields lossless TrueHD access units.
 */
class TrueHdFramer {
    private val buf = ByteArrayOutputStream()
    private var synced = false
    private var unitPtsUs = 0L
    private var originPtsUs = 0L
    private var unitIndex = 0L

    fun reset() {
        buf.reset()
        synced = false
        unitPtsUs = 0L
        originPtsUs = 0L
        unitIndex = 0L
    }

    fun push(data: ByteArray, ptsUs: Long, emit: (ByteArray, Long) -> Unit) {
        if (data.isEmpty()) return
        if (buf.size() == 0 && ptsUs >= 0L) {
            originPtsUs = ptsUs
            unitPtsUs = ptsUs
            unitIndex = 0L
        }
        if (buf.size() + data.size > 1024 * 1024) reset()
        buf.write(data)
        val b = buf.toByteArray()
        var i = 0
        while (i + 10 <= b.size) {
            val head = b.copyOfRange(i, i + 10)
            if (head[0] == 0x0B.toByte() && head[1] == 0x77.toByte()) {
                val ac3Size = Ac3Util.parseAc3SyncframeSize(head)
                if (ac3Size > 0) {
                    if (i + ac3Size > b.size) break
                    i += ac3Size
                    continue
                }
            }
            if (Ac3Util.parseTrueHdSyncframeAudioSampleCount(head) > 0) {
                synced = true
            }
            val auSize = (((head[0].toInt() and 0x0F) shl 8) or (head[1].toInt() and 0xFF)) * 2
            if (!synced || auSize < 8) {
                i++
                synced = false
                continue
            }
            if (i + auSize > b.size) break
            emit(b.copyOfRange(i, i + auSize), unitPtsUs)
            unitPtsUs = originPtsUs + (++unitIndex) * 1_000_000L / 1200L
            i += auSize
        }
        buf.reset()
        if (i < b.size) buf.write(b, i, b.size - i)
    }
}

/**
 * Reassembles Blu-ray DTS-HD MA (0x86) and DTS-HD HRA (0x85) access units.
 *
 * Blu-ray BDAV M2TS/SSIF splits each DTS-HD access unit into TWO consecutive PES packets sharing
 * the same PTS:
 *   1. Core substream (`7F FE 80 01`, or 14-bit / LE variants)
 *   2. Extension substream (`64 58 20 25`, e.g. XLL lossless / XXCH)
 * Feeding a standalone `64 58 20 25` extension packet to FFmpeg's `dca` decoder returns `EINVAL`
 * and permanently bricks Media3's `SimpleDecoder`. Merging Core + Extension into one complete
 * access unit decodes full lossless DTS-HD MA with zero latency and discards orphan leading
 * extension packets after seek/track-switch.
 */
class DtsHdFramer {
    private val pending = ByteArrayOutputStream()
    private var pendingPtsUs = -1L

    fun reset() {
        pending.reset()
        pendingPtsUs = -1L
    }

    fun push(data: ByteArray, ptsUs: Long, emit: (ByteArray, Long) -> Unit) {
        if (data.isEmpty()) return
        when {
            isDtsCoreSync(data) -> {
                if (pending.size() > 0) {
                    emit(pending.toByteArray(), pendingPtsUs)
                    pending.reset()
                }
                pending.write(data)
                pendingPtsUs = ptsUs
            }
            isDtsHdExtSync(data) -> {
                if (pending.size() > 0) {
                    if (pending.size() + data.size <= 256 * 1024) {
                        pending.write(data)
                    }
                    emit(pending.toByteArray(), pendingPtsUs)
                    pending.reset()
                    pendingPtsUs = -1L
                }
                // Orphan leading XLL extension packet (e.g. immediately after seek/switch) -> discard cleanly
            }
            else -> {
                if (pending.size() > 0 && pending.size() + data.size <= 256 * 1024) {
                    pending.write(data)
                }
            }
        }
    }

    fun flush(emit: (ByteArray, Long) -> Unit) {
        if (pending.size() > 0) {
            emit(pending.toByteArray(), pendingPtsUs)
            reset()
        }
    }

    companion object {
        fun isDtsCoreSync(b: ByteArray): Boolean {
            if (b.size < 4) return false
            val b0 = b[0].toInt() and 0xFF
            val b1 = b[1].toInt() and 0xFF
            val b2 = b[2].toInt() and 0xFF
            val b3 = b[3].toInt() and 0xFF
            return (b0 == 0x7F && b1 == 0xFE && b2 == 0x80 && b3 == 0x01) || // 16-bit BE
                (b0 == 0xFE && b1 == 0x7F && b2 == 0x01 && b3 == 0x80) || // 16-bit LE
                (b0 == 0x1F && b1 == 0xFF && b2 == 0xE8 && b3 == 0x00) || // 14-bit BE
                (b0 == 0xFF && b1 == 0x1F && b2 == 0x00 && b3 == 0xE8) // 14-bit LE
        }

        fun isDtsHdExtSync(b: ByteArray): Boolean {
            if (b.size < 4) return false
            return (b[0].toInt() and 0xFF) == 0x64 &&
                (b[1].toInt() and 0xFF) == 0x58 &&
                (b[2].toInt() and 0xFF) == 0x20 &&
                (b[3].toInt() and 0xFF) == 0x25
        }
    }
}

/**
 * Reassembles PGS (0x90) segment packets until END_OF_DISPLAY_SET (0x80) and decodes via Media3 PgsParser.
 */
class PgsDisplaySetAssembler {
    private val data = ByteArrayOutputStream()
    private var currentPtsUs = C.TIME_UNSET

    fun reset() {
        data.reset()
        currentPtsUs = C.TIME_UNSET
    }

    fun push(payload: ByteArray, ptsUs: Long, onDisplaySet: (ByteArray, Long) -> Unit) {
        if (payload.isEmpty()) return
        if (data.size() == 0) currentPtsUs = ptsUs
        if (data.size() + payload.size > 8 * 1024 * 1024) reset()
        data.write(payload)

        val arr = data.toByteArray()
        var i = 0
        while (i + 3 <= arr.size) {
            val segType = arr[i].toInt() and 0xFF
            val segLen = ((arr[i + 1].toInt() and 0xFF) shl 8) or (arr[i + 2].toInt() and 0xFF)
            val next = i + 3 + segLen
            if (next > arr.size) break
            i = next
            if (segType == 0x80) {
                val dsPts = if (currentPtsUs != C.TIME_UNSET) currentPtsUs else ptsUs
                onDisplaySet(arr.copyOfRange(0, i), dsPts)
                data.reset()
                if (i < arr.size) {
                    data.write(arr, i, arr.size - i)
                    currentPtsUs = ptsUs
                } else {
                    currentPtsUs = C.TIME_UNSET
                }
                return
            }
        }
    }
}

data class TimedPgsCues(val ptsUs: Long, val cues: List<Cue>)

/**
 * Manages PGS subtitle decoding and presentation timing against the playback clock.
 */
class MvcPgsPipeline(private val onCues: (List<Cue>) -> Unit) {
    private val assembler = PgsDisplaySetAssembler()
    private val parser = PgsParser()
    private val scheduled = ArrayDeque<TimedPgsCues>()
    private var lastPublished: List<Cue> = emptyList()
    @Volatile var enabled = true
        private set

    @Synchronized
    fun setEnabled(enable: Boolean) {
        enabled = enable
        if (!enable && lastPublished.isNotEmpty()) {
            lastPublished = emptyList()
            onCues(emptyList())
        }
    }

    @Synchronized
    fun pushPacket(pkt: MvcDemuxedPacket) {
        if (!enabled) return
        assembler.push(pkt.payload, pkt.ptsUs) { dsBytes, dsPtsUs ->
            val collected = mutableListOf<Cue>()
            var parsedAny = false
            runCatching {
                parser.parse(dsBytes, 0, dsBytes.size, SubtitleParser.OutputOptions.allCues()) { cwt ->
                    parsedAny = true
                    collected.addAll(cwt.cues)
                }
            }
            if (parsedAny) {
                while (scheduled.size >= 64) scheduled.removeFirst()
                scheduled.addLast(TimedPgsCues(dsPtsUs, collected))
            }
        }
    }

    @Synchronized
    fun publishAt(clockUs: Long) {
        if (!enabled) return
        var latest: List<Cue>? = null
        while (scheduled.isNotEmpty() && scheduled.first().ptsUs <= clockUs + 20_000L) {
            latest = scheduled.removeFirst().cues
        }
        if (latest != null && latest != lastPublished) {
            lastPublished = latest
            onCues(latest)
        }
    }

    @Synchronized
    fun clear() {
        assembler.reset()
        scheduled.clear()
        if (lastPublished.isNotEmpty()) {
            lastPublished = emptyList()
            onCues(emptyList())
        }
    }
}

data class MvcAudioDiag(
    val decoderName: String = "未确认",
    val pcmSummary: String = "未确认",
    val spatialSummary: String = "未确认",
)

enum class AudioSyncAction {
    PLAY,
    WAIT_FOR_VIDEO,
    DROP_STALE,
}

/**
 * Classifies whether a newly anchored PCM buffer should play immediately, wait for the video
 * presentation clock to catch up (common after mid-playback audio track switch when the native
 * demuxer is ~2s ahead of the rendered video frame), or be discarded as stale.
 */
fun classifyAudioSyncAction(
    audioPtsUs: Long,
    videoPtsUs: Long,
    aheadThresholdUs: Long = 120_000L,
    behindThresholdUs: Long = 200_000L,
): AudioSyncAction {
    if (audioPtsUs < 0L || videoPtsUs < 0L) return AudioSyncAction.PLAY
    val leadUs = audioPtsUs - videoPtsUs
    return when {
        leadUs > aheadThresholdUs -> AudioSyncAction.WAIT_FOR_VIDEO
        leadUs < -behindThresholdUs -> AudioSyncAction.DROP_STALE
        else -> AudioSyncAction.PLAY
    }
}

/**
 * Dedicated FFmpeg/LPCM + Android AudioTrack + main-thread PICO SpatialAudioTrackExtension pipeline
 * that feeds hardware playback timestamps into MvcDiscEngine.setAudioClockUs().
 */
class MvcAudioPipeline(
    private val ctx: Context,
    private val screenEntity: Entity?,
    private val spatialMode: Int,
    initialVolume: Float,
    private val onClockUs: (Long) -> Unit,
    private val onDiag: (MvcAudioDiag) -> Unit,
    private val videoPtsUsProvider: () -> Long = { -1L },
) : Closeable {
    private sealed interface Cmd {
        class Packet(val pkt: MvcDemuxedPacket) : Cmd
        object Flush : Cmd
        class TrackSwitch(val pid: Int, val codingType: Int) : Cmd
        class Pause(val paused: Boolean) : Cmd
        class Volume(val volume: Float) : Cmd
        object Close : Cmd
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    // Hold >= 2048 packets (~60s of AC-3/DTS) so a ~2.2s post-track-switch alignment pause never drops audio
    private val queue = LinkedBlockingQueue<Cmd>(2048)
    private val closed = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private val mutedForClose = AtomicBoolean(false)
    private val controlEpoch = AtomicLong(0L)
    @Volatile private var expectedAudioPid = 0
    @Volatile private var volume = initialVolume.coerceIn(0f, 1f)
    @Volatile private var activeTrack: AudioTrack? = null
    private val lastClockUs = AtomicLong(-1L)

    private var bridge: FfmpegPcmBridge? = null
    private var currentCodingType = -1
    private var trackSampleRate = 0
    private var trackChannels = 0
    private var spatialExt: SpatialAudioTrackExtension? = null
    private val trueHdFramer = TrueHdFramer()
    private val dtsHdFramer = DtsHdFramer()
    private var waitingForAlign = false
    private val audioTimestamp = AudioTimestamp()

    // Hardware audio clock state
    private var basePtsUs = -1L
    private var headZeroFrames = 0L
    private var writtenFrames = 0L
    private var lastRawHead = 0L
    private var headWrapOffset = 0L
    private var lastReportedClockUs = -1L

    private val worker =
        Thread({ runLoop() }, "PureMvcAudio").apply {
            isDaemon = true
            start()
        }

    fun setExpectedAudioPid(pid: Int) {
        expectedAudioPid = pid
    }

    fun submitPacket(pkt: MvcDemuxedPacket) {
        if (closed.get()) return
        val exp = expectedAudioPid
        if (exp > 0 && pkt.pid != exp) return
        if (!queue.offer(Cmd.Packet(pkt))) {
            // Backpressure-safe bounded offer when paused/seeking
            queue.poll()
            queue.offer(Cmd.Packet(pkt))
        }
    }

    fun flush() {
        if (closed.get()) return
        controlEpoch.incrementAndGet()
        queue.clear()
        queue.offer(Cmd.Flush)
    }

    fun switchTrack(pid: Int, codingType: Int) {
        if (closed.get()) return
        expectedAudioPid = pid
        controlEpoch.incrementAndGet()
        queue.clear()
        queue.offer(Cmd.TrackSwitch(pid, codingType))
    }

    fun setPaused(pause: Boolean) {
        paused.set(pause)
        if (!closed.get()) queue.offer(Cmd.Pause(pause))
    }

    fun setVolume(v: Float) {
        val clamped = v.coerceIn(0f, 1f)
        volume = clamped
        if (!closed.get()) queue.offer(Cmd.Volume(clamped))
    }

    fun lastAudioClockUs(): Long = lastClockUs.get()

    /** Immediately silences AudioTrack without blocking caller (prevents double-audio during fast switch). */
    fun muteImmediate() {
        mutedForClose.set(true)
        runCatching {
            activeTrack?.let { t ->
                if (t.state == AudioTrack.STATE_INITIALIZED) {
                    t.setVolume(0f)
                    if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.pause()
                }
            }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        controlEpoch.incrementAndGet()
        muteImmediate()
        queue.clear()
        queue.offer(Cmd.Close)
        worker.interrupt()
    }

    fun awaitClose(timeoutMs: Long = 1000L) {
        close()
        runCatching { worker.join(timeoutMs) }
    }

    private fun runLoop() {
        try {
            while (!closed.get()) {
                val cmd =
                    try {
                        queue.poll(15, TimeUnit.MILLISECONDS)
                    } catch (_: InterruptedException) {
                        if (closed.get()) break
                        continue
                    }
                if (cmd != null) {
                    when (cmd) {
                        is Cmd.Close -> break
                        is Cmd.Flush -> handleFlush()
                        is Cmd.TrackSwitch -> handleTrackSwitch(cmd.pid, cmd.codingType)
                        is Cmd.Pause -> handlePause(cmd.paused)
                        is Cmd.Volume -> applyVolume(cmd.volume)
                        is Cmd.Packet -> handlePacket(cmd.pkt)
                    }
                }
                emitHardwareClock()
            }
        } finally {
            releaseDecoder()
            releaseAudioTrack()
            lastClockUs.set(-1L)
            onClockUs(-1L)
        }
    }

    private fun handleFlush() {
        bridge?.flush()
        trueHdFramer.reset()
        dtsHdFramer.reset()
        waitingForAlign = false
        activeTrack?.let { t ->
            runCatching {
                if (t.state == AudioTrack.STATE_INITIALIZED) {
                    t.pause()
                    t.flush()
                    if (!paused.get() && !mutedForClose.get()) t.play()
                }
            }
        }
        resetClock()
    }

    private fun handleTrackSwitch(pid: Int, codingType: Int) {
        releaseDecoder()
        releaseAudioTrack()
        trueHdFramer.reset()
        dtsHdFramer.reset()
        currentCodingType = codingType
        expectedAudioPid = pid
        waitingForAlign = true
        resetClock()
    }

    private fun handlePause(pause: Boolean) {
        activeTrack?.let { t ->
            runCatching {
                if (t.state == AudioTrack.STATE_INITIALIZED) {
                    if (pause) t.pause() else if (!mutedForClose.get()) t.play()
                }
            }
        }
    }

    private fun applyVolume(v: Float) {
        activeTrack?.let { t ->
            runCatching {
                if (t.state == AudioTrack.STATE_INITIALIZED) {
                    t.setVolume(if (mutedForClose.get()) 0f else v)
                }
            }
        }
    }

    private fun handlePacket(pkt: MvcDemuxedPacket) {
        if (closed.get() || pkt.payload.isEmpty()) return
        val exp = expectedAudioPid
        if (exp > 0 && pkt.pid != exp) return
        if (pkt.codingType == 0x80) {
            if (currentCodingType != 0x80) {
                releaseDecoder()
                currentCodingType = 0x80
            }
            val lpcm = decodeBlurayLpcm(pkt.payload) ?: return
            writePcm(lpcm.pcm16, lpcm.pcm16.size, pkt.ptsUs, lpcm.sampleRate, lpcm.channels, "HDMV LPCM")
            return
        }

        val mime = FfmpegPcmBridge.mimeForBluRayCodingType(pkt.codingType) ?: return
        if (bridge == null || currentCodingType != pkt.codingType) {
            releaseDecoder()
            trueHdFramer.reset()
            dtsHdFramer.reset()
            currentCodingType = pkt.codingType
            bridge =
                runCatching { FfmpegPcmBridge(mime, 6, 48000) }
                    .getOrNull()
        }
        fun decodeUnit(unit: ByteArray, unitPtsUs: Long) {
            var dec = bridge
            if (dec == null) {
                dec = runCatching { FfmpegPcmBridge(mime, 6, 48000) }.getOrNull()
                bridge = dec
            }
            val activeDec = dec ?: return
            val consumer =
                FfmpegPcmBridge.PcmConsumer { pcm16, len, ptsUs, sr, ch ->
                    writePcm(pcm16, len, ptsUs, sr, ch, activeDec.name)
                }
            val res = runCatching { activeDec.decode(unit, 0, unit.size, unitPtsUs, consumer) }
            if (res.isFailure) {
                // Media3 SimpleDecoder stores FfmpegDecoderException permanently; recreate cleanly
                // so a single damaged mid-stream audio packet can never permanently silence playback.
                android.util.Log.w(
                    "PureMvcAudio",
                    "Recreating FFmpeg audio bridge after decode error on coding=0x%02x: %s"
                        .format(pkt.codingType, res.exceptionOrNull()?.message ?: "unknown"),
                )
                releaseDecoder()
            }
        }
        when (pkt.codingType) {
            0x83 -> trueHdFramer.push(pkt.payload, pkt.ptsUs) { au, auPts -> decodeUnit(au, auPts) }
            0x85, 0x86 -> dtsHdFramer.push(pkt.payload, pkt.ptsUs) { au, auPts -> decodeUnit(au, auPts) }
            else -> decodeUnit(pkt.payload, pkt.ptsUs)
        }
    }

    private fun writePcm(
        pcm: ByteArray,
        length: Int,
        ptsUs: Long,
        sampleRate: Int,
        channels: Int,
        decoderLabel: String,
    ) {
        if (closed.get() || length <= 0 || sampleRate <= 0 || channels <= 0) return
        val epoch = controlEpoch.get()
        val effectiveChannels = channels.coerceAtMost(8)

        // Align first PCM buffer (especially after mid-playback audio track switch when demuxer runs
        // ~2s ahead of rendered video) before anchoring basePtsUs, so native video never drops frames.
        while (!closed.get() && basePtsUs < 0L) {
            if (controlEpoch.get() != epoch) return
            if (paused.get()) {
                try {
                    Thread.sleep(10)
                } catch (_: InterruptedException) {
                    if (closed.get()) return
                }
                continue
            }
            val vidPts = videoPtsUsProvider()
            val action =
                if (vidPts >= 0L) {
                    classifyAudioSyncAction(
                        audioPtsUs = ptsUs,
                        videoPtsUs = vidPts,
                        aheadThresholdUs = if (waitingForAlign) 80_000L else 250_000L,
                        behindThresholdUs = 200_000L,
                    )
                } else {
                    AudioSyncAction.PLAY
                }
            when (action) {
                AudioSyncAction.DROP_STALE -> return
                AudioSyncAction.WAIT_FOR_VIDEO -> {
                    if (lastClockUs.get() != -1L) {
                        lastClockUs.set(-1L)
                        onClockUs(-1L)
                    }
                    val waitMs = ((ptsUs - vidPts) / 1000L).coerceIn(5L, 25L)
                    try {
                        Thread.sleep(waitMs)
                    } catch (_: InterruptedException) {
                        if (closed.get()) return
                    }
                }
                AudioSyncAction.PLAY -> {
                    waitingForAlign = false
                    break
                }
            }
        }
        if (closed.get() || controlEpoch.get() != epoch) return

        ensureAudioTrack(sampleRate, effectiveChannels, decoderLabel)
        val track = activeTrack ?: return
        if (track.state != AudioTrack.STATE_INITIALIZED) return

        // Down-truncate only if >8ch (rare)
        val bytesToWrite: ByteArray
        val writeLen: Int
        if (channels > 8) {
            val frames = length / (channels * 2)
            val trimmed = ByteArray(frames * 8 * 2)
            for (f in 0 until frames) {
                System.arraycopy(pcm, f * channels * 2, trimmed, f * 16, 16)
            }
            bytesToWrite = trimmed
            writeLen = trimmed.size
        } else {
            bytesToWrite = pcm
            writeLen = length
        }

        if (basePtsUs < 0L) {
            basePtsUs = ptsUs.coerceAtLeast(0L)
            headZeroFrames = readTotalHeadFrames(track)
            writtenFrames = 0L
            lastReportedClockUs = basePtsUs
        }

        var off = 0
        while (off < writeLen && !closed.get() && controlEpoch.get() == epoch) {
            if (paused.get()) {
                try {
                    Thread.sleep(10)
                } catch (_: InterruptedException) {
                    if (closed.get()) return
                }
                continue
            }
            val n = track.write(bytesToWrite, off, writeLen - off, AudioTrack.WRITE_BLOCKING)
            if (n <= 0) break
            off += n
            writtenFrames += n.toLong() / (effectiveChannels * 2L)
            emitHardwareClock()
        }
    }

    private fun channelMask(ch: Int): Int =
        when (ch) {
            1 -> AudioFormat.CHANNEL_OUT_MONO
            2 -> AudioFormat.CHANNEL_OUT_STEREO
            3 -> AudioFormat.CHANNEL_OUT_STEREO or AudioFormat.CHANNEL_OUT_FRONT_CENTER
            4 -> AudioFormat.CHANNEL_OUT_QUAD
            5 -> AudioFormat.CHANNEL_OUT_QUAD or AudioFormat.CHANNEL_OUT_FRONT_CENTER
            6 -> AudioFormat.CHANNEL_OUT_5POINT1
            7 -> AudioFormat.CHANNEL_OUT_5POINT1 or AudioFormat.CHANNEL_OUT_BACK_CENTER
            else -> AudioFormat.CHANNEL_OUT_7POINT1_SURROUND
        }

    private fun ensureAudioTrack(sampleRate: Int, channels: Int, decoderLabel: String) {
        if (activeTrack != null && trackSampleRate == sampleRate && trackChannels == channels) return
        releaseAudioTrack()

        val mask = channelMask(channels)
        val minBuf =
            AudioTrack.getMinBufferSize(sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
                .coerceAtLeast(sampleRate * channels * 2 / 10)
        val bufSize = (minBuf * 3).coerceAtLeast(32768)

        val plan = planSpatialAudio(channels, screenEntity != null, spatialMode)
        val ext = runCatching { SpatialAudioTrackExtension() }.getOrNull()

        val attrs =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
        val fmt =
            AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setChannelMask(mask)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build()

        var chosenTrack: AudioTrack? = null
        var chosenTier = SpatialAudioTier.PLAIN_PCM
        var fellBack = false
        var spatialEnabled = false
        for ((idx, tier) in plan.preferredTiers.withIndex()) {
            val builder =
                AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(bufSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
            if (ext != null && tier != SpatialAudioTier.PLAIN_PCM) {
                val configured =
                    runCatching {
                        val sdkMode =
                            when (tier) {
                                SpatialAudioTier.OBJECT -> SpatialAudioMode.OBJECT
                                SpatialAudioTier.AMBIENT -> SpatialAudioMode.AMBIENT
                                else -> SpatialAudioMode.CHANNEL
                            }
                        ext.spatialAudioTrackExtensionConfig(sdkMode, false, builder)
                        if (tier == SpatialAudioTier.OBJECT || tier == SpatialAudioTier.AMBIENT) {
                            var boundEntity = false
                            val entity = screenEntity
                            if (entity != null) {
                                val latch = java.util.concurrent.CountDownLatch(1)
                                var bindOk = false
                                mainHandler.post {
                                    try {
                                        if (!closed.get() && entity.valid) {
                                            ext.attachToEntityWithBuilder(entity, builder)
                                            bindOk = true
                                        }
                                    } catch (e: Throwable) {
                                        android.util.Log.w(
                                            "PureVideoSpatialAudio",
                                            "MVC attachToEntityWithBuilder failed: ${e.message}",
                                        )
                                    } finally {
                                        latch.countDown()
                                    }
                                }
                                runCatching { latch.await(500, TimeUnit.MILLISECONDS) }
                                boundEntity = bindOk
                            }
                            if (!boundEntity) {
                                ext.attachToContainerWithBuilder(ctx, builder)
                            }
                        }
                    }
                if (configured.isFailure) continue
            }
            val candidate = runCatching { builder.build() }.getOrNull()
            if (candidate != null && candidate.state == AudioTrack.STATE_INITIALIZED) {
                var activeSpatial = false
                if (ext != null && (tier == SpatialAudioTier.OBJECT || tier == SpatialAudioTier.AMBIENT)) {
                    activeSpatial = runCatching { ext.enableSpatialAudio(true, candidate) }.getOrDefault(false)
                } else if (ext != null && tier == SpatialAudioTier.CHANNEL) {
                    runCatching { ext.enableSpatialAudio(false, candidate) }
                }
                chosenTrack = candidate
                chosenTier = tier
                fellBack = idx > 0
                spatialEnabled = activeSpatial
                android.util.Log.i(
                    "PureVideoSpatialAudio",
                    "MVC AudioTrack ready tier=$tier ch=$channels sr=$sampleRate spatialEnabled=$activeSpatial pref=$spatialMode",
                )
                break
            }
            runCatching { candidate?.release() }
        }
        val track = chosenTrack ?: run {
            if (ext != null) mainHandler.post { runCatching { ext.release() } }
            return
        }

        track.setVolume(if (mutedForClose.get()) 0f else volume)
        if (!paused.get() && !mutedForClose.get()) {
            runCatching { track.play() }
        }

        activeTrack = track
        spatialExt = if (chosenTier != SpatialAudioTier.PLAIN_PCM) ext else null
        if (chosenTier == SpatialAudioTier.PLAIN_PCM && ext != null) {
            mainHandler.post { runCatching { ext.release() } }
        }
        trackSampleRate = sampleRate
        trackChannels = channels
        resetClock()

        onDiag(
            MvcAudioDiag(
                decoderName = decoderLabel,
                pcmSummary = "$sampleRate Hz · $channels ch · PCM 16",
                spatialSummary = plan.describeTier(chosenTier, fellBack, spatialEnabled),
            )
        )
    }

    private fun readTotalHeadFrames(track: AudioTrack): Long {
        val raw = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
        if (raw < lastRawHead && lastRawHead - raw > 0x7FFFFFFFL) {
            headWrapOffset += 0x100000000L
        }
        lastRawHead = raw
        return headWrapOffset + raw
    }

    private fun emitHardwareClock() {
        val track = activeTrack ?: return
        if (basePtsUs < 0L || trackSampleRate <= 0 || paused.get()) return
        if (track.state != AudioTrack.STATE_INITIALIZED) return
        val maxWrittenUs = basePtsUs + (writtenFrames * 1_000_000L) / trackSampleRate
        var clock = -1L
        if (track.getTimestamp(audioTimestamp) && audioTimestamp.framePosition > 0L) {
            val playedFrames = (audioTimestamp.framePosition - headZeroFrames).coerceAtLeast(0L)
            val elapsedNs = (System.nanoTime() - audioTimestamp.nanoTime).coerceIn(0L, 120_000_000L)
            if (playedFrames > 0L) {
                clock =
                    basePtsUs +
                        (playedFrames * 1_000_000L) / trackSampleRate +
                        (elapsedNs / 1000L)
            }
        }
        if (clock < 0L) {
            val totalHead = readTotalHeadFrames(track)
            val played = (totalHead - headZeroFrames).coerceAtLeast(0L)
            if (played <= 0L) return
            clock = basePtsUs + (played * 1_000_000L) / trackSampleRate
        }
        clock = clock.coerceAtMost(maxWrittenUs)
        if (lastReportedClockUs >= 0L) {
            clock = clock.coerceAtLeast(lastReportedClockUs)
        }
        lastReportedClockUs = clock
        lastClockUs.set(clock)
        onClockUs(clock)
    }

    private fun resetClock() {
        basePtsUs = -1L
        writtenFrames = 0L
        lastRawHead = 0L
        headWrapOffset = 0L
        headZeroFrames = 0L
        lastReportedClockUs = -1L
        lastClockUs.set(-1L)
        onClockUs(-1L)
    }

    private fun releaseDecoder() {
        runCatching { bridge?.close() }
        bridge = null
    }

    private fun releaseAudioTrack() {
        val track = activeTrack
        activeTrack = null
        val ext = spatialExt
        spatialExt = null
        trackSampleRate = 0
        trackChannels = 0
        if (track != null) {
            runCatching {
                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    track.pause()
                    track.flush()
                    track.stop()
                }
            }
            runCatching { track.release() }
        }
        if (ext != null) {
            mainHandler.post { runCatching { ext.release() } }
        }
    }
}

data class MvcPlaybackSnapshot(
    val stats: MvcEngineStats,
    val positionMs: Long,
    val durationMs: Long,
    val playing: Boolean,
    val ended: Boolean,
    val audioDiag: MvcAudioDiag,
    val networkDiag: MvcNetworkDiag?,
    val selectedAudioPid: Int,
    val selectedPgsPid: Int,
    val pgsEnabled: Boolean,
)

/**
 * Thread-safe hot-swap coordinator for `MvcPlaybackSession`'s output `Surface`.
 *
 * All EGL / `ANativeWindow` bind/detach operations MUST execute strictly on `renderThread`,
 * whereas Compose delivers `Surface` updates from the Android Main Thread. This controller
 * deduplicates identical surfaces, coalesces rapid swaps, and exposes a single `consumePending()`
 * drain for the render loop without ever requiring a full 3D MVC engine teardown/rescan.
 */
class MvcSurfaceSwapController<S : Any>(initialSurface: S?) {
    private val lock = Any()
    private var applied: S? = initialSurface
    private var pending: S? = initialSurface
    private var dirty: Boolean = true
    private var swapRequestCount: Long = 0L

    fun requestSwap(newSurface: S?): Boolean =
        synchronized(lock) {
            val referenceCurrent = if (dirty) pending else applied
            if (referenceCurrent === newSurface) {
                return false
            }
            pending = newSurface
            dirty = true
            swapRequestCount++
            true
        }

    fun hasPending(): Boolean = synchronized(lock) { dirty }

    fun swapCount(): Long = synchronized(lock) { swapRequestCount }

    /** Consumes the latest requested surface if dirty, recording it as applied on the render thread. */
    fun consumePending(): Pair<Boolean, S?> =
        synchronized(lock) {
            if (!dirty) return false to applied
            val next = pending
            applied = next
            dirty = false
            true to next
        }

    fun currentApplied(): S? = synchronized(lock) { applied }
}

/**
 * Single-threaded native owner for MvcDiscEngine + EGL/GLES3 Full-Width SBS rendering,
 * paired with MvcAudioPipeline (FFmpeg/LPCM + SpatialAudioTrackExtension) and MvcPgsPipeline.
 *
 * All JNI calls to MvcDiscEngine execute strictly on the dedicated background thread, guaranteeing
 * zero main-thread blocking, zero EGL cross-thread errors, live hot-swapping of `Surface` without
 * destroying the disc session, and clean teardown on every lifecycle edge.
 */
class MvcPlaybackSession(
    private val ctx: Context,
    private val target: PlaybackTarget,
    private val title: Title,
    private val surface: Surface,
    private val screenEntity: Entity?,
    private val spatialMode: Int,
    initialPositionMs: Long,
    initialPlaying: Boolean,
    initialSwapEyes: Boolean,
    initialAudioPid: Int,
    initialPgsPid: Int,
    initialPgsEnabled: Boolean,
    initialVolume: Float,
    private val shiftUsProvider: () -> Long,
    private val onSnapshot: (MvcPlaybackSnapshot) -> Unit,
    private val onCues: (List<Cue>) -> Unit,
    private val onFirstFrame: () -> Unit,
    private val onError: (String) -> Unit,
    private val blockSourceOverride: MvcBlockSource? = null,
    initialFeatherNorm: Float = 0f,
    initialCornerNorm: Float = 0.046f,
    initialAutoCrop: Boolean = true,
    initialManualCropTop: Float = 0f,
    initialManualCropBottom: Float = 0f,
    private val onAmbientPalette: ((EdgePalette) -> Unit)? = null,
    private val onAmbientField: ((AmbientField) -> Unit)? = null,
) : Closeable {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val wakeLock = Object()
    private val closed = AtomicBoolean(false)
    private val teardownDone = CountDownLatch(1)
    private val prevTeardown: CountDownLatch? = lastTeardown.getAndSet(teardownDone)

    companion object {
        private val lastTeardown = AtomicReference<CountDownLatch?>(null)
    }

    @Volatile private var blockSource: MvcBlockSource? = null
    @Volatile private var engineRef: MvcDiscEngine? = null
    private val surfaceSwap = MvcSurfaceSwapController<Surface>(surface)
    @Volatile private var playing = initialPlaying
    @Volatile private var ended = false
    @Volatile private var swapEyes = initialSwapEyes
    @Volatile private var swapDirty = false
    @Volatile private var featherNorm = initialFeatherNorm
    @Volatile private var cornerNorm = initialCornerNorm
    @Volatile private var autoCropEnabled = initialAutoCrop
    @Volatile private var manualCropTop = initialManualCropTop
    @Volatile private var manualCropBottom = initialManualCropBottom
    private val ambientBuf = FloatArray(15)
    private val ambientGridBuf = FloatArray(AmbientField.FLOAT_COUNT)
    @Volatile private var pendingSeekMs: Long? = null
    @Volatile private var pendingSeekChapter: Int? = null
    @Volatile private var selectedAudioPid = initialAudioPid
    @Volatile private var pendingAudioPid: Int? = null
    @Volatile private var selectedPgsPid = initialPgsPid
    @Volatile private var pendingPgsPid: Int? = null
    @Volatile private var audioDiag = MvcAudioDiag()
    @Volatile private var lastKnownPosMs = initialPositionMs.coerceAtLeast(0L)
    @Volatile private var lastVideoPtsUs = -1L

    private val pgsPipeline =
        MvcPgsPipeline { cues -> mainHandler.post { if (!closed.get()) onCues(cues) } }.apply {
            setEnabled(initialPgsEnabled)
        }

    private val audioPipeline =
        MvcAudioPipeline(
            ctx = ctx,
            screenEntity = screenEntity,
            spatialMode = spatialMode,
            initialVolume = initialVolume,
            onClockUs = { clockUs -> engineRef?.let { runCatching { it.setAudioClockUs(clockUs) } } },
            onDiag = { diag -> audioDiag = diag },
            videoPtsUsProvider = { lastVideoPtsUs },
        )

    private val renderThread =
        Thread({ runEngineLoop(initialPositionMs) }, "PureMvcEngine").apply {
            start()
        }

    // Independent lightweight feeder draining native demuxer audio/PGS queues continuously so audio never starves
    private val sideFeederThread =
        Thread({ runSideFeederLoop() }, "PureMvcSideFeed").apply {
            isDaemon = true
            start()
        }

    private fun runSideFeederLoop() {
        while (!closed.get()) {
            val eng = engineRef
            var drained = false
            if (eng != null && playing && !ended && pendingSeekMs == null && pendingSeekChapter == null) {
                while (!closed.get() && pendingSeekMs == null && pendingSeekChapter == null) {
                    val ap = runCatching { eng.pollAudioPacket() }.getOrNull() ?: break
                    audioPipeline.submitPacket(ap)
                    drained = true
                }
                while (!closed.get() && pendingSeekMs == null && pendingSeekChapter == null) {
                    val pp = runCatching { eng.pollPgsPacket() }.getOrNull() ?: break
                    pgsPipeline.pushPacket(pp)
                    drained = true
                }
            }
            try {
                Thread.sleep(if (drained) 2L else 8L)
            } catch (_: InterruptedException) {
                if (closed.get()) break
            }
        }
    }

    fun setPlaying(play: Boolean) {
        if (closed.get()) return
        if (play && ended) {
            pendingSeekMs = 0L
            ended = false
        }
        playing = play
        audioPipeline.setPaused(!play)
        wake()
    }

    fun seekToMs(ms: Long) {
        if (closed.get()) return
        val clamped = ms.coerceIn(0L, title.duration.coerceAtLeast(0L))
        lastKnownPosMs = clamped
        pendingSeekChapter = null
        pendingSeekMs = clamped
        ended = false
        wake()
    }

    fun seekToChapter(chapterIndex: Int) {
        if (closed.get()) return
        pendingSeekMs = null
        pendingSeekChapter = chapterIndex
        ended = false
        wake()
    }

    fun setSwapEyes(swap: Boolean) {
        swapEyes = swap
        swapDirty = true
        wake()
    }

    fun setEdgeFeather(feather: Float, corner: Float) {
        featherNorm = feather
        cornerNorm = corner
        engineRef?.let { runCatching { it.setEdgeFeather(feather, corner) } }
    }

    fun setVerticalCrop(autoCrop: Boolean, manualTopFrac: Float = 0f, manualBottomFrac: Float = 0f) {
        autoCropEnabled = autoCrop
        manualCropTop = manualTopFrac.coerceIn(0f, 0.25f)
        manualCropBottom = manualBottomFrac.coerceIn(0f, 0.25f)
        engineRef?.let {
            runCatching { it.setVerticalCrop(autoCropEnabled, manualCropTop, manualCropBottom) }
        }
    }

    fun setAudioTrackPid(pid: Int) {
        selectedAudioPid = pid
        pendingAudioPid = pid
        wake()
    }

    fun setPgsTrack(pid: Int, enabled: Boolean) {
        pgsPipeline.setEnabled(enabled)
        if (enabled && pid > 0) {
            selectedPgsPid = pid
            pendingPgsPid = pid
        } else if (!enabled) {
            pgsPipeline.clear()
        }
        wake()
    }

    fun setVolume(volume: Float) {
        audioPipeline.setVolume(volume)
    }

    /**
     * Thread-safely hot-swaps the output `Surface` on `renderThread` without tearing down the
     * `MvcDiscEngine`, network block cache, or playback clock. Safe to call from Android Main Thread.
     */
    fun updateSurface(newSurface: Surface?) {
        if (closed.get()) return
        if (surfaceSwap.requestSwap(newSurface)) {
            wake()
        }
    }

    fun currentBytesPerSec(): Long =
        when (val src = blockSource) {
            is AuthReaderMvcBlockSource -> src.bytesPerSec()
            is SmbMvcBlockSource -> src.bytesPerSec()
            else -> 0L
        }

    fun isRemoteSource(): Boolean =
        blockSource is AuthReaderMvcBlockSource || blockSource is SmbMvcBlockSource

    fun clearRedirectCache() {
        (blockSource as? AuthReaderMvcBlockSource)?.clearRedirectCache()
    }

    fun currentPositionMs(): Long = lastKnownPosMs

    private fun wake() {
        synchronized(wakeLock) { wakeLock.notifyAll() }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        audioPipeline.muteImmediate()
        (blockSource as? AuthReaderMvcBlockSource)?.cancelPending()
        (blockSource as? SmbMvcBlockSource)?.cancelPending()
        wake()
        sideFeederThread.interrupt()
        renderThread.interrupt()
    }

    fun awaitClose(timeoutMs: Long = 2000L) {
        close()
        runCatching { sideFeederThread.join(timeoutMs) }
        runCatching { renderThread.join(timeoutMs) }
        audioPipeline.awaitClose(timeoutMs)
    }

    private fun runEngineLoop(initialPositionMs: Long) {
        var engine: MvcDiscEngine? = null
        var firstFrameSent = false
        var lastStatsPush = 0L
        var surfaceAttached = false
        val tLoopStartNs = System.nanoTime()
        var reuseHit = false
        var prewarmedResolveMs = -1L
        var prevTeardownMs = 0L
        var openMs = 0L
        var selectTitleMs = 0L
        var setSurfaceMs = 0L
        var seekMs = 0L
        try {
            // Wait for any previous session to finish detaching EGL from the ANativeWindow (off main thread)
            prevTeardown?.await(1500L, TimeUnit.MILLISECONDS)
            prevTeardownMs = (System.nanoTime() - tLoopStartNs) / 1_000_000L
            if (closed.get()) return

            val tOpenStartNs = System.nanoTime()
            val prewarmed =
                if (blockSourceOverride == null && target.prewarmToken.isNotBlank()) {
                    PrewarmedMvcRegistry.take(target.prewarmToken, expectedUrl = target.url)
                } else {
                    null
                }
            val eng: MvcDiscEngine
            val src: MvcBlockSource
            if (prewarmed != null) {
                reuseHit = true
                prewarmedResolveMs = prewarmed.resolveDiscMs
                src = prewarmed.source
                eng = prewarmed.engine
                blockSource = src
                engine = eng
                engineRef = eng
                // Cancel any leftover metadata prefetch while preserving the warm 32 MiB LRU & 302 redirect cache
                (src as? AuthReaderMvcBlockSource)?.cancelPending()
                (src as? SmbMvcBlockSource)?.cancelPending()
                openMs = 0L
            } else {
                src = blockSourceOverride ?: openMvcBlockSource(ctx, target)
                blockSource = src
                // decoderThreads = 0 uses adaptive min(8, max(6, cpuCores)) -> 8 NEON threads on B3110
                eng = MvcDiscEngine(src, decoderThreads = 0)
                engine = eng
                engineRef = eng
                eng.open()
                openMs = (System.nanoTime() - tOpenStartNs) / 1_000_000L
            }

            val tSelectStartNs = System.nanoTime()
            val selected = eng.selectTitle(title.index)
            selectTitleMs = (System.nanoTime() - tSelectStartNs) / 1_000_000L
            eng.setSwapEyes(swapEyes)
            eng.setEdgeFeather(featherNorm, cornerNorm)
            eng.setVerticalCrop(autoCropEnabled, manualCropTop, manualCropBottom)

            val initAudioPid =
                selectedAudioPid.takeIf { it > 0 }
                    ?: selected.audioTracks.firstOrNull()?.pid
                    ?: 0
            if (initAudioPid > 0) {
                selectedAudioPid = initAudioPid
                audioPipeline.setExpectedAudioPid(initAudioPid)
                eng.setAudioTrackPid(initAudioPid)
            }
            val initPgsPid =
                selectedPgsPid.takeIf { it > 0 }
                    ?: selected.pgsTracks.firstOrNull()?.pid
                    ?: 0
            if (initPgsPid > 0) {
                selectedPgsPid = initPgsPid
                eng.setPgsTrackPid(initPgsPid)
            }

            // Bind initial Surface (respecting any hot-swap queued during startup)
            val tSurfStartNs = System.nanoTime()
            var (_, initialSurf) = surfaceSwap.consumePending()
            while (initialSurf == null && !closed.get()) {
                synchronized(wakeLock) {
                    if (!closed.get() && !surfaceSwap.hasPending()) {
                        runCatching { wakeLock.wait(25) }
                    }
                }
                if (surfaceSwap.hasPending()) {
                    initialSurf = surfaceSwap.consumePending().second
                }
            }
            if (closed.get()) return
            if (initialSurf != null) {
                val ok = eng.setSurface(initialSurf)
                surfaceAttached = ok
                if (!ok && initialSurf.isValid && !surfaceSwap.hasPending()) {
                    notifyError("3D MVC GPU 渲染表面绑定失败")
                    return
                }
            }
            setSurfaceMs = (System.nanoTime() - tSurfStartNs) / 1_000_000L

            val tSeekStartNs = System.nanoTime()
            if (initialPositionMs > 1000L) {
                eng.seekToMs(initialPositionMs)
                seekMs = (System.nanoTime() - tSeekStartNs) / 1_000_000L
            }
            audioPipeline.setPaused(!playing)

            val tFirstFrameWaitStartNs = System.nanoTime()

            while (!closed.get()) {
                // Apply pending Surface hot-swaps strictly on renderThread (zero engine teardown/rescan!)
                if (surfaceSwap.hasPending()) {
                    val (_, nextSurf) = surfaceSwap.consumePending()
                    val tHotSwapNs = System.nanoTime()
                    val ok = eng.setSurface(nextSurf)
                    surfaceAttached = (nextSurf != null && ok)
                    val swapMs = (System.nanoTime() - tHotSwapNs) / 1_000_000L
                    android.util.Log.i(
                        "PureMvcPerf",
                        "updateSurface hotSwap attached=$surfaceAttached ok=$ok elapsed_ms=$swapMs swapCount=${surfaceSwap.swapCount()}",
                    )
                    if (nextSurf != null && !ok && nextSurf.isValid && !surfaceSwap.hasPending() && !closed.get()) {
                        notifyError("3D MVC GPU 渲染表面热切换失败")
                        break
                    }
                }

                // Apply pending control updates cleanly on the single engine thread
                if (swapDirty) {
                    swapDirty = false
                    eng.setSwapEyes(swapEyes)
                }

                pendingAudioPid?.let { pid ->
                    pendingAudioPid = null
                    val coding =
                        title.audioTracks.firstOrNull { it.pid == pid }?.codingType ?: -1
                    // Set expectedAudioPid & flush audio pipeline FIRST so sideFeeder drops old-PID packets immediately
                    audioPipeline.switchTrack(pid, coding)
                    eng.setAudioTrackPid(pid)
                }

                pendingPgsPid?.let { pid ->
                    pendingPgsPid = null
                    eng.setPgsTrackPid(pid)
                    pgsPipeline.clear()
                }

                pendingSeekChapter?.let { chIdx ->
                    pendingSeekChapter = null
                    lastVideoPtsUs = -1L
                    eng.setAudioClockUs(-1L)
                    (blockSource as? AuthReaderMvcBlockSource)?.cancelPending()
                    (blockSource as? SmbMvcBlockSource)?.cancelPrefetchOnSeek()
                    audioPipeline.flush()
                    pgsPipeline.clear()
                    eng.seekToChapter(chIdx)
                    ended = false
                    pushSnapshot(eng, force = true)
                }

                pendingSeekMs?.let { seekMsReq ->
                    pendingSeekMs = null
                    lastVideoPtsUs = -1L
                    eng.setAudioClockUs(-1L)
                    (blockSource as? AuthReaderMvcBlockSource)?.cancelPending()
                    (blockSource as? SmbMvcBlockSource)?.cancelPrefetchOnSeek()
                    audioPipeline.flush()
                    pgsPipeline.clear()
                    eng.seekToMs(seekMsReq)
                    ended = false
                    pushSnapshot(eng, force = true)
                }

                if (!surfaceAttached || !playing || ended) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastStatsPush >= 250L) {
                        lastStatsPush = now
                        pushSnapshot(eng, force = false)
                    }
                    synchronized(wakeLock) {
                        if (!closed.get() &&
                            (!surfaceAttached || !playing || ended) &&
                            !surfaceSwap.hasPending() &&
                            pendingSeekMs == null &&
                            pendingSeekChapter == null &&
                            !swapDirty &&
                            pendingAudioPid == null &&
                            pendingPgsPid == null
                        ) {
                            runCatching { wakeLock.wait(30) }
                        }
                    }
                    continue
                }

                val step = eng.stepFrame(syncToClock = true)

                // Drain audio & PGS packets right after stepFrame so demux queues stay fresh
                while (!closed.get()) {
                    val ap = eng.pollAudioPacket() ?: break
                    audioPipeline.submitPacket(ap)
                }
                while (!closed.get()) {
                    val pp = eng.pollPgsPacket() ?: break
                    pgsPipeline.pushPacket(pp)
                }

                val now = SystemClock.elapsedRealtime()
                when (step) {
                    MvcStepResult.RENDERED -> {
                        if (!firstFrameSent) {
                            firstFrameSent = true
                            val firstFrameMs = (System.nanoTime() - tFirstFrameWaitStartNs) / 1_000_000L
                            val totalSessionMs = (System.nanoTime() - tLoopStartNs) / 1_000_000L
                            val net =
                                when (val s = blockSource) {
                                    is AuthReaderMvcBlockSource -> s.networkDiag()
                                    is SmbMvcBlockSource -> s.networkDiag()
                                    else -> null
                                }
                            android.util.Log.i(
                                "PureMvcPerf",
                                "startup reuse_hit=$reuseHit resolveDisc_ms=$prewarmedResolveMs " +
                                    "prevTeardown_ms=$prevTeardownMs open_ms=$openMs " +
                                    "selectTitle_ms=$selectTitleMs setSurface_ms=$setSurfaceMs " +
                                    "seek_ms=$seekMs firstFrame_ms=$firstFrameMs total_session_ms=$totalSessionMs " +
                                    "httpReqs=${net?.httpRequests ?: 0} cacheHitPct=${((net?.hitRate ?: 0f) * 100f).toInt()} " +
                                    "cachedMiB=%.1f".format((net?.cachedBytes ?: 0L) / (1024.0 * 1024.0)),
                            )
                            mainHandler.post { if (!closed.get()) onFirstFrame() }
                            pushSnapshot(eng, force = true)
                            lastStatsPush = now
                        } else if (now - lastStatsPush >= 120L) {
                            lastStatsPush = now
                            pushSnapshot(eng, force = false)
                        }
                        val st = eng.stats()
                        lastKnownPosMs = st.currentPtsMs.coerceAtLeast(0L)
                        lastVideoPtsUs = lastKnownPosMs * 1000L
                        val clkUs =
                            audioPipeline.lastAudioClockUs().takeIf { it >= 0L }
                                ?: lastVideoPtsUs
                        pgsPipeline.publishAt(clkUs - shiftUsProvider())
                    }
                    MvcStepResult.DROPPED -> {
                        if (now - lastStatsPush >= 120L) {
                            lastStatsPush = now
                            pushSnapshot(eng, force = false)
                        }
                    }
                    MvcStepResult.END_OF_STREAM -> {
                        ended = true
                        playing = false
                        pushSnapshot(eng, force = true)
                    }
                    MvcStepResult.ERROR -> {
                        if (!closed.get()) {
                            val ioErr =
                                (blockSource as? AuthReaderMvcBlockSource)?.lastIoError
                                    ?: (blockSource as? SmbMvcBlockSource)?.lastIoError
                            val detail =
                                if (!ioErr.isNullOrBlank()) "3D MVC 原盘读取中断 · $ioErr"
                                else "3D MVC 原盘读取或解码中断"
                            notifyError(detail)
                        }
                        break
                    }
                }
            }
        } catch (_: InterruptedException) {
            // Normal shutdown
        } catch (t: Throwable) {
            if (!closed.get()) {
                notifyError("3D MVC 引擎异常 · ${t.javaClass.simpleName}")
            }
        } finally {
            engineRef = null
            closed.set(true)
            sideFeederThread.interrupt()
            runCatching { sideFeederThread.join(500L) }
            audioPipeline.close()
            pgsPipeline.clear()
            if (engine != null) {
                runCatching { engine.setSurface(null) }
                runCatching { engine.close() }
            } else {
                runCatching { blockSource?.close() }
            }
            blockSource = null
            teardownDone.countDown()
        }
    }

    private fun pushSnapshot(eng: MvcDiscEngine, force: Boolean) {
        if (closed.get()) return
        val st = eng.stats()
        if (st.renderedPairs > 0L) {
            if (onAmbientField != null) {
                eng.getAmbientGrid(ambientGridBuf)
                onAmbientField.invoke(AmbientField.fromFloatArray(ambientGridBuf))
            }
            if (onAmbientPalette != null) {
                eng.getAmbientColors(ambientBuf)
                onAmbientPalette.invoke(EdgePalette.fromFloatArray15(ambientBuf))
            }
        }
        val pos =
            if (st.renderedPairs > 0L || st.currentPtsMs > 0L) st.currentPtsMs.coerceAtLeast(0L)
            else lastKnownPosMs
        lastKnownPosMs = pos
        val netDiag =
            when (val src = blockSource) {
                is AuthReaderMvcBlockSource -> src.networkDiag()
                is SmbMvcBlockSource -> src.networkDiag()
                else -> null
            }
        val snap =
            MvcPlaybackSnapshot(
                stats = st,
                positionMs = pos,
                durationMs = title.duration,
                playing = playing,
                ended = ended,
                audioDiag = audioDiag,
                networkDiag = netDiag,
                selectedAudioPid = selectedAudioPid,
                selectedPgsPid = selectedPgsPid,
                pgsEnabled = pgsPipeline.enabled,
            )
        if (force || !closed.get()) {
            mainHandler.post { if (!closed.get()) onSnapshot(snap) }
        }
    }

    private fun notifyError(msg: String) {
        mainHandler.post { if (!closed.get()) onError(msg) }
    }
}
