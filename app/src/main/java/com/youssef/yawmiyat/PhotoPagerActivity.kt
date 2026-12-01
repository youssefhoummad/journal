package com.youssef.yawmiyat

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Full-screen photo viewer: swipe between all photos of the album. */
class PhotoPagerActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val paths = intent.getStringArrayExtra("paths")?.toList() ?: emptyList()
        if (paths.isEmpty()) { finish(); return }
        val start = intent.getIntExtra("index", 0).coerceIn(0, paths.size - 1)
        val d = resources.displayMetrics.density
        val w = resources.displayMetrics.widthPixels

        val rv = RecyclerView(this)
        val lm = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rv.layoutManager = lm
        rv.setBackgroundColor(Color.BLACK)
        PagerSnapHelper().attachToRecyclerView(rv)
        rv.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = paths.size
            override fun onCreateViewHolder(p: ViewGroup, t: Int) = object : RecyclerView.ViewHolder(ImageView(p.context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }) {}
            override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
                val iv = h.itemView as ImageView
                iv.setImageDrawable(null)
                lifecycleScope.launch {
                    val bmp = try { withContext(Dispatchers.IO) { MediaFiles.thumb(this@PhotoPagerActivity, paths[pos], w * 2) } } catch (_: Throwable) { null }
                    if (h.bindingAdapterPosition == pos && bmp != null) iv.setImageBitmap(bmp)
                }
            }
        }

        val counter = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 14f
            setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
            setBackgroundColor(Color.parseColor("#66000000"))
        }
        fun upd() {
            val p = lm.findFirstCompletelyVisibleItemPosition().takeIf { it >= 0 } ?: lm.findFirstVisibleItemPosition()
            counter.text = "${p.coerceAtLeast(0) + 1} / ${paths.size}"
            counter.visibility = if (paths.size > 1) View.VISIBLE else View.GONE
        }
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(r: RecyclerView, s: Int) { upd() }
        })
        val close = TextView(this).apply {
            text = "✕"; setTextColor(Color.WHITE); textSize = 20f; gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#66000000"))
            contentDescription = getString(R.string.close)
            setOnClickListener { finish() }
        }
        val root = FrameLayout(this)
        root.addView(rv, FrameLayout.LayoutParams(-1, -1))
        root.addView(counter, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = (28 * d).toInt() })
        root.addView(close, FrameLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt(), Gravity.TOP or Gravity.END).apply { topMargin = (36 * d).toInt(); marginEnd = (12 * d).toInt() })
        setContentView(root)
        rv.scrollToPosition(start)
        rv.post { lm.scrollToPositionWithOffset(start, 0); upd() }
    }
}
