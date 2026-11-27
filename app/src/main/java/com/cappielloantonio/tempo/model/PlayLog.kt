package com.cappielloantonio.tempo.model

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.cappielloantonio.tempo.subsonic.models.Child

/**
 * One counted play of a song (past the scrobble threshold), kept on the device. Servers only
 * know a song's last play, so Flashback, Best of and Your top songs come from this log.
 * The song's details are copied in so old plays still show without asking the server.
 */
@Keep
@Entity(tableName = "play_log", indices = [Index("played_at")])
data class PlayLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "song_id") val songId: String,
    val title: String? = null,
    val artist: String? = null,
    @ColumnInfo(name = "artist_id") val artistId: String? = null,
    val album: String? = null,
    @ColumnInfo(name = "album_id") val albumId: String? = null,
    @ColumnInfo(name = "cover_art_id") val coverArtId: String? = null,
    /** Seconds. */
    val duration: Int = 0,
    @ColumnInfo(name = "played_at") val playedAt: Long = System.currentTimeMillis(),
    val server: String? = null,
) {
    fun toChild() = Child(songId).also {
        it.title = title
        it.artist = artist
        it.artistId = artistId
        it.album = album
        it.albumId = albumId
        it.coverArtId = coverArtId
        it.duration = duration
        it.type = "music"
    }
}

/** A song and how often it was played in some stretch of time. */
@Keep
data class PlayCount(
    @ColumnInfo(name = "song_id") val songId: String,
    val title: String?,
    val artist: String?,
    @ColumnInfo(name = "artist_id") val artistId: String?,
    val album: String?,
    @ColumnInfo(name = "album_id") val albumId: String?,
    @ColumnInfo(name = "cover_art_id") val coverArtId: String?,
    val duration: Int,
    val plays: Int,
) {
    fun toChild() = PlayLog(0, songId, title, artist, artistId, album, albumId, coverArtId, duration).toChild()
}
