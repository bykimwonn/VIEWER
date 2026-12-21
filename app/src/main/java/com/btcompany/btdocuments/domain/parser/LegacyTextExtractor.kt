package com.btcompany.btdocuments.domain.parser

/**
 * Best-effort text recovery for legacy binary formats (DOC / XLS / PPT).
 * Scans for printable ASCII and UTF-16LE runs instead of pulling in a
 * multi-MB OLE/BIFF engine — keeps the APK tiny while still showing content.
 */
object LegacyTextExtractor {

    private const val MIN_UTF16_RUN = 16
    private const val MIN_ASCII_RUN = 24

    fun extract(bytes: ByteArray): String {
        val runs = ArrayList<String>(64)
        val n = bytes.size
        var i = 0

        while (i < n - 1) {
            // UTF-16LE candidate: low byte printable, high byte zero
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt() and 0xFF
            if (hi == 0 && isUtf16Char(lo)) {
                val sb = StringBuilder()
                var j = i
                while (j < n - 1 &&
                    (bytes[j + 1].toInt() and 0xFF) == 0 &&
                    isUtf16Char(bytes[j].toInt() and 0xFF)
                ) {
                    sb.append((bytes[j].toInt() and 0xFF).toChar())
                    j += 2
                }
                if (sb.length >= MIN_UTF16_RUN) {
                    runs += sb.toString()
                    i = j
                    continue
                }
            }

            // Printable ASCII run
            if (isAsciiChar(lo)) {
                val sb = StringBuilder()
                var j = i
                while (j < n && isAsciiChar(bytes[j].toInt() and 0xFF)) {
                    sb.append((bytes[j].toInt() and 0xFF).toChar())
                    j++
                }
                if (sb.length >= MIN_ASCII_RUN) {
                    runs += sb.toString()
                    i = j
                    continue
                }
            }
            i++
        }

        return runs
            .map { it.replace(Regex("[ \\t]+"), " ").trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n\n")
    }

    private fun isUtf16Char(code: Int): Boolean =
        code == 9 || code == 10 || code == 13 ||
            (code >= 32 && code <= 126) ||
            (code >= 0xA0 && code <= 0xD7FF) ||
            (code >= 0xE000 && code <= 0xFFFD)

    private fun isAsciiChar(code: Int): Boolean =
        code == 9 || code == 10 || code == 13 || (code >= 32 && code <= 126)
}
