package com.cappielloantonio.tempo.mix

import androidx.annotation.Keep
import androidx.annotation.VisibleForTesting
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.audiomuse.AudioMuseClient
import com.cappielloantonio.tempo.database.AppDatabase
import com.cappielloantonio.tempo.subsonic.api.navidrome.NavidromeClient
import com.cappielloantonio.tempo.subsonic.base.ApiResponse
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.util.Preferences
import com.google.gson.Gson
import retrofit2.Call
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Today's mixes, built once a day and kept on the phone, so Home shows them at once and they
 * stay the same all day. A new day, server or library builds them afresh.
 */
object MixStore {
    @Keep
    private data class Saved(val key: String, val mixes: List<BuiltMix>)

    private var memory: Saved? = null

    @VisibleForTesting
    var testSource: MixSource? = null

    private fun file() = File(App.getContext().filesDir, "made_for_you.json")

    private fun key(now: Long) = "${MixPlanner.dayOf(now)}|${Preferences.getServerId()}|${Preferences.getActiveMusicFolderId().orEmpty()}"

    /** Today's mixes, building them (blocking, so call off the main thread) if not built yet. */
    @Synchronized
    fun today(now: Long = System.currentTimeMillis()): List<BuiltMix> {
        val key = key(now)
        memory?.takeIf { it.key == key }?.let { return it.mixes }
        val saved = runCatching { Gson().fromJson(file().readText(), Saved::class.java) }.getOrNull()
        if (saved?.key == key && saved.mixes != null) return saved.mixes.also { memory = saved }
        val mixes = MixBuilder(testSource ?: ServerMixSource()).build(now)
        // An empty build is likely the server being unreachable: don't keep it, try again next time.
        if (mixes.isNotEmpty()) {
            memory = Saved(key, mixes)
            runCatching { file().writeText(Gson().toJson(memory)) }
        }
        return mixes
    }

    @VisibleForTesting
    @Synchronized
    fun clear() {
        memory = null
        runCatching { file().delete() }
    }
}

/** The real [MixSource]: the phone's play log, the music server (and Navidrome's own API), and AudioMuse-AI. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
private class ServerMixSource : MixSource {
    private val subsonic get() = App.getSubsonicClientInstance(false)
    private val server = Preferences.getServerId()

    private fun <T> Call<ApiResponse>.get(pick: (com.cappielloantonio.tempo.subsonic.models.SubsonicResponse) -> T?): T? =
        runCatching { execute().body()?.subsonicResponse?.let(pick) }.getOrNull()

    override fun recentPlays(now: Long): List<Play> {
        val from = now - MixPlanner.WINDOW_DAYS * MixPlanner.DAY_MS
        val local = runCatching { AppDatabase.getInstance().playLogDao().between(server, from, now + 1) }.getOrDefault(emptyList())
        val remote = runCatching { NavidromeClient.getInstance().getRecentPlays(1000) }.getOrDefault(emptyList())
        val genres = remote.associate { it.first.id to it.first.genre }
        val plays = local.mapNotNull { p -> p.artistId?.let { Play(p.songId, it, p.artist, genres[p.songId], p.playedAt) } }
        // The server knows only each song's last play; add those this phone didn't log (other devices).
        val logged = plays.map { it.songId to it.playedAt / 60_000 }.toSet()
        return plays + remote.mapNotNull { (song, at) ->
            val artistId = song.artistId ?: return@mapNotNull null
            if (song.id to at / 60_000 in logged) null else Play(song.id, artistId, song.artist, song.genre, at)
        }
    }

    override fun lifetimeArtists(): List<LifetimeArtist> =
        runCatching { NavidromeClient.getInstance().getTopPlayedArtists(50) }.getOrDefault(emptyList())
            .mapNotNull { a -> a.name?.takeIf(String::isNotBlank)?.let { LifetimeArtist(a.id ?: return@mapNotNull null, it, a.playCount ?: 0, a.played?.time) } }

    override fun likedSongs(): List<Child> = subsonic.albumSongListClient.getStarred2().get { it.starred2?.songs }.orEmpty()

    override fun topSongs(artistName: String, count: Int): List<Child> =
        subsonic.browsingClient.getTopSongs(artistName, count).get { it.topSongs?.songs }.orEmpty()

    override fun artistSongs(artistId: String, albums: Int): List<Child> =
        subsonic.browsingClient.getArtist(artistId).get { it.artist?.albums }.orEmpty().take(albums)
            .flatMap { album -> album.id?.let { subsonic.browsingClient.getAlbum(it).get { r -> r.album?.songs } }.orEmpty() }

    override fun useAudioMuse() = Preferences.useAudioMuseSimilarArtists() && AudioMuseClient.isConfigured()

    override fun audioMuseSimilarArtists(artistId: String, count: Int): List<Pair<String, String>>? {
        val api = AudioMuseClient.getApi() ?: return null
        val similar = runCatching {
            api.similarArtists(artistId, count).apply { timeout().timeout(5, TimeUnit.SECONDS) }.execute().body()
        }.getOrNull() ?: return null
        return similar.mapNotNull { match ->
            val name = match.artist?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            // AudioMuse-AI leaves some ids out; find those on the server by exact name.
            val id = match.artistId ?: subsonic.searchingClient.search3(name, 0, 0, 5)
                .get { r -> r.searchResult3?.artists?.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id }
            id?.let { it to name }
        }.distinctBy { it.first }
    }

    override fun serverSimilarSongs(artistId: String, count: Int): List<Child> =
        subsonic.browsingClient.getSimilarSongs2(artistId, count).get { it.similarSongs2?.songs }.orEmpty()

    override fun genreSongs(genre: String, count: Int): List<Child> =
        subsonic.albumSongListClient.getRandomSongs(count, null, null, genre).get { it.randomSongs?.songs }.orEmpty()

    override fun randomSongs(count: Int): List<Child> =
        subsonic.albumSongListClient.getRandomSongs(count, null, null).get { it.randomSongs?.songs }.orEmpty()
}
