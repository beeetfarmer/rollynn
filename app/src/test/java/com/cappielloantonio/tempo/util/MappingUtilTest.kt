package com.cappielloantonio.tempo.util

import android.net.Uri
import androidx.media3.common.HeartRating
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.cappielloantonio.tempo.model.Download
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.InternetRadioStation
import com.cappielloantonio.tempo.subsonic.models.PodcastEpisode
import com.cappielloantonio.tempo.testutil.AppTestEnv
import com.cappielloantonio.tempo.testutil.AppTestEnv.db
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Date

@RunWith(RobolectricTestRunner::class)
class MappingUtilTest {
    @Before
    fun setUp() = AppTestEnv.install()

    @After
    fun tearDown() = AppTestEnv.uninstall()

    private fun uri(item: MediaItem) = item.requestMetadata.mediaUri.toString()

    private fun extras(item: MediaItem) = item.mediaMetadata.extras!!

    @Test
    fun mapsASong() {
        val item = MappingUtil.mapMediaItem(
            Child(
                "s1", parentId = "dir", title = "Title", album = "Album", artist = "Artist", track = 3,
                year = 1999, genre = "Rock", coverArtId = "cover", size = 10, contentType = "audio/flac",
                suffix = "flac", duration = 200, bitrate = 900, samplingRate = 44100, bitDepth = 16,
                discNumber = 2, albumId = "al1", artistId = "ar1", playCount = 7, userRating = 4,
            ),
        )

        assertEquals("s1", item.mediaId)
        assertEquals("Title", item.mediaMetadata.title)
        assertEquals("Album", item.mediaMetadata.albumTitle)
        assertEquals("Artist", item.mediaMetadata.artist)
        assertEquals(3, item.mediaMetadata.trackNumber)
        assertEquals(2, item.mediaMetadata.discNumber)
        assertEquals(1999, item.mediaMetadata.releaseYear)
        assertEquals(true, item.mediaMetadata.isPlayable)
        assertEquals(false, item.mediaMetadata.isBrowsable)

        val extras = extras(item)
        assertEquals("s1", extras.getString("id"))
        assertEquals("dir", extras.getString("parentId"))
        assertEquals("Rock", extras.getString("genre"))
        assertEquals("cover", extras.getString("coverArtId"))
        assertEquals(10L, extras.getLong("size"))
        assertEquals("flac", extras.getString("suffix"))
        assertEquals(200, extras.getInt("duration"))
        assertEquals(900, extras.getInt("bitrate"))
        assertEquals(44100, extras.getInt("samplingRate"))
        assertEquals(16, extras.getInt("bitDepth"))
        assertEquals(7L, extras.getLong("playCount"))
        assertEquals(4, extras.getInt("userRating"))
        assertEquals("al1", extras.getString("albumId"))
        assertEquals("ar1", extras.getString("artistId"))
        assertEquals(Constants.MEDIA_TYPE_MUSIC, extras.getString("type"))
    }

    @Test
    fun missingNumbersBecomeZero() {
        val item = MappingUtil.mapMediaItem(Child("s1"))
        val extras = extras(item)

        assertEquals(0, item.mediaMetadata.trackNumber)
        assertNull("no year rather than 0", item.mediaMetadata.releaseYear)
        // No year at all, so the player shows none rather than "0".
        assertFalse(extras.containsKey("year"))
        for (key in listOf("track", "duration", "bitrate", "samplingRate", "bitDepth", "userRating", "discNumber")) {
            assertEquals(key, 0, extras.getInt(key, -1))
        }
        for (key in listOf("size", "playCount", "created", "starred", "bookmarkPosition")) {
            assertEquals(key, 0L, extras.getLong(key, -1))
        }
    }

    @Test
    fun aStarredSongGetsAHeart() {
        val starred = MappingUtil.mapMediaItem(Child("s1", starred = Date(5000)))
        val unstarred = MappingUtil.mapMediaItem(Child("s2"))

        assertTrue((starred.mediaMetadata.userRating as HeartRating).isHeart)
        assertEquals(5000L, extras(starred).getLong("starred"))
        assertFalse((unstarred.mediaMetadata.userRating as HeartRating).isHeart)
    }

