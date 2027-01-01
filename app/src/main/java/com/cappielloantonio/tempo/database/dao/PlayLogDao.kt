package com.cappielloantonio.tempo.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.cappielloantonio.tempo.model.PlayCount
import com.cappielloantonio.tempo.model.PlayLog

@Dao
interface PlayLogDao {
    @Insert
    fun insert(play: PlayLog): Long

    @Query("SELECT * FROM play_log WHERE server IS :server AND played_at >= :from AND played_at < :to ORDER BY played_at")
    fun between(server: String?, from: Long, to: Long): List<PlayLog>

    @Query("""SELECT song_id, MAX(title) AS title, MAX(artist) AS artist, MAX(artist_id) AS artist_id, MAX(album) AS album,
        MAX(album_id) AS album_id, MAX(cover_art_id) AS cover_art_id, MAX(duration) AS duration, COUNT(*) AS plays
        FROM play_log WHERE server IS :server AND played_at >= :from AND played_at < :to
        GROUP BY song_id ORDER BY plays DESC, MAX(played_at) DESC LIMIT :limit""")
    fun topSongs(server: String?, from: Long, to: Long, limit: Int): List<PlayCount>

    @Query("SELECT * FROM play_log WHERE server IS :server ORDER BY played_at DESC LIMIT :limit")
    fun recent(server: String?, limit: Int): List<PlayLog>

    /** The last [limit] songs played, each at its latest play. */
    @Query("""SELECT * FROM play_log WHERE id IN (SELECT id FROM
        (SELECT id, MAX(played_at) FROM play_log WHERE server IS :server GROUP BY song_id))
        ORDER BY played_at DESC LIMIT :limit""")
    fun recentSongs(server: String?, limit: Int): List<PlayLog>

    @Query("SELECT MIN(played_at) FROM play_log WHERE server IS :server")
    fun firstPlay(server: String?): Long?
}
