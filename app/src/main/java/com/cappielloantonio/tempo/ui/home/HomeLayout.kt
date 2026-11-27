package com.cappielloantonio.tempo.ui.home

import androidx.annotation.StringRes
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.HomeSector
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.Preferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** The Home sections (Design/HOME_SPEC.md §4), keyed by the ids the old "Rearrange home" stored. */
enum class HomeSection(val id: String, @StringRes val title: Int, @StringRes val description: Int, val glyph: String) {
    LAST_PLAYED(Constants.HOME_SECTOR_LAST_PLAYED, R.string.home_title_last_played, R.string.home_desc_last_played, Glyphs.LAST),
    HISTORY(Constants.HOME_SECTOR_HISTORY, R.string.home_title_history, R.string.home_desc_history, Glyphs.HISTORY),
    MADE_FOR_YOU(Constants.HOME_SECTOR_MADE_FOR_YOU, R.string.home_title_made_for_you, R.string.home_desc_made_for_you, Glyphs.MIXES),
    NEW_RELEASES(Constants.HOME_SECTOR_NEW_RELEASES, R.string.home_title_new_releases, R.string.home_desc_new_releases, Glyphs.row(2, 12f)),
    DISCOVERY(Constants.HOME_SECTOR_DISCOVERY, R.string.home_title_discovery, R.string.home_desc_discovery, Glyphs.DISCOVERY),
    FLASHBACK(Constants.HOME_SECTOR_FLASHBACK, R.string.home_title_flashback, R.string.home_desc_flashback, Glyphs.FLASHBACK),
    TOP_ARTISTS(Constants.HOME_SECTOR_TOP_PLAYED_ARTISTS, R.string.home_title_top_played_artists, R.string.home_desc_top_artists, Glyphs.BUBBLES),
    TOP_SONGS(Constants.HOME_SECTOR_TOP_PLAYED_SONGS, R.string.home_title_top_played_songs, R.string.home_desc_top_songs, Glyphs.CHART),
    STARRED_TRACKS(Constants.HOME_SECTOR_STARRED_TRACKS, R.string.home_name_starred_tracks, R.string.home_desc_starred_tracks, Glyphs.CHIPS),
    RECENT_ARTISTS(Constants.HOME_SECTOR_RECENTLY_PLAYED_ARTISTS, R.string.home_title_recently_played_artists, R.string.home_desc_recent_artists, Glyphs.CIRCLES),
    RECENTLY_ADDED(Constants.HOME_SECTOR_RECENTLY_ADDED, R.string.home_title_recently_added, R.string.home_desc_recently_added, Glyphs.GRID),
    PLAYLISTS(Constants.HOME_SECTOR_PINNED_PLAYLISTS, R.string.home_title_pinned_playlists, R.string.home_desc_playlists, Glyphs.row(3, 8f)),
    MOST_PLAYED(Constants.HOME_SECTOR_MOST_PLAYED, R.string.home_title_most_played, R.string.home_desc_most_played, Glyphs.row(2, 13f)),
    RECENT_VIDEOS(Constants.HOME_SECTOR_RECENTLY_ADDED_VIDEOS, R.string.home_title_recently_added_videos, R.string.home_desc_videos, Glyphs.VIDEOS),
    BEST_OF(Constants.HOME_SECTOR_BEST_OF, R.string.home_title_best_of, R.string.home_desc_best_of, Glyphs.BEST_OF),
    RADIO(Constants.HOME_SECTOR_RADIO_STATION, R.string.home_title_radio_station, R.string.home_desc_radio, Glyphs.RADIO),
    YOUR_TOP_SONGS(Constants.HOME_SECTOR_TOP_SONGS, R.string.home_title_top_songs, R.string.home_desc_your_top_songs, Glyphs.YOUR_TOP),
    STARRED_ALBUMS(Constants.HOME_SECTOR_STARRED_ALBUMS, R.string.home_name_starred_albums, R.string.home_desc_starred_albums, Glyphs.row(3, 8f)),
    STARRED_ARTISTS(Constants.HOME_SECTOR_STARRED_ARTISTS, R.string.home_name_starred_artists, R.string.home_desc_starred_artists, Glyphs.CIRCLES),
    SHARES(Constants.HOME_SECTOR_SHARED, R.string.home_title_shares, R.string.home_desc_shares, Glyphs.SHARES);

