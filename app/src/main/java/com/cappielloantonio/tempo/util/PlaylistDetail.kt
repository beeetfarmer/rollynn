package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.ui.adapter.SongRow

/** Where a playlist's download stands, for its download button and the line under it. */
sealed interface PlaylistDownload {
    object None : PlaylistDownload
    data class Busy(val done: Int, val total: Int) : PlaylistDownload
    data class Done(val bytes: Long) : PlaylistDownload
}

/** What saving the edit page sends: new details, and the songs in their new order. */
data class PlaylistEdits(val details: Boolean, val name: String, val comment: String, val songs: List<String>?) {
    val isEmpty get() = !details && songs == null
}

enum class PlaylistSongSort { DEFAULT, ARTIST, TITLE }

/** An opened playlist's song list, recommendations and download state. */
object PlaylistDetail {
    /** [busy] while this page's download runs; otherwise any downloaded song counts as downloaded. */
    @JvmStatic
    fun download(busy: Boolean, done: Int, total: Int, bytes: Long): PlaylistDownload = when {
        busy && done < total -> PlaylistDownload.Busy(done, total)
        done > 0 -> PlaylistDownload.Done(bytes)
        else -> PlaylistDownload.None
    }

    /** First artist only, as the old sort did: "A, B" sorts under A. */
    private fun firstArtist(song: Child) = song.artist?.split(Regex("[,/;&•]"))?.first()?.trim().orEmpty()

    @JvmStatic
    fun rows(
        songs: List<Child>,
        query: String,
        sort: PlaylistSongSort,
        downloaded: Set<String>,
        recommendations: List<Child>,
        added: Set<String>,
    ): List<SongRow> {
        val tracks = songs.withIndex().filter { LikedSongs.matches(it.value, query) }
        val sorted = when (sort) {
            PlaylistSongSort.DEFAULT -> tracks
            PlaylistSongSort.ARTIST -> tracks.sortedBy { LikedSongs.normalize(firstArtist(it.value)) }
            PlaylistSongSort.TITLE -> tracks.sortedBy { LikedSongs.normalize(it.value.title) }
        }
        val rows = sorted.map { SongRow.Track(it.value, it.index, it.value.artist.orEmpty(), it.value.id in downloaded) }
        val empty = when {
            songs.isEmpty() -> listOf(SongRow.Message(R.string.playlist_page_empty, R.string.playlist_page_empty_hint))
            rows.isEmpty() -> listOf(SongRow.Message(R.string.liked_no_matches, R.string.playlist_page_no_matches_hint))
            else -> emptyList()
        }
        // Suggestions only while the whole list shows.
        val recs = if (recommendations.isEmpty() || query.isNotBlank()) emptyList()
        else listOf(SongRow.Section(R.string.playlist_recommended, R.string.playlist_recommended_subtitle)) +
            recommendations.map { SongRow.Recommendation(it, it.id in added) }
        return rows + empty + recs
    }

    /** Up to [limit] of [similar], leaving out songs already in the playlist and repeats. */
    @JvmStatic
    fun recommendations(similar: List<Child>, inPlaylist: Set<String>, limit: Int = 10): List<Child> =
        similar.filter { it.id !in inPlaylist }.distinctBy { it.id }.take(limit)

    /** Only what changed: a rename or description, and the song list only if it's different. */
    @JvmStatic
    fun edits(
        oldName: String?,
        oldComment: String?,
        oldSongs: List<String>?,
        name: String,
        comment: String,
        songs: List<String>?,
    ): PlaylistEdits {
        val details = name != oldName.orEmpty() || comment != oldComment.orEmpty()
        // Not loaded yet means not touched.
        val newSongs = songs?.takeIf { oldSongs != null && it != oldSongs }
        return PlaylistEdits(details, name, comment, newSongs)
    }
}
