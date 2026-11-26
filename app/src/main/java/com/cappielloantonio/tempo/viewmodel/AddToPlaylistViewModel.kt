package com.cappielloantonio.tempo.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.util.AddTarget
import com.cappielloantonio.tempo.util.AddToPlaylist
import com.cappielloantonio.tempo.util.NetworkUtil
import com.cappielloantonio.tempo.util.PlaylistAdder
import com.cappielloantonio.tempo.util.PlaylistLibrary
import com.cappielloantonio.tempo.util.Preferences

/** What's picked on the Add to Playlist screen; [changed] ticks whenever any of it changes. */
class AddToPlaylistViewModel(application: Application) : AndroidViewModel(application) {
    var songs: List<Child> = emptyList()
        private set
    private val contained = HashMap<String, Set<String>>()
    private val asked = HashSet<String>()
    private val selected = LinkedHashSet<String>()
    private val expanded = HashSet(Preferences.getAddToPlaylistOpenFolders())
    private val created = ArrayList<AddTarget>()
    private var newCount = 0

    var query = ""
        set(value) { field = value; tick() }

    /** On: the playlists become public. Off leaves each one's visibility as it is. */
    var isPublic = false

    var creating = false
        set(value) { field = value; tick() }

    val changed = MutableLiveData(0)

    private fun tick() { changed.value = (changed.value ?: 0) + 1 }

    fun start(songs: List<Child>) {
        if (this.songs.isEmpty()) this.songs = songs
    }

    fun model(library: PlaylistLibrary) = AddToPlaylist(
        library, songs.map { it.id }, contained, Preferences.allowPlaylistDuplicates(),
        selected, expanded, query, created, Preferences.getRecentPlaylistIds(),
    )

    /** Asks once per playlist which of the songs it holds, so those rows can say so. */
    fun lookUpContents(library: PlaylistLibrary) {
        if (NetworkUtil.isServerUnreachable() || songs.isEmpty()) return
        val model = model(library)
        val ids = library.playlists.filter(model::canEdit).map { it.id }.filter(asked::add)
        PlaylistAdder.fetchContents(ids, songs.map { it.id }.toSet()) { id, holds ->
            contained[id] = holds
            tick()
        }
    }

    fun toggle(library: PlaylistLibrary, key: String) {
        if (!model(library).canSelect(key)) return
        if (!selected.remove(key)) selected += key
        tick()
    }

    fun toggleFolder(id: Long) {
        if (!expanded.remove(id)) expanded += id
        Preferences.setAddToPlaylistOpenFolders(expanded)
        tick()
    }

    /** A new playlist at the top of the list, already ticked; an empty name becomes [fallbackName]. */
    fun create(name: String, fallbackName: String) {
        val target = AddTarget("new${newCount++}", name.trim().ifEmpty { fallbackName }, null, 0, isNew = true)
        created.add(0, target)
        selected += target.key
        creating = false
    }

    val selectedCount get() = selected.size

    /** Adds the songs to everything ticked, in one go, after the screen has closed. */
    fun submit(library: PlaylistLibrary, done: (PlaylistAdder.Outcome) -> Unit) {
        val byId = library.playlists.associateBy { it.id }
        val into = selected.mapNotNull { key -> byId[key]?.let { PlaylistAdder.Into(it.id, it.name.orEmpty(), contained[it.id]) } }
        val names = created.filter { it.key in selected }.map { it.name }
        PlaylistAdder.add(
            songs.map { it.id }, into, names, Preferences.allowPlaylistDuplicates(),
            if (isPublic) true else null, done,
        )
    }
}