    companion object {
        fun of(id: String) = values().firstOrNull { it.id == id }
    }
}

/** The starting layouts at the top of Edit Home. */
enum class HomePreset(@StringRes val label: Int, val sections: List<HomeSection>) {
    BALANCED(R.string.home_preset_balanced, HomeLayout.DEFAULTS),
    DISCOVER(R.string.home_preset_discover, listOf(HomeSection.DISCOVERY, HomeSection.MADE_FOR_YOU, HomeSection.NEW_RELEASES,
        HomeSection.RADIO, HomeSection.HISTORY, HomeSection.FLASHBACK, HomeSection.RECENT_VIDEOS, HomeSection.SHARES)),
    LIBRARY(R.string.home_preset_library, listOf(HomeSection.LAST_PLAYED, HomeSection.PLAYLISTS, HomeSection.RECENTLY_ADDED,
        HomeSection.STARRED_TRACKS, HomeSection.STARRED_ALBUMS, HomeSection.STARRED_ARTISTS, HomeSection.MOST_PLAYED, HomeSection.RECENT_ARTISTS)),
    STATS(R.string.home_preset_stats, listOf(HomeSection.TOP_ARTISTS, HomeSection.TOP_SONGS, HomeSection.YOUR_TOP_SONGS,
        HomeSection.BEST_OF, HomeSection.HISTORY, HomeSection.FLASHBACK, HomeSection.MOST_PLAYED)),
    MINIMAL(R.string.home_preset_minimal, listOf(HomeSection.LAST_PLAYED, HomeSection.MADE_FOR_YOU, HomeSection.PLAYLISTS)),
}

/**
 * Which sections are on Home and in what order. Every change is saved at once and pushed to
 * [shown], which Home watches, so nothing waits for a restart. It's stored in the old
 * "Rearrange home" format (every section, the shown ones first and flagged visible), so
 * existing layouts and settings backups carry over.
 */
object HomeLayout {
    val DEFAULTS = listOf(
        HomeSection.LAST_PLAYED, HomeSection.HISTORY, HomeSection.MADE_FOR_YOU, HomeSection.NEW_RELEASES, HomeSection.DISCOVERY,
        HomeSection.FLASHBACK, HomeSection.TOP_ARTISTS, HomeSection.TOP_SONGS, HomeSection.STARRED_TRACKS, HomeSection.RECENT_ARTISTS,
        HomeSection.RECENTLY_ADDED, HomeSection.PLAYLISTS, HomeSection.MOST_PLAYED, HomeSection.RECENT_VIDEOS,
    )

    private val live = MutableLiveData<List<HomeSection>>()

    /** The shown sections, in order. */
    val shown: LiveData<List<HomeSection>> get() {
        if (live.value == null) live.value = read()
        return live
    }

    fun current(): List<HomeSection> = shown.value!!

    /** Rereads the stored layout, e.g. after restoring a settings backup. */
    @JvmStatic
    fun reload() {
        val stored = read()
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) live.value = stored else live.postValue(stored)
    }

    fun set(sections: List<HomeSection>) {
        val clean = sections.distinct()
        Preferences.setHomeSectorList(toStored(clean))
        live.value = clean
    }

    /** The preset the current layout matches, if any. */
    fun preset(sections: List<HomeSection> = current()) = HomePreset.values().firstOrNull { it.sections == sections }

    private fun read(): List<HomeSection> = fromStored(Preferences.getHomeSectorList())

    // The pure parts, for tests.

    fun fromStored(json: String?): List<HomeSection> {
        if (json.isNullOrBlank() || json == "null") return DEFAULTS
        val stored: List<HomeSector> = runCatching {
            Gson().fromJson<List<HomeSector>>(json, object : TypeToken<List<HomeSector>>() {}.type)
        }.getOrNull() ?: return DEFAULTS
        return stored.filter { it.isVisible }.mapNotNull { HomeSection.of(it.id) }.distinct()
    }

    fun toStored(shown: List<HomeSection>): List<HomeSector> {
        val all = shown + HomeSection.values().filter { it !in shown }
        return all.mapIndexed { i, s -> HomeSector(s.id, s.name, s in shown, i) }
    }

    fun move(sections: List<HomeSection>, from: Int, to: Int): List<HomeSection> {
        if (from !in sections.indices || to !in sections.indices) return sections
        return sections.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun hide(sections: List<HomeSection>, section: HomeSection) = sections - section

    /** Adds [section] at the end. */
    fun add(sections: List<HomeSection>, section: HomeSection) = if (section in sections) sections else sections + section

    fun hidden(sections: List<HomeSection>) = HomeSection.values().filter { it !in sections }
}

