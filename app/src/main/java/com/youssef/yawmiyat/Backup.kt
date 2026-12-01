package com.youssef.yawmiyat

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One-file backup of the whole journal: the SQLite database plus every media
 *  attachment, zipped to a place the user picks. Restore replaces everything,
 *  behind a confirmation, and never leaves the journal half-replaced: the new
 *  data is checked and staged first, and the current data is only swapped out
 *  once the staged copy is complete. */
object Backup {

    private const val DB_ENTRY = "yawmiyat.db"

    /** The database version this build understands (see [Db]). A newer backup is refused. */
    private const val MAX_DB_VERSION = 4

    fun export(ctx: Context, uri: Uri): Boolean {
        return try {
            // move everything still in the write-ahead log into the main file, so the
            // single-file copy below holds every entry (the db may run in WAL mode)
            try {
                Db.get(ctx).writableDatabase.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            } catch (_: Exception) {}
            val dbFile = ctx.getDatabasePath(Db.DB_NAME)
            ctx.contentResolver.openOutputStream(uri, "wt")?.use { os ->
                ZipOutputStream(os.buffered()).use { z ->
                    if (dbFile.exists()) {
                        z.putNextEntry(ZipEntry(DB_ENTRY))
                        dbFile.inputStream().use { it.copyTo(z) }
                        z.closeEntry()
                    }
                    MediaFiles.dir(ctx).listFiles()?.filter { it.isFile }?.sortedBy { it.name }?.forEach { f ->
                        z.putNextEntry(ZipEntry("media/" + f.name))
                        try {
                            f.inputStream().use { it.copyTo(z) }
                        } finally {
                            z.closeEntry()
                        }
                    }
                }
            } ?: return false
            true
        } catch (_: Exception) {
            false
        }
    }

    /** A backup database is accepted only when it opens, passes SQLite's own check,
     *  has the entries table and is not newer than this build. */
    private fun dbLooksValid(f: File): Boolean {
        var db: SQLiteDatabase? = null
        return try {
            db = SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY)
            if (db.version > MAX_DB_VERSION) return false
            val ok = db.rawQuery("PRAGMA quick_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
            if (!ok) return false
            db.rawQuery("SELECT count(*) FROM sqlite_master WHERE type='table' AND name='entries'", null)
                .use { it.moveToFirst() && it.getInt(0) == 1 }
        } catch (_: Exception) {
            false
        } finally {
            try { db?.close() } catch (_: Exception) {}
        }
    }

    fun restore(ctx: Context, uri: Uri): Boolean {
        val tmp = File(ctx.cacheDir, "restore-${System.currentTimeMillis()}")
        return try {
            tmp.mkdirs()
            var sawDb = false
            ctx.contentResolver.openInputStream(uri)?.use { ins ->
                ZipInputStream(ins.buffered()).use { z ->
                    var e = z.nextEntry
                    while (e != null) {
                        val name = e.name
                        // only our own layout is accepted: the db file and media/<file>
                        val isMedia = name.startsWith("media/") && !name.contains("..") &&
                            name.length > 6 && name.indexOf('/', 6) < 0
                        if (!e.isDirectory && (name == DB_ENTRY || isMedia)) {
                            val out = File(tmp, name)
                            out.parentFile?.mkdirs()
                            out.outputStream().use { z.copyTo(it) }
                            if (name == DB_ENTRY) sawDb = true
                        }
                        z.closeEntry()
                        e = z.nextEntry
                    }
                }
            } ?: return false
            val stagedDb = File(tmp, DB_ENTRY)
            if (!sawDb || !dbLooksValid(stagedDb)) return false

            // stage next to the live files first: a failed copy leaves the journal as it was
            val dbFile = ctx.getDatabasePath(Db.DB_NAME)
            dbFile.parentFile?.mkdirs()
            val newDb = File(dbFile.path + ".restore")
            stagedDb.copyTo(newDb, overwrite = true)

            val mediaDir = MediaFiles.dir(ctx)
            val newMedia = File(mediaDir.parentFile, "media.restore")
            val oldMedia = File(mediaDir.parentFile, "media.old")
            newMedia.deleteRecursively(); oldMedia.deleteRecursively()
            newMedia.mkdirs()
            File(tmp, "media").listFiles()?.forEach { f -> f.copyTo(File(newMedia, f.name), overwrite = true) }

            // point of no return: swap in, keeping the old media until the db is in place
            Db.closeInstance()
            Mentions.invalidate()
            if (!mediaDir.renameTo(oldMedia)) { newDb.delete(); newMedia.deleteRecursively(); return false }
            File(dbFile.path + "-wal").delete()
            File(dbFile.path + "-shm").delete()
            val swapped = newDb.renameTo(dbFile) && newMedia.renameTo(mediaDir)
            if (!swapped) {
                // put the previous media back; the old database file was not touched unless the rename ran
                newMedia.deleteRecursively()
                mediaDir.deleteRecursively()
                oldMedia.renameTo(mediaDir)
                newDb.delete()
                return false
            }
            oldMedia.deleteRecursively()
            true
        } catch (_: Exception) {
            false
        } finally {
            tmp.deleteRecursively()
        }
    }
}
