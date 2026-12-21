package com.btcompany.btdocuments.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.btcompany.btdocuments.BTApp
import com.btcompany.btdocuments.data.settings.AppSettings
import com.btcompany.btdocuments.data.settings.OrientationLock
import com.btcompany.btdocuments.data.settings.ReaderTheme
import com.btcompany.btdocuments.domain.pdf.cacheDirSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val cacheBytes: Long = 0L,
    val message: String? = null,
)

class SettingsViewModel(private val app: BTApp) : ViewModel() {

    private val message = MutableStateFlow<String?>(null)
    private val cacheBytes = MutableStateFlow(0L)

    val uiState: StateFlow<SettingsUiState> = combine(
        app.container.settings.settings, cacheBytes, message,
    ) { settings, cache, msg ->
        SettingsUiState(settings, cache, msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    init {
        refreshCacheSize()
    }

    fun setViewModeByDefault(value: Boolean) = launch { app.container.settings.setViewModeByDefault(value) }
    fun setReaderTheme(value: ReaderTheme) = launch { app.container.settings.setReaderTheme(value) }
    fun setFontSize(value: Int) = launch { app.container.settings.setFontSize(value) }
    fun setLineHeight(value: Float) = launch { app.container.settings.setLineHeight(value) }
    fun setMargin(value: Int) = launch { app.container.settings.setMargin(value) }
    fun setReflow(value: Boolean) = launch { app.container.settings.setReflow(value) }
    fun setKeepScreenOn(value: Boolean) = launch { app.container.settings.setKeepScreenOn(value) }
    fun setOrientationLock(value: OrientationLock) = launch { app.container.settings.setOrientationLock(value) }
    fun setFullscreen(value: Boolean) = launch { app.container.settings.setKeepFullscreen(value) }

    fun clearMessage() {
        message.value = null
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val size = withContext(Dispatchers.IO) { cacheDirSize(app.cacheDir) }
            cacheBytes.value = size
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            app.container.pdfCache.clear()
            val freed = withContext(Dispatchers.IO) {
                val size = cacheDirSize(app.cacheDir)
                app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                size
            }
            cacheBytes.value = 0L
            message.value = "Cache cleared · ${formatBytes(freed)} freed"
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        fun formatBytes(bytes: Long): String = when {
            bytes >= 1 shl 20 -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1 shl 10 -> String.format("%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
