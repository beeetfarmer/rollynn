package com.cappielloantonio.tempo.viewmodel

import android.app.Application
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.media3.common.util.UnstableApi
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.database.AppDatabase
import com.cappielloantonio.tempo.interfaces.StarCallback
import com.cappielloantonio.tempo.repository.FavoriteRepository
import com.cappielloantonio.tempo.service.MediaManager
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.util.LikedSort
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.Preferences

/** Liked Songs: the list, what's being looked for, the sort, and unlikes waiting for Undo to run out. */
@OptIn(UnstableApi::class)
class LikedSongsViewModel(application: Application) : AndroidViewModel(application) {
    private val favorites = FavoriteRepository()

    /** Every liked song, null while loading. */
    val songs = MutableLiveData<List<Child>?>(null)
    val downloadedIds = MutableLiveData<Set<String>>(emptySet())
    val query = MutableLiveData("")
    val sort = MutableLiveData(
        runCatching { LikedSort.valueOf(Preferences.getLikedSort() ?: "") }.getOrDefault(LikedSort.ADDED),
    )

    /** Unliked but still undoable: hidden from the list, not yet told to the server. */
    private val pending = LinkedHashMap<String, Child>()
    val pendingIds = MutableLiveData<Set<String>>(emptySet())

    // A song liked or unliked elsewhere (the song menu, the player) changes this list too. The
    // first value is the last event ever posted, and our own unlikes are already applied.
    private var seenFirst = false
    private val ownUnlikes = HashSet<String>()
    private val favoriteChanged = Observer<Array<Any?>> { event ->
        if (!seenFirst) seenFirst = true
        else if (!ownUnlikes.remove(event[0] as? String)) load()
    }

    init {
        MediaManager.getFavoriteEvent().observeForever(favoriteChanged)
    }

    fun load() {
        Thread {
            val list = if (NetworkUtil.isServerUnreachable()) null else runCatching {
                App.getSubsonicClientInstance(false).albumSongListClient.starred2.execute()
                    .body()?.subsonicResponse?.starred2?.songs
            }.getOrNull()
            val downloads = AppDatabase.getInstance().downloadDao().allSync
            // Offline, the downloaded songs that were liked when downloaded.
            songs.postValue(list ?: downloads.filter { it.starred != null })
            downloadedIds.postValue(downloads.map { it.id }.toSet())
        }.start()
    }

    fun setSort(value: LikedSort) {
        sort.value = value
        Preferences.setLikedSort(value.name)
    }

    /** Hides the song until [undo] or [commit]. */
    fun unlike(song: Child) {
        pending[song.id] = song
        pendingIds.value = pending.keys.toSet()
    }

    fun undo(song: Child) {
        pending.remove(song.id)
        pendingIds.value = pending.keys.toSet()
    }

    /** Tells the server, once Undo has run out. Offline, it's sent when the server is back. */
    fun commit(song: Child) {
        if (pending.remove(song.id) == null) return
        pendingIds.value = pending.keys.toSet()
        songs.value = songs.value?.filter { it.id != song.id }
        if (NetworkUtil.isServerUnreachable()) {
            favorites.starLater(song.id, null, null, false)
        } else {
            favorites.unstar(song.id, null, null, object : StarCallback {
                override fun onError() = favorites.starLater(song.id, null, null, false)
            })
        }
        song.starred = null
        ownUnlikes += song.id
        MediaManager.postFavoriteEvent(song.id, null)
    }

    /** Leaving the page: whatever is still waiting goes through. */
    fun commitAll() {
        pending.values.toList().forEach(::commit)
    }

    override fun onCleared() {
        commitAll()
        MediaManager.getFavoriteEvent().removeObserver(favoriteChanged)
    }
}