/** The 36 × 28 layout sketches beside each section in Edit Home (from glyphs() in Design/Home.dc.html). */
object Glyphs {
    private fun r(x: Float, y: Float, w: Float, h: Float) = "M$x ${y}h${w}v${h}h${-w}z"
    private fun c(x: Float, y: Float, radius: Float) =
        "M${x - radius} ${y}a$radius $radius 0 1 0 ${2 * radius} 0a$radius $radius 0 1 0 ${-2 * radius} 0z"

    fun row(n: Int, w: Float): String =
        (0 until n).joinToString("") { r(3 + it * (w + 3), 6f, w, w) } + r(3f, 6 + w + 3, 30f, 2.5f)

    val LAST = r(3f, 5f, 13f, 13f) + r(19f, 6f, 14f, 3f) + r(19f, 12f, 9f, 2.5f) + r(3f, 21f, 30f, 2.5f)
    val HISTORY = r(2f, 13f, 32f, 1.5f) + r(5f, 4f, 6f, 6f) + r(15f, 17f, 6f, 6f) + r(25f, 5f, 6f, 6f)
    val MIXES = "M6 6l10-2 2 14-10 2z" + r(14f, 5f, 12f, 15f) + r(22f, 7f, 11f, 12f)
    val DISCOVERY = r(3f, 4f, 30f, 20f) + r(6f, 17f, 14f, 3f)
    val FLASHBACK = r(3f, 4f, 18f, 8f) + r(3f, 15f, 30f, 3f) + r(3f, 20f, 22f, 3f)
    val BUBBLES = c(11f, 14f, 8f) + c(24f, 9f, 5f) + c(26f, 20f, 4f)
    val CHART = r(4f, 6f, 3f, 3f) + r(9f, 6f, 14f, 3f) + r(26f, 6f, 7f, 3f) + r(4f, 12f, 3f, 3f) + r(9f, 12f, 14f, 3f) +
        r(28f, 12f, 5f, 3f) + r(4f, 18f, 3f, 3f) + r(9f, 18f, 14f, 3f) + r(30f, 18f, 3f, 3f)
    val CHIPS = r(3f, 5f, 14f, 7f) + r(19f, 5f, 14f, 7f) + r(3f, 15f, 14f, 7f) + r(19f, 15f, 14f, 7f)
    val CIRCLES = c(8f, 12f, 5f) + c(19f, 12f, 5f) + c(30f, 12f, 5f) + r(4f, 21f, 28f, 2.5f)
    val GRID = r(3f, 4f, 9f, 9f) + r(13.5f, 4f, 9f, 9f) + r(24f, 4f, 9f, 9f) + r(3f, 15f, 9f, 9f) + r(13.5f, 15f, 9f, 9f) + r(24f, 15f, 9f, 9f)
    val VIDEOS = r(3f, 5f, 22f, 13f) + r(27f, 5f, 8f, 13f) + r(3f, 21f, 16f, 2.5f)
    val BEST_OF = r(3f, 4f, 8f, 4f) + r(13f, 4f, 8f, 4f) + r(3f, 11f, 11f, 11f) + r(17f, 13f, 15f, 3f)
    val RADIO = r(3f, 7f, 14f, 14f) + r(19f, 7f, 14f, 14f)
    val YOUR_TOP = r(3f, 5f, 15f, 15f) + r(21f, 8f, 12f, 3f) + r(21f, 14f, 8f, 2.5f)
    val SHARES = c(7f, 9f, 3.5f) + r(13f, 7f, 13f, 4f) + r(28f, 5f, 5f, 6f) + c(7f, 20f, 3.5f) + r(13f, 18f, 13f, 4f) + r(28f, 16f, 5f, 6f)
}
