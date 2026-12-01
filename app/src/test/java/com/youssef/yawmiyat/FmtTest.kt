package com.youssef.yawmiyat

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale

/** Date text follows the app language: English reads "Saturday, 28 November", Arabic keeps its names. */
class FmtTest {
    private val saved = Locale.getDefault()
    @After fun restore() { Locale.setDefault(saved); Fmt.is24 = false }

    private fun day(): Calendar = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 28, 16, 9, 0) }

    @Test fun englishDates() {
        Locale.setDefault(Locale("en")); Fmt.is24 = false
        val ts = day().timeInMillis
        assertEquals("Saturday, 28 November", Fmt.dayHeader(ts))
        assertEquals("Saturday, 28 November 2026 · 4:09 PM", Fmt.entryFull(ts))
        assertEquals("November 2026", Fmt.monthYear(day()))
        assertEquals("28 November", Fmt.dayMonth(ts))
        assertEquals(listOf("S", "M", "T", "W", "T", "F", "S"), Fmt.weekdayLetters())
        assertEquals("Sunday", Fmt.weekdays()[0])
    }

    @Test fun english24h() {
        Locale.setDefault(Locale("en")); Fmt.is24 = true
        assertEquals("16:09", Fmt.time(day()))
    }

    @Test fun arabicDatesUnchanged() {
        Locale.setDefault(Locale.forLanguageTag("ar-MA-u-nu-latn")); Fmt.is24 = false
        val ts = day().timeInMillis
        assertEquals("السبت، 28 نوفمبر", Fmt.dayHeader(ts))
        assertEquals("السبت، 28 نوفمبر 2026 · 4:09 م", Fmt.entryFull(ts))
        assertEquals("نوفمبر 2026", Fmt.monthYear(day()))
        assertEquals("ح", Fmt.weekdayLetters()[0])
        assertEquals("الأحد", Fmt.weekdays()[0])
    }

    @Test fun westernDigitsOnly() {
        for (tag in listOf("en", "ar-MA-u-nu-latn")) {
            Locale.setDefault(Locale.forLanguageTag(tag))
            val s = Fmt.entryFull(day().timeInMillis) + Fmt.card(day().timeInMillis) + Fmt.duration(65000)
            assertTrue(tag, s.none { it in '\u0660'..'\u0669' })
        }
    }

    @Test fun monthIndexAcceptsBothLanguages() {
        assertEquals(10, Fmt.monthIndex("نوفمبر"))
        assertEquals(10, Fmt.monthIndex("November"))
        assertEquals(10, Fmt.monthIndex("november"))
        assertEquals(-1, Fmt.monthIndex("Smarch"))
    }
}
