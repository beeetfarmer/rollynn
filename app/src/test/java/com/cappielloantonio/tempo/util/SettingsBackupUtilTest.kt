package com.cappielloantonio.tempo.util

import android.content.SharedPreferences
import android.net.Uri
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.BuildConfig
import com.cappielloantonio.tempo.repository.ScrobbleCountRepository
import com.cappielloantonio.tempo.testutil.AppTestEnv
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
class SettingsBackupUtilTest {
    private val context get() = App.getContext()
    private val preferences: SharedPreferences get() = App.getInstance().preferences
    private val uri = Uri.parse("content://test/backup.json")

    private val secretKeys = listOf(
        "password", "token", "salt", "last_fm_api_key", "translation_api_key", "popinn_password",
        "audiomuse_api_token", "password_server1",
    )
    private val sessionKeys = listOf("server", "user", "server_id", "low_security", "in_use_server_address")

    // Backups also carry pinned playlists and folders, which an in-memory database holds here.
    @Before
    fun setUp() = AppTestEnv.installDatabase()

    @After
    fun tearDown() = AppTestEnv.uninstallDatabase()

    private fun export(password: CharArray? = null): JSONObject {
        val output = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(uri, output)
        assertTrue(SettingsBackupUtil.export(context, uri, password) >= 0)
        return JSONObject(output.toString(Charsets.UTF_8.name()))
    }

