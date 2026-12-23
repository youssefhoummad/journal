package com.youssef.yawmiyat

import org.json.JSONArray
import org.json.JSONObject

data class CheckItem(var text: String, var done: Boolean)

sealed class Block {
    data class Text(
        var text: String,
        var heading: Int = 0, // 0 = normal, 1..3 = heading level
        var bold: Boolean = false,
        var italic: Boolean = false,
        var strike: Boolean = false,
        var spans: MutableList<StyleRange> = mutableListOf(),
        var quote: Boolean = false
    ) : Block()

    data class Image(var path: String, var drawing: Boolean = false, var size: Int = 0) : Block()
    data class Audio(var path: String, var durationMs: Long = 0) : Block()

    /** The photo album that lives directly under the title. */
    data class Album(var paths: MutableList<String> = mutableListOf()) : Block()

    /** kind: KIND_CHECK (checkboxes), KIND_BULLET, KIND_NUMBER */
    data class Checklist(var items: MutableList<CheckItem>, var kind: Int = KIND_CHECK) : Block() {
        companion object {
            const val KIND_CHECK = 0
            const val KIND_BULLET = 1
            const val KIND_NUMBER = 2
        }
    }

    fun hasContent(): Boolean = when (this) {
        is Text -> text.isNotBlank()
        is Image -> path.isNotBlank()
        is Audio -> path.isNotBlank()
        is Album -> paths.isNotEmpty()
        is Checklist -> items.any { it.text.isNotBlank() }
    }

    fun toJson(): JSONObject {
        val o = JSONObject()
        when (this) {
            is Text -> {
                o.put("t", "text"); o.put("text", text)
                if (heading > 0) o.put("h", heading)
                if (bold) o.put("b", true)
                if (italic) o.put("i", true)
                if (strike) o.put("s", true)
                if (quote) o.put("q", true)
                if (spans.isNotEmpty()) {
                    val a = JSONArray()
                    spans.forEach { a.put(JSONArray().put(it.start).put(it.end).put(it.kind)) }
                    o.put("sp", a)
                }
            }
            is Image -> { o.put("t", "image"); o.put("path", path); if (drawing) o.put("draw", true); if (size != 0) o.put("sz", size) }
            is Audio -> { o.put("t", "audio"); o.put("path", path); o.put("dur", durationMs) }
            is Album -> {
                o.put("t", "album")
                val a = JSONArray()
                paths.forEach { a.put(it) }
                o.put("paths", a)
            }
            is Checklist -> {
                o.put("t", "checklist")
                if (kind != Checklist.KIND_CHECK) o.put("k", kind)
                val a = JSONArray()
                items.forEach { a.put(JSONObject().put("x", it.text).put("d", it.done)) }
                o.put("items", a)
            }
        }
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Block? = when (o.optString("t")) {
            "text" -> {
                val hv = o.opt("h")
                val heading = when (hv) {
                    is Boolean -> if (hv) 1 else 0
                    is Number -> hv.toInt().coerceIn(0, 3)
                    else -> 0
                }
                val t = Text(
                    o.optString("text"), heading, o.optBoolean("b"),
                    o.optBoolean("i"), o.optBoolean("s")
                )
                t.quote = o.optBoolean("q")
                val a = o.optJSONArray("sp")
                if (a != null) for (i in 0 until a.length()) {
                    val r = a.optJSONArray(i) ?: continue
                    if (r.length() >= 3) t.spans.add(StyleRange(r.optInt(0), r.optInt(1), r.optString(2)))
                }
                t
            }
            "image" -> Image(o.optString("path"), o.optBoolean("draw"), o.optInt("sz"))
            "audio" -> Audio(o.optString("path"), o.optLong("dur"))
            "album" -> {
                val a = o.optJSONArray("paths") ?: JSONArray()
                val list = mutableListOf<String>()
                for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotBlank() }?.let { list.add(it) }
                Album(list)
            }
            "checklist" -> {
                val a = o.optJSONArray("items") ?: JSONArray()
                val list = mutableListOf<CheckItem>()
                for (i in 0 until a.length()) {
                    val it = a.optJSONObject(i) ?: continue
                    list.add(CheckItem(it.optString("x"), it.optBoolean("d")))
                }
                Checklist(list, o.optInt("k", Checklist.KIND_CHECK).coerceIn(0, 2))
            }
            else -> null
        }
    }
}

