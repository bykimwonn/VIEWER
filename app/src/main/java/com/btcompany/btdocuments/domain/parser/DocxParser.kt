package com.btcompany.btdocuments.domain.parser

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.btcompany.btdocuments.domain.model.Block
import com.btcompany.btdocuments.domain.model.Span
import com.btcompany.btdocuments.util.StreamUtil
import com.btcompany.btdocuments.util.StreamUtil.readEntry
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream

/**
 * Fast streaming DOCX parser.
 * Reads only `word/document.xml` (+ optional `word/numbering.xml`) with XmlPullParser —
 * no office engine. Produces headings, paragraphs with inline marks, lists and tables.
 */
object DocxParser {

    private const val NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"

    fun parse(context: Context, uri: Uri): ParsedText = StreamUtil.withZip(context, uri) { zip ->
        var docXml: ByteArray? = null
        var numberingXml: ByteArray? = null
        while (true) {
            val entry = zip.nextEntry ?: break
            when (entry.name) {
                "word/document.xml" -> docXml = zip.readEntry()
                "word/numbering.xml" -> numberingXml = zip.readEntry()
            }
            zip.closeEntry()
            if (docXml != null && numberingXml != null) break
        }
        val doc = docXml ?: throw IllegalStateException("Not a DOCX file (word/document.xml missing)")
        val numbering = numberingXml?.let(::parseNumbering) ?: emptyMap()
        parseDocument(doc, numbering)
    }

    // ---------------------------------------------------------------- numbering