    private fun restore(content: String, password: CharArray? = null): Int {
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(content.toByteArray()))
        return SettingsBackupUtil.restore(context, uri, password)
    }

    private fun backupOf(vararg settings: Pair<String, String>) =
        settings.joinToString(",", """{"format":1,"settings":{""", "}}") { (key, encoded) -> """"$key":$encoded""" }

    private fun string(value: String) = """{"type":"string","value":"$value"}"""

    @Test
    fun everyTypeSurvivesARoundTrip() {
        preferences.edit()
            .putString("a_string", "Ünï \"quoted\"\nsecond line")
            .putBoolean("a_boolean", true)
            .putInt("an_int", Int.MIN_VALUE)
            .putLong("a_long", Long.MAX_VALUE)
            .putFloat("a_float", 0.1f)
            .putStringSet("a_set", setOf("x", "y"))
            .commit()
        val backup = export().toString()

        preferences.edit().clear().commit()

        assertEquals(6, restore(backup))
        assertEquals("Ünï \"quoted\"\nsecond line", preferences.getString("a_string", null))
        assertEquals(true, preferences.getBoolean("a_boolean", false))
        assertEquals(Int.MIN_VALUE, preferences.getInt("an_int", 0))
        assertEquals(Long.MAX_VALUE, preferences.getLong("a_long", 0))
        assertEquals(0.1f, preferences.getFloat("a_float", 0f))
        assertEquals(setOf("x", "y"), preferences.getStringSet("a_set", null))
    }

    @Test
    fun exportReportsHowManySettingsItWrote() {
        preferences.edit().putString("a", "1").putString("b", "2").putString("password", "x").commit()
        shadowOf(context.contentResolver).registerOutputStream(uri, ByteArrayOutputStream())

        assertEquals(2, SettingsBackupUtil.export(context, uri, null))
    }

    @Test
    fun aBackupNamesWhatMadeIt() {
        val backup = export()

        assertEquals(1, backup.getInt("format"))
        assertEquals(context.packageName, backup.getString("package"))
        assertEquals(BuildConfig.VERSION_NAME, backup.getString("versionName"))
    }

    @Test
    fun secretsAreNeverExported() {
        val editor = preferences.edit()
        secretKeys.forEach { editor.putString(it, "sensitive") }
        editor.putString("theme", "dark").commit()

        val settings = export().getJSONObject("settings")

        secretKeys.forEach { assertFalse(it, settings.has(it)) }
        assertTrue(settings.has("theme"))
    }

    @Test
    fun theKoitoApiKeyIsNeverExported() {
        preferences.edit().putString("koito_api_key", "sensitive").commit()

        assertFalse(export().getJSONObject("settings").has("koito_api_key"))
    }

    @Test
    fun theKoitoApiKeyIsNeverRestored() {
        assertEquals(0, restore(backupOf("koito_api_key" to string("sensitive"))))
        assertNull(preferences.getString("koito_api_key", null))
    }

    @Test
    fun theLoginIsNeverExported() {
        val editor = preferences.edit()
        sessionKeys.forEach { editor.putString(it, "session") }
        editor.commit()

        val settings = export().getJSONObject("settings")

        sessionKeys.forEach { assertFalse(it, settings.has(it)) }
    }

    @Test
    fun restoreCannotReplaceTheLoginOrSecrets() {
        preferences.edit().putString("server", "mine").commit()

        val restored = restore(
            backupOf(
                "server" to string("theirs"),
                "password" to string("theirs"),
                "password_server1" to string("theirs"),
                "theme" to string("dark"),
            ),
        )

        assertEquals(1, restored)
        assertEquals("mine", preferences.getString("server", null))
        assertNull(preferences.getString("password", null))
        assertNull(preferences.getString("password_server1", null))
        assertEquals("dark", preferences.getString("theme", null))
    }

    @Test
    fun restoreResetsSettingsTheBackupDoesNotMention() {
        preferences.edit().putString("changed_since_backup", "value").commit()

        restore(backupOf("theme" to string("dark")))

        assertFalse(preferences.contains("changed_since_backup"))
        assertEquals("dark", preferences.getString("theme", null))
    }

    @Test
    fun aSettingAtItsDefaultWhenBackedUpReturnsToIt() {
        val backup = export().toString()
        preferences.edit().putString("theme", "dark").commit()

        restore(backup)

        assertFalse(preferences.contains("theme"))
    }

    @Test
    fun resettingLeavesTheLoginAndSecretsAlone() {
        val editor = preferences.edit()
        (sessionKeys + secretKeys).forEach { editor.putString(it, "kept") }
        editor.commit()

        restore(backupOf("theme" to string("dark")))

        (sessionKeys + secretKeys).forEach { assertEquals(it, "kept", preferences.getString(it, null)) }
    }

    @Test
    fun restoreSkipsUnknownTypesAndMalformedEntries() {
        val restored = restore(
            backupOf(
                "unknown" to """{"type":"double","value":1}""",
                "no_type" to """{"value":"x"}""",
                "not_an_object" to "5",
                "set_without_array" to """{"type":"stringSet","value":"x"}""",
                "good" to string("value"),
            ),
        )

        assertEquals(1, restored)
        assertEquals(setOf("good"), preferences.all.keys)
    }

    @Test
    fun aBackupWithoutAFormatIsAccepted() {
        assertEquals(1, restore("""{"settings":{"theme":${string("dark")}}}"""))
    }

    @Test
    fun aNewerFormatIsRefusedAndChangesNothing() {
        assertEquals(-1, restore("""{"format":2,"settings":{"theme":${string("dark")}}}"""))
        assertTrue(preferences.all.isEmpty())
    }

    @Test
    fun aFileThatIsNotABackupIsRefused() {
        assertEquals(-1, restore("not json"))
        assertEquals(-1, restore(""))
        assertEquals(-1, restore("""{"format":1}"""))
        assertEquals(-1, restore("""{"format":1,"settings":"nope"}"""))
    }

    @Test
    fun aFileThatIsNotABackupChangesNothing() {
        preferences.edit().putString("theme", "light").commit()

        restore("""{"format":1}""")

        assertEquals("light", preferences.getString("theme", null))
    }

    @Test
    fun aTruncatedBackupChangesNothing() {
        preferences.edit().putString("theme", "light").commit()

        assertEquals(-1, restore("""{"format":1,"settings":{"theme":${string("dark")},"other":"""))
        assertEquals("light", preferences.getString("theme", null))
    }

    @Test
    fun anUnreadableFileIsRefused() {
        shadowOf(context.contentResolver).registerInputStream(uri, object : InputStream() {
            override fun read(): Int = throw IOException("gone")
        })

        assertEquals(-1, SettingsBackupUtil.restore(context, uri, null))
    }

    @Test
    fun theScrobbleSourceAndListenBrainzUserSurviveARoundTrip() {
        preferences.edit()
            .putString(Constants.SCROBBLE_SOURCE, Constants.SCROBBLE_SOURCE_LISTENBRAINZ)
            .putString(Constants.LISTENBRAINZ_USER, "listener")
            .commit()
        val backup = export().toString()
        preferences.edit().clear().commit()

        assertEquals(2, restore(backup))
        assertEquals(Constants.SCROBBLE_SOURCE_LISTENBRAINZ, Preferences.getScrobbleSource())
        assertEquals("listener", Preferences.getListenBrainzUser())
    }

    @Test
    fun pinnedRadioStationsSurviveARoundTripForEachServer() {
        Preferences.setServerId("one")
        Preferences.setRadioStationPinned("a", true)
        Preferences.setRadioStationPinned("b", true)
        Preferences.setServerId("two")
        Preferences.setRadioStationPinned("c", true)
        val backup = export().toString()

        preferences.edit().clear().commit()
        restore(backup)

        Preferences.setServerId("one")
        assertEquals(setOf("a", "b"), Preferences.getPinnedRadioStations())
        Preferences.setServerId("two")
        assertEquals(setOf("c"), Preferences.getPinnedRadioStations())
    }

    @Test
    fun aBackupFromBeforeListenBrainzGoesBackToLastFm() {
        preferences.edit()
            .putString(Constants.SCROBBLE_SOURCE, Constants.SCROBBLE_SOURCE_LISTENBRAINZ)
            .putString(Constants.LISTENBRAINZ_USER, "listener")
            .commit()

        restore(backupOf("last_fm_user" to string("me")))

        assertEquals(Constants.SCROBBLE_SOURCE_LASTFM, Preferences.getScrobbleSource())
        assertNull(Preferences.getListenBrainzUser())
        assertEquals("me", Preferences.getLastFmUser())
    }

    @Test
    fun theSeenNotesVersionIsNotExported() {
        Preferences.setWhatsNewSeenVersion("v1.0.0")

        assertFalse(export().getJSONObject("settings").has(Constants.WHATS_NEW_SEEN_VERSION))
    }

    @Test
    fun anOlderSeenNotesVersionIsNotRestored() {
        Preferences.setWhatsNewSeenVersion("v2.0.0")

        assertEquals(0, restore(backupOf(Constants.WHATS_NEW_SEEN_VERSION to """{"type":"string","value":"v1.0.0"}""")))
        assertEquals("v2.0.0", Preferences.getWhatsNewSeenVersion())
    }

    @Test
    fun aRefusedLastFmKeyIsNotExported() {
        Preferences.setLastFmRejectedAt(1234)

        assertFalse(export().getJSONObject("settings").has(Constants.LAST_FM_REJECTED_AT))
    }

    @Test
    fun aRefusalInTheFileIsNotRestored() {
        assertEquals(0, restore(backupOf(Constants.LAST_FM_REJECTED_AT to """{"type":"long","value":1234}""")))
        assertEquals(0L, Preferences.getLastFmRejectedAt())
    }

    @Test
    fun restoringLeavesThisPhonesRefusalAlone() {
        Preferences.setLastFmRejectedAt(1234)

        restore(backupOf("theme" to string("dark")))

        assertEquals(1234L, Preferences.getLastFmRejectedAt())
    }

    @Test
    fun theFallbackToListenBrainzSurvivesARestore() {
        // A working account, so the refusal is the only reason to fall back.
        Preferences.setLastFmUser("me")
        Preferences.setLastFmApiKey("key")
        preferences.edit().putString(Constants.LISTENBRAINZ_USER, "listener").commit()
        val backup = export().toString()
        Preferences.setLastFmRejectedAt(1234)

        restore(backup)

        assertTrue(ScrobbleCountRepository.isFallingBack(Preferences.getScrobbleSource()))
    }

    @Test
    fun theSuggestedFileNameIsDated() {
        assertTrue(Regex("rollynn-settings-\\d{4}-\\d{2}-\\d{2}\\.json").matches(SettingsBackupUtil.suggestedFileName()))
    }
}
