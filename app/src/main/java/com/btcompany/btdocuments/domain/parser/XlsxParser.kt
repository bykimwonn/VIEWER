package com.btcompany.btdocuments.domain.parser

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.btcompany.btdocuments.domain.model.LoadedDocument
import com.btcompany.btdocuments.domain.model.SheetData
import com.btcompany.btdocuments.util.StreamUtil
import com.btcompany.btdocuments.util.StreamUtil.readEntry
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream

/**
 * Fast XLSX parser: workbook + shared strings + worksheets via XmlPullParser.
 * Rows are flattened to display strings and rendered by a virtualized grid —
 * only visible cells ever reach the screen.
 */
object XlsxParser {

    private const val R_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val MAX_ROWS = 20_000
    private const val MAX_COLS = 80
    private const val MAX_ENTRY_BYTES = 16L * 1024 * 1024

    fun parse(context: Context, uri: Uri): LoadedDocument.SheetsDoc =
        StreamUtil.withZip(context, uri) { zip -> parseZip(zip) }

    private fun parseZip(zip: java.util.zip.ZipInputStream): LoadedDocument.SheetsDoc {
        val entries = HashMap<String, ByteArray>(8)
        while (true) {
            val e = zip.nextEntry ?: break
            val name = e.name
            val wanted = name == "xl/workbook.xml" ||
                name == "xl/_rels/workbook.xml.rels" ||
                name == "xl/sharedStrings.xml" ||
                (name.startsWith("xl/worksheets/") && name.endsWith(".xml"))
            if (wanted && (e.size < 0 || e.size <= MAX_ENTRY_BYTES)) {
                entries[name] = zip.readEntry()
            }
            zip.closeEntry()
        }

        val shared = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings) ?: emptyList()
        val sheetsMeta = entries["xl/workbook.xml"]?.let(::parseWorkbook).orEmpty()
        val rels = entries["xl/_rels/workbook.xml.rels"]?.let(::parseRels).orEmpty()

        val sheets = ArrayList<SheetData>(sheetsMeta.size)
        for ((sheetName, rid) in sheetsMeta) {
            val target = rels[rid] ?: continue
            val path = if (target.startsWith("/")) target.removePrefix("/") else "xl/$target"
            val sheetXml = entries[path] ?: entries[path.replace("xl/xl/", "xl/")] ?: continue
            sheets += parseWorksheet(sheetName, sheetXml, shared)
        }

        if (sheets.isEmpty()) {
            sheets += SheetData("Sheet1", emptyList(), 0)
        }
        return LoadedDocument.SheetsDoc(com.btcompany.btdocuments.domain.model.DocFormat.XLSX, sheets)
    }

    private fun parseSharedStrings(xml: ByteArray): List<String> {
        val p = newParser(xml)
        val out = ArrayList<String>(128)
        var buffer: StringBuilder? = null
        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "si" -> buffer = StringBuilder()
                    "t" -> buffer?.append(p.nextText())
                }

                XmlPullParser.END_TAG -> if (p.name == "si") {
                    buffer?.let { out += it.toString() }
                    buffer = null
                }
            }
            p.next()
        }
        return out
    }

    private fun parseWorkbook(xml: ByteArray): List<Pair<String, String>> {
        val p = newParser(xml)
        val out = ArrayList<Pair<String, String>>(4)
        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "sheet") {
                val name = p.getAttributeValue(null, "name") ?: "Sheet"
                val rid = p.getAttributeValue(R_NS, "id") ?: continue
                out += name to rid
            }
            p.next()
        }
        return out
    }

    private fun parseRels(xml: ByteArray): Map<String, String> {
        val p = newParser(xml)
        val out = HashMap<String, String>(8)
        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "Relationship") {
                val id = p.getAttributeValue(null, "Id")
                val target = p.getAttributeValue(null, "Target")
                if (id != null && target != null) out[id] = target
            }
            p.next()
        }
        return out
    }

    private fun parseWorksheet(name: String, xml: ByteArray, shared: List<String>): SheetData {
        val p = newParser(xml)
        val rows = ArrayList<List<String>>(256)
        var row: MutableList<String>? = null
        var cellValue: String? = null
        var cellType: String? = null
        var cellCol = 0
        var inV = false
        var maxCols = 0

        while (p.eventType != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> row = ArrayList(16)

                    "c" -> {
                        cellValue = null
                        cellType = p.getAttributeValue(null, "t")
                        val ref = p.getAttributeValue(null, "r")
                        cellCol = ref?.let(::colIndexFromRef) ?: (row?.size ?: 0)
                    }

                    "v" -> {
                        inV = true
                        cellValue = p.nextText()
                        inV = false
                    }

                    "t" -> {
                        // inline string: <c t="inlineStr"><is><t>…</t></is></c>
                        if (cellType == "inlineStr") cellValue = p.nextText()
                    }
                }

                XmlPullParser.END_TAG -> when (p.name) {
                    "c" -> {
                        val target = row ?: continue
                        val raw = cellValue ?: ""
                        val resolved = when (cellType) {
                            "s" -> shared.getOrNull(raw.toIntOrNull() ?: -1) ?: raw
                            "b" -> if (raw == "1" || raw == "true") "TRUE" else "FALSE"
                            else -> raw
                        }
                        while (target.size < cellCol && target.size < MAX_COLS) target.add("")
                        if (cellCol < MAX_COLS) {
                            if (cellCol < target.size) target[cellCol] = resolved
                            else target.add(resolved)
                        }
                        cellValue = null
                        cellType = null
                    }

                    "row" -> {
                        row?.let {
                            if (rows.size < MAX_ROWS) {
                                rows += it
                                if (it.size > maxCols) maxCols = it.size
                            }
                        }
                        row = null
                    }
                }
            }
            p.next()
        }

        return SheetData(name, rows, maxCols)
    }

    /** "BC12" → column index (0-based). */
    private fun colIndexFromRef(ref: String): Int {
        var col = 0
        for (ch in ref) {
            val c = ch.uppercaseChar()
            if (c in 'A'..'Z') col = col * 26 + (c - 'A' + 1)
            else break
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun newParser(xml: ByteArray): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        setInput(ByteArrayInputStream(xml), null)
    }
}
