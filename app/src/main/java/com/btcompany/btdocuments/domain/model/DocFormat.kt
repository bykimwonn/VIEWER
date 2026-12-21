package com.btcompany.btdocuments.domain.model

/**
 * Every format BT Documents can open, with lightweight-parser metadata.
 * `editable` marks formats whose content can be written back safely in Edit Mode
 * (plain-text family + DOCX paragraph rewrite). Everything else stays view-only.
 */
enum class DocFormat(
    val id: String,
    val label: String,
    val extensions: Set<String>,
    val mimeTypes: Set<String>,
    val group: FileGroup,
    val editable: Boolean,
) {
    PDF("pdf", "PDF", setOf("pdf"), setOf("application/pdf"), FileGroup.PDF, editable = false),
    DOCX(
        "docx", "DOCX",
        setOf("docx"),
        setOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        FileGroup.WORD, editable = true
    ),
    DOC("doc", "DOC", setOf("doc"), setOf("application/msword"), FileGroup.WORD, editable = false),
    ODT(
        "odt", "ODT",
        setOf("odt"),
        setOf("application/vnd.oasis.opendocument.text", "application/x-vnd.oasis.opendocument.text"),
        FileGroup.WORD, editable = false
    ),
    RTF("rtf", "RTF", setOf("rtf"), setOf("text/rtf", "application/rtf"), FileGroup.WORD, editable = false),
    XLSX(
        "xlsx", "XLSX",
        setOf("xlsx"),
        setOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
        FileGroup.SHEETS, editable = false
    ),
    XLS("xls", "XLS", setOf("xls"), setOf("application/vnd.ms-excel"), FileGroup.SHEETS, editable = false),
    CSV(
        "csv", "CSV",
        setOf("csv", "tsv"),
        setOf("text/csv", "text/comma-separated-values", "application/csv"),
        FileGroup.SHEETS, editable = true
    ),
    PPTX(
        "pptx", "PPTX",
        setOf("pptx"),
        setOf("application/vnd.openxmlformats-officedocument.presentationml.presentation"),
        FileGroup.SLIDES, editable = false
    ),
    PPT("ppt", "PPT", setOf("ppt"), setOf("application/vnd.ms-powerpoint"), FileGroup.SLIDES, editable = false),
    EPUB("epub", "EPUB", setOf("epub"), setOf("application/epub+zip"), FileGroup.BOOKS, editable = false),
    TXT(
        "txt", "TXT",
        setOf("txt", "text", "log", "ini", "cfg", "conf", "srt", "ass"),
        setOf("text/plain"),
        FileGroup.BOOKS, editable = true
    ),
    MD(
        "md", "Markdown",
        setOf("md", "markdown", "mdown"),
        setOf("text/markdown", "text/x-markdown"),
        FileGroup.BOOKS, editable = true
    ),
    JSON("json", "JSON", setOf("json"), setOf("application/json", "text/json"), FileGroup.BOOKS, editable = true),
    XML(
        "xml", "XML",
        setOf("xml", "xhtml", "html", "htm", "svg"),
        setOf("text/xml", "application/xml", "text/html", "application/xhtml+xml"),
        FileGroup.BOOKS, editable = true
    ),
    ;

    companion object {
        fun fromExtension(ext: String): DocFormat? =
            entries.firstOrNull { ext.lowercase() in it.extensions }

        fun fromMimeType(mime: String): DocFormat? {
            val normalized = mime.substringBefore(';').trim().lowercase()
            if (normalized == "*/*") return null
            return entries.firstOrNull { normalized in it.mimeTypes }
        }

        fun fromId(id: String?): DocFormat? = entries.firstOrNull { it.id == id }
    }
}

/** Home-screen format filter chips. */
enum class FileGroup(val id: String, val label: String) {
    ALL("all", "All"),
    PDF("pdf", "PDF"),
    WORD("word", "Word"),
    SHEETS("sheets", "Sheets"),
    SLIDES("slides", "Slides"),
    BOOKS("books", "Books"),
    ;

    fun matches(format: DocFormat): Boolean = when (this) {
        ALL -> true
        else -> format.group == this
    }
}
