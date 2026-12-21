package com.btcompany.btdocuments.ui.viewer

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.btcompany.btdocuments.data.settings.AppSettings
import com.btcompany.btdocuments.domain.model.Block
import com.btcompany.btdocuments.domain.model.Span
import com.btcompany.btdocuments.ui.theme.ReaderColors
import com.btcompany.btdocuments.util.StreamUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/**
 * Vertical, lazy, reflowing renderer for [Block] content — shared by plain-text
 * documents, book chapters and as a building block for slides.
 */
@Composable
fun TextReader(
    blocks: List<Block>,
    colors: ReaderColors,
    settings: AppSettings,
    modifier: Modifier = Modifier,
    initialAnchor: String? = null,
    scrollTarget: ScrollTarget? = null,
    onScrollTargetConsumed: () -> Unit = {},
    onProgress: (fraction: Double, anchor: String) -> Unit = { _, _ -> },
    sourceUri: String? = null,
    chapterIndex: Int = 0,
    totalChapters: Int = 1,
) {
    val listState = rememberLazyListState()
    var anchorApplied by remember { mutableStateOf(false) }

    // Restore exact last position once blocks are available
    // (books stream their first chapter asynchronously).
    LaunchedEffect(initialAnchor, blocks) {
        if (anchorApplied || initialAnchor == null) return@LaunchedEffect
        val fraction = ViewerViewModel.parseFraction(initialAnchor) ?: run {
            anchorApplied = true
            return@LaunchedEffect
        }
        if (blocks.isEmpty()) return@LaunchedEffect // wait for the next emission
        anchorApplied = true
        val total = blocks.size
        val index = (fraction * (total - 1)).toInt().coerceIn(0, total - 1)
        listState.scrollToItem(index)
    }

    // Persist scroll position while reading
    LaunchedEffect(listState, blocks) {
        snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val first = info.visibleItemsInfo.firstOrNull()
            if (total == 0 || first == null) {
                0.0
            } else {
                ((first.index + (first.offset / first.size.toFloat().coerceAtLeast(1f))) / total).toDouble()
            }
        }.distinctUntilChanged().collect { fraction ->
            val overall = if (totalChapters > 1) {
                (chapterIndex + fraction) / totalChapters
            } else fraction
            val anchor = if (totalChapters > 1) {
                "c=$chapterIndex&f=$fraction"
            } else {
                "f=$fraction"
            }
            onProgress(overall.coerceIn(0.0, 1.0), anchor)
        }
    }

    // New chapter → start at top (but never during the very first composition,
    // where the saved anchor may still need applying).
    var firstComposition by remember { mutableStateOf(true) }
    LaunchedEffect(chapterIndex) {
        if (firstComposition) {
            firstComposition = false
        } else {
            listState.scrollToItem(0)
        }
    }

    // Search / chapter jumps (declared last so it wins over the reset above)
    LaunchedEffect(scrollTarget, blocks) {
        val target = scrollTarget ?: return@LaunchedEffect
        if (blocks.isEmpty()) return@LaunchedEffect
        if (target.blockIndex in blocks.indices) {
            listState.scrollToItem(target.blockIndex)
        }
        onScrollTargetConsumed()
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = settings.marginDp.dp,
            end = settings.marginDp.dp,
            top = 12.dp,
            bottom = 96.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(blocks, key = { index, _ -> index }) { _, block ->
            BlockItem(
                block = block,
                colors = colors,
                settings = settings,
                sourceUri = sourceUri,
            )
        }
    }
}

