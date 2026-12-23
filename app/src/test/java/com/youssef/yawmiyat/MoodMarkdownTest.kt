package com.youssef.yawmiyat

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** The emoji picked from the full picker survives a Markdown export and import. */
class MoodMarkdownTest {
    private val saved = Locale.getDefault()
    @After fun restore() { Locale.setDefault(saved); Fmt.is24 = false }

    @Test fun exportCarriesTheCustomEmoji() {
        Locale.setDefault(Locale.forLanguageTag("ar-MA-u-nu-latn"))
        Fmt.is24 = false
        val n = Note(title = "قهوة", mood = -1, moodCustom = "☕",
            blocks = mutableListOf(Block.Text("صباح الخير")))
        val md = Markdown.toMarkdown(n)
        assertTrue(md, md.contains("· ☕"))
        assertTrue(md, md.contains("صباح الخير"))
    }

    @Test fun importReadsItBack() {
        Locale.setDefault(Locale.forLanguageTag("ar-MA-u-nu-latn"))
        Fmt.is24 = false
        val n = Note()
        val ok = Markdown.applyMetaLine(n, "_السبت، 28 نوفمبر 2026 · 4:09 م_ · ☕ · 📍 البيت")
        assertTrue(ok)
        assertEquals("☕", n.moodCustom)
        assertEquals(-1, n.mood)
        assertTrue(n.hasLoc)
        assertEquals("البيت", n.locLabel)
    }

    @Test fun aPlaceNameWithASeparatorStaysAPlace() {
        Locale.setDefault(Locale.forLanguageTag("ar-MA-u-nu-latn"))
        Fmt.is24 = false
        val n = Note()
        Markdown.applyMetaLine(n, "_السبت، 28 نوفمبر 2026 · 4:09 م_ · 📍 مقهى · المدينة")
        assertEquals("", n.moodCustom)
        assertEquals("مقهى", n.locLabel)
    }

    @Test fun presetFaceStillImports() {
        Locale.setDefault(Locale.forLanguageTag("ar-MA-u-nu-latn"))
        Fmt.is24 = false
        val n = Note()
        Markdown.applyMetaLine(n, "_السبت، 28 نوفمبر 2026 · 4:09 م_ · 🙂")
        assertEquals(2, n.mood)
        assertEquals("", n.moodCustom)
    }
}
