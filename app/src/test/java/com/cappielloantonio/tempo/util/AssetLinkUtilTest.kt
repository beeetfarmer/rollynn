package com.cappielloantonio.tempo.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AssetLinkUtilTest {
    private fun parse(link: String?) = AssetLinkUtil.parseLinkString(link)!!

    @Test
    fun anAlbumLinkNamesItsSong() {
        val link = AssetLinkUtil.buildAlbumLink("al1", "s1")
        assertEquals("tempo://asset/album/al1?song=s1", link)
        assertEquals("al1" to "s1", parse(link).let { it.id to it.songId })
    }

    @Test
    fun idsWithSpecialCharactersComeBackUnchanged() {
        val link = AssetLinkUtil.buildAlbumLink("a/b?c#d", "s 1&song=2+3%")
        assertEquals("a/b?c#d" to "s 1&song=2+3%", parse(link).let { it.id to it.songId })
    }

    @Test
    fun anAlbumLinkWithoutASongIsPlain() {
        for (song in listOf(null, "")) assertEquals("tempo://asset/album/al1", AssetLinkUtil.buildAlbumLink("al1", song))
        assertNull(parse("tempo://asset/album/al1").songId)
    }

    @Test
    fun thereIsNoAlbumLinkWithoutAnAlbum() {
        for (album in listOf(null, "")) assertNull(AssetLinkUtil.buildAlbumLink(album, "s1"))
    }

    @Test
    fun onlyAlbumLinksTakeASong() {
        assertNull(parse("tempo://asset/artist/ar1?song=s1").songId)
    }
}
