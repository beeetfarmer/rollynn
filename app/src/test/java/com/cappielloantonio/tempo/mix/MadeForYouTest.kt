package com.cappielloantonio.tempo.mix

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.ui.fragment.SongPageTestSupport
import com.cappielloantonio.tempo.ui.home.HomeLayout
import com.cappielloantonio.tempo.ui.home.HomeSection
import com.cappielloantonio.tempo.ui.home.HomeSections
import com.cappielloantonio.tempo.util.Preferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Made for you on Home: the day's mixes, kept on the phone, shown as the card deck. */
@Config(sdk = [30], qualifiers = "en-rUS")
@RunWith(RobolectricTestRunner::class)
class MadeForYouTest {
    private val now = 1_800_000_000_000L
    private var builds = 0

    private fun song(id: String, artist: String, plays: Long = 0) =
        Child(id).apply { artistId = artist; this.artist = "Name $artist"; title = "Song $id"; playCount = plays }

    /** Mira Vale is played most lately; everyone has songs and similar artists. */
    private inner class Library(val empty: Boolean = false) : MixSource {
        override fun recentPlays(now: Long): List<Play> {
            builds++
            if (empty) return emptyList()
            return List(8) { Play("p$it", "mira", "Mira Vale", "Pop", now - it * 3_600_000L) }
        }
        override fun lifetimeArtists() = if (empty) emptyList() else listOf(LifetimeArtist("juno", "Juno Park", 900, now - 300 * MixPlanner.DAY_MS))
        override fun likedSongs() = emptyList<Child>()
        override fun topSongs(artistName: String, count: Int) = (1..count).map {
            song("$artistName-$it", if (artistName == "Mira Vale") "mira" else "juno", 1).apply { artist = artistName }
        }
        override fun artistSongs(artistId: String, albums: Int) = (1..12).map { song("$artistId-deep-$it", artistId) }
        override fun useAudioMuse() = false
        override fun audioMuseSimilarArtists(artistId: String, count: Int): List<Pair<String, String>>? = null
        override fun serverSimilarSongs(artistId: String, count: Int) = (1..10).flatMap { a -> (1..5).map { song("$artistId-s$a-$it", "$artistId-s$a", 1) } }
        override fun genreSongs(genre: String, count: Int) = emptyList<Child>()
        override fun randomSongs(count: Int) = emptyList<Child>()
    }

    @Before
    fun setUp() {
        AppTestEnv.install()
        HomeSections.Kept.results.clear()
        MixStore.clear()
        builds = 0
    }

    @After
    fun tearDown() {
        MixStore.testSource = AppTestEnv.NoMixes
        MixStore.clear()
        Preferences.setHomeSectorList(null)
        HomeLayout.reload()
    }

    private fun forgetMemory() {
        MixStore::class.java.getDeclaredField("memory").apply { isAccessible = true }.set(MixStore, null)
    }

    // Kept for the day

    @Test
    fun mixesAreBuiltOnceADay() {
        MixStore.testSource = Library()
        val first = MixStore.today(now)
        assertEquals(first, MixStore.today(now + 60_000))
        assertEquals(1, builds)
        MixStore.today(now + MixPlanner.DAY_MS)
        assertEquals(2, builds)
    }

    @Test
    fun theDaysMixesSurviveTheAppRestarting() {
        MixStore.testSource = Library()
        val first = MixStore.today(now)
        forgetMemory()
        val again = MixStore.today(now)
        assertEquals(1, builds)
        assertEquals(first.map { it.songs.map { s -> s.id } }, again.map { it.songs.map { s -> s.id } })
        assertEquals(first.map { it.kind to it.artist }, again.map { it.kind to it.artist })
        assertTrue(File(App.getContext().filesDir, "made_for_you.json").exists())
    }

    @Test
    fun aNewServerBuildsAfresh() {
        MixStore.testSource = Library()
        MixStore.today(now)
        AppTestEnv.setPreference("server_id", "another")
        MixStore.today(now)
        assertEquals(2, builds)
    }

    @Test
    fun anEmptyBuildIsNotKept() {
        MixStore.testSource = Library(empty = true)
        assertTrue(MixStore.today(now).isEmpty())
        MixStore.today(now)
        assertEquals(2, builds)
    }

    @Test
    fun aDamagedFileIsRebuilt() {
        File(App.getContext().filesDir, "made_for_you.json").writeText("{not json")
        MixStore.testSource = Library()
        assertTrue(MixStore.today(now).isNotEmpty())
        assertEquals(1, builds)
    }

    // The deck on Home

    private val page = SongPageTestSupport()

    private fun texts(root: View): List<String> {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (v is TextView && v.isShown) out += v.text.toString()
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    private fun openHome(): View {
        Preferences.setHomeSectorList(HomeLayout.toStored(listOf(HomeSection.MADE_FOR_YOU)))
        page.start()
        page.activity.navController.navigate(R.id.homeFragment)
        page.settle()
        val sections = page.current().requireView().findViewById<LinearLayout>(R.id.home_sections)
        return (0 until sections.childCount).map { sections.getChildAt(it) }.first { it.tag == HomeSection.MADE_FOR_YOU.id }
    }

    @Test
    fun theDeckShowsDailyMixesThenRediscoverDeepCutsAndShuffle() {
        MixStore.testSource = Library()
        val section = openHome()
        try {
            val shown = texts(section)
            assertTrue(shown.toString(), shown.contains("Daily Mix 1"))
            assertTrue(shown.toString(), shown.any { it.startsWith("Mira Vale, ") && it.endsWith(" and more") })
            assertTrue(shown.toString(), shown.contains("1 of 4 mixes"))

            val next = { section.findViewWithText("Next mix").performClick(); page.settle() }
            next()
            assertTrue(texts(section).contains("Rediscover Juno Park"))
            next()
            assertTrue(texts(section).contains("Deep Cuts"))
            next()
            assertTrue(texts(section).contains("Library Shuffle"))
        } finally {
            page.stop()
        }
    }

    @Test
    fun withNoMixesTheDeckStillOffersLibraryShuffle() {
        MixStore.testSource = Library(empty = true)
        val section = openHome()
        try {
            assertTrue(section.isShown)
            val shown = texts(section)
            assertTrue(shown.toString(), shown.contains("Library Shuffle"))
            assertTrue(shown.toString(), shown.contains("1 of 1 mixes"))
        } finally {
            page.stop()
        }
    }

    private fun View.findViewWithText(text: String): View {
        if (this is TextView && this.text.toString() == text) return this
        if (this is ViewGroup) for (i in 0 until childCount) runCatching { return getChildAt(i).findViewWithText(text) }
        throw NoSuchElementException(text)
    }
}
