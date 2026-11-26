package com.cappielloantonio.tempo.util

import com.cappielloantonio.tempo.model.PlaylistFolder
import com.cappielloantonio.tempo.model.PlaylistFolderEntry
import com.cappielloantonio.tempo.subsonic.models.Playlist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class AddToPlaylistTest {
    private fun playlist(id: String, name: String = id, owner: String? = "me", changed: Long? = null, readonly: Boolean? = null) =
        Playlist(id, name, null, owner, false, 10, 600, null, changed?.let(::Date), "c-$id", null).also { it.readonly = readonly }

    private fun folder(id: Long, name: String, parent: Long? = null, order: Int = 0) = PlaylistFolder(id, name, parent, order, id, false)

    /**
     * Road Trips (1) holds Late Night and Highway, and the folder Coast (2) holding Goa;
     * Theirs (3) holds only someone else's playlist; Monsoon and Deep Focus are loose;
     * Smart is read-only and Riya's is someone else's.
     */
    private val folders = listOf(folder(1, "Road Trips"), folder(2, "Coast", parent = 1), folder(3, "Theirs", order = 1))
    private val entries = listOf(
        PlaylistFolderEntry("ln", 1, 0), PlaylistFolderEntry("hw", 1, 1), PlaylistFolderEntry("goa", 2, 0),
        PlaylistFolderEntry("riya", 3, 0),
    )
    private val playlists = listOf(
        playlist("ln", "Late Night", changed = 50),
        playlist("hw", "Highway", changed = 10),
        playlist("goa", "Goa", changed = 20),
        playlist("mm", "Monsoon", changed = 40),
        playlist("df", "Deep Focus", changed = 30),
        playlist("smart", "Smart Mix", readonly = true, changed = 99),
        playlist("riya", "Riya's", owner = "riya", changed = 98),
    )
    private val library = PlaylistLibrary(folders, entries, playlists, emptySet(), emptySet(), "me", false)

    private fun model(
        songIds: List<String> = listOf("s1"),
        contained: Map<String, Set<String>> = emptyMap(),
        allowDuplicates: Boolean = false,
        selected: Set<String> = emptySet(),
        expanded: Set<Long> = emptySet(),
        query: String = "",
        created: List<AddTarget> = emptyList(),
        recent: List<String> = emptyList(),
    ) = AddToPlaylist(library, songIds, contained, allowDuplicates, selected, expanded, query, created, recent)

    private fun keys(rows: List<AddRow>) = rows.map { it.key }
    private fun items(rows: List<AddRow>) = rows.filterIsInstance<AddRow.Item>().associateBy { it.key }

    @Test
    fun foldersComeFirstClosedThenTheLoosePlaylistsByName() {
        assertEquals(listOf("f1", "df", "mm"), keys(model().rows()))
    }

    @Test
    fun onlyPlaylistsTheUserCanChangeAreOffered() {
        val all = keys(model(expanded = setOf(1, 2, 3)).rows()) + keys(model(query = "i").rows())
        assertFalse("read-only playlists can't take songs", "smart" in all)
        assertFalse("nor can someone else's", "riya" in all)
        assertFalse("a folder of only theirs is hidden", "f3" in all)
    }

    @Test
    fun anOpenFolderShowsItsSubFoldersThenItsPlaylistsIndented() {
        val rows = model(expanded = setOf(1L)).rows()
        assertEquals(listOf("f1", "f2", "ln", "hw", "df", "mm"), keys(rows))
        val folder = rows[0] as AddRow.Folder
        assertTrue(folder.expanded)
        assertEquals("Late Night, Highway and Goa", 3, folder.playlistCount)
        assertEquals(1, (rows[1] as AddRow.Folder).depth)
        assertEquals(1, (rows[2] as AddRow.Item).depth)
        assertEquals(0, (rows[4] as AddRow.Item).depth)

        val deeper = model(expanded = setOf(1L, 2L)).rows()
        assertEquals(listOf("f1", "f2", "goa", "ln", "hw", "df", "mm"), keys(deeper))
        assertEquals(2, (deeper[2] as AddRow.Item).depth)
    }

    @Test
    fun aFoldersMosaicFillsFourCellsFromWhatItHolds() {
        val folder = model().rows()[0] as AddRow.Folder
        assertEquals(listOf("c-goa", "c-ln", "c-hw", "c-goa"), folder.covers)
    }

    @Test
    fun searchingShowsOneFlatListIncludingWhatsInFolders() {
        val m = model(query = "o")
        assertTrue(m.searching)
        assertEquals(listOf("df", "goa", "mm"), keys(m.rows()))
        assertTrue("no folder rows while searching", m.rows().all { it is AddRow.Item && it.depth == 0 })
        assertEquals("accents and case don't matter", listOf("goa"), keys(model(query = "GÔA").rows()))
        assertTrue(model(query = "zzz").rows().isEmpty())
    }

    @Test
    fun theRecentRowHidesWhileSearching() {
        assertTrue(model(query = "o", recent = listOf("mm")).recents().isEmpty())
    }

    @Test
    fun recentsPutTheLastUsedFirstThenTheLatestChanged() {
        val recent = model(recent = listOf("hw", "gone", "smart")).recents(limit = 4)
        assertEquals("unknown and read-only ids are skipped", listOf("hw", "ln", "mm", "df"), keys(recent))
    }

    @Test
    fun theTwoLastUsedPlaylistsLeadTheLooseOnes() {
        assertEquals(listOf("f1", "mm", "df"), keys(model(recent = listOf("mm", "ln")).rows()))
    }

    @Test
    fun aPlaylistHoldingTheSongIsTickedAndOffWhenDuplicatesAreOff() {
        val row = items(model(contained = mapOf("mm" to setOf("s1"))).rows())["mm"]!!
        assertEquals(Containment.All, row.containment)
        assertTrue(row.checked)
        assertFalse(row.enabled)
        assertFalse(row.selected)
        assertFalse(model(contained = mapOf("mm" to setOf("s1"))).canSelect("mm"))
    }

    @Test
    fun withDuplicatesAllowedItStaysPickable() {
        val m = model(contained = mapOf("mm" to setOf("s1")), allowDuplicates = true)
        val row = items(m.rows())["mm"]!!
        assertEquals(Containment.All, row.containment)
        assertTrue(row.enabled)
        assertFalse(row.checked)
        assertTrue(m.canSelect("mm"))
    }

    @Test
    fun aPlaylistHoldingSomeOfTheSongsSaysHowManyAndCanBePicked() {
        val m = model(songIds = listOf("s1", "s2", "s3"), contained = mapOf("mm" to setOf("s2", "x")), selected = setOf("mm"))
        val row = items(m.rows())["mm"]!!
        assertEquals(Containment.Some(1, 3), row.containment)
        assertTrue(row.enabled)
        assertTrue(row.selected)
        assertTrue(row.checked)
    }

    @Test
    fun containmentIsUnknownUntilTheServerAnswers() {
        assertEquals(Containment.Unknown, model().containment("mm"))
        assertEquals(Containment.None, model(contained = mapOf("mm" to emptySet())).containment("mm"))
    }

    @Test
    fun aNewPlaylistGoesOnTopTickedAndCountsAsEmpty() {
        val made = AddTarget("new0", "Rainy Day", null, 0, isNew = true)
        val m = model(created = listOf(made), selected = setOf("new0"))
        val rows = m.rows()
        assertEquals("new0", rows[0].key)
        val row = rows[0] as AddRow.Item
        assertTrue(row.selected)
        assertEquals(Containment.None, row.containment)
        assertEquals("first in the recent row too", "new0", m.recents()[0].key)
        assertEquals("and found by search", listOf("new0"), keys(model(created = listOf(made), query = "rainy").rows()))
    }

    @Test
    fun theSongsJustAddedAreFoundAtThePlaylistsEnd() {
        assertEquals(listOf(3, 4), AddToPlaylist.trailingIndexes(listOf("a", "b", "c", "s1", "s2"), listOf("s1", "s2")))
        assertEquals(listOf(0), AddToPlaylist.trailingIndexes(listOf("s1"), listOf("s1")))
    }

    @Test
    fun nothingIsTakenOutWhenTheEndNoLongerMatches() {
        assertTrue(AddToPlaylist.trailingIndexes(listOf("s1", "s2", "later"), listOf("s1", "s2")).isEmpty())
        assertTrue(AddToPlaylist.trailingIndexes(listOf("s2"), listOf("s1", "s2")).isEmpty())
        assertTrue(AddToPlaylist.trailingIndexes(listOf("a"), emptyList()).isEmpty())
    }
}
