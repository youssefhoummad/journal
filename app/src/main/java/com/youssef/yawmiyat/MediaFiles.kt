package com.youssef.yawmiyat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.util.UUID

object MediaFiles {
    fun dir(c: Context): File = File(c.filesDir, "media").apply { mkdirs() }

    fun file(c: Context, name: String): File = File(dir(c), name)

    fun import(c: Context, uri: Uri): String? {
        val mime = c.contentResolver.getType(uri) ?: ""
        val ext = when {
            mime.contains("png") -> "png"
            mime.contains("webp") -> "webp"
            mime.contains("gif") -> "gif"
            mime.contains("jpeg") || mime.contains("jpg") -> "jpg"
            mime.contains("mpeg") -> "mp3"
            mime.contains("ogg") -> "ogg"
            mime.contains("wav") -> "wav"
            mime.contains("mp4") || mime.contains("m4a") || mime.contains("aac") -> "m4a"
            else -> mime.substringAfter('/', "bin").take(4).ifBlank { "bin" }
        }
        val name = "${UUID.randomUUID()}.$ext"
        return try {
            val input = c.contentResolver.openInputStream(uri) ?: return null
            input.use { ins -> file(c, name).outputStream().use { ins.copyTo(it) } }
            name
        } catch (e: Throwable) {
            // partial copy (full storage, revoked uri, ...) must not stay behind
            file(c, name).delete()
            null
        }
    }

    fun newName(ext: String): String = "${UUID.randomUUID()}.$ext"

    // ---- card thumbnails: memory + disk cache ----
    private val memCache = object : android.util.LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 10).toInt().coerceAtLeast(4 * 1024 * 1024)) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    private fun cardKey(name: String, reqW: Int) = "$name@$reqW"

    /** Already-decoded card thumbnail, if in memory (safe on the main thread). */
    fun cardThumbCached(name: String, reqW: Int): Bitmap? = memCache.get(cardKey(name, reqW))

    /** Card thumbnail: memory, then a small JPEG on disk, then a one-time downsampled decode of the original. Call off the main thread. */
    fun cardThumb(c: Context, name: String, reqW: Int): Bitmap? {
        val key = cardKey(name, reqW)
        memCache.get(key)?.let { return it }
        val src = file(c, name)
        if (!src.exists()) return null
        val dir = java.io.File(c.cacheDir, "thumbs").apply { mkdirs() }
        val f = java.io.File(dir, key.replace('/', '_') + ".jpg")
        var bmp: Bitmap? = null
        if (f.exists() && f.lastModified() >= src.lastModified()) {
            bmp = try { BitmapFactory.decodeFile(f.absolutePath) } catch (_: Throwable) { null }
        }
        if (bmp == null) {
            bmp = try { thumb(c, name, reqW) } catch (_: Throwable) { null }
            if (bmp != null) {
                try { java.io.FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) } } catch (_: Throwable) {}
            }
        }
        if (bmp != null) memCache.put(key, bmp)
        return bmp
    }

    /** Decoded, EXIF-rotated bitmap at about [reqW] px. Never throws: a corrupt file or
     *  an out-of-memory decode simply gives null (the caller shows no picture). */
    fun thumb(c: Context, name: String, reqW: Int): Bitmap? =
        try { thumbUnsafe(c, name, reqW) } catch (_: Throwable) { null }

    private fun thumbUnsafe(c: Context, name: String, reqW: Int): Bitmap? {
        val f = file(c, name)
        if (!f.exists()) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, opts)
        var sample = 1
        while (opts.outWidth / (sample * 2) >= reqW && opts.outHeight / (sample * 2) >= reqW) sample *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = BitmapFactory.decodeFile(f.absolutePath, o2) ?: return null
        try {
            val exif = ExifInterface(f.absolutePath)
            val deg = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (deg != 0f) {
                val m = Matrix().apply { postRotate(deg) }
                val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (rotated !== bmp) { bmp.recycle(); bmp = rotated }
            }
        } catch (_: Exception) {}
        return bmp
    }

    /** Card thumbnails are cached per source file under cacheDir/thumbs: drop the
     *  entries whose photo or drawing is gone, so the cache cannot grow forever. */
    private fun pruneThumbs(c: Context) {
        val alive = dir(c).listFiles()?.mapTo(HashSet<String>()) { it.name } ?: return
        java.io.File(c.cacheDir, "thumbs").listFiles()?.forEach { f ->
            val src = f.name.substringBefore('@')
            if (src.isNotEmpty() && src !in alive) f.delete()
        }
    }

    fun gc(c: Context, db: Db) {
        try {
            val used = mutableSetOf<String>()
            db.listAllNotes().forEach { n ->
                n.blocks.forEach { b ->
                    when (b) {
                        is Block.Image -> used.add(b.path)
                        is Block.Audio -> used.add(b.path)
                        is Block.Album -> used.addAll(b.paths)
                        else -> {}
                    }
                }
            }
            // nothing referenced at all (empty or unreadable journal): never wipe the media then
            if (used.isEmpty()) return
            val files = dir(c).listFiles()?.map { it.name to it.lastModified() } ?: emptyList()
            GcPolicy.deletable(files, used, System.currentTimeMillis()).forEach { file(c, it).delete() }
            pruneThumbs(c)
        } catch (_: Exception) {}
    }
}
