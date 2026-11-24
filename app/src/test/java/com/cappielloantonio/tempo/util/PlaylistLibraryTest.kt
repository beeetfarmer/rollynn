package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.model.PlaylistFolder
import com.cappielloantonio.tempo.model.PlaylistFolderEntry
import com.cappielloantonio.tempo.subsonic.models.Playlist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class PlaylistLibraryTest {
    private fun playlist(id: String, name: String = id, owner: String? = "me", changed: Long? = null, created: Long? = null,
                         duration: Long = 600, cover: String? = "c-$id") =
        Playlist(id, name, null, owner, false, 10, duration, created?.let(::Date), changed?.let(::Date), cover, null)

    private fun folder(id: Long, name: String, parent: Long? = null, order: Int = 0, pinned: Boolean = false, created: Long = id) =
        PlaylistFolder(id, name, parent, order, created, pinned)

    /**
     * Road Trips (1) holds Monsoon (2) and the playlists a, b; Monsoon holds c; Empty (3) is empty.
     * d and e are at the top level, e by someone else; d and c are downloaded and e is pinned.
     */
    private val folders = listOf(folder(1, "Road Trips"), folder(2, "Monsoon", parent = 1), folder(3, "Empty", order = 1))
    private val entries = listOf(
        PlaylistFolderEntry("b", 1, 0), PlaylistFolderEntry("a", 1, 1), PlaylistFolderEntry("c", 2, 0),
    )
    private val playlists = listOf(
        playlist("a", "Alpha", changed = 30, created = 1),
        playlist("b", "Bravo", changed = 10, created = 3),
        playlist("c", "Charlie", changed = 20, created = 2),
        playlist("d", "Delta", changed = 40, created = 5),
        playlist("e", "Echo", owner = "riya", changed = 5, created = 4),
    )

    private fun library(
        folders: List<PlaylistFolder> = this.folders,
        entries: List<PlaylistFolderEntry> = this.entries,
        playlists: List<Playlist> = this.playlists,
        offline: Boolean = false,
    ) = PlaylistLibrary(folders, entries, playlists, setOf("e"), setOf("c", "d"), "ME", offline)

    private fun names(rows: List<LibraryRow>) = rows.map {
        when (it) {
            is LibraryRow.Header -> "#${it.title}"
            is LibraryRow.Folder -> "[${it.folder.name}]"
            is LibraryRow.Item -> it.playlist.name.orEmpty()
            else -> it.toString()
        }
    }

    // Filters

    @Test
    fun allShowsTopLevelFoldersThenTopLevelPlaylistsUnderHeaders() {
        val rows = library().rows(PlaylistFilter.ALL, PlaylistSort.NAME, "", withHeaders = true)

        assertEquals(
            listOf("#${R.string.playlist_section_folders}", "[Empty]", "[Road Trips]",
                "#${R.string.playlist_section_playlists}", "Echo", "Delta"),
            names(rows),
        )
    }

    @Test
    fun playlistsInsideFoldersAreHiddenFromTheTopLevelOnly() {
        val library = library()
        assertEquals(listOf("d", "e"), library.playlistsIn(null).map { it.id }.sorted())
        assertEquals(listOf("Echo", "Alpha", "Bravo", "Charlie", "Delta"),
            names(library.rows(PlaylistFilter.PLAYLISTS, PlaylistSort.NAME, "", withHeaders = false)))
    }

    @Test
    fun foldersFilterShowsOnlyFolders() {
        assertEquals(listOf("[Empty]", "[Road Trips]"),
            names(library().rows(PlaylistFilter.FOLDERS, PlaylistSort.NAME, "", withHeaders = false)))
    }

    @Test
    fun madeByYouMatchesTheOwnerIgnoringCase() {
        val rows = library().rows(PlaylistFilter.MINE, PlaylistSort.NAME, "", withHeaders = false)
        assertEquals(listOf("Alpha", "Bravo", "Charlie", "Delta"), names(rows))
    }

    @Test
    fun aPlaylistWithNoOwnerOrNoSignedInUserCountsAsMine() {
        val library = PlaylistLibrary(emptyList(), emptyList(), emptyList(), emptySet(), emptySet(), null, false)
        assertTrue(library.isMine(playlist("x", owner = "riya")))
        assertTrue(library().isMine(playlist("y", owner = null)))
    }

    @Test
    fun downloadedShowsOnlyDownloadedPlaylistsWhereverTheyAre() {
        val rows = library().rows(PlaylistFilter.DOWNLOADED, PlaylistSort.NAME, "", withHeaders = true)
        assertEquals(listOf("#${R.string.playlist_section_playlists}", "Charlie", "Delta"), names(rows))
        assertTrue((rows[1] as LibraryRow.Item).downloaded)
    }

    @Test
    fun aSearchLooksInsideFoldersToo() {
        val rows = library().rows(PlaylistFilter.ALL, PlaylistSort.NAME, " MON", withHeaders = false)
        assertEquals(listOf("[Monsoon]"), names(rows))
        assertEquals(listOf("Charlie"), names(library().rows(PlaylistFilter.ALL, PlaylistSort.NAME, "char", withHeaders = false)))
    }

    @Test
    fun aSearchStaysWithinTheFilter() {
        assertEquals(emptyList<String>(), names(library().rows(PlaylistFilter.FOLDERS, PlaylistSort.NAME, "alpha", withHeaders = false)))
        assertEquals(emptyList<String>(), names(library().rows(PlaylistFilter.MINE, PlaylistSort.NAME, "echo", withHeaders = false)))
    }

    @Test
    fun emptySectionsLeaveOutTheirHeader() {
        val rows = library(folders = emptyList(), entries = emptyList()).rows(PlaylistFilter.ALL, PlaylistSort.NAME, "", withHeaders = true)
        assertFalse(rows.contains(LibraryRow.Header(R.string.playlist_section_folders)))
    }

    // Sorting and pins

    @Test
    fun pinnedPlaylistsComeFirstWhateverTheSort() {
        PlaylistSort.values().forEach { sort ->
            val rows = library().rows(PlaylistFilter.PLAYLISTS, sort, "", withHeaders = false)
            assertEquals(sort.name, "Echo", names(rows).first())
        }
    }

    @Test
    fun sortsOrderTheRestAsNamed() {
        fun order(sort: PlaylistSort) = names(library().rows(PlaylistFilter.PLAYLISTS, sort, "", withHeaders = false)).drop(1)
        assertEquals(listOf("Delta", "Alpha", "Charlie", "Bravo"), order(PlaylistSort.UPDATED))
        assertEquals(listOf("Delta", "Bravo", "Charlie", "Alpha"), order(PlaylistSort.ADDED))
        assertEquals(listOf("Alpha", "Bravo", "Charlie", "Delta"), order(PlaylistSort.NAME))
    }

    @Test
    fun creatorSortGroupsByOwnerThenName() {
        val library = PlaylistLibrary(emptyList(), emptyList(),
            listOf(playlist("1", "Zed", owner = "bo"), playlist("2", "Ann", owner = "cy"), playlist("3", "Max", owner = "bo")),
            emptySet(), emptySet(), "bo", false)
        assertEquals(listOf("Max", "Zed", "Ann"), names(library.rows(PlaylistFilter.PLAYLISTS, PlaylistSort.CREATOR, "", false)))
    }

    @Test
    fun playlistsKnownOnlyFromDownloadsSortLastByDate() {
        val library = library(playlists = playlists + playlist("z", "Zulu", changed = null))
        assertEquals("Zulu", names(library.rows(PlaylistFilter.PLAYLISTS, PlaylistSort.UPDATED, "", false)).last())
    }

    @Test
    fun pinnedFoldersComeFirst() {
        val library = library(folders = folders.map { if (it.id == 3L) it else it.copy(pinned = it.id == 1L) })
        assertEquals(listOf("[Road Trips]", "[Empty]"), names(library.rows(PlaylistFilter.FOLDERS, PlaylistSort.NAME, "", false)))
        // Unpinned, newest first for the date sorts.
        assertEquals(listOf("[Empty]", "[Road Trips]"), names(library().rows(PlaylistFilter.FOLDERS, PlaylistSort.UPDATED, "", false)))
    }

    // Folders

    @Test
    fun folderRowsCountAndShowCoversFromSubFoldersToo() {
        val row = library().folderRow(folders[0])
        assertEquals(3, row.playlistCount)
        assertEquals(listOf("c-c", "c-b", "c-a"), row.covers)
        assertEquals(1800L, library().durationOf(1))
    }

    @Test
    fun aFolderListsSubFoldersFirstThenItsPlaylistsInTheirSavedOrder() {
        assertEquals(listOf("[Monsoon]", "Bravo", "Alpha"), names(library().folderContents(1)))
    }

    @Test
    fun playAllTakesSubFoldersFirstThenTheFoldersOwnPlaylists() {
        assertEquals(listOf("c", "b", "a"), library().allPlaylistsIn(1).map { it.id })
    }

    @Test
    fun aCycleInOldDataDoesNotLoopForever() {
        val looped = listOf(folder(1, "A", parent = 2), folder(2, "B", parent = 1))
        val library = library(folders = looped, entries = listOf(PlaylistFolderEntry("a", 2, 0)))
        assertEquals(listOf("a"), library.allPlaylistsIn(1).map { it.id })
        assertEquals(setOf(1L, 2L), library.subtree(1))
    }

    @Test
    fun aFolderCannotMoveIntoItselfOrBelowItself() {
        val library = library()
        assertFalse(library.canMoveFolder(1, 1))
        assertFalse(library.canMoveFolder(1, 2))
        assertTrue(library.canMoveFolder(2, null))
        assertTrue(library.canMoveFolder(2, 3))
        assertTrue(library.canMoveFolder(3, 2))
    }

    @Test
    fun aPlaylistWhoseFolderIsGoneIsBackAtTheTopLevel() {
        val library = library(entries = entries + PlaylistFolderEntry("d", 99, 0) + PlaylistFolderEntry("e", null, 0))
        assertEquals(null, library.folderOf("d"))
        assertEquals(listOf("d", "e"), library.playlistsIn(null).map { it.id }.sorted())
    }

    @Test
    fun aDeletedPlaylistLeftInAFolderIsNotCounted() {
        val library = library(entries = entries + PlaylistFolderEntry("gone", 3, 0))
        assertEquals(0, library.folderRow(folders[2]).playlistCount)
    }

    // Offline

    @Test
    fun offlineOnlyFoldersWithDownloadsInsideShow() {
        val downloaded = playlists.filter { it.id in setOf("c", "d") }
        val library = library(playlists = downloaded, offline = true)

        assertEquals(listOf("[Road Trips]"), names(library.rows(PlaylistFilter.ALL, PlaylistSort.NAME, "", false)).filter { it.startsWith("[") })
        assertEquals(listOf("[Monsoon]"), names(library.folderContents(1)))
        assertEquals(1, library.folderRow(folders[0]).playlistCount)
    }

    @Test
    fun offlineTheFoldersThemselvesAreUntouched() {
        val library = library(playlists = emptyList(), offline = true)
        assertEquals(folders, library.folders)
        assertEquals(entries, library.entries)
        assertEquals(emptyList<String>(), names(library.rows(PlaylistFilter.ALL, PlaylistSort.NAME, "", false)))
    }

    @Test
    fun onlineAnEmptyFolderStillShows() {
        assertTrue(names(library().rows(PlaylistFilter.FOLDERS, PlaylistSort.NAME, "", false)).contains("[Empty]"))
    }

    // Edit mode

    @Test
    fun reorderingRenumbersFoldersAndPlaylistsByTheirNewPlace() {
        val library = library()
        val rows = library.folderContents(1).asReversed() // Alpha, Bravo, Monsoon

        val (newFolders, newEntries) = library.reordered(1, rows)

        assertEquals(listOf(2L to 2), newFolders.map { it.id to it.sortOrder })
        assertEquals("Monsoon", newFolders.single().name)
        assertEquals(listOf(PlaylistFolderEntry("a", 1, 0), PlaylistFolderEntry("b", 1, 1)), newEntries)
    }
}
