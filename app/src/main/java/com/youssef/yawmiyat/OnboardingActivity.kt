package com.youssef.yawmiyat

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2

/** First-run intro: swipeable pages (feature tile, title, body), page dots, Skip,
 *  and a last page for language and appearance. Shown once; Skip or the last button
 *  writes onboarding_done. Storage is local-only, and the last page says so. */
class OnboardingActivity : BaseActivity() {

    private class Feature(val icon: Int, val title: Int, val body: Int)
    private val features = listOf(
        Feature(R.drawable.ic_edit_small, R.string.onb_p1_t, R.string.onb_p1_d),
        Feature(R.drawable.ic_calendar, R.string.onb_p2_t, R.string.onb_p2_d),
        Feature(R.drawable.ic_lock, R.string.onb_p3_t, R.string.onb_p3_d)
    )
    private val total get() = features.size + 1

    private lateinit var pager: ViewPager2
    private lateinit var btn: Button
    private lateinit var skip: View
    private var lang = "ar"
    private var theme = "system"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Prefs.onboardingDone(this)) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }
        lang = Prefs.lang(this)
        theme = Prefs.theme(this)
        setContentView(MaxWidthFrame.wrap(this, layoutInflater.inflate(R.layout.activity_onboarding, null), R.dimen.editor_max_w))
        pager = findViewById(R.id.pager)
        btn = findViewById(R.id.btnNext)
        skip = findViewById(R.id.btnSkip)
        pager.adapter = PagesAdapter()
        pager.offscreenPageLimit = total
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = update(position)
        })
        btn.setOnClickListener {
            if (pager.currentItem < total - 1) pager.currentItem = pager.currentItem + 1 else save()
        }
        skip.setOnClickListener { save() }
        update(0)
    }

    private fun update(pos: Int) {
        val last = pos == total - 1
        btn.setText(if (last) R.string.onb_get_started else R.string.onb_next)
        skip.visibility = if (last) View.INVISIBLE else View.VISIBLE
        val dots = findViewById<LinearLayout>(R.id.dots)
        dots.removeAllViews()
        val d = resources.displayMetrics.density
        for (i in 0 until total) {
            val v = View(this)
            v.setBackgroundResource(R.drawable.onb_dot)
            val w = if (i == pos) 24 else 10
            val lp = LinearLayout.LayoutParams((w * d).toInt(), (10 * d).toInt())
            lp.marginStart = (3 * d).toInt(); lp.marginEnd = (3 * d).toInt()
            v.layoutParams = lp
            v.alpha = if (i == pos) 1f else 0.3f
            dots.addView(v)
        }
    }

    private inner class PagesAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = total
        override fun getItemViewType(position: Int) = if (position < features.size) 0 else 1
        override fun onCreateViewHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder {
            val inf = LayoutInflater.from(parent.context)
            val v = inf.inflate(if (type == 0) R.layout.page_onb_feature else R.layout.page_onb_setup, parent, false)
            v.layoutParams = ViewGroup.LayoutParams(-1, -1)
            return object : RecyclerView.ViewHolder(v) {}
        }
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
            val v = h.itemView
            if (position < features.size) {
                val f = features[position]
                val ic = v.findViewById<ImageView>(R.id.onbIcon)
                ic.setImageResource(f.icon)
                ic.setColorFilter(getColor(R.color.accent_sage))
                v.findViewById<TextView>(R.id.onbTitle).setText(f.title)
                v.findViewById<TextView>(R.id.onbBody).setText(f.body)
            } else {
                val ar = v.findViewById<RadioButton>(R.id.langAr)
                val en = v.findViewById<RadioButton>(R.id.langEn)
                ar.isChecked = lang == "ar"; en.isChecked = lang == "en"
                ar.setOnClickListener { lang = "ar" }
                en.setOnClickListener { lang = "en" }
                val s = v.findViewById<RadioButton>(R.id.themeSystem)
                val l = v.findViewById<RadioButton>(R.id.themeLight)
                val dk = v.findViewById<RadioButton>(R.id.themeDark)
                s.isChecked = theme == "system" || (theme != "light" && theme != "dark")
                l.isChecked = theme == "light"; dk.isChecked = theme == "dark"
                s.setOnClickListener { theme = "system" }
                l.setOnClickListener { theme = "light" }
                dk.setOnClickListener { theme = "dark" }
            }
        }
    }

    private fun save() {
        Prefs.setOnboardingDone(this)
        Prefs.setTheme(this, theme)
        Prefs.setLang(this, lang)
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(i)
        finish()
    }
}
