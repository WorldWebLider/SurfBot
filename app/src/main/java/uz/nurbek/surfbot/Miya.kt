package uz.nurbek.surfbot

import android.content.Context
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File
import java.util.Locale

/** The bot's brain: the same Python code that plays on the computer. */
class Miya(ctx: Context) {
    private val bot: PyObject

    init {
        if (!Python.isStarted()) Python.start(AndroidPlatform(ctx.applicationContext))
        val x = File(ctx.filesDir, "xotira_bosh.json")
        ctx.assets.open("xotira.json").use { i -> x.outputStream().use { i.copyTo(it) } }
        val dir = File(ctx.filesDir, "xotira").apply { mkdirs() }
        // The brain is a small zip next to the app, so it can be replaced without touching the rest.
        val z = File(ctx.filesDir, "miya.zip")
        ctx.assets.open("miya.zip").use { i -> z.outputStream().use { i.copyTo(it) } }
        val py = Python.getInstance()
        py.getModule("sys")["path"]!!.callAttr("insert", 0, z.absolutePath)
        bot = py.getModule("telefon").callAttr("Bot", x.absolutePath, dir.absolutePath)
    }

    fun boards(n: Int) { bot.callAttr("sozla", n) }
    fun stop() { bot.callAttr("toxta") }
    /** Full screen, 450 px high, RGBA. */
    fun image(a: ByteArray, w: Int, h: Int) { bot.callAttr("rasm", a, w, h) }
    fun step(t: Double, d: FloatArray, spent: Double): String = bot.callAttr("qadam", t, d, d.size / 6, spent).toString()
    fun outside(): Boolean = bot.callAttr("reklama").toBoolean()
    fun stats(): String = bot.callAttr("holat").toString()
    fun playing(): Boolean = bot["miya"]?.let { it.toString() != "None" } ?: false

    companion object { fun num(s: String, k: String): Int = Regex("\"$k\": (-?\\d+)").find(s)?.groupValues?.get(1)?.toInt() ?: 0
        fun f(v: Float) = String.format(Locale.US, "%.0f", v) }
}
