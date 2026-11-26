package com.cappielloantonio.tempo.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.repository.PlaylistRepository
import com.cappielloantonio.tempo.subsonic.models.Child
import java.util.concurrent.Executors

/**
 * Adds songs to several playlists in one go (and takes them out again for Undo). Runs off the main
 * thread and isn't tied to a screen, so it finishes after the Add to Playlist screen has closed.
 */
@OptIn(UnstableApi::class)
object PlaylistAdder {
    /** One playlist the songs went into; [playlistId] is null for a new one the server didn't name. */
    data class Added(val playlistId: String?, val name: String, val songIds: List<String>, val created: Boolean)

    data class Outcome(
        val added: List<Added>,
        /** Already held everything (duplicates off). */
        val skipped: List<String>,
        /** Name, and the server's reason when it gave one. */
        val failed: List<Pair<String, String?>>,
    )

    /** An existing playlist to add to, with what it's known to hold already (null: not known yet). */
    data class Into(val playlistId: String, val name: String, val holds: Set<String>?)

    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(4)
    private val client get() = App.getSubsonicClientInstance(false).playlistClient

    /** Which of [songIds] each playlist holds already, as each answer arrives (on the main thread). */
    @JvmStatic
    fun fetchContents(playlistIds: List<String>, songIds: Set<String>, each: (String, Set<String>) -> Unit) {
        if (playlistIds.isEmpty()) return
        Thread {
            pool.invokeAll(playlistIds.map { id ->
                java.util.concurrent.Callable {
                    contentsOf(id)?.filter { it in songIds }?.toSet()?.let { holds -> main.post { each(id, holds) } }
                }
            })
        }.start()
    }

    /** The id of the user's newest playlist called [name]: the one just made. */
    private fun newestNamed(name: String): String? = runCatching {
        val response = client.playlists.execute()
        if (!PlaylistRepository.isOk(response)) return@runCatching null
        response.body()?.subsonicResponse?.playlists?.playlists.orEmpty()
            .filter { it.name == name && (it.owner == null || it.owner.equals(Preferences.getUser(), ignoreCase = true)) }
            .maxByOrNull { it.created?.time ?: 0L }?.id
    }.getOrNull()

    private fun contentsOf(playlistId: String): List<String>? = runCatching {
        val response = client.getPlaylist(playlistId).execute()
        if (!PlaylistRepository.isOk(response)) null
        else response.body()?.subsonicResponse?.playlist?.entries.orEmpty().map(Child::id)
    }.getOrNull()

    /**
     * Adds [songIds] to [into] and to new playlists named [newNames]. With duplicates off, a
     * playlist gets only the songs it lacks. [isPublic] null leaves each playlist's visibility alone.
     */
    @JvmStatic
    fun add(
        songIds: List<String>,
        into: List<Into>,
        newNames: List<String>,
        allowDuplicates: Boolean,
        isPublic: Boolean?,
        done: (Outcome) -> Unit,
    ) {
        Thread {
            val added = ArrayList<Added>()
            val skipped = ArrayList<String>()
            val failed = ArrayList<Pair<String, String?>>()
            into.forEach { target ->
                val holds = if (allowDuplicates) emptySet() else target.holds ?: contentsOf(target.playlistId)?.toSet() ?: emptySet()
                val missing = songIds.filter { it !in holds }
                if (missing.isEmpty()) {
                    skipped += target.name
                    return@forEach
                }
                runCatching { client.updatePlaylist(target.playlistId, null, isPublic, ArrayList(missing), null).execute() }
                    .onSuccess { response ->
                        if (PlaylistRepository.isOk(response)) {
                            added += Added(target.playlistId, target.name, missing, false)
                            Preferences.addRecentPlaylistId(target.playlistId)
                        } else {
                            failed += target.name to PlaylistRepository.refusal(response)
                        }
                    }
                    .onFailure { failed += target.name to null }
            }
            newNames.forEach { name ->
                runCatching { client.createPlaylist(null, name, ArrayList(songIds)).execute() }
                    .onSuccess { response ->
                        if (PlaylistRepository.isOk(response)) {
                            val id = newestNamed(name)
                            if (id != null) {
                                Preferences.addRecentPlaylistId(id)
                                if (isPublic == true) runCatching { client.updatePlaylist(id, null, true, null, null).execute() }
                            }
                            added += Added(id, name, songIds, true)
                        } else {
                            failed += name to PlaylistRepository.refusal(response)
                        }
                    }
                    .onFailure { failed += name to null }
            }
            main.post {
                refresh()
                done(Outcome(added, skipped, failed))
            }
        }.start()
    }

    /** Takes back what [outcome] added: the songs off the end of each playlist, new playlists deleted. */
    @JvmStatic
    fun undo(outcome: Outcome, done: (Boolean) -> Unit) {
        Thread {
            var ok = true
            outcome.added.forEach { a ->
                val id = a.playlistId
                if (id == null) { ok = false; return@forEach }
                val worked = runCatching {
                    if (a.created) {
                        PlaylistRepository.isOk(client.deletePlaylist(id).execute())
                    } else {
                        val indexes = AddToPlaylist.trailingIndexes(contentsOf(id) ?: emptyList(), a.songIds)
                        indexes.isNotEmpty() && PlaylistRepository.isOk(client.updatePlaylist(id, null, null, null, ArrayList(indexes)).execute())
                    }
                }.getOrDefault(false)
                ok = ok && worked
            }
            main.post {
                refresh()
                done(ok)
            }
        }.start()
    }

    private fun refresh() {
        PlaylistRepository().apply {
            notifyPlaylistChanged()
            refreshAllPlaylists()
            updatePinnedPlaylists()
        }
    }

    /** "Added “Neon Tides” to 2 playlists", then what was skipped or refused, a line each. */
    @JvmStatic
    fun message(context: Context, outcome: Outcome, songs: List<Child>): String {
        val lines = ArrayList<String>()
        if (outcome.added.isNotEmpty()) {
            val what = if (songs.size == 1) context.getString(R.string.add_to_playlist_quoted, songs[0].title.orEmpty())
            else context.resources.getQuantityString(R.plurals.add_to_playlist_song_count, songs.size, songs.size)
            lines += if (outcome.added.size == 1) context.getString(R.string.add_to_playlist_added_one, what, outcome.added[0].name)
            else context.resources.getQuantityString(R.plurals.add_to_playlist_added_many, outcome.added.size, what, outcome.added.size)
        }
        if (outcome.skipped.isNotEmpty()) {
            lines += context.getString(R.string.playlist_chooser_dialog_toast_skipped_from, outcome.skipped.joinToString(", "))
        }
        outcome.failed.forEach { (name, reason) ->
            lines += if (reason != null) context.getString(R.string.add_to_playlist_refused, name, reason)
            else context.getString(R.string.playlist_chooser_dialog_toast_failed_for, name)
        }
        return lines.joinToString("\n")
    }
}
