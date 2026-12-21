package com.btcompany.btdocuments.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

/** Streaming helpers — all callers run on Dispatchers.IO. */
object StreamUtil {

    /** Text files bigger than this are truncated (keeps memory bounded on low-RAM phones). */
    const val MAX_TEXT_BYTES = 12L * 1024 * 1024

    fun openInput(context: Context, uri: Uri): InputStream {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open $uri")
        return stream
    }

    /** Reads up to [cap] bytes; returns bytes + whether the stream was truncated. */
    fun readBytesCapped(stream: InputStream, cap: Long = MAX_TEXT_BYTES): Pair<ByteArray, Boolean> {
        stream.use { s ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var total = 0L
            var truncated = false
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                if (total + n > cap) {
                    out.write(buf, 0, (cap - total).toInt().coerceAtLeast(0))
                    truncated = true
                    break
                }
                out.write(buf, 0, n)
                total += n
            }
            return out.toByteArray() to truncated
        }
    }

    fun detectCharset(bytes: ByteArray): Charset {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return StandardCharsets.UTF_8
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return StandardCharsets.UTF_16LE
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return StandardCharsets.UTF_16BE
        }
        return if (isValidUtf8(bytes)) StandardCharsets.UTF_8 else Charset.forName("windows-1252")
    }

    private fun isValidUtf8(bytes: ByteArray): Boolean = try {
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
        true
    } catch (_: CharacterCodingException) {
        false
    }

    /** Reads a text document with charset detection (BOM stripped). */
    fun readText(context: Context, uri: Uri, cap: Long = MAX_TEXT_BYTES): Pair<String, Boolean> {
        val (bytes, truncated) = readBytesCapped(openInput(context, uri), cap)
        var offset = 0
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            offset = 3
        }
        val charset = detectCharset(bytes)
        val text = if (offset > 0 && charset == StandardCharsets.UTF_8) {
            String(bytes, offset, bytes.size - offset, charset)
        } else {
            String(bytes, charset)
        }
        return text to truncated
    }

    /** Runs [block] with a ZipInputStream over the document (docx/xlsx/pptx/epub/odt). */
    fun <T> withZip(context: Context, uri: Uri, block: (ZipInputStream) -> T): T =
        ZipInputStream(openInput(context, uri)).use { zip -> block(zip) }

    /** Reads a single zip entry fully into memory. */
    fun ZipInputStream.readEntry(): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** Streams one specific entry (by exact name) without buffering the whole archive. */
    fun <T> withZipEntry(context: Context, uri: Uri, entryName: String, block: (ZipInputStream) -> T): T =
        withZip(context, uri) { zip ->
            while (true) {
                val entry = zip.nextEntry ?: throw IllegalStateException("Entry not found: $entryName")
                if (entry.name == entryName) return@withZip block(zip)
                zip.closeEntry()
            }
            @Suppress("UNREACHABLE_CODE")
            throw IllegalStateException("Entry not found: $entryName")
        }
}

/** Resolving display names / titles for documents. */
object TitleResolver {
    fun displayName(context: Context, uri: Uri): String? {
        return when (uri.scheme) {
            "file" -> uri.lastPathSegment?.substringAfterLast('/')
            "content" -> queryDisplayName(context, uri)
            else -> uri.lastPathSegment?.substringAfterLast('/')
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && c.getColumnIndex(OpenableColumns.DISPLAY_NAME) >= 0) {
                c.getString(c.getColumnIndex(OpenableColumns.DISPLAY_NAME))
            } else null
        }
    } catch (_: Exception) {
        null
    }

    fun titleFor(context: Context, uri: Uri, fallback: String? = null): String =
        displayName(context, uri)
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: fallback
            ?: "Untitled"
}
