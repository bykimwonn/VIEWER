package com.btcompany.btdocuments.domain.loader

import android.content.Context
import android.net.Uri
import com.btcompany.btdocuments.domain.model.DocFormat
import com.btcompany.btdocuments.domain.model.LoadedDocument
import com.btcompany.btdocuments.domain.parser.CsvParser
import com.btcompany.btdocuments.domain.parser.DocxParser
import com.btcompany.btdocuments.domain.parser.EpubBook
import com.btcompany.btdocuments.domain.parser.LegacyTextExtractor
import com.btcompany.btdocuments.domain.parser.OdtParser
import com.btcompany.btdocuments.domain.parser.ParsedText
import com.btcompany.btdocuments.domain.parser.PptxParser
import com.btcompany.btdocuments.domain.parser.RtfParser
import com.btcompany.btdocuments.domain.parser.TextBlockBuilder
import com.btcompany.btdocuments.domain.parser.XlsxParser
import com.btcompany.btdocuments.util.StreamUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Routes a document to its lightweight parser. Everything runs on [Dispatchers.IO]
 * so the UI thread never blocks — cold open stays well under a second.
 */
object DocumentLoader {

    suspend fun load(context: Context, uri: Uri, format: DocFormat): LoadedDocument =
        withContext(Dispatchers.IO) {
            when (format) {
                DocFormat.PDF -> LoadedDocument.PdfDoc(uri = uri.toString())

                DocFormat.DOCX -> DocxParser.parse(context, uri).asTextDoc(format)
                DocFormat.ODT -> OdtParser.parse(context, uri).asTextDoc(format)

                DocFormat.RTF -> {
                    val (text, truncated) = StreamUtil.readText(context, uri)
                    ParsedText(TextBlockBuilder.fromPlainText(RtfParser.toPlainText(text)), text)
                        .asTextDoc(format, truncated)
                }

                DocFormat.DOC, DocFormat.PPT -> {
                    val bytes = StreamUtil.readBytesCapped(StreamUtil.openInput(context, uri)).first
                    val text = LegacyTextExtractor.extract(bytes)
                    ParsedText(TextBlockBuilder.fromPlainText(text), text).asTextDoc(format)
                }

                DocFormat.XLSX -> XlsxParser.parse(context, uri)

                DocFormat.XLS -> {
                    val bytes = StreamUtil.readBytesCapped(StreamUtil.openInput(context, uri)).first
                    val text = LegacyTextExtractor.extract(bytes)
                    val rows = text.split('\n').map { line ->
                        line.split('\t').map { it.trim() }
                    }.filter { row -> row.any { it.isNotEmpty() } }
                    LoadedDocument.SheetsDoc(
                        format,
                        listOf(
                            com.btcompany.btdocuments.domain.model.SheetData(
                                "Recovered", rows, rows.maxOfOrNull { it.size } ?: 0
                            )
                        )
                    )
                }

                DocFormat.CSV -> CsvParser.parse(context, uri, format)
                DocFormat.PPTX -> PptxParser.parse(context, uri)

                DocFormat.EPUB -> LoadedDocument.BookDoc(format, EpubBook.open(context, uri))

                DocFormat.TXT -> {
                    val (text, truncated) = StreamUtil.readText(context, uri)
                    ParsedText(TextBlockBuilder.fromPlainText(text), text).asTextDoc(format, truncated)
                }

                DocFormat.MD -> {
                    val (text, truncated) = StreamUtil.readText(context, uri)
                    ParsedText(TextBlockBuilder.fromMarkdown(text), text).asTextDoc(format, truncated)
                }

                DocFormat.JSON, DocFormat.XML -> {
                    val (text, truncated) = StreamUtil.readText(context, uri)
                    ParsedText(TextBlockBuilder.fromCodeFile(text), text).asTextDoc(format, truncated)
                }
            }
        }

    private fun ParsedText.asTextDoc(format: DocFormat, truncated: Boolean = false): LoadedDocument.TextDoc =
        LoadedDocument.TextDoc(format, blocks, plainText, truncated)
}
