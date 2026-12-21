package com.btcompany.btdocuments.ui.reading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.btcompany.btdocuments.AppContainer
import com.btcompany.btdocuments.data.files.OpenRequest
import com.btcompany.btdocuments.data.progress.ReadingEntry
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class ReadingUiState(
    /** Top candidates to jump straight back into. */
    val continueReading: List<ReadingEntry> = emptyList(),
    /** Everything with recorded progress — the bookshelf grid. */
    val shelf: List<ReadingEntry> = emptyList(),
)

/**
 * Reading tab: bookshelf of in-progress documents. Positions come from
 * [ReadingProgressRepository] — exact page/scroll anchors saved by the viewer.
 */
class ReadingViewModel(container: AppContainer) : ViewModel() {

    val uiState: StateFlow<ReadingUiState> = container.progress.reading
        .map { list ->
            ReadingUiState(
                continueReading = list.sortedByDescending { it.lastOpened }.take(3),
                shelf = list.sortedByDescending { it.lastOpened },
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReadingUiState())

    fun openRequest(entry: ReadingEntry): OpenRequest =
        OpenRequest(uri = entry.uri, title = entry.title, mime = null)
}
