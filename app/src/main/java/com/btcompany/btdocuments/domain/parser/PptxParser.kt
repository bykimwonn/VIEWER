package com.btcompany.btdocuments.domain.parser

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.btcompany.btdocuments.domain.model.Block
import com.btcompany.btdocuments.domain.model.DocFormat
import com.btcompany.btdocuments.domain.model.LoadedDocument
import com.btcompany.btdocuments.domain.model.SlideData
import com.btcompany.btdocuments.util.StreamUtil
import com.btcompany.btdocuments.util.StreamUtil.readEntry
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream

/**
 * PPTX parser: slide-by-slide outline/text plus embedded image entries
 * (images are resolved lazily from the zip when a slide is shown).
 */
object PptxParser {

    private const val A_NS = "http://schemas.openxmlformats.org/drawingml/2006/main"
    private const val R_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val MAX_SLIDES = 500
    private const val MAX_ENTRY_BYTES = 8L * 1024 * 1024

    fun parse(context: Context, uri: Uri): LoadedDocument.SlidesDoc =
        StreamUtil.withZip(context, uri) { zip ->
            data class SlideEntry(val index: Int, val xml: ByteArray, val rels: ByteArray?)

            val slides = ArrayList<SlideEntry>(32)
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                val slideMatch = SLIDE_REGEX.matchEntire(name)
                val relsMatch = RELS_REGEX.matchEntire(name)
                when {
                    slideMatch != null && slides.size < MAX_SLIDES -> {
                        val idx = slideMatch.groupValues[1].toInt()
                        val xmlBytes = zip.readEntry()
                        val existing = slides.indexOfFirst { it.index == idx }
                        if (existing >= 0) {
                            slides[existing] = slides[existing].copy(xml = xmlBytes)
                        } else {
                            slides += SlideEntry(idx, xmlBytes, null)
                        }
                    }

                    relsMatch != null -> {
                        val idx = relsMatch.groupValues[1].toInt()
                        val relsBytes = zip.readEntry()
                        val existing = slides.indexOfFirst { it.index == idx }
                        if (existing >= 0) {
                            slides[existing] = slides[existing].copy(rels = relsBytes)
                        } else {
                            slides += SlideEntry(idx, ByteArray(0), relsBytes)
                        }
                    }
                }
                zip.closeEntry()
            }

            val parsed = slides
                .filter { it.xml.isNotEmpty() }
                .sortedBy { it.index }
                .mapIndexed { i, s ->
                    val imageRels = s.rels?.let(::parseImageRels) ?: emptyMap()
                    val (blocks, embeds) = parseSlide(s.xml)
                    SlideData(
                        index = i,
                        blocks = blocks,
                        imageEntries = embeds.mapNotNull { imageRels[it] },
                    )
                }

            LoadedDocument.SlidesDoc(DocFormat.PPTX, parsed)
        }

    private val SLIDE_REGEX = Regex("""ppt/slides/slide(\d+)\.xml""")
    private val RELS_REGEX = Regex("""ppt/slides/_rels/slide(\d+)\.xml\.rels""")

    /** rId → zip entry path for images. */
    private fun parseImageRels(xml: ByteArray): Map<String, String> {
        val p = newParser(xml)
        val out = HashMap<String, String>(4)
        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "Relationship") {
                val id = p.getAttributeValue(null, "Id") ?: continue
                val target = p.getAttributeValue(null, "Target") ?: continue
                val type = p.getAttributeValue(null, "Type") ?: ""
                if (type.endsWith("/image") || target.startsWith("../media/")) {
                    val normalized = target.removePrefix("../")
                    out[id] = if (normalized.startsWith("ppt/")) normalized else "ppt/$normalized"
                }
            }
            p.next()
        }
        return out
    }

    private fun parseSlide(xml: ByteArray): Pair<List<Block>, List<String>> {
        val p = newParser(xml)
        val blocks = ArrayList<Block>(32)
        val embeds = ArrayList<String>(4)
        var paragraph: StringBuilder? = null
        var bold = false
        var italic = false

        fun flush() {
            val text = paragraph?.toString()?.trim() ?: ""
            paragraph = null
            if (text.isNotEmpty()) {
                blocks += Block.Paragraph(listOf(com.btcompany.btdocuments.domain.model.Span(text, bold, italic)))
            }
            bold = false
            italic = false
        }

        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "p" -> paragraph = StringBuilder()

                    "rPr" -> {
                        val b = p.getAttributeValue(null, "b")
                        val i = p.getAttributeValue(null, "i")
                        if (b == "1") bold = true
                        if (i == "1") italic = true
                    }

                    "t" -> paragraph?.append(p.nextText())
                    "br" -> paragraph?.append('\n')

                    "blip" -> p.getAttributeValue(R_NS, "embed")?.let { embeds += it }

                    "tc" -> paragraph = paragraph ?: StringBuilder()
                }

                XmlPullParser.END_TAG -> when (p.name) {
                    "p" -> flush()
                    "tc" -> flush()
                }
            }
            p.next()
        }
        flush()
        return blocks to embeds
    }

    private fun newParser(xml: ByteArray): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        setInput(ByteArrayInputStream(xml), null)
    }
}
