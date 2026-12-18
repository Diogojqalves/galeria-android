package com.galeria.app.data

import java.text.Normalizer

/**
 * Local search ("Pesquisa") over the in-memory media list. Pure functions, unit-tested.
 *
 * Every word of the query must match (AND). A word matches when it is found in the file or album name,
 * or when it is a keyword: a pt-PT month ("dezembro", "dez"), a year ("2025"), "vídeo(s)", "foto(s)",
 * "captura(s)"/"screenshot(s)" or "favorito(s)".
 */
data class SearchFields(
    val name: String,
    val album: String,
    val relativePath: String,
    /** yyyyMMdd */
    val dayKey: Int,
    val isVideo: Boolean,
    val isFavorite: Boolean,
)

fun Photo.searchFields(): SearchFields = SearchFields(
    name = displayName,
    album = displayAlbumName(bucketName, relativePath),
    relativePath = relativePath,
    dayKey = dayKey,
    isVideo = isVideo,
    isFavorite = isFavorite,
)

sealed interface SearchTerm {
    val text: String

    data class Text(override val text: String) : SearchTerm
    data class Month(override val text: String, val month: Int) : SearchTerm
    data class Year(override val text: String, val year: Int) : SearchTerm
    data class Video(override val text: String) : SearchTerm
    data class PhotoKind(override val text: String) : SearchTerm
    data class Screenshot(override val text: String) : SearchTerm
    data class Favorite(override val text: String) : SearchTerm
}

private val MONTHS = listOf(
    "janeiro", "fevereiro", "marco", "abril", "maio", "junho",
    "julho", "agosto", "setembro", "outubro", "novembro", "dezembro",
)
private val STOP_WORDS = setOf("de", "do", "da", "dos", "das", "e", "em", "o", "a", "os", "as")
private val DIACRITICS = Regex("\\p{Mn}+")

/** Lowercase without accents: "Março" → "marco", "Vídeos" → "videos". */
fun normalizeForSearch(s: String): String =
    DIACRITICS.replace(Normalizer.normalize(s.lowercase(PT_LOCALE), Normalizer.Form.NFD), "")

fun parseSearch(query: String): List<SearchTerm> =
    normalizeForSearch(query).split(Regex("[\\s,;]+"))
        .filter { it.isNotEmpty() && it !in STOP_WORDS }
        .map { w ->
            val month = if (w.length >= 3) MONTHS.indexOfFirst { it.startsWith(w) } else -1
            when {
                w == "video" || w == "videos" -> SearchTerm.Video(w)
                w == "foto" || w == "fotos" || w == "imagem" || w == "imagens" -> SearchTerm.PhotoKind(w)
                w.startsWith("captura") || w.startsWith("screenshot") -> SearchTerm.Screenshot(w)
                w == "favorito" || w == "favoritos" || w == "favorita" || w == "favoritas" -> SearchTerm.Favorite(w)
                w.length == 4 && w.all(Char::isDigit) && w.toInt() in 1900..2100 -> SearchTerm.Year(w, w.toInt())
                month >= 0 -> SearchTerm.Month(w, month + 1)
                else -> SearchTerm.Text(w)
            }
        }

private fun SearchFields.textMatches(t: String): Boolean =
    normalizeForSearch(name).contains(t) || normalizeForSearch(album).contains(t)

private fun SearchFields.isScreenshot(): Boolean {
    val p = relativePath.lowercase()
    return p.contains("screenshot") || normalizeForSearch(album).contains("captura") ||
        name.lowercase().startsWith("screenshot")
}

fun matchesSearch(fields: SearchFields, terms: List<SearchTerm>): Boolean {
    if (terms.isEmpty()) return false
    return terms.all { term ->
        when (term) {
            is SearchTerm.Text -> fields.textMatches(term.text)
            is SearchTerm.Month -> (fields.dayKey / 100) % 100 == term.month || fields.textMatches(term.text)
            is SearchTerm.Year -> fields.dayKey / 10000 == term.year || fields.textMatches(term.text)
            is SearchTerm.Video -> fields.isVideo
            is SearchTerm.PhotoKind -> !fields.isVideo
            is SearchTerm.Screenshot -> fields.isScreenshot()
            is SearchTerm.Favorite -> fields.isFavorite || fields.textMatches(term.text)
        }
    }
}

/** Filters [photos] by [query]; an empty query yields an empty list. */
fun searchPhotos(photos: List<Photo>, query: String): List<Photo> {
    val terms = parseSearch(query)
    if (terms.isEmpty()) return emptyList()
    return photos.filter { matchesSearch(it.searchFields(), terms) }
}

/** Updates the recent-search list: newest first, no duplicates (case/accents ignored), at most [max]. */
fun addRecentSearch(recent: List<String>, query: String, max: Int = 10): List<String> {
    val q = query.trim()
    if (q.isEmpty()) return recent
    val key = normalizeForSearch(q)
    return (listOf(q) + recent.filterNot { normalizeForSearch(it) == key }).take(max)
}
