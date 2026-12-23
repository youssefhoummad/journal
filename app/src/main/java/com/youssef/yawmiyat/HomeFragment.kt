package com.youssef.yawmiyat

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/** Home: date, greeting, the small-things card, and the timeline. */
class HomeFragment : Fragment(), Reloadable {

    private lateinit var adapter: EntryAdapter
    private lateinit var emptyView: TextView

    override fun onCreateView(inf: LayoutInflater, parent: ViewGroup?, state: Bundle?): View =
        MaxWidthFrame.wrap(inf.context, inf.inflate(R.layout.fragment_home, parent, false), R.dimen.content_max_w)

    override fun onViewCreated(v: View, state: Bundle?) {
        val now = Calendar.getInstance()
        v.findViewById<TextView>(R.id.homeDate).text = Fmt.dayHeader(now.timeInMillis)
        v.findViewById<TextView>(R.id.homeGreeting).setText(Fmt.greetingRes(now.get(Calendar.HOUR_OF_DAY)))

        emptyView = v.findViewById(R.id.emptyView)
        adapter = EntryAdapter(viewLifecycleOwner) { n -> (activity as? MainActivity)?.openEntry(n.id) }
        val rv = v.findViewById<RecyclerView>(R.id.recycler)
        rv.layoutManager = listLayoutManager(requireContext())
        rv.adapter = adapter
        reload()
    }

    override fun reload() {
        val ctx = context ?: return
        // the screen can stay alive past midnight (or be resumed the next day):
        // date and greeting are both recomputed, not only set once in onViewCreated
        val now = Calendar.getInstance()
        view?.findViewById<TextView>(R.id.homeDate)?.text = Fmt.dayHeader(now.timeInMillis)
        view?.findViewById<TextView>(R.id.homeGreeting)?.setText(Fmt.greetingRes(now.get(Calendar.HOUR_OF_DAY)))
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) { Db.get(ctx).listNotes() }
            adapter.submit(list)
            emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }
    }
}
