package com.youssef.yawmiyat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Editable
import android.text.Selection
import android.text.Spannable
import android.text.Spanned
import android.text.TextPaint
import android.text.style.ClickableSpan
import android.text.style.ReplacementSpan
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ListPopupWindow
import androidx.core.content.ContextCompat

/*
 * PEOPLE & TAGS feature. Everything lives in this file plus MentionsActivity.kt;
 * the hooks elsewhere are one-liners marked "Mentions." (BlockRenderer, EntryAdapter,
 * Markdown, Search, Db, Settings). To remove the feature, delete those hooks.
 *
 * Storage: the entry text keeps the DISPLAY text ("name" for a person,
 * "#tag_name" for a tag) and a StyleRange of kind "p<id>" / "g<id>" marks the
 * range as a mention. The registry (id -> name) lives in two small tables.
 * Renaming a person rewrites the text range of every entry that references the id.
 */

/** A person ("@(name)" typed, shown as the bare name) or a tag. Clicking opens the entries list. */
class MentionSpan(
    val kind: Char, val id: Long, val label: String, private val color: Int,
    private val onTap: (Char, Long) -> Unit
) : ClickableSpan() {
    var badge: ReplacementSpan? = null
    override fun onClick(widget: View) { onTap(kind, id) }
    override fun updateDrawState(ds: TextPaint) {
        ds.color = color
        ds.isUnderlineText = false
        if (kind == Mentions.PERSON) ds.isFakeBoldText = true
    }
}

/** Rounded translucent badge behind a tag. */
class BadgeSpan(private val bg: Int, private val fg: Int, private val pad: Float, private val radius: Float) : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int =
        (paint.measureText(text, start, end) + 2 * pad).toInt()

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val w = paint.measureText(text, start, end)
        val fmi = paint.fontMetrics
        val r = RectF(x, y + fmi.ascent - 1f, x + w + 2 * pad, y + fmi.descent + 1f)
        val old = paint.color
        paint.color = bg
        canvas.drawRoundRect(r, radius, radius, paint)
        paint.color = fg
        canvas.drawText(text, start, end, x + pad, y.toFloat(), paint)
        paint.color = old
    }
}

object Mentions {
    const val PERSON = 'p'
    const val TAG = 'g'

    // ------------------------------------------------------------ registry

