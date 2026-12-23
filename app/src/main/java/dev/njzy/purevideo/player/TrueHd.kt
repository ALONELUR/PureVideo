package dev.njzy.purevideo.player

import androidx.media3.common.*
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.*
import androidx.media3.extractor.ts.*
import java.io.ByteArrayOutputStream

// Blu-ray 0x83 interleaves AC-3 compatibility frames and lossless MLP access
// units. Submit one lossless access unit per FFmpeg input buffer.
class TrueHd(private val lang: String?) : ElementaryStreamReader {
    private lateinit var out: TrackOutput
    private var pts = C.TIME_UNSET
    private var synced = false
    private var unit = 0L
    private var origin = 0L
    private val data = ByteArrayOutputStream()

    override fun createTracks(output: ExtractorOutput, ids: TsPayloadReader.TrackIdGenerator) {
        ids.generateNewId()
        out = output.track(ids.trackId, C.TRACK_TYPE_AUDIO)
        out.format(
            Format.Builder()
                .setId(ids.formatId)
                .setLanguage(lang)
                .setSampleMimeType(MimeTypes.AUDIO_TRUEHD)
                .setMaxInputSize(8192)
                .build()
        )
    }

    override fun seek() {
        data.reset()
        synced = false
        pts = C.TIME_UNSET
    }

    override fun packetStarted(timeUs: Long, flags: Int) {
        if (timeUs != C.TIME_UNSET && data.size() == 0) {
            pts = timeUs
            origin = timeUs
            unit = 0
        }
    }

    override fun consume(bytes: ParsableByteArray) {
        val len = bytes.bytesLeft()
        if (data.size() + len > 1024 * 1024) seek()
        data.write(bytes.data, bytes.position, len)
        bytes.skipBytes(len)
    }

    override fun packetFinished(last: Boolean) {
        val b = data.toByteArray()
        var i = 0
        while (i + 10 <= b.size) {
            val head = b.copyOfRange(i, i + 10)
            if (head[0] == 11.toByte() && head[1] == 119.toByte()) {
                val ac3 = Ac3Util.parseAc3SyncframeSize(head)
                if (ac3 > 0) {
                    if (i + ac3 > b.size) break
                    i += ac3
                    continue
                }
            }
            if (Ac3Util.parseTrueHdSyncframeAudioSampleCount(head) > 0) synced = true
            val count = (((head[0].toInt() and 15) shl 8) + (head[1].toInt() and 255)) * 2
            if (!synced || count < 8) {
                i++
                synced = false
                continue
            }
            if (i + count > b.size) break
            if (pts != C.TIME_UNSET) {
                out.sampleData(ParsableByteArray(b).apply { position = i }, count)
                out.sampleMetadata(pts, C.BUFFER_FLAG_KEY_FRAME, count, 0, null)
                pts = origin + (++unit) * 1000000 / 1200
            }
            i += count
        }
        data.reset()
        data.write(b, i, b.size - i)
    }
}
