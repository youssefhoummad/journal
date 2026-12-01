package com.youssef.yawmiyat

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * Persisting an entry from the editor: stamps the update time and applies the
 * insert/update/delete decision. Writes run one after another on a single
 * background thread, so two quick saves can never race (a second insert of the
 * same new entry, or an older snapshot overwriting a newer one). The very first
 * save of a new entry inserts right away so the entry has its id before the
 * editor can be recreated (rotation, theme change). Empty unsaved entries are
 * dropped; empty saved entries are deleted. [done] reports success on the main
 * thread so the editor can show «saving / saved / save failed».
 */
object NoteSaver {
    /** Serial executor shared by every editor write and by the editor's initial load,
     *  so a load never reads before an earlier save has landed. */
    val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "note-saver") }

    private val main = Handler(Looper.getMainLooper())

    fun save(context: Context, note: Note, done: ((Boolean) -> Unit)? = null) {
        val app = context.applicationContext
        note.updated = System.currentTimeMillis()
        // read the live editor state on the caller (main) thread only: the
        // background thread must never touch the block lists the editor changes
        val json = try { note.blocksJson() } catch (_: Exception) { null }
        val empty = note.isEmpty()
        val id = note.id

        if (id == 0L) {
            if (empty) { if (done != null) main.post { done(true) }; return }
            val ok = try {
                if (json == null) false else { Db.get(app).insertNote(note, json); note.id > 0L }
            } catch (_: Exception) { false }
            if (done != null) main.post { done(ok) }
            return
        }

        // snapshot the fields the update needs, so later edits cannot leak into this write
        val copy = note.copy(blocks = mutableListOf())
        executor.execute {
            val ok = try {
                val db = Db.get(app)
                if (empty) { db.deleteNote(id); true }
                else if (json != null) { db.updateNote(copy, json); true }
                else false
            } catch (_: Exception) {
                false
            }
            if (done != null) main.post { done(ok) }
        }
    }
}
