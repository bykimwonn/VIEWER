package com.btcompany.btdocuments.domain.parser

import android.content.Context
import android.net.Uri
import com.btcompany.btdocuments.domain.model.DocFormat
import com.btcompany.btdocuments.domain.model.LoadedDocument
import com.btcompany.btdocuments.domain.model.SheetData
import com.btcompany.btdocuments.util.StreamUtil

/** Streaming CSV/TSV parser with quote handling and delimiter auto-detection. */
object CsvParser {

    private const val MAX_ROWS = 20_000
    private const val MAX_COLS = 80
    private const val MAX_BYTES = 8L * 1024 * 1024

    fun parse(context: Context, uri: Uri, format: DocFormat = DocFormat.CSV): LoadedDocument.SheetsDoc {
        val (text, _) = StreamUtil.readText(context, uri, cap = MAX_BYTES)
        val delimiter = detectDelimiter(text)
        val rows = parseRows(text, delimiter)
        val maxCols = rows.maxOfOrNull { it.size } ?: 0
        val sheetName = if (delimiter == '\t') "TSV" else "CSV"
        return LoadedDocument.SheetsDoc(format, listOf(SheetData(sheetName, rows, maxCols)))
    }

    internal fun detectDelimiter(text: String): Char {
        val sample = text.lineSequence().take(20).joinToString("\n")
        val counts = listOf(',', '\t', ';', '|').associateWith { ch -> sample.count { it == ch } }
        return counts.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key ?: ','
    }

    internal fun parseRows(text: String, delimiter: Char): List<List<String>> {
        val rows = ArrayList<List<String>>(512)
        var row = ArrayList<String>(16)
        val field = StringBuilder(64)
        var inQuotes = false
        var i = 0
        val n = text.length

        fun endField() {
            row.add(field.toString())
            field.setLength(0)
        }

        fun endRow() {
            endField()
            if (rows.size < MAX_ROWS) rows.add(row)
            row = ArrayList(16)
        }

        while (i < n && rows.size < MAX_ROWS) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < n && text[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else inQuotes = false
                    } else field.append(c)
                }

                c == '"' -> inQuotes = true
                c == delimiter -> endField()
                c == '\n' -> endRow()
                c == '\r' -> Unit // handled by following \n (or EOF flush)
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}
