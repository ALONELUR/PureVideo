package dev.njzy.purevideo.player

import java.io.ByteArrayOutputStream

data class EmbeddedFontAsset(
    val fileName: String,
    val data: ByteArray,
)

/**
 * Clean-room minimal Matroska EBML reader that extracts embedded `.ttf`/`.otf`/`.ttc` font
 * attachments (`Segment -> SeekHead -> Attachments -> AttachedFile`) via any random-access reader,
 * without scanning the entire movie payload.
 */
object MkvFontScanner {
    private const val ID_EBML = 0x1A45DFA3L
    private const val ID_SEGMENT = 0x18538067L
    private const val ID_SEEK_HEAD = 0x114D9B74L
    private const val ID_SEEK = 0x4DBBL
    private const val ID_SEEK_ID = 0x53ABL
    private const val ID_SEEK_POSITION = 0x53ACL
    private const val ID_ATTACHMENTS = 0x1941A469L
    private const val ID_ATTACHED_FILE = 0x61A7L
    private const val ID_FILE_NAME = 0x466EL
    private const val ID_FILE_MIME = 0x4660L
    private const val ID_FILE_DATA = 0x465CL
    private const val ID_CLUSTER = 0x1F43B675L

    private const val MAX_FONTS = 32
    private const val MAX_SINGLE_FONT_BYTES = 12 * 1024 * 1024
    private const val MAX_TOTAL_FONT_BYTES = 28 * 1024 * 1024
    private const val MAX_ATTACHMENTS_SECTION_BYTES = 32 * 1024 * 1024

    fun interface RandomAccessReader {
        fun readAt(offset: Long, buffer: ByteArray, length: Int): Int
    }

    fun extractFonts(fileSize: Long, reader: RandomAccessReader): List<EmbeddedFontAsset> {
        val headBuf = readRange(reader, 0L, minOf(fileSize.takeIf { it > 0L } ?: 256_000L, 256_000L).toInt())
        if (headBuf.size < 16) return emptyList()
        val cur = EbmlCursor(headBuf, 0, headBuf.size)
        val firstId = cur.readElementId() ?: return emptyList()
        if (firstId != ID_EBML) return emptyList()
        val ebmlSize = cur.readDataSize() ?: return emptyList()
        cur.skip(ebmlSize.toInt())

        val segId = cur.readElementId() ?: return emptyList()
        if (segId != ID_SEGMENT) return emptyList()
        cur.readDataSize() ?: return emptyList()
        val segmentDataStart = cur.pos.toLong()

        var attachmentsAbsOffset = -1L
        var attachmentsInlineStart = -1
        var attachmentsInlineSize = -1

        // Scan top-level Segment children inside header window (before first Cluster)
        while (cur.remaining() >= 4) {
            val elemStart = cur.pos
            val id = cur.readElementId() ?: break
            val size = cur.readDataSize() ?: break
            if (id == ID_CLUSTER) break
            val payloadPos = cur.pos
            if (id == ID_ATTACHMENTS) {
                attachmentsAbsOffset = elemStart.toLong()
                if (size > 0 && payloadPos + size <= headBuf.size) {
                    attachmentsInlineStart = payloadPos
                    attachmentsInlineSize = size.toInt()
                }
                break
            }
            if (id == ID_SEEK_HEAD && size > 0 && payloadPos + size <= headBuf.size) {
                val foundRel = scanSeekHeadForAttachments(headBuf, payloadPos, (payloadPos + size).toInt())
                if (foundRel >= 0L) {
                    attachmentsAbsOffset = segmentDataStart + foundRel
                }
            }
            if (size < 0 || payloadPos + size > headBuf.size) break
            cur.pos = (payloadPos + size).toInt()
        }

        if (attachmentsInlineStart >= 0 && attachmentsInlineSize > 0) {
            return parseAttachmentsPayload(headBuf, attachmentsInlineStart, attachmentsInlineStart + attachmentsInlineSize)
        }
        if (attachmentsAbsOffset < 0L) return emptyList()

        // Read Attachments element header at target file offset
        val attHdr = readRange(reader, attachmentsAbsOffset, 16)
        if (attHdr.size < 6) return emptyList()
        val hdrCur = EbmlCursor(attHdr, 0, attHdr.size)
        if (hdrCur.readElementId() != ID_ATTACHMENTS) return emptyList()
        val attSize = hdrCur.readDataSize() ?: return emptyList()
        if (attSize <= 0L || attSize > MAX_ATTACHMENTS_SECTION_BYTES) return emptyList()
        val payloadOffset = attachmentsAbsOffset + hdrCur.pos
        val attBytes = readRange(reader, payloadOffset, attSize.toInt())
        if (attBytes.isEmpty()) return emptyList()
        return parseAttachmentsPayload(attBytes, 0, attBytes.size)
    }

    private fun scanSeekHeadForAttachments(buf: ByteArray, start: Int, end: Int): Long {
        val c = EbmlCursor(buf, start, end)
        while (c.remaining() >= 4) {
            val id = c.readElementId() ?: break
            val size = c.readDataSize() ?: break
            val p = c.pos
            if (size < 0 || p + size > end) break
            if (id == ID_SEEK) {
                val sub = EbmlCursor(buf, p, (p + size).toInt())
                var seekTargetId = -1L
                var seekPos = -1L
                while (sub.remaining() >= 3) {
                    val sid = sub.readElementId() ?: break
                    val ssz = sub.readDataSize() ?: break
                    val sp = sub.pos
                    if (ssz < 0 || sp + ssz > p + size) break
                    if (sid == ID_SEEK_ID) seekTargetId = readUnsignedInt(buf, sp, ssz.toInt())
                    else if (sid == ID_SEEK_POSITION) seekPos = readUnsignedInt(buf, sp, ssz.toInt())
                    sub.pos = (sp + ssz).toInt()
                }
                if (seekTargetId == ID_ATTACHMENTS && seekPos >= 0L) {
                    return seekPos
                }
            }
            c.pos = (p + size).toInt()
        }
        return -1L
    }

