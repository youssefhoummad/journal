package com.youssef.yawmiyat

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/** Recycle bin: deleted entries wait here until restored or deleted for good. */
class TrashActivity : BaseActivity() {
    private lateinit var list: LinearLayout
    private lateinit var emptyView: TextView
    private lateinit var emptyAll: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@TrashActivity, R.color.window_bg))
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
            setColorFilter(ContextCompat.getColor(this@TrashActivity, R.color.icon_main))
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        bar.addView(TextView(this).apply {
            setText(R.string.trash)
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@TrashActivity, R.color.title_text))
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        emptyAll = TextView(this).apply {
            setText(R.string.trash_empty_all)
            textSize = 13.5f
            setTextColor(ContextCompat.getColor(this@TrashActivity, R.color.red_record))
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { confirm(R.string.trash_empty_confirm) { act { it.emptyTrash() } } }
        }
        bar.addView(emptyAll)
        root.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)))

        emptyView = TextView(this).apply {
            setText(R.string.trash_empty)
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@TrashActivity, R.color.text_faint))
            setPadding(0, dp(60), 0, 0)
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
        load()
    }

    private fun confirm(msg: Int, ok: () -> Unit) {
        val d = AlertDialog.Builder(this).setMessage(msg)
            .setPositiveButton(R.string.trash_purge) { _, _ -> ok() }
            .setNegativeButton(R.string.cancel, null).show()
        Accent.tintDialog(d)
    }

    private fun act(work: (Db) -> Unit) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val db = Db.get(this@TrashActivity)
                work(db)
                MediaFiles.gc(this@TrashActivity, db)
            }
            load()
        }
    }

    private fun load() {
        lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) { Db.get(this@TrashActivity).listTrash() }
            while (list.childCount > 1) list.removeViewAt(1)
            emptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            emptyAll.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
            items.forEach { (n, at) -> list.addView(card(n, at)) }
            FontScale.applyTree(this@TrashActivity, list)
        }
    }

    private fun card(n: Note, deletedAt: Long): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.settings_card_bg)
            setPadding(dp(18), dp(16), dp(18), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(12) }
        }
        c.addView(TextView(this).apply {
            text = n.title.ifBlank { getString(R.string.untitled) }
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@TrashActivity, R.color.text_main))
        })
        val pv = n.preview()
        if (pv.isNotBlank()) c.addView(TextView(this).apply {
            text = pv
            textSize = 13.5f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(ContextCompat.getColor(this@TrashActivity, R.color.text_secondary))
            setPadding(0, dp(4), 0, 0)
        })
        c.addView(TextView(this).apply {
            text = getString(R.string.trash_deleted_on, Fmt.dayMonth(deletedAt))
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@TrashActivity, R.color.text_faint))
            setPadding(0, dp(6), 0, 0)
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        fun btn(res: Int, color: Int, onClick: () -> Unit) = TextView(this).apply {
            setText(res)
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@TrashActivity, color))
            setBackgroundResource(R.drawable.tab_ripple)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { onClick() }
        }
        row.addView(btn(R.string.trash_restore, R.color.accent_sage) { act { it.restoreNote(n.id) } })
        row.addView(btn(R.string.trash_purge, R.color.red_record) {
            confirm(R.string.trash_purge_confirm) { act { it.deleteNote(n.id) } }
        })
        c.addView(row)
        return c
    }
}
