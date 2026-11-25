package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.adapter.SongRow
import java.text.Normalizer

enum class LikedSort(val label: Int) {
    ADDED(R.string.liked_sort_added),
    TITLE(R.string.liked_sort_title),
    ARTIST(R.string.liked_sort_artist),
}

/** Liked Songs' find-in-list, sorts and date groups. */
object LikedSongs {
    private const val DAY = 24 * 60 * 60 * 1000L
    private val marks = Regex("\\p{Mn}+")

    /** Lower case without accents, so "beyonce" finds "Beyoncé". */
    @JvmStatic
    fun normalize(text: String?): String =
        marks.replace(Normalizer.normalize(text.orEmpty(), Normalizer.Form.NFD), "").lowercase()

    @JvmStatic
    fun matches(song: Child, query: String): Boolean {
        val q = normalize(query.trim())
        return q.isEmpty() || listOf(song.title, song.artist, song.album).any { normalize(it).contains(q) }
    }

    /** "This Week", "This Month" or "Earlier" for a song liked at [likedAt]; null dates count as earlier. */
    @JvmStatic
    fun group(likedAt: Long?, now: Long): Int = when {
        likedAt != null && now - likedAt < 7 * DAY -> R.string.liked_group_week
        likedAt != null && now - likedAt < 31 * DAY -> R.string.liked_group_month
        else -> R.string.liked_group_earlier
    }

    /**
     * The rows for [songs]: newest first under date groups, or one A–Z list by title or artist.
     * [label] turns a string resource into text; [downloaded] says which songs are on the device.
     */
    @JvmStatic
    fun rows(
        songs: List<Child>,
        query: String,
        sort: LikedSort,
        now: Long,
        downloaded: Set<String>,
        label: (Int) -> String,
    ): List<SongRow> {
        val indexed = songs.withIndex().filter { matches(it.value, query) }
        val track = { i: IndexedValue<Child> ->
            SongRow.Track(i.value, i.index, SearchSections.joined(i.value.artist, i.value.album), i.value.id in downloaded, liked = true)
        }
        return when (sort) {
            LikedSort.ADDED -> buildList {
                var current: Int? = null
                indexed.sortedByDescending { it.value.starred?.time ?: Long.MIN_VALUE }.forEach {
                    val group = group(it.value.starred?.time, now)
                    if (group != current) {
                        add(SongRow.Header(label(group)))
                        current = group
                    }
                    add(track(it))
                }
            }
            LikedSort.TITLE -> indexed.sortedWith(compareBy({ normalize(it.value.title) }, { normalize(it.value.artist) })).map(track)
            LikedSort.ARTIST -> indexed.sortedWith(compareBy({ normalize(it.value.artist) }, { normalize(it.value.title) })).map(track)
        }
    }

    /** When the newest song was liked, for "Updated …". */
    @JvmStatic
    fun lastLiked(songs: List<Child>): Long? = songs.mapNotNull { it.starred?.time }.maxOrNull()
}
