package com.youssef.yawmiyat

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MaxWidthFrameTest {
    private fun ctx() = Robolectric.buildActivity(Activity::class.java).get()

    @Test fun wideScreenCentresAColumn() {
        val c = ctx()
        val inner = View(c)
        val f = MaxWidthFrame(c, 640)
        f.addView(inner, ViewGroup.LayoutParams(-1, -1))
        f.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY))
        f.layout(0, 0, 1000, 500)
        assertEquals(1000, f.measuredWidth)
        assertEquals(640, inner.width)
        assertEquals(180, inner.left)
        assertEquals(820, inner.right)
        assertEquals(500, inner.height)
    }

    @Test fun narrowScreenIsNotCapped() {
        val c = ctx()
        val inner = View(c)
        val f = MaxWidthFrame(c, 640)
        f.addView(inner, ViewGroup.LayoutParams(-1, -1))
        f.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY))
        f.layout(0, 0, 400, 300)
        assertEquals(400, inner.width)
        assertEquals(0, inner.left)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port") fun phoneGetsTheViewItself() {
        val c = ctx()
        val v = FrameLayout(c)
        assertSame(v, MaxWidthFrame.wrap(c, v, R.dimen.content_max_w))
    }

    @Test @Config(qualifiers = "w800dp-h1280dp-port") fun tabletGetsAWrapper() {
        val c = ctx()
        val v = FrameLayout(c)
        val w = MaxWidthFrame.wrap(c, v, R.dimen.content_max_w)
        assert(w is MaxWidthFrame && (w as ViewGroup).getChildAt(0) === v)
    }
}
