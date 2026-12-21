package com.btcompany.btdocuments.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Reading comfort themes. */
enum class ReaderTheme { DAY, SEPAIA, DARK, AMOLED }

/** Reader screen-orientation lock. */
enum class OrientationLock { AUTO, PORTRAIT, LANDSCAPE }

/** Global app settings, persisted with Preferences DataStore (tiny & fast). */
data class AppSettings(
    /** "Open documents in View Mode by default" — ON by default (spec). */
    val viewModeByDefault: Boolean = true,
    val readerTheme: ReaderTheme = ReaderTheme.DAY,
    val fontSizeSp: Int = 17,
    val lineHeight: Float = 1.5f,
    val marginDp: Int = 18,
    val reflow: Boolean = true,
    val keepScreenOn: Boolean = true,
    val orientationLock: OrientationLock = OrientationLock.AUTO,
    val keepFullscreen: Boolean = false,
)

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "bt_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val VIEW_MODE_BY_DEFAULT = booleanPreferencesKey("view_mode_by_default")
        val READER_THEME = stringPreferencesKey("reader_theme")
        val FONT_SIZE = intPreferencesKey("font_size_sp")
        val LINE_HEIGHT = floatPreferencesKey("line_height")
        val MARGIN_DP = intPreferencesKey("margin_dp")
        val REFLOW = booleanPreferencesKey("reflow")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val ORIENTATION = stringPreferencesKey("orientation_lock")
        val FULLSCREEN = booleanPreferencesKey("fullscreen_reader")
    }

    val settings: Flow<AppSettings> = context.settingsStore.data.map { p ->
        AppSettings(
            viewModeByDefault = p[Keys.VIEW_MODE_BY_DEFAULT] ?: true,
            readerTheme = p[Keys.READER_THEME]?.let { runCatching { ReaderTheme.valueOf(it) }.getOrNull() }
                ?: ReaderTheme.DAY,
            fontSizeSp = p[Keys.FONT_SIZE] ?: 17,
            lineHeight = p[Keys.LINE_HEIGHT] ?: 1.5f,
            marginDp = p[Keys.MARGIN_DP] ?: 18,
            reflow = p[Keys.REFLOW] ?: true,
            keepScreenOn = p[Keys.KEEP_SCREEN_ON] ?: true,
            orientationLock = p[Keys.ORIENTATION]?.let { runCatching { OrientationLock.valueOf(it) }.getOrNull() }
                ?: OrientationLock.AUTO,
            keepFullscreen = p[Keys.FULLSCREEN] ?: false,
        )
    }

    suspend fun setViewModeByDefault(value: Boolean) =
        context.settingsStore.edit { it[Keys.VIEW_MODE_BY_DEFAULT] = value }

    suspend fun setReaderTheme(value: ReaderTheme) =
        context.settingsStore.edit { it[Keys.READER_THEME] = value.name }

    suspend fun setFontSize(value: Int) =
        context.settingsStore.edit { it[Keys.FONT_SIZE] = value.coerceIn(12, 34) }

    suspend fun setLineHeight(value: Float) =
        context.settingsStore.edit { it[Keys.LINE_HEIGHT] = value.coerceIn(1.0f, 2.4f) }

    suspend fun setMargin(value: Int) =
        context.settingsStore.edit { it[Keys.MARGIN_DP] = value.coerceIn(0, 48) }

    suspend fun setReflow(value: Boolean) =
        context.settingsStore.edit { it[Keys.REFLOW] = value }

    suspend fun setKeepScreenOn(value: Boolean) =
        context.settingsStore.edit { it[Keys.KEEP_SCREEN_ON] = value }

    suspend fun setOrientationLock(value: OrientationLock) =
        context.settingsStore.edit { it[Keys.ORIENTATION] = value.name }

    suspend fun setKeepFullscreen(value: Boolean) =
        context.settingsStore.edit { it[Keys.FULLSCREEN] = value }
}
