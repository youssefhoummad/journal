package com.youssef.yawmiyat

import android.graphics.Paint
import java.util.Locale

/** Mood emoji. [all] is the complete emoji set the device can draw. */
object Moods {
    val EMOJIS = listOf("😞", "😐", "🙂", "😄")
    const val PLACEHOLDER = "😌"

    private var cache: List<String>? = null

    private val BMP = intArrayOf(
        0x203C,0x2049,0x2122,0x2139,0x2194,0x2195,0x2196,0x2197,0x2198,0x2199,0x21A9,0x21AA,0x231A,0x231B,
        0x2328,0x23CF,0x23E9,0x23EA,0x23EB,0x23EC,0x23ED,0x23EE,0x23EF,0x23F0,0x23F1,0x23F2,0x23F3,0x23F8,
        0x23F9,0x23FA,0x24C2,0x25AA,0x25AB,0x25B6,0x25C0,0x25FB,0x25FC,0x25FD,0x25FE,
        0x2600,0x2601,0x2602,0x2603,0x2604,0x260E,0x2611,0x2614,0x2615,0x2618,0x261D,0x2620,0x2622,0x2623,
        0x2626,0x262A,0x262E,0x262F,0x2638,0x2639,0x263A,0x2640,0x2642,0x2648,0x2649,0x264A,0x264B,0x264C,
        0x264D,0x264E,0x264F,0x2650,0x2651,0x2652,0x2653,0x265F,0x2660,0x2663,0x2665,0x2666,0x2668,0x267B,
        0x267E,0x267F,0x2692,0x2693,0x2694,0x2695,0x2696,0x2697,0x2699,0x269B,0x269C,0x26A0,0x26A1,0x26A7,
        0x26AA,0x26AB,0x26B0,0x26B1,0x26BD,0x26BE,0x26C4,0x26C5,0x26C8,0x26CE,0x26CF,0x26D1,0x26D3,0x26D4,
        0x26E9,0x26EA,0x26F0,0x26F1,0x26F2,0x26F3,0x26F4,0x26F5,0x26F7,0x26F8,0x26F9,0x26FA,0x26FD,
        0x2702,0x2705,0x2708,0x2709,0x270A,0x270B,0x270C,0x270D,0x270F,0x2712,0x2714,0x2716,0x271D,0x2721,
        0x2728,0x2733,0x2734,0x2744,0x2747,0x274C,0x274E,0x2753,0x2754,0x2755,0x2757,0x2763,0x2764,
        0x2795,0x2796,0x2797,0x27A1,0x27B0,0x27BF,0x2934,0x2935,0x2B05,0x2B06,0x2B07,0x2B1B,0x2B1C,0x2B50,
        0x2B55,0x3030,0x303D,0x3297,0x3299
    )

    private val RANGES = listOf(
        0x1F600..0x1F64F, 0x1F910..0x1F9FF, 0x1FA70..0x1FAFF, 0x1F440..0x1F4FF,
        0x1F300..0x1F43F, 0x1F500..0x1F5FF, 0x1F680..0x1F6FF, 0x1F004..0x1F004, 0x1F0CF..0x1F0CF,
        0x1F170..0x1F251, 0x1F7E0..0x1F7EB, 0x1F90C..0x1F90F
    )

    /** Every single-codepoint emoji, then every country flag, that the device font can draw. */
    fun all(): List<String> {
        cache?.let { return it }
        val paint = Paint()
        val out = LinkedHashSet<String>()
        fun tryAdd(s: String) { if (paint.hasGlyph(s)) out.add(s) }
        for (r in RANGES) for (cp in r) {
            if (cp in 0x1F3FB..0x1F3FF || cp in 0x1F1E6..0x1F1FF) continue
            tryAdd(String(Character.toChars(cp)))
        }
        for (cp in BMP) tryAdd(String(Character.toChars(cp)) + "\uFE0F")
        for (cc in Locale.getISOCountries()) {
            val s = StringBuilder()
            for (ch in cc) s.appendCodePoint(0x1F1E6 + (ch - 'A'))
            tryAdd(s.toString())
        }
        val list = out.toList()
        cache = list
        return list
    }

    /** Emojis used by [notes], most used first; then every other emoji. */
    fun orderedByUse(notes: List<Note>): List<String> {
        val counts = HashMap<String, Int>()
        for (n in notes) { val e = display(n); if (e.isNotEmpty()) counts[e] = (counts[e] ?: 0) + 1 }
        val all = all()
        val used = counts.entries.filter { it.key in all }.sortedByDescending { it.value }.map { it.key }
        val usedSet = used.toSet()
        return used + all.filter { it !in usedSet }
    }

