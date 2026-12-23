package dev.njzy.purevideo.player

import androidx.media3.common.MimeTypes

/**
 * Result of parsing ITU-T H.264 (D.1.25) / H.265 (D.2.16) SEI `frame_packing_arrangement`
 * (payloadType = 45) directly from compressed video access units.
 */
data class SeiStereoArrangement(
    val layout: String, // "HSBS", "FSBS", "HOU", "FOU"
    val rightFirst: Boolean,
    val arrangementType: Int,
)

/**
 * Clean-room NAL + RBSP + Exp-Golomb parser for H.264/HEVC SEI Frame Packing Arrangement (payload 45).
 * Handles both Annex-B (`00 00 01` / `00 00 00 01`) and 4-byte length-prefixed (`avcC`/`hvcC`) units.
 */
object SeiStereoParser {
    private const val SEI_PAYLOAD_FRAME_PACKING = 45

    fun detectFromAccessUnit(
        bytes: ByteArray,
        offset: Int,
        length: Int,
        mimeType: String?,
        videoWidth: Int = 0,
        videoHeight: Int = 0,
    ): SeiStereoArrangement? {
        if (length < 6 || offset < 0 || offset + length > bytes.size) return null
        val isHevc = MimeTypes.VIDEO_H265.equals(mimeType, ignoreCase = true)
        val isAvc = MimeTypes.VIDEO_H264.equals(mimeType, ignoreCase = true)
        if (!isHevc && !isAvc) return null

        val end = offset + length
        // Try Annex-B start codes first, then fall back to 4-byte length-prefixed NAL framing
        val nalRanges = collectAnnexBNals(bytes, offset, end).ifEmpty {
            collectLengthPrefixedNals(bytes, offset, end)
        }
        for ((nalStart, nalEnd) in nalRanges) {
            val nalLen = nalEnd - nalStart
            if (nalLen < 4) continue
            val payloadStart: Int
            if (isAvc) {
                val nalType = bytes[nalStart].toInt() and 0x1F
                if (nalType != 6) continue // H.264 SEI
                payloadStart = nalStart + 1
            } else {
                val nalType = (bytes[nalStart].toInt() ushr 1) and 0x3F
                if (nalType != 39 && nalType != 40) continue // HEVC Prefix/Suffix SEI
                payloadStart = nalStart + 2
            }
            if (payloadStart >= nalEnd) continue
            val rbsp = stripEmulationPrevention(bytes, payloadStart, nalEnd)
            val parsed = parseSeiRbsp(rbsp, videoWidth, videoHeight)
            if (parsed != null) return parsed
        }
        return null
    }