/** One rendered block with reading typography applied. */
@Composable
fun BlockItem(
    block: Block,
    colors: ReaderColors,
    settings: AppSettings,
    sourceUri: String? = null,
) {
    val fontSize = settings.fontSizeSp.sp
    val lineHeight = (settings.fontSizeSp * settings.lineHeight).sp
    val bodyStyle = androidx.compose.ui.text.TextStyle(
        fontSize = fontSize,
        lineHeight = lineHeight,
        color = colors.text,
    )

    when (block) {
        is Block.Heading -> {
            val scale = when (block.level) {
                1 -> 1.65f
                2 -> 1.4f
                3 -> 1.22f
                4 -> 1.1f
                5 -> 1.0f
                else -> 0.95f
            }
            Text(
                text = block.text,
                style = bodyStyle.copy(
                    fontSize = fontSize * scale,
                    lineHeight = lineHeight * scale,
                    fontWeight = FontWeight.Bold,
                    color = colors.text,
                ),
                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
            )
        }

        is Block.Paragraph -> Text(
            text = annotatedSpans(block.spans, colors, settings),
            style = bodyStyle,
        )

        is Block.Bullet -> Row(Modifier.padding(start = (block.level * 14).dp)) {
            Text(
                "•  ",
                style = bodyStyle.copy(fontWeight = FontWeight.Bold, color = colors.accent),
            )
            Text(annotatedSpans(block.spans, colors, settings), style = bodyStyle, modifier = Modifier.weight(1f))
        }

        is Block.Numbered -> Row(Modifier.padding(start = (block.level * 14).dp)) {
            Text(
                "${block.number}.  ",
                style = bodyStyle.copy(fontWeight = FontWeight.SemiBold, color = colors.accent),
            )
            Text(annotatedSpans(block.spans, colors, settings), style = bodyStyle, modifier = Modifier.weight(1f))
        }

        is Block.Quote -> Row {
            Box(
                Modifier
                    .width(3.dp)
                    .height(48.dp)
                    .background(colors.accent.copy(alpha = 0.7f), RoundedCornerShape(2.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                annotatedSpans(block.spans, colors, settings),
                style = bodyStyle.copy(fontStyle = FontStyle.Italic, color = colors.secondaryText),
                modifier = Modifier.weight(1f),
            )
        }

        is Block.Code -> {
            val codeStyle = bodyStyle.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = fontSize * 0.92f,
                lineHeight = lineHeight * 1.05f,
            )
            val codeModifier = if (settings.reflow) Modifier.fillMaxWidth() else Modifier.horizontalScroll(rememberScrollState())
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(colors.surface, RoundedCornerShape(10.dp))
                    .padding(12.dp),
            ) {
                Text(block.text, style = codeStyle, color = colors.text, modifier = codeModifier)
            }
        }

        Block.Divider -> Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .height(1.dp)
                .background(colors.divider),
        )

        is Block.Spacer -> Spacer(Modifier.height(block.heightDp.dp))

        is Block.TableBlock -> TableBlockView(block, colors, settings, bodyStyle)

        is Block.ImageBlock -> {
            if (sourceUri != null) {
                ZipImage(
                    entry = block.src,
                    uri = sourceUri,
                    contentDescription = block.alt,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun TableBlockView(
    table: Block.TableBlock,
    colors: ReaderColors,
    settings: AppSettings,
    bodyStyle: androidx.compose.ui.text.TextStyle,
) {
    val cellWidth = 120.dp
    if (settings.reflow) {
        // Mobile view: rows stack vertically, no horizontal scrolling
        Column(
            Modifier
                .fillMaxWidth()
                .background(colors.surface, RoundedCornerShape(10.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            table.rows.forEachIndexed { rowIndex, row ->
                Column {
                    if (table.headers.isNotEmpty()) {
                        row.forEachIndexed { i, value ->
                            if (value.isNotBlank()) {
                                Text(
                                    "${table.headers.getOrNull(i) ?: "#${i + 1}"}: $value",
                                    style = bodyStyle.copy(fontSize = bodyStyle.fontSize * 0.95f),
                                    color = colors.text,
                                )
                            }
                        }
                    } else {
                        Text(
                            row.joinToString("  ·  "),
                            style = bodyStyle.copy(fontSize = bodyStyle.fontSize * 0.95f),
                        )
                    }
                    if (rowIndex < table.rows.lastIndex) {
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
                    }
                }
            }
        }
    } else {
        val hScroll = rememberScrollState()
        Column(
            Modifier
                .fillMaxWidth()
                .background(colors.surface, RoundedCornerShape(10.dp))
                .padding(vertical = 8.dp),
        ) {
            Row(Modifier.horizontalScroll(hScroll).padding(horizontal = 8.dp)) {
                if (table.headers.isNotEmpty()) {
                    table.headers.forEach { header ->
                        Cell(header, cellWidth, bodyStyle, colors.accent, bold = true)
                    }
                } else {
                    repeat(6) { i -> Cell(columnLabel(i), cellWidth, bodyStyle, colors.accent, bold = true) }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
            table.rows.forEach { row ->
                Row(Modifier.horizontalScroll(hScroll).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    repeat(maxOf(row.size, 1)) { i ->
                        Cell(row.getOrNull(i) ?: "", cellWidth, bodyStyle, colors.text, bold = false)
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider.copy(alpha = 0.6f)))
            }
        }
    }
}

@Composable
private fun Cell(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    bold: Boolean,
) {
    Text(
        text,
        style = style.copy(
            fontSize = style.fontSize * 0.92f,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            color = color,
        ),
        maxLines = 2,
        modifier = Modifier
            .width(width)
            .padding(vertical = 4.dp, horizontal = 6.dp),
    )
}

internal fun columnLabel(index: Int): String {
    var n = index
    val sb = StringBuilder()
    do {
        sb.insert(0, ('A' + (n % 26)))
        n = n / 26 - 1
    } while (n >= 0)
    return sb.toString()
}

/** Inline marks → AnnotatedString (bold/italic/code/strike/underline). */
fun annotatedSpans(spans: List<Span>, colors: ReaderColors, settings: AppSettings): AnnotatedString =
    buildAnnotatedString {
        for (span in spans) {
            withStyle(
                SpanStyle(
                    fontWeight = if (span.bold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (span.italic) FontStyle.Italic else FontStyle.Normal,
                    textDecoration = when {
                        span.strike -> TextDecoration.LineThrough
                        span.underline -> TextDecoration.Underline
                        else -> TextDecoration.None
                    },
                    fontFamily = if (span.code) FontFamily.Monospace else FontFamily.Default,
                    background = if (span.code) colors.surface else Color.Unspecified,
                    color = if (span.code) colors.accent else Color.Unspecified,
                )
            ) {
                append(span.text)
            }
        }
    }

/**
 * Lazily decodes an image entry from the document zip (EPUB/PPTX).
 * Decoded off the main thread and downsampled to ~1080px to stay OOM-safe.
 */
@Composable
fun ZipImage(
    entry: String,
    uri: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var image by remember(entry, uri) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(entry, uri) { mutableStateOf(false) }

    LaunchedEffect(entry, uri) {
        if (image != null || failed) return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = StreamUtil.withZipEntry(context, Uri.parse(uri), entry) { z ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = z.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = maxOf(1, bounds.outWidth / 1080)
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            }.getOrNull()
        }
        if (decoded != null) image = decoded else failed = true
    }

    if (image != null) {
        Image(
            bitmap = image!!,
            contentDescription = contentDescription,
            modifier = modifier,
        )
    } else if (failed) {
        Box(
            modifier
                .height(120.dp)
                .fillMaxWidth()
                .background(Color.Gray.copy(alpha = 0.15f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "image unavailable",
                style = MaterialTheme.typography.labelMedium,
                color = Color.Gray,
            )
        }
    } else {
        Box(
            modifier
                .height(160.dp)
                .fillMaxWidth()
                .background(Color.Gray.copy(alpha = 0.08f), RoundedCornerShape(8.dp)),
        )
    }
}

/** True when a tap lands in the center band of [size] (HUD toggle zone). */
fun isCenterTap(offset: Offset, width: Float, height: Float): Boolean {
    val x = offset.x / width
    val y = offset.y / height
    return x in 0.25f..0.75f && y in 0.3f..0.7f
}
