package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.ui.fragment.LibraryPage

enum class DownloadedSongSort { TITLE, ARTIST, RECENT, SIZE }

/** The Songs half of Downloads: every downloaded song, findable and sorted, A–Z under letters. */
object DownloadedSongs {
    /** Sorts that file songs under letters, and so get headings and the A–Z rail. */
    @JvmStatic
    fun lettered(sort: DownloadedSongSort) = sort == DownloadedSongSort.TITLE || sort == DownloadedSongSort.ARTIST

    /**
     * [songs] newest first, as the database hands them over, which is the Recently Downloaded
     * order. [size] formats a song's size for the end of its row.
     */
    @JvmStatic
    fun rows(songs: List<Child>, query: String, sort: DownloadedSongSort, size: (Long) -> String): List<SongRow> {
        val matching = songs.filter { LikedSongs.matches(it, query) }
        val title = { s: Child -> LikedSongs.normalize(s.title) }
        val sorted = when (sort) {
            DownloadedSongSort.TITLE -> matching.sortedWith(ArtistIndex.alphabetical { it.title })
            DownloadedSongSort.ARTIST -> matching.sortedWith(ArtistIndex.alphabetical<Child> { it.artist }.thenBy(title))
            DownloadedSongSort.RECENT -> matching
            DownloadedSongSort.SIZE -> matching.sortedByDescending { it.size ?: 0L }
        }
        val rows = mutableListOf<SongRow>()
        var last: String? = null
        sorted.forEachIndexed { i, song ->
            if (lettered(sort)) {
                val letter = LibraryPage.letter(if (sort == DownloadedSongSort.TITLE) song.title else song.artist)
                if (letter != last) rows += SongRow.Header(letter, letter = true).also { last = letter }
            }
            val subtitle = listOfNotNull(song.artist, song.album).filter { it.isNotBlank() }.joinToString(" · ")
            rows += SongRow.Track(song, i, subtitle, downloaded = false, key = "d${song.id}", detail = song.size?.takeIf { it > 0 }?.let(size))
        }
        return rows
    }

    /** All the songs' sizes added up. */
    @JvmStatic
    fun totalBytes(songs: List<Child>) = songs.sumOf { it.size ?: 0L }
}
