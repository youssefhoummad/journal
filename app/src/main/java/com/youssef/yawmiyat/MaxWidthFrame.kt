package com.youssef.yawmiyat

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/** Keeps one child at a readable width on wide screens (tablets), centred, with the
 *  child's own background colour filling the sides. Phones never get this wrapper. */
class MaxWidthFrame(ctx: Context, private val maxPx: Int) : FrameLayout(ctx) {

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val child = getChildAt(0)
        val ws = MeasureSpec.getSize(wSpec)
        if (child == null || child.visibility == GONE) { super.onMeasure(wSpec, hSpec); return }
        val cw = if (maxPx in 1 until ws) maxPx else ws
        val lp = child.layoutParams
        child.measure(
            MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
            getChildMeasureSpec(hSpec, 0, lp.height))
        setMeasuredDimension(
            if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) cw else ws,
            resolveSize(child.measuredHeight, hSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val child = getChildAt(0) ?: return
        val left = ((r - l) - child.measuredWidth) / 2
        child.layout(left, 0, left + child.measuredWidth, child.measuredHeight)
    }

    companion object {
        /** [view] itself when the screen needs no width cap (every phone), otherwise a centred column. */
        fun wrap(ctx: Context, view: View, maxWidthRes: Int): View {
            val max = ctx.resources.getDimensionPixelSize(maxWidthRes)
            if (max <= 0) return view
            val frame = MaxWidthFrame(ctx, max)
            frame.background = view.background
            frame.layoutParams = view.layoutParams ?: ViewGroup.LayoutParams(-1, -1)
            frame.addView(view, ViewGroup.LayoutParams(-1, -1))
            return frame
        }
    }
}

/** One column on phones; two on a wide (tablet landscape) screen. */
fun listLayoutManager(ctx: Context): androidx.recyclerview.widget.RecyclerView.LayoutManager {
    val cols = ctx.resources.getInteger(R.integer.list_columns)
    return if (cols > 1) androidx.recyclerview.widget.GridLayoutManager(ctx, cols)
    else androidx.recyclerview.widget.LinearLayoutManager(ctx)
}
