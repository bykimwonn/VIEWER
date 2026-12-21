package com.btcompany.btdocuments.domain.parser

import com.btcompany.btdocuments.domain.model.Block
import com.btcompany.btdocuments.domain.model.Span
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream

/**
 * Streams XHTML chapter markup into [Block]s with inline marks, lists,
 * quotes, tables, code and images. Entities common in EPUBs are sanitized
 * first so the XML parser never chokes on `&nbsp;`-style names.
 */
object XhtmlToBlocks {

    private val NAMED_ENTITIES = mapOf(
        "nbsp" to " ", "mdash" to "—", "ndash" to "–", "hellip" to "…",
        "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
        "copy" to "©", "reg" to "®", "trade" to "™", "bull" to "•", "middot" to "·",
        "deg" to "°", "times" to "×", "divide" to "÷", "euro" to "€", "pound" to "£",
        "yen" to "¥", "sect" to "§", "para" to "¶", "dagger" to "†", "laquo" to "«",
        "raquo" to "»", "larr" to "←", "rarr" to "→", "infin" to "∞",
        "shy" to "", "ensp" to " ", "emsp" to " ", "thinsp" to " ",
        "lsqb" to "[", "rsqb" to "]", "lcub" to "{", "rcub" to "}",
        "excl" to "!", "quest" to "?", "period" to ".", "comma" to ",", "colon" to ":",
        "semi" to ";", "sol" to "/", "bsol" to "\\", "num" to "#", "dollar" to "$",
        "percnt" to "%", "ast" to "*", "plus" to "+", "equals" to "=", "tilde" to "~",
    )

    private val XML_ENTITIES = setOf("amp", "lt", "gt", "quot", "apos")

    /** Decode named/numeric entities; keep the five XML-safe ones intact; drop unknown names. */
    fun sanitize(html: String): String {
        val cleaned = html.removePrefix("\uFEFF")
        return ENTITY_REGEX.replace(cleaned) { m ->
            val name = m.groupValues[1]
            when {
                name in XML_ENTITIES -> m.value
                name.startsWith("#x") || name.startsWith("#X") -> codePointString(name.drop(2).toIntOrNull(16))
                name.startsWith("#") -> codePointString(name.drop(1).toIntOrNull())
                else -> NAMED_ENTITIES[name] ?: NAMED_ENTITIES[name.lowercase()] ?: ""
            }
        }
    }

    private val ENTITY_REGEX = Regex("""&(#\d+|#x[0-9a-fA-F]+|[a-zA-Z][a-zA-Z0-9]*);""")

    private fun codePointString(cp: Int?): String = when {
        cp == null -> ""
        cp in 1..0x10FFFF -> String(Character.toChars(cp))
        else -> ""
    }

