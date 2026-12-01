package com.youssef.yawmiyat

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/** Monthly calendar with small dots on days that have entries, per the report's
 *  screen 5. Selecting a day shows its entries below; no stats, no streaks. */
class CalendarFragment : Fragment(), Reloadable {

    private val shown = Calendar.getInstance()     // month on screen
    private val selected = Calendar.getInstance()  // day on screen
    private var daysWithEntries: Map<Int, String> = emptyMap()
    private lateinit var grid: LinearLayout
    private var dayFilter = false
    private lateinit var monthTitle: TextView
    private lateinit var dayTitle: TextView
    private lateinit var dayEmpty: TextView
    private lateinit var adapter: EntryAdapter

    override fun onCreateView(inf: LayoutInflater, parent: ViewGroup?, state: Bundle?): View =
        MaxWidthFrame.wrap(inf.context, inf.inflate(R.layout.fragment_calendar, parent, false), R.dimen.content_max_w)

    override fun onViewCreated(v: View, state: Bundle?) {
        grid = v.findViewById(R.id.calGrid)
        monthTitle = v.findViewById(R.id.calMonth)
        dayTitle = v.findViewById(R.id.dayTitle)
        dayEmpty = v.findViewById(R.id.dayEmpty)
        adapter = EntryAdapter(viewLifecycleOwner) { n -> (activity as? MainActivity)?.openEntry(n.id) }
        val rv = v.findViewById<RecyclerView>(R.id.dayRecycler)
        rv.layoutManager = LinearLayoutManager(requireContext())   // the day list is a single column even on tablets
        rv.adapter = adapter

        if (resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_LTR) {
            // first button sits on the left in LTR: previous month points left
            v.findViewById<ImageButton>(R.id.calPrev).rotation = -90f
            v.findViewById<ImageButton>(R.id.calNext).rotation = 90f
        }
        v.findViewById<ImageButton>(R.id.calPrev).setOnClickListener {
            shown.add(Calendar.MONTH, -1); dayFilter = false; buildGrid(); loadDay()
        }
        v.findViewById<ImageButton>(R.id.calNext).setOnClickListener {
            shown.add(Calendar.MONTH, 1); dayFilter = false; buildGrid(); loadDay()
        }
        v.findViewById<View>(R.id.btnAddDay).setOnClickListener {
            (activity as? MainActivity)?.openEditor(0L, true, (if (dayFilter) selected else Calendar.getInstance()).timeInMillis)
        }
        reload()
    }

    override fun reload() {
        val ctx = context ?: return
        lifecycleScope.launch {
            daysWithEntries = withContext(Dispatchers.IO) { Db.get(ctx).daysWithEntries() }
            buildGrid()
            loadDay()
        }
    }

    private fun pack(c: Calendar) = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)

    private fun buildGrid() {
        val ctx = context ?: return
        monthTitle.text = Fmt.monthYear(shown)
        grid.removeAllViews()
        val d = resources.displayMetrics.density
        val rowH = resources.getDimensionPixelSize(R.dimen.cal_row_h)

        fun newRow(h: Int): LinearLayout {
            val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            grid.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h))
            return r
        }
        fun cellLp() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)

        // weekday header: Saturday first, as in the mockups
        val ws = Prefs.weekStart(ctx)
        val allNames = Fmt.weekdayLetters()   // Sunday..Saturday
        val names = List(7) { allNames[(ws - 1 + it) % 7] }
        val head = newRow((26 * d).toInt())
        for (nme in names) {
            head.addView(TextView(ctx).apply {
                text = nme
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, R.color.text_faint))
                gravity = Gravity.CENTER
            }, cellLp())
        }

        val first = (shown.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
        val offset = (first.get(Calendar.DAY_OF_WEEK) - ws + 7) % 7
        val days = shown.getActualMaximum(Calendar.DAY_OF_MONTH)
        val totalCells = ((offset + days + 6) / 7) * 7   // up to 6 full week rows
        val today = Calendar.getInstance()
        var row = head
        for (i in 0 until totalCells) {
            if (i % 7 == 0) row = newRow(rowH)
            val day = i - offset + 1
            if (day < 1 || day > days) { row.addView(View(ctx), cellLp()); continue }
            val c = (shown.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, day) }
            val isSel = dayFilter && pack(c) == pack(selected)
            val has = pack(c) in daysWithEntries
            val dayEmoji = daysWithEntries[pack(c)] ?: ""
            val cell = LayoutInflater.from(ctx).inflate(R.layout.item_day_cell, row, false)
            val num = cell.findViewById<TextView>(R.id.dayNum)
            val dot = cell.findViewById<TextView>(R.id.dayDot)
            num.text = day.toString()
            num.setTextColor(ContextCompat.getColor(ctx, when {
                isSel -> R.color.chip_text_sel
                pack(c) == pack(today) -> R.color.accent_sage
                else -> R.color.text_main
            }))
            if (isSel) {
                num.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ContextCompat.getColor(ctx, R.color.accent_sage))
                }
            }
            dot.text = if (dayEmoji.isNotEmpty()) dayEmoji else Moods.PLACEHOLDER
            dot.alpha = if (dayEmoji.isNotEmpty()) 1f else 0.3f
            dot.visibility = if (has) View.VISIBLE else View.INVISIBLE
            cell.setOnClickListener {
                if (dayFilter && pack(c) == pack(selected)) dayFilter = false
                else { selected.timeInMillis = c.timeInMillis; dayFilter = true }
                buildGrid()
                loadDay()
            }
            row.addView(cell, cellLp())
        }
    }

    private fun loadDay() {
        val ctx = context ?: return
        dayTitle.text = if (dayFilter) Fmt.dayMonth(selected.timeInMillis)
            else getString(R.string.month_entries_fmt, Fmt.monthYear(shown))
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                if (dayFilter) Db.get(ctx).entriesOnDay(selected) else Db.get(ctx).entriesInMonth(shown)
            }
            adapter.submit(list)
            dayEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }
    }
}
