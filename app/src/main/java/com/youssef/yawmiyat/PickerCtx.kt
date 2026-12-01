package com.youssef.yawmiyat

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import java.util.Locale

/** Context for date/time pickers: Western digits (0-9) even when the app is in Arabic. */
object PickerCtx {
    fun wrap(base: Context): Context {
                return try {
            val cfg = Configuration(base.resources.configuration)
            cfg.setLocale(LocaleX.locale(base))
            val w = ContextThemeWrapper(base, 0)
            w.applyOverrideConfiguration(cfg)
            w.theme.setTo(base.theme)
            w
        } catch (_: Exception) { base }
    }
}
