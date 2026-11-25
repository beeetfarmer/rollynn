package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.ui.fragment.LibraryPage

/** One row of the Artists page: a letter heading or an artist. */
sealed interface ArtistRow {
    data class Letter(val letter: String) : ArtistRow
    data class Artist(val artist: ArtistID3) : ArtistRow
}

/** The Artists page's list: filtered, A–Z with "The" ignored, under letter headings. */
object ArtistIndex {
    @JvmStatic
    fun sortKey(name: String?) = LikedSongs.normalize(name.orEmpty().trim().removePrefix("The ").removePrefix("the "))

    /** A–Z by [sortKey], with names that start with no letter last, under "#". */
    @JvmStatic
    fun <T> alphabetical(name: (T) -> String?): Comparator<T> =
        compareBy<T>({ LibraryPage.letter(name(it)) == "#" }, { sortKey(name(it)) })

    /**
     * [headings] in the list layout; the grid has none. [byAlbumCount] honours the setting that
     * puts artists with the most albums first, which has no letters to file under.
     */
    @JvmStatic
    fun rows(artists: List<ArtistID3>, query: String, headings: Boolean, byAlbumCount: Boolean): List<ArtistRow> {
        val q = LikedSongs.normalize(query.trim())
        val matching = artists.filter { q.isEmpty() || LikedSongs.normalize(it.name.orEmpty()).contains(q) }
        val sorted = if (byAlbumCount) matching.sortedByDescending { it.albumCount } else matching.sortedWith(alphabetical { it.name })
        if (!headings || byAlbumCount) return sorted.map { ArtistRow.Artist(it) }
        val rows = mutableListOf<ArtistRow>()
        var last: String? = null
        sorted.forEach {
            val letter = LibraryPage.letter(it.name)
            if (letter != last) rows += ArtistRow.Letter(letter).also { last = letter }
            rows += ArtistRow.Artist(it)
        }
        return rows
    }
}
