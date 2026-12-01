package com.youssef.yawmiyat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
abstract class ShotBase {
    fun shot(lang: String, tab: Int, name: String) {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        Prefs.setLang(ctx, lang)
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        a.select(tab)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val v = a.window.decorView
        val dm = a.resources.displayMetrics
        v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, dm.widthPixels, dm.heightPixels)
        val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        val f = File("/tmp/shots/$name.png"); f.parentFile!!.mkdirs()
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

@Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
class ShotPhone : ShotBase() {
    @Test fun ar() = shot("ar", 0, "phone_ar_home")
    @Test fun en() = shot("en", 0, "phone_en_home")
    @Test fun enCal() = shot("en", 1, "phone_en_cal")
}
@Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
class ShotTabP : ShotBase() {
    @Test fun en() = shot("en", 0, "tabP_en_home")
    @Test fun ar() = shot("ar", 1, "tabP_ar_cal")
}
@Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
class ShotTabL : ShotBase() {
    @Test fun en() = shot("en", 0, "tabL_en_home")
    @Test fun arCal() = shot("ar", 1, "tabL_ar_cal")
}
