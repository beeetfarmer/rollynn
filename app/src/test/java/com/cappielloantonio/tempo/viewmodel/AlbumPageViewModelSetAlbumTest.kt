package com.cappielloantonio.tempo.viewmodel

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.thenAnswerOk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The album page's model is shared by every album page, so a new page must not first see the last album. */
@RunWith(RobolectricTestRunner::class)
class AlbumPageViewModelSetAlbumTest {
    private lateinit var model: AlbumPageViewModel
    private val owner = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    @Before
    fun setUp() {
        AppTestEnv.install()
        `when`(AppTestEnv.subsonic.browsingClient.getAlbum(anyString())).thenAnswerOk()
        model = AlbumPageViewModel(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() = AppTestEnv.uninstall()

    @Test
    fun theNewAlbumIsCurrentAsSoonAsItIsSet() {
        model.setAlbum(owner, AlbumID3(id = "old", name = "Leave With Me"))
        model.setAlbum(owner, AlbumID3(id = "new", name = "Good Partner 2"))

        // No main-thread turn in between: a page observing right now sees the new album.
        assertEquals("new", model.album.value?.id)
    }

    @Test
    fun aPageThatStartsObservingSeesOnlyTheNewAlbum() {
        model.setAlbum(owner, AlbumID3(id = "old", name = "Leave With Me"))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        model.setAlbum(owner, AlbumID3(id = "new", name = "Good Partner 2"))
        val seen = ArrayList<String?>()
        model.album.observe(owner) { seen += it?.id }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        assertEquals(listOf("new"), seen)
    }
}
