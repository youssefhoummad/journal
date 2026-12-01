package com.youssef.yawmiyat

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Local text search over titles and content, with the report's direct
 *  filters: all / photos / audio / places / favorites. */
class SearchFragment : Fragment(), Reloadable {

    private var query = ""
    private var filter = 0 // 0 all, 1 photos, 2 audio, 3 places, 4 favorites
    private var all: List<Note> = emptyList()
    private lateinit var adapter: EntryAdapter
    private lateinit var resultsTitle: TextView
    private lateinit var emptyView: TextView
    private lateinit var chips: List<TextView>

    override fun onCreateView(inf: LayoutInflater, parent: ViewGroup?, state: Bundle?): View =
        MaxWidthFrame.wrap(inf.context, inf.inflate(R.layout.fragment_search, parent, false), R.dimen.content_max_w)

    override fun onViewCreated(v: View, state: Bundle?) {
        resultsTitle = v.findViewById(R.id.resultsTitle)
        emptyView = v.findViewById(R.id.emptyView)
        adapter = EntryAdapter(viewLifecycleOwner) { n -> (activity as? MainActivity)?.openEntry(n.id) }
        val rv = v.findViewById<RecyclerView>(R.id.recycler)
        rv.layoutManager = listLayoutManager(requireContext())
        rv.adapter = adapter

        val input = v.findViewById<EditText>(R.id.searchInput)
        input.requestFocus()
        input.postDelayed({
            val imm = context?.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
            imm?.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }, 200)
        input.doAfterTextChanged {
            query = it?.toString() ?: ""
            applyFilter()
        }

        val row = v.findViewById<LinearLayout>(R.id.chipsRow)
        val labels = listOf(R.string.filter_all, R.string.filter_photos, R.string.filter_audio,
            R.string.filter_places, R.string.filter_fav)
        val built = mutableListOf<TextView>()
        labels.forEachIndexed { i, res ->
            val tv = TextView(requireContext()).apply {
                setText(res)
                textSize = 13.5f
                val d = resources.displayMetrics.density
                setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), (8 * d).toInt())
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.marginEnd = (8 * d).toInt()
                layoutParams = lp
                setOnClickListener {
                    filter = i
                    styleChips()
                    applyFilter()
                }
            }
            built.add(tv)
            row.addView(tv)
        }
        chips = built
        styleChips()
        reload()
    }

    private fun styleChips() {
        chips.forEachIndexed { i, tv -> Accent.styleChip(tv, i == filter) }
    }

    override fun reload() {
        val ctx = context ?: return
        lifecycleScope.launch {
            all = withContext(Dispatchers.IO) { Db.get(ctx).listNotes() }
            applyFilter()
        }
    }

    private fun applyFilter() {
        val filtered = all.filter { n ->
            val passFilter = when (filter) {
                1 -> n.hasImage()
                2 -> n.hasAudio()
                3 -> n.hasLoc
                4 -> n.favorite
                else -> true
            }
            passFilter && NoteSearch.matches(n, query)
        }
        adapter.submit(filtered)
        resultsTitle.text = if (query.isBlank() && filter == 0) getString(R.string.latest_results)
            else getString(R.string.results_count, filtered.size)
        emptyView.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }
}
