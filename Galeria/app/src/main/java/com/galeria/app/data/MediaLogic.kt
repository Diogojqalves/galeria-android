package com.galeria.app.data

import java.text.Collator
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure helpers (no Android dependencies beyond data classes) so they are unit-testable. */

val PT_LOCALE: Locale = Locale.forLanguageTag("pt-PT")

fun LocalDate.toDayKey(): Int = year * 10000 + monthValue * 100 + dayOfMonth
fun dayKeyToDate(dayKey: Int): LocalDate = LocalDate.of(dayKey / 10000, (dayKey / 100) % 100, dayKey % 100)

// ---------------------------------------------------------------- filters

/** Inclusive range of day keys accepted by [filter], or null for "all". */
fun DateFilter.dayKeyRange(today: LocalDate): IntRange? = when (this) {
    DateFilter.All -> null
    DateFilter.Today -> today.toDayKey()..today.toDayKey()
    DateFilter.Last7Days -> today.minusDays(6).toDayKey()..today.toDayKey()
    DateFilter.Last30Days -> today.minusDays(29).toDayKey()..today.toDayKey()
    DateFilter.ThisYear -> (today.year * 10000 + 101)..(today.year * 10000 + 1231)
    is DateFilter.YearMonth -> (year * 10000 + month * 100 + 1)..(year * 10000 + month * 100 + 31)
    is DateFilter.Range -> LocalDate.ofEpochDay(startEpochDay).toDayKey()..LocalDate.ofEpochDay(endEpochDay).toDayKey()
}

fun List<Photo>.applyFilter(
    filter: MediaFilter,
    primaryVolume: String,
    today: LocalDate = LocalDate.now(),
): List<Photo> {
    if (!filter.isActive) return this
    val range = filter.date.dayKeyRange(today)
    return filter { p ->
        val storageOk = when (filter.storage) {
            StorageSource.ALL -> true
            StorageSource.INTERNAL -> p.volumeName == primaryVolume
            StorageSource.SD_CARD -> p.volumeName != primaryVolume
        }
        val kindOk = when (filter.kind) {
            MediaKind.ALL -> true
            MediaKind.IMAGES -> !p.isVideo
            MediaKind.VIDEOS -> p.isVideo
        }
        storageOk && kindOk && (range == null || p.dayKey in range)
    }
}

fun MediaKind.label(): String = when (this) {
    MediaKind.ALL -> "Todos"
    MediaKind.IMAGES -> "Fotos"
    MediaKind.VIDEOS -> "Vídeos"
}

/** Video duration badge: "0:07", "1:23", "1:02:03". */
fun formatDuration(ms: Long): String {
    val total = (ms.coerceAtLeast(0) + 500) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val sec = total % 60
    return if (h > 0) String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, sec)
    else String.format(java.util.Locale.ROOT, "%d:%02d", m, sec)
}

/** MIME type for sharing several items: the common type, else image/any, video/any, or any/any when mixed. */
fun shareMimeType(mimeTypes: List<String>): String {
    val distinct = mimeTypes.map { it.lowercase() }.distinct()
    if (distinct.size == 1) return distinct[0]
    val tops = distinct.map { it.substringBefore('/') }.distinct()
    return if (tops.size == 1 && tops[0].isNotEmpty()) "${tops[0]}/*" else "*/*"
}

/** "N fotos", "N vídeos" or "N itens" depending on the content. */
fun countLabel(items: List<Photo>): String {
    val videos = items.count { it.isVideo }
    val n = items.size
    return when {
        videos == 0 -> if (n == 1) "1 imagem" else "$n imagens"
        videos == n -> if (n == 1) "1 vídeo" else "$n vídeos"
        else -> if (n == 1) "1 item" else "$n itens"
    }
}

fun StorageSource.label(): String = when (this) {
    StorageSource.ALL -> "Todos"
    StorageSource.INTERNAL -> "Memória interna"
    StorageSource.SD_CARD -> "Cartão SD"
}

private val monthYearFormatter = DateTimeFormatter.ofPattern("LLLL 'de' yyyy", PT_LOCALE)
private val shortDateFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", PT_LOCALE)
private val fullDateFormatter = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", PT_LOCALE)

