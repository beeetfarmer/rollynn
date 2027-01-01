package com.cappielloantonio.tempo.ui.home

import android.content.Context
import android.text.format.DateFormat
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.PlayLog
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.util.Constants
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The words and numbers Home shows, worked out away from the views so they can be tested. */
object HomeData {
    private const val DAY = 24 * 60 * 60 * 1000L

    /** A year needs this many different songs played before Your top songs or Best of shows it. */
    const val MIN_YEAR_SONGS = 20

    /** ...and Best of needs its top album played at least this often. */
    const val MIN_ALBUM_PLAYS = 3

    /** Whether a year's play log says enough for Best of: a handful of plays isn't a "best". */
    fun enoughForAYear(songs: Int, albumPlays: Int) = songs >= MIN_YEAR_SONGS && albumPlays >= MIN_ALBUM_PLAYS

    private fun locale(context: Context): Locale = context.resources.configuration.locales[0]

    private fun midnight(time: Long): Long = Calendar.getInstance().run {
        timeInMillis = time
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        timeInMillis
    }

    /** Whole calendar days from [time] to [now]: 0 today, 1 yesterday. */
    fun daysAgo(time: Long, now: Long): Int = Math.round((midnight(now) - midnight(time)) / DAY.toDouble()).toInt()

    private fun weekday(context: Context, time: Long) = SimpleDateFormat("EEEE", locale(context)).format(Date(time))

