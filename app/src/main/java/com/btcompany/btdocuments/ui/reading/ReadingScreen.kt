@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.btcompany.btdocuments.ui.reading

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.btcompany.btdocuments.data.files.OpenRequest
import com.btcompany.btdocuments.data.progress.ReadingEntry
import com.btcompany.btdocuments.domain.model.DocFormat
import com.btcompany.btdocuments.domain.model.FileGroup
import com.btcompany.btdocuments.ui.btViewModelFactory

private fun accentFor(formatId: String): Color {
    val group = DocFormat.fromId(formatId)?.group
    return when (group) {
        FileGroup.PDF -> Color(0xFFD64545)
        FileGroup.WORD -> Color(0xFF2563EB)
        FileGroup.SHEETS -> Color(0xFF16A34A)
        FileGroup.SLIDES -> Color(0xFFEA8C1F)
        FileGroup.BOOKS -> Color(0xFF7C3AED)
        else -> Color(0xFF64748B)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingScreen(
    onOpen: (OpenRequest) -> Unit,
    vm: ReadingViewModel = viewModel(factory = btViewModelFactory { app, _ -> ReadingViewModel(app.container) }),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Reading", style = MaterialTheme.typography.titleLarge) })
        },
    ) { padding ->
        if (state.shelf.isEmpty()) {
            EmptyReading(Modifier.padding(padding))
            return@Scaffold
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 148.dp),
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.continueReading.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        SectionTitle("Continue reading", padded = false)
                        LazyRow(
                            contentPadding = PaddingValues(bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.continueReading, key = { "c" + it.uri }) { entry ->
                                ContinueCard(entry) { onOpen(vm.openRequest(entry)) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionTitle("Bookshelf", padded = false)
            }

            items(state.shelf, key = { it.uri }) { entry ->
                BookTile(entry) { onOpen(vm.openRequest(entry)) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, padded: Boolean = true) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = if (padded) {
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        } else {
            Modifier.padding(vertical = 8.dp)
        },
    )
}

@Composable
private fun ContinueCard(entry: ReadingEntry, onClick: () -> Unit) {
    Card(
        modifier = Modifier.width(264.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(36.dp)
                        .background(accentFor(entry.format), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.MenuBook,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        entry.title,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "Continue reading",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(
                progress = { entry.progress.toFloat() },
                modifier = Modifier.fillMaxWidth().height(5.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "${(entry.progress * 100).toInt()}% · ${entry.format.uppercase()}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
private fun BookTile(entry: ReadingEntry, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.74f)
                .background(
                    Brush.verticalGradient(
                        listOf(accentFor(entry.format), accentFor(entry.format).copy(alpha = 0.65f)),
                    ),
                    RoundedCornerShape(14.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.MenuBook,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(44.dp),
            )
            if (entry.pinned) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(10.dp)
                        .background(Color.White.copy(alpha = 0.9f), RoundedCornerShape(5.dp)),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            entry.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { entry.progress.toFloat() },
            modifier = Modifier.fillMaxWidth().height(4.dp),
        )
    }
}

@Composable
private fun EmptyReading(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Outlined.MenuBook,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
        )
        Spacer(Modifier.height(16.dp))
        Text("Nothing on the shelf yet", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "Open any book or long document and BT Documents will\nremember your exact position here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
    }
}
