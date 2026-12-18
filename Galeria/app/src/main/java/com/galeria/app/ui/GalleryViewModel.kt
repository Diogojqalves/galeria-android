package com.galeria.app.ui

import android.app.Application
import android.app.PendingIntent
import android.net.Uri
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.galeria.app.GaleriaApplication
import com.galeria.app.data.Album
import com.galeria.app.data.AlbumTarget
import com.galeria.app.data.MediaChange
import com.galeria.app.data.MediaFilter
import com.galeria.app.data.MediaGeneration
import com.galeria.app.data.needsReload
import com.galeria.app.data.PendingAlbum
import com.galeria.app.data.Photo
import com.galeria.app.data.SettingsStore
import com.galeria.app.data.StorageSource
import com.galeria.app.data.VolumeInfo
import com.galeria.app.data.applyFilter
import com.galeria.app.data.buildAlbums
import com.galeria.app.data.describeItems
import com.galeria.app.data.itemCount
import com.galeria.app.data.isExpired
import com.galeria.app.data.searchPhotos
import com.galeria.app.data.sortAlbums
import com.galeria.app.data.sortedFor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** Which list the viewer pages over. Encoded into the viewer route. */
sealed interface PhotoSource {
    data object All : PhotoSource
    data class AlbumOf(val key: String) : PhotoSource
    data object Trash : PhotoSource
    data object Favorites : PhotoSource
    data class Search(val query: String) : PhotoSource

    fun encode(): String = when (this) {
        All -> "all"
        is AlbumOf -> "album:$key"
        Trash -> "trash"
        Favorites -> "fav"
        is Search -> "search:$query"
    }

    companion object {
        fun decode(s: String): PhotoSource = when {
            s == "trash" -> Trash
            s == "fav" -> Favorites
            s.startsWith("album:") -> AlbumOf(s.removePrefix("album:"))
            s.startsWith("search:") -> Search(s.removePrefix("search:"))
            else -> All
        }
    }
}

/** A system consent dialog (trash / delete / write) the UI must launch. */
data class ConsentRequest(val id: Long, val intent: PendingIntent)

/** Snackbar message with an optional action. */
data class UiMessage(val text: String, val actionLabel: String? = null, val onAction: (() -> Unit)? = null)

/** runCatching that never swallows coroutine cancellation. */
inline fun <T> catching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (t: Throwable) {
    Result.failure(t)
}

private const val TAG = "GalleryViewModel"
private const val CHUNK = 500
private const val CHANGE_DEBOUNCE_MS = 250L
private const val DELETE_DEBOUNCE_MS = 60L