    private val AR = mapOf(
        "😀" to "ابتسامة سعيد فرح مبتسم", "😃" to "سعيد فرح ضحك", "😄" to "سعيد فرح ضحك ابتسامة", "😁" to "ضحك ابتسامة اسنان",
        "😆" to "ضحك", "😅" to "ضحك عرق ارتياح", "😂" to "ضحك دموع قهقهة", "🤣" to "ضحك قهقهة", "🙂" to "ابتسامة هادئ",
        "😊" to "ابتسامة خجل سعيد", "😇" to "ملاك بريء", "🥰" to "حب عشق قلوب", "😍" to "حب عشق اعجاب", "😘" to "قبلة حب",
        "😋" to "لذيذ طعام", "😜" to "غمزة مرح", "🤪" to "مجنون مرح", "😎" to "رائع نظارة شمسية", "🤩" to "انبهار نجوم",
        "🥳" to "حفلة احتفال", "😏" to "غرور ابتسامة ماكرة", "😐" to "محايد عادي", "😑" to "ملل", "😶" to "صامت",
        "😴" to "نوم نعاس", "😪" to "نعاس تعب", "😌" to "راحة ارتياح هدوء", "😔" to "حزين كئيب", "😞" to "حزين خيبة",
        "😢" to "بكاء حزين دموع", "😭" to "بكاء حزين دموع", "😤" to "غضب غيظ", "😠" to "غضب غاضب", "😡" to "غضب غاضب",
        "🤯" to "صدمة انفجار", "😱" to "خوف صراخ", "😨" to "خوف قلق", "😰" to "قلق توتر", "😳" to "خجل احراج",
        "🤔" to "تفكير تفكر", "🤗" to "عناق", "🙄" to "ملل تذمر", "😬" to "توتر احراج", "😷" to "مريض كمامة",
        "🤒" to "مريض حرارة", "🤕" to "اصابة جرح", "🤢" to "غثيان", "🥱" to "تثاؤب نعاس", "😇" to "ملاك",
        "❤" to "حب قلب احمر", "💔" to "قلب مكسور حزن", "💖" to "قلب حب", "💙" to "قلب ازرق", "💚" to "قلب اخضر",
        "👍" to "اعجاب موافق جيد", "👎" to "رفض سيء", "👏" to "تصفيق", "🙏" to "دعاء شكر رجاء", "💪" to "قوة عضلات",
        "🔥" to "نار حماس", "✨" to "لمعان سحر نجوم", "⭐" to "نجمة", "🌟" to "نجمة", "🎉" to "احتفال حفلة مبروك",
        "🎂" to "كعكة عيد ميلاد", "🎁" to "هدية", "☀" to "شمس مشمس", "🌙" to "قمر ليل", "🌧" to "مطر", "⛈" to "عاصفة رعد",
        "❄" to "ثلج برد", "🌈" to "قوس قزح", "🌊" to "موج بحر", "🌹" to "وردة", "🌸" to "زهرة", "🌳" to "شجرة",
        "☕" to "قهوة شاي", "🍵" to "شاي", "🍕" to "بيتزا", "🍔" to "برغر", "🍎" to "تفاحة", "🍰" to "حلوى كعكة",
        "🏠" to "بيت منزل", "🚗" to "سيارة", "✈" to "طائرة سفر", "🚆" to "قطار", "🏖" to "شاطئ", "⛰" to "جبل",
        "📚" to "كتب قراءة", "📖" to "كتاب", "✏" to "قلم كتابة", "💼" to "عمل حقيبة", "💻" to "حاسوب", "📱" to "هاتف",
        "🎵" to "موسيقى", "🎧" to "سماعات موسيقى", "⚽" to "كرة قدم رياضة", "🏃" to "جري رياضة", "🕌" to "مسجد",
        "🤲" to "دعاء", "📍" to "موقع مكان", "💤" to "نوم", "🥶" to "برد", "🥵" to "حر", "🐱" to "قط", "🐶" to "كلب"
    )

    private class Doc(val nameTokens: List<String>, val kwTokens: List<String>)

    @Volatile private var docs: Map<String, Doc>? = null

    private val TONES = 0x1F3FB..0x1F3FF

    /** Search form: lowercase, no diacritics/tatweel, alef/hamza/ya/ta-marbuta folded, Western digits. */
    fun norm(x: String): String {
        val sb = StringBuilder(x.length)
        for (ch in x.lowercase()) {
            when {
                ch in '\u0610'..'\u061A' || ch in '\u064B'..'\u065F' || ch == '\u0670' || ch == '\u0640' -> {}
                ch == 'أ' || ch == 'إ' || ch == 'آ' || ch == 'ٱ' -> sb.append('ا')
                ch == 'ة' -> sb.append('ه')
                ch == 'ى' -> sb.append('ي')
                ch == 'ئ' -> sb.append('ي')
                ch == 'ؤ' -> sb.append('و')
                ch == 'ء' -> {}
                ch in '\u0660'..'\u0669' -> sb.append('0' + (ch - '\u0660'))
                ch in '\u06F0'..'\u06F9' -> sb.append('0' + (ch - '\u06F0'))
                ch.isLetterOrDigit() -> sb.append(ch)
                else -> sb.append(' ')
            }
        }
        return sb.toString()
    }

    private fun tokens(x: String): List<String> =
        norm(x).split(' ').filter { it.isNotEmpty() }.map { stripAl(it) }.distinct()

    /** Drop the definite article "ال" so "الشمس" matches "شمس". */
    private fun stripAl(t: String) = if (t.length > 3 && t.startsWith("ال")) t.substring(2) else t

