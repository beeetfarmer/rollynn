package com.cappielloantonio.tempo.subsonic.api.navidrome

import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.BuildConfig
import com.google.gson.GsonBuilder
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class NavidromeClient {

    companion object {
        @Volatile
        private var instance: NavidromeClient? = null

        @JvmStatic
        fun getInstance(): NavidromeClient {
            return instance ?: synchronized(this) {
                instance ?: NavidromeClient().also { instance = it }
            }
        }

        @JvmStatic
        fun refresh() {
            instance = null
        }

        @JvmStatic
        fun clearCredentials() {
            synchronized(this) {
                instance?.jwtToken = null
                instance = null
            }
        }
    }

    private val service: NavidromeService
    @Volatile
    private var jwtToken: String? = null

    init {
        val baseUrl = getBaseUrl()

        val gson = GsonBuilder().setLenient().create()

        val client = OkHttpClient.Builder()
            .callTimeout(2, TimeUnit.MINUTES)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(HttpLoggingInterceptor().setLevel(
                if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC
                else HttpLoggingInterceptor.Level.NONE
            ))
            .build()

        service = Retrofit.Builder()
            .baseUrl(baseUrl)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .client(client)
            .build()
            .create(NavidromeService::class.java)
    }

    private fun getBaseUrl(): String {
        val server = Preferences.getServer() ?: "http://localhost"
        return if (server.endsWith("/")) server else "$server/"
    }

    @Synchronized
    private fun authenticate(forceRefresh: Boolean = false): String? {
        if (!forceRefresh && !jwtToken.isNullOrBlank()) {
            return jwtToken
        }

        val username = Preferences.getUser() ?: return null
        val password = Preferences.getPassword() ?: return null

        try {
            val response = service.login(NavidromeCredentials(username, password)).execute()
            if (response.isSuccessful && response.body()?.token != null) {
                jwtToken = "Bearer ${response.body()!!.token}"
                return jwtToken
            }
        } catch (_: Exception) {
        }

        jwtToken = null
        return null
    }

    /** The library the app is scoped to, or null for all (matches the Subsonic musicFolderId). */
    private fun activeLibraryId(): String? = Preferences.getActiveMusicFolderId()?.ifBlank { null }

    fun getRecentlyPlayedSongs(count: Int): List<Child> {
        val songs = executeWithAuth { token ->
            service.getSongs(
                auth = token,
                sort = "play_date",
                order = "DESC",
                start = 0,
                end = count,
                recentlyPlayed = true,
                libraryId = activeLibraryId()
            )
        } ?: return emptyList()

        return songs.map { it.toChild() }
    }

    /** Recently played songs with when each was last played, newest first. */
    fun getRecentPlays(count: Int): List<Pair<Child, Long>> {
        val songs = executeWithAuth { token ->
            service.getSongs(
                auth = token,
                sort = "play_date",
                order = "DESC",
                start = 0,
                end = count,
                recentlyPlayed = true,
                libraryId = activeLibraryId()
            )
        } ?: return emptyList()

        return songs.mapNotNull { song -> parseDate(song.playDate)?.let { song.toChild() to it.time } }
    }

    /**
     * Main artists of recently played songs, most recent first. Navidrome stamps a play on every
     * credited artist, so its own recently played artist list also holds featured artists.
     */
    fun getRecentlyPlayedArtists(count: Int): List<ArtistID3> {
        // ponytail: looks at the last 1000 plays; artists played only before that drop off the list.
        val mainIds = getRecentlyPlayedSongs(1000).mapNotNull { it.artistId }.distinct()
        if (mainIds.isEmpty()) return emptyList()

        val artists = executeWithAuth { token ->
            service.getArtists(
                auth = token,
                sort = "play_date",
                order = "DESC",
                start = 0,
                end = 10000,
                recentlyPlayed = true,
                libraryId = activeLibraryId()
            )
        } ?: return emptyList()

        val byId = artists.associateBy { it.id }
        return mainIds.mapNotNull { byId[it]?.toArtistID3() }.take(count)
    }

    fun getTopPlayedArtists(count: Int): List<ArtistID3> {
        val artists = executeWithAuth { token ->
            service.getArtistsSorted(
                auth = token,
                sort = "play_count",
                order = "DESC",
                start = 0,
                end = count,
                libraryId = activeLibraryId(),
                role = null
            )
        } ?: return emptyList()

        return artists.map { it.toArtistID3() }
    }

    /** Every artist (incl. track/featured performers), for the "all artists" Artists tab. */
    fun getAllArtists(): List<ArtistID3> {
        val artists = executeWithAuth { token ->
            service.getArtistsSorted(
                auth = token,
                sort = "name",
                order = "ASC",
                start = 0,
                end = 10000,
                libraryId = activeLibraryId(),
                role = "artist"
            )
        } ?: return emptyList()

        return artists.map { it.toArtistID3() }
    }

    fun getTopPlayedSongs(count: Int): List<Child> {
        val songs = executeWithAuth { token ->
            service.getSongsSorted(
                auth = token,
                sort = "play_count",
                order = "DESC",
                start = 0,
                end = count,
                libraryId = activeLibraryId()
            )
        } ?: return emptyList()

        return songs.map { it.toChild() }
    }

    private fun <T> executeWithAuth(request: (String) -> Call<T>): T? {
        val firstToken = authenticate() ?: return null
        val firstResponse = try {
            request(firstToken).execute()
        } catch (_: Exception) {
            return null
        }

        if (firstResponse.isSuccessful) {
            return firstResponse.body()
        }

        if (firstResponse.code() != 401 && firstResponse.code() != 403) {
            return null
        }

        val refreshedToken = authenticate(forceRefresh = true) ?: return null
        val retryResponse = try {
            request(refreshedToken).execute()
        } catch (_: Exception) {
            return null
        }

        if (retryResponse.isSuccessful) {
            return retryResponse.body()
        }

        return null
    }

    /** An ISO 8601 time as Navidrome sends it ("2026-11-27T10:15:30.123Z" or with an offset). */
    internal fun parseDate(value: String?): java.util.Date? {
        val m = Regex("""(\d{4})-(\d\d)-(\d\d)T(\d\d):(\d\d):(\d\d)(?:\.\d+)?(Z|[+-]\d\d:?\d\d)?""").find(value ?: return null) ?: return null
        val (y, mo, d, h, mi, sec, zone) = m.destructured
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        cal.clear()
        cal.set(y.toInt(), mo.toInt() - 1, d.toInt(), h.toInt(), mi.toInt(), sec.toInt())
        var millis = cal.timeInMillis
        if (zone.isNotEmpty() && zone != "Z") {
            val digits = zone.substring(1).replace(":", "")
            val offset = (digits.substring(0, 2).toInt() * 60 + digits.substring(2, 4).toInt()) * 60_000L
            millis -= if (zone[0] == '+') offset else -offset
        }
        if (y.toInt() < 1971) return null
        return java.util.Date(millis)
    }

    private fun NavidromeArtist.toArtistID3(): ArtistID3 {
        return ArtistID3(
            id = id,
            name = name,
            coverArtId = coverArtId ?: "ar-$id",
            albumCount = albumCount ?: 0,
            playCount = playCount,
            played = parseDate(playDate),
            starred = if (starred == true) java.util.Date() else null
        )
    }

    private fun NavidromeSong.toChild(): Child {
        return Child(
            id = id,
            title = title,
            album = album,
            artist = artist,
            albumId = albumId,
            artistId = artistId,
            duration = duration?.toInt(),
            bitrate = bitRate,
            size = size,
            suffix = suffix,
            contentType = contentType,
            path = path,
            genre = genre,
            year = year,
            track = trackNumber,
            discNumber = discNumber,
            playCount = playCount,
            coverArtId = coverArtId ?: id,
            userRating = rating,
            starred = if (starred == true) java.util.Date() else null
        )
    }
}
