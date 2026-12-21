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
 * Lightweight ODT parser — streams `content.xml` only.
 * Handles text:h, text:p, text:list, text:s/tab and simple tables.
 */
object OdtParser {

    private const val TEXT_NS = "urn:oasis:names:tc:opendocument:xmlns:text:1.0"
    private const val TABLE_NS = "urn:oasis:names:tc:opendocument:xmlns:table:1.0"

    fun parse(context: Context, uri: Uri): ParsedText = StreamUtil.withZip(context, uri) { zip ->
        var content: ByteArray? = null
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.name == "content.xml") {
                content = zip.readEntry()
                break
            }
            zip.closeEntry()
        }
        val xml = content ?: throw IllegalStateException("Not an ODT file (content.xml missing)")
        parseContent(xml)
    }

    private fun parseContent(xml: ByteArray): ParsedText {
        val p = DocxParser.newParser(xml)
        val blocks = ArrayList<Block>(256)
        val plain = StringBuilder()

        var runText: StringBuilder? = null
        var headingLevel = 0
        var listDepth = 0
        var cellText: StringBuilder? = null
        var rowCells: MutableList<String>? = null
        var tableRows: MutableList<MutableList<String>>? = null

        fun flushParagraph() {
            val text = runText?.toString() ?: ""
            runText = null
            val level = headingLevel
            headingLevel = 0
            val target = cellText
            if (target != null) {
                if (target.isNotEmpty()) target.append('\n')
                target.append(text)
            } else {
                if (plain.isNotEmpty()) plain.append('\n')
                plain.append(text)
                when {
                    level in 1..6 -> blocks += Block.Heading(level, text)
                    listDepth > 0 -> blocks += Block.Bullet(text, (listDepth - 1).coerceIn(0, 3))
                    text.isBlank() -> blocks += Block.Spacer()
                    else -> blocks += Block.Paragraph(listOf(Span(text)))
                }
            }
        }

        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "h" -> {
                        runText = StringBuilder()
                        headingLevel = p.getAttributeValue(TEXT_NS, "outline-level")?.toIntOrNull() ?: 1
                    }

                    "p" -> runText = StringBuilder()

                    "s" -> runText?.append(" ".repeat((p.getAttributeValue(TEXT_NS, "c")?.toIntOrNull() ?: 1).coerceIn(1, 20)))
                    "tab" -> runText?.append('\t')
                    "line-break" -> runText?.append('\n')

                    "list" -> listDepth++
                    "table" -> {
                        tableRows = ArrayList()
                        rowCells = null
                        cellText = null
                    }

                    "table-row" -> rowCells = ArrayList()
                    "table-cell" -> cellText = StringBuilder()
                }

                XmlPullParser.END_TAG -> when (p.name) {
                    "h", "p" -> flushParagraph()
                    "list" -> listDepth = (listDepth - 1).coerceAtLeast(0)
                    "table-cell" -> {
                        rowCells?.add(cellText?.toString() ?: "")
                        cellText = null
                    }

                    "table-row" -> {
                        rowCells?.let { tableRows?.add(it) }
                        rowCells = null
                    }

                    "table" -> {
                        val rows = tableRows ?: emptyList()
                        tableRows = null
                        if (rows.isNotEmpty()) {
                            val asHeader = rows.size >= 2
                            blocks += Block.TableBlock(
                                if (asHeader) rows.first().toList() else emptyList(),
                                if (asHeader) rows.drop(1) else rows,
                            )
                        }
                    }
                }

                XmlPullParser.TEXT -> runText?.append(p.text)
            }
            p.next()
        }
        if (runText != null) flushParagraph()

        return ParsedText(blocks, plain.toString())
    }
}
