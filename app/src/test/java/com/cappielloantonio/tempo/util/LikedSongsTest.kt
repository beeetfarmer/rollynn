package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.adapter.SongRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class LikedSongsTest {
    private val day = 24 * 60 * 60 * 1000L
    private val now = 1_000 * day

    private fun song(id: String, title: String, artist: String = "Artist", album: String = "Album", likedDaysAgo: Int? = 0) =
        Child(id).apply {
            this.title = title
            this.artist = artist
            this.album = album
            starred = likedDaysAgo?.let { Date(now - it * day) }
        }

    private fun label(res: Int) = when (res) {
        R.string.liked_group_week -> "This Week"
        R.string.liked_group_month -> "This Month"
        R.string.liked_group_earlier -> "Earlier"
        else -> "?"
    }

    private fun show(rows: List<SongRow>) = rows.map {
        when (it) {
            is SongRow.Header -> "#${it.label}"
            is SongRow.Track -> it.song.title!!
            else -> it.toString()
        }
    }

    private fun rows(songs: List<Child>, query: String = "", sort: LikedSort = LikedSort.ADDED, downloaded: Set<String> = emptySet()) =
        LikedSongs.rows(songs, query, sort, now, downloaded, ::label)

    @Test
    fun findingIgnoresCaseAndAccents() {
        val beyonce = song("1", "Halo", artist = "Beyoncé")
        assertTrue(LikedSongs.matches(beyonce, "beyonce"))
        assertTrue(LikedSongs.matches(beyonce, "  HALO "))
        assertTrue(LikedSongs.matches(song("2", "Crème Brûlée"), "creme brulee"))
        assertFalse(LikedSongs.matches(beyonce, "adele"))
    }

    @Test
    fun findingLooksAtTitleArtistAndAlbum() {
        val track = song("1", "Neon Tides", artist = "Halcyon Drive", album = "Night Shift")
        assertTrue(LikedSongs.matches(track, "tides"))
        assertTrue(LikedSongs.matches(track, "halcyon"))
        assertTrue(LikedSongs.matches(track, "night"))
        assertTrue("an empty search finds everything", LikedSongs.matches(track, ""))
    }

    @Test
    fun groupsSplitAtAWeekAndAMonth() {
        assertEquals(R.string.liked_group_week, LikedSongs.group(now, now))
        assertEquals(R.string.liked_group_week, LikedSongs.group(now - 6 * day, now))
        assertEquals(R.string.liked_group_month, LikedSongs.group(now - 7 * day, now))
        assertEquals(R.string.liked_group_month, LikedSongs.group(now - 30 * day, now))
        assertEquals(R.string.liked_group_earlier, LikedSongs.group(now - 31 * day, now))
        assertEquals("no date counts as earlier", R.string.liked_group_earlier, LikedSongs.group(null, now))
    }

    @Test
    fun recentlyAddedIsNewestFirstUnderDateGroups() {
        val songs = listOf(
            song("1", "Old", likedDaysAgo = 90),
            song("2", "Today", likedDaysAgo = 0),
            song("3", "Fortnight", likedDaysAgo = 14),
            song("4", "Yesterday", likedDaysAgo = 1),
            song("5", "Undated", likedDaysAgo = null),
        )
        assertEquals(listOf("#This Week", "Today", "Yesterday", "#This Month", "Fortnight", "#Earlier", "Old", "Undated"), show(rows(songs)))
    }

    @Test
    fun emptyGroupsAreLeftOut() {
        val songs = listOf(song("1", "Old", likedDaysAgo = 90), song("2", "Today"))
        assertEquals(listOf("#This Week", "Today", "#Earlier", "Old"), show(rows(songs)))
    }

    @Test
    fun titleAndArtistSortsAreOneFlatList() {
        val songs = listOf(
            song("1", "banana", artist = "Zed"),
            song("2", "Apple", artist = "Mia"),
            song("3", "Éclair", artist = "anna"),
        )
        assertEquals(listOf("Apple", "banana", "Éclair"), show(rows(songs, sort = LikedSort.TITLE)))
        assertEquals(listOf("Éclair", "Apple", "banana"), show(rows(songs, sort = LikedSort.ARTIST)))
    }

    @Test
    fun aSearchKeepsTheGroupingOfWhatMatches() {
        val songs = listOf(song("1", "Rain", likedDaysAgo = 90), song("2", "Sun"), song("3", "Rainbow"))
        assertEquals(listOf("#This Week", "Rainbow", "#Earlier", "Rain"), show(rows(songs, query = "rain")))
        assertEquals(emptyList<String>(), show(rows(songs, query = "snow")))
    }

    @Test
    fun rowsSayWhatsDownloadedAndKeepTheirPlace() {
        val songs = listOf(song("1", "B", album = "One"), song("2", "A", album = ""))
        val tracks = rows(songs, sort = LikedSort.TITLE, downloaded = setOf("1")).filterIsInstance<SongRow.Track>()
        assertEquals(listOf(1, 0), tracks.map { it.index })
        assertEquals(listOf(false, true), tracks.map { it.downloaded })
        assertEquals(listOf("Artist", "Artist · One"), tracks.map { it.subtitle })
        assertTrue(tracks.all { it.liked })
    }

    @Test
    fun lastLikedIsTheNewestDate() {
        assertEquals(now - day, LikedSongs.lastLiked(listOf(song("1", "a", likedDaysAgo = 5), song("2", "b", likedDaysAgo = 1))))
        assertNull(LikedSongs.lastLiked(listOf(song("1", "a", likedDaysAgo = null))))
    }
}
