package dev.njzy.purevideo.core.source

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract as Docs
import dev.njzy.purevideo.core.model.*
import java.text.SimpleDateFormat
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

fun parseDav(base: String, xml: ByteArray): List<Entry> {
    val parent = safe(base)
    require(!xml.toString(Charsets.UTF_8).contains("<!DOCTYPE", true))
    val doc =
        DocumentBuilderFactory.newInstance()
            .apply {
                isNamespaceAware = true
                isExpandEntityReferences = false
            }
            .newDocumentBuilder()
            .apply { setEntityResolver { _, _ -> throw Failure("无效目录") } }
            .parse(xml.inputStream())
    val rows = doc.getElementsByTagNameNS("*", "response")
    require(doc.documentElement.localName == "multistatus")
    val date = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US)
    return (0 until rows.length).mapNotNull { i ->
        val el = rows.item(i) as Element
        fun field(k: String) = el.getElementsByTagNameNS("*", k).item(0)?.textContent.orEmpty()
        val u = parent.resolve(field("href")) ?: return@mapNotNull null
        if (
            !parent.same(u) ||
                u.encodedPath.trimEnd('/') == parent.encodedPath.trimEnd('/') ||
                !u.encodedPath.startsWith(parent.encodedPath.trimEnd('/') + "/")
        )
            return@mapNotNull null
        val dir =
            el.getElementsByTagNameNS("*", "collection").length > 0 || u.encodedPath.endsWith('/')
        val name = u.pathSegments.lastOrNull { it.isNotEmpty() } ?: return@mapNotNull null
        val size = field("getcontentlength").toLongOrNull() ?: 0
        val time = runCatching { date.parse(field("getlastmodified"))!!.time }.getOrDefault(0)
        Entry(
            u.toString(),
            name,
            folder = dir,
            size = size,
            time = time,
            version = field("getetag").ifBlank { "$time/$size" },
        )
    }
}

fun dav(s: SourceInstance, dir: String): List<Entry> {
    require(safe(dir).same(safe(s.root)))
    return request(
            dir,
            s.auth() + mapOf("Depth" to "1", "Content-Type" to "application/xml"),
            "PROPFIND",
            """<propfind xmlns="DAV:"><prop><resourcetype/><getcontentlength/><getlastmodified/><getetag/></prop></propfind>""",
        )
        .use { parseDav(it.request.url.toString(), it.body!!.bytes()) }
}

fun local(ctx: Context, s: SourceInstance, id: String): List<Entry> {
    val root = Uri.parse(s.root)
    val uri =
        Docs.buildChildDocumentsUriUsingTree(
            root,
            if (id == s.root) Docs.getTreeDocumentId(root) else Docs.getDocumentId(Uri.parse(id)),
        )
    val cols = arrayOf("document_id", "_display_name", "mime_type", "_size", "last_modified")
    return ctx.contentResolver.query(uri, cols, null, null, null)?.use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    Entry(
                        Docs.buildDocumentUriUsingTree(root, c.getString(0)).toString(),
                        c.getString(1),
                        folder = c.getString(2) == Docs.Document.MIME_TYPE_DIR,
                        size = c.getLong(3),
                        time = c.getLong(4),
                        version = "${c.getLong(3)}/${c.getLong(4)}",
                    )
                )
            }
        }
    } ?: throw Failure("无法访问目录，请重新授权")
}

private val HIDDEN_SYSTEM_NAMES =
    setOf(
        "@eadir",
        "#recycle",
        "#snapshot",
        "@recycle",
        "@recently-snapshot",
        "@transcode",
        "\$recycle.bin",
        "system volume information",
        "lost+found",
        "thumbs.db",
        "desktop.ini",
    )

fun isHiddenSystemEntry(name: String): Boolean {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return true
    if (trimmed.startsWith(".")) return true
    return trimmed.lowercase(Locale.ROOT) in HIDDEN_SYSTEM_NAMES
}

fun files(items: List<Entry>, order: Int): Page {
    val visible = items.filterNot { isHiddenSystemEntry(it.name) }
    val subs =
        visible.filter {
            !it.folder &&
                it.name.substringAfterLast('.', "").lowercase() in listOf("srt", "vtt", "ass", "ssa")
        }
    val entries =
        visible
            .filter {
                it.folder ||
                    it.name.substringAfterLast('.', "").lowercase() in
                        "iso mkv mp4 mov m4v ts mts m2ts webm avi mpg flv m3u8".split(" ")
            }
            .map { e ->
                val stem = e.name.substringBeforeLast('.')
                e.copy(
                    iso = e.name.endsWith(".iso", true),
                    subs =
                        if (e.folder) emptyList()
                        else subs
                            .filter { sub ->
                                sub.name.startsWith("$stem.", ignoreCase = true) ||
                                    sub.name.equals("$stem.srt", ignoreCase = true) ||
                                    sub.name.equals("$stem.ass", ignoreCase = true)
                            }
                            .map { it.id },
                )
            }
            .sortedWith(
                compareByDescending<Entry> { it.folder }
                    .thenBy {
                        when (order) {
                            1 -> -it.time
                            2 -> -it.size
                            else -> 0L
                        }
                    }
                    .thenBy { it.name.lowercase() }
            )
    return Page(listOf(Section("", entries, action = "play")))
}
