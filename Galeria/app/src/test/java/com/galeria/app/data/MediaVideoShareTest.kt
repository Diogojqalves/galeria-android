package com.galeria.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class MediaVideoShareTest {

    @Test
    fun formatsDurations() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("0:07", formatDuration(7_200))
        assertEquals("1:23", formatDuration(83_000))
        assertEquals("1:02:03", formatDuration(3_723_000))
    }

    @Test
    fun picksShareMimeType() {
        assertEquals("image/jpeg", shareMimeType(listOf("image/jpeg", "image/jpeg")))
        assertEquals("image/*", shareMimeType(listOf("image/jpeg", "image/png")))
        assertEquals("video/*", shareMimeType(listOf("video/mp4", "video/3gpp")))
        assertEquals("*/*", shareMimeType(listOf("image/jpeg", "video/mp4")))
    }

    private data class T(val pkg: String, val label: String)

    @Test
    fun ordersShareTargets() {
        val targets = listOf(
            T("org.telegram", "Telegram"), T("com.Slack", "Slack"), T("com.whatsapp", "WhatsApp"),
            T("com.android.bluetooth", "Bluetooth"), T("com.microsoft.office.outlook", "Outlook"),
            T("com.google.android.gm", "Gmail"), T("ch.protonmail", "Proton Mail"), T("com.whatsapp.w4b", "WA Business"),
        )
        val ordered = orderShareTargets(targets, { it.pkg }, { it.label }, emailPackages = setOf("ch.protonmail", "com.google.android.gm"))
        assertEquals(
            listOf("Gmail", "Outlook", "Proton Mail", "WhatsApp", "WA Business", "Slack", "Bluetooth", "Telegram"),
            ordered.map { it.label },
        )
    }

    @Test
    fun filtersByKindAndCountsMixed() {
        val day = LocalDate.of(2026, 12, 17).toDayKey()
        fun item(id: Long, video: Boolean) = Photo(
            id, "f$id", 0, 0, 0, "Camera", "DCIM/Camera/", "external_primary", 1, 1, 1,
            if (video) "video/mp4" else "image/jpeg", day,
            mediaType = if (video) MediaType.VIDEO else MediaType.IMAGE,
        )
        val items = listOf(item(1, false), item(2, true), item(3, false))
        val primary = "external_primary"
        assertEquals(listOf(2L), items.applyFilter(MediaFilter(kind = MediaKind.VIDEOS), primary).map { it.id })
        assertEquals(listOf(1L, 3L), items.applyFilter(MediaFilter(kind = MediaKind.IMAGES), primary).map { it.id })
        assertEquals("3 itens", countLabel(items))
        assertEquals("2 imagens", countLabel(items.filter { !it.isVideo }))
        assertEquals("1 vídeo", countLabel(items.filter { it.isVideo }))
    }
}

class GenerationLogicTest {
    @Test
    fun reloadsOnlyWhenGenerationChanges() {
        val a = MediaGeneration("v1", mapOf("external_primary" to 10L, "0000-0000" to 3L))
        org.junit.Assert.assertTrue(needsReload(null, a))
        org.junit.Assert.assertFalse(needsReload(a, a.copy()))
        org.junit.Assert.assertTrue(needsReload(a, a.copy(generations = mapOf("external_primary" to 11L, "0000-0000" to 3L))))
        // SD card removed
        org.junit.Assert.assertTrue(needsReload(a, a.copy(generations = mapOf("external_primary" to 10L))))
        org.junit.Assert.assertTrue(needsReload(a, a.copy(version = "v2")))
        org.junit.Assert.assertTrue(needsReload(a, MediaGeneration.UNKNOWN))
    }
}

class WordingTest {
    private fun item(id: Long, video: Boolean) = Photo(
        id, "f$id", 0, 0, 0, "Camera", "DCIM/Camera/", "external_primary", 1, 1, 1,
        if (video) "video/mp4" else "image/jpeg", 20261217,
        mediaType = if (video) MediaType.VIDEO else MediaType.IMAGE,
    )

    @Test
    fun agreesWithItemType() {
        assertEquals("1 vídeo restaurado", describeItems(listOf(item(1, true)), "restaurad"))
        assertEquals("2 vídeos eliminados", describeItems(listOf(item(1, true), item(2, true)), "eliminad"))
        assertEquals("1 foto movida", describeItems(listOf(item(1, false)), "movid"))
        assertEquals("2 fotos copiadas", describeItems(listOf(item(1, false), item(2, false)), "copiad"))
        assertEquals("2 itens movidos", describeItems(listOf(item(1, false), item(2, true)), "movid"))
        assertEquals("1 item", itemCount(1))
    }
}
