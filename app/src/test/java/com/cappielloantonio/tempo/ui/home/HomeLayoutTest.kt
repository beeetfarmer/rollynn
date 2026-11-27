package com.cappielloantonio.tempo.ui.home

import androidx.core.graphics.PathParser
import com.cappielloantonio.tempo.model.HomeSector
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.util.Constants
import com.cappielloantonio.tempo.util.Preferences
import com.google.gson.Gson
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which sections are on Home, in what order, and how that's stored. */
@RunWith(RobolectricTestRunner::class)
class HomeLayoutTest {
    @Before
    fun setUp() {
        AppTestEnv.installDatabase()
        Preferences.setHomeSectorList(null)
        HomeLayout.reload()
    }

    @After
    fun tearDown() {
        Preferences.setHomeSectorList(null)
        HomeLayout.reload()
        AppTestEnv.uninstallDatabase()
    }

    private fun json(vararg sectors: Pair<String, Boolean>) =
        Gson().toJson(sectors.mapIndexed { i, (id, on) -> HomeSector(id, id, on, i) })

    // Stored format

    @Test
    fun nothingStoredMeansTheDefaultLayout() {
        assertEquals(HomeLayout.DEFAULTS, HomeLayout.fromStored(null))
        assertEquals(HomeLayout.DEFAULTS, HomeLayout.fromStored(""))
        assertEquals(HomeLayout.DEFAULTS, HomeLayout.fromStored("null"))
        assertEquals(HomeLayout.DEFAULTS, HomeLayout.fromStored("not json"))
    }

    @Test
    fun theDefaultLayoutIsTheSpecsFourteenSections() {
        assertEquals(14, HomeLayout.DEFAULTS.size)
        assertEquals(HomeSection.LAST_PLAYED, HomeLayout.DEFAULTS.first())
        assertEquals(HomeSection.RECENT_VIDEOS, HomeLayout.DEFAULTS.last())
        assertFalse(HomeSection.YOUR_TOP_SONGS in HomeLayout.DEFAULTS)
    }

    @Test
    fun anOldRearrangedLayoutKeepsItsOrderAndHiddenSections() {
        val stored = json(Constants.HOME_SECTOR_PINNED_PLAYLISTS to true, Constants.HOME_SECTOR_FLASHBACK to false,
            Constants.HOME_SECTOR_DISCOVERY to true, "HOME_SECTOR_GONE_IN_AN_UPDATE" to true, Constants.HOME_SECTOR_DISCOVERY to true)

        assertEquals(listOf(HomeSection.PLAYLISTS, HomeSection.DISCOVERY), HomeLayout.fromStored(stored))
    }

    @Test
    fun storingPutsTheShownFirstThenEveryOtherSectionHidden() {
        val stored = HomeLayout.toStored(listOf(HomeSection.RADIO, HomeSection.LAST_PLAYED))

        assertEquals(HomeSection.values().size, stored.size)
        assertEquals(listOf(Constants.HOME_SECTOR_RADIO_STATION, Constants.HOME_SECTOR_LAST_PLAYED), stored.take(2).map { it.id })
        assertTrue(stored.take(2).all { it.isVisible })
        assertTrue(stored.drop(2).none { it.isVisible })
        assertEquals(stored.indices.toList(), stored.map { it.order })
    }

    @Test
    fun aStoredLayoutReadsBackTheSame() {
        val layout = listOf(HomeSection.SHARES, HomeSection.BEST_OF, HomeSection.HISTORY)
        assertEquals(layout, HomeLayout.fromStored(Gson().toJson(HomeLayout.toStored(layout))))
    }

    @Test
    fun everySectionKeepsItsOldId() {
        assertEquals(HomeSection.values().size, HomeSection.values().map { it.id }.toSet().size)
        HomeSection.values().forEach { assertSame(it, HomeSection.of(it.id)) }
        assertNull(HomeSection.of("nope"))
        assertEquals(Constants.HOME_SECTOR_TOP_PLAYED_ARTISTS, HomeSection.TOP_ARTISTS.id)
        assertEquals(Constants.HOME_SECTOR_TOP_SONGS, HomeSection.YOUR_TOP_SONGS.id)
    }

