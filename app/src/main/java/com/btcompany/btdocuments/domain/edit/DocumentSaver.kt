package com.btcompany.btdocuments.domain.edit

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Lightweight write-back for Edit Mode.
 * - Plain-text family: direct truncating write through the SAF stream.
 * - DOCX: rewrites only the text of body paragraphs inside word/document.xml,
 *   rebuilding the zip entry-by-entry so styles, numbering and media survive.
 *   (Intra-paragraph run formatting collapses to the paragraph's first run —
 *   an intentional trade for keeping the engine dependency-free.)
 */
object DocumentSaver {

    suspend fun saveText(context: Context, uri: Uri, newText: String): Unit =
        withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: throw IllegalStateException("Cannot write to $uri")
            stream.use { it.write(newText.toByteArray(Charsets.UTF_8)) }
        }

    suspend fun saveDocx(context: Context, uri: Uri, editedText: String): Unit =
        withContext(Dispatchers.IO) {
            val tmp = File(context.cacheDir, "bt_docx_save_${System.currentTimeMillis()}.tmp")
            try {
                var replaced = false
                ZipInputStream(context.contentResolver.openInputStream(uri) ?: error("Cannot read $uri"))
                    .use { zip ->
                        ZipOutputStream(FileOutputStream(tmp)).use { out ->
                            while (true) {
                                val entry = zip.nextEntry ?: break
                                val name = entry.name
                                if (name.endsWith("/")) {
                                    out.putNextEntry(ZipEntry(name))
                                    out.closeEntry()
                                    zip.closeEntry()
                                    continue
                                }
                                out.putNextEntry(ZipEntry(name))
                                if (name == "word/document.xml") {
                                    val xml = zip.readAllToString()
                                    out.write(rewriteDocumentXml(xml, editedText).toByteArray(Charsets.UTF_8))
                                    replaced = true
                                } else {
                                    zip.copyTo(out, bufferSize = 64 * 1024)
                                }
                                out.closeEntry()
                            }
                        }
                    }
                if (!replaced) throw IllegalStateException("word/document.xml not found — not a DOCX?")

                val dest = context.contentResolver.openOutputStream(uri, "wt")
                    ?: throw IllegalStateException("Cannot write to $uri")
                dest.use { out -> FileInputStream(tmp).use { it.copyTo(out, 64 * 1024) } }
            } finally {
                tmp.delete()
            }
        }

    private fun java.util.zip.ZipInputStream.readAllToString(): String {
        val bytes = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            bytes.write(buf, 0, n)
        }
        return bytes.toString("UTF-8")
    }

    // ------------------------------------------------------------------ DOCX XML

    private val PARAGRAPH_OR_TABLE = Regex(
        """<w:tbl[ >]|</w:tbl>|<w:p(?:\s[^>]*)?(?:/>|>.*?</w:p>)""",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )
    private val TEXT_RUN = Regex("""<w:t(?:\s[^>]*)?>(.*?)</w:t>""", setOf(RegexOption.DOT_MATCHES_ALL))

    /**
     * Replaces the text of each body (non-table) paragraph with one line of [editedText].
     * Extra lines are appended to the last paragraph with <w:br/>; missing lines clear
     * the remaining paragraphs.
     */
    internal fun rewriteDocumentXml(xml: String, editedText: String): String {
        val lines = editedText.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val sb = StringBuilder(xml.length + 64)
        var cursor = 0
        var lineIndex = 0
        var tableDepth = 0
        var lastBodyParagraphRange: IntRange? = null

        for (match in PARAGRAPH_OR_TABLE.findAll(xml)) {
            sb.append(xml, cursor, match.range.first)
            val token = match.value
            when {
                token.startsWith("<w:tbl") -> {
                    tableDepth++
                    sb.append(token)
                }

                token.startsWith("</w:tbl") -> {
                    tableDepth = (tableDepth - 1).coerceAtLeast(0)
                    sb.append(token)
                }

                tableDepth == 0 -> {
                    val line = lines.getOrNull(lineIndex) ?: ""
                    sb.append(rewriteParagraph(token, line))
                    lastBodyParagraphRange = match.range
                    lineIndex++
                }

                else -> sb.append(token)
            }
            cursor = match.range.last + 1
        }
        sb.append(xml, cursor, xml.length)

        // Extra lines beyond the paragraph count: append to the final body paragraph.
        if (lineIndex < lines.size && lastBodyParagraphRange != null) {
            // Re-run on the rebuilt string (offsets changed) for the last paragraph only:
            val extras = lines.subList(lineIndex, lines.size)
            val result = sb.toString()
            val rebuilt = PARAGRAPH_OR_TABLE.findAll(result)
                .filter { !it.value.startsWith("<w:tbl") && !it.value.startsWith("</w:tbl") }
                .lastOrNull()
                ?: return result
            val lastPara = rebuilt.value
            val withExtras = StringBuilder(lastPara)
            val insertAt = lastPara.lastIndexOf("</w:p>")
            if (insertAt >= 0) {
                val extraRuns = buildString {
                    for (extra in extras) {
                        if (extra.isEmpty()) continue
                        append("<w:r><w:br/></w:r>")
                        append("<w:r><w:t xml:space=\"preserve\">")
                        append(escapeXml(extra))
                        append("</w:t></w:r>")
                    }
                }
                withExtras.insert(insertAt, extraRuns)
            }
            return result.replaceRange(rebuilt.range, withExtras.toString())
        }
        return sb.toString()
    }

    private fun rewriteParagraph(para: String, newText: String): String {
        val matches = TEXT_RUN.findAll(para).toList()
        if (matches.isEmpty()) {
            return if (newText.isEmpty()) {
                para
            } else if (para.endsWith("</w:p>")) {
                para.dropLast("</w:p>".length) +
                    "<w:r><w:t xml:space=\"preserve\">${escapeXml(newText)}</w:t></w:r></w:p>"
            } else {
                para
            }
        }
        val sb = StringBuilder(para.length + 16)
        var cursor = 0
        matches.forEachIndexed { index, m ->
            sb.append(para, cursor, m.range.first)
            val replacement = if (index == 0) {
                "<w:t xml:space=\"preserve\">${escapeXml(newText)}</w:t>"
            } else {
                "<w:t xml:space=\"preserve\"></w:t>"
            }
            sb.append(replacement)
            cursor = m.range.last + 1
        }
        sb.append(para, cursor, para.length)
        return sb.toString()
    }

    private fun escapeXml(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }
}
