package com.youssef.yawmiyat

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Management of people or tags: list with entry counts, add, rename, merge, delete. Part of the People & Tags feature. */
class MentionsActivity : BaseActivity() {
    private var kind = Mentions.PERSON
    private lateinit var list: LinearLayout
    private lateinit var emptyView: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun col(r: Int) = ContextCompat.getColor(this, r)
    private val prefix get() = if (kind == Mentions.TAG) "#" else "@"

    companion object {
        fun start(ctx: Context, kind: Char) {
            ctx.startActivity(Intent(ctx, MentionsActivity::class.java).putExtra("kind", kind.toString()))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = intent.getStringExtra("kind")?.firstOrNull() ?: Mentions.PERSON
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(col(R.color.window_bg))
            fitsSystemWindows = true
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(10), 0)
        }
        bar.addView(ImageButton(this).apply {
            setBackgroundResource(R.drawable.tab_ripple)
            setImageResource(R.drawable.ic_back)
            setColorFilter(col(R.color.icon_main))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        bar.addView(TextView(this).apply {
            setText(if (kind == Mentions.PERSON) R.string.people_title else R.string.tags_title)
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(col(R.color.title_text))
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(TextView(this).apply {
            setText(R.string.add)
            textSize = 14.5f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(col(R.color.accent_sage))
            setBackgroundResource(R.drawable.tab_ripple)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { askName(R.string.add, "") { n -> doAdd(n) } }
        })
        root.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)))

        emptyView = TextView(this).apply {
            setText(if (kind == Mentions.PERSON) R.string.mention_empty_people else R.string.mention_empty_tags)
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(col(R.color.text_faint))
            setPadding(dp(24), dp(60), dp(24), 0)
            visibility = View.GONE
        }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(24))
        }
        list.addView(emptyView)
        root.addView(ScrollView(this).apply { addView(list) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(MaxWidthFrame.wrap(this, root, R.dimen.content_max_w))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val (names, counts) = withContext(Dispatchers.IO) {
                Mentions.names(this@MentionsActivity, kind) to Mentions.counts(this@MentionsActivity, kind)
            }
            while (list.childCount > 1) list.removeViewAt(1)
            emptyView.visibility = if (names.isEmpty()) View.VISIBLE else View.GONE
            names.entries.forEach { (id, name) -> list.addView(row(id, name, counts[id] ?: 0)) }
            FontScale.applyTree(this@MentionsActivity, list)
        }
    }

    private fun row(id: Long, name: String, count: Int): View {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.settings_card_bg)
            setPadding(dp(18), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(10) }
            foreground = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground)).use { it.getDrawable(0) }
            setOnClickListener { Mentions.open(this@MentionsActivity, kind, id) }
        }
        r.addView(TextView(this).apply {
            text = prefix + name
            textSize = 15.5f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(col(R.color.accent_sage))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(TextView(this).apply {
            text = "$count"
            textSize = 13f
            setTextColor(col(R.color.text_faint))
            setPadding(dp(8), 0, dp(4), 0)
        })
        r.addView(ImageButton(this).apply {
            setBackgroundResource(R.drawable.tab_ripple)
            setImageResource(R.drawable.ic_more)
            setColorFilter(col(R.color.icon_main))
            setOnClickListener { menu(this, id, name) }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        return r
    }

    private fun menu(anchor: View, id: Long, name: String) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, R.string.mention_rename)
        m.menu.add(0, 2, 1, R.string.mention_merge)
        m.menu.add(0, 3, 2, R.string.delete)
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> askName(R.string.mention_rename, name) { n -> doRename(id, n) }
                2 -> askMerge(id, name)
                3 -> confirmDelete(id, name)
            }
            true
        }
        m.show()
    }

    private fun askName(title: Int, initial: String, onOk: (String) -> Unit) {
        val et = EditText(this).apply {
            setText(initial)
            setSelection(text.length)
            hint = getString(if (kind == Mentions.PERSON) R.string.mention_hint_person else R.string.mention_hint_tag)
            setSingleLine()
            setTextColor(col(R.color.text_main))
            setHintTextColor(col(R.color.text_faint))
        }
        val box = LinearLayout(this).apply { setPadding(dp(22), dp(8), dp(22), 0); addView(et, LinearLayout.LayoutParams(-1, -2)) }
        val d = AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton(R.string.save) { _, _ -> onOk(et.text.toString()) }
            .setNegativeButton(R.string.cancel, null).show()
        Accent.tintDialog(d)
        et.requestFocus()
    }

    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_SHORT).show()

    private fun doAdd(name: String) {
        lifecycleScope.launch {
            val clean = Mentions.clean(kind, name)
            val exists = clean != null && Mentions.names(this@MentionsActivity, kind).values.any { it.equals(clean, true) }
            when {
                clean == null -> toast(R.string.mention_invalid)
                exists -> toast(R.string.mention_exists)
                else -> withContext(Dispatchers.IO) { Mentions.add(this@MentionsActivity, kind, clean) }
            }
            load()
        }
    }

    private fun doRename(id: Long, name: String) {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { Mentions.rename(this@MentionsActivity, kind, id, name) }
            if (!ok) toast(if (Mentions.clean(kind, name) == null) R.string.mention_invalid else R.string.mention_exists)
            load()
        }
    }

    private fun askMerge(id: Long, name: String) {
        val others = Mentions.names(this, kind).filterKeys { it != id }
        if (others.isEmpty()) { toast(R.string.mention_merge_none); return }
        val ids = others.keys.toList()
        val labels = others.values.map { prefix + it }.toTypedArray()
        val d = AlertDialog.Builder(this).setTitle(getString(R.string.mention_merge_into, prefix + name))
            .setItems(labels) { _, i ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { Mentions.merge(this@MentionsActivity, kind, id, ids[i]) }
                    load()
                }
            }.setNegativeButton(R.string.cancel, null).show()
        Accent.tintDialog(d)
    }

    private fun confirmDelete(id: Long, name: String) {
        val msg = getString(if (kind == Mentions.PERSON) R.string.mention_delete_person else R.string.mention_delete_tag, prefix + name)
        val d = AlertDialog.Builder(this).setMessage(msg)
            .setPositiveButton(R.string.delete) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { Mentions.delete(this@MentionsActivity, kind, id) }
                    load()
                }
            }.setNegativeButton(R.string.cancel, null).show()
        Accent.tintDialog(d)
    }
}