    private fun parseAttachmentsPayload(buf: ByteArray, start: Int, end: Int): List<EmbeddedFontAsset> {
        val result = ArrayList<EmbeddedFontAsset>()
        var totalBytes = 0
        val c = EbmlCursor(buf, start, end)
        while (c.remaining() >= 4 && result.size < MAX_FONTS) {
            val id = c.readElementId() ?: break
            val size = c.readDataSize() ?: break
            val p = c.pos
            if (size < 0 || p + size > end) break
            if (id == ID_ATTACHED_FILE) {
                val sub = EbmlCursor(buf, p, (p + size).toInt())
                var fileName = ""
                var mimeType = ""
                var dataStart = -1
                var dataLen = 0
                while (sub.remaining() >= 3) {
                    val fid = sub.readElementId() ?: break
                    val fsz = sub.readDataSize() ?: break
                    val fp = sub.pos
                    if (fsz < 0 || fp + fsz > p + size) break
                    when (fid) {
                        ID_FILE_NAME -> fileName = String(buf, fp, fsz.toInt(), Charsets.UTF_8).trim()
                        ID_FILE_MIME -> mimeType = String(buf, fp, fsz.toInt(), Charsets.UTF_8).trim().lowercase()
                        ID_FILE_DATA -> {
                            dataStart = fp
                            dataLen = fsz.toInt()
                        }
                    }
                    sub.pos = (fp + fsz).toInt()
                }
                val isFont =
                    isFontAttachment(fileName, mimeType) &&
                        dataStart >= 0 &&
                        dataLen in 128..MAX_SINGLE_FONT_BYTES &&
                        totalBytes + dataLen <= MAX_TOTAL_FONT_BYTES
                if (isFont) {
                    result += EmbeddedFontAsset(fileName, buf.copyOfRange(dataStart, dataStart + dataLen))
                    totalBytes += dataLen
                }
            }
            c.pos = (p + size).toInt()
        }
        return result
    }

    fun isFontAttachment(fileName: String, mimeType: String): Boolean {
        val lowerName = fileName.lowercase()
        val extMatch =
            lowerName.endsWith(".ttf") ||
                lowerName.endsWith(".otf") ||
                lowerName.endsWith(".ttc") ||
                lowerName.endsWith(".woff")
        val mimeMatch =
            "font" in mimeType || "truetype" in mimeType || "opentype" in mimeType
        return extMatch || mimeMatch
    }

    private fun readUnsignedInt(buf: ByteArray, offset: Int, len: Int): Long {
        if (len <= 0 || len > 8 || offset + len > buf.size) return -1L
        var acc = 0L
        for (i in 0 until len) {
            acc = (acc shl 8) or (buf[offset + i].toInt() and 0xFF).toLong()
        }
        return acc
    }

    private fun readRange(reader: RandomAccessReader, offset: Long, length: Int): ByteArray {
        if (length <= 0) return ByteArray(0)
        val out = ByteArrayOutputStream(minOf(length, 65536))
        val chunk = ByteArray(minOf(length, 65536))
        var done = 0
        while (done < length) {
            val want = minOf(chunk.size, length - done)
            val n = runCatching { reader.readAt(offset + done, chunk, want) }.getOrDefault(-1)
            if (n <= 0) break
            out.write(chunk, 0, n)
            done += n
        }
        return out.toByteArray()
    }

    private class EbmlCursor(
        private val buf: ByteArray,
        var pos: Int,
        private val end: Int,
    ) {
        fun remaining(): Int = (end - pos).coerceAtLeast(0)

        fun skip(count: Int) {
            if (count > 0) pos = (pos + count).coerceAtMost(end)
        }

        fun readElementId(): Long? {
            if (pos >= end) return null
            val first = buf[pos].toInt() and 0xFF
            if (first == 0) return null
            var mask = 0x80
            var len = 1
            while (len <= 4 && (first and mask) == 0) {
                mask = mask ushr 1
                len++
            }
            if (len > 4 || pos + len > end) return null
            var id = 0L
            for (i in 0 until len) {
                id = (id shl 8) or (buf[pos + i].toInt() and 0xFF).toLong()
            }
            pos += len
            return id
        }

        fun readDataSize(): Long? {
            if (pos >= end) return null
            val first = buf[pos].toInt() and 0xFF
            if (first == 0) return null
            var mask = 0x80
            var len = 1
            while (len <= 8 && (first and mask) == 0) {
                mask = mask ushr 1
                len++
            }
            if (len > 8 || pos + len > end) return null
            var value = (first and (mask - 1)).toLong()
            var allOnes = (first and (mask - 1)) == (mask - 1)
            for (i in 1 until len) {
                val b = buf[pos + i].toInt() and 0xFF
                if (b != 0xFF) allOnes = false
                value = (value shl 8) or b.toLong()
            }
            pos += len
            return if (allOnes) -1L else value
        }
    }
}