fun DateFilter.label(): String = when (this) {
    DateFilter.All -> "Todas"
    DateFilter.Today -> "Hoje"
    DateFilter.Last7Days -> "Últimos 7 dias"
    DateFilter.Last30Days -> "Últimos 30 dias"
    DateFilter.ThisYear -> "Este ano"
    is DateFilter.YearMonth -> monthLabel(year, month)
    is DateFilter.Range -> {
        val s = LocalDate.ofEpochDay(startEpochDay)
        val e = LocalDate.ofEpochDay(endEpochDay)
        if (s == e) s.format(shortDateFormatter) else "${s.format(shortDateFormatter)} – ${e.format(shortDateFormatter)}"
    }
}

fun monthLabel(year: Int, month: Int): String =
    LocalDate.of(year, month, 1).format(monthYearFormatter).replaceFirstChar { it.titlecase(PT_LOCALE) }

// ---------------------------------------------------------------- date grouping

sealed interface GridEntry {
    val key: Any

    /** Header of a day (or month) group; [firstPhotoIndex] .. + [count] index into the photo list. */
    data class Header(val groupKey: Int, val label: String, val firstPhotoIndex: Int, val count: Int) : GridEntry {
        override val key: Any get() = "h$groupKey"
    }

    data class Cell(val photo: Photo, val photoIndex: Int, val groupLabel: String) : GridEntry {
        override val key: Any get() = photo.id
    }
}

fun dayHeaderLabel(dayKey: Int, today: LocalDate): String {
    val date = dayKeyToDate(dayKey)
    return when (date) {
        today -> "Hoje"
        today.minusDays(1) -> "Ontem"
        else -> date.format(fullDateFormatter)
    }
}

/**
 * Builds header + cell entries for a photo list already sorted by date descending.
 * [byMonth] groups by calendar month (used at the densest zoom level).
 */
fun buildGridEntries(photos: List<Photo>, byMonth: Boolean, today: LocalDate = LocalDate.now()): List<GridEntry> {
    if (photos.isEmpty()) return emptyList()
    val out = ArrayList<GridEntry>(photos.size + photos.size / 8 + 1)
    var i = 0
    while (i < photos.size) {
        val group = if (byMonth) photos[i].dayKey / 100 else photos[i].dayKey
        var j = i
        while (j < photos.size && (if (byMonth) photos[j].dayKey / 100 else photos[j].dayKey) == group) j++
        val label = if (byMonth) monthLabel(group / 100, group % 100) else dayHeaderLabel(group, today)
        out += GridEntry.Header(group, label, i, j - i)
        for (k in i until j) out += GridEntry.Cell(photos[k], k, label)
        i = j
    }
    return out
}

/** Distinct (year, month) pairs present in [photos], newest first, with counts. */
fun availableMonths(photos: List<Photo>): List<Triple<Int, Int, Int>> =
    photos.groupingBy { it.dayKey / 100 }.eachCount()
        .entries.sortedByDescending { it.key }
        .map { Triple(it.key / 100, it.key % 100, it.value) }

// ---------------------------------------------------------------- albums

private val ILLEGAL_CHARS = Regex("""[\\/:*?"<>|]""")

/** Returns an error message (Portuguese) or null when the name is valid. */
fun validateAlbumName(raw: String, existingNames: Collection<String>): String? {
    val name = raw.trim()
    return when {
        name.isEmpty() -> "Introduza um nome"
        name.length > 60 -> "O nome é demasiado longo"
        ILLEGAL_CHARS.containsMatchIn(name) -> "O nome não pode conter \\ / : * ? \" < > |"
        name.startsWith(".") -> "O nome não pode começar por um ponto"
        existingNames.any { it.equals(name, ignoreCase = true) } -> "Já existe um álbum com este nome"
        else -> null
    }
}

fun albumRelativePath(name: String): String = "Pictures/${name.trim()}/"

/** Friendly name for well-known folders. */
fun displayAlbumName(bucketName: String, relativePath: String): String = when {
    relativePath.equals("DCIM/Camera/", ignoreCase = true) -> "Câmara"
    bucketName.equals("Screenshots", ignoreCase = true) -> "Capturas de ecrã"
    bucketName.isBlank() -> relativePath.trimEnd('/').substringAfterLast('/').ifBlank { "Sem nome" }
    else -> bucketName
}

private fun albumRank(a: Album): Int = when {
    a.relativePath.equals("DCIM/Camera/", ignoreCase = true) -> 0
    a.relativePath.contains("Screenshots", ignoreCase = true) -> 1
    else -> 2
}

