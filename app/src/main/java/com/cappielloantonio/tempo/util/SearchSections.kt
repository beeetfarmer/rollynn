package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.RecentSearch
import com.cappielloantonio.tempo.popinn.PopinnVideo
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.Genre
import com.google.gson.Gson
import kotlin.random.Random

enum class SearchFilter { TOP, SONGS, ARTISTS, ALBUMS, VIDEOS }

/** Everything found for a query so far; the filtered views add pages to these lists. */
data class SearchResults(
    val songs: List<Child> = emptyList(),
    val artists: List<ArtistID3> = emptyList(),
    val albums: List<AlbumID3> = emptyList(),
    val videos: List<PopinnVideo> = emptyList(),
) {
    val isEmpty get() = songs.isEmpty() && artists.isEmpty() && albums.isEmpty() && videos.isEmpty()
}

/** The single best match, shown first in a card. */
sealed interface TopResult {
    data class Artist(val artist: ArtistID3) : TopResult
    data class Album(val album: AlbumID3) : TopResult
    /** [index] is the song's place in the songs list, so playing it queues the rest. */
    data class Song(val song: Child, val index: Int) : TopResult
    data class Video(val video: PopinnVideo) : TopResult
}

/** One row of the results list. */
sealed interface SearchItem {
    data class Header(val title: Int, val seeAll: SearchFilter?) : SearchItem
    data class Top(val result: TopResult) : SearchItem
    data class Song(val song: Child, val index: Int, val withAlbum: Boolean) : SearchItem
    data class Artists(val artists: List<ArtistID3>) : SearchItem
    data class Albums(val albums: List<AlbumID3>) : SearchItem
    data class Videos(val videos: List<PopinnVideo>) : SearchItem
    data class ArtistRow(val artist: ArtistID3) : SearchItem
    data class AlbumTile(val album: AlbumID3) : SearchItem
    data class VideoTile(val video: PopinnVideo) : SearchItem
    object Skeleton : SearchItem
}

object SearchSections {
    /** Songs shown in the Top Results view; "See All" shows the rest. */
    const val TOP_SONGS = 4

    /**
     * Picks the top result: the kind whose first match is named most like the query (exact, then
     * starts with, then contains), preferring artist, album, song and video in that order on a tie.
     */
    @JvmStatic
    fun topResult(query: String, results: SearchResults): TopResult? {
        val q = query.trim().lowercase()
        val candidates = listOfNotNull(
            results.artists.firstOrNull()?.let { TopResult.Artist(it) to it.name },
            results.albums.firstOrNull()?.let { TopResult.Album(it) to it.name },
            results.songs.firstOrNull()?.let { TopResult.Song(it, 0) to it.title },
            results.videos.firstOrNull()?.let { TopResult.Video(it) to it.title },
        )
        // maxByOrNull keeps the first of equal scores, so the order above breaks ties.
        return candidates.maxByOrNull { (_, name) -> score(q, name) }?.first
    }

    private fun score(query: String, name: String?): Int {
        val n = name?.trim()?.lowercase() ?: return 0
        return when {
            n == query -> 3
            n.startsWith(query) -> 2
            n.contains(query) -> 1
            else -> 0
        }
    }