    private fun shortDate(context: Context, time: Long) =
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale(context), "MMMd"), locale(context)).format(Date(time))

    /** "Wednesday evening". */
    fun contextLine(context: Context, now: Long = System.currentTimeMillis()): String {
        val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        val part = when (hour) {
            in 5..11 -> R.string.home_context_morning
            in 12..16 -> R.string.home_context_afternoon
            in 17..20 -> R.string.home_context_evening
            else -> R.string.home_context_night
        }
        return context.getString(part, weekday(context, now))
    }

    /** "3 hr 12 min", or "26 min" under an hour. */
    fun duration(context: Context, seconds: Long): String {
        val minutes = max(0L, (seconds + 30) / 60)
        return if (minutes >= 60) context.getString(R.string.home_duration_hr_min, (minutes / 60).toInt(), (minutes % 60).toInt())
        else context.getString(R.string.home_duration_min, minutes.toInt())
    }

    /** New releases' day labels: "Today", "Yesterday", "Friday", "Last Friday", then dates. */
    fun releaseDay(context: Context, time: Long, now: Long = System.currentTimeMillis()): String {
        val days = daysAgo(time, now)
        return when {
            days <= 0 -> context.getString(R.string.home_day_today)
            days == 1 -> context.getString(R.string.home_day_yesterday)
            days < 7 -> weekday(context, time)
            days < 14 -> context.getString(R.string.home_day_last, weekday(context, time))
            else -> shortDate(context, time)
        }
    }

    /** When an artist was last played: "2 hr ago", "Today", "Yesterday", "Monday", then a date. */
    fun lastPlayed(context: Context, time: Long, now: Long = System.currentTimeMillis()): String {
        val days = daysAgo(time, now)
        val hours = ((now - time) / (60 * 60 * 1000L)).toInt()
        return when {
            days <= 0 && hours < 12 -> context.resources.getQuantityString(R.plurals.home_hours_ago, max(1, hours), max(1, hours))
            days <= 0 -> context.getString(R.string.home_day_today)
            days == 1 -> context.getString(R.string.home_day_yesterday)
            days < 7 -> weekday(context, time)
            else -> shortDate(context, time)
        }
    }

    /** When something was added: "Today", "Yesterday", "3 days ago", "Last week", then a date. */
    fun added(context: Context, time: Long, now: Long = System.currentTimeMillis()): String {
        val days = daysAgo(time, now)
        return when {
            days <= 0 -> context.getString(R.string.home_day_today)
            days == 1 -> context.getString(R.string.home_day_yesterday)
            days < 7 -> context.resources.getQuantityString(R.plurals.home_days_ago, days, days)
            days < 14 -> context.getString(R.string.home_last_week)
            else -> shortDate(context, time)
        }
    }

    /** A Recently added cover's badge: how long ago, for the last two weeks; older albums get none. */
    fun addedBadge(context: Context, time: Long, now: Long = System.currentTimeMillis()): String? =
        if (daysAgo(time, now) < 14) added(context, time, now) else null

    // History

    /** One play of a song, from this device's log or the server's recently played. */
    data class Play(
        val songId: String, val title: String?, val artist: String?, val album: String?, val albumId: String?,
        val coverArtId: String?, val seconds: Int, val at: Long,
    ) {
        fun toChild() = Child(songId).also {
            it.title = title
            it.artist = artist
            it.album = album
            it.albumId = albumId
            it.coverArtId = coverArtId
            it.duration = seconds
            it.type = Constants.MEDIA_TYPE_MUSIC
        }
    }

    /**
     * The last [limit] plays, newest first. The same play logged here and reported by the server
     * (the same song within ten minutes) counts once; a song heard again later shows again.
     */
    fun recentPlays(plays: List<Play>, limit: Int): List<Play> {
        val out = ArrayList<Play>()
        for (p in plays.sortedByDescending { it.at }) {
            if (out.none { it.songId == p.songId && abs(it.at - p.at) < 10 * 60 * 1000L }) out += p
            if (out.size == limit) break
        }
        return out
    }

    /**
     * The last [limit] songs played, each once at its latest play, newest first: the full History
     * list, from the same two sources as Home's. The server's copy of a song is used where there is
     * one, as the play log keeps no like, rating or file details; [liked], only asked for when
     * needed, fills in the likes of the rest.
     *
     * With [oneLibrary] selected, [server] has that library's songs only. The log can't tell
     * libraries apart, so it then only adds its dates, unless the server has no list at all.
     */
    @JvmStatic
    fun lastPlayedSongs(log: List<PlayLog>, server: List<Pair<Child, Long>>, limit: Int, oneLibrary: Boolean,
                        liked: () -> List<Child>): List<Child> {
        val known = server.map { (song, _) -> song.id }.toSet()
        val plays = if (oneLibrary && known.isNotEmpty()) log.filter { it.songId in known } else log
        val songs = (server + plays.map { it.toChild() to it.playedAt })
            .groupBy { (song, _) -> song.id }.values
            .map { same -> same.first().first.also { song -> song.playedAt = same.maxOf { it.second } } }
            .sortedByDescending { it.playedAt }
            .take(limit)
        val logOnly = songs.filter { it.id !in known }
        if (logOnly.isNotEmpty()) {
            val likes = liked().associateBy { it.id }
            logOnly.forEach { song ->
                likes[song.id]?.let {
                    song.starred = it.starred
                    song.userRating = it.userRating
                }
            }
        }
        return songs
    }

    /** When a song was played: "5:40 PM" today, "Yesterday, 5:40 PM", "Monday, 5:40 PM", then a date. */
    fun playedAt(context: Context, time: Long, now: Long = System.currentTimeMillis()): String {
        val clock = DateFormat.getTimeFormat(context).format(Date(time))
        val days = daysAgo(time, now)
        return when {
            days <= 0 -> clock
            days == 1 -> context.getString(R.string.home_pair, context.getString(R.string.home_day_yesterday), clock)
            days < 7 -> context.getString(R.string.home_pair, weekday(context, time), clock)
            else -> context.getString(R.string.home_pair, shortDate(context, time), clock)
        }
    }

    // Discovery

    /** A random artist from [pool] other than [current] (unless it is the only one); null when empty. */
    fun nextDiscovery(pool: List<String?>, current: String?, random: kotlin.random.Random = kotlin.random.Random.Default): String? {
        val ids = pool.filterNotNull().distinct()
        val others = ids.filter { it != current }
        return if (others.isEmpty()) ids.firstOrNull() else others[random.nextInt(others.size)]
    }

    // Top artists

    data class Bubble(val x: Float, val y: Float, val size: Float)

    /**
     * Circles for [plays] (largest first) packed into a [width] × [height] box: each is
     * 50 dp + its share of the top count × 82 dp across, placed as far left as it fits.
     */
    fun bubbles(plays: List<Long>, width: Float, height: Float, scale: Float = 1f): List<Bubble> {
        if (plays.isEmpty()) return emptyList()
        val top = max(1L, plays.max())
        val sizes = plays.map { min(height, (50 + it.toFloat() / top * 82) * scale) }
        val placed = ArrayList<Bubble>()
        for (size in sizes) {
            var best: Bubble? = null
            var score = Float.MAX_VALUE
            var x = 0f
            while (x + size <= width) {
                var y = 0f
                while (y + size <= height) {
                    val b = Bubble(x, y, size)
                    if (placed.none { overlaps(it, b) }) {
                        val s = x + abs(y + size / 2 - height / 2) * 0.6f
                        if (s < score) { score = s; best = b }
                    }
                    y += 4f
                }
                x += 4f
            }
            if (best == null) return if (scale > 0.4f) bubbles(plays, width, height, scale * 0.9f) else placed
            placed += best
        }
        return placed
    }

    private fun overlaps(a: Bubble, b: Bubble): Boolean =
        hypot((a.x + a.size / 2 - b.x - b.size / 2).toDouble(), (a.y + a.size / 2 - b.y - b.size / 2).toDouble()) < (a.size + b.size) / 2 + 6

    fun initials(name: String?): String =
        name.orEmpty().split(' ', '-', '_').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }

    // New releases

    data class ReleaseDay(val label: String, val daysAgo: Int, val albums: List<AlbumID3>)

    /** Albums grouped by the day they came out (or were added), newest day first. */
    fun releaseDays(context: Context, albums: List<AlbumID3>, now: Long = System.currentTimeMillis()): List<ReleaseDay> =
        albums.mapNotNull { a -> a.releaseOrAddedDate()?.time?.let { a to it } }
            .sortedByDescending { it.second }
            .groupBy { midnight(it.second) }
            .map { (day, list) -> ReleaseDay(releaseDay(context, day, now), daysAgo(day, now), list.map { it.first }) }

    /** "Halcyon Drive, album" / "single" / "EP". */
    fun releaseKind(context: Context, album: AlbumID3): String {
        val types = album.releaseTypes.orEmpty().map { it.lowercase(Locale.ROOT) }
        val res = when {
            "single" in types -> R.string.home_release_single
            "ep" in types -> R.string.home_release_ep
            else -> R.string.home_release_album
        }
        return context.getString(res, album.artist.orEmpty())
    }

    // Playlists

    /** Shuffled once per run, so "Random" doesn't reshuffle every time the row redraws. */
    private val shuffleSeed = System.nanoTime()

    /**
     * Home's playlists: pinned ones first, each group in [order] (Settings, Playlist sorting).
     * Alphabetical unless something else was picked.
     */
    fun sortPlaylists(playlists: List<Playlist>, pinned: Set<String>, order: String?, seed: Long = shuffleSeed): List<Playlist> {
        val byName = compareBy<Playlist, String>(String.CASE_INSENSITIVE_ORDER) { it.name.orEmpty() }
        val within: Comparator<Playlist>? = when (order) {
            Constants.PLAYLIST_ORDER_BY_UPDATED -> compareByDescending<Playlist> { it.changed?.time ?: Long.MIN_VALUE }.then(byName)
            Constants.PLAYLIST_ORDER_BY_CREATED -> compareByDescending<Playlist> { it.created?.time ?: Long.MIN_VALUE }.then(byName)
            Constants.PLAYLIST_ORDER_BY_SONGS -> compareByDescending<Playlist> { it.songCount }.then(byName)
            Constants.PLAYLIST_ORDER_BY_RANDOM -> null
            else -> byName
        }
        val (top, rest) = playlists.partition { it.id in pinned }
        fun arrange(list: List<Playlist>) = if (within != null) list.sortedWith(within) else list.sortedBy { it.id }.shuffled(java.util.Random(seed))
        return arrange(top) + arrange(rest)
    }

    // Flashback

    /** The Monday-to-Sunday week [yearsBack] years before the week holding [now], as [start, end). */
    fun weekAgo(now: Long, yearsBack: Int): LongRange {
        val cal = Calendar.getInstance().apply {
            timeInMillis = midnight(now)
            firstDayOfWeek = Calendar.MONDAY
            add(Calendar.YEAR, -yearsBack)
            while (get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) add(Calendar.DAY_OF_MONTH, -1)
        }
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_MONTH, 7)
        return start until cal.timeInMillis
    }

    /** "Nov 18 to Nov 24, 2024". */
    fun weekLabel(context: Context, week: LongRange): String {
        val l = locale(context)
        val from = SimpleDateFormat(DateFormat.getBestDateTimePattern(l, "MMMd"), l).format(Date(week.first))
        val to = SimpleDateFormat(DateFormat.getBestDateTimePattern(l, "yMMMd"), l).format(Date(week.last))
        return context.getString(R.string.home_range, from, to)
    }

    /** [start, end) of the calendar year [year]. */
    fun year(year: Int): LongRange {
        val cal = Calendar.getInstance().apply { clear(); set(year, Calendar.JANUARY, 1) }
        val start = cal.timeInMillis
        cal.add(Calendar.YEAR, 1)
        return start until cal.timeInMillis
    }
}