    /** Emoji identity for matching: no variation selector, no skin tone. */
    private fun ekey(e: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < e.length) {
            val cp = e.codePointAt(i); i += Character.charCount(cp)
            if (cp == 0xFE0F || cp in TONES) continue
            sb.appendCodePoint(cp)
        }
        return sb.toString()
    }

    private fun loadDocs(ctx: android.content.Context): Map<String, Doc> {
        docs?.let { return it }
        val m = HashMap<String, Doc>(4096)
        try {
            ctx.applicationContext.assets.open("emoji_search.tsv").bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (ln in lines) {
                    val f = ln.split('\t')
                    if (f.size < 5) continue
                    val names = tokens(f[1] + " " + f[3])
                    val kws = tokens(f[2].replace('|', ' ') + " " + f[4].replace('|', ' '))
                    m[f[0]] = Doc(names, kws)
                }
            }
        } catch (_: Throwable) {}
        // the app's own extra Arabic synonyms
        for ((e, w) in AR) {
            val k = ekey(e)
            val extra = tokens(w)
            val old = m[k]
            m[k] = if (old == null) Doc(emptyList(), extra) else Doc(old.nameTokens, (old.kwTokens + extra).distinct())
        }
        docs = m
        return m
    }

    /** Preload the search data off the main thread. */
    fun warm(ctx: android.content.Context) { loadDocs(ctx) }

    private fun isEmojiCp(cp: Int) = cp >= 0x2190 && !Character.isLetterOrDigit(cp) && !Character.isWhitespace(cp)

    /**
     * Search [source]. An emoji typed or pasted matches itself (variation selectors,
     * skin tones and ZWJ sequences ignored, falling back to the base emoji); words
     * match Arabic and English names/keywords by normalised partial match, ranked
     * by exact word, then word start, then substring, names above keywords.
     */
    fun search(ctx: android.content.Context, source: List<String>, query: String): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return source
        val d = loadDocs(ctx)
        // emoji query
        val qe = StringBuilder(); var hasEmoji = false
        var i = 0
        while (i < q.length) {
            val cp = q.codePointAt(i); i += Character.charCount(cp)
            if (isEmojiCp(cp) || cp == 0xFE0F || cp == 0x200D) { qe.appendCodePoint(cp); if (cp != 0xFE0F && cp != 0x200D && cp !in TONES) hasEmoji = true }
        }
        if (hasEmoji) {
            val k = ekey(qe.toString())
            val firstCp = k.codePointAt(0)
            val first = String(Character.toChars(firstCp))
            val exact = source.filter { ekey(it) == k }
            val base = if (exact.isEmpty()) source.filter { ekey(it) == first } else emptyList()
            val out = LinkedHashSet<String>()
            out.addAll(exact); out.addAll(base)
            if (out.isEmpty()) {
                // same family start (e.g. a ZWJ sequence whose first emoji is in the list)
                out.addAll(source.filter { ekey(it).startsWith(first) })
            }
            val rest = q.filter { !(it.isHighSurrogate() || it.isLowSurrogate()) && it.code < 0x2190 }.trim()
            if (rest.isEmpty() || rest.length < 2) return out.toList()
        }
        val words = tokens(q.filter { !(it.isHighSurrogate() || it.isLowSurrogate()) })
        if (words.isEmpty()) return source
        val scored = ArrayList<Pair<Int, Int>>() // score, index
        for ((idx, e) in source.withIndex()) {
            val doc = d[ekey(e)] ?: run {
                // flags: country names in both languages
                val cp0 = e.codePointAt(0)
                if (cp0 in 0x1F1E6..0x1F1FF && e.length >= 4) {
                    val cc = String(CharArray(2) { 'A' + (e.codePointAt(if (it == 0) 0 else Character.charCount(cp0)) - 0x1F1E6) })
                    val loc = Locale("", cc)
                    Doc(tokens(loc.getDisplayCountry(Locale("ar")) + " " + loc.getDisplayCountry(Locale.ENGLISH) + " " + cc), emptyList())
                } else null
            } ?: continue
            var total = 0
            var ok = true
            for (w in words) {
                var best = 0
                for (t in doc.nameTokens) {
                    val s = if (t == w) 100 else if (t.startsWith(w)) 80 else if (t.contains(w)) 50 else 0
                    if (s > best) best = s
                }
                for (t in doc.kwTokens) {
                    val s = if (t == w) 70 else if (t.startsWith(w)) 55 else if (t.contains(w)) 30 else 0
                    if (s > best) best = s
                }
                if (best == 0) { ok = false; break }
                total += best
            }
            if (ok) scored.add(total to idx)
        }
        return scored.sortedWith(compareByDescending<Pair<Int, Int>> { it.first }.thenBy { it.second }).map { source[it.second] }
    }

    fun emoji(m: Int): String = EMOJIS.getOrElse(m) { "" }

    /** The emoji to show for an entry: the custom pick wins over the quick face. */
    fun display(n: Note): String = n.moodCustom.ifEmpty { emoji(n.mood) }
}