private val collator: Collator = Collator.getInstance(PT_LOCALE).apply { strength = Collator.PRIMARY }

val albumComparator: Comparator<Album> = Comparator { a, b ->
    val r = albumRank(a).compareTo(albumRank(b))
    if (r != 0) r else {
        val n = collator.compare(a.name, b.name)
        if (n != 0) n else a.volumeName.compareTo(b.volumeName)
    }
}

/**
 * Groups photos (sorted newest first) into albums and merges in locally pending albums that do not
 * yet exist in MediaStore. Returns the albums and the pending albums that became real (to prune).
 */
fun buildAlbums(
    photos: List<Photo>,
    pending: List<PendingAlbum>,
    primaryVolume: String,
): Pair<List<Album>, List<PendingAlbum>> {
    val groups = LinkedHashMap<String, MutableList<Photo>>()
    for (p in photos) groups.getOrPut(p.albumKey) { ArrayList() } += p
    val real = groups.map { (key, list) ->
        val first = list.first()
        Album(
            key = key,
            name = displayAlbumName(first.bucketName, first.relativePath),
            volumeName = first.volumeName,
            relativePath = first.relativePath,
            count = list.size,
            cover = first,
            isOnSd = first.volumeName != primaryVolume,
            isPending = false,
        )
    }
    val realKeys = groups.keys
    val (materialized, stillPending) = pending.partition { it.key in realKeys }
    val pendingAlbums = stillPending.map {
        Album(it.key, it.name, it.volumeName, it.relativePath, 0, null, it.volumeName != primaryVolume, true)
    }
    return (real + pendingAlbums).sortedWith(albumComparator) to materialized
}

/** "X dias restantes" for an item in the trash. */
fun daysRemainingLabel(dateExpires: Long, now: Long = System.currentTimeMillis()): String {
    if (dateExpires <= 0L) return ""
    val days = ((dateExpires - now) / 86_400_000.0).let { kotlin.math.ceil(it).toInt() }.coerceAtLeast(0)
    return when (days) {
        0 -> "Menos de 1 dia"
        1 -> "1 dia restante"
        else -> "$days dias restantes"
    }
}

/** MediaStore renames trashed files to ".trashed-<expiry>-name.jpg"; show the original name. */
fun cleanTrashedName(name: String): String =
    Regex("""^\.trashed-\d+-""").replaceFirst(name, "")

/** True when a trashed item is past its DATE_EXPIRES (the system purges such items only lazily). */
fun Photo.isExpired(now: Long = System.currentTimeMillis()): Boolean = dateExpires in 1..now

/** File size in pt-PT format, e.g. "93,2 KB" / "4,1 MB" (binary units). */
fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var i = 0
    while (value >= 1024 && i < units.lastIndex) { value /= 1024; i++ }
    return String.format(PT_LOCALE, if (value >= 100) "%.0f %s" else "%.1f %s", value, units[i])
}

/** A MediaStore change notification; deletes are applied with a shorter debounce. */
data class MediaChange(val isDelete: Boolean)

/** MediaStore version + per-volume generation (see MediaRepository.generationSnapshot). */
data class MediaGeneration(val version: String, val generations: Map<String, Long>) {
    companion object {
        val UNKNOWN = MediaGeneration("", emptyMap())
    }
}

/** True when the library may have changed between two snapshots (unknown snapshots always reload). */
fun needsReload(lastSeen: MediaGeneration?, now: MediaGeneration): Boolean =
    lastSeen == null || lastSeen == MediaGeneration.UNKNOWN || now == MediaGeneration.UNKNOWN || lastSeen != now

/**
 * "1 foto movida", "2 fotos movidas", "1 vídeo movido", "3 vídeos movidos", "4 itens movidos" (mixed).
 * [stem] is the participle without its ending, e.g. "movid", "restaurad", "eliminad", "copiad".
 */
fun describeItems(items: List<Photo>, stem: String): String {
    val n = items.size
    val videos = items.count { it.isVideo }
    return when {
        videos == 0 -> if (n == 1) "1 foto ${stem}a" else "$n fotos ${stem}as"
        videos == n -> if (n == 1) "1 vídeo ${stem}o" else "$n vídeos ${stem}os"
        else -> "$n itens ${stem}os"
    }
}

/** Neutral count for failures/remaining: "1 item" / "N itens". */
fun itemCount(n: Int): String = if (n == 1) "1 item" else "$n itens"