    /** The rows for [filter]. Sections without results are left out. */
    @JvmStatic
    fun build(query: String, filter: SearchFilter, results: SearchResults): List<SearchItem> = when (filter) {
        SearchFilter.TOP -> buildList {
            topResult(query, results)?.let {
                add(SearchItem.Header(R.string.search_title_top_result, null))
                add(SearchItem.Top(it))
            }
            if (results.songs.isNotEmpty()) {
                add(SearchItem.Header(R.string.search_title_song, SearchFilter.SONGS.takeIf { results.songs.size > TOP_SONGS }))
                results.songs.take(TOP_SONGS).forEachIndexed { i, song -> add(SearchItem.Song(song, i, withAlbum = false)) }
            }
            if (results.artists.isNotEmpty()) {
                add(SearchItem.Header(R.string.search_title_artist, SearchFilter.ARTISTS))
                add(SearchItem.Artists(results.artists))
            }
            if (results.albums.isNotEmpty()) {
                add(SearchItem.Header(R.string.search_title_album, SearchFilter.ALBUMS))
                add(SearchItem.Albums(results.albums))
            }
            if (results.videos.isNotEmpty()) {
                add(SearchItem.Header(R.string.search_title_music_video, SearchFilter.VIDEOS))
                add(SearchItem.Videos(results.videos))
            }
        }
        SearchFilter.SONGS -> results.songs.mapIndexed { i, song -> SearchItem.Song(song, i, withAlbum = true) }
        SearchFilter.ARTISTS -> results.artists.map { SearchItem.ArtistRow(it) }
        SearchFilter.ALBUMS -> results.albums.map { SearchItem.AlbumTile(it) }
        SearchFilter.VIDEOS -> results.videos.map { SearchItem.VideoTile(it) }
    }

    /** Whether [filter] shows nothing for these results. */
    @JvmStatic
    fun isEmpty(filter: SearchFilter, results: SearchResults) = when (filter) {
        SearchFilter.TOP -> results.isEmpty
        SearchFilter.SONGS -> results.songs.isEmpty()
        SearchFilter.ARTISTS -> results.artists.isEmpty()
        SearchFilter.ALBUMS -> results.albums.isEmpty()
        SearchFilter.VIDEOS -> results.videos.isEmpty()
    }

    /** [count] named genres in random order, for the browse categories. */
    @JvmStatic
    fun pickCategories(genres: List<Genre>, count: Int, random: Random): List<Genre> =
        genres.filter { !it.genre.isNullOrBlank() }.shuffled(random).take(count)

    /** "<a> · <b>", leaving out whichever part is missing. */
    @JvmStatic
    fun joined(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.joinToString(" · ")
}

/** Recent searches: what is stored for each kind, and reading it back. */
object RecentSearches {
    private val gson = Gson()

    @JvmStatic
    fun query(query: String, now: Long) = RecentSearch(query.trim(), now, RecentSearch.TYPE_QUERY, null)

    // Only what showing and opening the entry needs, which also keeps dates out of the JSON.
    @JvmStatic
    fun artist(artist: ArtistID3, now: Long) = RecentSearch(
        "${RecentSearch.TYPE_ARTIST}:${artist.id}", now, RecentSearch.TYPE_ARTIST,
        gson.toJson(ArtistID3(id = artist.id, name = artist.name, coverArtId = artist.coverArtId, albumCount = artist.albumCount)),
    )

    @JvmStatic
    fun album(album: AlbumID3, now: Long) = RecentSearch(
        "${RecentSearch.TYPE_ALBUM}:${album.id}", now, RecentSearch.TYPE_ALBUM,
        gson.toJson(AlbumID3(id = album.id, name = album.name, artist = album.artist, artistId = album.artistId,
            coverArtId = album.coverArtId, songCount = album.songCount, year = album.year, played = null)),
    )

    @JvmStatic
    fun video(video: PopinnVideo, now: Long) = RecentSearch(
        "${RecentSearch.TYPE_VIDEO}:${video.id}", now, RecentSearch.TYPE_VIDEO, gson.toJson(video),
    )

    /** The stored item, or null for a query or an entry that can't be read back. */
    @JvmStatic
    fun item(recent: RecentSearch): Any? = runCatching {
        when (recent.type) {
            RecentSearch.TYPE_ARTIST -> gson.fromJson(recent.payload, ArtistID3::class.java)
            RecentSearch.TYPE_ALBUM -> gson.fromJson(recent.payload, AlbumID3::class.java)
            RecentSearch.TYPE_VIDEO -> gson.fromJson(recent.payload, PopinnVideo::class.java)
            else -> null
        }
    }.getOrNull()
}
