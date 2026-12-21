package com.btcompany.btdocuments.data.progress

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * One tracked document: recent-file entry, pinned favorite, and reading position.
 * Persisted as a single JSON map — cheap enough for hundreds of entries and
 * avoids the KSP/Room overhead in keeping the APK tiny.
 */
@Serializable
data class ReadingEntry(
    val uri: String,
    val title: String,
    val format: String,
    val addedAt: Long = 0L,
    val lastOpened: Long = 0L,
    /** Normalized 0..1 reading progress. */
    val progress: Double = 0.0,
    /** Position anchor, format specific: "p=12" (PDF), "f=0.42" (text), "c=3&f=0.2" (books). */
    val anchor: String = "",
    val pinned: Boolean = false,
)

private val Context.progressStore: DataStore<Preferences> by preferencesDataStore(name = "bt_reading_progress")

class ReadingProgressRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object Keys {
        val ENTRIES = stringPreferencesKey("entries_json")
    }

    val entries: Flow<List<ReadingEntry>> = context.progressStore.data.map { prefs ->
        val raw = prefs[Keys.ENTRIES] ?: return@map emptyList()
        runCatching {
            json.decodeFromString<Map<String, ReadingEntry>>(raw).values
                .sortedWith(compareByDescending<ReadingEntry> { it.pinned }.thenByDescending { it.lastOpened })
        }.getOrDefault(emptyList())
    }

    /** Entries currently being read (progress > 0 or opened at least once), newest first. */
    val reading: Flow<List<ReadingEntry>> = entries.map { list ->
        list.filter { it.progress > 0.0 }.sortedByDescending { it.lastOpened }
    }

    suspend fun get(uri: String): ReadingEntry? {
        val raw = context.progressStore.data.first()[Keys.ENTRIES] ?: return null
        return runCatching { json.decodeFromString<Map<String, ReadingEntry>>(raw)[uri] }.getOrNull()
    }

    /** Registers a freshly opened document in Recents (keeps existing position/pin). */
    suspend fun touch(uri: String, title: String, format: String) {
        mutate { map ->
            val existing = map[uri]
            map + (uri to (existing ?: ReadingEntry(uri = uri, title = title, format = format, addedAt = now()))
                .copy(title = title, format = format, lastOpened = now()))
        }
    }

    suspend fun updateProgress(uri: String, progress: Double, anchor: String) {
        mutate { map ->
            val existing = map[uri] ?: return@mutate map
            map + (uri to existing.copy(
                progress = progress.coerceIn(0.0, 1.0),
                anchor = anchor,
                lastOpened = now(),
            ))
        }
    }

    suspend fun setPinned(uri: String, pinned: Boolean) {
        mutate { map ->
            val existing = map[uri] ?: return@mutate map
            map + (uri to existing.copy(pinned = pinned))
        }
    }

    suspend fun remove(uri: String) {
        mutate { it - uri }
    }

    suspend fun clearAll() {
        mutate { emptyMap() }
    }

    private suspend fun mutate(transform: (Map<String, ReadingEntry>) -> Map<String, ReadingEntry>) {
        context.progressStore.edit { prefs ->
            val current = prefs[Keys.ENTRIES]?.let { raw ->
                runCatching { json.decodeFromString<Map<String, ReadingEntry>>(raw) }.getOrDefault(emptyMap())
            } ?: emptyMap()
            prefs[Keys.ENTRIES] = json.encodeToString(transform(current))
        }
    }

    private fun now() = System.currentTimeMillis()
}