    @Test
    fun artworkUsesTheContentProviderOnlyWithACover() {
        assertEquals("cover", MappingUtil.mapMediaItem(Child("s1", coverArtId = "cover")).mediaMetadata.artworkUri!!.lastPathSegment)
        assertNull(MappingUtil.mapMediaItem(Child("s2")).mediaMetadata.artworkUri)
    }

    @Test
    fun assetLinksAreBuiltOnlyForKnownValues() {
        val full = extras(MappingUtil.mapMediaItem(Child("s1", albumId = "a", artistId = "b", genre = "Rock", year = 1999)))
        for (key in listOf("assetLinkSong", "assetLinkAlbum", "assetLinkArtist", "assetLinkGenre", "assetLinkYear")) {
            assertNotNull(key, full.getString(key))
        }

        val sparse = extras(MappingUtil.mapMediaItem(Child("s2", year = 0)))
        assertNotNull(sparse.getString("assetLinkSong"))
        for (key in listOf("assetLinkAlbum", "assetLinkArtist", "assetLinkGenre", "assetLinkYear")) {
            assertNull(key, sparse.getString(key))
        }
    }

    @Test
    fun aSongStreamsWhenItIsNotDownloaded() {
        val item = MappingUtil.mapMediaItem(Child("s1"))

        assertTrue(uri(item), uri(item).startsWith("http://server/stream"))
        assertTrue(uri(item), uri(item).endsWith("&id=s1"))
        assertEquals(uri(item), extras(item).getString("uri"))
    }

    @Test
    fun aDownloadedSongPlaysTheLocalFile() {
        db.downloadDao().insert(Download("s1", downloadUri = "file:///music/s1.flac"))

        assertEquals("file:///music/s1.flac", uri(MappingUtil.mapMediaItem(Child("s1"))))
    }

    @Test
    fun aDownloadRecordWithoutAFileStillStreams() {
        db.downloadDao().insert(Download("s1", downloadUri = ""))

        assertTrue(uri(MappingUtil.mapMediaItem(Child("s1"))).startsWith("http://server/stream"))
    }

    @Test
    fun aListKeepsItsOrder() {
        val ids = MappingUtil.mapMediaItems(listOf(Child("b"), Child("a"), Child("c"))).map { it.mediaId }

        assertEquals(listOf("b", "a", "c"), ids)
    }

