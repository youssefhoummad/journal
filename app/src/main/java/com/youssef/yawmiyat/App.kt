package com.youssef.yawmiyat

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import java.util.Locale

/** App bootstrap: apply the saved theme, watch foreground/background for the
 *  app lock. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.applyTheme(this)
        Fmt.is24 = Prefs.time24(this)
        Locale.setDefault(LocaleX.locale(this))
        registerActivityLifecycleCallbacks(LockManager)
        LockManager.register(this)
        // re-arm the daily reminder on every start (cheap, and covers a cleared alarm)
        try { if (Prefs.reminderEnabled(this)) ReminderScheduler.schedule(this) } catch (_: Exception) {}
    }
}

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun lang(c: Context): String = p(c).getString("lang", "ar") ?: "ar"
    fun setLang(c: Context, v: String) = p(c).edit().putString("lang", v).apply()

    fun theme(c: Context): String = p(c).getString("theme", "system") ?: "system"
    fun setTheme(c: Context, v: String) {
        p(c).edit().putString("theme", v).apply()
        applyTheme(c)
    }

    fun applyTheme(c: Context) {
        AppCompatDelegate.setDefaultNightMode(
            when (theme(c)) {
                "light" -> AppCompatDelegate.MODE_NIGHT_NO
                "dark" -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            })
    }

    /** Calendar.SATURDAY / SUNDAY / MONDAY; default Saturday. */
    fun weekStart(c: Context): Int = p(c).getInt("week_start", java.util.Calendar.SATURDAY)
    fun setWeekStart(c: Context, v: Int) = p(c).edit().putInt("week_start", v).apply()

    fun time24(c: Context): Boolean = p(c).getBoolean("time24", false)
    fun setTime24(c: Context, v: Boolean) {
        p(c).edit().putBoolean("time24", v).apply()
        Fmt.is24 = v
    }

    fun onboardingDone(c: Context): Boolean = p(c).getBoolean("onboarding_done", false)
    fun setOnboardingDone(c: Context) = p(c).edit().putBoolean("onboarding_done", true).apply()

    fun allowShots(c: Context): Boolean = p(c).getBoolean("allow_shots", false)
    fun setAllowShots(c: Context, v: Boolean) = p(c).edit().putBoolean("allow_shots", v).apply()
    fun secureWindow(c: Context): Boolean = !allowShots(c)
    fun lockEnabled(c: Context): Boolean = p(c).getBoolean("lock_enabled", false)
    fun setLockEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("lock_enabled", v).apply()

    /** 0 = immediately, 1 = after a minute, 5 = after five minutes. */
    fun lockTimeoutMin(c: Context): Int = p(c).getInt("lock_timeout_min", 0)
    fun setLockTimeoutMin(c: Context, v: Int) = p(c).edit().putInt("lock_timeout_min", v).apply()

    fun reminderEnabled(c: Context): Boolean = p(c).getBoolean("reminder_enabled", false)
    fun setReminderEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("reminder_enabled", v).apply()

    /** Minutes after midnight. */
    fun reminderMinutes(c: Context): Int = p(c).getInt("reminder_minutes", 21 * 60)
    fun setReminderMinutes(c: Context, v: Int) = p(c).edit().putInt("reminder_minutes", v).apply()

    /** Bitmask of Calendar.DAY_OF_WEEK (bit 0 = Sunday). */
    fun reminderDays(c: Context): Int = p(c).getInt("reminder_days", 0x7F)
    fun setReminderDays(c: Context, v: Int) = p(c).edit().putInt("reminder_days", v).apply()

    /** Last local day (yyyy*1000 + dayOfYear) the reminder fired on. */
    fun reminderLastFired(c: Context): Int = p(c).getInt("reminder_last_fired", -1)
    fun setReminderLastFired(c: Context, v: Int) = p(c).edit().putInt("reminder_last_fired", v).apply()
}

/** Forces the app-chosen language (Arabic default, English optional) with its
 *  layout direction, independent of the phone locale. */
object LocaleX {
    /** Arabic with Western digits 0-9 forced (as used in Morocco); English otherwise. */
    fun locale(ctx: Context): Locale =
        if (Prefs.lang(ctx) == "en") Locale("en") else Locale.forLanguageTag("ar-MA-u-nu-latn")