    fun createTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS mention_people(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS mention_tags(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
    }

    private fun table(kind: Char) = if (kind == PERSON) "mention_people" else "mention_tags"

    @Volatile private var cache: Map<Char, Map<Long, String>>? = null

    fun invalidate() { cache = null }

    /** id -> name for one kind. Loaded lazily (small tables). */
    fun names(ctx: Context, kind: Char): Map<Long, String> {
        val c = cache ?: synchronized(this) {
            cache ?: run {
                val m = HashMap<Char, Map<Long, String>>()
                val db = Db.get(ctx).readableDatabase
                for (k in charArrayOf(PERSON, TAG)) {
                    val out = LinkedHashMap<Long, String>()
                    db.query(table(k), null, null, null, null, null, "name COLLATE NOCASE").use { cur ->
                        while (cur.moveToNext()) out[cur.getLong(0)] = cur.getString(1) ?: ""
                    }
                    m[k] = out
                }
                cache = m
                m
            }
        }
        return c[kind] ?: emptyMap()
    }

    /** Text as displayed in entries: "name" for people, "#name" for tags. */
    fun label(ctx: Context, kind: Char, id: Long): String? {
        val n = names(ctx, kind)[id] ?: return null
        return if (kind == TAG) "#$n" else n
    }

    fun cleanPerson(raw: String): String? {
        val n = raw.replace(Regex("\\s+"), " ").trim()
        if (n.isEmpty() || n.length > 40 || n.any { it == '(' || it == ')' || it == '\n' || it == '@' }) return null
        return n
    }

    private fun isTagChar(ch: Char) =
        ch.isLetterOrDigit() || ch == '_' || Character.getType(ch) == Character.NON_SPACING_MARK.toInt()

    fun cleanTag(raw: String): String? {
        val n = raw.trim().trimStart('#').replace(Regex("\\s+"), "_")
        if (n.isEmpty() || n.length > 40 || !n.all { isTagChar(it) } || !n.any { it.isLetter() }) return null
        return n
    }

    fun clean(kind: Char, raw: String): String? = if (kind == PERSON) cleanPerson(raw) else cleanTag(raw)

    private fun findId(ctx: Context, kind: Char, name: String): Long? =
        names(ctx, kind).entries.firstOrNull { it.value.equals(name, ignoreCase = true) }?.key

    /** Id of the registered name, registering it first when new. */
    fun idFor(ctx: Context, kind: Char, name: String): Long {
        findId(ctx, kind, name)?.let { return it }
        val id = Db.get(ctx).writableDatabase.insert(table(kind), null, ContentValues().apply { put("name", name) })
        invalidate()
        return id
    }

    /** Add from the management screen. Returns false when invalid or already present. */
    fun add(ctx: Context, kind: Char, raw: String): Boolean {
        val n = clean(kind, raw) ?: return false
        if (findId(ctx, kind, n) != null) return false
        idFor(ctx, kind, n)
        return true
    }

    // ------------------------------------------------------------ spans <-> storage

    fun key(kind: Char, id: Long) = "$kind$id"

    fun parseKey(k: String): Pair<Char, Long>? {
        if (k.length < 2 || (k[0] != PERSON && k[0] != TAG)) return null
        val id = k.substring(1).toLongOrNull() ?: return null
        return k[0] to id
    }

    private fun colors(ctx: Context): Pair<Int, Int> {
        val bg = ContextCompat.getColor(ctx, R.color.editor_bg)
        val fg = Accent.forLinks(ctx, bg)
        val a = Accent.current(ctx)
        val badge = android.graphics.Color.argb(46, android.graphics.Color.red(a), android.graphics.Color.green(a), android.graphics.Color.blue(a))
        return fg to badge
    }

    private fun makeSpan(ctx: Context, kind: Char, id: Long, label: String, onTap: (Char, Long) -> Unit): MentionSpan {
        val (fg, badgeBg) = colors(ctx)
        val d = ctx.resources.displayMetrics.density
        val sp = MentionSpan(kind, id, label, fg, onTap)
        if (kind == TAG) sp.badge = BadgeSpan(badgeBg, fg, 6 * d, 8 * d)
        return sp
    }

    private fun attach(ctx: Context, t: Spannable, a: Int, z: Int, kind: Char, id: Long, label: String, onTap: (Char, Long) -> Unit) {
        val sp = makeSpan(ctx, kind, id, label, onTap)
        t.setSpan(sp, a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sp.badge?.let { t.setSpan(it, a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }

    /** Applies the stored mention ranges onto [t]. A range whose text no longer equals the registered label is left plain. */
    fun decorate(ctx: Context, t: Spannable, spans: List<StyleRange>, onTap: (Char, Long) -> Unit) {
        val len = t.length
        for (r in spans) {
            val (kind, id) = parseKey(r.kind) ?: continue
            val a = r.start.coerceIn(0, len); val z = r.end.coerceIn(0, len)
            if (z <= a) continue
            val label = label(ctx, kind, id) ?: continue
            if (t.substring(a, z) != label) continue
            attach(ctx, t, a, z, kind, id, label, onTap)
        }
    }

    /** Mention ranges currently on the editable, as storable StyleRanges. */
    fun collect(s: Spanned): List<StyleRange> =
        s.getSpans(0, s.length, MentionSpan::class.java).mapNotNull { sp ->
            val a = s.getSpanStart(sp); val z = s.getSpanEnd(sp)
            if (z > a) StyleRange(a, z, key(sp.kind, sp.id)) else null
        }

    fun open(ctx: Context, kind: Char, id: Long) {
        ctx.startActivity(android.content.Intent(ctx, MentionEntriesActivity::class.java)
            .putExtra("kind", kind.toString()).putExtra("id", id))
    }

    private fun removeSpan(s: Spannable, sp: MentionSpan) {
        sp.badge?.let { s.removeSpan(it) }
        s.removeSpan(sp)
    }

    // ------------------------------------------------------------ editor typing

    @Volatile private var busy = false
    private var popup: ListPopupWindow? = null

    fun dismissSuggestions() { try { popup?.dismiss() } catch (_: Exception) {}; popup = null }

    private fun insideMention(s: Spanned, pos: Int) =
        s.getSpans(pos, pos, MentionSpan::class.java).any { s.getSpanStart(it) < pos && s.getSpanEnd(it) > pos }

    /**
     * Called after every text change of a body block. Drops mentions whose text was edited,
     * turns a typed "@(name)" into a person mention, a typed "#tag" + space into a tag,
     * and shows name suggestions after "@(". Returns true when it changed the text.
     */
    fun afterEdit(ctx: Context, e: EditText, s: Editable, inserted: Boolean, onTap: (Char, Long) -> Unit): Boolean {
        if (busy) return false
        s.getSpans(0, s.length, MentionSpan::class.java).forEach { sp ->
            val a = s.getSpanStart(sp); val z = s.getSpanEnd(sp)
            if (z <= a || s.substring(a, z) != sp.label) removeSpan(s, sp)
        }
        if (e.selectionStart != e.selectionEnd) { dismissSuggestions(); return false }
        val c = e.selectionStart
        if (c <= 0 || c > s.length) { dismissSuggestions(); return false }
        var changed = false
        if (inserted && s[c - 1] == ')') {
            val open = s.lastIndexOf("@(", c - 2)
            if (open >= 0 && !insideMention(s, open) && s.substring(open + 2, c - 1).none { it == ')' || it == '\n' }) {
                val name = cleanPerson(s.substring(open + 2, c - 1))
                if (name != null) { commitPerson(ctx, e, s, open, c, name, onTap); dismissSuggestions(); return true }
            }
        }
        if (inserted && s[c - 1].isWhitespace()) {
            changed = convertTagBefore(ctx, s, c - 1, onTap)
        }
        updateSuggestions(ctx, e, s, onTap)
        return changed
    }

    private fun commitPerson(ctx: Context, e: EditText, s: Editable, open: Int, end: Int, name: String, onTap: (Char, Long) -> Unit) {
        busy = true
        try {
            val id = idFor(ctx, PERSON, name)
            val shown = names(ctx, PERSON)[id] ?: name
            s.replace(open, end, shown)
            attach(ctx, s, open, open + shown.length, PERSON, id, shown, onTap)
            Selection.setSelection(s, open + shown.length)
        } finally { busy = false }
    }

    private fun convertTagBefore(ctx: Context, s: Editable, end: Int, onTap: (Char, Long) -> Unit): Boolean {
        var i = end
        while (i > 0 && isTagChar(s[i - 1])) i--
        if (i <= 0 || s[i - 1] != '#' || i >= end) return false
        val hash = i - 1
        if (hash > 0 && !s[hash - 1].isWhitespace()) return false
        if (insideMention(s, hash) || s.getSpans(hash, end, MentionSpan::class.java).isNotEmpty()) return false
        val name = cleanTag(s.substring(i, end)) ?: return false
        busy = true
        try {
            val id = idFor(ctx, TAG, name)
            val shown = "#" + (names(ctx, TAG)[id] ?: name)
            if (s.substring(hash, end) != shown) s.replace(hash, end, shown)
            attach(ctx, s, hash, hash + shown.length, TAG, id, shown, onTap)
        } finally { busy = false }
        return true
    }

    /** Converts every remaining "#word" in [s] to a tag (used when leaving a block). Returns true when changed. */
    fun sweepTags(ctx: Context, s: Editable, onTap: (Char, Long) -> Unit): Boolean {
        if (busy) return false
        var changed = false
        val re = Regex("(?<=^|\\s)#[\\p{L}\\p{N}_\\p{M}]+")
        for (m in re.findAll(s.toString()).toList().reversed()) {
            val a = m.range.first; val z = m.range.last + 1
            if (s.getSpans(a, z, MentionSpan::class.java).isNotEmpty()) continue
            val name = cleanTag(s.substring(a + 1, z)) ?: continue
            busy = true
            try {
                val id = idFor(ctx, TAG, name)
                val shown = "#" + (names(ctx, TAG)[id] ?: name)
                var zz = z
                if (s.substring(a, z) != shown) { s.replace(a, z, shown); zz = a + shown.length }
                attach(ctx, s, a, zz, TAG, id, shown, onTap)
                changed = true
            } finally { busy = false }
        }
        return changed
    }

    private fun updateSuggestions(ctx: Context, e: EditText, s: Editable, onTap: (Char, Long) -> Unit) {
        val c = e.selectionStart
        val lineStart = s.lastIndexOf('\n', c - 1) + 1
        val open = s.lastIndexOf("@(", c - 1)
        if (open < lineStart || open < 0 || insideMention(s, open)) { dismissSuggestions(); return }
        val partial = s.substring(open + 2, c)
        if (partial.contains(')') || partial.length > 40) { dismissSuggestions(); return }
        val matches = names(ctx, PERSON).values.filter { partial.isEmpty() || it.contains(partial.trim(), ignoreCase = true) }
            .filter { !it.equals(partial.trim(), ignoreCase = false) || partial.isBlank() }.take(6)
        if (matches.isEmpty()) { dismissSuggestions(); return }
        try {
            val p = popup?.takeIf { it.isShowing } ?: ListPopupWindow(ctx).also { popup = it }
            p.anchorView = e
            p.inputMethodMode = ListPopupWindow.INPUT_METHOD_NOT_NEEDED
            p.isModal = false
            p.width = (230 * ctx.resources.displayMetrics.density).toInt()
            p.setAdapter(ArrayAdapter(ctx, android.R.layout.simple_list_item_1, matches))
            val layout = e.layout
            if (layout != null) {
                val line = layout.getLineForOffset(c)
                p.verticalOffset = layout.getLineBottom(line) + e.totalPaddingTop - e.height - e.scrollY
            }
            p.setOnItemClickListener { _, _, pos, _ ->
                val name = matches[pos]
                val cc = e.selectionStart
                val ed = e.text
                val o = ed.lastIndexOf("@(", cc - 1)
                if (o >= 0) {
                    var end = cc
                    if (end < ed.length && ed[end] == ')') end++
                    commitPerson(ctx, e, ed, o, end, name, onTap)
                }
                dismissSuggestions()
            }
            if (p.isShowing) p.show() else p.show()
        } catch (_: Exception) { dismissSuggestions() }
    }

    // ------------------------------------------------------------ storage rewrites

    /** Replace [s,e) of the text by [newText], shifting every other span. */
    private fun replaceRange(b: Block.Text, s: Int, e: Int, newText: String, skip: StyleRange?) {
        val delta = newText.length - (e - s)
        b.text = b.text.substring(0, s) + newText + b.text.substring(e)
        fun mp(p: Int, isStart: Boolean) = when {
            p <= s -> p
            p >= e -> p + delta
            else -> if (isStart) s + newText.length else s
        }
        for (r in b.spans) {
            if (r === skip) continue
            r.start = mp(r.start, true); r.end = mp(r.end, false)
        }
    }

    /** Rewrites every mention [oldKey] in [b]: text becomes [newText], key becomes [newKey] (null = plain text). */
    private fun rewriteBlock(b: Block.Text, oldKey: String, newText: String, newKey: String?): Boolean {
        val targets = b.spans.filter { it.kind == oldKey && it.end > it.start && it.end <= b.text.length }
            .sortedByDescending { it.start }
        if (targets.isEmpty()) return false
        for (t in targets) {
            val s = t.start
            replaceRange(b, s, t.end, newText, t)
            if (newKey == null) b.spans.remove(t) else { t.kind = newKey; t.start = s; t.end = s + newText.length }
        }
        b.spans.removeAll { it.end <= it.start }
        return true
    }

    private fun rewrite(ctx: Context, kind: Char, id: Long, newText: String, newKey: String?) {
        val db = Db.get(ctx)
        val key = key(kind, id)
        for (n in db.listAllNotes()) {
            var changed = false
            for (b in n.blocks) if (b is Block.Text) if (rewriteBlock(b, key, newText, newKey)) changed = true
            if (changed) db.updateNote(n)
        }
    }

    /** Registry change and the rewrite of every entry as ONE transaction: a crash half-way
     *  can never leave entries pointing at a name that no longer matches. */
    private inline fun atomic(ctx: Context, block: () -> Unit) {
        val w = Db.get(ctx).writableDatabase
        w.beginTransaction()
        try {
            block()
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
            invalidate()
        }
    }

    /** False when the name is invalid or taken by another item (use merge). */
    fun rename(ctx: Context, kind: Char, id: Long, raw: String): Boolean {
        val n = clean(kind, raw) ?: return false
        val other = findId(ctx, kind, n)
        if (other != null && other != id) return false
        atomic(ctx) {
            Db.get(ctx).writableDatabase.update(table(kind), ContentValues().apply { put("name", n) }, "id = ?", arrayOf(id.toString()))
            invalidate()
            rewrite(ctx, kind, id, if (kind == TAG) "#$n" else n, key(kind, id))
        }
        return true
    }

    fun merge(ctx: Context, kind: Char, fromId: Long, intoId: Long) {
        if (fromId == intoId) return
        val target = label(ctx, kind, intoId) ?: return
        atomic(ctx) {
            rewrite(ctx, kind, fromId, target, key(kind, intoId))
            Db.get(ctx).writableDatabase.delete(table(kind), "id = ?", arrayOf(fromId.toString()))
        }
    }

    /** Removes the item; its mentions become plain text (person: the name; tag: the words, no mark). */
    fun delete(ctx: Context, kind: Char, id: Long) {
        val name = names(ctx, kind)[id] ?: return
        val plain = if (kind == TAG) name.replace('_', ' ') else name
        atomic(ctx) {
            rewrite(ctx, kind, id, plain, null)
            Db.get(ctx).writableDatabase.delete(table(kind), "id = ?", arrayOf(id.toString()))
        }
    }

    // ------------------------------------------------------------ queries

    /** id -> number of (not trashed) entries that mention it. */
    fun counts(ctx: Context, kind: Char): Map<Long, Int> {
        val out = HashMap<Long, Int>()
        for (n in Db.get(ctx).listNotes()) {
            val ids = HashSet<Long>()
            for (b in n.blocks) if (b is Block.Text) for (r in b.spans) {
                val p = parseKey(r.kind) ?: continue
                if (p.first == kind) ids.add(p.second)
            }
            ids.forEach { out[it] = (out[it] ?: 0) + 1 }
        }
        return out
    }

    fun notesWith(ctx: Context, kind: Char, id: Long): List<Note> {
        val k = key(kind, id)
        return Db.get(ctx).listNotes().filter { n -> n.blocks.any { b -> b is Block.Text && b.spans.any { it.kind == k } } }
    }

    /** Up to 3 items for the card's bottom line: location, then a tag, then a person, then extras. */
    fun cardItems(ctx: Context, n: Note, loc: String?): List<String> {
        val tags = ArrayList<String>(); val people = ArrayList<String>()
        for (b in n.blocks) if (b is Block.Text) for (r in b.spans) {
            val (kind, id) = parseKey(r.kind) ?: continue
            val l = label(ctx, kind, id) ?: continue
            if (kind == TAG) { if (l !in tags) tags.add(l) } else if ("@$l" !in people) people.add("@$l")
        }
        val out = ArrayList<String>()
        if (loc != null) out.add(loc)
        if (tags.isNotEmpty()) out.add(tags.removeAt(0))
        if (people.isNotEmpty()) out.add(people.removeAt(0))
        for (x in people + tags) { if (out.size >= 3) break; out.add(x) }
        return out.take(3)
    }

    /** One short line for the home card: tags first, then people. */
    fun cardLine(ctx: Context, n: Note): String {
        val tags = LinkedHashSet<String>(); val people = LinkedHashSet<String>()
        for (b in n.blocks) if (b is Block.Text) for (r in b.spans) {
            val (kind, id) = parseKey(r.kind) ?: continue
            val l = label(ctx, kind, id) ?: continue
            if (kind == TAG) tags.add(l) else people.add("@$l")
        }
        return (tags + people).joinToString("  ")
    }

    // ------------------------------------------------------------ markdown

    /** Text and style spans for Markdown export: people as @name (or @(name) with spaces), tags as #tag, no mention ranges. */
    fun forExport(text: String, spans: List<StyleRange>): Pair<String, List<StyleRange>> {
        val people = spans.filter { it.kind.startsWith(PERSON) && parseKey(it.kind) != null && it.end > it.start && it.end <= text.length }
            .sortedByDescending { it.start }
        var t = text
        val rest = spans.filter { parseKey(it.kind) == null }.map { StyleRange(it.start, it.end, it.kind) }
        for (p in people) {
            val name = t.substring(p.start, p.end)
            val wrapped = if (name.contains(' ')) "@($name)" else "@$name"
            val s = p.start; val e = p.end; val delta = wrapped.length - (e - s)
            t = t.substring(0, s) + wrapped + t.substring(e)
            for (r in rest) {
                fun mp(x: Int, st: Boolean) = when { x <= s -> x; x >= e -> x + delta; else -> if (st) s + wrapped.length else s }
                r.start = mp(r.start, true); r.end = mp(r.end, false)
            }
        }
        return t to rest
    }

    /** Recognises @name, @(name) and #tag in imported text blocks and turns them into mentions. */
    fun fromImport(ctx: Context, blocks: List<Block>) {
        val known = names(ctx, PERSON).values.sortedByDescending { it.length }
        val re = Regex("(?<=^|\\s)(@\\(([^()\\n]{1,40})\\)|@[\\p{L}\\p{N}_]+|#[\\p{L}\\p{N}_\\p{M}]+)")
        for (b in blocks) {
            if (b !is Block.Text) continue
            val found = re.findAll(b.text).toList().reversed()
            for (m in found) {
                val tok = m.value
                val a = m.range.first
                if (tok.startsWith("#")) {
                    val name = cleanTag(tok.substring(1)) ?: continue
                    val id = idFor(ctx, TAG, name)
                    val shown = "#" + (names(ctx, TAG)[id] ?: name)
                    replaceRange(b, a, a + tok.length, shown, null)
                    b.spans.add(StyleRange(a, a + shown.length, key(TAG, id)))
                } else {
                    var consumed = tok.length
                    var name: String? = null
                    if (tok.startsWith("@(")) name = cleanPerson(m.groupValues[2])
                    else {
                        val after = b.text.substring(a + 1)
                        val hit = known.firstOrNull { after.startsWith(it, ignoreCase = true) &&
                            (after.length == it.length || !after[it.length].isLetterOrDigit()) }
                        if (hit != null) { name = hit; consumed = 1 + hit.length }
                        else name = cleanPerson(tok.substring(1))
                    }
                    if (name == null) continue
                    val id = idFor(ctx, PERSON, name)
                    val shown = names(ctx, PERSON)[id] ?: name
                    replaceRange(b, a, a + consumed, shown, null)
                    b.spans.add(StyleRange(a, a + shown.length, key(PERSON, id)))
                }
            }
        }
    }
}