    private fun collectAnnexBNals(data: ByteArray, start: Int, end: Int): List<Pair<Int, Int>> {
        val starts = ArrayList<Int>()
        var i = start
        while (i + 3 <= end) {
            if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
                if (data[i + 2] == 1.toByte()) {
                    starts.add(i + 3)
                    i += 3
                    continue
                } else if (i + 3 < end && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte()) {
                    starts.add(i + 4)
                    i += 4
                    continue
                }
            }
            i++
        }
        if (starts.isEmpty()) return emptyList()
        val ranges = ArrayList<Pair<Int, Int>>(starts.size)
        for (idx in starts.indices) {
            val s = starts[idx]
            var e = if (idx + 1 < starts.size) starts[idx + 1] - 3 else end
            while (e > s && data[e - 1] == 0.toByte()) e--
            if (e > s) ranges.add(s to e)
        }
        return ranges
    }

    private fun collectLengthPrefixedNals(data: ByteArray, start: Int, end: Int): List<Pair<Int, Int>> {
        val ranges = ArrayList<Pair<Int, Int>>()
        var pos = start
        while (pos + 4 <= end) {
            val nalSize =
                ((data[pos].toInt() and 0xFF) shl 24) or
                    ((data[pos + 1].toInt() and 0xFF) shl 16) or
                    ((data[pos + 2].toInt() and 0xFF) shl 8) or
                    (data[pos + 3].toInt() and 0xFF)
            pos += 4
            if (nalSize <= 0 || pos + nalSize > end) return emptyList()
            ranges.add(pos to (pos + nalSize))
            pos += nalSize
        }
        return ranges
    }

    private fun stripEmulationPrevention(data: ByteArray, start: Int, end: Int): ByteArray {
        val out = ByteArray(end - start)
        var outLen = 0
        var zeros = 0
        for (i in start until end) {
            val b = data[i].toInt() and 0xFF
            if (zeros >= 2 && b == 0x03) {
                zeros = 0
                continue
            }
            out[outLen++] = b.toByte()
            zeros = if (b == 0) zeros + 1 else 0
        }
        return if (outLen == out.size) out else out.copyOf(outLen)
    }

    private fun parseSeiRbsp(
        rbsp: ByteArray,
        videoWidth: Int,
        videoHeight: Int,
    ): SeiStereoArrangement? {
        var pos = 0
        while (pos < rbsp.size) {
            if (rbsp[pos] == 0x80.toByte() && pos == rbsp.size - 1) break
            var payloadType = 0
            while (pos < rbsp.size && (rbsp[pos].toInt() and 0xFF) == 0xFF) {
                payloadType += 255
                pos++
            }
            if (pos >= rbsp.size) break
            payloadType += rbsp[pos++].toInt() and 0xFF

            var payloadSize = 0
            while (pos < rbsp.size && (rbsp[pos].toInt() and 0xFF) == 0xFF) {
                payloadSize += 255
                pos++
            }
            if (pos >= rbsp.size) break
            payloadSize += rbsp[pos++].toInt() and 0xFF

            if (payloadSize < 0 || pos + payloadSize > rbsp.size) break
            if (payloadType == SEI_PAYLOAD_FRAME_PACKING && payloadSize >= 2) {
                val parsed = decodeFramePackingPayload(rbsp, pos, payloadSize, videoWidth, videoHeight)
                if (parsed != null) return parsed
            }
            pos += payloadSize
        }
        return null
    }

    private fun decodeFramePackingPayload(
        rbsp: ByteArray,
        offset: Int,
        size: Int,
        videoWidth: Int,
        videoHeight: Int,
    ): SeiStereoArrangement? {
        val bits = BitCursor(rbsp, offset, offset + size)
        // frame_packing_arrangement_id: ue(v)
        if (bits.readUe() < 0) return null
        // frame_packing_arrangement_cancel_flag: u(1)
        val cancelFlag = bits.readBit()
        if (cancelFlag != 0) return null
        // frame_packing_arrangement_type: u(7)
        val arrType = bits.readBits(7)
        if (arrType != 3 && arrType != 4) return null // 3 = Side-by-Side, 4 = Top-Bottom
        // quincunx_sampling_flag: u(1)
        if (bits.readBit() < 0) return null
        // content_interpretation_type: u(6) -> 1 = Frame0 Left/Frame1 Right, 2 = Frame0 Right/Frame1 Left
        val contentInterp = bits.readBits(6)
        if (contentInterp < 0) return null

        val rightFirst = contentInterp == 2
        val aspect =
            if (videoWidth > 0 && videoHeight > 0) videoWidth.toFloat() / videoHeight.toFloat()
            else 0f
        val layout =
            when (arrType) {
                3 -> if (aspect >= 2.8f) "FSBS" else "HSBS"
                4 -> if (aspect in 0.2f..1.1f) "FOU" else "HOU"
                else -> return null
            }
        return SeiStereoArrangement(
            layout = layout,
            rightFirst = rightFirst,
            arrangementType = arrType,
        )
    }

    private class BitCursor(
        private val data: ByteArray,
        startByte: Int,
        private val endByte: Int,
    ) {
        private var bytePos = startByte
        private var bitOffset = 0

        fun readBit(): Int {
            if (bytePos >= endByte) return -1
            val bit = (data[bytePos].toInt() ushr (7 - bitOffset)) and 1
            bitOffset++
            if (bitOffset == 8) {
                bitOffset = 0
                bytePos++
            }
            return bit
        }

        fun readBits(count: Int): Int {
            var acc = 0
            for (i in 0 until count) {
                val b = readBit()
                if (b < 0) return -1
                acc = (acc shl 1) or b
            }
            return acc
        }

        fun readUe(): Int {
            var leadingZeros = 0
            while (true) {
                val b = readBit()
                if (b < 0) return -1
                if (b == 1) break
                leadingZeros++
                if (leadingZeros > 30) return -1
            }
            if (leadingZeros == 0) return 0
            val suffix = readBits(leadingZeros)
            if (suffix < 0) return -1
            return ((1 shl leadingZeros) - 1) + suffix
        }
    }
}