/** One journal entry. [entryDate] is the user-chosen moment the entry is about
 *  (editable); [created]/[updated] are bookkeeping. [mood] is -1 (none) or
 *  0..3. Location is optional: [hasLoc] gates [lat]/[lon], [locLabel] is the
 *  user-facing place name. */
data class Note(
    var id: Long = 0,
    var title: String = "",
    var blocks: MutableList<Block> = mutableListOf(),
    var created: Long = System.currentTimeMillis(),
    var updated: Long = System.currentTimeMillis(),
    var entryDate: Long = System.currentTimeMillis(),
    var mood: Int = -1,
    var locLabel: String = "",
    var lat: Double = 0.0,
    var lon: Double = 0.0,
    var hasLoc: Boolean = false,
    var favorite: Boolean = false,
    /** Custom mood emoji chosen from the full picker; empty = use [mood]. */
    var moodCustom: String = ""
) {
    fun blocksJson(): String {
        val a = JSONArray()
        blocks.forEach { a.put(it.toJson()) }
        return a.toString()
    }

    /** True when the entry holds nothing the user chose. A mood counts as content,
     *  whether it is one of the four faces ([mood]) or an emoji picked from the
     *  full picker ([moodCustom]): a "how I feel today" entry must not be dropped. */
    fun isEmpty(): Boolean = title.isBlank() && mood < 0 && moodCustom.isBlank() &&
        locLabel.isBlank() && !favorite && blocks.none { it.hasContent() }

    fun charCount(): Int {
        var n = 0
        blocks.forEach { b ->
            when (b) {
                is Block.Text -> n += b.text.length
                is Block.Checklist -> b.items.forEach { n += it.text.length }
                else -> {}
            }
        }
        return n
    }

    fun firstImage(): String? =
        blocks.filterIsInstance<Block.Image>().firstOrNull()?.path
            ?: blocks.filterIsInstance<Block.Album>().firstOrNull()?.paths?.firstOrNull()

    fun hasImage(): Boolean = blocks.any { it is Block.Image || (it is Block.Album && it.paths.isNotEmpty()) }
    fun hasAudio(): Boolean = blocks.any { it is Block.Audio }

    fun preview(): String {
        val sb = StringBuilder()
        for (b in blocks) {
            when (b) {
                is Block.Text -> if (b.text.isNotBlank()) { if (sb.isNotEmpty()) sb.append('\n'); sb.append(b.text.trim()) }
                is Block.Checklist -> {
                    var shown = 0
                    b.items.forEachIndexed { i, it ->
                        if (it.text.isNotBlank() && shown < 6) {
                            if (sb.isNotEmpty()) sb.append('\n')
                            when (b.kind) {
                                Block.Checklist.KIND_BULLET -> sb.append("• ")
                                Block.Checklist.KIND_NUMBER -> sb.append(i + 1).append(". ")
                                else -> sb.append(if (it.done) "☑ " else "☐ ")
                            }
                            sb.append(it.text)
                            shown++
                        }
                    }
                }
                else -> {}
            }
            if (sb.length > 400) break
        }
        return sb.toString()
    }

    companion object {
        // kept for ListEditing's signature; the journal only ever creates NOTE
        const val TYPE_NOTE = 0
        const val TYPE_TASK = 1

        /**
         * Merge consecutive plain-text blocks (no heading, same block-level
         * styles) into one block joined by a blank line, so imported entries
         * behave like freshly typed ones: one selectable text area per run
         * of paragraphs. Inline style ranges are re-offset. Headings,
         * checklists, images and audio are never merged. Idempotent.
         */
        fun mergePlainTextBlocks(blocks: List<Block>): MutableList<Block> {
            val out = mutableListOf<Block>()
            for (b in blocks) {
                val last = out.lastOrNull()
                if (b is Block.Text && b.heading == 0 && last is Block.Text && last.heading == 0
                    && last.bold == b.bold && last.italic == b.italic && last.strike == b.strike
                    && last.quote == b.quote
                ) {
                    val off = last.text.length + 2
                    b.spans.forEach { last.spans.add(StyleRange(it.start + off, it.end + off, it.kind)) }
                    last.text = last.text + "\n\n" + b.text
                } else {
                    out.add(b)
                }
            }
            return out
        }

        fun parseBlocks(json: String): MutableList<Block> {
            val out = mutableListOf<Block>()
            try {
                val a = JSONArray(json)
                for (i in 0 until a.length()) {
                    val o = a.optJSONObject(i) ?: continue
                    Block.fromJson(o)?.let { out.add(it) }
                }
            } catch (_: Exception) {}
            return out
        }
    }
}
