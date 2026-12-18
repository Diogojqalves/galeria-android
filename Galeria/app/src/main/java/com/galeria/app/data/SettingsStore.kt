package com.galeria.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "galeria_settings")

/** Locally persisted settings and app-created (possibly empty) albums. */
class SettingsStore(context: Context) {
    private val store = context.applicationContext.dataStore

    val gridColumns: Flow<Int> = store.data
        .map { it[KEY_COLUMNS] ?: DEFAULT_COLUMNS }
        .distinctUntilChanged()

    suspend fun setGridColumns(columns: Int) {
        store.edit { it[KEY_COLUMNS] = columns }
    }

    val pendingAlbums: Flow<List<PendingAlbum>> = store.data
        .map { prefs -> prefs[KEY_PENDING].orEmpty().mapNotNull(::decode).sortedBy { it.createdAt } }
        .distinctUntilChanged()

    suspend fun addPendingAlbum(album: PendingAlbum) {
        store.edit { prefs -> prefs[KEY_PENDING] = prefs[KEY_PENDING].orEmpty() + encode(album) }
    }

    suspend fun removePendingAlbums(keys: Set<String>) {
        if (keys.isEmpty()) return
        store.edit { prefs ->
            prefs[KEY_PENDING] = prefs[KEY_PENDING].orEmpty().filterNot { decode(it)?.key in keys }.toSet()
        }
    }

    private fun encode(a: PendingAlbum) = listOf(a.name, a.volumeName, a.relativePath, a.createdAt.toString())
        .joinToString(SEP)

    private fun decode(s: String): PendingAlbum? {
        val parts = s.split(SEP)
        if (parts.size != 4) return null
        return PendingAlbum(parts[0], parts[1], parts[2], parts[3].toLongOrNull() ?: 0L)
    }

    companion object {
        const val DEFAULT_COLUMNS = 4
        val COLUMN_STEPS = listOf(2, 3, 4, 6, 8)
        private const val SEP = "\u0001"
        private val KEY_COLUMNS = intPreferencesKey("grid_columns")
        private val KEY_PENDING = stringSetPreferencesKey("pending_albums")
    }
}
