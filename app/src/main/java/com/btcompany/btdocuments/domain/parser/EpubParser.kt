package com.btcompany.btdocuments.domain.parser

import android.content.Context
import android.net.Uri
import com.btcompany.btdocuments.domain.model.BookSource
import com.btcompany.btdocuments.domain.model.Block
import com.btcompany.btdocuments.domain.model.ChapterRef
import com.btcompany.btdocuments.domain.model.SearchHit
import com.btcompany.btdocuments.util.StreamUtil
import com.btcompany.btdocuments.util.StreamUtil.readEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream

/**
 * EPUB engine: one pass reads container/OPF/TOC, chapters stream lazily on demand.
 * Chapter bytes are never held in memory beyond the chapter being displayed.
 */
class EpubBook private constructor(
    private val context: Context,
    private val uri: Uri,
    override val chapters: List<ChapterRef>,
) : BookSource {

    companion object {
        fun open(context: Context, uri: Uri): EpubBook {
            // Pass 1: locate container.xml (almost always the first entry)
            val containerXml = StreamUtil.withZip(context, uri) { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == "META-INF/container.xml") return@withZip zip.readEntry()
                    zip.closeEntry()
                }
                null
            } ?: throw IllegalStateException("Not an EPUB (missing META-INF/container.xml)")

            val opfPath = parseContainer(containerXml)
                ?: throw IllegalStateException("EPUB container.xml has no rootfile")

            // Pass 2: read the exact OPF plus a TOC (ncx or EPUB3 nav) if present
            var opfXml: ByteArray? = null
            var tocXml: ByteArray? = null
            StreamUtil.withZip(context, uri) { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    when {
                        name == opfPath -> opfXml = zip.readEntry()
                        tocXml == null && (name.endsWith(".ncx") || name == "nav.xhtml" || name.endsWith("/nav.xhtml")) ->
                            tocXml = zip.readEntry()
                    }
                    zip.closeEntry()
                    if (opfXml != null && tocXml != null) break
                }
            }

            val opf = opfXml ?: StreamUtil.withZipEntry(context, uri, opfPath) { z -> z.readEntry() }
            val parsed = parseOpf(opf)
            val opfDir = XhtmlToBlocks.dirOf(opfPath)

            // Table of contents titles (EPUB3 nav doc or EPUB2 ncx)
            val tocTitles = tocXml?.let { readTocTitles(it) } ?: emptyMap()

            val chapters = parsed.spine.mapIndexedNotNull { index, idref ->
                val item = parsed.manifest[idref] ?: return@mapIndexedNotNull null
                if (!item.mediaType.contains("html")) return@mapIndexedNotNull null
                val entryPath = XhtmlToBlocks.resolveEntry(item.href, opfDir) ?: return@mapIndexedNotNull null
                val title = tocTitles[stripFragment(item.href)]
                    ?: tocTitles[stripFragment(entryPath)]
                    ?: "Part ${index + 1}"
                ChapterRef(title, entryPath)
            }

            if (chapters.isEmpty()) throw IllegalStateException("EPUB has no readable chapters")
            return EpubBook(context, uri, chapters)
        }

        private fun stripFragment(href: String): String = href.substringBefore('#')

        private fun parseContainer(xml: ByteArray): String? {
            val p = newParser(xml)
            while (p.eventType != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG && p.name == "rootfile") {
                    p.getAttributeValue(null, "full-path")?.let { return it }
                }
                p.next()
            }
            return null
        }

        private data class ManifestItem(val href: String, val mediaType: String)
        private data class ParsedOpf(
            val manifest: Map<String, ManifestItem>,
            val spine: List<String>,
        )

        private fun parseOpf(xml: ByteArray): ParsedOpf {
            val p = newParser(xml)
            val manifest = HashMap<String, ManifestItem>(64)
            val spine = ArrayList<String>(64)
            var inSpine = false
            while (p.eventType != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG -> when (p.name) {
                        "item" -> {
                            val id = p.getAttributeValue(null, "id")
                            val href = p.getAttributeValue(null, "href")
                            val media = p.getAttributeValue(null, "media-type") ?: "application/xhtml+xml"
                            if (id != null && href != null) manifest[id] = ManifestItem(href, media)
                        }

                        "spine" -> inSpine = true
                        "itemref" -> if (inSpine) {
                            p.getAttributeValue(null, "idref")?.let { spine += it }
                        }
                    }

                    XmlPullParser.END_TAG -> if (p.name == "spine") inSpine = false
                }
                p.next()
            }
            return ParsedOpf(manifest, spine)
        }

        /** href → chapter title from nav.xhtml (EPUB3) or toc.ncx (EPUB2). */
        private fun readTocTitles(xml: ByteArray): Map<String, String> {
            val out = HashMap<String, String>(64)
            // Decide by root element: <ncx> vs <html> (a nav doc)
            val isNav = runCatching {
                val sniff = newParser(xml)
                while (sniff.eventType != XmlPullParser.END_DOCUMENT) {
                    if (sniff.eventType == XmlPullParser.START_TAG) return@runCatching sniff.name == "html"
                    sniff.next()
                }
                false
            }.getOrDefault(false)
            val p = newParser(xml)
            return try {
                when {
                    isNav -> {
                        var href: String? = null
                        var label: StringBuilder? = null
                        while (p.eventType != XmlPullParser.END_DOCUMENT) {
                            when (p.eventType) {
                                XmlPullParser.START_TAG -> if (p.name == "a") {
                                    href = p.getAttributeValue(null, "href")
                                    label = StringBuilder()
                                }

                                XmlPullParser.END_TAG -> if (p.name == "a") {
                                    val h = href
                                    val t = label?.toString()?.trim()
                                    if (h != null && !t.isNullOrEmpty()) out[stripFragment(h)] = t
                                    href = null
                                    label = null
                                }

                                XmlPullParser.TEXT -> label?.append(p.text)
                            }
                            p.next()
                        }
                    }

                    else -> {
                        // ncx: navLabel/text then content/src
                        var label: StringBuilder? = null
                        var pendingLabel: String? = null
                        var src: String? = null
                        while (p.eventType != XmlPullParser.END_DOCUMENT) {
                            when (p.eventType) {
                                XmlPullParser.START_TAG -> when (p.name) {
                                    "text" -> label = StringBuilder()
                                    "content" -> src = p.getAttributeValue(null, "src")
                                }

                                XmlPullParser.END_TAG -> when (p.name) {
                                    "text" -> {
                                        pendingLabel = label?.toString()?.trim()
                                        label = null
                                    }

                                    "navPoint" -> {
                                        val s = src
                                        val t = pendingLabel
                                        if (s != null && !t.isNullOrEmpty()) out[stripFragment(s)] = t
                                        src = null
                                        pendingLabel = null
                                    }
                                }

                                XmlPullParser.TEXT -> label?.append(p.text)
                            }
                            p.next()
                        }
                    }
                }
                out
            } catch (_: Exception) {
                emptyMap()
            }
        }

        private fun newParser(xml: ByteArray): XmlPullParser = android.util.Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(xml), null)
        }
    }

    /** Streams one chapter from the zip and converts it to blocks. */
    override suspend fun loadChapter(index: Int): List<Block> = withContext(Dispatchers.IO) {
        val ref = chapters.getOrNull(index) ?: return@withContext emptyList()
        runCatching {
            val bytes = StreamUtil.withZipEntry(context, uri, ref.href) { z -> z.readEntry() }
            XhtmlToBlocks.parse(bytes, XhtmlToBlocks.dirOf(ref.href))
        }.getOrDefault(emptyList())
    }

    /** Scans the book for [query], loading chapters one at a time (bounded). */
    override suspend fun search(query: String, limit: Int): List<SearchHit> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val needle = query.trim()
        val hits = ArrayList<SearchHit>(16)
        for (index in chapters.indices) {
            if (hits.size >= limit) break
            val blocks = loadChapter(index)
            for (b in blocks.indices) {
                if (hits.size >= limit) break
                val text = blockText(blocks[b])
                val at = text.indexOf(needle, ignoreCase = true)
                if (at >= 0) {
                    val from = (at - 30).coerceAtLeast(0)
                    val to = (at + needle.length + 40).coerceAtMost(text.length)
                    val snippet = (if (from > 0) "…" else "") +
                        text.substring(from, to).replace('\n', ' ') +
                        (if (to < text.length) "…" else "")
                    hits += SearchHit(index, b, snippet)
                }
            }
        }
        hits
    }

    private fun blockText(block: Block): String = when (block) {
        is Block.Heading -> block.text
        is Block.Paragraph -> block.text
        is Block.Bullet -> block.spans.joinToString("") { it.text }
        is Block.Numbered -> block.spans.joinToString("") { it.text }
        is Block.Quote -> block.spans.joinToString("") { it.text }
        is Block.Code -> block.text
        is Block.TableBlock ->
            (block.headers + block.rows.flatten()).joinToString(" ")
        is Block.ImageBlock -> block.alt
        else -> ""
    }
}
