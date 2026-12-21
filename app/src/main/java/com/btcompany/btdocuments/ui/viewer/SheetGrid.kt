@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.btcompany.btdocuments.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.btcompany.btdocuments.domain.model.SheetData
import com.btcompany.btdocuments.ui.theme.ReaderColors
import kotlinx.coroutines.flow.distinctUntilChanged

private val CELL_WIDTH = 116.dp
private val ROW_NO_WIDTH = 44.dp

/**
 * Virtualized spreadsheet grid: only visible rows/cells compose, a shared
 * horizontal scroll state keeps headers and rows aligned, and sheet tabs
 * switch tabs instantly.
 */
@Composable
fun SheetGrid(
    sheets: List<SheetData>,
    colors: ReaderColors,
    initialAnchor: String?,
    onProgress: (Double, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var sheetIndex by remember { mutableIntStateOf(0) }
    val sheet = sheets.getOrNull(sheetIndex) ?: return
    val hScroll = rememberScrollState()
    val vState = rememberLazyListState()

    // Restore vertical position within the sheet
    LaunchedEffect(initialAnchor, sheetIndex) {
        val fraction = initialAnchor?.let { ViewerViewModel.parseFraction(it) } ?: return@LaunchedEffect
        val total = sheet.rows.size
        if (total > 0) {
            vState.scrollToItem((fraction * (total - 1)).toInt().coerceIn(0, total - 1))
        }
    }

    // Report reading progress
    LaunchedEffect(vState, sheet.rows.size, sheetIndex) {
        snapshotFlow {
            val info = vState.layoutInfo
            val total = info.totalItemsCount
            val first = info.visibleItemsInfo.firstOrNull()
            if (total == 0 || first == null) 0.0
            else (first.index.toDouble() / total)
        }.distinctUntilChanged().collect { fraction ->
            val overall = if (sheets.size > 1) {
                (sheetIndex + fraction) / sheets.size
            } else fraction
            onProgress(overall.coerceIn(0.0, 1.0), "f=$fraction")
        }
    }

    Column(modifier.fillMaxSize().background(colors.background)) {
        // Column header band (A, B, C …) — shares horizontal scroll with rows
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .horizontalScroll(hScroll)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderCell("#", ROW_NO_WIDTH, colors)
            repeat(sheet.columnCount) { i ->
                HeaderCell(columnLabel(i), CELL_WIDTH, colors)
            }
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))

        if (sheet.rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Empty sheet",
                    color = colors.secondaryText,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            LazyColumn(state = vState, modifier = Modifier.fillMaxSize()) {
                items(sheet.rows.size) { rowIndex ->
                    val row = sheet.rows[rowIndex]
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(hScroll)
                            .background(if (rowIndex % 2 == 0) colors.background else colors.background.copy(alpha = 0.97f)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RowNoCell(rowIndex + 1, colors)
                        val columns = maxOf(row.size, sheet.columnCount)
                        for (c in 0 until columns) {
                            CellView(row.getOrNull(c) ?: "", colors)
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider.copy(alpha = 0.45f)))
                }
            }
        }

        // Sheet tabs
        if (sheets.size > 1) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
            ) {
                sheets.forEachIndexed { index, s ->
                    FilterChip(
                        selected = index == sheetIndex,
                        onClick = { sheetIndex = index },
                        label = {
                            Text(
                                s.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(110.dp),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderCell(label: String, width: androidx.compose.ui.unit.Dp, colors: ReaderColors) {
    Box(
        Modifier
            .width(width)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.secondaryText,
            maxLines = 1,
        )
    }
}

@Composable
private fun RowNoCell(number: Int, colors: ReaderColors) {
    Box(
        Modifier
            .width(ROW_NO_WIDTH)
            .fillMaxWidth()
            .background(colors.surface.copy(alpha = 0.7f))
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            number.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = colors.secondaryText,
        )
    }
}

@Composable
private fun CellView(value: String, colors: ReaderColors) {
    Box(
        Modifier
            .width(CELL_WIDTH)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Default),
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
