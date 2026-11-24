package com.cappielloantonio.tempo.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.database.AppDatabase
import com.cappielloantonio.tempo.glide.CoverArtCache
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.Playlist

/** Playing, downloading and removing whole playlists from outside the playlist page. */
@OptIn(UnstableApi::class)
object PlaylistTracks {
    private val main = Handler(Looper.getMainLooper())

    /**
     * The songs of [playlistIds], in order, then [done] on the main thread. Offline, or when the
     * server fails, a playlist gives its downloaded songs.
     */
    @JvmStatic
    fun load(playlistIds: List<String>, done: (List<Child>) -> Unit) {
        Thread {
            val songs = playlistIds.flatMap(::songsOf)
            main.post { done(songs) }
        }.start()
    }

    private fun songsOf(playlistId: String): List<Child> {
        if (!NetworkUtil.isServerUnreachable()) {
            val fetched = runCatching {
                App.getSubsonicClientInstance(false).playlistClient.getPlaylist(playlistId).execute()
                    .body()?.subsonicResponse?.playlist?.entries
            }.getOrNull()
            if (fetched != null) return fetched
        }
        return AppDatabase.getInstance().downloadDao().getByPlaylistIdSync(playlistId)
    }

    /** Downloads every song of [playlist], as the playlist page does. Needs the server. */
    @JvmStatic
    fun download(context: Context, playlist: Playlist) {
        val app = context.applicationContext
        PlaylistCoverCache.save(playlist.id, playlist.coverArtId)
        CoverArtCache.cacheInBackground(playlist.coverArtId)
        load(listOf(playlist.id)) { songs ->
            if (songs.isEmpty()) return@load
            if (Preferences.getDownloadDirectoryUri() == null) {
                val downloads = songs.mapIndexed { position, song ->
                    Download(song).apply {
                        playlistId = playlist.id
                        playlistName = playlist.name
                        playlistPosition = position
                    }
                }
                DownloadUtil.getDownloadTracker(app).download(MappingUtil.mapDownloads(songs), downloads)
            } else {
                songs.forEach { ExternalAudioWriter.downloadToUserDirectory(app, it) }
            }
        }
    }

    /** Removes the playlist's downloads, keeping tracks another downloaded playlist still holds. */
    @JvmStatic
    fun removeDownloads(context: Context, playlistId: String, done: Runnable? = null) {
        val app = context.applicationContext
        Thread {
            val dao = AppDatabase.getInstance().downloadDao()
            val downloads = ArrayList(dao.getOnlyInPlaylistSync(playlistId))
            dao.deletePlaylistEntries(playlistId)
            val items = downloads.map(MappingUtil::mapDownload)
            main.post {
                if (downloads.isNotEmpty()) DownloadUtil.getDownloadTracker(app).remove(items, downloads)
                PlaylistCoverCache.remove(playlistId)
                done?.run()
            }
        }.start()
    }
}
