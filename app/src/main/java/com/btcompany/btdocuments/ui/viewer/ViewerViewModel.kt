package com.btcompany.btdocuments.ui.viewer

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.btcompany.btdocuments.BTApp
import com.btcompany.btdocuments.data.files.OpenRequest
import com.btcompany.btdocuments.data.settings.AppSettings
import com.btcompany.btdocuments.data.settings.OrientationLock
import com.btcompany.btdocuments.data.settings.ReaderTheme
import com.btcompany.btdocuments.domain.edit.DocumentSaver
import com.btcompany.btdocuments.domain.loader.DocumentLoader
import com.btcompany.btdocuments.domain.model.Block
import com.btcompany.btdocuments.domain.model.DocFormat
import com.btcompany.btdocuments.domain.model.LoadedDocument
import com.btcompany.btdocuments.domain.parser.CsvParser
import com.btcompany.btdocuments.domain.parser.SearchHit
import com.btcompany.btdocuments.domain.parser.TextBlockBuilder
import com.btcompany.btdocuments.domain.router.DocumentRouter
import com.btcompany.btdocuments.util.TitleResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the reader should jump to (search hit / chapter change). */
data class ScrollTarget(val chapterIndex: Int, val blockIndex: Int)

data class ViewerSearchResult(
    val blockIndex: Int,
    val snippet: String,
    val chapterIndex: Int? = null,
)

sealed interface ViewerUiState {
    data object Loading : ViewerUiState
    data class Ready(
        val doc: LoadedDocument,
        val title: String,
        val format: DocFormat,
        val initialAnchor: String?,
    ) : ViewerUiState

    data class Error(val message: String) : ViewerUiState
}

/**
 * MVVM core of the viewer: loads documents off the UI thread, tracks reading
 * position, runs Edit Mode save-back, and mirrors global reader settings.
 */
