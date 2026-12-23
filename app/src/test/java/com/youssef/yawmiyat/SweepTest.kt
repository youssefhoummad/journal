package com.youssef.yawmiyat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * The custom-emoji mood (the full picker beside the title) is content, and the
 * daily reminder fires on the chosen days at the chosen local hour even across a
 * clock change.
 */
class SweepTest {

    private val casablanca: TimeZone = TimeZone.getTimeZone("Africa/Casablanca")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Calendar =
        Calendar.getInstance(casablanca).apply {
            set(y, m, d, h, min, 0)
            set(Calendar.MILLISECOND, 0)
        }

    private fun fire(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Calendar =
        Calendar.getInstance(casablanca).apply {
            timeInMillis = ReminderScheduler.nextFire(at(y, m, d, h, min), 21 * 60, 0x7F)
        }

    // ---- an entry is not empty when the only thing in it is an emoji ----

    @Test fun customMoodAloneIsContent() {
        assertFalse(Note(moodCustom = "☕").isEmpty())
    }

    @Test fun presetMoodAloneIsContent() {
        assertFalse(Note(mood = 2).isEmpty())
    }

    @Test fun nothingAtAllIsEmpty() {
        assertTrue(Note().isEmpty())
        assertTrue(Note(blocks = mutableListOf(Block.Text("  "))).isEmpty())
    }

    // ---- layout direction of one run of text ----

    @Test fun directionFollowsFirstStrongCharacter() {
        assertEquals(TextDir.LTR, TextDir.firstStrong("Morning walk"))
        assertEquals(TextDir.RTL, TextDir.firstStrong("نزهة الصباح"))
        assertNull(TextDir.firstStrong(""))
        assertNull(TextDir.firstStrong("1234"))
    }

    @Test fun emptyRunFollowsTheAppDirection() {
        assertEquals(TextDir.RTL, TextDir.of("", TextDir.RTL))
        assertEquals(TextDir.LTR, TextDir.of("", TextDir.LTR))
        assertEquals(TextDir.LTR, TextDir.of("abc", TextDir.RTL))
    }

    // ---- daily reminder ----

    @Test fun firesTodayWhenTheTimeIsStillAhead() {
        val t = fire(2026, Calendar.MARCH, 1, 20, 0)
        assertEquals(1, t.get(Calendar.DAY_OF_MONTH))
        assertEquals(21, t.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, t.get(Calendar.MINUTE))
    }

    @Test fun rollsToTomorrowWhenTheTimeHasPassed() {
        val t = fire(2026, Calendar.MARCH, 1, 22, 0)
        assertEquals(2, t.get(Calendar.DAY_OF_MONTH))
        assertEquals(21, t.get(Calendar.HOUR_OF_DAY))
    }

    @Test fun skipsDaysThatAreNotChosen() {
        // 1 March 2026 is a Sunday; only Monday is allowed
        val monday = 1 shl (Calendar.MONDAY - 1)
        val now = at(2026, Calendar.MARCH, 1, 9, 0)
        val t = Calendar.getInstance(casablanca).apply {
            timeInMillis = ReminderScheduler.nextFire(now, 21 * 60, monday)
        }
        assertEquals(Calendar.MONDAY, t.get(Calendar.DAY_OF_WEEK))
        assertEquals(2, t.get(Calendar.DAY_OF_MONTH))
        assertEquals(21, t.get(Calendar.HOUR_OF_DAY))
    }

    @Test fun keepsTheLocalHourAcrossAClockChange() {
        // Morocco moves between UTC+1 and UTC+0 around these dates: the reminder
        // must still land at 21:00 local, not an hour off
        for (d in 13..17) {
            val t = fire(2026, Calendar.FEBRUARY, d, 9, 0)
            assertEquals(21, t.get(Calendar.HOUR_OF_DAY))
        }
        for (d in 20..24) {
            val t = fire(2026, Calendar.MARCH, d, 9, 0)
            assertEquals(21, t.get(Calendar.HOUR_OF_DAY))
        }
    }

    @Test fun anEmptyDayMaskMeansEveryDay() {
        val t = Calendar.getInstance(casablanca).apply {
            timeInMillis = ReminderScheduler.nextFire(at(2026, Calendar.MARCH, 1, 22, 0), 21 * 60, 0)
        }
        assertEquals(2, t.get(Calendar.DAY_OF_MONTH))
    }
}
