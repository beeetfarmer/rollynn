package com.cappielloantonio.tempo.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.database.AppDatabase
import com.cappielloantonio.tempo.databinding.ViewSeeAllHeaderBinding
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.Genre
import com.cappielloantonio.tempo.ui.adapter.PlaylistLibraryAdapter
import com.cappielloantonio.tempo.ui.adapter.SongRow
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.LikedSongs
import com.cappielloantonio.tempo.util.SearchSections
import com.cappielloantonio.tempo.viewmodel.SongListPageViewModel

/**
 * A See all list of songs (Recently played, Top songs, a genre, a year, an artist's top songs…),
 * styled like Liked Songs: back link, big title and count, Play and Shuffle, find and sort pills,
 * then the songs in the shared rows.
 */
@OptIn(UnstableApi::class)
class SongListPageFragment : SongPageFragment() {
    private val model: SongListPageViewModel by activityViewModels()
    private var header: ViewSeeAllHeaderBinding? = null
    private var all: List<Child>? = null
    private var downloaded: Set<String> = emptySet()
    private var query = ""
    private var sort = SongSort.DEFAULT
    private var loadingMore = false

    /** The songs showing, in the order shown: tapping one plays these. */
    private var visible = emptyList<Child>()

    override fun createHeader(inflater: LayoutInflater, parent: ViewGroup): View {
        readArguments()
        val h = ViewSeeAllHeaderBinding.inflate(inflater, parent, false)
        header = h
        ImmersivePage.padBelowStatusBar(h.root)
        h.seeAllActions.root.isVisible = true
        h.seeAllActions.pagePlay.setOnClickListener { play(visible) }
        h.seeAllActions.pageShuffle.setOnClickListener { play(visible, shuffle = true) }
        SeeAll.bind(this, h, model.toolbarTitle.orEmpty(), SongSort.values().map { getString(it.label) }, sort.ordinal,
            onSort = { sort = SongSort.values()[it]; render() },
            onQuery = { query = it; render() })
        return h.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        model.songList.observe(viewLifecycleOwner) { list ->
            if (list == null) return@observe
            loadingMore = false
            all = list
            render()
        }
        // Genres and years come a page at a time.
        recycler?.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val lm = rv.layoutManager as? LinearLayoutManager ?: return
                if (dy > 0 && !loadingMore && lm.findLastVisibleItemPosition() >= lm.itemCount - 5) {
                    loadingMore = true
                    model.getSongsByPage(viewLifecycleOwner)
                }
            }
        })
        Thread {
            val ids = runCatching { AppDatabase.getInstance().downloadDao().allSync.map { it.id }.toSet() }.getOrDefault(emptySet())
            view.post { downloaded = ids; render() }
        }.start()
    }

    override fun onDestroyView() {
        header = null
        super.onDestroyView()
    }

    override fun queue() = visible

    private fun render() {
        val h = header ?: return
        val songs = all
        SeeAll.count(h, songs?.let { PlaylistLibraryAdapter.songs(requireContext(), it.size) }.orEmpty())
        h.seeAllActions.pagePlay.isEnabled = !songs.isNullOrEmpty()
        h.seeAllActions.pageShuffle.isEnabled = !songs.isNullOrEmpty()
        val rows = rows(songs.orEmpty(), query, sort, downloaded, model.title == Constants.MEDIA_TOP_PLAYED) { count ->
            resources.getQuantityString(R.plurals.home_plays, count, count)
        }
        visible = rows.map { it.song }
        this.songs.submitList(when {
            songs == null -> emptyList()
            songs.isEmpty() -> listOf(SongRow.Message(R.string.see_all_empty, R.string.see_all_empty_hint))
            rows.isEmpty() -> listOf(SongRow.Message(R.string.liked_no_matches, R.string.liked_no_matches_hint))
            model.title == Constants.MEDIA_RECENTLY_PLAYED && sort == SongSort.DEFAULT -> byDatePlayed(rows, System.currentTimeMillis(), ::getString)
            else -> rows
        })
    }

    /** Which list this page shows, from the arguments it was opened with. */
    private fun readArguments() {
        val args = requireArguments()
        fun has(key: String) = args.getString(key) != null
        when {
            has(Constants.MEDIA_RECENTLY_PLAYED) -> set(Constants.MEDIA_RECENTLY_PLAYED, getString(R.string.song_list_page_recently_played))
            has(Constants.MEDIA_MOST_PLAYED) -> set(Constants.MEDIA_MOST_PLAYED, getString(R.string.song_list_page_most_played))
            has(Constants.MEDIA_RECENTLY_ADDED) -> set(Constants.MEDIA_RECENTLY_ADDED, getString(R.string.song_list_page_recently_added))
            has(Constants.MEDIA_BY_GENRE) -> {
                model.genre = args.getParcelable<Genre>(Constants.GENRE_OBJECT)
                set(Constants.MEDIA_BY_GENRE, model.genre?.genre.orEmpty())
            }
            has(Constants.MEDIA_BY_ARTIST) -> {
                model.artist = args.getParcelable<ArtistID3>(Constants.ARTIST_OBJECT)
                set(Constants.MEDIA_BY_ARTIST, getString(R.string.song_list_page_top, model.artist?.name))
            }
            has(Constants.MEDIA_BY_GENRES) -> {
                model.filters = args.getStringArrayList("filters_list") ?: arrayListOf()
                model.filterNames = args.getStringArrayList("filter_name_list") ?: arrayListOf()
                set(Constants.MEDIA_BY_GENRES, model.filtersTitle)
            }
            has(Constants.MEDIA_BY_YEAR) -> {
                model.year = args.getInt("year_object")
                set(Constants.MEDIA_BY_YEAR, getString(R.string.song_list_page_year, model.year))
            }
            has(Constants.MEDIA_TOP_PLAYED) -> set(Constants.MEDIA_TOP_PLAYED, getString(R.string.song_list_page_top_played))
            has(Constants.MEDIA_STARRED) -> set(Constants.MEDIA_STARRED, getString(R.string.song_list_page_starred))
            has(Constants.MEDIA_DOWNLOADED) -> set(Constants.MEDIA_DOWNLOADED, getString(R.string.song_list_page_downloaded))
            args.getParcelableArrayList<Child>(Constants.TRACKS_OBJECT) != null -> {
                // A list handed over as is, e.g. Home's Your top songs.
                model.given = args.getParcelableArrayList(Constants.TRACKS_OBJECT)
                set(Constants.MEDIA_CHRONOLOGY, args.getString(Constants.SONG_LIST_TITLE, ""))
            }
            args.getParcelable<AlbumID3>(Constants.ALBUM_OBJECT) != null -> {
                model.album = args.getParcelable(Constants.ALBUM_OBJECT)
                set(Constants.MEDIA_FROM_ALBUM, model.album?.name.orEmpty())
            }
        }
    }

    private fun set(title: String, label: String) {
        model.title = title
        model.toolbarTitle = label
    }

    enum class SongSort(val label: Int) { DEFAULT(R.string.menu_sort_default), TITLE(R.string.liked_sort_title), ARTIST(R.string.liked_sort_artist) }

    companion object {
        /** [rows], newest play first, under Liked Songs' date groups by when each song was played. */
        @JvmStatic
        fun byDatePlayed(rows: List<SongRow.Track>, now: Long, label: (Int) -> String): List<SongRow> =
            rows.groupBy { LikedSongs.group(it.song.playedAt, now) }
                .flatMap { (group, tracks) -> listOf(SongRow.Header(label(group))) + tracks }

        /**
         * The rows for [songs] matching [query], in [sort] order ([SongSort.DEFAULT] keeps the
         * list's own, such as most played first). [plays] shows each song's play count.
         */
        @JvmStatic
        fun rows(songs: List<Child>, query: String, sort: SongSort, downloaded: Set<String>, plays: Boolean,
                 playLabel: (Int) -> String): List<SongRow.Track> {
            val shown = songs.withIndex().filter { LikedSongs.matches(it.value, query) }
            val ordered = when (sort) {
                SongSort.DEFAULT -> shown
                SongSort.TITLE -> shown.sortedWith(compareBy({ LikedSongs.normalize(it.value.title) }, { LikedSongs.normalize(it.value.artist) }))
                SongSort.ARTIST -> shown.sortedWith(compareBy({ LikedSongs.normalize(it.value.artist) }, { LikedSongs.normalize(it.value.title) }))
            }
            return ordered.map { (i, song) ->
                SongRow.Track(song, i, SearchSections.joined(song.artist, song.album), song.id in downloaded,
                    liked = song.starred != null, key = "$i:${song.id}",
                    detail = song.playCount?.takeIf { plays && it > 0 }?.let { playLabel(it.toInt()) })
            }
        }
    }
}
