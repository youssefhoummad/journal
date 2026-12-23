package com.youssef.yawmiyat

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/** Timeline cards: date badge, title, excerpt, mood/location line, thumbnail. */
class EntryAdapter(
    private val owner: LifecycleOwner,
    private val onOpen: (Note) -> Unit
) : RecyclerView.Adapter<EntryAdapter.VH>() {

    private val items = mutableListOf<Note>()

    fun submit(list: List<Note>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val badgeDay: TextView = v.findViewById(R.id.badgeDay)
        val badgeMonth: TextView = v.findViewById(R.id.badgeMonth)
        val title: TextView = v.findViewById(R.id.cardTitle)
        val preview: TextView = v.findViewById(R.id.cardPreview)
        val meta: TextView = v.findViewById(R.id.cardMeta)
        val tags: TextView = v.findViewById(R.id.cardTags)
        val thumbFrame: View = v.findViewById(R.id.thumbFrame)
        val thumb: ImageView = v.findViewById(R.id.cardThumb)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_entry_card, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val n = items[position]
        val cal = Calendar.getInstance().apply { timeInMillis = n.entryDate }
        h.badgeDay.text = cal.get(Calendar.DAY_OF_MONTH).toString()
        h.badgeMonth.text = Fmt.monthName(cal.get(Calendar.MONTH))
        h.title.text = n.title
        h.title.visibility = if (n.title.isBlank()) View.GONE else View.VISIBLE
        val pv = n.preview()
        h.preview.text = pv
        h.preview.visibility = if (pv.isBlank()) View.GONE else View.VISIBLE
        h.tags.visibility = View.GONE
        h.preview.textSize = FontScale.cardPreview(h.itemView.context)
        FontScale.applyTree(h.itemView.context, h.itemView)

        val meta = StringBuilder()
        // the emoji picked from the full picker wins over the quick face
        val moodEm = Moods.display(n)
        if (moodEm.isNotEmpty()) meta.append(moodEm).append("  ")
        val loc = if (n.hasLoc) "📍 " + n.locLabel.ifBlank { " " } else null
        meta.append(Mentions.cardItems(h.itemView.context, n, loc).joinToString("  "))
        if (n.favorite) meta.append("  ❤")
        h.meta.text = meta.toString()

        val img = n.firstImage()
        if (img != null) {
            h.thumbFrame.visibility = View.VISIBLE
            val req = (140 * h.itemView.resources.displayMetrics.density).toInt()
            val hit = MediaFiles.cardThumbCached(img, req)
            if (hit != null) {
                h.thumb.setImageBitmap(hit)   // instant, no flicker
            } else {
                h.thumb.setImageDrawable(null)
                owner.lifecycleScope.launch {
                    val bmp = withContext(Dispatchers.IO) { MediaFiles.cardThumb(h.itemView.context, img, req) }
                    if (h.bindingAdapterPosition == position && bmp != null) h.thumb.setImageBitmap(bmp)
                }
            }
        } else {
            h.thumbFrame.visibility = View.GONE
        }

        h.itemView.setOnClickListener { onOpen(n) }
    }
}
