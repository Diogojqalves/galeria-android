package com.galeria.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.organizeStore: DataStore<Preferences> by preferencesDataStore(name = "galeria_organize")

/** Sort orders, custom album order, hidden albums and recent searches. */
data class OrganizePrefs(
    val photoSort: PhotoSort = PhotoSort(),
    val albumSort: AlbumSort = AlbumSort.CUSTOM,
    /** Album keys in the user's custom order. */
    val albumOrder: List<String> = emptyList(),
    /** Album keys hidden from "Imagens" and "Álbuns". */
    val hiddenAlbums: Set<String> = emptySet(),
    val recentSearches: List<String> = emptyList(),
)

class OrganizeStore(context: Context) {
    private val store = context.applicationContext.organizeStore

    val prefs: Flow<OrganizePrefs> = store.data.map { p ->
        OrganizePrefs(
            photoSort = PhotoSort.decode(p[KEY_PHOTO_SORT]),
            albumSort = AlbumSort.entries.firstOrNull { it.name == p[KEY_ALBUM_SORT] } ?: AlbumSort.CUSTOM,
            albumOrder = p[KEY_ALBUM_ORDER].splitList(),
            hiddenAlbums = p[KEY_HIDDEN].orEmpty(),
            recentSearches = p[KEY_RECENT].splitList(),
        )
    }.distinctUntilChanged()

    suspend fun setPhotoSort(sort: PhotoSort) = store.edit { it[KEY_PHOTO_SORT] = sort.encode() }
    suspend fun setAlbumSort(sort: AlbumSort) = store.edit { it[KEY_ALBUM_SORT] = sort.name }
    suspend fun setAlbumOrder(keys: List<String>) = store.edit { it[KEY_ALBUM_ORDER] = keys.joinToString(SEP) }

    suspend fun setHidden(key: String, hidden: Boolean) = store.edit {
        val cur = it[KEY_HIDDEN].orEmpty()
        it[KEY_HIDDEN] = if (hidden) cur + key else cur - key
    }

    /** After an album rename, keep its position and hidden state. */
    suspend fun renameAlbumKey(old: String, new: String) = store.edit { p ->
        p[KEY_ALBUM_ORDER]?.let { s -> p[KEY_ALBUM_ORDER] = s.splitList().map { if (it == old) new else it }.joinToString(SEP) }
        val hidden = p[KEY_HIDDEN].orEmpty()
        if (old in hidden) p[KEY_HIDDEN] = hidden - old + new
    }

    suspend fun addRecentSearch(query: String) = store.edit {
        it[KEY_RECENT] = addRecentSearch(it[KEY_RECENT].splitList(), query).joinToString(SEP)
    }

    suspend fun removeRecentSearch(query: String) = store.edit {
        it[KEY_RECENT] = it[KEY_RECENT].splitList().filterNot { q -> q == query }.joinToString(SEP)
    }

    suspend fun clearRecentSearches() = store.edit { it.remove(KEY_RECENT) }

    private fun String?.splitList(): List<String> = if (isNullOrEmpty()) emptyList() else split(SEP)

    companion object {
        private const val SEP = "\u0001"
        private val KEY_PHOTO_SORT = stringPreferencesKey("photo_sort")
        private val KEY_ALBUM_SORT = stringPreferencesKey("album_sort")
        private val KEY_ALBUM_ORDER = stringPreferencesKey("album_order")
        private val KEY_HIDDEN = stringSetPreferencesKey("hidden_albums")
        private val KEY_RECENT = stringPreferencesKey("recent_searches")
    }
}
