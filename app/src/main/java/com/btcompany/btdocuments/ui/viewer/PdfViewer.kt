package com.btcompany.btdocuments.ui.viewer

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.btcompany.btdocuments.BTApp
import com.btcompany.btdocuments.domain.pdf.PdfPageCache
import com.btcompany.btdocuments.domain.pdf.PdfSession
import com.btcompany.btdocuments.ui.theme.ReaderColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/**
 * Native PdfRenderer surface: lazy page bitmaps (LRU-cached), two-finger
 * pinch-to-zoom (single-finger scrolling untouched), vertical or horizontal
 * paging, live progress and a page jumper.
 */
@Composable
fun PdfViewer(
    uri: String,
    initialPage: Int,
    colors: ReaderColors,
    verticalScroll: Boolean,
    pageJumpVisible: Boolean,
    onPageJumpDismiss: () -> Unit,
    onProgress: (Double, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cache: PdfPageCache = remember {
        (context.applicationContext as BTApp).container.pdfCache
    }

    var session by remember { mutableStateOf<PdfSession?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var zoom by remember { mutableStateOf(1f) }

    LaunchedEffect(uri) {
        val result = withContext(Dispatchers.IO) {
            runCatching { PdfSession(context, Uri.parse(uri)).also { it.open() } }
        }
        result.fold(
            onSuccess = { session = it },
            onFailure = { errorText = it.message ?: "Cannot open this PDF" },
        )
    }
    DisposableEffect(Unit) {
        onDispose { session?.close() }
    }

    val total = session?.pageCount ?: 0
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialPage.coerceAtLeast(0),
    )

    Box(modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.Center) {
        when {
            errorText != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    errorText!!,
                    color = colors.text,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onPageJumpDismiss) { Text("Back") }
            }

            session == null -> CircularProgressIndicator(color = colors.accent)

            else -> {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val density = LocalDensity.current
                    val pageWidthPx = with(density) { (maxWidth * zoom).toPx() }.toInt()

                    // Two-finger zoom: only consumes once 2 pointers are down,
                    // so single-finger scrolling keeps working.
                    val zoomModifier = Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            var lastDistance = 0f
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed: List<PointerInputChange> = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size >= 2) {
                                    val dx = pressed[0].position.x - pressed[1].position.x
                                    val dy = pressed[0].position.y - pressed[1].position.y
                                    val distance = sqrt(dx * dx + dy * dy)
                                    if (lastDistance > 0f) {
                                        val change = distance / lastDistance
                                        if (change != 1f) {
                                            zoom = (zoom * change).coerceIn(0.5f, 5f)
                                        }
                                    }
                                    lastDistance = distance
                                    pressed.forEach { it.consume() }
                                } else {
                                    lastDistance = 0f
                                }
                            }
                        }
                    }

                    val pagerState = rememberPagerState(
                        initialPage = initialPage.coerceIn(0, (total - 1).coerceAtLeast(0)),
                    ) { total }

                    Box(Modifier.fillMaxSize().then(zoomModifier)) {
                        if (verticalScroll) {
                            LaunchedEffect(listState, total) {
                                snapshotFlow { listState.firstVisibleItemIndex }
                                    .distinctUntilChanged()
                                    .collect { page ->
                                        if (total > 0) onProgress((page + 1.0) / total, "p=$page")
                                    }
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                contentPadding = PaddingValues(vertical = 8.dp),
                            ) {
                                items(total) { page ->
                                    PdfPageView(page, pageWidthPx, session!!, cache, colors)
                                }
                            }
                        } else {
                            LaunchedEffect(pagerState, total) {
                                snapshotFlow { pagerState.currentPage }
                                    .distinctUntilChanged()
                                    .collect { page ->
                                        if (total > 0) onProgress((page + 1.0) / total, "p=$page")
                                    }
                            }
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                pageSpacing = 8.dp,
                            ) { page ->
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    PdfPageView(page, pageWidthPx, session!!, cache, colors)
                                }
                            }
                        }

                        // Page indicator chip
                        val current = if (verticalScroll) {
                            listState.firstVisibleItemIndex
                        } else pagerState.currentPage
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 20.dp)
                                .background(colors.surface.copy(alpha = 0.92f), RoundedCornerShape(50))
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text(
                                "${current + 1} / $total",
                                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                                color = colors.text,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    if (pageJumpVisible && total > 0) {
                        PageJumpDialog(
                            total = total,
                            current = if (verticalScroll) {
                                listState.firstVisibleItemIndex
                            } else pagerState.currentPage,
                            colors = colors,
                            onDismiss = onPageJumpDismiss,
                            onJump = { page ->
                                if (verticalScroll) {
                                    listState.requestScrollToItem(page)
                                } else {
                                    pagerState.requestScrollToPage(page)
                                }
                                onPageJumpDismiss()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageView(
    pageIndex: Int,
    targetWidthPx: Int,
    session: PdfSession,
    cache: PdfPageCache,
    colors: ReaderColors,
) {
    val key = "$pageIndex@$targetWidthPx"
    var bitmap by remember(pageIndex, targetWidthPx) { mutableStateOf(cache.acquire(key)) }

    LaunchedEffect(pageIndex, targetWidthPx) {
        if (bitmap == null) {
            val rendered = withContext(Dispatchers.IO) {
                runCatching { session.render(pageIndex, targetWidthPx) }.getOrNull()
            }
            if (rendered != null) {
                cache.track(key, rendered)
                bitmap = rendered
            }
        }
    }
    DisposableEffect(key) {
        onDispose { cache.release(key) }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        val bmp: Bitmap? = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1}",
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(bmp.width.toFloat() / bmp.height.toFloat())
                    .shadow(6.dp, RoundedCornerShape(3.dp)),
            )
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .background(colors.surface, RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
private fun PageJumpDialog(
    total: Int,
    current: Int,
    colors: ReaderColors,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Go to page") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { input -> text = input.filter(Char::isDigit) },
                label = { Text("Page number (1 – $total)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    focusedLabelColor = colors.accent,
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val page = (text.toIntOrNull() ?: (current + 1)).coerceIn(1, total)
                    onJump(page - 1)
                },
            ) { Text("Go", color = colors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
