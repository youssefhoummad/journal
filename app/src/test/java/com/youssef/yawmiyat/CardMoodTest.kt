package com.youssef.yawmiyat

import android.content.Context
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The timeline card shows the emoji picked from the full picker, not only the four faces. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class CardMoodTest {

    private fun bind(n: Note): String {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Prefs.setLang(ctx, "ar")
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val adapter = EntryAdapter(a) {}
        val holder = adapter.onCreateViewHolder(FrameLayout(a), 0)
        adapter.submit(listOf(n))
        adapter.onBindViewHolder(holder, 0)
        return holder.meta.text.toString()
    }

    @Test fun customEmojiAppearsOnTheCard() {
        val meta = bind(Note(title = "قهوة", mood = -1, moodCustom = "☕",
            blocks = mutableListOf(Block.Text("صباح الخير"))))
        assertTrue(meta, meta.contains("☕"))
    }

    @Test fun presetFaceStillAppearsOnTheCard() {
        val meta = bind(Note(title = "نزهة", mood = 3, blocks = mutableListOf(Block.Text("مشيت"))))
        assertTrue(meta, meta.contains(Moods.emoji(3)))
    }
}
