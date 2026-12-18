package com.galeria.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OrganizeLogicTest {
    private fun photo(
        id: Long, name: String = "IMG_$id.jpg", taken: Long = id, modified: Long = 0L, size: Long = 1,
        path: String = "DCIM/Camera/", bucket: String = "Camera", day: LocalDate = LocalDate.of(2025, 12, 1),
        video: Boolean = false, fav: Boolean = false,
    ) = Photo(
        id = id, displayName = name, dateTaken = taken, dateAdded = 0L, bucketId = 1L, bucketName = bucket,
        relativePath = path, volumeName = "external_primary", size = size, width = 1, height = 1,
        mimeType = if (video) "video/mp4" else "image/jpeg", dayKey = day.toDayKey(),
        mediaType = if (video) MediaType.VIDEO else MediaType.IMAGE, isFavorite = fav, dateModified = modified,
    )

    // ------------------------------------------------------------ sort

    @Test
    fun sortsPhotosByEachField() {
        val a = photo(1, name = "b.jpg", taken = 300, modified = 10, size = 50)
        val b = photo(2, name = "A.jpg", taken = 100, modified = 30, size = 10)
        val c = photo(3, name = "c.jpg", taken = 200, modified = 20, size = 99)
        val list = listOf(a, b, c)
        assertEquals(listOf(a, c, b), list.sortedWith(photoComparator(PhotoSort(PhotoSortField.DATE_TAKEN, false))))
        assertEquals(list, list.sortedFor(PhotoSort())) // default order is the query order
        assertEquals(listOf(b, c, a), list.sortedFor(PhotoSort(PhotoSortField.DATE_TAKEN, true)))
        assertEquals(listOf(b, c, a), list.sortedFor(PhotoSort(PhotoSortField.DATE_MODIFIED, false)))
        assertEquals(listOf(b, a, c), list.sortedFor(PhotoSort(PhotoSortField.NAME, true)))
        assertEquals(listOf(c, a, b), list.sortedFor(PhotoSort(PhotoSortField.SIZE, false)))
    }

    @Test
    fun sortEncodingRoundTrips() {
        val s = PhotoSort(PhotoSortField.SIZE, ascending = true)
        assertEquals(s, PhotoSort.decode(s.encode()))
        assertEquals(PhotoSort(), PhotoSort.decode("garbage"))
        assertTrue(PhotoSort().isDefault)
        assertFalse(PhotoSort(PhotoSortField.NAME).groupsByDate)
    }

    @Test
    fun flatEntriesHaveNoHeaders() {
        val entries = buildFlatEntries(listOf(photo(1, name = "zeta.jpg"), photo(2)), { flatGroupLabel(it, PhotoSortField.NAME) })
        assertEquals(2, entries.size)
        assertEquals("Z", (entries[0] as GridEntry.Cell).groupLabel)
    }

    private fun album(key: String, name: String, count: Int, newest: Long?) =
        Album(key, name, "external_primary", "Pictures/$name/", count, newest?.let { photo(it, taken = it) }, false, false)

    @Test
    fun sortsAlbums() {
        val cam = album("cam", "Câmara", 5, 10)
        val zz = album("zz", "Zebra", 9, 30)
        val aa = album("aa", "Água", 1, 20)
        val list = listOf(cam, aa, zz)
        assertEquals(listOf(aa, cam, zz), sortAlbums(list, AlbumSort.NAME, emptyList()))
        assertEquals(listOf(zz, cam, aa), sortAlbums(list, AlbumSort.COUNT, emptyList()))
        assertEquals(listOf(zz, aa, cam), sortAlbums(list, AlbumSort.RECENT, emptyList()))
        // Custom: listed keys first in order, the rest keep the default order.
        assertEquals(listOf(zz, cam, aa), sortAlbums(list, AlbumSort.CUSTOM, listOf("zz")))
        assertEquals(list, sortAlbums(list, AlbumSort.CUSTOM, emptyList()))
        assertEquals(listOf(2, 0, 1), listOf(0, 1, 2).moved(2, 0))
    }

    // ------------------------------------------------------------ rename

    @Test
    fun validatesFileNames() {
        assertEquals("IMG_1" to ".jpg", splitFileName("IMG_1.jpg"))
        assertEquals("semext" to "", splitFileName("semext"))
        assertEquals(".hidden" to "", splitFileName(".hidden"))
        val existing = setOf("IMG_1.jpg", "Praia.jpg")
        assertNull(validateFileBaseName("Férias", ".jpg", "IMG_1.jpg", existing))
        assertNotNull(validateFileBaseName("  ", ".jpg", "IMG_1.jpg", existing))
        assertNotNull(validateFileBaseName("a/b", ".jpg", "IMG_1.jpg", existing))
        assertNotNull(validateFileBaseName(".x", ".jpg", "IMG_1.jpg", existing))
        assertEquals("Já existe um ficheiro com este nome", validateFileBaseName("praia", ".jpg", "IMG_1.jpg", existing))
        assertEquals("O nome é igual ao atual", validateFileBaseName("IMG_1", ".jpg", "IMG_1.jpg", existing))
        // Only changing the case of the current name is allowed.
        assertNull(validateFileBaseName("img_1", ".jpg", "IMG_1.jpg", existing))
    }

    @Test
    fun albumRenamePaths() {
        assertEquals("Pictures/Férias/", renamedRelativePath("Pictures/Viagens/", " Férias "))
        assertEquals("Pictures/A/C/", renamedRelativePath("Pictures/A/B/", "C"))
        assertNotNull(albumRenameBlockReason("DCIM/Camera/"))
        assertNotNull(albumRenameBlockReason("Pictures/Screenshots/"))
        assertNotNull(albumRenameBlockReason("DCIM/Screenshots/"))
        assertNotNull(albumRenameBlockReason("Download/"))
        assertNotNull(albumRenameBlockReason("Pictures/"))
        assertNull(albumRenameBlockReason("Pictures/Viagens/"))
        assertNull(albumRenameBlockReason("DCIM/Outra/"))
    }

    // ------------------------------------------------------------ search

    private fun search(list: List<Photo>, q: String) = searchPhotos(list, q).map { it.id }

    @Test
    fun searchesByNameAlbumMonthYearAndKeywords() {
        val dez25 = photo(1, name = "IMG_20251203.jpg", day = LocalDate.of(2025, 12, 3))
        val mar26 = photo(2, name = "praia.jpg", path = "Pictures/Férias/", bucket = "Férias", day = LocalDate.of(2026, 3, 9), fav = true)
        val video = photo(3, name = "VID_1.mp4", day = LocalDate.of(2025, 8, 1), video = true)
        val shot = photo(4, name = "Screenshot_1.png", path = "Pictures/Screenshots/", bucket = "Screenshots", day = LocalDate.of(2026, 12, 1))
        val all = listOf(dez25, mar26, video, shot)

        assertEquals(listOf(1L, 4L), search(all, "dezembro"))
        assertEquals(listOf(1L), search(all, "dezembro 2025"))
        assertEquals(listOf(1L), search(all, "Dezembro de 2025"))
        assertEquals(listOf(1L, 3L), search(all, "2025"))
        assertEquals(listOf(2L), search(all, "março"))
        assertEquals(listOf(2L), search(all, "marco"))
        assertEquals(listOf(2L), search(all, "ferias"))
        assertEquals(listOf(2L), search(all, "PRAIA"))
        assertEquals(listOf(3L), search(all, "vídeos"))
        assertEquals(listOf(4L), search(all, "capturas de ecrã"))
        assertEquals(listOf(4L), search(all, "screenshot"))
        assertEquals(listOf(2L), search(all, "favoritos"))
        assertEquals(listOf(1L, 2L, 4L), search(all, "fotos"))
        assertEquals(emptyList<Long>(), search(all, "   "))
        assertEquals(emptyList<Long>(), search(all, "inexistente"))
    }

    @Test
    fun recentSearchesDeduplicate() {
        val r = addRecentSearch(listOf("praia", "Vídeos"), "videos")
        assertEquals(listOf("videos", "praia"), r)
        assertEquals(10, (1..15).fold(emptyList<String>()) { acc, i -> addRecentSearch(acc, "q$i") }.size)
    }
}
