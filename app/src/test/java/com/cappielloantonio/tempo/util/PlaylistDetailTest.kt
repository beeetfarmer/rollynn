package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.adapter.SongRow
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistDetailTest {
    private fun song(id: String, title: String = "Song $id", artist: String = "Artist $id") =
        Child(id).apply { this.title = title; this.artist = artist }

    private fun show(rows: List<SongRow>) = rows.map {
        when (it) {
            is SongRow.Track -> it.song.title!!
            is SongRow.Section -> "[recommended]"
            is SongRow.Recommendation -> "+${it.song.title}${if (it.added) " ✓" else ""}"
            is SongRow.Message -> "(${it.title})"
            is SongRow.Header -> "#${it.label}"
        }
    }

    private fun rows(
        songs: List<Child>,
        query: String = "",
        sort: PlaylistSongSort = PlaylistSongSort.DEFAULT,
        downloaded: Set<String> = emptySet(),
        recs: List<Child> = emptyList(),
        added: Set<String> = emptySet(),
    ) = PlaylistDetail.rows(songs, query, sort, downloaded, recs, added)

    @Test
    fun theDownloadButtonFollowsTheDownload() {
        assertEquals(PlaylistDownload.None, PlaylistDetail.download(busy = false, done = 0, total = 10, bytes = 0))
        assertEquals(PlaylistDownload.Busy(0, 10), PlaylistDetail.download(busy = true, done = 0, total = 10, bytes = 0))
        assertEquals(PlaylistDownload.Busy(4, 10), PlaylistDetail.download(busy = true, done = 4, total = 10, bytes = 40))
        assertEquals("finished", PlaylistDownload.Done(100), PlaylistDetail.download(busy = true, done = 10, total = 10, bytes = 100))
        assertEquals("some songs on the device count as downloaded", PlaylistDownload.Done(30),
            PlaylistDetail.download(busy = false, done = 3, total = 10, bytes = 30))
    }

    @Test
    fun songsKeepThePlaylistOrderAndTheirPlaceInIt() {
        val songs = listOf(song("1", "Zebra"), song("2", "Apple"), song("1", "Zebra"))
        val tracks = rows(songs).filterIsInstance<SongRow.Track>()
        assertEquals(listOf("Zebra", "Apple", "Zebra"), tracks.map { it.song.title })
        assertEquals("a song twice keeps both places", listOf(0, 1, 2), tracks.map { it.index })
    }

    @Test
    fun sortsByTitleOrFirstArtistKeepingTheServersIndex() {
        val songs = listOf(song("1", "beta", "Zed, Amy"), song("2", "Alpha", "Mia"), song("3", "Çello", "amy & Zed"))
        assertEquals(listOf("Alpha", "beta", "Çello"), show(rows(songs, sort = PlaylistSongSort.TITLE)))
        assertEquals(listOf("Çello", "Alpha", "beta"), show(rows(songs, sort = PlaylistSongSort.ARTIST)))
        assertEquals(listOf(2, 1, 0), rows(songs, sort = PlaylistSongSort.ARTIST).map { (it as SongRow.Track).index })
    }

    @Test
    fun findingFiltersAndSaysWhenNothingMatches() {
        val songs = listOf(song("1", "Night Drive"), song("2", "Morning"))
        assertEquals(listOf("Night Drive"), show(rows(songs, query = "NIGHT")))
        assertEquals(listOf("(${R.string.liked_no_matches})"), show(rows(songs, query = "noon")))
        assertEquals(listOf("(${R.string.playlist_page_empty})"), show(rows(emptyList())))
    }

    @Test
    fun rowsShowWhatsDownloaded() {
        val tracks = rows(listOf(song("1"), song("2")), downloaded = setOf("2")).filterIsInstance<SongRow.Track>()
        assertEquals(listOf(false, true), tracks.map { it.downloaded })
        assertEquals(listOf("Artist 1", "Artist 2"), tracks.map { it.subtitle })
    }

    @Test
    fun recommendationsFollowTheSongsWithTheirAddedState() {
        val shown = show(rows(listOf(song("1", "Mine")), recs = listOf(song("9", "New"), song("8", "Other")), added = setOf("8")))
        assertEquals(listOf("Mine", "[recommended]", "+New", "+Other ✓"), shown)
    }

    @Test
    fun recommendationsHideWhileSearchingOrWhenThereAreNone() {
        assertEquals(listOf("Mine"), show(rows(listOf(song("1", "Mine")), query = "mine", recs = listOf(song("9")))))
        assertEquals(listOf("Mine"), show(rows(listOf(song("1", "Mine")))))
    }

    @Test
    fun recommendationsLeaveOutWhatsInThePlaylistAndRepeats() {
        val similar = listOf(song("1"), song("2"), song("2"), song("3"), song("4"))
        assertEquals(listOf("2", "3"), PlaylistDetail.recommendations(similar, setOf("1", "4")).map { it.id })
        assertEquals(listOf("1", "2"), PlaylistDetail.recommendations(similar, emptySet(), limit = 2).map { it.id })
    }

    @Test
    fun savingAnEditSendsOnlyWhatChanged() {
        val ids = listOf("a", "b", "c")
        assertEquals(true, PlaylistDetail.edits("Mix", "Desc", ids, "Mix", "Desc", ids).isEmpty)
        assertEquals("a missing description equals an empty one", true, PlaylistDetail.edits("Mix", null, ids, "Mix", "", ids).isEmpty)

        val renamed = PlaylistDetail.edits("Mix", null, ids, "Mix 2", "", ids)
        assertEquals(true, renamed.details)
        assertEquals(null, renamed.songs)

        val reordered = PlaylistDetail.edits("Mix", null, ids, "Mix", "", listOf("c", "a", "b"))
        assertEquals(false, reordered.details)
        assertEquals(listOf("c", "a", "b"), reordered.songs)
        assertEquals(listOf("a"), PlaylistDetail.edits("Mix", null, ids, "Mix", "", listOf("a")).songs)
        assertEquals("songs never loaded aren't sent", null, PlaylistDetail.edits("Mix", null, null, "Mix", "", emptyList()).songs)
    }
}