    /** numId → list of numFmt per ilvl ("bullet", "decimal", …). */
    private fun parseNumbering(xml: ByteArray): Map<String, List<String>> {
        val abstractFmt = HashMap<String, HashMap<Int, String>>()
        val numToAbstract = HashMap<String, String>()
        val numIdToFormats = HashMap<String, List<String>>()
        runCatching {
            val p = newParser(xml)
            var abstractId: String? = null
            var numId: String? = null
            var ilvl = 0
            while (p.eventType != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG -> when (p.name) {
                        "abstractNum" -> abstractId = p.getAttributeValue(NS, "abstractNumId")
                        "num" -> numId = p.getAttributeValue(NS, "numId")
                        "lvl" -> ilvl = p.getAttributeValue(NS, "ilvl")?.toIntOrNull() ?: 0
                        "numFmt" -> {
                            val fmt = p.getAttributeValue(NS, "val")
                            if (abstractId != null && fmt != null) {
                                abstractFmt.getOrPut(abstractId!!) { HashMap() }[ilvl] = fmt
                            }
                        }
                        "abstractNumId" -> {
                            // inside <w:num>: points to the abstract definition
                            if (numId != null) {
                                p.getAttributeValue(NS, "val")?.let { numToAbstract[numId!!] = it }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> when (p.name) {
                        "abstractNum" -> abstractId = null
                        "num" -> numId = null
                    }
                }
                p.next()
            }
        }
        for ((num, abstract) in numToAbstract) {
            numIdToFormats[num] = (abstractFmt[abstract] ?: continue).toSortedMap().values.toList()
        }
        return numIdToFormats
    }

    // ---------------------------------------------------------------- document

    private fun parseDocument(xml: ByteArray, numbering: Map<String, List<String>>): ParsedText {
        val p = newParser(xml)
        val blocks = ArrayList<Block>(256)
        val plain = StringBuilder()

        // paragraph state
        var paraOpen = false
        var paraStyle: String? = null
        var paraHasNumPr = false
        var paraLevel = 0
        var paraNumId: String? = null
        var paraSpans = ArrayList<Span>(4)

        // run state
        var runText: StringBuilder? = null
        var rBold = false
        var rItalic = false
        var rUnderline = false
        var rStrike = false

        // table state
        var tableRows: MutableList<MutableList<String>>? = null
        var rowCells: MutableList<String>? = null
        var cellText: StringBuilder? = null

        // list numbering approximation
        var lastNumId: String? = null
        var numCounter = 0

        fun flushRun() {
            val text = runText ?: return
            if (text.isNotEmpty()) {
                paraSpans += Span(
                    text.toString(),
                    bold = rBold, italic = rItalic, underline = rUnderline, strike = rStrike,
                )
            }
            runText = null
            rBold = false; rItalic = false; rUnderline = false; rStrike = false
        }

        fun flushParagraph() {
            flushRun()
            val spans = paraSpans
            paraSpans = ArrayList(4)
            val text = spans.joinToString("") { it.text }
            val target = cellText
            if (target != null) {
                if (target.isNotEmpty()) target.append('\n')
                target.append(text)
            } else {
                if (plain.isNotEmpty()) plain.append('\n')
                plain.append(text)
                when {
                    paraStyle != null && headingLevel(paraStyle!!) > 0 ->
                        blocks += Block.Heading(headingLevel(paraStyle!!), text)

                    paraHasNumPr -> {
                        val formats = paraNumId?.let { numbering[it] }
                        val fmt = formats?.getOrNull(paraLevel) ?: "bullet"
                        if (fmt == "bullet") {
                            blocks += Block.Bullet(spans, paraLevel)
                        } else {
                            if (paraNumId != lastNumId) numCounter = 0
                            numCounter++
                            lastNumId = paraNumId
                            blocks += Block.Numbered(spans, numCounter, paraLevel)
                        }
                    }

                    text.isBlank() -> blocks += Block.Spacer()

                    else -> blocks += Block.Paragraph(spans)
                }
            }
            paraOpen = false
            paraStyle = null
            paraHasNumPr = false
            paraLevel = 0
            paraNumId = null
        }

        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "p" -> {
                        paraOpen = true
                        paraStyle = null; paraHasNumPr = false; paraLevel = 0; paraNumId = null
                        paraSpans = ArrayList(4)
                    }

                    "pStyle" -> if (paraOpen) paraStyle = p.getAttributeValue(NS, "val")
                    "numPr" -> if (paraOpen) paraHasNumPr = true
                    "ilvl" -> if (paraOpen) paraLevel = p.getAttributeValue(NS, "val")?.toIntOrNull() ?: 0
                    "numId" -> if (paraOpen) paraNumId = p.getAttributeValue(NS, "val")

                    "r" -> {
                        runText = StringBuilder()
                        rBold = false; rItalic = false; rUnderline = false; rStrike = false
                    }

                    "b" -> if (runText != null) rBold = onOff(p.getAttributeValue(NS, "val"), "0", "false")
                    "i" -> if (runText != null) rItalic = onOff(p.getAttributeValue(NS, "val"), "0", "false")
                    "u" -> if (runText != null) rUnderline = onOff(p.getAttributeValue(NS, "val"), "none", "0", "false")
                    "strike" -> if (runText != null) rStrike = onOff(p.getAttributeValue(NS, "val"), "0", "false")

                    "t" -> {
                        val text = p.nextText()
                        runText?.append(text)
                        // nextText() advanced past END_TAG already — handled by loop's p.next() being safe
                    }

                    "tab" -> runText?.append('\t')
                    "br" -> runText?.append('\n')
                    "cr" -> runText?.append('\n')

                    "tbl" -> {
                        tableRows = ArrayList()
                        rowCells = null
                        cellText = null
                    }

                    "tr" -> rowCells = ArrayList()
                    "tc" -> cellText = StringBuilder()
                }

                XmlPullParser.END_TAG -> when (p.name) {
                    "r" -> flushRun()
                    "p" -> flushParagraph()
                    "tc" -> {
                        rowCells?.add(cellText?.toString() ?: "")
                        cellText = null
                    }

                    "tr" -> {
                        rowCells?.let { tableRows?.add(it) }
                        rowCells = null
                    }

                    "tbl" -> {
                        val rows = tableRows ?: emptyList()
                        tableRows = null
                        if (rows.isNotEmpty()) {
                            val asHeader = rows.size >= 2
                            val headers = if (asHeader) rows.first().toList() else emptyList()
                            val body = if (asHeader) rows.drop(1) else rows
                            blocks += Block.TableBlock(headers, body)
                        }
                    }
                }
            }
            p.next()
        }
        if (paraOpen) flushParagraph()

        return ParsedText(blocks, plain.toString())
    }

    /** `<w:b/>` (no val) means ON; `w:val="0"`/`"false"` (and `w:val="none"` for u) means OFF. */
    private fun onOff(raw: String?, vararg off: String): Boolean =
        raw == null || raw !in off

    private fun headingLevel(style: String): Int {
        Regex("heading\\s*(\\d)", RegexOption.IGNORE_CASE).find(style)?.let {
            return it.groupValues[1].toIntOrNull()?.coerceIn(1, 6) ?: 0
        }
        return when (style.lowercase()) {
            "title" -> 1
            "subtitle" -> 2
            else -> 0
        }
    }

    internal fun newParser(xml: ByteArray): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        setInput(ByteArrayInputStream(xml), null)
    }
}
