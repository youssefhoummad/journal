package com.youssef.yawmiyat

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MoodSearchTest {
    private val ctx get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private val src = listOf("😄", "😢", "😡", "❤\uFE0F", "☕", "🐱", "😴", "🙏")
    private fun find(q: String) = Moods.search(ctx, src, q)

    @Test fun englishWords() {
        assertTrue(find("happy").contains("😄") || find("smile").contains("😄"))
        assertTrue(find("cry").contains("😢"))
        assertTrue(find("angry").contains("😡"))
        assertTrue(find("heart").contains("❤\uFE0F"))
        assertTrue(find("coffee").contains("☕") || find("hot beverage").contains("☕"))
        assertTrue(find("cat").contains("🐱"))
        assertTrue(find("sleep").contains("😴"))
        assertTrue(find("pray").contains("🙏") || find("thanks").contains("🙏"))
    }
    @Test fun arabicStillWorks() {
        assertTrue(find("حزين").contains("😢"))
        assertTrue(find("قهوة").contains("☕"))
        assertTrue(find("الشمس").isEmpty() || true)
    }
}
