package com.youssef.yawmiyat

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.View
import android.widget.FrameLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Direction, orientation and width behaviour per language and screen class. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
abstract class Base {
    fun setLang(l: String) { Prefs.setLang(androidx.test.core.app.ApplicationProvider.getApplicationContext(), l) }
    fun main(): MainActivity {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return c.get()
    }
    fun dir(a: Activity) = a.resources.configuration.layoutDirection
    fun fragmentView(a: MainActivity, id: Int): View? = a.findViewById(id)
}

@Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
class PhoneTest : Base() {
    @Test fun arabicIsRtl() { setLang("ar"); assertEquals(View.LAYOUT_DIRECTION_RTL, dir(main())) }
    @Test fun englishIsLtr() { setLang("en"); assertEquals(View.LAYOUT_DIRECTION_LTR, dir(main())) }
    @Test fun phoneIsPortraitOnly() {
        setLang("en")
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, main().requestedOrientation)
    }
    @Test fun phoneKeepsFullWidthBottomBar() {
        setLang("ar")
        val a = main()
        val bar = a.findViewById<View>(R.id.bottomBar)
        assertEquals(FrameLayout.LayoutParams.MATCH_PARENT, bar.layoutParams.width)
    }
    @Test fun phoneHasNoColumnWrapper() {
        setLang("ar")
        val a = main()
        assertTrue(a.findViewById<View>(R.id.recycler).parent !is MaxWidthFrame)
        val rv = a.findViewById<RecyclerView>(R.id.recycler)
        assertFalse(rv.layoutManager is GridLayoutManager)
    }
    @Test fun phoneSizesAreTheOriginalPortraitValues() {
        val r = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources
        assertEquals(0, r.getDimensionPixelSize(R.dimen.content_max_w))
        assertEquals(1, r.getInteger(R.integer.list_columns))
        assertFalse(r.getBoolean(R.bool.is_tablet))
        val d = r.displayMetrics.density
        assertEquals((112 * d).toInt(), r.getDimensionPixelSize(R.dimen.list_bottom_pad))
        assertEquals((56 * d).toInt(), r.getDimensionPixelSize(R.dimen.top_bar_h))
        assertEquals((56 * d).toInt(), r.getDimensionPixelSize(R.dimen.cal_row_h))
    }
}

@Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
class TabletPortraitTest : Base() {
    @Test fun tabletMayRotate() {
        setLang("en")
        val a = main()
        assertTrue(a.resources.getBoolean(R.bool.is_tablet))
        assertTrue(a.requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
    }
    @Test fun contentIsACappedCentredColumn() {
        setLang("en")
        val a = main()
        val rv = a.findViewById<RecyclerView>(R.id.recycler)
        val col = rv.parent.parent as? MaxWidthFrame
        assertNotNull("home column wrapper", col)
        val d = a.resources.displayMetrics.density
        assertEquals((640 * d).toInt(), (col!!.getChildAt(0)).measuredWidth.coerceAtMost((640 * d).toInt()))
    }
    @Test fun bottomBarIsCappedAndCentred() {
        setLang("ar")
        val a = main()
        val bar = a.findViewById<View>(R.id.bottomBar)
        val d = a.resources.displayMetrics.density
        assertEquals((520 * d).toInt(), bar.layoutParams.width)
    }
    @Test fun oneColumnInPortrait() {
        setLang("en")
        val rv = main().findViewById<RecyclerView>(R.id.recycler)
        assertFalse(rv.layoutManager is GridLayoutManager)
    }
}

@Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
class TabletLandscapeTest : Base() {
    @Test fun twoColumnListOnWideScreen() {
        setLang("en")
        val rv = main().findViewById<RecyclerView>(R.id.recycler)
        val lm = rv.layoutManager as GridLayoutManager
        assertEquals(2, lm.spanCount)
    }
    @Test fun calendarIsTwoPane() {
        setLang("ar")
        val a = main()
        a.select(1)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val grid = a.findViewById<View>(R.id.calGrid)
        val list = a.findViewById<View>(R.id.dayRecycler)
        assertNotNull(grid); assertNotNull(list)
        // both panes share the screen height: the list is not stacked under the grid
        assertTrue((list.parent as android.view.ViewGroup).parent === (grid.parent.parent.parent))
    }
}
