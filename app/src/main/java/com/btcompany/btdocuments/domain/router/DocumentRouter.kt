package com.btcompany.btdocuments.domain.router

import android.content.Context
import android.net.Uri
import com.btcompany.btdocuments.domain.model.DocFormat
import com.btcompany.btdocuments.util.TitleResolver

/**
 * The lightweight file router: maps any incoming document (extension or MIME type)
 * to a [DocFormat] and hands it to the matching fast parser — no heavy office engines.
 */
object DocumentRouter {

    fun formatOf(name: String?, mime: String?): DocFormat? {
        val ext = name?.substringAfterLast('.', "")?.trim()
        if (!ext.isNullOrEmpty()) {
            DocFormat.fromExtension(ext)?.let { return it }
        }
        if (!mime.isNullOrBlank()) {
            DocFormat.fromMimeType(mime)?.let { return it }
        }
        // Last resort: some providers report "application/octet-stream" for known text.
        if (mime == "application/octet-stream" && !ext.isNullOrEmpty()) {
            DocFormat.fromExtension(ext)?.let { return it }
        }
        return null
    }

    fun formatOf(context: Context, uri: Uri, mime: String?): DocFormat? {
        val name = TitleResolver.displayName(context, uri)
        return formatOf(name, mime)
    }

    /** MIME type used when answering ACTION_VIEW queries. */
    fun mimeFor(format: DocFormat): String = when (format) {
        DocFormat.PDF -> "application/pdf"
        DocFormat.DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        DocFormat.DOC -> "application/msword"
        DocFormat.ODT -> "application/vnd.oasis.opendocument.text"
        DocFormat.RTF -> "text/rtf"
        DocFormat.XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        DocFormat.XLS -> "application/vnd.ms-excel"
        DocFormat.CSV -> "text/csv"
        DocFormat.PPTX -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        DocFormat.PPT -> "application/vnd.ms-powerpoint"
        DocFormat.EPUB -> "application/epub+zip"
        DocFormat.MD -> "text/markdown"
        DocFormat.JSON -> "application/json"
        DocFormat.XML -> "application/xml"
        DocFormat.TXT -> "text/plain"
    }
}
