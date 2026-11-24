package com.cappielloantonio.tempo.repository

import com.cappielloantonio.tempo.model.PlaylistFolderEntry
import com.cappielloantonio.tempo.testutil.AppTestEnv
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaylistFolderRepositoryTest {
    private val dao get() = AppTestEnv.db.playlistFolderDao()
    private lateinit var repo: PlaylistFolderRepository
    private var top = 0L
    private var middle = 0L
    private var inner = 0L

    @Before
    fun setUp() {
        AppTestEnv.install()
        repo = PlaylistFolderRepository()
        // Top > Middle > Inner; p1 in Top, p2 and p3 in Middle, p4 in Inner, p5 at the top level.
        top = repo.createFolder("Top", null)
        middle = repo.createFolder("Middle", top)
        inner = repo.createFolder("Inner", middle)
        repo.movePlaylistToFolder("p1", top)
        repo.movePlaylistToFolder("p2", middle)
        repo.movePlaylistToFolder("p3", middle)
        repo.movePlaylistToFolder("p4", inner)
    }

    @After
    fun tearDown() = AppTestEnv.uninstall()

    private fun parentOf(id: Long) = dao.getFolderById(id)?.parentId
    private fun entries() = dao.getAllEntriesSync().associate { it.playlistId to it.folderId }

    @Test
    fun aPlaylistMovedIntoAFolderGoesLast() {
        assertEquals(listOf("p2" to 0, "p3" to 1), dao.getAllEntriesSync().filter { it.folderId == middle }.map { it.playlistId to it.sortOrder })
    }

    @Test
    fun movingAPlaylistToTheTopLevelDropsItsEntry() {
        repo.movePlaylistToFolder("p1", null)
        assertNull(dao.getEntryForPlaylist("p1"))
    }

    @Test
    fun movingAPlaylistToTheFolderItIsInKeepsItsPlace() {
        repo.movePlaylistToFolder("p2", middle)
        assertEquals(0, dao.getEntryForPlaylist("p2")!!.sortOrder)
    }

    @Test
    fun aFolderCannotMoveIntoItselfOrItsOwnSubFolders() {
        assertFalse(repo.moveFolder(top, top))
        assertFalse(repo.moveFolder(top, inner))
        assertEquals(null, parentOf(top))

        assertTrue(repo.moveFolder(inner, null))
        assertEquals(null, parentOf(inner))
    }

    @Test
    fun deletingAFolderKeepingItsContentsMovesThemUpOneLevel() {
        val snapshot = repo.deleteFolderKeepingContents(middle)!!

        assertNull(dao.getFolderById(middle))
        assertEquals(top, parentOf(inner))
        assertEquals(mapOf("p1" to top, "p2" to top, "p3" to top, "p4" to inner), entries())
        assertEquals("Middle", snapshot.folder.name)
    }

    @Test
    fun deletingATopLevelFolderPutsItsPlaylistsBackAtTheTopLevel() {
        repo.deleteFolderKeepingContents(top)

        assertNull(parentOf(middle))
        assertNull("no entry pointing nowhere", dao.getEntryForPlaylist("p1"))
    }

    @Test
    fun undoingADeleteRestoresTheFolderAndWhatWasInIt() {
        val before = dao.getAllFoldersSync().toSet() to entries()
        val snapshot = repo.deleteFolderKeepingContents(middle)!!

        repo.restore(snapshot)

        assertEquals(before, dao.getAllFoldersSync().toSet() to entries())
    }

    @Test
    fun deletingAFolderTreeReturnsEveryPlaylistInItAndKeepsTheRest() {
        repo.movePlaylistToFolder("p5", repo.createFolder("Other", null))

        val removed = repo.deleteFolderTree(middle)

        assertEquals(setOf("p2", "p3", "p4"), removed.toSet())
        assertEquals(listOf("Other", "Top"), dao.getAllFoldersSync().map { it.name })
        assertEquals(setOf("p1", "p5"), entries().keys)
    }

    @Test
    fun pinningAndRenamingAFolderKeepItsPlace() {
        repo.setPinned(middle, true)
        repo.renameFolder(middle, "Centre")

        val folder = dao.getFolderById(middle)!!
        assertEquals(listOf("Centre", true, top), listOf(folder.name, folder.pinned, folder.parentId))
    }

    @Test
    fun savingAnOrderUpdatesFoldersAndEntriesTogether() {
        val folder = dao.getFolderById(inner)!!
        repo.saveOrder(listOf(folder.copy(sortOrder = 5)), listOf(PlaylistFolderEntry("p3", middle, 0), PlaylistFolderEntry("p2", middle, 1)))

        assertEquals(5, dao.getFolderById(inner)!!.sortOrder)
        assertEquals(listOf("p3", "p2"), dao.getAllEntriesSync().filter { it.folderId == middle }.sortedBy { it.sortOrder }.map { it.playlistId })
    }

    @Test
    fun newFoldersGoAfterTheirSiblings() {
        val second = repo.createFolder("Second", top)
        assertEquals(listOf(0, 1), listOf(dao.getFolderById(middle)!!.sortOrder, dao.getFolderById(second)!!.sortOrder))
    }
}
