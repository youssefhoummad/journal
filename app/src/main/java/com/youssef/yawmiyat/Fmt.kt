package com.youssef.yawmiyat

import java.util.Calendar

object Fmt {
    private val monthsAr = arrayOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )
    private val monthsEn = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    /** The app language (set by LocaleX): English dates read "28 November", Arabic ones "28 نوفمبر". */
    val en: Boolean get() = java.util.Locale.getDefault().language == "en"
    private val months: Array<String> get() = if (en) monthsEn else monthsAr
    private val comma: String get() = if (en) "," else "،"

    @Volatile var is24 = false

    /** Time of day in the user's chosen format (12h with ص/م, or 24h). */
    fun time(cal: Calendar): String = if (is24) time24(cal) else time12(cal)

    fun timeOfMinutes(mins: Int): String {
        val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, mins / 60); set(Calendar.MINUTE, mins % 60) }
        return time(c)
    }

    private fun time12(cal: Calendar): String {
        var h = cal.get(Calendar.HOUR_OF_DAY)
        val suffix = if (en) (if (h < 12) "AM" else "PM") else if (h < 12) "ص" else "م"
        h %= 12; if (h == 0) h = 12
        return "%d:%02d %s".format(h, cal.get(Calendar.MINUTE), suffix)
    }

    private fun time24(cal: Calendar): String =
        "%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))

    /** Card date: today -> "9:12 م", yesterday -> "أمس 9:12 م", older -> "5 نوفمبر" */
    fun card(ts: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ts }
        val now = Calendar.getInstance()
        val sameDay = c.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            c.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        val y = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterday = c.get(Calendar.YEAR) == y.get(Calendar.YEAR) &&
            c.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR)
        return when {
            sameDay -> time(c)
            yesterday -> (if (en) "Yesterday " else "أمس ") + time(c)
            else -> "${c.get(Calendar.DAY_OF_MONTH)} ${months[c.get(Calendar.MONTH)]}"
        }
    }

    /** Editor meta date: "26 نوفمبر 4:09" */
    fun editor(ts: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ts }
        return "${c.get(Calendar.DAY_OF_MONTH)} ${months[c.get(Calendar.MONTH)]} ${time(c)}"
    }

    fun duration(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }

    private val weekdaysAr = arrayOf(
        "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"
    )
    private val weekdaysEn = arrayOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")

    /** Full weekday names, Sunday first (Calendar.DAY_OF_WEEK - 1). */
    fun weekdays(): Array<String> = if (en) weekdaysEn else weekdaysAr

    /** One-letter weekday headers, Sunday first. */
    fun weekdayLetters(): List<String> =
        if (en) listOf("S", "M", "T", "W", "T", "F", "S") else listOf("ح", "ن", "ث", "ر", "خ", "ج", "س")

    fun weekday(cal: Calendar): String = weekdays()[cal.get(Calendar.DAY_OF_WEEK) - 1]

    fun monthName(m: Int): String = months[m]

    /** Month number (0-11) from an Arabic or English month name, whatever language the app is in now. */
    fun monthIndex(name: String): Int {
        val a = monthsAr.indexOf(name)
        return if (a >= 0) a else monthsEn.indexOfFirst { it.equals(name, ignoreCase = true) }
    }

    /** Journal date: "السبت، 28 نوفمبر 2026 · 4:09 م" */
    fun entryFull(ts: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ts }
        return "${weekday(c)}$comma ${c.get(Calendar.DAY_OF_MONTH)} ${months[c.get(Calendar.MONTH)]} ${c.get(Calendar.YEAR)} · ${time(c)}"
    }

    /** Home header date: "السبت، 28 نوفمبر" */
    fun dayHeader(ts: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ts }
        return "${weekday(c)}$comma ${c.get(Calendar.DAY_OF_MONTH)} ${months[c.get(Calendar.MONTH)]}"
    }

    /** Calendar month title: "نوفمبر 2026" */
    fun monthYear(cal: Calendar): String =
        "${months[cal.get(Calendar.MONTH)]} ${cal.get(Calendar.YEAR)}"

    /** Selected-day label: "28 نوفمبر" */
    fun dayMonth(ts: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ts }
        return "${c.get(Calendar.DAY_OF_MONTH)} ${months[c.get(Calendar.MONTH)]}"
    }

    /** Greeting by time of day. */
    fun greetingRes(hour: Int): Int =
        when (hour) {
            in 5..11 -> R.string.greet_morning
            in 12..16 -> R.string.greet_afternoon
            in 17..20 -> R.string.greet_evening
            else -> R.string.greet_night
        }
}