/** Entries that contain one person or tag (a filtered list, like a search). */
class MentionEntriesActivity : BaseActivity() {
    private lateinit var adapter: EntryAdapter
    private lateinit var emptyView: TextView
    private var kind = Mentions.PERSON
    private var id = 0L

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun col(r: Int) = ContextCompat.getColor(this, r)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = intent.getStringExtra("kind")?.firstOrNull() ?: Mentions.PERSON
        id = intent.getLongExtra("id", 0L)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(col(R.color.window_bg))
            fitsSystemWindows = true
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(16), 0)
        }
        bar.addView(ImageButton(this).apply {
            setBackgroundResource(R.drawable.tab_ripple)
            setImageResource(R.drawable.ic_back)
            setColorFilter(col(R.color.icon_main))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        val title = TextView(this).apply {
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(col(R.color.accent_sage))
            setPadding(dp(8), 0, 0, 0)
            text = (if (kind == Mentions.TAG) "#" else "@") + (Mentions.names(this@MentionEntriesActivity, kind)[this@MentionEntriesActivity.id] ?: "")
        }
        bar.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)))

        emptyView = TextView(this).apply {
            setText(R.string.mention_entries_empty)
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(col(R.color.text_faint))
            setPadding(0, dp(60), 0, 0)
            visibility = View.GONE
        }
        root.addView(emptyView)
        adapter = EntryAdapter(this) { n ->
            startActivity(Intent(this, EntryViewActivity::class.java).putExtra("note_id", n.id))
        }
        val ad = adapter
        val rv = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MentionEntriesActivity)
            this.adapter = ad
            setPadding(dp(12), 0, dp(12), dp(24))
            clipToPadding = false
        }
        root.addView(rv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(MaxWidthFrame.wrap(this, root, R.dimen.content_max_w))
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            val notes = withContext(Dispatchers.IO) { Mentions.notesWith(this@MentionEntriesActivity, kind, id) }
            adapter.submit(notes)
            emptyView.visibility = if (notes.isEmpty()) View.VISIBLE else View.GONE
        }
    }
}
