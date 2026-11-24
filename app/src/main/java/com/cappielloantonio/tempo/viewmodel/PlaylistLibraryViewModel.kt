package com.cappielloantonio.tempo.viewmodel

import android.app.Application
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.media3.common.util.UnstableApi
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.database.AppDatabase
import com.cappielloantonio.tempo.model.PlaylistFolder
import com.cappielloantonio.tempo.model.PlaylistFolderEntry
import com.cappielloantonio.tempo.repository.PlaylistFolderRepository
import com.cappielloantonio.tempo.repository.PlaylistRepository
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.PlaylistFilter
import com.cappielloantonio.tempo.util.PlaylistLibrary
import com.cappielloantonio.tempo.util.PlaylistSort
import com.cappielloantonio.tempo.util.Preferences

/** The playlists, folders, pins and downloads behind the Playlists tab and its folder screens. */
@OptIn(UnstableApi::class)
class PlaylistLibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val playlistRepository = PlaylistRepository()
    val folders = PlaylistFolderRepository()

    private val folderList = folders.getAllFolders()
    private val entryList = folders.getAllEntries()
    private val playlistList = playlistRepository.getAllPlaylists(null)
    private val pinnedList = playlistRepository.pinnedPlaylists
    private val downloadedList = AppDatabase.getInstance().downloadDao().downloadedPlaylistIdsLive

    private val _library = MediatorLiveData<PlaylistLibrary>()
    val library: LiveData<PlaylistLibrary> = _library

    val filter = MutableLiveData(PlaylistFilter.ALL)
    val sort = MutableLiveData(
        runCatching { PlaylistSort.valueOf(Preferences.getPlaylistsSort() ?: "") }.getOrDefault(PlaylistSort.UPDATED),
    )
    val grid = MutableLiveData(Preferences.isPlaylistsGrid())
    val query = MutableLiveData("")

    /** Liked songs, null until the server answers (and offline). */
    val likedCount = MutableLiveData<Int?>(null)
    val downloadedBytes = MutableLiveData(0L)

    init {
        listOf<LiveData<*>>(folderList, entryList, playlistList, pinnedList).forEach {
            _library.addSource(it) { rebuild() }
        }
        _library.addSource(downloadedList) {
            rebuild()
            Thread { downloadedBytes.postValue(AppDatabase.getInstance().downloadDao().downloadedPlaylistBytes) }.start()
        }
    }

    private fun rebuild() {
        val playlists: List<Playlist> = playlistList.value ?: return
        _library.value = PlaylistLibrary(
            folders = folderList.value ?: emptyList<PlaylistFolder>(),
            entries = entryList.value ?: emptyList<PlaylistFolderEntry>(),
            playlists = playlists,
            pinnedIds = pinnedList.value?.map { it.id }?.toSet() ?: emptySet(),
            downloadedIds = downloadedList.value?.toSet() ?: emptySet(),
            user = Preferences.getUser(),
            offline = NetworkUtil.isServerUnreachable(),
        )
    }

    /** Asks the server for the playlists and liked songs again. */
    fun refresh() {
        playlistRepository.refreshAllPlaylists()
        if (NetworkUtil.isServerUnreachable()) {
            likedCount.value = null
            return
        }
        Thread {
            val songs = runCatching {
                App.getSubsonicClientInstance(false).albumSongListClient.starred2.execute()
                    .body()?.subsonicResponse?.starred2?.songs
            }.getOrNull()
            likedCount.postValue(songs?.size)
        }.start()
    }

    fun setSort(value: PlaylistSort) {
        sort.value = value
        Preferences.setPlaylistsSort(value.name)
    }

    fun setGrid(value: Boolean) {
        grid.value = value
        Preferences.setPlaylistsGrid(value)
    }

    fun setPinned(playlist: Playlist, pinned: Boolean) {
        if (pinned) playlistRepository.insert(playlist) else playlistRepository.delete(playlist)
    }

    fun deletePlaylist(playlistId: String) {
        playlistRepository.deletePlaylist(playlistId)
        background { folders.movePlaylistToFolder(playlistId, null) }
    }

    /** Runs [work] off the main thread: every folder change touches the database. */
    fun background(work: () -> Unit) {
        Thread(work).start()
    }
}
