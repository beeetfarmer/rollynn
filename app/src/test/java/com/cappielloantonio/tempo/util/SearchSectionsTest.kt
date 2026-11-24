package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.RecentSearch
import com.cappielloantonio.tempo.popinn.PopinnVideo
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.Genre
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date
import kotlin.random.Random

class SearchSectionsTest {
    private fun song(id: String, title: String = "Song $id") = Child(id).apply { this.title = title; artist = "Artist" }
    private fun artist(name: String) = ArtistID3(id = "ar-$name", name = name)
    private fun album(name: String) = AlbumID3(id = "al-$name", name = name, artist = "Artist", year = 2001)
    private fun video(title: String) = PopinnVideo(id = "v-$title", title = title)

    // Top result

    @Test
    fun anExactNameBeatsTheOtherKinds() {
        val results = SearchResults(
            songs = listOf(song("1", "Waterloo")),
            artists = listOf(artist("ABBA Teens")),
            albums = listOf(album("abba")),
        )

        assertEquals(TopResult.Album(results.albums[0]), SearchSections.topResult(" ABBA ", results))
    }

    @Test
    fun startingWithTheQueryBeatsContainingIt() {
        val results = SearchResults(songs = listOf(song("1", "Dancing Queen")), artists = listOf(artist("The Queen")))

        assertEquals(TopResult.Song(results.songs[0], 0), SearchSections.topResult("danc", results))
    }

    @Test
    fun aTiePrefersArtistThenAlbumThenSongThenVideo() {
        val all = SearchResults(listOf(song("1", "x")), listOf(artist("x")), listOf(album("x")), listOf(video("x")))
        assertTrue(SearchSections.topResult("x", all) is TopResult.Artist)
        assertTrue(SearchSections.topResult("x", all.copy(artists = emptyList())) is TopResult.Album)
        assertTrue(SearchSections.topResult("x", all.copy(artists = emptyList(), albums = emptyList())) is TopResult.Song)
        assertTrue(SearchSections.topResult("x", SearchResults(videos = all.videos)) is TopResult.Video)
    }

    @Test
    fun nothingFoundHasNoTopResult() {
        assertNull(SearchSections.topResult("x", SearchResults()))
    }

    // Sections

    @Test
    fun topResultsListsEachKindThatHasMatchesInOrder() {
        val songs = (1..6).map { song("$it") }
        val results = SearchResults(songs, listOf(artist("A")), listOf(album("B")), listOf(video("C")))

        val items = SearchSections.build("a", SearchFilter.TOP, results)

        assertEquals(
            listOf(R.string.search_title_top_result, R.string.search_title_song, R.string.search_title_artist,
                R.string.search_title_album, R.string.search_title_music_video),
            items.filterIsInstance<SearchItem.Header>().map { it.title },
        )
        val shownSongs = items.filterIsInstance<SearchItem.Song>()
        assertEquals("only the first few songs", SearchSections.TOP_SONGS, shownSongs.size)
        assertEquals((0 until SearchSections.TOP_SONGS).toList(), shownSongs.map { it.index })
        assertFalse(shownSongs.any { it.withAlbum })
        assertEquals(SearchFilter.SONGS, items.filterIsInstance<SearchItem.Header>()[1].seeAll)
    }

    @Test
    fun emptyKindsAreLeftOut() {
        val items = SearchSections.build("a", SearchFilter.TOP, SearchResults(artists = listOf(artist("A"))))

        assertEquals(
            listOf(R.string.search_title_top_result, R.string.search_title_artist),
            items.filterIsInstance<SearchItem.Header>().map { it.title },
        )
    }

    @Test
    fun songsSeeAllOnlyShowsWhenThereAreMoreThanFit() {
        val items = SearchSections.build("a", SearchFilter.TOP, SearchResults(songs = listOf(song("1"), song("2"))))

        assertNull(items.filterIsInstance<SearchItem.Header>().single { it.title == R.string.search_title_song }.seeAll)
    }

    @Test
    fun filteredViewsListOneKind() {
        val results = SearchResults(listOf(song("1"), song("2")), listOf(artist("A")), listOf(album("B"), album("C")), listOf(video("D")))

        val songs = SearchSections.build("a", SearchFilter.SONGS, results)
        assertEquals(listOf(0, 1), songs.map { (it as SearchItem.Song).index })
        assertTrue("songs list their album", songs.all { (it as SearchItem.Song).withAlbum })
        assertEquals(listOf(SearchItem.ArtistRow(results.artists[0])), SearchSections.build("a", SearchFilter.ARTISTS, results))
        assertEquals(results.albums.map { SearchItem.AlbumTile(it) }, SearchSections.build("a", SearchFilter.ALBUMS, results))
        assertEquals(listOf(SearchItem.VideoTile(results.videos[0])), SearchSections.build("a", SearchFilter.VIDEOS, results))
    }

