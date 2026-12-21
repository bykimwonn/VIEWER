package com.btcompany.btdocuments.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.btcompany.btdocuments.data.files.OpenRequest
import com.btcompany.btdocuments.data.progress.ReadingEntry
import com.btcompany.btdocuments.domain.model.DocFormat
import com.btcompany.btdocuments.domain.model.FileGroup
import com.btcompany.btdocuments.domain.router.DocumentRouter
import com.btcompany.btdocuments.util.TitleResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeUiState(
    val entries: List<ReadingEntry> = emptyList(),
    val visible: List<ReadingEntry> = emptyList(),
    val query: String = "",
    val filter: FileGroup = FileGroup.ALL,
    val message: String? = null,
)

/**
 * Files tab: recent/pinned documents with search + format filter chips.
 * Entries come straight from [ReadingProgressRepository] (single source of truth
 * shared with the Reading bookshelf).
 */
class HomeViewModel(private val container: com.btcompany.btdocuments.AppContainer) : ViewModel() {

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(FileGroup.ALL)
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HomeUiState> = combine(
        container.progress.entries, query, filter, message,
    ) { entries, q, f, m ->
        val needle = q.trim()
        val visible = entries
            .filter { f.matches(DocFormat.fromId(it.format) ?: return@filter false) }
            .filter { needle.isEmpty() || it.title.contains(needle, ignoreCase = true) }
        HomeUiState(entries, visible, q, f, m)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun setQuery(value: String) {
        query.value = value
    }

    fun setFilter(value: FileGroup) {
        filter.value = value
    }

    fun clearMessage() {
        message.value = null
    }

    fun togglePin(entry: ReadingEntry) {
        viewModelScope.launch {
            container.progress.setPinned(entry.uri, !entry.pinned)
        }
    }

    fun remove(entry: ReadingEntry) {
        viewModelScope.launch {
            container.progress.remove(entry.uri)
            message.value = "\"${entry.title}\" removed"
        }
    }

    fun openRequest(entry: ReadingEntry): OpenRequest =
        OpenRequest(uri = entry.uri, title = entry.title, mime = null)

    /** SAF multi-picker results: persist grants where possible, then register. */
    fun addUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var added = 0
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                    val title = TitleResolver.titleFor(context, uri)
                    val format = DocumentRouter.formatOf(context, uri, null)
                    container.progress.touch(uri.toString(), title, format?.id ?: DocFormat.TXT.id)
                    added++
                }
            }
            message.value = if (added == 1) "1 file added" else "$added files added"
        }
    }
}
