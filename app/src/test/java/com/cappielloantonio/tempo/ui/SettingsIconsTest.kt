package com.cappielloantonio.tempo.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Settings shows its icons untinted, so a fixed black one disappears in dark mode. */
class SettingsIconsTest {
    @Test
    fun noSettingsIconIsHardCodedBlack() {
        val res = File("src/main/res")
        val icons = Regex("""icon="@drawable/([a-z_0-9]+)"""").findAll(File(res, "xml/global_preferences.xml").readText())
            .map { it.groupValues[1] }.toSet()
        val black = icons.filter { name ->
            val file = File(res, "drawable/$name.xml")
            file.exists() && file.readText().let {
                Regex("""fillColor="#(FF)?000000"""", RegexOption.IGNORE_CASE).containsMatchIn(it) && !it.contains("android:tint=")
            }
        }
        assertEquals(emptyList<String>(), black)
    }
}
