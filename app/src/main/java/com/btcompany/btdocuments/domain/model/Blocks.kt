package com.btcompany.btdocuments.domain.model

/**
 * Lightweight, renderer-agnostic document content model.
 * Parsers stream zip/XML/text data into these blocks; the Compose UI renders them.
 * Nothing here holds bitmaps or byte arrays except [ImageBlock.src] (a lazy zip entry path).
 */

data class Span(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
)

sealed class Block {
    data class Heading(val level: Int, val text: String) : Block()

    data class Paragraph(val spans: List<Span>) : Block() {
        constructor(text: String) : this(listOf(Span(text)))
        val text: String get() = spans.joinToString("") { it.text }
    }

    data class Bullet(val spans: List<Span>, val level: Int = 0) : Block() {
        constructor(text: String, level: Int = 0) : this(listOf(Span(text)), level)
    }

    data class Numbered(val spans: List<Span>, val number: Int, val level: Int = 0) : Block() {
        constructor(text: String, number: Int, level: Int = 0) : this(listOf(Span(text)), number, level)
    }

    data class Quote(val spans: List<Span>) : Block() {
        constructor(text: String) : this(listOf(Span(text)))
    }

    data class Code(val text: String) : Block()

    data object Divider : Block()

    data class Spacer(val heightDp: Float = 10f) : Block()

    data class TableBlock(
        val headers: List<String>,
        val rows: List<List<String>>,
    ) : Block()

    data class ImageBlock(val src: String, val alt: String = "") : Block()
}

/** A spreadsheet tab. Rows are pre-flattened to display strings for the virtualized grid. */
data class SheetData(
    val name: String,
    val rows: List<List<String>>,
    val columnCount: Int,
)

/** One slide: outline/text blocks plus embedded image entry names (resolved lazily from the zip). */
data class SlideData(
    val index: Int,
    val blocks: List<Block>,
    val imageEntries: List<String>,
)

/** EPUB spine item. */
data class ChapterRef(val title: String, val href: String)

/**
 * Result of the lightweight file router + parser pipeline.
 * PDF is not pre-parsed here: [PdfDoc] only carries the source and is opened
 * lazily by the viewer with [android.graphics.pdf.PdfRenderer].
 */
sealed class LoadedDocument {
    abstract val format: DocFormat

    data class TextDoc(
        override val format: DocFormat,
        val blocks: List<Block>,
        val plainText: String,
        val truncated: Boolean = false,
    ) : LoadedDocument()

    data class PdfDoc(
        override val format: DocFormat = DocFormat.PDF,
        val uri: String,
    ) : LoadedDocument()

    data class SheetsDoc(
        override val format: DocFormat,
        val sheets: List<SheetData>,
    ) : LoadedDocument()

    data class SlidesDoc(
        override val format: DocFormat,
        val slides: List<SlideData>,
    ) : LoadedDocument()

    data class BookDoc(
        override val format: DocFormat,
        val book: BookSource,
    ) : LoadedDocument()
}

/**
 * Abstraction over a chaptered book (EPUB today). Keeps the UI independent of
 * the zip/XML details and lets chapters stream in one at a time.
 */
interface BookSource {
    val chapters: List<ChapterRef>
    suspend fun loadChapter(index: Int): List<Block>
    suspend fun search(query: String, limit: Int = 200): List<SearchHit>
}

data class SearchHit(val chapterIndex: Int, val blockIndex: Int, val snippet: String)
