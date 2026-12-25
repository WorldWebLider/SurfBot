package uz.nurbek.surfbot

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer

/** Plays a recorded piece of a real game through the same eye + brain that run on the phone. */
@RunWith(AndroidJUnit4::class)
class BotTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val my = InstrumentationRegistry.getInstrumentation().context

    @Test fun eyeAndBrain() {
        val eye = Eye(ctx); eye.load()
        val miya = Miya(ctx); miya.boards(3)
        val times = my.assets.open("vaqt.txt").bufferedReader().readLines().filter { it.isNotBlank() }.map { it.toDouble() }
        val acts = ArrayList<String>(); var spent = 0L; var brain = 0L
        times.forEachIndexed { i, t ->
            val bmp = my.assets.open("k%03d.jpg".format(i)).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })!! }
            val full = ByteArray(800 * 450 * 4); bmp.copyPixelsToBuffer(ByteBuffer.wrap(full))
            val b = eye.buffer(); b.put(full); b.rewind()
            val s = System.nanoTime()
            miya.image(full, 800, 450); val d = eye.run(b); val m = System.nanoTime()
            val a = miya.step(t, d, 0.017)
            brain += System.nanoTime() - m; spent += System.nanoTime() - s
            if (a.isNotEmpty()) acts.add("%.2f %s".format(t, a))
        }
        Log.i("SINOV", "ko'z ${eye.name} ${eye.ms} ms; ${eye.note}")
        Log.i("SINOV", "kadr ${times.size}, o'rtacha ${spent / times.size / 1000000.0} ms, miya ${brain / times.size / 1000000.0} ms")
        acts.forEach { Log.i("SINOV", "harakat $it") }
        Log.i("SINOV", "holat ${miya.stats()}")
        assertTrue("harakatlar kam: $acts", acts.size >= 5)
        eye.close()
    }

    @Test fun secrets() {
        val s = Settings(ctx); s.youtubeKey = "abcd-1234"; assertTrue(Settings(ctx).youtubeKey == "abcd-1234"); s.youtubeKey = ""
        assertTrue(Settings(ctx).youtubeKey == "")
    }
}
