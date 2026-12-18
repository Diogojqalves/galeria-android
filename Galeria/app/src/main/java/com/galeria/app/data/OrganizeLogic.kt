package com.galeria.app.data

import java.text.Collator
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Pure sorting / renaming helpers for "Ordenar por", "Mudar o nome" and the custom album order. */

// ---------------------------------------------------------------- photo sort

enum class PhotoSortField(val label: String) {
    DATE_TAKEN("Data de captura"),
    DATE_MODIFIED("Data de modificação"),
    NAME("Nome"),
    SIZE("Tamanho"),
}

data class PhotoSort(val field: PhotoSortField = PhotoSortField.DATE_TAKEN, val ascending: Boolean = false) {
    val isDefault: Boolean get() = this.field == PhotoSortField.DATE_TAKEN && !ascending

    /** The grid shows day headers only when sorting by capture date. */
    val groupsByDate: Boolean get() = this.field == PhotoSortField.DATE_TAKEN

    fun encode(): String = "${field.name}:${if (ascending) "asc" else "desc"}"

    companion object {
        fun decode(s: String?): PhotoSort {
            if (s == null) return PhotoSort()
            val field = PhotoSortField.entries.firstOrNull { it.name == s.substringBefore(':') } ?: return PhotoSort()
            return PhotoSort(field, s.substringAfter(':') == "asc")
        }
    }
}

private val nameCollator: Collator = Collator.getInstance(PT_LOCALE).apply { strength = Collator.SECONDARY }

fun photoComparator(sort: PhotoSort): Comparator<Photo> {
    val base: Comparator<Photo> = when (sort.field) {
        PhotoSortField.DATE_TAKEN -> compareBy<Photo> { it.dateTaken }
        PhotoSortField.DATE_MODIFIED -> compareBy<Photo> { if (it.dateModified > 0) it.dateModified else it.dateTaken }
        PhotoSortField.NAME -> Comparator { a, b -> nameCollator.compare(a.displayName, b.displayName) }
        PhotoSortField.SIZE -> compareBy<Photo> { it.size }
    }
    val withTie = base.thenBy { it.id }
    return if (sort.ascending) withTie else withTie.reversed()
}

/** Sorts [photos] (which arrive newest first); the default order is returned untouched. */
fun List<Photo>.sortedFor(sort: PhotoSort): List<Photo> = if (sort.isDefault) this else sortedWith(photoComparator(sort))

private val flatDate = DateTimeFormatter.ofPattern("d MMM yyyy", PT_LOCALE)

/** Fast-scroll bubble text for a flat (non date-grouped) grid. */
fun flatGroupLabel(photo: Photo, field: PhotoSortField, zone: ZoneId = ZoneId.systemDefault()): String = when (field) {
    PhotoSortField.NAME -> photo.displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "#"
    PhotoSortField.SIZE -> formatFileSize(photo.size)
    PhotoSortField.DATE_MODIFIED, PhotoSortField.DATE_TAKEN -> {
        val t = if (field == PhotoSortField.DATE_MODIFIED && photo.dateModified > 0) photo.dateModified else photo.dateTaken
        Instant.ofEpochMilli(t).atZone(zone).toLocalDate().format(flatDate)
    }
}

/** Grid entries without headers (used when the sort is not by capture date). */
fun buildFlatEntries(photos: List<Photo>, labelOf: (Photo) -> String): List<GridEntry> =
    photos.mapIndexed { i, p -> GridEntry.Cell(p, i, labelOf(p)) }

// ---------------------------------------------------------------- album sort

enum class AlbumSort(val label: String) {
    CUSTOM("Personalizado"),
    NAME("Nome"),
    COUNT("Número de itens"),
    RECENT("Mais recente"),
}

/**
 * Sorts [albums] (already in the default order: Câmara, Capturas, then by name).
 * CUSTOM puts the albums listed in [customOrder] first, in that order; the others follow in the default order.
 */
fun sortAlbums(albums: List<Album>, sort: AlbumSort, customOrder: List<String>): List<Album> = when (sort) {
    AlbumSort.CUSTOM -> if (customOrder.isEmpty()) albums else {
        val rank = HashMap<String, Int>(customOrder.size * 2).apply { customOrder.forEachIndexed { i, k -> putIfAbsent(k, i) } }
        albums.sortedBy { rank[it.key] ?: Int.MAX_VALUE } // stable: unknown albums keep the default order
    }
    AlbumSort.NAME -> albums.sortedWith { a, b -> nameCollator.compare(a.name, b.name) }
    AlbumSort.COUNT -> albums.sortedByDescending { it.count }
    AlbumSort.RECENT -> albums.sortedByDescending { it.cover?.dateTaken ?: Long.MIN_VALUE }
}

/** Moves the item at [from] to [to] (used by the drag-to-reorder list). */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from == to || from !in indices || to !in indices) return this
    val out = toMutableList()
    out.add(to, out.removeAt(from))
    return out
}

// ---------------------------------------------------------------- rename

private val ILLEGAL_FILE_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")

/** Splits "IMG_1.jpg" into ("IMG_1", ".jpg"); names without a dot have an empty extension. */
fun splitFileName(name: String): Pair<String, String> {
    val dot = name.lastIndexOf('.')
    return if (dot <= 0) name to "" else name.substring(0, dot) to name.substring(dot)
}

/**
 * Validates the new base name (without extension) of a file. [existingNames] are the other file names in
 * the same folder. Returns a Portuguese error message or null when valid.
 */
fun validateFileBaseName(rawBase: String, extension: String, currentName: String, existingNames: Collection<String>): String? {
    val base = rawBase.trim()
    val full = base + extension
    return when {
        base.isEmpty() -> "Introduza um nome"
        full.length > 200 -> "O nome é demasiado longo"
        ILLEGAL_FILE_CHARS.containsMatchIn(base) -> "O nome não pode conter \\ / : * ? \" < > |"
        base.startsWith(".") -> "O nome não pode começar por um ponto"
        full == currentName -> "O nome é igual ao atual"
        existingNames.any { it.equals(full, ignoreCase = true) && !it.equals(currentName, ignoreCase = false) } ->
            "Já existe um ficheiro com este nome"
        else -> null
    }
}

/** "Pictures/Viagens/" + "Férias" → "Pictures/Férias/" (keeps the parent folder). */
fun renamedRelativePath(relativePath: String, newName: String): String {
    val trimmed = relativePath.trimEnd('/')
    val parent = trimmed.substringBeforeLast('/', missingDelimiterValue = "")
    return (if (parent.isEmpty()) "" else "$parent/") + newName.trim() + "/"
}

/** Why an album cannot be renamed, or null when it can. */
fun albumRenameBlockReason(relativePath: String, bucketName: String = ""): String? {
    val path = relativePath.trimEnd('/')
    return when {
        relativePath.equals("DCIM/Camera/", ignoreCase = true) -> "Não é possível mudar o nome do álbum da Câmara"
        path.substringAfterLast('/').equals("Screenshots", ignoreCase = true) ||
            bucketName.equals("Screenshots", ignoreCase = true) -> "Não é possível mudar o nome das Capturas de ecrã"
        !(relativePath.startsWith("DCIM/") || relativePath.startsWith("Pictures/")) ->
            "Só é possível mudar o nome de álbuns em DCIM ou Pictures"
        !path.contains('/') -> "Não é possível mudar o nome desta pasta"
        else -> null
    }
}
