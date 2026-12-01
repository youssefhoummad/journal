package com.youssef.yawmiyat

import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Read-only entry screen (report's screen 4): title, date, mood, blocks,
 *  location chip; actions favorite / edit / share, delete and export in the
 *  overflow. */
class EntryViewActivity : BaseActivity() {

    private var id: Long = 0
    private var note: Note? = null
    private var player: android.media.MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(MaxWidthFrame.wrap(this, layoutInflater.inflate(R.layout.activity_view, null), R.dimen.editor_max_w))
        id = intent.getLongExtra("note_id", 0L)
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnMore).setOnClickListener { confirmDelete() }
        findViewById<View>(R.id.actionFavorite).setOnClickListener { toggleFavorite() }
        findViewById<View>(R.id.actionEdit).setOnClickListener {
            startActivity(Intent(this, EditorActivity::class.java).putExtra("note_id", id))
        }
        findViewById<View>(R.id.actionShare).setOnClickListener { share() }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val n = withContext(Dispatchers.IO) { Db.get(this@EntryViewActivity).noteById(id) }
            if (n == null) { finish(); return@launch }
            note = n
            render(n)
        }
    }

    private fun render(n: Note) {
        val title = findViewById<TextView>(R.id.viewTitle)
        title.text = n.title
        title.visibility = if (n.title.isBlank()) View.GONE else View.VISIBLE
        title.textSize = FontScale.cardTitle(this) + 4f

        val dateLine = findViewById<TextView>(R.id.viewDate)
        val moodEm = Moods.display(n)
        dateLine.text = Fmt.entryFull(n.entryDate)
        val mv = findViewById<TextView>(R.id.viewMood)
        mv.text = moodEm
        mv.visibility = if (moodEm.isNotEmpty()) View.VISIBLE else View.GONE

        val loc = findViewById<TextView>(R.id.viewLoc)
        if (n.hasLoc) {
            loc.visibility = View.VISIBLE
            loc.text = "📍 " + n.locLabel.ifBlank { getString(R.string.location_default) }
            loc.setOnClickListener {
                val dlg = androidx.appcompat.app.AlertDialog.Builder(this)
                    .setItems(arrayOf(getString(R.string.loc_open_maps))) { _, _ -> MapsOpen.open(this, n) }
                    .show()
                Accent.tintDialog(dlg)
            }
        } else loc.visibility = View.GONE

        refreshFav(n)
        renderBlocks(n)
    }

    private fun refreshFav(n: Note) {
        val iv = findViewById<ImageView>(R.id.favIcon)
        iv.setImageResource(if (n.favorite) R.drawable.ic_heart_filled else R.drawable.ic_heart)
        iv.setColorFilter(ContextCompat.getColor(this,
            if (n.favorite) R.color.red_record else R.color.icon_main))
    }

    private fun renderBlocks(n: Note) {
        val box = findViewById<LinearLayout>(R.id.viewBlocks)
        box.removeAllViews()
        val d = resources.displayMetrics.density
        n.blocks.forEach { b ->
            when (b) {
                is Block.Text -> {
                    if (b.text.isBlank()) return@forEach
                    val tv = TextView(this)
                    tv.text = styled(b)
                    tv.movementMethod = android.text.method.LinkMovementMethod.getInstance()
                    tv.setTextColor(ContextCompat.getColor(this, R.color.text_main))
                    var flags = tv.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                    if (b.strike) flags = flags or Paint.STRIKE_THRU_TEXT_FLAG
                    tv.paintFlags = flags
                    tv.textSize = if (b.heading > 0) FontScale.body(this) + FontScale.headingDelta(b.heading)
                        else FontScale.body(this)
                    val style = when {
                        (b.heading > 0 || b.bold) && b.italic -> Typeface.BOLD_ITALIC
                        b.heading > 0 || b.bold -> Typeface.BOLD
                        b.italic -> Typeface.ITALIC
                        else -> Typeface.NORMAL
                    }
                    tv.setTypeface(FontScale.typeface(this) ?: Typeface.DEFAULT, style)
                    tv.setLineSpacing(0f, 1.55f)
                    if (b.quote) {
                        val qd = ContextCompat.getDrawable(this, R.drawable.quote_bg) as android.graphics.drawable.LayerDrawable
                        qd.mutate()
                        qd.getDrawable(0).setTint(Accent.current(this))
                        tv.background = qd
                        tv.setPaddingRelative((14 * d).toInt() + 3, (6 * d).toInt(),
                            tv.paddingEnd, (6 * d).toInt())
                    }
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    lp.bottomMargin = (14 * d).toInt()
                    if (b.heading > 0) lp.topMargin = (14 * d).toInt()
                    tv.layoutParams = lp
                    box.addView(tv)
                }
                is Block.Checklist -> {
                    b.items.forEachIndexed { i, item ->
                        if (item.text.isBlank()) return@forEachIndexed
                        val row = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                        }
                        val marker = TextView(this).apply {
                            text = when (b.kind) {
                                Block.Checklist.KIND_BULLET -> "•"
                                Block.Checklist.KIND_NUMBER -> "${i + 1}."
                                else -> if (item.done) "☑" else "☐"
                            }
                            textSize = FontScale.body(this@EntryViewActivity)
                            setTextColor(ContextCompat.getColor(this@EntryViewActivity, R.color.text_secondary))
                            setPadding(0, 0, (10 * d).toInt(), 0)
                        }
                        row.addView(marker)
                        row.addView(TextView(this).apply {
                            text = item.text
                            textSize = FontScale.body(this@EntryViewActivity)
                            setTextColor(ContextCompat.getColor(this@EntryViewActivity,
                                if (item.done && b.kind == Block.Checklist.KIND_CHECK) R.color.text_faint
                                else R.color.text_main))
                            if (item.done && b.kind == Block.Checklist.KIND_CHECK) {
                                paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                            }
                        })
                        val lp = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        lp.bottomMargin = (8 * d).toInt()
                        row.layoutParams = lp
                        box.addView(row)
                    }
                }
                is Block.Image -> {
                    val card = layoutInflater.inflate(R.layout.block_image, box, false)
                    val iv = card.findViewById<ImageView>(R.id.blockImage)
                    card.post {
                        val cw = box.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
                        val lp = card.layoutParams as LinearLayout.LayoutParams
                        lp.width = when (b.size) {
                            1 -> (cw * 0.65f).toInt()
                            2 -> (cw * 0.40f).toInt()
                            else -> LinearLayout.LayoutParams.MATCH_PARENT
                        }
                        lp.gravity = Gravity.CENTER_HORIZONTAL
                        card.layoutParams = lp
                    }
                    val w = resources.displayMetrics.widthPixels
                    lifecycleScope.launch {
                        val bmp = withContext(Dispatchers.IO) {
                            MediaFiles.thumb(this@EntryViewActivity, b.path, w)
                        }
                        if (bmp != null) iv.setImageBitmap(bmp)
                    }
                    iv.setOnClickListener { openImage(b.path) }
                    box.addView(card)
                }
                is Block.Album -> {
                    if (b.paths.isNotEmpty()) {
                        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT)
                        lp.bottomMargin = (14 * d).toInt()
                        box.addView(AlbumView.build(this, lifecycleScope, b.paths, false,
                            resources.displayMetrics.widthPixels - (48 * d).toInt(),
                            { openImage(it) }, {}, null), lp)
                    }
                }
                is Block.Audio -> {
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setBackgroundResource(R.drawable.chip_bg)
                        setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
                    }
                    val btn = ImageButton(this).apply {
                        setImageResource(R.drawable.ic_play)
                        setColorFilter(ContextCompat.getColor(this@EntryViewActivity, R.color.icon_main))
                        setBackgroundResource(android.R.color.transparent)
                    }
                    val label = TextView(this).apply {
                        text = "${getString(R.string.audio_clip)} · ${Fmt.duration(b.durationMs)}"
                        setTextColor(ContextCompat.getColor(this@EntryViewActivity, R.color.text_main))
                        textSize = 14f
                        setPadding((10 * d).toInt(), 0, 0, 0)
                    }
                    btn.setOnClickListener { togglePlay(b.path, btn) }
                    row.addView(btn)
                    row.addView(label)
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    lp.bottomMargin = (14 * d).toInt()
                    row.layoutParams = lp
                    box.addView(row)
                }
            }
        }
    }

    private fun styled(b: Block.Text): CharSequence {
        val ss = SpannableString(b.text)
        val len = b.text.length
        for (r in b.spans) {
            val a = r.start.coerceIn(0, len)
            val z = r.end.coerceIn(0, len)
            if (z <= a) continue
            when (r.kind) {
                InlineStyles.BOLD -> ss.setSpan(StyleSpan(Typeface.BOLD), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                InlineStyles.ITALIC -> ss.setSpan(StyleSpan(Typeface.ITALIC), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                InlineStyles.STRIKE -> ss.setSpan(StrikethroughSpan(), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                InlineStyles.UNDERLINE -> ss.setSpan(UnderlineSpan(), a, z, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        Mentions.decorate(this, ss, b.spans) { k, i -> Mentions.open(this, k, i) }
        return ss
    }

    private fun togglePlay(path: String, btn: ImageButton) {
        if (player != null) {
            stopPlayer()
            btn.setImageResource(R.drawable.ic_play)
            return
        }
        var p: android.media.MediaPlayer? = null
        try {
            p = android.media.MediaPlayer()
            p.setDataSource(MediaFiles.file(this, path).absolutePath)
            p.prepare()
            p.start()
            player = p
            btn.setImageResource(R.drawable.ic_pause)
            p.setOnCompletionListener {
                stopPlayer()
                btn.setImageResource(R.drawable.ic_play)
            }
        } catch (_: Exception) {
            // a missing or unreadable clip must not leak the player
            try { p?.release() } catch (_: Exception) {}
            player = null
        }
    }

    private fun stopPlayer() {
        try { player?.stop() } catch (_: Exception) {}
        player?.release()
        player = null
    }

    private fun openImage(path: String) {
        try {
            val n = (note ?: return)
            val album = n.blocks.filterIsInstance<Block.Album>().firstOrNull { path in it.paths }
            val list = album?.paths?.toTypedArray() ?: arrayOf(path)
            startActivity(Intent(this, PhotoPagerActivity::class.java)
                .putExtra("paths", list).putExtra("index", list.indexOf(path).coerceAtLeast(0)))
        } catch (_: Exception) {}
    }

    private fun toggleFavorite() {
        val n = note ?: return
        n.favorite = !n.favorite
        val nid = n.id
        val fav = n.favorite
        // flag only: the entry's content is never rewritten from this read-only screen
        NoteSaver.executor.execute { try { Db.get(applicationContext).setFavorite(nid, fav) } catch (_: Exception) {} }
        refreshFav(n)
    }

    private fun share() {
        val n = note ?: return
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            if (n.title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, n.title)
            putExtra(Intent.EXTRA_TEXT, Markdown.toMarkdown(n))
        }
        startActivity(Intent.createChooser(i, getString(R.string.action_share)))
    }

    private fun confirmDelete() {
        val d = androidx.appcompat.app.AlertDialog.Builder(this)
            .setMessage(R.string.trash_move_confirm)
            .setPositiveButton(R.string.trash_move) { _, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    val db = Db.get(this@EntryViewActivity)
                    db.trashNote(id)
                    withContext(Dispatchers.Main) { finish() }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        Accent.tintDialog(d)
    }

    override fun onPause() {
        super.onPause()
        stopPlayer()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopPlayer()
    }
}
