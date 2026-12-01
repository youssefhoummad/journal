package com.youssef.yawmiyat

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.widget.ImageView

/** Thumbnail that fades out toward the text side of the card (right in RTL, left in LTR). */
class FadeImageView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : ImageView(c, a) {
    private val paint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f) { super.onDraw(canvas); return }
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        val sc = canvas.saveLayer(0f, 0f, w, h, null)
        super.onDraw(canvas)
        // opaque on the outer edge, transparent at the inner edge
        paint.shader = if (rtl) LinearGradient(0f, 0f, w, 0f, intArrayOf(-1, -1, 0), floatArrayOf(0f, 0.3f, 1f), Shader.TileMode.CLAMP)
            else LinearGradient(w, 0f, 0f, 0f, intArrayOf(-1, -1, 0), floatArrayOf(0f, 0.3f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        canvas.restoreToCount(sc)
    }
}
