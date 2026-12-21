package com.btcompany.btdocuments.domain.parser

import com.btcompany.btdocuments.domain.model.Block
import com.btcompany.btdocuments.domain.model.Span

/**
 * Turns plain text / Markdown / code-ish text into renderable [Block]s.
 * Line-based and allocation-light so multi-MB files stay smooth on low-RAM devices.
 */
object TextBlockBuilder {

    private val BULLET_PREFIX = Regex("""^\s*[-*+•]\s+""")
    private val NUMBER_PREFIX = Regex("""^\s*(\d+)[.)]\s+""")
    private val HEADING_PREFIX = Regex("""^(#{1,6})\s+(.*)$""")
    private val HR_PREFIX = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
    private val QUOTE_PREFIX = Regex("""^\s*>\s?(.*)$""")

    private val INLINE = Regex(
        """\*\*(.+?)\*\*|\*(.+?)\*|__(.+?)__|_(.+?)_|`([^`]+)`|\[([^\]]+)\]\([^)]*\)"""
    )

    /** TXT-style prose: blank lines split paragraphs, single newlines reflow with a space. */
    fun fromPlainText(raw: String): List<Block> {
        val text = normalize(raw)
        if (text.isBlank()) return listOf(Block.Paragraph(""))
        val blocks = ArrayList<Block>(64)
        for (chunk in text.split(Regex("\n{2,}"))) {
            val para = chunk.trim()
            if (para.isEmpty()) continue
            val lines = para.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            when {
                lines.all { BULLET_PREFIX.containsMatchIn(it) } ->
                    lines.forEach { blocks += Block.Bullet(BULLET_PREFIX.replace(it, "")) }
                lines.isNotEmpty() && lines.all { NUMBER_PREFIX.containsMatchIn(it) } ->
                    lines.forEachIndexed { i, l ->
                        val n = NUMBER_PREFIX.find(l)?.groupValues?.get(1)?.toIntOrNull() ?: (i + 1)
                        blocks += Block.Numbered(NUMBER_PREFIX.replace(l, ""), n)
                    }
                else -> blocks += Block.Paragraph(lines.joinToString(" "))
            }
        }
        return blocks.ifEmpty { listOf(Block.Paragraph("")) }
    }

    /** Markdown with headings, emphasis, lists, quotes, rules, fenced code and tables. */
    fun fromMarkdown(raw: String): List<Block> {
        val text = normalize(raw)
        val blocks = ArrayList<Block>(128)
        val lines = text.split('\n')
        var i = 0
        val paragraphBuf = StringBuilder()

        fun flushParagraph() {
            if (paragraphBuf.isNotEmpty()) {
                blocks += Block.Paragraph(mdSpans(paragraphBuf.toString().trim()))
                paragraphBuf.setLength(0)
            }
        }

        while (i < lines.size) {
            val line = lines[i]

            // Fenced code block
            if (line.trimStart().startsWith("```")) {
                flushParagraph()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(lines[i])
                    i++
                }
                i++ // closing fence (or EOF)
                blocks += Block.Code(code.toString())
                continue
            }

            if (line.isBlank()) {
                flushParagraph()
                i++
                continue
            }

            val heading = HEADING_PREFIX.find(line)
            val quote = QUOTE_PREFIX.find(line)
            val number = NUMBER_PREFIX.find(line)
            val isTable = line.trimStart().startsWith("|") && i + 1 < lines.size &&
                Regex("""^\s*\|?[\s:|-]+\|[\s:|-]*$""").matches(lines[i + 1])

            when {
                HR_PREFIX.matches(line) -> {
                    flushParagraph()
                    blocks += Block.Divider
                    i++
                }

                heading != null -> {
                    flushParagraph()
                    blocks += Block.Heading(heading.groupValues[1].length, heading.groupValues[2].trim())
                    i++
                }

                quote != null -> {
                    flushParagraph()
                    blocks += Block.Quote(quote.groupValues[1].trim())
                    i++
                }

                BULLET_PREFIX.containsMatchIn(line) -> {
                    flushParagraph()
                    val indent = line.indexOfFirst { !it.isWhitespace() }
                    val level = line.take(indent).count { it == ' ' } / 2
                    blocks += Block.Bullet(mdSpans(BULLET_PREFIX.replace(line.trim(), "")), level.coerceAtMost(3))
                    i++
                }

                number != null -> {
                    flushParagraph()
                    blocks += Block.Numbered(
                        mdSpans(NUMBER_PREFIX.replace(line.trim(), "")),
                        number.groupValues[1].toIntOrNull() ?: 1,
                    )
                    i++
                }

                isTable -> {
                    flushParagraph()
                    val header = splitRow(line)
                    val rows = ArrayList<List<String>>()
                    i += 2
                    while (i < lines.size && lines[i].trimStart().startsWith("|")) {
                        rows += splitRow(lines[i])
                        i++
                    }
                    blocks += Block.TableBlock(header, rows)
                }

                else -> {
                    // Plain line joins the current paragraph (soft wrap reflow)
                    if (paragraphBuf.isNotEmpty()) paragraphBuf.append(' ')
                    paragraphBuf.append(line.trim())
                    i++
                }
            }
        }
        flushParagraph()
        return blocks.ifEmpty { listOf(Block.Paragraph("")) }
    }

    /** JSON / XML: chunked into code blocks so long files stay searchable and lazy-loadable. */
    fun fromCodeFile(raw: String, linesPerChunk: Int = 40): List<Block> {
        val text = normalize(raw)
        if (text.isBlank()) return listOf(Block.Code(""))
        val lines = text.split('\n')
        val blocks = ArrayList<Block>((lines.size / linesPerChunk) + 1)
        var i = 0
        while (i < lines.size) {
            val end = (i + linesPerChunk).coerceAtMost(lines.size)
            blocks += Block.Code(lines.subList(i, end).joinToString("\n"))
            i = end
        }
        return blocks
    }

    private fun splitRow(line: String): List<String> =
        line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

    /** Inline emphasis: **bold**, *italic*, __bold__, _italic_, `code`, [label](url). */
    fun mdSpans(text: String): List<Span> {
        if (text.isEmpty()) return listOf(Span(""))
        val out = ArrayList<Span>(4)
        var last = 0
        for (m in INLINE.findAll(text)) {
            if (m.range.first > last) out += Span(text.substring(last, m.range.first))
            val g = m.groups
            val span = when {
                g[1] != null -> Span(g[1]!!.value, bold = true)
                g[2] != null -> Span(g[2]!!.value, italic = true)
                g[3] != null -> Span(g[3]!!.value, bold = true)
                g[4] != null -> Span(g[4]!!.value, italic = true)
                g[5] != null -> Span(g[5]!!.value, code = true)
                g[6] != null -> Span(g[6]!!.value)
                else -> Span(m.value)
            }
            out += span
            last = m.range.last + 1
        }
        if (last < text.length) out += Span(text.substring(last))
        return out.ifEmpty { listOf(Span(text)) }
    }

    private fun normalize(raw: String): String =
        raw.replace("\r\n", "\n").replace('\r', '\n').replace('\u0000', ' ')
}
