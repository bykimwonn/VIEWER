package com.btcompany.btdocuments.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.btcompany.btdocuments.data.settings.AppSettings
import com.btcompany.btdocuments.domain.model.LoadedDocument
import com.btcompany.btdocuments.ui.theme.ReaderColors
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Slide-by-slide PPTX viewer: outline/text blocks plus embedded images
 * loaded lazily from the archive, with a swipeable pager and progress.
 */
@Composable
fun SlideViewer(
    doc: LoadedDocument.SlidesDoc,
    uri: String,
    colors: ReaderColors,
    settings: AppSettings,
    initialFraction: Double?,
    onProgress: (Double, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val slides = doc.slides
    if (slides.isEmpty()) {
        Box(modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.Center) {
            Text("No slides", color = colors.secondaryText)
        }
        return
    }

    val initialPage = ((initialFraction ?: 0.0) * (slides.size - 1)).toInt()
        .coerceIn(0, slides.size - 1)
    val pagerState = rememberPagerState(initialPage = initialPage) { slides.size }

    LaunchedEffect(pagerState, slides.size) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                val fraction = if (slides.size > 1) page.toDouble() / (slides.size - 1) else 0.0
                onProgress((page + 1.0) / slides.size, "f=$fraction")
            }
    }

    Box(modifier.fillMaxSize().background(colors.background)) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 12.dp,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
        ) { page ->
            val slide = slides[page]
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(vertical = 12.dp),
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    slide.blocks.forEach { block ->
                        BlockItem(
                            block = block,
                            colors = colors,
                            settings = settings,
                            sourceUri = uri,
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    slide.imageEntries.forEach { entry ->
                        ZipImage(
                            entry = entry,
                            uri = uri,
                            contentDescription = "Slide ${page + 1} image",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }

                // Slide footer chip
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .background(colors.surface, RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        Text(
                            "Slide ${page + 1} of ${slides.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.text,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}