    @Test
    fun remappingALocalItemKeepsItsFile() {
        val old = MediaItem.Builder()
            .setMediaId("s1")
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse("file:///music/s1.flac")).build(),
            )
            .build()

        assertEquals("file:///music/s1.flac", uri(MappingUtil.mapMediaItem(old)))
    }

    @Test
    fun remappingAStreamReplacesTheOldBitrateAndFormat() {
        val old = MediaItem.Builder()
            .setMediaId("s1")
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    .setMediaUri(Uri.parse("http://server/stream?u=me&maxBitRate=128&format=mp3&id=s1"))
                    .build(),
            )
            .build()

        val remapped = uri(MappingUtil.mapMediaItem(old))

        assertFalse(remapped, remapped.contains("maxBitRate=128"))
        assertFalse(remapped, remapped.contains("format=mp3"))
        assertTrue(remapped, remapped.contains("id=s1"))
    }

    @Test
    fun remappingAnItemWithNoUriStaysEmpty() {
        assertNull(MappingUtil.mapMediaItem(MediaItem.Builder().setMediaId("s1").build()).requestMetadata.mediaUri)
    }

    @Test
    fun aDownloadRequestUsesTheDownloadUrl() {
        val item = MappingUtil.mapDownload(Child("s1", title = "Title", samplingRate = 48000))

        assertTrue(uri(item), uri(item).startsWith("http://server/download"))
        assertEquals("Title", item.mediaMetadata.title)
        assertEquals(48000, extras(item).getInt("samplingRate"))
        assertEquals(uri(item), item.localConfiguration!!.uri.toString())
    }

    @Test
    fun aDownloadRequestCanAskForTheTranscodedFile() {
        AppTestEnv.setPreference("audio_transcode_download", true)

        val item = MappingUtil.mapDownload(Child("s1"))

        assertTrue(uri(item), uri(item).startsWith("http://server/stream"))
    }

    @Test
    fun aDownloadListKeepsItsOrder() {
        assertEquals(listOf("b", "a"), MappingUtil.mapDownloads(listOf(Child("b"), Child("a"))).map { it.mediaId })
    }

    @Test
    fun mapsARadioStation() {
        val item = MappingUtil.mapInternetRadioStation(
            InternetRadioStation("r1", "Station", "http://radio/stream"),
        )

        assertEquals("r1", item.mediaId)
        assertEquals("Station", item.mediaMetadata.title)
        assertEquals(MediaMetadata.MEDIA_TYPE_RADIO_STATION, item.mediaMetadata.mediaType)
        assertEquals("http://radio/stream", uri(item))
        assertEquals(Constants.MEDIA_TYPE_RADIO, extras(item).getString("type"))
    }

    @Test
    fun mapsAPodcastEpisode() {
        val item = MappingUtil.mapMediaItem(
            PodcastEpisode(id = "e1", title = "Episode", artist = "Host", coverArtId = "cover", streamId = "st1", description = "About"),
        )

        assertEquals("e1", item.mediaId)
        assertEquals("Episode", item.mediaMetadata.title)
        assertEquals("cover", item.mediaMetadata.artworkUri!!.lastPathSegment)
        assertEquals("About", extras(item).getString("description"))
        assertEquals(Constants.MEDIA_TYPE_PODCAST, extras(item).getString("type"))
        assertTrue(uri(item), uri(item).endsWith("&id=st1"))
    }

    @Test
    fun aPodcastEpisodeWithoutCoverArtHasNoArtwork() {
        val item = MappingUtil.mapMediaItem(PodcastEpisode(id = "e1", streamId = "st1"))

        assertNull(item.mediaMetadata.artworkUri)
    }

    // A whole queue at once

    @Test
    fun aQueueUsesSavedFilesForDownloadedSongsAndStreamsTheRest() {
        db.downloadDao().insert(Download("s2", downloadUri = "file:///music/s2.flac"))
        db.downloadDao().insert(Download("s3", downloadUri = ""))

        val items = MappingUtil.mapMediaItems(listOf(Child("s1"), Child("s2"), Child("s3")))

        assertEquals(listOf("s1", "s2", "s3"), items.map { it.mediaId })
        assertTrue(uri(items[0]).startsWith("http://server/stream") && uri(items[0]).endsWith("&id=s1"))
        assertEquals("file:///music/s2.flac", uri(items[1]))
        assertTrue("an empty saved path still streams", uri(items[2]).endsWith("&id=s3"))
    }

    @Test
    fun everyStreamInAQueueSharesOneAddress() {
        val items = MappingUtil.mapMediaItems((1..5).map { Child("s$it") })
        val prefixes = items.map { uri(it).substringBefore("&id=") }.toSet()
        assertEquals(1, prefixes.size)
        assertEquals(MusicUtil.getStreamUriPrefix(0), prefixes.single() + "&id=")
    }

    @Test
    fun aQueueLongerThanOneLookupFindsEveryDownload() {
        val songs = (1..1200).map { Child("s$it") }
        listOf("s1", "s600", "s1200").forEach { db.downloadDao().insert(Download(it, downloadUri = "file:///music/$it.flac")) }

        val items = MappingUtil.mapMediaItems(songs)

        assertEquals(1200, items.size)
        assertEquals("file:///music/s1.flac", uri(items[0]))
        assertEquals("file:///music/s600.flac", uri(items[599]))
        assertEquals("file:///music/s1200.flac", uri(items[1199]))
        assertTrue(uri(items[1]).endsWith("&id=s2"))
    }

    @Test
    fun mappingOneSongGivesTheSameAsInAQueue() {
        db.downloadDao().insert(Download("s9", downloadUri = "file:///music/s9.flac"))
        assertEquals(uri(MappingUtil.mapMediaItems(listOf(Child("s9")))[0]), uri(MappingUtil.mapMediaItem(Child("s9"))))
        assertEquals(MusicUtil.getStreamUri("s1").toString(), uri(MappingUtil.mapMediaItem(Child("s1"))))
    }

    @Test
    fun anEmptyQueueMapsToNothing() {
        assertTrue(MappingUtil.mapMediaItems(emptyList()).isEmpty())
    }

    @Test
    fun theDownloadLookupSkipsUnsavedSongs() {
        db.downloadDao().insert(Download("a", downloadUri = "file:///a.mp3"))
        db.downloadDao().insert(Download("b", downloadUri = null))
        val uris = com.cappielloantonio.tempo.repository.DownloadRepository().getDownloadUris(listOf("a", "b", "c"))
        assertEquals(mapOf("a" to "file:///a.mp3"), uris)
    }

    @Test
    fun aTimeOffsetGoesBeforeTheId() {
        val uri = MusicUtil.getStreamUri("s1", 42).toString()
        assertTrue(uri.endsWith("&timeOffset=42&id=s1"))
    }

    // Filling in a play-log song's missing details from the server's copy

    /** What History and the other play log sections queue: a title, artist, album and cover only. */
    private fun fromThePlayLog() = MappingUtil.mapMediaItem(Child("s1").apply { title = "Neon Tides"; artist = "Mira Vale" }).mediaMetadata

    private fun fromTheServer(id: String = "s1") = Child(id).apply {
        title = "Neon Tides"; artist = "Mira Vale"; year = 2021; suffix = "flac"; bitrate = 1011
        samplingRate = 44100; bitDepth = 16; genre = "Pop"; track = 3; discNumber = 1; size = 31_000_000L; playCount = 12L
        contentType = "audio/flac"; path = "Mira Vale/Neon Tides.flac"
    }

    @Test
    fun aPlayLogSongGetsTheYearFormatAndBitrateFromTheServer() {
        val filled = MappingUtil.fillMissingDetails(fromThePlayLog(), fromTheServer())
        val extras = filled.extras!!

        assertEquals(2021, filled.releaseYear)
        assertEquals(2021, extras.getInt("year"))
        assertEquals("flac", extras.getString("suffix"))
        assertEquals(1011, extras.getInt("bitrate"))
        assertEquals(44100, extras.getInt("samplingRate"))
        assertEquals(16, extras.getInt("bitDepth"))
        assertEquals("Pop", extras.getString("genre"))
        assertEquals("Pop", filled.genre.toString())
        assertEquals(3, extras.getInt("track"))
        assertEquals(31_000_000L, extras.getLong("size"))
        assertEquals(12L, extras.getLong("playCount"))
        assertEquals("audio/flac", extras.getString("contentType"))
        assertEquals("Mira Vale/Neon Tides.flac", extras.getString("path"))
        assertEquals("Neon Tides", filled.title.toString())
    }

    @Test
    fun whatTheQueuedSongAlreadyHasIsKept() {
        val queued = MappingUtil.mapMediaItem(Child("s1").apply { year = 1999; suffix = "mp3"; bitrate = 320 }).mediaMetadata
        val filled = MappingUtil.fillMissingDetails(queued, fromTheServer())

        assertEquals(1999, filled.extras!!.getInt("year"))
        assertEquals("mp3", filled.extras!!.getString("suffix"))
        assertEquals(320, filled.extras!!.getInt("bitrate"))
        assertEquals("the gaps are still filled", 44100, filled.extras!!.getInt("samplingRate"))
    }

    @Test
    fun anotherSongsDetailsAreNeverUsed() {
        val queued = fromThePlayLog()
        assertTrue(MappingUtil.fillMissingDetails(queued, fromTheServer("s2")) === queued)
    }

    @Test
    fun nothingToAddGivesTheSameMetadataBack() {
        val full = MappingUtil.mapMediaItem(fromTheServer()).mediaMetadata
        assertTrue(MappingUtil.fillMissingDetails(full, fromTheServer()) === full)
    }

    @Test
    fun noServerCopyOrNoMetadataIsLeftAlone() {
        val queued = fromThePlayLog()
        assertTrue(MappingUtil.fillMissingDetails(queued, null) === queued)
        assertNull(MappingUtil.fillMissingDetails(null, fromTheServer()))
        val bare = MediaMetadata.Builder().setTitle("No extras").build()
        assertTrue(MappingUtil.fillMissingDetails(bare, fromTheServer()) === bare)
    }

    @Test
    fun theQueuedCopyIsNotChanged() {
        val queued = fromThePlayLog()
        MappingUtil.fillMissingDetails(queued, fromTheServer())
        assertFalse(queued.extras!!.containsKey("year"))
        assertNull(queued.extras!!.getString("suffix"))
    }
}