    @Test
    fun aFilterIsEmptyWhenItsKindIs() {
        val results = SearchResults(songs = listOf(song("1")))

        assertFalse(SearchSections.isEmpty(SearchFilter.TOP, results))
        assertFalse(SearchSections.isEmpty(SearchFilter.SONGS, results))
        assertTrue(SearchSections.isEmpty(SearchFilter.ALBUMS, results))
        assertTrue(SearchSections.isEmpty(SearchFilter.TOP, SearchResults()))
    }

    // Browse categories

    private fun genres(n: Int) = (1..n).map { Genre().apply { genre = "G$it"; songCount = it } }

    @Test
    fun categoriesAreARandomPickOfNamedGenres() {
        val all = genres(20) + Genre().apply { genre = " " } + Genre()

        val picked = SearchSections.pickCategories(all, 8, Random(1))

        assertEquals(8, picked.size)
        assertEquals("no repeats", 8, picked.map { it.genre }.toSet().size)
        assertTrue("only named genres", picked.all { !it.genre.isNullOrBlank() })
        assertTrue("not just the first ones", picked.map { it.genre } != all.take(8).map { it.genre })
    }

    @Test
    fun categoriesChangeBetweenPicks() {
        val all = genres(20)
        val random = Random(7)

        val picks = (1..5).map { SearchSections.pickCategories(all, 8, random).map { it.genre } }

        assertTrue(picks.toSet().size > 1)
    }

    @Test
    fun fewerGenresThanTilesShowsThemAll() {
        assertEquals(setOf("G1", "G2", "G3"), SearchSections.pickCategories(genres(3), 8, Random(1)).map { it.genre }.toSet())
    }

    @Test
    fun joinedSkipsMissingParts() {
        assertEquals("Song · Artist", SearchSections.joined("Song", "Artist"))
        assertEquals("Song", SearchSections.joined("Song", null))
        assertEquals("Artist", SearchSections.joined("", "Artist"))
    }

    @Test
    fun explicitComesFromTheServersStatus() {
        assertTrue(song("1").apply { explicitStatus = "explicit" }.isExplicit)
        assertFalse(song("1").apply { explicitStatus = "clean" }.isExplicit)
        assertFalse(song("1").isExplicit)
    }

    // Recent searches

    @Test
    fun aQueryIsStoredAsItsText() {
        val recent = RecentSearches.query("  abba ", 7)

        assertEquals(RecentSearch("abba", 7, RecentSearch.TYPE_QUERY, null), recent)
        assertNull(RecentSearches.item(recent))
    }

    @Test
    fun itemsAreKeyedByKindAndIdAndReadBack() {
        val artist = ArtistID3(id = "1", name = "ABBA", coverArtId = "c1", albumCount = 9, starred = Date())
        val album = AlbumID3(id = "2", name = "Arrival", artist = "ABBA", artistId = "1", coverArtId = "c2", year = 1976, created = Date())
        val video = PopinnVideo(id = "3", title = "Waterloo", artistName = "ABBA", playbackUrl = "http://v/3.m3u8")

        val storedArtist = RecentSearches.artist(artist, 1)
        val storedAlbum = RecentSearches.album(album, 1)
        val storedVideo = RecentSearches.video(video, 1)

        assertEquals("artist:1", storedArtist.search)
        assertEquals("album:2", storedAlbum.search)
        assertEquals("video:3", storedVideo.search)
        val a = RecentSearches.item(storedArtist) as ArtistID3
        assertEquals(listOf("1", "ABBA", "c1", 9), listOf(a.id, a.name, a.coverArtId, a.albumCount))
        assertNull("dates aren't stored", a.starred)
        val b = RecentSearches.item(storedAlbum) as AlbumID3
        assertEquals(listOf("2", "Arrival", "ABBA", "1", "c2", 1976), listOf(b.id, b.name, b.artist, b.artistId, b.coverArtId, b.year))
        assertNull(b.created)
        assertEquals(video, RecentSearches.item(storedVideo))
    }

    @Test
    fun anUnreadablePayloadIsSkipped() {
        assertNull(RecentSearches.item(RecentSearch("artist:1", 1, RecentSearch.TYPE_ARTIST, "{not json")))
    }
}