/**
 * Activity-scoped state shared by every screen (one MediaStore query feeds them all).
 * Media operations also live here (viewModelScope) so they survive rotation while a consent dialog is open.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class GalleryViewModel(app: Application) : AndroidViewModel(app) {
    private val galeria = app as GaleriaApplication
    val repository = galeria.repository
    private val settings = galeria.settings

    /** null until the UI reports the permission state (avoids flashing an empty grid). */
    private val hasPermission = MutableStateFlow<Boolean?>(null)
    private val refreshTrigger = MutableSharedFlow<MediaChange>(extraBufferCapacity = 1)

    /** Generation seen by the last photo query (see [onAppResumed]). */
    @Volatile private var lastGeneration: MediaGeneration? = null

    private val _volumes = MutableStateFlow<List<VolumeInfo>>(emptyList())
    val volumes: StateFlow<List<VolumeInfo>> = _volumes.asStateFlow()

    private val _filter = MutableStateFlow(MediaFilter())
    val filter: StateFlow<MediaFilter> = _filter.asStateFlow()

    private val _canManageMedia = MutableStateFlow(false)
    val canManageMedia: StateFlow<Boolean> = _canManageMedia.asStateFlow()

    /** Local date, updated at midnight and on resume (drives "Hoje"/"Ontem" and date filters). */
    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today.asStateFlow()

    private val messageChannel = Channel<UiMessage>(Channel.BUFFERED)
    val messages: Flow<UiMessage> = messageChannel.receiveAsFlow()

    // ------------------------------------------------------------------ queries

    /** One ContentObserver shared by every query. */
    /** True between the activity's ON_START and ON_STOP. */
    private val inForeground = MutableStateFlow(true)

    /**
     * Observer only while the app is visible (no background re-queries, saves battery); when it comes
     * back, [onAppResumed] compares MediaStore generations and catches up if anything changed.
     */
    private val mediaChanges = inForeground
        .flatMapLatest { visible -> if (visible) repository.changes() else emptyFlow() }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000))

    fun setForeground(visible: Boolean) {
        inForeground.value = visible
    }

    /** Emits on start, on MediaStore changes (debounced) and on manual refresh, while permission is held. */
    private val changeSignal: Flow<Boolean> = hasPermission.filterNotNull().distinctUntilChanged().flatMapLatest { granted ->
        if (!granted) flowOf(false)
        else merge(mediaChanges, refreshTrigger)
            // Bursts (a 50-photo download) collapse into one query; a delete shows up almost at once.
            .debounce { if (it.isDelete) DELETE_DEBOUNCE_MS else CHANGE_DEBOUNCE_MS }
            .onStart { emit(MediaChange(false)) }
            .map { true }
    }

    /** null = still loading. */
    val allPhotos: StateFlow<List<Photo>?> = changeSignal
        .mapLatest { granted ->
            refreshVolumesNow()
            if (granted) {
                // Snapshot first: a change racing with the query bumps the generation again.
                lastGeneration = withContext(Dispatchers.IO) { repository.generationSnapshot() }
                repository.queryPhotos()
            } else emptyList()
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Sort orders, custom album order, hidden albums, recent searches (DataStore). */
    val organize = com.galeria.app.data.OrganizeStore(app)
    val organizePrefs: StateFlow<com.galeria.app.data.OrganizePrefs> = organize.prefs
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.galeria.app.data.OrganizePrefs())
    private val photoSort = organizePrefs.map { it.photoSort }.distinctUntilChanged()
    private val hiddenAlbums = organizePrefs.map { it.hiddenAlbums }.distinctUntilChanged()

    /** Filtered and sorted, hidden albums included (album detail screens). */
    private val sortedFiltered: StateFlow<List<Photo>?> = combine(allPhotos, _filter, _today, photoSort) { photos, f, today, sort ->
        photos?.applyFilter(f, MediaStore.VOLUME_EXTERNAL_PRIMARY, today)?.sortedFor(sort)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** "Imagens": filtered, sorted, without hidden albums. */
    val filteredPhotos: StateFlow<List<Photo>?> = combine(sortedFiltered, hiddenAlbums) { photos, hidden ->
        if (hidden.isEmpty()) photos else photos?.filterNot { it.albumKey in hidden }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val mountedVolumeNames = _volumes.map { list -> list.map { it.name }.toSet() }.distinctUntilChanged()

    /** Albums respecting the storage part of the filter (dates only apply inside an album). */
    val albums: StateFlow<List<Album>?> = combine(
        allPhotos,
        _filter.map { it.storage }.distinctUntilChanged(),
        settings.pendingAlbums,
        mountedVolumeNames,
    ) { photos, storage, pending, mounted ->
        if (photos == null) return@combine null
        val scoped = photos.applyFilter(MediaFilter(storage = storage), MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val scopedPending = pending.filter {
            (mounted.isEmpty() || it.volumeName in mounted) && when (storage) {
                StorageSource.ALL -> true
                StorageSource.INTERNAL -> it.volumeName == MediaStore.VOLUME_EXTERNAL_PRIMARY
                StorageSource.SD_CARD -> it.volumeName != MediaStore.VOLUME_EXTERNAL_PRIMARY
            }
        }
        val (albums, _) = buildAlbums(scoped, scopedPending, MediaStore.VOLUME_EXTERNAL_PRIMARY)
        // Prune pending albums that now have real photos (checked against all photos, not the filter).
        val allKeys = photos.asSequence().map { it.albumKey }.toHashSet()
        val materialized = pending.filter { it.key in allKeys }.map { it.key }.toSet()
        if (materialized.isNotEmpty()) viewModelScope.launch { settings.removePendingAlbums(materialized) }
        albums.filter { mounted.isEmpty() || it.volumeName in mounted }
    }.combine(organizePrefs) { list, prefs ->
        list?.filterNot { it.key in prefs.hiddenAlbums }?.let { sortAlbums(it, prefs.albumSort, prefs.albumOrder) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Every album on mounted volumes regardless of filter (move/copy targets, name validation). */
    val allAlbums: StateFlow<List<Album>> = combine(allPhotos, settings.pendingAlbums, mountedVolumeNames) { photos, pending, mounted ->
        buildAlbums(photos.orEmpty(), pending, MediaStore.VOLUME_EXTERNAL_PRIMARY).first
            .filter { mounted.isEmpty() || it.volumeName in mounted }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Raw trash query, including items whose 30 days already passed (the system purges lazily). */
    private val trashRaw: StateFlow<List<Photo>?> = changeSignal
        .mapLatest { granted -> if (granted) repository.queryTrash() else emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val trash: StateFlow<List<Photo>?> = trashRaw
        .map { list -> list?.filterNot { it.isExpired() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Trashed items past DATE_EXPIRES that the system has not removed yet. */
    val expiredTrash: StateFlow<List<Photo>> = trashRaw
        .map { list -> list.orEmpty().filter { it.isExpired() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val gridColumns: StateFlow<Int> = settings.gridColumns
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsStore.DEFAULT_COLUMNS)

    fun photosFor(source: PhotoSource): Flow<List<Photo>?> = when (source) {
        PhotoSource.All -> filteredPhotos
        is PhotoSource.AlbumOf -> sortedFiltered.map { list -> list?.filter { it.albumKey == source.key } }
        PhotoSource.Trash -> trash
        PhotoSource.Favorites -> filteredPhotos.map { list -> list?.filter { it.isFavorite } }
        is PhotoSource.Search -> combine(allPhotos, hiddenAlbums, photoSort) { list, hidden, sort ->
            list?.let { all -> searchPhotos(all.filterNot { it.albumKey in hidden }, source.query).sortedFor(sort) }
        }.flowOn(Dispatchers.Default)
    }

    fun albumFlow(key: String): Flow<Album?> = allAlbums.map { list -> list.firstOrNull { it.key == key } }

    private var purgedAtStart = false

    fun onPermissionChanged(granted: Boolean) {
        hasPermission.value = granted
        if (granted && !purgedAtStart) {
            purgedAtStart = true
            viewModelScope.launch { purgeExpiredSilently() }
        }
    }

    /** Forces a re-query (after our own operations, permission changes, SD mount/unmount). */
    fun refresh() {
        _canManageMedia.value = repository.canManageMedia()
        _today.value = LocalDate.now()
        refreshTrigger.tryEmit(MediaChange(true))
    }

    /**
     * On resume: re-query only if MediaStore's generation changed since the last query (e.g. WhatsApp
     * deleted or received media while we were in the background); otherwise nothing is reloaded.
     * [forceReload] is used with Android 14 partial access, where re-selecting photos changes what we
     * can see without changing the generation.
     */
    fun onAppResumed(forceReload: Boolean = false) {
        _canManageMedia.value = repository.canManageMedia()
        _today.value = LocalDate.now()
        viewModelScope.launch {
            val now = withContext(Dispatchers.IO) { repository.generationSnapshot() }
            if (forceReload || needsReload(lastGeneration, now)) refreshTrigger.tryEmit(MediaChange(true))
        }
    }

    private suspend fun refreshVolumesNow() {
        val v = withContext(Dispatchers.IO) { catching { repository.volumes() }.getOrDefault(emptyList()) }
        _volumes.value = v
    }

    fun setFilter(filter: MediaFilter) {
        _filter.value = filter
    }

    fun setGridColumns(columns: Int) {
        viewModelScope.launch { settings.setGridColumns(columns) }
    }

    fun createPendingAlbum(album: PendingAlbum) {
        viewModelScope.launch { settings.addPendingAlbum(album) }
    }

    fun removePendingAlbum(key: String) {
        viewModelScope.launch { settings.removePendingAlbums(setOf(key)) }
    }

    fun showMessage(text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        messageChannel.trySend(UiMessage(text, actionLabel, onAction))
    }

    // ------------------------------------------------------------------ consent bridge

    private val _consent = MutableStateFlow<ConsentRequest?>(null)
    val consent: StateFlow<ConsentRequest?> = _consent.asStateFlow()
    private var consentDeferred: CompletableDeferred<Boolean>? = null
    private val consentMutex = Mutex()
    private var nextConsentId = 1L

    private suspend fun requestConsent(intent: PendingIntent): Boolean = consentMutex.withLock {
        val deferred = CompletableDeferred<Boolean>()
        consentDeferred = deferred
        _consent.value = ConsentRequest(nextConsentId++, intent)
        try {
            deferred.await()
        } finally {
            _consent.value = null
            consentDeferred = null
        }
    }

    /** Called by the UI with the system dialog's result (also after an activity recreation). */
    fun onConsentResult(id: Long, ok: Boolean) {
        if (_consent.value?.id == id) consentDeferred?.complete(ok)
    }

    /** Runs consent requests in chunks; returns the photos whose chunk was approved. */
    internal suspend fun requestChunked(photos: List<Photo>, build: (List<Uri>) -> PendingIntent): List<Photo> {
        val done = ArrayList<Photo>()
        for (chunk in photos.chunked(CHUNK)) {
            val ok = catching { requestConsent(build(chunk.map { it.uri })) }
                .onFailure { Log.w(TAG, "Consent request failed", it) }
                .getOrDefault(false)
            if (!ok) break
            done += chunk
        }
        refresh()
        return done
    }

    private fun partialNote(done: Int, total: Int) = if (done in 1 until total) " (${itemCount(total - done)} por processar)" else ""

    // ------------------------------------------------------------------ operations

    /** Moves to the Reciclagem (recoverable for 30 days). [onDone] gets the ids actually processed. */
    fun trash(photos: List<Photo>, onDone: (Set<Long>) -> Unit = {}) {
        viewModelScope.launch {
            val done = if (photos.isEmpty()) emptyList() else requestChunked(photos) { repository.trashRequest(it, true) }
            onDone(done.map { it.id }.toSet())
            if (done.isNotEmpty()) {
                showMessage(
                    "${describeItems(done, "movid")} para a Reciclagem" + partialNote(done.size, photos.size),
                    actionLabel = "Anular",
                    onAction = { restore(done) },
                )
            }
        }
    }

    fun restore(photos: List<Photo>, onDone: (Set<Long>) -> Unit = {}) {
        viewModelScope.launch {
            val done = if (photos.isEmpty()) emptyList() else requestChunked(photos) { repository.trashRequest(it, false) }
            onDone(done.map { it.id }.toSet())
            if (done.isNotEmpty()) {
                showMessage(describeItems(done, "restaurad") + partialNote(done.size, photos.size))
            }
        }
    }

    fun deleteForever(photos: List<Photo>, onDone: (Set<Long>) -> Unit = {}) {
        viewModelScope.launch {
            val done = if (photos.isEmpty()) emptyList() else requestChunked(photos) { repository.deleteRequest(it) }
            onDone(done.map { it.id }.toSet())
            if (done.isNotEmpty()) {
                showMessage(
                    "${describeItems(done, "eliminad")} permanentemente" + partialNote(done.size, photos.size),
                )
            }
        }
    }

    fun copy(photos: List<Photo>, target: AlbumTarget, onDone: (Set<Long>) -> Unit = {}) {
        viewModelScope.launch {
            val done = HashSet<Long>()
            val copiedItems = ArrayList<Photo>()
            for (p in photos) {
                catching { repository.copy(p, target) }
                    .onSuccess { done += p.id; copiedItems += p }
                    .onFailure { Log.w(TAG, "Copy failed: ${p.uri}", it) }
            }
            onDone(done)
            val failed = photos.size - done.size
            showMessage(
                "${describeItems(copiedItems, "copiad")} para \"${target.name}\"" +
                    if (failed > 0) " · ${itemCount(failed)} com erro" else "",
            )
        }
    }

    /**
     * Same volume: write consent + RELATIVE_PATH update (the file is moved on disk).
     * Different volume (memória interna ↔ cartão SD): copy, then send the originals to the Reciclagem.
     */
    fun move(photos: List<Photo>, target: AlbumTarget, onDone: (Set<Long>) -> Unit = {}) {
        viewModelScope.launch {
            val toMove = photos.filter { it.albumKey != target.key }
            if (toMove.isEmpty()) {
                onDone(photos.map { it.id }.toSet())
                showMessage("Os itens já estão em \"${target.name}\"")
                return@launch
            }
            val (sameVolume, otherVolume) = toMove.partition { it.volumeName == target.volumeName }
            val moved = HashSet<Long>()
            var failed = 0
            var copiedKept = 0
            val keptItems = ArrayList<Photo>()
            if (sameVolume.isNotEmpty()) {
                val granted = requestChunked(sameVolume) { repository.writeRequest(it) }
                val ok = repository.applyMove(granted, target)
                moved += ok.map { it.id }
                failed += sameVolume.size - ok.size
            }
            if (otherVolume.isNotEmpty()) {
                val copied = ArrayList<Photo>()
                for (p in otherVolume) {
                    catching { repository.copy(p, target) }
                        .onSuccess { copied += p }
                        .onFailure { Log.w(TAG, "Cross-volume copy failed: ${p.uri}", it); failed++ }
                }
                if (copied.isNotEmpty()) {
                    // Originals go to the Reciclagem so nothing is lost if something went wrong.
                    val trashed = requestChunked(copied) { repository.trashRequest(it, true) }
                    moved += trashed.map { it.id }
                    copiedKept = copied.size - trashed.size
                    val trashedIds = trashed.map { it.id }.toSet()
                    keptItems += copied.filter { it.id !in trashedIds }
                }
            }
            onDone(moved)
            val movedItems = toMove.filter { it.id in moved }
            val text = buildString {
                if (moved.isNotEmpty() || copiedKept == 0) {
                    append("${describeItems(movedItems, "movid")} para \"${target.name}\"")
                }
                if (copiedKept > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("${describeItems(keptItems, "copiad")}; originais mantidos")
                }
                if (failed > 0) append(" · ${itemCount(failed)} com erro")
                if (otherVolume.isNotEmpty() && moved.isNotEmpty()) append(". Os originais ficaram na Reciclagem.")
            }
            showMessage(text)
        }
    }

    /** At start-up, with "Gestão de multimédia" granted, expired trash is deleted without any dialog. */
    private suspend fun purgeExpiredSilently() {
        if (!repository.canManageMedia()) return
        val expired = catching { repository.queryTrash() }.getOrDefault(emptyList()).filter { it.isExpired() }
        if (expired.isEmpty()) return
        val done = requestChunked(expired) { repository.deleteRequest(it) }
        if (done.isNotEmpty()) {
            showMessage("${if (done.size == 1) "1 item expirado foi eliminado" else "${done.size} itens expirados foram eliminados"} da Reciclagem")
        }
    }

    /** Deletes expired trash (from the Reciclagem screen, after explaining it to the user). */
    fun purgeExpired() {
        viewModelScope.launch {
            val expired = expiredTrash.value.ifEmpty { trashRaw.filterNotNull().first().filter { it.isExpired() } }
            if (expired.isNotEmpty()) deleteForever(expired)
        }
    }

    // ------------------------------------------------------------------ SD card + midnight

    private val storageManager = app.getSystemService(StorageManager::class.java)
    private val volumeCallback = object : StorageManager.StorageVolumeCallback() {
        override fun onStateChanged(volume: StorageVolume) {
            refresh()
            // MediaStore may need a moment to attach/detach the volume after (un)mount.
            viewModelScope.launch { delay(2_000); refresh() }
        }
    }

    init {
        _canManageMedia.value = repository.canManageMedia()
        catching { storageManager?.registerStorageVolumeCallback(app.mainExecutor, volumeCallback) }
            .onFailure { Log.w(TAG, "Cannot observe storage volumes", it) }
        viewModelScope.launch {
            while (true) {
                val now = LocalDateTime.now()
                val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay()
                delay(Duration.between(now, nextMidnight).toMillis() + 1_000)
                _today.value = LocalDate.now()
            }
        }
    }

    override fun onCleared() {
        catching { storageManager?.unregisterStorageVolumeCallback(volumeCallback) }
        super.onCleared()
    }
}
