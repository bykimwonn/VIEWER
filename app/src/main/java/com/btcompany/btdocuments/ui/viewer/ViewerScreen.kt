package com.btcompany.btdocuments.ui.viewer

import android.app.Activity
import android.content.pm.ActivityInfo
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.btcompany.btdocuments.domain.model.DocFormat
import com.btcompany.btdocuments.domain.model.LoadedDocument
import com.btcompany.btdocuments.ui.btViewModelFactory
import com.btcompany.btdocuments.ui.theme.readerColors
import kotlinx.coroutines.delay

/**
 * Full-screen document viewer: view-only by default, edit toggle for supported
 * formats, reading HUD on center-tap, search, and per-format renderers.
 */
@Composable
fun ViewerScreen(
    onBack: () -> Unit,
    vm: ViewerViewModel = viewModel(
        factory = btViewModelFactory { app, extras ->
            ViewerViewModel(app, extras.createSavedStateHandle())
        },
    ),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val editMode by vm.editMode.collectAsStateWithLifecycle()
    val editText by vm.editText.collectAsStateWithLifecycle()
    val editDirty by vm.editDirty.collectAsStateWithLifecycle()
    val saving by vm.saving.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val hudVisible by vm.hudVisible.collectAsStateWithLifecycle()
    val brightness by vm.brightness.collectAsStateWithLifecycle()
    val pdfVertical by vm.pdfScrollVertical.collectAsStateWithLifecycle()
    val pageJumpVisible by vm.pageJumpVisible.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val searchResults by vm.searchResults.collectAsStateWithLifecycle()
    val searchIndex by vm.searchIndex.collectAsStateWithLifecycle()
    val scrollTarget by vm.scrollTarget.collectAsStateWithLifecycle()
    val chapterIndex by vm.chapterIndex.collectAsStateWithLifecycle()
    val chapterBlocks by vm.chapterBlocks.collectAsStateWithLifecycle()
    val chapterLoading by vm.chapterLoading.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = context as? Activity
    val colors = readerColors(settings.readerTheme)
    val snackbar = remember { SnackbarHostState() }

    var searchActive by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    val ready = state as? ViewerUiState.Ready
    val doc = ready?.doc
    val supportsSearch = doc is LoadedDocument.TextDoc || doc is LoadedDocument.BookDoc
    val editable = ready?.format?.editable == true
    val docUri = vm.currentUri ?: ""

    // System brightness for the HUD slider display
    val systemBrightness = remember {
        runCatching {
            Settings.System.getFloat(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        }.getOrDefault(1f)
    }

    // ── window effects ───────────────────────────────────────────────────────
    DisposableEffect(settings.keepScreenOn, activity) {
        val window = activity?.window
        if (settings.keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    DisposableEffect(brightness, activity) {
        val window = activity?.window
        window?.let {
            it.attributes = it.attributes.apply { screenBrightness = brightness ?: -1f }
        }
        onDispose {
            window?.let { w ->
                w.attributes = w.attributes.apply { screenBrightness = -1f }
            }
        }
    }

    DisposableEffect(settings.orientationLock, activity) {
        activity?.requestedOrientation = when (settings.orientationLock) {
            com.btcompany.btdocuments.data.settings.OrientationLock.PORTRAIT ->
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            com.btcompany.btdocuments.data.settings.OrientationLock.LANDSCAPE ->
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            com.btcompany.btdocuments.data.settings.OrientationLock.AUTO ->
                // Follow the system rotation setting (no forced sensor override)
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    val immersive = settings.keepFullscreen && !hudVisible
    DisposableEffect(immersive, activity) {
        val window = activity?.window ?: return@DisposableEffect onDispose { }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (immersive) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }

    // ── back ─────────────────────────────────────────────────────────────────
    BackHandler {
        if (editMode && editDirty) confirmDiscard = true else onBack()
    }

    // ── messages ─────────────────────────────────────────────────────────────
    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        vm.dismissMessage()
        snackbar.showSnackbar(m)
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Your edits to this document have not been saved.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    vm.setEditMode(false)
                }) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") }
            },
        )
    }

    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(
            Modifier
                .fillMaxSize()
                .then(if (!immersive) Modifier.navigationBarsPadding() else Modifier),
        ) {
            // ── top bar ──────────────────────────────────────────────────────
            if (!immersive || hudVisible) {
                ViewerTopBar(
                    title = ready?.title ?: "BT Documents",
                    colors = colors,
                    editMode = editMode,
                    editable = editable,
                    saving = saving,
                    canSearch = supportsSearch,
                    searchActive = searchActive,
                    onBack = {
                        if (editMode && editDirty) confirmDiscard = true else onBack()
                    },
                    onToggleSearch = {
                        searchActive = !searchActive
                        if (!searchActive) vm.clearSearch()
                    },
                    onToggleEdit = { vm.setEditMode(!editMode) },
                    onCancelEdit = {
                        if (editDirty) confirmDiscard = true else vm.setEditMode(false)
                    },
                    onSave = vm::saveEdits,
                    menuOpen = menuOpen,
                    onMenuOpen = { menuOpen = true },
                    onMenuClose = { menuOpen = false },
                    showPageJump = doc is LoadedDocument.PdfDoc,
                    onReadingControls = { vm.toggleHud() },
                    onPageJump = { vm.showPageJump() },
                )
            }

            // ── search row ───────────────────────────────────────────────────
            if (searchActive && ready != null && supportsSearch && !editMode) {
                SearchRow(
                    query = searchQuery,
                    colors = colors,
                    resultCount = searchResults.size,
                    currentIndex = if (searchResults.isEmpty()) 0 else searchIndex + 1,
                    onQuery = vm::onSearchQuery,
                    onNext = vm::nextSearchResult,
                    onPrev = vm::prevSearchResult,
                    onClose = {
                        searchActive = false
                        vm.clearSearch()
                    },
                )
            }

            // ── content ──────────────────────────────────────────────────────
            val tapModifier = if (editMode) Modifier else Modifier.pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (isCenterTap(offset, size.width.toFloat(), size.height.toFloat())) {
                        vm.toggleHud()
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth().then(tapModifier)) {
                when (val s = state) {
                    ViewerUiState.Loading -> LoadingView(colors)

                    is ViewerUiState.Error -> ErrorView(
                        message = s.message,
                        colors = colors,
                        onRetry = vm::retry,
                        onBack = onBack,
                    )

                    is ViewerUiState.Ready -> {
                        if (editMode && editText != null) {
                            EditArea(
                                text = editText ?: "",
                                colors = colors,
                                fontSizeSp = settings.fontSizeSp,
                                onChange = vm::onEditTextChange,
                            )
                        } else {
                            when (val d = s.doc) {
                                is LoadedDocument.PdfDoc -> PdfViewer(
                                    uri = d.uri,
                                    initialPage = ViewerViewModel.parsePage(s.initialAnchor),
                                    colors = colors,
                                    verticalScroll = pdfVertical,
                                    pageJumpVisible = pageJumpVisible,
                                    onPageJumpDismiss = vm::hidePageJump,
                                    onProgress = vm::reportProgress,
                                )

                                is LoadedDocument.SheetsDoc -> SheetGrid(
                                    sheets = d.sheets,
                                    colors = colors,
                                    initialAnchor = s.initialAnchor,
                                    onProgress = vm::reportProgress,
                                )

                                is LoadedDocument.SlidesDoc -> SlideViewer(
                                    doc = d,
                                    uri = docUri,
                                    colors = colors,
                                    settings = settings,
                                    initialFraction = ViewerViewModel.parseFraction(s.initialAnchor),
                                    onProgress = vm::reportProgress,
                                )

                                is LoadedDocument.TextDoc -> TextReader(
                                    blocks = d.blocks,
                                    colors = colors,
                                    settings = settings,
                                    initialAnchor = s.initialAnchor,
                                    scrollTarget = scrollTarget,
                                    onScrollTargetConsumed = vm::consumeScrollTarget,
                                    onProgress = vm::reportProgress,
                                )

                                is LoadedDocument.BookDoc -> {
                                    val totalChapters = d.book.chapters.size
                                    Column(Modifier.fillMaxSize()) {
                                        Box(Modifier.weight(1f)) {
                                            TextReader(
                                                blocks = chapterBlocks,
                                                colors = colors,
                                                settings = settings,
                                                initialAnchor = s.initialAnchor,
                                                scrollTarget = scrollTarget,
                                                onScrollTargetConsumed = vm::consumeScrollTarget,
                                                onProgress = vm::reportProgress,
                                                sourceUri = docUri,
                                                chapterIndex = chapterIndex,
                                                totalChapters = totalChapters,
                                            )
                                            if (chapterLoading) {
                                                Box(
                                                    Modifier
                                                        .align(Alignment.TopCenter)
                                                        .padding(top = 12.dp)
                                                        .background(
                                                            colors.surface,
                                                            androidx.compose.foundation.shape.RoundedCornerShape(50),
                                                        )
                                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                                ) {
                                                    Text(
                                                        "Loading chapter…",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = colors.secondaryText,
                                                    )
                                                }
                                            }
                                        }
                                        if (totalChapters > 1) {
                                            ChapterBar(
                                                colors = colors,
                                                index = chapterIndex,
                                                total = totalChapters,
                                                title = d.book.chapters.getOrNull(chapterIndex)?.title ?: "",
                                                immersive = immersive,
                                                onPrev = { vm.loadChapter(chapterIndex - 1) },
                                                onNext = { vm.loadChapter(chapterIndex + 1) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ── reading HUD ──────────────────────────────────────────────
                ReaderHud(
                    visible = hudVisible && ready != null && !editMode,
                    colors = colors,
                    settings = settings,
                    brightness = brightness,
                    systemBrightness = systemBrightness,
                    onBrightness = vm::setBrightness,
                    onTheme = vm::setReaderTheme,
                    onFontSize = vm::setFontSize,
                    onLineHeight = vm::setLineHeight,
                    onMargin = vm::setMargin,
                    onReflow = vm::setReflow,
                    onOrientation = vm::setOrientationLock,
                    onFullscreen = vm::setFullscreen,
                    onDismiss = vm::hideHud,
                    pdfControls = doc is LoadedDocument.PdfDoc,
                    pdfVertical = pdfVertical,
                    onPdfVertical = vm::setPdfScrollVertical,
                    onGoToPage = {
                        vm.hideHud()
                        vm.showPageJump()
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .then(if (immersive) Modifier.navigationBarsPadding() else Modifier),
                )
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun ViewerTopBar(
    title: String,
    colors: com.btcompany.btdocuments.ui.theme.ReaderColors,
    editMode: Boolean,
    editable: Boolean,
    saving: Boolean,
    canSearch: Boolean,
    searchActive: Boolean,
    onBack: () -> Unit,
    onToggleSearch: () -> Unit,
    onToggleEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onSave: () -> Unit,
    menuOpen: Boolean,
    onMenuOpen: () -> Unit,
    onMenuClose: () -> Unit,
    showPageJump: Boolean,
    onReadingControls: () -> Unit,
    onPageJump: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.text)
        }
        Text(
            title,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        if (editMode) {
            IconButton(onClick = onCancelEdit) {
                Icon(Icons.Outlined.Close, contentDescription = "Cancel edits", tint = colors.text)
            }
            IconButton(onClick = onSave, enabled = !saving) {
                if (saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = colors.accent,
                    )
                } else {
                    Icon(Icons.Filled.Check, contentDescription = "Save", tint = colors.accent)
                }
            }
        } else {
            if (canSearch) {
                IconButton(onClick = onToggleSearch) {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = "Search",
                        tint = if (searchActive) colors.accent else colors.text,
                    )
                }
            }
            if (editable) {
                IconButton(onClick = onToggleEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit", tint = colors.text)
                }
            }
            Box {
                IconButton(onClick = onMenuOpen) {
                    Icon(
                        androidx.compose.material.icons.Icons.Filled.MoreVert,
                        contentDescription = "More options",
                        tint = colors.text,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = onMenuClose) {
                    DropdownMenuItem(
                        text = { Text("Reading controls") },
                        onClick = {
                            onMenuClose()
                            onReadingControls()
                        },
                    )
                    if (showPageJump) {
                        DropdownMenuItem(
                            text = { Text("Go to page") },
                            onClick = {
                                onMenuClose()
                                onPageJump()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchRow(
    query: String,
    colors: com.btcompany.btdocuments.ui.theme.ReaderColors,
    resultCount: Int,
    currentIndex: Int,
    onQuery: (String) -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.weight(1f),
            placeholder = { Text("Search…", color = colors.secondaryText) },
            singleLine = true,
            textStyle = TextStyle(color = colors.text, fontSize = 15.sp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.accent,
                cursorColor = colors.accent,
                focusedContainerColor = colors.background,
                unfocusedContainerColor = colors.background,
            ),
        )
        if (query.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                if (resultCount > 0) "$currentIndex/$resultCount" else "0/0",
                style = MaterialTheme.typography.labelMedium,
                color = colors.secondaryText,
            )
            IconButton(onClick = onPrev, enabled = resultCount > 0) {
                Icon(
                    androidx.compose.material.icons.Icons.Filled.KeyboardArrowUp,
                    contentDescription = "Previous match",
                    tint = colors.text,
                )
            }
            IconButton(onClick = onNext, enabled = resultCount > 0) {
                Icon(
                    androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Next match",
                    tint = colors.text,
                )
            }
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Outlined.Close, contentDescription = "Close search", tint = colors.text)
        }
    }
}

@Composable
private fun EditArea(
    text: String,
    colors: com.btcompany.btdocuments.ui.theme.ReaderColors,
    fontSizeSp: Int,
    onChange: (String) -> Unit,
) {
    Box(Modifier.fillMaxSize().background(colors.background)) {
        BasicTextField(
            value = text,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            textStyle = TextStyle(
                color = colors.text,
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp * 1.5).sp,
            ),
            cursorBrush = SolidColor(colors.accent),
            decorationBox = { inner ->
                Box(Modifier.fillMaxSize()) {
                    if (text.isEmpty()) {
                        Text(
                            "Start editing…",
                            color = colors.secondaryText,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    inner()
                }
            },
        )
        Text(
            "Edit mode · tap Save to write changes",
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
                .background(colors.surface, androidx.compose.foundation.shape.RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = colors.secondaryText,
        )
    }
}

@Composable
private fun LoadingView(colors: com.btcompany.btdocuments.ui.theme.ReaderColors) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = colors.accent)
        Spacer(Modifier.height(14.dp))
        Text("Opening document…", color = colors.secondaryText, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ErrorView(
    message: String,
    colors: com.btcompany.btdocuments.ui.theme.ReaderColors,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        Modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Outlined.ErrorOutline,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = colors.secondaryText,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            message,
            color = colors.text,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = onBack) { Text("Back") }
            TextButton(onClick = onRetry) { Text("Try again", color = colors.accent) }
        }
    }
}

@Composable
private fun ChapterBar(
    colors: com.btcompany.btdocuments.ui.theme.ReaderColors,
    index: Int,
    total: Int,
    title: String,
    immersive: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .then(if (immersive) Modifier.navigationBarsPadding() else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrev, enabled = index > 0) {
            Icon(
                androidx.compose.material.icons.Icons.Filled.KeyboardArrowLeft,
                contentDescription = "Previous chapter",
                tint = if (index > 0) colors.text else colors.secondaryText.copy(alpha = 0.4f),
            )
        }
        Column(
            Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Chapter ${index + 1} of $total",
                style = MaterialTheme.typography.labelMedium,
                color = colors.secondaryText,
            )
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onNext, enabled = index < total - 1) {
            Icon(
                androidx.compose.material.icons.Icons.Filled.KeyboardArrowRight,
                contentDescription = "Next chapter",
                tint = if (index < total - 1) colors.text else colors.secondaryText.copy(alpha = 0.4f),
            )
        }
    }
}
