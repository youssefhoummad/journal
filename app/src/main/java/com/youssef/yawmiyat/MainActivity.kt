package com.youssef.yawmiyat

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.floatingactionbutton.FloatingActionButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Shell with the four tabs of the report: Home (timeline), Calendar, Search,
 *  Settings, and the central + button that opens the editor on today's entry. */
class MainActivity : BaseActivity() {

    private var currentTab = 0
    private val tabs = listOf("home", "calendar", "search", "settings")
    /** Tabs visited before the current one, so Back returns to the previous page. */
    private val history = ArrayList<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        if (savedInstanceState != null) {
            currentTab = savedInstanceState.getInt("tab", 0)
            savedInstanceState.getIntArray("hist")?.let { history.addAll(it.toList()) }
        }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (history.isNotEmpty()) {
                    select(history.removeAt(history.size - 1), false)
                } else if (currentTab != 0) {
                    select(0, false)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        // collect orphaned media at startup (crash/interrupted save leftovers);
        // gc never touches files younger than 10 minutes
        lifecycleScope.launch(Dispatchers.IO) { MediaFiles.gc(this@MainActivity, Db.get(this@MainActivity)) }

        findViewById<View>(R.id.tabHome).setOnClickListener { select(0) }
        findViewById<View>(R.id.tabCalendar).setOnClickListener { select(1) }
        findViewById<View>(R.id.tabSearch).setOnClickListener { select(2) }
        findViewById<View>(R.id.tabSettings).setOnClickListener { select(3) }

        val fab = findViewById<FloatingActionButton>(R.id.fab)
        fab.setOnClickListener { openEditor(0L, true, System.currentTimeMillis()) }

        if (savedInstanceState == null) select(0) else highlight(currentTab)

        // bottom bar sits under the keyboard: hide it while the keyboard is open
        val root = window.decorView
        val bar = findViewById<View>(R.id.bottomBar)
        val barW = resources.getDimensionPixelSize(R.dimen.bottom_bar_w)
        if (barW > 0) {
            val lp = bar.layoutParams as android.widget.FrameLayout.LayoutParams
            lp.width = barW
            lp.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
            bar.layoutParams = lp
        }
        val container = findViewById<View>(R.id.fragmentContainer)
        val padBottom = container.paddingBottom
        root.viewTreeObserver.addOnGlobalLayoutListener {
            val r = android.graphics.Rect()
            root.getWindowVisibleDisplayFrame(r)
            val kb = root.rootView.height - r.bottom > root.rootView.height * 0.15f
            val v = if (kb) View.GONE else View.VISIBLE
            if (bar.visibility != v) {
                bar.visibility = v
                fab.visibility = v
                container.setPadding(container.paddingLeft, container.paddingTop, container.paddingRight, if (kb) 0 else padBottom)
            }
        }
    }

    private fun fragmentFor(tab: Int): Fragment = when (tab) {
        1 -> CalendarFragment()
        2 -> SearchFragment()
        3 -> SettingsFragment()
        else -> HomeFragment()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", currentTab)
        outState.putIntArray("hist", history.toIntArray())
    }

    fun select(tab: Int, push: Boolean = true) {
        if (push && tab != currentTab) {
            history.remove(tab)
            history.add(currentTab)
        }
        currentTab = tab
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragmentFor(tab), tabs[tab])
            .commit()
        highlight(tab)
    }

    private fun highlight(tab: Int) {
        val rows = listOf(R.id.tabHome, R.id.tabCalendar, R.id.tabSearch, R.id.tabSettings)
        val icons = listOf(R.id.tabHomeIcon, R.id.tabCalendarIcon, R.id.tabSearchIcon, R.id.tabSettingsIcon)
        val labels = listOf(R.id.tabHomeLabel, R.id.tabCalendarLabel, R.id.tabSearchLabel, R.id.tabSettingsLabel)
        val active = ContextCompat.getColor(this, R.color.accent_sage)
        val inactive = ContextCompat.getColor(this, R.color.text_faint)
        rows.forEachIndexed { i, _ ->
            findViewById<ImageButton>(icons[i]).setColorFilter(if (i == tab) active else inactive)
            findViewById<TextView>(labels[i]).setTextColor(if (i == tab) active else inactive)
        }
    }

    /** Opens the editor: [entryId] 0 = new entry, [day] preselects the entry's
     *  date (used by the calendar's per-day add). */
    fun openEditor(entryId: Long, isNew: Boolean, day: Long) {
        val i = Intent(this, EditorActivity::class.java)
        i.putExtra("note_id", entryId)
        i.putExtra("is_new", isNew)
        i.putExtra("entry_date", day)
        startActivity(i)
    }

    fun openEntry(id: Long) {
        startActivity(Intent(this, EntryViewActivity::class.java).putExtra("note_id", id))
    }

    override fun onResume() {
        super.onResume()
        // entries may have changed in the editor; the visible fragment reloads
        (supportFragmentManager.findFragmentByTag(tabs[currentTab]) as? Reloadable)?.reload()
        FontScale.applyTree(this, window.decorView)
    }
}

interface Reloadable {
    fun reload()
}
