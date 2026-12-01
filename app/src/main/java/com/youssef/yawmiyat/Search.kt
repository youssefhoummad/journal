package com.youssef.yawmiyat

/** In-memory search over the title and every piece of text inside the blocks. */
object NoteSearch {
    fun matches(note: Note, query: String): Boolean {
        val q0 = query.trim().lowercase()
        if (q0.isEmpty()) return true
        // people & tags: "@name" and "#tag" (spaces for underscores) find the mention text
        val q = q0.trimStart('@').ifEmpty { q0 }
        val qTag = q.replace(' ', '_')
        if (note.title.lowercase().contains(q)) return true
        return note.blocks.any { block ->
            when (block) {
                is Block.Text -> block.text.lowercase().let { it.contains(q) || it.contains(qTag) }
                is Block.Checklist -> block.items.any { it.text.lowercase().contains(q) }
                else -> false
            }
        }
    }
}
