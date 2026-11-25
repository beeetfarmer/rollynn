package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistIndexTest {
    private fun artist(name: String, albums: Int = 1) = ArtistID3().apply { id = name; this.name = name; albumCount = albums }

    private fun names(rows: List<ArtistRow>) = rows.map {
        when (it) {
            is ArtistRow.Letter -> "#${it.letter}"
            is ArtistRow.Artist -> it.artist.name
        }
    }

    private val all = listOf(artist("Mira Vale", 2), artist("The Lanterns", 5), artist("Arjun"), artist("Émile"), artist("2Cellos", 3), artist("lotus theory"))

    @Test
    fun filesArtistsUnderLettersIgnoringTheAndAccentsWithHashLast() {
        assertEquals(
            listOf("#A", "Arjun", "#E", "Émile", "#L", "The Lanterns", "lotus theory", "#M", "Mira Vale", "##", "2Cellos"),
            names(ArtistIndex.rows(all, "", headings = true, byAlbumCount = false)),
        )
    }

    @Test
    fun theGridHasNoHeadings() {
        assertEquals(6, ArtistIndex.rows(all, "", headings = false, byAlbumCount = false).size)
    }

    @Test
    fun findingIgnoresCaseAndAccents() {
        assertEquals(listOf("#E", "Émile"), names(ArtistIndex.rows(all, "emi", true, false)))
        assertEquals("matches inside the name, \"The\" included", listOf("#L", "The Lanterns", "lotus theory"), names(ArtistIndex.rows(all, "THE", true, false)))
        assertEquals(emptyList<String>(), names(ArtistIndex.rows(all, "zzz", true, false)))
    }

    @Test
    fun theAlbumCountSettingPutsTheBiggestFirstWithoutLetters() {
        assertEquals(listOf("The Lanterns", "2Cellos", "Mira Vale"), names(ArtistIndex.rows(all, "", true, byAlbumCount = true)).take(3))
    }

    @Test
    fun aNameWithNoLetterFilesUnderHash() {
        assertEquals("#", com.cappielloantonio.tempo.ui.fragment.LibraryPage.letter("2Cellos"))
        assertEquals("#", com.cappielloantonio.tempo.ui.fragment.LibraryPage.letter(null))
        assertEquals("L", com.cappielloantonio.tempo.ui.fragment.LibraryPage.letter("The Lanterns"))
        assertEquals("E", com.cappielloantonio.tempo.ui.fragment.LibraryPage.letter("Émile"))
    }
}
