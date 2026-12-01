package com.youssef.yawmiyat

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import androidx.core.view.doOnLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.biometric.BiometricManager
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings: lock, backup/restore, export, daily reminder, appearance,
 *  language, font, about — per the report's screen 9. */
class SettingsFragment : Fragment(), Reloadable {

    private lateinit var box: LinearLayout
    private val valueViews = mutableMapOf<String, TextView>()

    private val exportTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val ctx = context ?: return@registerForActivityResult
            lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    Markdown.export(ctx, Db.get(ctx).listNotes(), uri)
                }
                Toast.makeText(ctx, if (ok) R.string.export_done else R.string.backup_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val backupCreate = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val ctx = context ?: return@registerForActivityResult
            lifecycleScope.launch {
                val ok = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { Backup.export(ctx, uri) }
                Toast.makeText(ctx, if (ok) R.string.backup_done else R.string.backup_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val backupRestore = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmRestore(uri)
    }

    private val importMd = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        lifecycleScope.launch {
            val n = withContext(Dispatchers.IO) { Markdown.importFiles(ctx, uris, Db.get(ctx)) }
            Toast.makeText(ctx, if (n > 0) getString(R.string.import_done, n) else getString(R.string.import_none), Toast.LENGTH_LONG).show()
        }
    }

    private val fontPick = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val ctx = context ?: return@registerForActivityResult
            val ok = FontScale.setFontFile(ctx, uri)
            Toast.makeText(ctx, if (ok) R.string.saved else R.string.font_file_bad, Toast.LENGTH_SHORT).show()
            buildRows()
            FontScale.applyTree(ctx, activity?.window?.decorView)
        }
    }

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) enableReminder(true) else {
            Toast.makeText(requireContext(), R.string.notif_permission, Toast.LENGTH_LONG).show()
            buildRows()
        }
    }

    override fun onCreateView(inf: LayoutInflater, parent: ViewGroup?, state: Bundle?): View =
        MaxWidthFrame.wrap(inf.context, inf.inflate(R.layout.fragment_settings, parent, false), R.dimen.content_max_w)

    override fun onViewCreated(v: View, state: Bundle?) {
        box = v.findViewById(R.id.settingsBox)
        scroll = v.findViewById(R.id.settingsScroll)
        buildRows()
    }

    override fun reload() = buildRows()

    private data class Row(
        val key: String, val icon: Int, val title: Int, val sub: Int = 0,
        val hasSwitch: Boolean = false, val onClick: (() -> Unit)? = null)

    private lateinit var scroll: android.widget.ScrollView

    private fun buildRows() {
        val ctx = context ?: return
        val keepY = if (savedY >= 0) savedY else scroll.scrollY
        box.removeAllViews()
        valueViews.clear()
        val lockOn = Prefs.lockEnabled(ctx)
        val remOn = Prefs.reminderEnabled(ctx)

        section(getString(R.string.section_security))
        row(Row("lock", R.drawable.ic_lock, R.string.lock_app, R.string.lock_app_sub,
            hasSwitch = true))
        row(Row("shots", R.drawable.ic_lock, R.string.allow_shots, R.string.allow_shots_sub,
            hasSwitch = true))
        if (lockOn) row(Row("timeout", R.drawable.ic_more, R.string.lock_timeout) { pickTimeout() })

        section(getString(R.string.section_data))
        row(Row("backup", R.drawable.ic_undo, R.string.backup, R.string.backup_sub) { backupDialog() })
        row(Row("export", R.drawable.ic_share, R.string.export_all, R.string.export_all_sub) {
            exportTree.launch(null)
        })
        row(Row("import", R.drawable.ic_undo, R.string.import_md, R.string.import_md_sub) {
            importMd.launch(arrayOf("*/*"))
        })
        row(Row("trash", R.drawable.ic_delete, R.string.trash, R.string.trash_sub) {
            startActivity(Intent(ctx, TrashActivity::class.java))
        })
        row(Row("people", R.drawable.ic_person, R.string.people_title, R.string.people_sub) { MentionsActivity.start(ctx, Mentions.PERSON) })
        row(Row("tags", R.drawable.ic_tag, R.string.tags_title, R.string.tags_sub) { MentionsActivity.start(ctx, Mentions.TAG) })
        row(Row("reminder", R.drawable.ic_checklist, R.string.reminder, R.string.reminder_sub,
            hasSwitch = true))
        if (remOn) {
            row(Row("remtime", R.drawable.ic_more, R.string.reminder_time) { pickTime() })
            row(Row("remdays", R.drawable.ic_more, R.string.reminder_days) { pickDays() })
        }

        section(getString(R.string.section_display))
        displayCards(ctx)
        segCard(ctx, R.string.week_start,
            listOf(java.util.Calendar.SATURDAY to R.string.day_sat, java.util.Calendar.SUNDAY to R.string.day_sun,
                java.util.Calendar.MONDAY to R.string.day_mon), Prefs.weekStart(ctx)) { Prefs.setWeekStart(ctx, it); buildRows() }
        segCard(ctx, R.string.time_format,
            listOf(0 to R.string.time_12h, 1 to R.string.time_24h), if (Prefs.time24(ctx)) 1 else 0) {
            Prefs.setTime24(ctx, it == 1); buildRows()
        }
        row(Row("lang", R.drawable.ic_text_style, R.string.language) { pickLang() })

        section(getString(R.string.section_about))
        row(Row("about", R.drawable.ic_more, R.string.about, R.string.about_sub) { aboutDialog() })

        refreshValues()
        FontScale.applyTree(ctx, box)
        scroll.doOnLayout { scroll.scrollTo(0, keepY); savedY = -1 }
    }

    companion object {
        /** Scroll offset kept across an activity recreation (theme change). */
        @Volatile var savedY = -1
    }

    private fun segCard(ctx: android.content.Context, title: Int, opts: List<Pair<Int, Int>>, cur: Int, onPick: (Int) -> Unit) {
        val d = resources.displayMetrics.density
        val c = cardBox(ctx)
        c.addView(cardTitle(ctx, title))
        val seg = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = (12 * d).toInt() }
        }
        opts.forEachIndexed { i, (k, label) ->
            val sel = k == cur
            seg.addView(TextView(ctx).apply {
                setText(label)
                textSize = 13.5f
                gravity = android.view.Gravity.CENTER
                setPadding(0, (11 * d).toInt(), 0, (11 * d).toInt())
                setBackgroundResource(if (sel) R.drawable.chip_bg_sel else R.drawable.chip_bg)
                setTextColor(ContextCompat.getColor(ctx, if (sel) R.color.chip_text_sel else R.color.chip_text))
                setOnClickListener { if (!sel) onPick(k) }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { if (i > 0) marginStart = (8 * d).toInt() }
            })
        }
        c.addView(seg)
        box.addView(c)
    }

    private fun cardBox(ctx: android.content.Context): LinearLayout {
        val d = resources.displayMetrics.density
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.settings_card_bg)
            setPadding((18 * d).toInt(), (16 * d).toInt(), (18 * d).toInt(), (16 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = (12 * d).toInt() }
        }
    }

    private fun cardTitle(ctx: android.content.Context, res: Int) = TextView(ctx).apply {
        setText(res)
        textSize = 15.5f
        setTextColor(ContextCompat.getColor(ctx, R.color.text_main))
    }

    /** Theme, font size and font family shown inline, no dialogs. */
    private fun displayCards(ctx: android.content.Context) {
        val d = resources.displayMetrics.density
        // --- theme: three segments
        val tc = cardBox(ctx)
        tc.addView(cardTitle(ctx, R.string.theme))
        val seg = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = (12 * d).toInt() }
        }
        val keys = listOf("system" to R.string.theme_system, "light" to R.string.theme_light, "dark" to R.string.theme_dark)
        val curTheme = Prefs.theme(ctx)
        keys.forEachIndexed { i, (k, label) ->
            val sel = k == curTheme
            seg.addView(TextView(ctx).apply {
                setText(label)
                textSize = 13.5f
                gravity = android.view.Gravity.CENTER
                setPadding(0, (11 * d).toInt(), 0, (11 * d).toInt())
                setBackgroundResource(if (sel) R.drawable.chip_bg_sel else R.drawable.chip_bg)
                setTextColor(ContextCompat.getColor(ctx, if (sel) R.color.chip_text_sel else R.color.chip_text))
                setOnClickListener {
                    if (!sel) {
                        savedY = scroll.scrollY
                        Prefs.setTheme(ctx, k)
                        buildRows()   // night mode may not change, so no recreate: refresh selection here
                    }
                }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { if (i > 0) marginStart = (8 * d).toInt() }
            })
        }
        tc.addView(seg)
        box.addView(tc)

        // --- font size slider with live sample
        val sc = cardBox(ctx)
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(cardTitle(ctx, R.string.font_size).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val pct = TextView(ctx).apply {
            textSize = 13f
            setTextColor(ContextCompat.getColor(ctx, R.color.accent_sage))
        }
        head.addView(pct)
        sc.addView(head)
        val sample = TextView(ctx).apply {
            setText(R.string.font_sample)
            setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            setPadding(0, (10 * d).toInt(), 0, 0)
        }
        fun upd(p: Int) {
            pct.text = "$p%"
            sample.textSize = 17f * p / 100f
        }
        val seek = SeekBar(ctx).apply {
            max = FontScale.PCT_MAX - FontScale.PCT_MIN
            progress = FontScale.percent(ctx) - FontScale.PCT_MIN
            setPadding((4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) {
                    upd(v + FontScale.PCT_MIN)
                    if (fromUser) ctx.getSharedPreferences("settings", 0).edit()
                        .putInt("fontsize", v + FontScale.PCT_MIN).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        upd(seek.progress + FontScale.PCT_MIN)
        sc.addView(seek)
        val reset = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_undo)
            setColorFilter(ContextCompat.getColor(ctx, R.color.accent_sage))
            setBackgroundResource(R.drawable.tab_ripple)
            contentDescription = getString(R.string.font_reset)
            setPadding((8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt())
            setOnClickListener {
                ctx.getSharedPreferences("settings", 0).edit().putInt("fontsize", FontScale.PCT_DEFAULT).apply()
                seek.progress = FontScale.PCT_DEFAULT - FontScale.PCT_MIN
                upd(FontScale.PCT_DEFAULT)
            }
        }
        val sampleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR   // reset button on the physical left
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        sampleRow.addView(reset, LinearLayout.LayoutParams((40 * d).toInt(), (40 * d).toInt()))
        sample.setPadding((10 * d).toInt(), 0, 0, 0)
        sampleRow.addView(sample, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        sc.addView(sampleRow)
        box.addView(sc)

        // --- font family: system / monospace / custom file
        val fc = cardBox(ctx)
        fc.addView(cardTitle(ctx, R.string.font_face))
        val fonts = listOf(FontScale.FONT_DEFAULT to R.string.font_system,
            FontScale.FONT_MONO to R.string.font_mono,
            FontScale.FONT_FILE to R.string.font_custom)
        var cur = FontScale.fontName(ctx)
        if (cur == FontScale.FONT_SERIF) cur = FontScale.FONT_DEFAULT
        val rg = RadioGroup(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = (6 * d).toInt() }
        }
        fonts.forEach { (key, label) ->
            rg.addView(RadioButton(ctx).apply {
                id = View.generateViewId()
                setText(label)
                tag = key
                isChecked = key == cur
                textSize = 15f
                setPadding((8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt())
                setTextColor(ContextCompat.getColor(ctx, R.color.text_main))
                buttonTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.accent_sage))
                setOnClickListener {
                    if (key == FontScale.FONT_FILE && !FontScale.hasCustomFile(ctx)) {
                        fontPick.launch("*/*")
                    } else {
                        ctx.getSharedPreferences("settings", 0).edit().putString("font", key).apply()
                        buildRows()
                        FontScale.applyTree(ctx, activity?.window?.decorView)
                    }
                }
            })
        }
        fc.addView(rg)
        if (cur == FontScale.FONT_FILE) {
            fc.addView(TextView(ctx).apply {
                setText(R.string.font_change_file)
                textSize = 13.5f
                setTextColor(ContextCompat.getColor(ctx, R.color.accent_sage))
                setPadding((8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt(), (4 * d).toInt())
                setOnClickListener { fontPick.launch("*/*") }
            })
        }
        box.addView(fc)
    }

    private fun section(name: String) {
        val ctx = context ?: return
        val tv = TextView(ctx)
        tv.text = name
        tv.textSize = 13f
        tv.setTextColor(ContextCompat.getColor(ctx, R.color.accent_sage))
        val d = resources.displayMetrics.density
        tv.setPadding((6 * d).toInt(), (26 * d).toInt(), (6 * d).toInt(), (10 * d).toInt())
        box.addView(tv)
    }

    private fun row(r: Row) {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val rowView = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.settings_card_bg)
            setPadding((18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt(), (18 * d).toInt())
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = (12 * d).toInt()
            layoutParams = lp
            isClickable = r.onClick != null
            if (isClickable) {
                foreground = requireContext().obtainStyledAttributes(
                    intArrayOf(android.R.attr.selectableItemBackground)).use { it.getDrawable(0) }
            }
        }
        val icon = ImageView(ctx).apply {
            setImageResource(r.icon)
            setColorFilter(ContextCompat.getColor(ctx, R.color.accent_sage))
            layoutParams = LinearLayout.LayoutParams((22 * d).toInt(), (22 * d).toInt())
        }
        rowView.addView(icon)

        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.marginStart = (14 * d).toInt()
            layoutParams = lp
        }
        texts.addView(TextView(ctx).apply {
            setText(r.title)
            textSize = 15.5f
            setTextColor(ContextCompat.getColor(ctx, R.color.text_main))
        })
        if (r.sub != 0) {
            texts.addView(TextView(ctx).apply {
                setText(r.sub)
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, R.color.text_faint))
            })
        }
        rowView.addView(texts)

        if (r.hasSwitch) {
            val sw = SwitchCompat(ctx)
            sw.isChecked = when (r.key) {
                "lock" -> Prefs.lockEnabled(ctx)
                "shots" -> Prefs.allowShots(ctx)
                else -> Prefs.reminderEnabled(ctx)
            }
            Accent.styleSwitch(sw)
            sw.setOnCheckedChangeListener { _, checked ->
                when (r.key) {
                    "lock" -> toggleLock(checked)
                    "shots" -> { Prefs.setAllowShots(ctx, checked); (activity as? BaseActivity)?.applySecure() }
                    else -> toggleReminder(checked)
                }
            }
            rowView.addView(sw)
        } else {
            val value = TextView(ctx).apply {
                textSize = 12.5f
                setTextColor(ContextCompat.getColor(ctx, R.color.text_faint))
            }
            valueViews[r.key] = value
            rowView.addView(value)
        }
        if (r.onClick != null) rowView.setOnClickListener { r.onClick.invoke() }
        box.addView(rowView)
    }

    private fun refreshValues() {
        val ctx = context ?: return
        valueViews["timeout"]?.text = when (Prefs.lockTimeoutMin(ctx)) {
            1 -> getString(R.string.lock_1min)
            5 -> getString(R.string.lock_5min)
            else -> getString(R.string.lock_now)
        }
        valueViews["remtime"]?.text = formatTime(Prefs.reminderMinutes(ctx))
        valueViews["remdays"]?.text = daysSummary()
        valueViews["theme"]?.text = when (Prefs.theme(ctx)) {
            "light" -> getString(R.string.theme_light)
            "dark" -> getString(R.string.theme_dark)
            else -> getString(R.string.theme_system)
        }
        valueViews["lang"]?.text = if (Prefs.lang(ctx) == "en") "English" else "العربية"
        valueViews["font"]?.text = "${Prefs.run { FontScale.percent(ctx) }}%"
    }

    private fun formatTime(mins: Int): String = Fmt.timeOfMinutes(mins)

    private fun daysSummary(): String {
        val mask = Prefs.reminderDays(requireContext())
        if (mask == 0x7F) return getString(R.string.filter_all)
        val names = if (Fmt.en) listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat") else listOf("أحد", "اثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة", "سبت")
        val out = mutableListOf<String>()
        for (i in 0..6) if (mask and (1 shl i) != 0) out.add(names[i])
        return if (out.isEmpty()) "—" else out.joinToString(if (Fmt.en) ", " else "، ")
    }

    // ----- lock -----

    private fun toggleLock(on: Boolean) {
        val ctx = context ?: return
        if (on) {
            val bm = BiometricManager.from(ctx)
            if (bm.canAuthenticate() != BiometricManager.BIOMETRIC_SUCCESS) {
                Toast.makeText(ctx, R.string.lock_unavailable, Toast.LENGTH_LONG).show()
                buildRows()
                return
            }
        }
        Prefs.setLockEnabled(ctx, on)
        buildRows()
    }

    private fun pickTimeout() {
        val ctx = context ?: return
        val names = arrayOf(getString(R.string.lock_now), getString(R.string.lock_1min), getString(R.string.lock_5min))
        val cur = when (Prefs.lockTimeoutMin(ctx)) { 1 -> 1; 5 -> 2; else -> 0 }
        val d = AlertDialog.Builder(ctx)
            .setTitle(R.string.lock_timeout)
            .setSingleChoiceItems(names, cur) { dlg, which ->
                Prefs.setLockTimeoutMin(ctx, intArrayOf(0, 1, 5)[which])
                dlg.dismiss()
                refreshValues()
            }.show()
        Accent.tintDialog(d)
    }

    // ----- backup / restore -----

    private fun backupDialog() {
        val ctx = context ?: return
        val d = AlertDialog.Builder(ctx)
            .setTitle(R.string.backup)
            .setItems(arrayOf(getString(R.string.backup_create), getString(R.string.backup_restore))) { _, which ->
                if (which == 0) {
                    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                        .format(java.util.Date())
                    backupCreate.launch("yawmiyat-backup-$stamp.zip")
                } else {
                    backupRestore.launch(arrayOf("application/zip", "application/octet-stream"))
                }
            }.show()
        Accent.tintDialog(d)
    }

    private fun confirmRestore(uri: android.net.Uri) {
        val ctx = context ?: return
        val d = AlertDialog.Builder(ctx)
            .setMessage(R.string.restore_confirm)
            .setPositiveButton(R.string.ok) { _, _ ->
                lifecycleScope.launch {
                    // not cancellable: leaving the screen must not stop a restore half-way
                    val ok = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { Backup.restore(ctx, uri) }
                    Toast.makeText(ctx, if (ok) R.string.backup_restored else R.string.restore_failed,
                        Toast.LENGTH_SHORT).show()
                    if (ok) reload()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        Accent.tintDialog(d)
    }

    // ----- reminder -----

    private fun toggleReminder(on: Boolean) {
        if (on && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        enableReminder(on)
    }

    private fun enableReminder(on: Boolean) {
        val ctx = context ?: return
        Prefs.setReminderEnabled(ctx, on)
        ReminderScheduler.schedule(ctx)
        buildRows()
    }

    private fun pickTime() {
        val ctx = context ?: return
        val cur = Prefs.reminderMinutes(ctx)
        TimePickerDialog(PickerCtx.wrap(ctx), { _, h, m ->
            Prefs.setReminderMinutes(ctx, h * 60 + m)
            ReminderScheduler.schedule(ctx)
            refreshValues()
        }, cur / 60, cur % 60, Fmt.is24).show()
    }

    private fun pickDays() {
        val ctx = context ?: return
        val names = Fmt.weekdays()
        val mask = Prefs.reminderDays(ctx)
        val checked = BooleanArray(7) { mask and (1 shl it) != 0 }
        val d = AlertDialog.Builder(ctx)
            .setTitle(R.string.reminder_days)
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(R.string.ok) { _, _ ->
                var m = 0
                checked.forEachIndexed { i, c -> if (c) m = m or (1 shl i) }
                Prefs.setReminderDays(ctx, if (m == 0) 0x7F else m)
                refreshValues()
            }
            .show()
        Accent.tintDialog(d)
    }

    // ----- display -----

    private fun pickTheme() {
        val ctx = context ?: return
        val names = arrayOf(getString(R.string.theme_system), getString(R.string.theme_light), getString(R.string.theme_dark))
        val keys = arrayOf("system", "light", "dark")
        val cur = keys.indexOf(Prefs.theme(ctx)).coerceAtLeast(0)
        val d = AlertDialog.Builder(ctx)
            .setTitle(R.string.theme)
            .setSingleChoiceItems(names, cur) { dlg, which ->
                Prefs.setTheme(ctx, keys[which])
                dlg.dismiss()
            }.show()
        Accent.tintDialog(d)
    }

    private fun pickLang() {
        val ctx = context ?: return
        val names = arrayOf("العربية", "English")
        val cur = if (Prefs.lang(ctx) == "en") 1 else 0
        val d = AlertDialog.Builder(ctx)
            .setTitle(R.string.language)
            .setSingleChoiceItems(names, cur) { dlg, which ->
                Prefs.setLang(ctx, if (which == 1) "en" else "ar")
                dlg.dismiss()
                // restart the shell so every screen takes the new language
                val i = Intent(ctx, MainActivity::class.java)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                startActivity(i)
            }.show()
        Accent.tintDialog(d)
    }

    private fun fontDialog() {
        val ctx = context ?: return
        val dp = resources.displayMetrics.density
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((22 * dp).toInt(), (10 * dp).toInt(), (22 * dp).toInt(), 0)
        }
        val fonts = listOf(FontScale.FONT_DEFAULT to R.string.font_system,
            FontScale.FONT_SERIF to R.string.font_serif,
            FontScale.FONT_MONO to R.string.font_mono,
            FontScale.FONT_FILE to R.string.font_custom)
        val rg = RadioGroup(ctx)
        val cur = FontScale.fontName(ctx)
        fonts.forEach { (key, label) ->
            rg.addView(RadioButton(ctx).apply {
                setText(label)
                tag = key
                isChecked = key == cur
                setTextColor(ContextCompat.getColor(ctx, R.color.text_main))
            })
        }
        col.addView(rg)
        val sizeLabel = TextView(ctx).apply {
            setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            textSize = 13f
        }
        val seek = SeekBar(ctx).apply {
            max = FontScale.PCT_MAX - FontScale.PCT_MIN
            progress = FontScale.percent(ctx) - FontScale.PCT_MIN
        }
        fun upd() {
            sizeLabel.text = getString(R.string.font_size) + ": " +
                (seek.progress + FontScale.PCT_MIN) + "%"
        }
        upd()
        col.addView(sizeLabel)
        col.addView(seek)
        val d = AlertDialog.Builder(ctx)
            .setTitle(R.string.font_face)
            .setView(col)
            .setPositiveButton(R.string.ok) { _, _ ->
                val sel = rg.checkedRadioButtonId
                val rb = rg.findViewById<RadioButton>(sel)
                val key = rb?.tag as? String ?: FontScale.FONT_DEFAULT
                if (key == FontScale.FONT_FILE && !FontScale.hasCustomFile(ctx)) {
                    fontPick.launch("*/*")
                } else {
                    ctx.getSharedPreferences("settings", 0).edit().putString("font", key).apply()
                }
                ctx.getSharedPreferences("settings", 0).edit()
                    .putInt("fontsize", seek.progress + FontScale.PCT_MIN).apply()
                refreshValues()
                FontScale.applyTree(ctx, activity?.window?.decorView)
                (activity as? MainActivity)?.let { buildRows(); FontScale.applyTree(ctx, it.window.decorView) }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        Accent.tintDialog(d)
    }

    private fun aboutDialog() {
        val ctx = context ?: return
        val d = AlertDialog.Builder(ctx)
            .setTitle(R.string.app_name)
            .setMessage(getString(R.string.version_line) + "\n\n" + getString(R.string.privacy_note))
            .setPositiveButton(R.string.ok, null)
            .show()
        Accent.tintDialog(d)
    }
}