    fun wrap(ctx: Context): Context {
        val locale = locale(ctx)
        Locale.setDefault(locale)
        val cfg = Configuration(ctx.resources.configuration)
        cfg.setLocale(locale)
        cfg.setLayoutDirection(locale)
        return ctx.createConfigurationContext(cfg)
    }
}

abstract class BaseActivity : AppCompatActivity() {
    // photo / file / audio pickers briefly background the app: not a lock event
    override fun startActivityForResult(intent: android.content.Intent, requestCode: Int, options: android.os.Bundle?) {
        LockManager.pickerLaunched()
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleX.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        // phones stay portrait-only (his choice); tablets rotate freely
        if (!resources.getBoolean(R.bool.is_tablet)) requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        // screens stay out of recents thumbnails and screenshots unless allowed in Settings
        applySecure()
    }

    override fun onResume() {
        super.onResume()
        applySecure()
    }

    fun applySecure() {
        if (Prefs.secureWindow(this)) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }
}

/** Foreground/background tracking for the app lock: leaving the app (beyond
 *  the chosen timeout) means the next screen shown is the lock screen. A short
 *  grace covers system pickers (photo, file, ringtone) that briefly background
 *  the app as part of an editing flow. */
object LockManager : Application.ActivityLifecycleCallbacks {
    private var started = 0
    private var backgroundAt = 0L
    /** A system picker (photo/file/audio) was launched: the next return is part of an editing flow. */
    @Volatile var pickerPending = false
    private var stoppedSincePicker = false
    private var recreating = false
    private var recreatingAt = 0L
    private var pickerAt = 0L
    private var screenReceiver: android.content.BroadcastReceiver? = null

    /** Screen off / leaving is a hard background: no picker or recreate grace may carry over it. */
    fun register(app: android.app.Application) {
        if (screenReceiver != null) return
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context?, i: android.content.Intent?) {
                pickerPending = false
                recreating = false
                if (started > 0 && backgroundAt == 0L) backgroundAt = System.currentTimeMillis()
                screenOffAt = System.currentTimeMillis()
            }
        }
        screenReceiver = r
        app.registerReceiver(r, android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF))
    }
    @Volatile private var screenOffAt = 0L

    override fun onActivityStarted(activity: android.app.Activity) {
        if (started == 0 && activity !is LockActivity && activity !is OnboardingActivity) {
            if (recreating && System.currentTimeMillis() - recreatingAt < 3000L) recreating = false
            else { recreating = false; maybeLock(activity) }
        }
        if (started > 0) recreating = false
        started++
    }

    override fun onActivityStopped(activity: android.app.Activity) {
        started--
        if (activity.isChangingConfigurations) {
            // recreate (theme/language/rotation) is not leaving the app
            recreating = true
            recreatingAt = System.currentTimeMillis()
            return
        }
        if (started <= 0) {
            started = 0
            backgroundAt = System.currentTimeMillis()
            stoppedSincePicker = true
        }
    }

    private fun maybeLock(a: android.app.Activity) {
        val c = a.applicationContext
        if (!Prefs.lockEnabled(c)) return
        // picker grace only for a short, uninterrupted trip (screen off clears it)
        if (pickerPending) {
            pickerPending = false
            if (System.currentTimeMillis() - pickerAt < 120_000L) return
        }
        val timeoutMs = Prefs.lockTimeoutMin(c) * 60_000L
        val away = if (backgroundAt == 0L) Long.MAX_VALUE
            else System.currentTimeMillis() - backgroundAt
        if (away >= timeoutMs) {
            a.startActivity(android.content.Intent(a, LockActivity::class.java))
        }
    }

    /** Called after a successful unlock so the foreground return is not
     *  immediately treated as "away since cold start". */
    fun justUnlocked() {
        backgroundAt = System.currentTimeMillis()
    }

    override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
    override fun onActivityResumed(activity: android.app.Activity) {
        if (pickerPending && !stoppedSincePicker) pickerPending = false
    }

    fun pickerLaunched() { pickerPending = true; pickerAt = System.currentTimeMillis(); stoppedSincePicker = false }
    override fun onActivityPaused(activity: android.app.Activity) {}
    override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
    override fun onActivityDestroyed(activity: android.app.Activity) {}
}
