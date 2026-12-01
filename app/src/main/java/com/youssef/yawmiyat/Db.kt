package com.youssef.yawmiyat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Calendar

class Db private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, 4) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE entries(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "title TEXT NOT NULL DEFAULT ''," +
                "blocks TEXT NOT NULL DEFAULT '[]'," +
                "created INTEGER NOT NULL," +
                "updated INTEGER NOT NULL," +
                "entry_date INTEGER NOT NULL," +
                "mood INTEGER NOT NULL DEFAULT -1," +
                "loc_label TEXT NOT NULL DEFAULT ''," +
                "lat REAL NOT NULL DEFAULT 0," +
                "lon REAL NOT NULL DEFAULT 0," +
                "has_loc INTEGER NOT NULL DEFAULT 0," +
                "favorite INTEGER NOT NULL DEFAULT 0," +
                "mood_custom TEXT NOT NULL DEFAULT ''," +
                "deleted_at INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX idx_entries_date ON entries(entry_date)")
        Mentions.createTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // each step is skipped when its column already exists, so an interrupted or
        // repeated upgrade can never fail on "duplicate column" and block the app
        if (oldVersion < 2 && !hasColumn(db, "mood_custom")) {
            db.execSQL("ALTER TABLE entries ADD COLUMN mood_custom TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 3 && !hasColumn(db, "deleted_at")) {
            db.execSQL("ALTER TABLE entries ADD COLUMN deleted_at INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 4) Mentions.createTables(db)
    }

    private fun hasColumn(db: SQLiteDatabase, name: String): Boolean =
        db.rawQuery("PRAGMA table_info(entries)", null).use { c ->
            val ni = c.getColumnIndex("name")
            var found = false
            while (c.moveToNext()) if (ni >= 0 && c.getString(ni) == name) { found = true; break }
            found
        }

    private fun readNote(c: android.database.Cursor): Note {
        return Note(
            id = c.getLong(0),
            title = c.getString(1) ?: "",
            blocks = Note.parseBlocks(c.getString(2) ?: "[]"),
            created = c.getLong(3),
            updated = c.getLong(4),
            entryDate = c.getLong(5),
            mood = c.getInt(6),
            locLabel = c.getString(7) ?: "",
            lat = c.getDouble(8),
            lon = c.getDouble(9),
            hasLoc = c.getInt(10) == 1,
            favorite = c.getInt(11) == 1,
            moodCustom = c.getString(12) ?: ""
        )
    }

    /** Timeline order: by the day the entry is about, newest first. */
    fun listNotes(): List<Note> {
        val out = mutableListOf<Note>()
        readableDatabase.query("entries", null, "deleted_at = 0", null, null, null,
            "entry_date DESC, id DESC").use { c ->
            while (c.moveToNext()) out.add(readNote(c))
        }
        return out
    }

    /** Every entry including the trash: used to keep media files that are still referenced. */
    fun listAllNotes(): List<Note> {
        val out = mutableListOf<Note>()
        readableDatabase.query("entries", null, null, null, null, null, null).use { c ->
            while (c.moveToNext()) out.add(readNote(c))
        }
        return out
    }

    /** Trashed entries with the time they were deleted, most recently deleted first. */
    fun listTrash(): List<Pair<Note, Long>> {
        val out = mutableListOf<Pair<Note, Long>>()
        readableDatabase.query("entries", null, "deleted_at > 0", null, null, null,
            "deleted_at DESC").use { c ->
            val di = c.getColumnIndexOrThrow("deleted_at")
            while (c.moveToNext()) out.add(readNote(c) to c.getLong(di))
        }
        return out
    }

    fun trashNote(id: Long) {
        writableDatabase.execSQL("UPDATE entries SET deleted_at = ? WHERE id = ?",
            arrayOf<Any>(System.currentTimeMillis(), id))
    }

    fun restoreNote(id: Long) {
        writableDatabase.execSQL("UPDATE entries SET deleted_at = 0 WHERE id = ?", arrayOf<Any>(id))
    }

    fun emptyTrash() {
        writableDatabase.delete("entries", "deleted_at > 0", null)
    }

    fun noteById(id: Long): Note? {
        readableDatabase.query("entries", null, "id = ?", arrayOf(id.toString()), null, null, null).use { c ->
            return if (c.moveToFirst()) readNote(c) else null
        }
    }

    private fun values(n: Note, json: String = n.blocksJson()) = ContentValues().apply {
        put("title", n.title); put("blocks", json)
        put("created", n.created); put("updated", n.updated)
        put("entry_date", n.entryDate)
        put("mood", n.mood); put("loc_label", n.locLabel)
        put("lat", n.lat); put("lon", n.lon)
        put("has_loc", if (n.hasLoc) 1 else 0)
        put("favorite", if (n.favorite) 1 else 0)
        put("mood_custom", n.moodCustom)
    }

    fun insertNote(n: Note, json: String = n.blocksJson()): Long {
        val r = writableDatabase.insert("entries", null, values(n, json))
        // -1 means the insert failed: keep id 0 so the entry is still "new" and a later save retries
        if (r > 0) n.id = r
        return r
    }

    fun updateNote(n: Note, json: String = n.blocksJson()) {
        writableDatabase.update("entries", values(n, json), "id = ?", arrayOf(n.id.toString()))
    }

    /** Only the favourite flag: never rewrites the entry's content. */
    fun setFavorite(id: Long, fav: Boolean) {
        writableDatabase.execSQL("UPDATE entries SET favorite = ? WHERE id = ?",
            arrayOf<Any>(if (fav) 1 else 0, id))
    }

    fun deleteNote(id: Long) {
        writableDatabase.delete("entries", "id = ?", arrayOf(id.toString()))
    }

    /** Set of (year, dayOfYear) pairs packed as year*1000+doy, for calendar dots. */
    fun daysWithEntries(): Map<Int, String> {
        val out = mutableMapOf<Int, String>()
        readableDatabase.rawQuery("SELECT entry_date, mood, mood_custom FROM entries WHERE deleted_at = 0 ORDER BY entry_date DESC", null).use { c ->
            val cal = Calendar.getInstance()
            while (c.moveToNext()) {
                cal.timeInMillis = c.getLong(0)
                val k = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
                val em = (c.getString(2) ?: "").ifEmpty { Moods.emoji(c.getInt(1)) }
                // keep the first entry that has an emoji; "" means none yet
                if (em.isNotEmpty() || k !in out) { if (out[k].isNullOrEmpty()) out[k] = em }
            }
        }
        return out
    }

    /** Entries whose entryDate falls on the given day (local time). */
    fun entriesOnDay(cal: Calendar): List<Note> {
        val start = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        // next local midnight, not start + 24h: a day is 23 or 25 hours long when the clock changes
        val end = Calendar.getInstance().apply { timeInMillis = start; add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
        val out = mutableListOf<Note>()
        readableDatabase.query("entries", null, "deleted_at = 0 AND entry_date >= ? AND entry_date < ?",
            arrayOf(start.toString(), end.toString()), null, null, "entry_date DESC").use { c ->
            while (c.moveToNext()) out.add(readNote(c))
        }
        return out
    }

    /** Entries of the month containing [cal], newest first. */
    fun entriesInMonth(cal: Calendar): List<Note> {
        val a = (cal.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val b = (a.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
        val out = mutableListOf<Note>()
        readableDatabase.query("entries", null, "deleted_at = 0 AND entry_date >= ? AND entry_date < ?",
            arrayOf(a.timeInMillis.toString(), b.timeInMillis.toString()), null, null, "entry_date DESC").use { c ->
            while (c.moveToNext()) out.add(readNote(c))
        }
        return out
    }

    companion object {
        const val DB_NAME = "yawmiyat.db"
        @Volatile private var inst: Db? = null
        fun get(c: Context): Db = inst ?: synchronized(this) {
            inst ?: Db(c.applicationContext).also { inst = it }
        }

        /** Close and drop the singleton so the database file can be replaced
         *  (backup restore). The next get() reopens the file. */
        @Synchronized fun closeInstance() {
            try { inst?.close() } catch (_: Exception) {}
            inst = null
        }
    }
}
