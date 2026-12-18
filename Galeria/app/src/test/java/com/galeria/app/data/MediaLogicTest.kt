package com.galeria.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MediaLogicTest {
    private val today = LocalDate.of(2026, 12, 17)

    private fun photo(id: Long, date: LocalDate, volume: String = "external_primary", path: String = "DCIM/Camera/") = Photo(
        id = id, displayName = "IMG_$id.jpg", dateTaken = 0L, dateAdded = 0L, bucketId = path.hashCode().toLong(),
        bucketName = path.trimEnd('/').substringAfterLast('/'), relativePath = path, volumeName = volume,
        size = 1, width = 1, height = 1, mimeType = "image/jpeg", dayKey = date.toDayKey(),
    )

    @Test
    fun groupsByDayWithPortugueseLabels() {
        val photos = listOf(
            photo(1, today), photo(2, today), photo(3, today.minusDays(1)), photo(4, LocalDate.of(2026, 12, 12)),
        )
        val entries = buildGridEntries(photos, byMonth = false, today = today)
        val headers = entries.filterIsInstance<GridEntry.Header>()
        assertEquals(listOf("Hoje", "Ontem", "12 de dezembro de 2026"), headers.map { it.label })
        assertEquals(2, headers[0].count)
        assertEquals(7, entries.size)
    }

    @Test
    fun groupsByMonth() {
        val photos = listOf(photo(1, today), photo(2, LocalDate.of(2026, 12, 1)), photo(3, LocalDate.of(2026, 11, 3)))
        val headers = buildGridEntries(photos, byMonth = true, today = today).filterIsInstance<GridEntry.Header>()
        assertEquals(listOf("Dezembro de 2026", "Novembro de 2026"), headers.map { it.label })
    }

    @Test
    fun filtersByStorageAndDate() {
        val photos = listOf(
            photo(1, today),
            photo(2, today.minusDays(10), volume = "1a2b-3c4d"),
            photo(3, LocalDate.of(2025, 5, 1)),
        )
        val primary = "external_primary"
        assertEquals(listOf(2L), photos.applyFilter(MediaFilter(StorageSource.SD_CARD), primary, today).map { it.id })
        assertEquals(listOf(1L, 3L), photos.applyFilter(MediaFilter(StorageSource.INTERNAL), primary, today).map { it.id })
        assertEquals(listOf(1L), photos.applyFilter(MediaFilter(date = DateFilter.Last7Days), primary, today).map { it.id })
        assertEquals(listOf(1L, 2L), photos.applyFilter(MediaFilter(date = DateFilter.Last30Days), primary, today).map { it.id })
        assertEquals(listOf(3L), photos.applyFilter(MediaFilter(date = DateFilter.YearMonth(2025, 5)), primary, today).map { it.id })
        val range = DateFilter.Range(today.minusDays(10).toEpochDay(), today.minusDays(10).toEpochDay())
        assertEquals(listOf(2L), photos.applyFilter(MediaFilter(date = range), primary, today).map { it.id })
    }

    @Test
    fun validatesAlbumNames() {
        assertNotNull(validateAlbumName("  ", emptyList()))
        assertNotNull(validateAlbumName("a/b", emptyList()))
        assertNotNull(validateAlbumName("Férias", listOf("férias")))
        assertNull(validateAlbumName("Férias 2026", listOf("Câmara")))
        assertEquals("Pictures/Férias/", albumRelativePath(" Férias "))
    }

    @Test
    fun buildsAlbumsCameraFirstAndPrunesPending() {
        val photos = listOf(
            photo(1, today, path = "Pictures/Zeta/"),
            photo(2, today, path = "DCIM/Camera/"),
            photo(3, today, path = "Pictures/Alfa/", volume = "1a2b-3c4d"),
        )
        val pending = listOf(
            PendingAlbum("Zeta", "external_primary", "Pictures/Zeta/", 1),
            PendingAlbum("Novo", "external_primary", "Pictures/Novo/", 2),
        )
        val (albums, materialized) = buildAlbums(photos, pending, "external_primary")
        assertEquals(listOf("Câmara", "Alfa", "Novo", "Zeta"), albums.map { it.name })
        assertTrue(albums.first { it.name == "Alfa" }.isOnSd)
        assertTrue(albums.first { it.name == "Novo" }.isPending)
        assertEquals(listOf("Zeta"), materialized.map { it.name })
    }

    @Test
    fun trashLabels() {
        val now = 1_000_000_000L
        assertEquals("30 dias restantes", daysRemainingLabel(now + 30L * 86_400_000L, now))
        assertEquals("1 dia restante", daysRemainingLabel(now + 3_600_000L, now))
        assertEquals("foto.jpg", cleanTrashedName(".trashed-1736000000-foto.jpg"))
    }

    @Test
    fun formatsSizesAndExpiry() {
        assertEquals("512 B", formatFileSize(512))
        assertEquals("93,2 KB", formatFileSize(95_437))
        assertEquals("4,0 MB", formatFileSize(4L * 1024 * 1024))
        assertEquals("1/120 s", formatExposure(1.0 / 120))
        val now = 1_000_000L
        assertTrue(photo(1, today).copy(dateExpires = now - 1).isExpired(now))
        assertTrue(!photo(1, today).copy(dateExpires = now + 1).isExpired(now))
        assertTrue(!photo(1, today).isExpired(now))
    }
}
