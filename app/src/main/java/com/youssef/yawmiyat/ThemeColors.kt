package com.youssef.yawmiyat

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.ContextCompat

/** Editor/card text colors on the app's single sage-cream palette. */
object ThemeColors {
    fun isNight(ctx: Context): Boolean =
        ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES

    fun bgColor(ctx: Context, theme: Int, defaultBg: Int): Int = defaultBg

    fun textPrimary(ctx: Context, theme: Int): Int =
        ContextCompat.getColor(ctx, R.color.text_main)

    fun textSecondary(ctx: Context, theme: Int): Int =
        ContextCompat.getColor(ctx, R.color.text_secondary)

    fun textFaint(ctx: Context, theme: Int): Int =
        ContextCompat.getColor(ctx, R.color.text_faint)
}