class ViewerViewModel(
    private val app: BTApp,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val container get() = app.container

    private val _uiState = MutableStateFlow<ViewerUiState>(ViewerUiState.Loading)
    val uiState: StateFlow<ViewerUiState> = _uiState.asStateFlow()

    private val _editMode = MutableStateFlow(false)
    val editMode: StateFlow<Boolean> = _editMode.asStateFlow()

    private val _editText = MutableStateFlow<String?>(null)
    val editText: StateFlow<String?> = _editText.asStateFlow()

    private val _editDirty = MutableStateFlow(false)
    val editDirty: StateFlow<Boolean> = _editDirty.asStateFlow()

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    // ── books ────────────────────────────────────────────────────────────────
    private val _chapterIndex = MutableStateFlow(0)
    val chapterIndex: StateFlow<Int> = _chapterIndex.asStateFlow()

    private val _chapterBlocks = MutableStateFlow<List<Block>>(emptyList())
    val chapterBlocks: StateFlow<List<Block>> = _chapterBlocks.asStateFlow()

    private val _chapterLoading = MutableStateFlow(false)
    val chapterLoading: StateFlow<Boolean> = _chapterLoading.asStateFlow()

    // ── search ───────────────────────────────────────────────────────────────
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<ViewerSearchResult>>(emptyList())
    val searchResults: StateFlow<List<ViewerSearchResult>> = _searchResults.asStateFlow()

    private val _searchIndex = MutableStateFlow(0)
    val searchIndex: StateFlow<Int> = _searchIndex.asStateFlow()

    private val _scrollTarget = MutableStateFlow<ScrollTarget?>(null)
    val scrollTarget: StateFlow<ScrollTarget?> = _scrollTarget.asStateFlow()

    // ── session reader state ─────────────────────────────────────────────────
    private val _brightness = MutableStateFlow<Float?>(null) // null = follow system
    val brightness: StateFlow<Float?> = _brightness.asStateFlow()

    private val _hudVisible = MutableStateFlow(false)
    val hudVisible: StateFlow<Boolean> = _hudVisible.asStateFlow()

    private val _pdfScrollVertical = MutableStateFlow(true)
    val pdfScrollVertical: StateFlow<Boolean> = _pdfScrollVertical.asStateFlow()

    private val _pageJumpVisible = MutableStateFlow(false)
    val pageJumpVisible: StateFlow<Boolean> = _pageJumpVisible.asStateFlow()

    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private var request: OpenRequest? = null

    /** Uri of the currently loaded document (for image/zip entry resolution). */
    val currentUri: String? get() = request?.uri

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var progressFlushJob: Job? = null
    private var lastFraction = 0.0
    private var lastAnchor = ""

    init {
        val req = container.openBus.consume()
            ?: savedStateHandle.get<OpenRequest>(KEY_REQUEST)
        if (req == null) {
            _uiState.value = ViewerUiState.Error("No document was opened")
        } else {
            savedStateHandle[KEY_REQUEST] = req
            startLoad(req)
        }
    }

    // ── loading ──────────────────────────────────────────────────────────────

    private fun startLoad(req: OpenRequest) {
        request = req
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = ViewerUiState.Loading
            try {
                val uri = Uri.parse(req.uri)
                val title = req.title
                    ?: withContext(Dispatchers.IO) { TitleResolver.titleFor(app, uri) }
                val stored = container.progress.get(req.uri)
                val format = resolveFormat(req, title, stored?.format)
                    ?: throw IllegalStateException("Unsupported file format")
                container.progress.touch(req.uri, title, format.id)
                val doc = withContext(Dispatchers.IO) { DocumentLoader.load(app, uri, format) }
                val anchor = stored?.anchor ?: container.progress.get(req.uri)?.anchor
                _uiState.value = ViewerUiState.Ready(doc, title, format, anchor)
                if (doc is LoadedDocument.BookDoc) {
                    val chapter = parseChapter(anchor)
                        ?.coerceIn(0, doc.book.chapters.lastIndex) ?: 0
                    loadChapterNow(chapter, force = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = ViewerUiState.Error(e.message ?: "Cannot open this document")
            }
        }
    }

    private fun resolveFormat(req: OpenRequest, title: String?, storedFormatId: String?): DocFormat? =
        DocumentRouter.formatOf(title, req.mime)
            ?: storedFormatId?.let { DocFormat.fromId(it) }
            ?: Uri.parse(req.uri).lastPathSegment?.let { DocumentRouter.formatOf(it, req.mime) }

    fun retry() {
        request?.let(::startLoad)
    }

    fun dismissMessage() {
        _message.value = null
    }

    // ── books ────────────────────────────────────────────────────────────────

    /** Fire-and-forget chapter load (chapter bar taps). */
    fun loadChapter(index: Int, force: Boolean = false) {
        viewModelScope.launch { loadChapterNow(index, force) }
    }

    /** Loads a chapter and only returns once its blocks are in state. */
    private suspend fun loadChapterNow(index: Int, force: Boolean = false) {
        val doc = (_uiState.value as? ViewerUiState.Ready)?.doc as? LoadedDocument.BookDoc ?: return
        if (index !in doc.book.chapters.indices) return
        if (!force && index == _chapterIndex.value && _chapterBlocks.value.isNotEmpty()) return
        _chapterIndex.value = index
        _chapterLoading.value = true
        val blocks = doc.book.loadChapter(index)
        _chapterBlocks.value = blocks
        _chapterLoading.value = false
    }

    // ── edit mode ────────────────────────────────────────────────────────────

    fun setEditMode(on: Boolean) {
        if (on == _editMode.value) return
        val ready = _uiState.value as? ViewerUiState.Ready ?: return
        if (on && !ready.format.editable) return
        _editMode.value = on
        if (on) {
            _editText.value = (ready.doc as? LoadedDocument.TextDoc)?.plainText ?: ""
            _editDirty.value = false
        } else {
            _editText.value = null
            _editDirty.value = false
        }
    }

    fun onEditTextChange(value: String) {
        _editText.value = value
        _editDirty.value = true
    }

    fun saveEdits() {
        val ready = _uiState.value as? ViewerUiState.Ready ?: return
        val text = _editText.value ?: return
        _saving.value = true
        viewModelScope.launch {
            try {
                val uri = Uri.parse(request?.uri ?: return@launch)
                when (ready.format) {
                    DocFormat.DOCX -> DocumentSaver.saveDocx(app, uri, text)
                    else -> DocumentSaver.saveText(app, uri, text)
                }
                _editDirty.value = false
                _message.value = "Saved"
                // Refresh in-memory representation so the reader matches the file
                when (val doc = ready.doc) {
                    is LoadedDocument.TextDoc -> {
                        val blocks = rebuildBlocks(ready.format, text)
                        _uiState.value = ready.copy(
                            doc = doc.copy(blocks = blocks, plainText = text),
                        )
                    }

                    else -> startLoad(request ?: return@launch)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = "Save failed: ${e.message ?: "cannot write file"}"
            } finally {
                _saving.value = false
            }
        }
    }

    private fun rebuildBlocks(format: DocFormat, text: String): List<Block> = when (format) {
        DocFormat.MD -> TextBlockBuilder.fromMarkdown(text)
        DocFormat.JSON, DocFormat.XML -> TextBlockBuilder.fromCodeFile(text)
        DocFormat.CSV -> {
            val delimiter = CsvParser.detectDelimiter(text)
            val rows = CsvParser.parseRows(text, delimiter)
            // CSV renders as a grid: keep plainText for editing, grid rebuilt on reload
            TextBlockBuilder.fromPlainText(text).also { rows.size } // blocks unused by grid UI
        }

        else -> TextBlockBuilder.fromPlainText(text)
    }

    // ── search ───────────────────────────────────────────────────────────────

    fun onSearchQuery(query: String) {
        _searchQuery.value = query
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (query.isBlank()) {
                _searchResults.value = emptyList()
                _searchIndex.value = 0
                _scrollTarget.value = null
                return@launch
            }
            delay(200) // debounce for books (chapter scans)
            val ready = _uiState.value as? ViewerUiState.Ready ?: return@launch
            val needle = query.trim()
            when (val doc = ready.doc) {
                is LoadedDocument.TextDoc -> {
                    _searchResults.value = doc.blocks.mapIndexedNotNull { index, block ->
                        val text = blockSearchText(block)
                        val at = text.indexOf(needle, ignoreCase = true)
                        if (at >= 0) {
                            val from = (at - 24).coerceAtLeast(0)
                            val to = (at + needle.length + 36).coerceAtMost(text.length)
                            ViewerSearchResult(
                                index,
                                (if (from > 0) "…" else "") + text.substring(from, to).replace('\n', ' ') +
                                    (if (to < text.length) "…" else ""),
                            )
                        } else null
                    }
                    _searchIndex.value = 0
                    if (_searchResults.value.isNotEmpty()) jumpToSearchResult(0)
                }

                is LoadedDocument.BookDoc -> {
                    val hits: List<SearchHit> = doc.book.search(needle)
                    _searchResults.value = hits.map { hit ->
                        ViewerSearchResult(hit.blockIndex, hit.snippet, hit.chapterIndex)
                    }
                    _searchIndex.value = 0
                    if (_searchResults.value.isNotEmpty()) jumpToSearchResult(0)
                }

                else -> _searchResults.value = emptyList()
            }
        }
    }

    fun nextSearchResult() {
        val size = _searchResults.value.size
        if (size == 0) return
        jumpToSearchResult((_searchIndex.value + 1) % size)
    }

    fun prevSearchResult() {
        val size = _searchResults.value.size
        if (size == 0) return
        jumpToSearchResult((_searchIndex.value - 1 + size) % size)
    }

    private fun jumpToSearchResult(index: Int) {
        val result = _searchResults.value.getOrNull(index) ?: return
        _searchIndex.value = index
        val chapter = result.chapterIndex
        if (chapter != null && chapter != _chapterIndex.value) {
            // Load the target chapter FIRST, then publish the scroll target so
            // the reader never jumps against stale blocks.
            viewModelScope.launch {
                loadChapterNow(chapter)
                _scrollTarget.value = ScrollTarget(chapter, result.blockIndex)
            }
        } else {
            _scrollTarget.value = ScrollTarget(_chapterIndex.value, result.blockIndex)
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _searchQuery.value = ""
        _searchResults.value = emptyList()
        _searchIndex.value = 0
        _scrollTarget.value = null
    }

    fun consumeScrollTarget() {
        _scrollTarget.value = null
    }

    private fun blockSearchText(block: Block): String = when (block) {
        is Block.Heading -> block.text
        is Block.Paragraph -> block.text
        is Block.Bullet -> block.spans.joinToString("") { it.text }
        is Block.Numbered -> block.spans.joinToString("") { it.text }
        is Block.Quote -> block.spans.joinToString("") { it.text }
        is Block.Code -> block.text
        is Block.TableBlock -> (block.headers + block.rows.flatten()).joinToString(" ")
        else -> ""
    }

    // ── reading position ─────────────────────────────────────────────────────

    /**
     * Coalesced progress writes: bursts of scroll events update the pending
     * values, a single delayed flush persists the latest (never drops the tail).
     */
    fun reportProgress(fraction: Double, anchor: String) {
        lastFraction = fraction.coerceIn(0.0, 1.0)
        lastAnchor = anchor
        val uri = request?.uri ?: return
        if (progressFlushJob?.isActive == true) return
        progressFlushJob = viewModelScope.launch {
            delay(500)
            container.progress.updateProgress(uri, lastFraction, lastAnchor)
        }
    }

    override fun onCleared() {
        // Flush the final position even though viewModelScope is cancelled.
        val uri = request?.uri
        if (uri != null) {
            val fraction = lastFraction
            val anchor = lastAnchor
            kotlinx.coroutines.CoroutineScope(
                Dispatchers.IO + NonCancellable,
            ).launch {
                container.progress.updateProgress(uri, fraction, anchor)
            }
        }
        super.onCleared()
    }

    // ── reader controls ──────────────────────────────────────────────────────

    fun toggleHud() {
        _hudVisible.value = !_hudVisible.value
    }

    fun hideHud() {
        _hudVisible.value = false
    }

    fun setBrightness(value: Float?) {
        _brightness.value = value
    }

    fun setReaderTheme(theme: ReaderTheme) = launchSetting { container.settings.setReaderTheme(theme) }
    fun setFontSize(size: Int) = launchSetting { container.settings.setFontSize(size) }
    fun setLineHeight(value: Float) = launchSetting { container.settings.setLineHeight(value) }
    fun setMargin(value: Int) = launchSetting { container.settings.setMargin(value) }
    fun setReflow(value: Boolean) = launchSetting { container.settings.setReflow(value) }
    fun setOrientationLock(value: OrientationLock) = launchSetting { container.settings.setOrientationLock(value) }
    fun setFullscreen(value: Boolean) = launchSetting { container.settings.setKeepFullscreen(value) }

    fun setPdfScrollVertical(vertical: Boolean) {
        _pdfScrollVertical.value = vertical
    }

    fun showPageJump() {
        _pageJumpVisible.value = true
    }

    fun hidePageJump() {
        _pageJumpVisible.value = false
    }

    private fun launchSetting(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        private const val KEY_REQUEST = "viewer_request"

        fun parsePage(anchor: String?): Int =
            anchor?.takeIf { it.startsWith("p=") }?.substring(2)?.toIntOrNull() ?: 0

        fun parseFraction(anchor: String?): Double? =
            Regex("""f=([0-9.]+)""").find(anchor ?: "")?.groupValues?.get(1)?.toDoubleOrNull()

        fun parseChapter(anchor: String?): Int? =
            Regex("""c=(\d+)""").find(anchor ?: "")?.groupValues?.get(1)?.toIntOrNull()
    }
}
