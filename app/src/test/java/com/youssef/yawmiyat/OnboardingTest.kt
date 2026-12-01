package com.youssef.yawmiyat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.Button
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class OnboardingTest {
    private fun ctx() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun png(a: android.app.Activity, name: String) {
        val v = a.window.decorView; val dm = a.resources.displayMetrics
        v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, dm.widthPixels, dm.heightPixels)
        val b = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b)); File("/tmp/shots").mkdirs()
        File("/tmp/shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun settle(p: androidx.viewpager2.widget.ViewPager2, i: Int) {
        p.setCurrentItem(i, false)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }
    private fun run(lang: String) {
        Prefs.setLang(ctx(), lang)
        val a = Robolectric.buildActivity(OnboardingActivity::class.java).setup().get()
        val pager = a.findViewById<androidx.viewpager2.widget.ViewPager2>(R.id.pager)
        val n = a.findViewById<Button>(R.id.btnNext)
        val skip = a.findViewById<View>(R.id.btnSkip)
        assertEquals(0, pager.currentItem)
        assertEquals(a.getString(R.string.onb_next), n.text.toString())
        assertEquals(View.VISIBLE, skip.visibility)
        png(a, "onb1_$lang")
        n.performClick(); n.performClick()
        settle(pager, 2)
        assertEquals(2, pager.currentItem)
        png(a, "onb3_$lang")
        n.performClick()
        settle(pager, 3)
        assertEquals(3, pager.currentItem)
        assertEquals(a.getString(R.string.onb_get_started), n.text.toString())
        assertEquals(View.INVISIBLE, skip.visibility)
        png(a, "onb4_$lang")
        assertFalse(Prefs.onboardingDone(a))
        n.performClick()
        assertTrue(Prefs.onboardingDone(a))
    }
    @Test fun skipEndsIntro() {
        val a = Robolectric.buildActivity(OnboardingActivity::class.java).setup().get()
        a.findViewById<View>(R.id.btnSkip).performClick()
        assertTrue(Prefs.onboardingDone(a)); assertTrue(a.isFinishing)
    }
    @Test fun walkthroughArabic() = run("ar")
    @Test fun walkthroughEnglish() = run("en")
    @Test fun notShownAgainAfterFirstRun() {
        Prefs.setOnboardingDone(ctx())
        val a = Robolectric.buildActivity(OnboardingActivity::class.java).setup().get()
        assertTrue(a.isFinishing)
    }
}
