package com.btcompany.btdocuments.domain.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Lazily opened [PdfRenderer] session.
 * All renderer access is synchronized (PdfRenderer is not thread-safe).
 */
class PdfSession(private val context: Context, private val uri: Uri) {

    private val lock = Any()
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    val pageCount: Int
        get() = synchronized(lock) { renderer?.pageCount ?: 0 }

    /** Opens the renderer on the calling (IO) thread. Returns page count. */
    fun open(): Int = synchronized(lock) {
        if (renderer != null) return renderer!!.pageCount
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Cannot open PDF: $uri")
        pfd = descriptor
        renderer = PdfRenderer(descriptor)
        return renderer!!.pageCount
    }

    /**
     * Renders one page at [width] px wide (height derived from page aspect).
     * Caller owns the returned bitmap and must [Bitmap.recycle] it when done,
     * unless it was placed in [PdfPageCache].
     */
    fun render(pageIndex: Int, width: Int): Bitmap? = synchronized(lock) {
        val r = renderer ?: return null
        if (pageIndex < 0 || pageIndex >= r.pageCount) return null
        val targetWidth = width.coerceIn(16, 8192)
        val page = r.openPage(pageIndex)
        try {
            val aspect = if (page.height > 0) page.height.toFloat() / page.width.toFloat() else 1.4f
            val targetHeight = (targetWidth * aspect).toInt().coerceIn(16, 8192)
            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bitmap
        } finally {
            page.close()
        }
    }

    fun close() = synchronized(lock) {
        runCatching { renderer?.close() }
        renderer = null
        runCatching { pfd?.close() }
        pfd = null
    }
}

/**
 * Small LRU cache of rendered page bitmaps (≈1/8 of heap).
 * Evicted bitmaps are recycled immediately unless still on screen,
 * which keeps big PDFs from OOM-ing on low-RAM phones.
 */
class PdfPageCache(maxBytes: Long = Runtime.getRuntime().maxMemory() / 8) : LruCache<String, Bitmap>(maxBytes.toInt().coerceAtLeast(4 shl 20)) {

    private val inUse = HashSet<String>()

    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount

    override fun entryRemoved(evicted: Boolean, key: String, oldValue: Bitmap, newValue: Bitmap?) {
        super.entryRemoved(evicted, key, oldValue, newValue)
        val stillDrawn = synchronized(inUse) { inUse.contains(key) }
        if (!stillDrawn && !oldValue.isRecycled) oldValue.recycle()
    }

    /** Cache lookup that marks the bitmap as on-screen. */
    fun acquire(key: String): Bitmap? {
        val bitmap = get(key) ?: return null
        synchronized(inUse) { inUse.add(key) }
        return bitmap
    }

    /** Marks a freshly rendered bitmap as on-screen. */
    fun track(key: String, bitmap: Bitmap) {
        put(key, bitmap)
        synchronized(inUse) { inUse.add(key) }
    }

    /** Page scrolled off-screen: stop pinning it (LRU may then evict + recycle). */
    fun release(key: String) {
        synchronized(inUse) { inUse.remove(key) }
    }

    /** Settings → Clear cache. */
    fun clear() {
        evictAll()
    }
}

/** Opens a [PdfSession] off the main thread. */
suspend fun openPdfSession(context: Context, uri: Uri): PdfSession =
    withContext(Dispatchers.IO) {
        PdfSession(context, uri).also { it.open() }
    }

/** Used by the cache-clear setting to measure freed bytes. */
fun cacheDirSize(dir: File): Long =
    dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
