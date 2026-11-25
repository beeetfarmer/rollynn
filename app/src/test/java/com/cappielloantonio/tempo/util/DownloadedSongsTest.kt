package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.adapter.SongRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadedSongsTest {
    private fun song(id: String, title: String, artist: String, album: String = "LP", size: Long? = 1_000) =
        Child(id).apply { this.title = title; this.artist = artist; this.album = album; this.size = size }

    // Newest first, as the database hands them over.
    private val songs = listOf(
        song("1", "Neon Tides", "Halcyon Drive", size = 8_200_000),
        song("2", "after Hours", "The Lanterns", size = 7_600_000),
        song("3", "Bright Monsoon", "Kavya Rao", size = 9_100_000),
        song("4", "Ángel", "Arjun", size = null),
        song("5", "99 Luftballons", "Nena", size = 5_000_000),
    )

    private fun titles(rows: List<SongRow>) = rows.map {
        when (it) {
            is SongRow.Header -> "#${it.label}"
            is SongRow.Track -> it.song.title!!
            else -> "?"
        }
    }

    private fun rows(sort: DownloadedSongSort, query: String = "") = DownloadedSongs.rows(songs, query, sort) { "${it / 1_000_000} MB" }

    @Test
    fun titleSortFilesUnderLettersWithAccentsFoldedAndNumbersLast() {
        assertEquals(
            listOf("#A", "after Hours", "Ángel", "#B", "Bright Monsoon", "#N", "Neon Tides", "##", "99 Luftballons"),
            titles(rows(DownloadedSongSort.TITLE)),
        )
        assertEquals(true, rows(DownloadedSongSort.TITLE).filterIsInstance<SongRow.Header>().all { it.letter })
    }

    @Test
    fun artistSortIgnoresTheAndFilesByArtist() {
        assertEquals(
            listOf("#A", "Ángel", "#H", "Neon Tides", "#K", "Bright Monsoon", "#L", "after Hours", "#N", "99 Luftballons"),
            titles(rows(DownloadedSongSort.ARTIST)),
        )
    }

    @Test
    fun recentlyDownloadedKeepsTheNewestFirstWithoutLetters() {
        assertEquals(listOf("Neon Tides", "after Hours", "Bright Monsoon", "Ángel", "99 Luftballons"), titles(rows(DownloadedSongSort.RECENT)))
        assertEquals(false, DownloadedSongs.lettered(DownloadedSongSort.RECENT))
    }

    @Test
    fun sizeSortPutsTheBiggestFirst() {
        assertEquals(listOf("Bright Monsoon", "Neon Tides", "after Hours", "99 Luftballons", "Ángel"), titles(rows(DownloadedSongSort.SIZE)))
    }

    @Test
    fun rowsShowArtistAlbumAndSize() {
        val row = rows(DownloadedSongSort.RECENT).filterIsInstance<SongRow.Track>()
        assertEquals("Halcyon Drive · LP", row[0].subtitle)
        assertEquals("8 MB", row[0].detail)
        assertNull("no size, no number", row.single { it.song.id == "4" }.detail)
    }

    @Test
    fun findingMatchesTitleArtistOrAlbum() {
        assertEquals(listOf("#B", "Bright Monsoon"), titles(rows(DownloadedSongSort.TITLE, "kavya")))
        assertEquals(listOf("#A", "Ángel"), titles(rows(DownloadedSongSort.TITLE, "angel")))
        assertEquals(emptyList<String>(), titles(rows(DownloadedSongSort.TITLE, "nothing like this")))
    }

    @Test
    fun theTotalAddsUpEverySize() {
        assertEquals(29_900_000L, DownloadedSongs.totalBytes(songs))
    }
}
