package com.btcompany.btdocuments.domain.parser

/**
 * Minimal RTF → plain text converter.
 * Skips destination groups (fonttbl, colortbl, stylesheet, pictures…), decodes
 * control words, hex escapes `\'hh` and unicode `\uN` — enough to read .rtf
 * documents without bundling a heavy rich-text engine.
 */
object RtfParser {

    private val SKIPPABLE_DESTINATIONS = setOf(
        "fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "header", "footer",
        "generator", "listtable", "listoverridetable", "themedata", "colorschememapping",
        "datastore", "xmlnstbl", "latentstyles", "formatschema", "fldinst", "fldrslt",
        "transaction", "revtbl", "rsidtbl", "nonshppict", "shppict"
    )

    fun toPlainText(rtf: String): String {
        val sb = StringBuilder(rtf.length)
        // Brace depth at which each skippable group opened; empty = rendering text.
        val skipStack = ArrayDeque<Int>()
        var depth = 0
        var skipHexFallback = false
        var i = 0
        val n = rtf.length

        fun rendering(): Boolean = skipStack.isEmpty()

        while (i < n) {
            val c = rtf[i]
            when (c) {
                '{' -> {
                    // Peek for a skippable destination: {\fonttbl … or {\*\generator …
                    var j = i + 1
                    var starred = false
                    var word: String? = null
                    if (j < n && rtf[j] == '\\') {
                        j++
                        if (j < n && rtf[j] == '*') { starred = true; j++ }
                        val wordStart = j
                        while (j < n && rtf[j].isLetter()) j++
                        if (j > wordStart) word = rtf.substring(wordStart, j).lowercase()
                    }
                    depth++
                    if (skipStack.isEmpty() && (starred || (word != null && word in SKIPPABLE_DESTINATIONS))) {
                        skipStack.addLast(depth)
                    }
                    i++
                }

                '}' -> {
                    if (skipStack.isNotEmpty() && depth == skipStack.last()) skipStack.removeLast()
                    depth = (depth - 1).coerceAtLeast(0)
                    i++
                }

                '\\' -> {
                    i++
                    if (i >= n) break
                    val next = rtf[i]
                    when {
                        next == '\\' || next == '{' || next == '}' -> {
                            if (rendering()) sb.append(next)
                            i++
                            skipHexFallback = false
                        }

                        next == '\'' -> {
                            if (i + 2 < n) {
                                if (rendering() && !skipHexFallback) {
                                    rtf.substring(i + 1, i + 3).toIntOrNull(16)?.let { b ->
                                        sb.append(String(byteArrayOf(b.toByte()), Charsets.ISO_8859_1))
                                    }
                                }
                                i += 3
                                skipHexFallback = false
                            } else i = n
                        }

                        next == '\n' || next == '\r' -> i++ // source line break after control symbol

                        next.isLetter() -> {
                            val wordStart = i
                            while (i < n && rtf[i].isLetter()) i++
                            val word = rtf.substring(wordStart, i).lowercase()
                            var negative = false
                            if (i < n && rtf[i] == '-') { negative = true; i++ }
                            val numStart = i
                            while (i < n && rtf[i].isDigit()) i++
                            val param = rtf.substring(numStart, i).toIntOrNull() ?: 0
                            if (i < n && rtf[i] == ' ') i++ // optional delimiter space

                            when {
                                word == "bin" -> i += param.coerceAtLeast(0) // skip raw binary payload
                                word == "u" -> {
                                    if (rendering()) {
                                        val code = if (negative) param - 65536 else param
                                        if (code in 0..0x10FFFF) sb.append(code.toChar())
                                    }
                                    skipHexFallback = rendering()
                                }

                                rendering() -> when (word) {
                                    "par", "line", "sect", "page", "pard" ->
                                        if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                                    "tab" -> sb.append('\t')
                                    "emdash" -> sb.append('—')
                                    "endash" -> sb.append('–')
                                    "lquote" -> sb.append('‘')
                                    "rquote" -> sb.append('’')
                                    "ldquote" -> sb.append('“')
                                    "rdquote" -> sb.append('”')
                                    "bullet" -> sb.append('•')
                                    "linebreak", "softline" -> sb.append('\n')
                                    "cell" -> sb.append('\t')
                                    "row" -> sb.append('\n')
                                    else -> Unit // unknown control words are dropped
                                }
                            }
                            if (word != "u") skipHexFallback = false
                        }

                        else -> i++ // control symbol (\~ \_ …) — dropped
                    }
                }

                else -> {
                    if (rendering()) {
                        if (skipHexFallback) {
                            if (c != '\n' && c != '\r') skipHexFallback = false
                        } else {
                            sb.append(c)
                        }
                    }
                    i++
                }
            }
        }
        return sb.toString()
    }
}
