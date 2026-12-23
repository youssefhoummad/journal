package com.youssef.yawmiyat

import android.content.Context
import androidx.core.content.ContextCompat

/** Editor/card text colors on the app's single sage-cream palette. */
object ThemeColors {
    fun bgColor(ctx: Context, theme: Int, defaultBg: Int): Int = defaultBg

    fun textPrimary(ctx: Context, theme: Int): Int =
        ContextCompat.getColor(ctx, R.color.text_main)

    fun textFaint(ctx: Context, theme: Int): Int =
        ContextCompat.getColor(ctx, R.color.text_faint)
}
