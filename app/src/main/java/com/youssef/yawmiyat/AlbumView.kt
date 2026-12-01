package com.youssef.yawmiyat

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Photo album collage: one big tile on the left, up to four smaller tiles in a
 *  2x2 grid on the right, extra photos in rows of three below. Rounded tiles;
 *  in edit mode every tile has a small x button. */
object AlbumView {

    fun build(
        ctx: Context, scope: CoroutineScope, paths: List<String>, edit: Boolean,
        widthPx: Int, onOpen: (String) -> Unit, onRemove: (String) -> Unit, onAdd: (() -> Unit)?
    ): View {
        val d = ctx.resources.displayMetrics.density
        val gap = (2 * d).toInt()
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        fun addButton(): View = TextView(ctx).apply {
            text = ctx.getString(R.string.album_add_more)
            setTextColor(ContextCompat.getColor(ctx, R.color.accent_sage))
            textSize = 13.5f
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.chip_bg)
            setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * d).toInt() }
            setOnClickListener { onAdd?.invoke() }
        }

        if (paths.isEmpty()) {
            if (edit && onAdd != null) root.addView(addButton())
            else root.visibility = View.GONE
            return root
        }

        fun tile(path: String, reqW: Int): View {
            val fl = FrameLayout(ctx)
            val card = MaterialCardView(ctx).apply {
                radius = 14 * d
                cardElevation = 0f
                strokeWidth = 0
                setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.chip_bg))
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            val iv = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                contentDescription = ctx.getString(R.string.open_image)
            }
            card.addView(iv)
            fl.addView(card)
            scope.launch {
                val bmp = try { withContext(Dispatchers.IO) { MediaFiles.thumb(ctx, path, reqW) } } catch (_: Throwable) { null }
                if (bmp != null) iv.setImageBitmap(bmp)
            }
            card.setOnClickListener { onOpen(path) }
            if (edit) {
                val x = TextView(ctx).apply {
                    text = "✕"
                    textSize = 11f
                    setTextColor(Color.parseColor("#55524A"))
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#D9FFFFFF"))
                    }
                    layoutParams = FrameLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt(),
                        Gravity.TOP or Gravity.END).apply {
                        topMargin = (6 * d).toInt(); marginEnd = (6 * d).toInt()
                    }
                    setOnClickListener { onRemove(path) }
                }
                fl.addView(x)
            }
            return fl
        }

        fun lp(w: Int, h: Int, weight: Float) =
            LinearLayout.LayoutParams(w, h, weight).apply { setMargins(gap, gap, gap, gap) }

        val first = paths.take(5)
        val H = (widthPx * 0.62f).toInt()
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, H)
        }
        val big = tile(first[0], (widthPx * 0.65f).toInt())
        top.addView(big, lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        if (first.size > 1) {
            val right = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val rest = first.drop(1)
            val rows = when (rest.size) {
                1 -> listOf(rest)
                2 -> listOf(rest.take(1), rest.drop(1))
                3 -> listOf(rest.take(2), rest.drop(2))
                else -> listOf(rest.take(2), rest.drop(2))
            }
            rows.forEach { r ->
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                r.forEach { p -> row.addView(tile(p, widthPx / 3), lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)) }
                right.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            }
            top.addView(right, lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        root.addView(top)

        paths.drop(5).chunked(3).forEach { chunk ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, widthPx / 3)
            }
            chunk.forEach { p -> row.addView(tile(p, widthPx / 3), lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)) }
            repeat(3 - chunk.size) { row.addView(View(ctx), lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)) }
            root.addView(row)
        }
        if (edit && onAdd != null) root.addView(addButton())
        return root
    }
}

object MapsOpen {
    /** geo: intent; needs no INTERNET permission, the Maps app does the rest. */
    fun open(ctx: Context, n: Note) {
        val label = Uri.encode(n.locLabel.ifBlank { "" })
        val uri = if (n.lat != 0.0 || n.lon != 0.0)
            Uri.parse("geo:${n.lat},${n.lon}?q=${n.lat},${n.lon}($label)")
        else Uri.parse("geo:0,0?q=$label")
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
            Toast.makeText(ctx, R.string.loc_open_maps, Toast.LENGTH_SHORT).show()
        }
    }
}