    // Editing

    @Test
    fun moveShiftsASectionAndIgnoresOutOfRange() {
        val list = listOf(HomeSection.LAST_PLAYED, HomeSection.HISTORY, HomeSection.RADIO)

        assertEquals(listOf(HomeSection.HISTORY, HomeSection.RADIO, HomeSection.LAST_PLAYED), HomeLayout.move(list, 0, 2))
        assertEquals(listOf(HomeSection.HISTORY, HomeSection.LAST_PLAYED, HomeSection.RADIO), HomeLayout.move(list, 1, 0))
        assertEquals(list, HomeLayout.move(list, 0, 3))
        assertEquals(list, HomeLayout.move(list, -1, 0))
    }

    @Test
    fun hideAndAddAndHidden() {
        val list = listOf(HomeSection.LAST_PLAYED, HomeSection.HISTORY)

        assertEquals(listOf(HomeSection.HISTORY), HomeLayout.hide(list, HomeSection.LAST_PLAYED))
        assertEquals(list + HomeSection.RADIO, HomeLayout.add(list, HomeSection.RADIO))
        assertEquals(list, HomeLayout.add(list, HomeSection.HISTORY))
        val hidden = HomeLayout.hidden(list)
        assertEquals(HomeSection.values().size - 2, hidden.size)
        assertTrue(hidden.none { it in list })
    }

    @Test
    fun setSavesAtOnceAndTellsHome() {
        var seen: List<HomeSection>? = null
        HomeLayout.shown.observeForever { seen = it }

        HomeLayout.set(listOf(HomeSection.RADIO, HomeSection.RADIO, HomeSection.SHARES))

        assertEquals(listOf(HomeSection.RADIO, HomeSection.SHARES), seen)
        assertEquals(listOf(HomeSection.RADIO, HomeSection.SHARES), HomeLayout.fromStored(Preferences.getHomeSectorList()))
    }

    @Test
    fun reloadPicksUpALayoutStoredElsewhere() {
        Preferences.setHomeSectorList(HomeLayout.toStored(listOf(HomeSection.BEST_OF)))
        assertEquals(HomeLayout.DEFAULTS, HomeLayout.current())

        HomeLayout.reload()

        assertEquals(listOf(HomeSection.BEST_OF), HomeLayout.current())
    }

    // Presets

    @Test
    fun presetsMatchTheSpec() {
        assertEquals(HomeLayout.DEFAULTS, HomePreset.BALANCED.sections)
        assertEquals(listOf(HomeSection.LAST_PLAYED, HomeSection.MADE_FOR_YOU, HomeSection.PLAYLISTS), HomePreset.MINIMAL.sections)
        assertEquals(HomeSection.DISCOVERY, HomePreset.DISCOVER.sections.first())
        assertEquals(HomeSection.TOP_ARTISTS, HomePreset.STATS.sections.first())
        assertEquals(HomeSection.LAST_PLAYED, HomePreset.LIBRARY.sections.first())
        HomePreset.values().forEach { assertEquals(it.sections, it.sections.distinct()) }
    }

    @Test
    fun theCurrentLayoutNamesItsPresetOnlyOnAnExactMatch() {
        assertEquals(HomePreset.BALANCED, HomeLayout.preset(HomeLayout.DEFAULTS))
        assertEquals(HomePreset.MINIMAL, HomeLayout.preset(HomePreset.MINIMAL.sections))
        assertNull(HomeLayout.preset(HomePreset.MINIMAL.sections.asReversed()))
    }

    // Glyphs

    @Test
    fun everyGlyphIsAPathThatParsesInsideItsBox() {
        HomeSection.values().forEach { s ->
            val path = PathParser.createPathFromPathData(s.glyph)
            val bounds = android.graphics.RectF()
            @Suppress("DEPRECATION") path.computeBounds(bounds, true)
            assertFalse("${s.name} is empty", path.isEmpty)
            assertTrue("${s.name} spills out: $bounds", bounds.left >= 0 && bounds.top >= 0 && bounds.right <= 36.5f && bounds.bottom <= 28.5f)
        }
    }
}