    fun parse(input: ByteArray, baseDir: String): List<Block> {
        val html = sanitize(String(input, Charsets.UTF_8))
        val p = runCatching { newParser(html) }.getOrNull() ?: return fallbackBlocks(html)
        val blocks = ArrayList<Block>(128)

        // inline segment state — flags snapshot exactly what is current when a segment closes
        var segBuf = StringBuilder(64)
        var spans = ArrayList<Span>(4)
        var bold = 0
        var italic = 0
        var underline = 0
        var codeMark = 0

        var runOpen = false
        var headingLevel = 0
        val listStack = ArrayDeque<Char>()
        val listCounters = ArrayDeque<Int>()
        var quoteDepth = 0
        var preBuf: StringBuilder? = null
        var cellText: StringBuilder? = null
        var rowCells: MutableList<String>? = null
        var tableRows: MutableList<MutableList<String>>? = null

        fun closeSegment() {
            if (segBuf.isEmpty()) return
            spans += Span(
                segBuf.toString(),
                bold = bold > 0,
                italic = italic > 0,
                underline = underline > 0,
                code = codeMark > 0,
            )
            segBuf = StringBuilder(64)
        }

        fun flushParagraph() {
            closeSegment()
            val text = spans.joinToString("") { it.text }
            val localSpans = spans
            spans = ArrayList(4)
            val target = cellText
            when {
                target != null -> {
                    if (target.isNotEmpty()) target.append('\n')
                    target.append(text)
                }

                preBuf != null -> Unit

                headingLevel in 1..6 -> blocks += Block.Heading(headingLevel, text)

                listStack.isNotEmpty() && text.isNotBlank() -> {
                    val level = (listStack.size - 1).coerceIn(0, 3)
                    if (listStack.last() == 'o') {
                        blocks += Block.Numbered(localSpans, listCounters.lastOrNull() ?: 1, level)
                    } else {
                        blocks += Block.Bullet(localSpans, level)
                    }
                }

                quoteDepth > 0 && text.isNotBlank() -> blocks += Block.Quote(localSpans)

                text.isBlank() && listStack.isEmpty() && quoteDepth == 0 ->
                    if (localSpans.any { it.text.isNotBlank() }) blocks += Block.Paragraph(localSpans)

                else -> blocks += Block.Paragraph(localSpans)
            }
            runOpen = false
            headingLevel = 0
        }

        try {
            while (p.eventType != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG -> when (val name = p.name) {
                        "h1", "h2", "h3", "h4", "h5", "h6" -> {
                            flushParagraph()
                            headingLevel = name.last().digitToInt()
                            runOpen = true
                        }

                        "p" -> {
                            if (runOpen) flushParagraph()
                            runOpen = true
                        }

                        "br" -> segBuf.append('\n')
                        "hr" -> blocks += Block.Divider

                        "strong", "b" -> { closeSegment(); bold++ }
                        "em", "i", "cite", "var" -> { closeSegment(); italic++ }
                        "u", "ins" -> { closeSegment(); underline++ }
                        "code", "tt", "kbd", "samp" -> { closeSegment(); codeMark++ }

                        "ul" -> { listStack.addLast('u'); listCounters.addLast(0) }
                        "ol" -> { listStack.addLast('o'); listCounters.addLast(0) }
                        "li" -> {
                            runOpen = true
                            if (listStack.isNotEmpty() && listStack.last() == 'o') {
                                listCounters[listCounters.size - 1] = (listCounters.lastOrNull() ?: 0) + 1
                            }
                        }

                        "blockquote" -> quoteDepth++

                        "pre" -> preBuf = StringBuilder()

                        "table" -> {
                            tableRows = ArrayList()
                            rowCells = null
                            cellText = null
                        }

                        "tr" -> rowCells = ArrayList()
                        "td", "th" -> {
                            cellText = StringBuilder()
                            runOpen = true
                        }

                        "img" -> {
                            val src = p.getAttributeValue(null, "src")
                            val alt = p.getAttributeValue(null, "alt") ?: ""
                            val resolved = src?.let { resolveEntry(it, baseDir) }
                            if (resolved != null) blocks += Block.ImageBlock(resolved, alt)
                        }
                    }

                    XmlPullParser.END_TAG -> when (p.name) {
                        "h1", "h2", "h3", "h4", "h5", "h6", "p" -> flushParagraph()

                        "li" -> if (runOpen) flushParagraph()

                        "strong", "b" -> { closeSegment(); bold = (bold - 1).coerceAtLeast(0) }
                        "em", "i", "cite", "var" -> { closeSegment(); italic = (italic - 1).coerceAtLeast(0) }
                        "u", "ins" -> { closeSegment(); underline = (underline - 1).coerceAtLeast(0) }
                        "code", "tt", "kbd", "samp" -> { closeSegment(); codeMark = (codeMark - 1).coerceAtLeast(0) }

                        "ul", "ol" -> {
                            if (listStack.isNotEmpty()) listStack.removeLast()
                            if (listCounters.isNotEmpty()) listCounters.removeLast()
                        }

                        "blockquote" -> quoteDepth = (quoteDepth - 1).coerceAtLeast(0)

                        "pre" -> {
                            preBuf?.let { blocks += Block.Code(it.toString().trimEnd()) }
                            preBuf = null
                        }

                        "td", "th" -> {
                            if (runOpen) flushParagraph()
                            rowCells?.add(cellText?.toString() ?: "")
                            cellText = null
                        }

                        "tr" -> {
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

                    XmlPullParser.TEXT -> {
                        val text = p.text
                        when {
                            preBuf != null -> preBuf!!.append(text)
                            runOpen -> segBuf.append(text)
                            cellText != null -> cellText!!.append(text)
                        }
                    }
                }
                p.next()
            }
        } catch (_: Exception) {
            return fallbackBlocks(html)
        }

        if (runOpen || segBuf.isNotEmpty() || spans.isNotEmpty()) flushParagraph()
        return blocks
    }

    /** Last-resort renderer: strip tags and build paragraphs. */
    private fun fallbackBlocks(html: String): List<Block> {
        val text = html
            .replace(Regex("""<(script|style)[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</(p|div|h[1-6]|li|tr|blockquote|table)>""", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace("&nbsp;", " ")
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
        return TextBlockBuilder.fromPlainText(text.trim())
    }

    /** Resolves an image src against the chapter's directory inside the zip. */
    fun resolveEntry(src: String, baseDir: String): String? {
        val clean = src.substringBefore('#').substringBefore('?')
        if (clean.isEmpty()) return null
        if (clean.startsWith("http://") || clean.startsWith("https://") || clean.startsWith("data:")) return null
        val combined = if (clean.startsWith("/")) clean.removePrefix("/") else baseDir + clean
        val stack = ArrayList<String>(combined.split('/').size)
        for (part in combined.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                else -> stack.add(part)
            }
        }
        return stack.joinToString("/")
    }

    fun dirOf(entryPath: String): String = entryPath.substringBeforeLast('/', "")

    private fun newParser(html: String): XmlPullParser = android.util.Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        setInput(ByteArrayInputStream(html.toByteArray(Charsets.UTF_8)), null)
    }
}
