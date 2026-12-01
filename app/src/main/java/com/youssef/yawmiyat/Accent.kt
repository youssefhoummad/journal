package com.youssef.yawmiyat

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat

/** The app-wide accent: the calm sage green of the report's design, applied to
 *  the + button, links, selected chips, sliders, check marks, selection
 *  highlight and dialog buttons. */
object Accent {

    fun current(ctx: Context): Int = ContextCompat.getColor(ctx, R.color.accent_sage)

    /** readable text/icon color drawn ON the accent */
    fun on(color: Int): Int {
        fun lin(c: Int): Double {
            val v = c / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        val lum = 0.2126 * lin(Color.red(color)) + 0.7152 * lin(Color.green(color)) + 0.0722 * lin(Color.blue(color))
        return if (lum < 0.30) Color.WHITE else 0xFF1A1A1A.toInt()
    }

    fun onAccent(ctx: Context): Int = on(current(ctx))

    /** translucent accent for the text-selection highlight */
    fun highlight(ctx: Context): Int {
        val c = current(ctx)
        return Color.argb(90, Color.red(c), Color.green(c), Color.blue(c))
    }

    /** accent lifted until it reads on the given background — links only */
    fun forLinks(ctx: Context, bg: Int): Int {
        var c = current(ctx)
        var guard = 0
        while (ColorUtils.calculateContrast(c, bg) < 3.0 && guard < 12) {
            c = ColorUtils.blendARGB(c, Color.WHITE, 0.25f)
            guard++
        }
        return c
    }

    /** checkbox tint: accent when checked, neutral gray when not */
    fun checkboxTint(ctx: Context): ColorStateList = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(current(ctx), 0xFFC3C8CF.toInt()))

    /** selected chip = filled accent with readable text; unselected = neutral */
    fun styleChip(tv: TextView, active: Boolean) {
        val ctx = tv.context
        if (active) {
            val d = ContextCompat.getDrawable(ctx, R.drawable.chip_bg_accent)!!.mutate()
            d.setTint(current(ctx))
            tv.background = d
            tv.setTextColor(onAccent(ctx))
        } else {
            tv.setBackgroundResource(R.drawable.chip_bg)
            tv.setTextColor(ContextCompat.getColor(ctx, R.color.chip_text))
        }
    }

    /** switches follow the accent */
    fun styleSwitch(sw: SwitchCompat) {
        val ctx = sw.context
        val c = current(ctx)
        sw.thumbTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(c, ContextCompat.getColor(ctx, R.color.text_faint)))
        sw.trackTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Color.argb(90, Color.red(c), Color.green(c), Color.blue(c)),
                ContextCompat.getColor(ctx, R.color.chip_bg)))
    }

    /** alert dialog buttons follow the accent (call after show()) */
    fun tintDialog(d: AlertDialog) {
        val c = current(d.context)
        d.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(c)
        d.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(c)
        d.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(c)
    }
}
