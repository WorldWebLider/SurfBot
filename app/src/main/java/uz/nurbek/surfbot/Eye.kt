package uz.nurbek.surfbot

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.system.Os
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The bot's eye: YOLO model. Input: 800x450 RGBA. Output: [class, confidence, x1, y1, x2, y2] * n in 800x450 units.
 * Tries the phone's NPU first and keeps it only if it sees the same things as the CPU and is faster.
 */
class Eye(private val ctx: Context) {
    companion object { const val W = 800; const val H = 450; const val N = 5040; const val C = 10 }

    private val env = OrtEnvironment.getEnvironment()
    private lateinit var ses: OrtSession
    var name = "CPU"; private set
    var ms = 0f; private set
    var note = ""; private set
    private val out = FloatArray((4 + C) * N)

    fun load() {
        val f = File(ctx.filesDir, "koz.onnx")
        ctx.assets.open("koz.onnx").use { i -> if (!f.exists() || f.length() != i.available().toLong()) f.outputStream().use { i.copyTo(it) } }
        val test = testImage()
        val cpu = env.createSession(f.absolutePath, OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(min(3, max(2, Runtime.getRuntime().availableProcessors() - 4)))      // the game needs the other cores
            addConfigEntry("session.intra_op.allow_spinning", "0")      // waiting threads must sleep, not burn the processor
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        })
        ses = cpu
        val a = run(test); val tc = speed(test, 6)
        ms = tc
        try {
            Os.setenv("ADSP_LIBRARY_PATH", ctx.applicationInfo.nativeLibraryDir, true)
            val npu = env.createSession(f.absolutePath, OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2); addConfigEntry("session.intra_op.allow_spinning", "0")
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                addQnn(mapOf("backend_path" to "libQnnHtp.so", "htp_performance_mode" to "sustained_high_performance", "enable_htp_fp16_precision" to "1",
                    "htp_graph_finalization_optimization_mode" to "3"))
            })
            ses = npu
            val b = run(test); val tn = speed(test, 20)
            val ok = same(a, b)
            note = "NPU %.0f ms, CPU %.0f ms%s".format(tn, tc, if (ok) "" else ", NPU farq qildi")
            if (ok && tn < tc) { name = "NPU"; ms = tn; cpu.close() } else { ses = cpu; npu.close() }
        } catch (e: Throwable) {
            ses = cpu; note = "NPU ishlamadi: ${e.message?.take(80)}"; Log.w("SurfBot", "npu", e)
        }
        Log.i("SurfBot", "ko'z: $name $ms ms; $note")
    }

    private fun speed(b: ByteBuffer, n: Int): Float {
        val t = LongArray(n) { val s = System.nanoTime(); run(b); System.nanoTime() - s }
        t.sort(); return t[n / 2] / 1e6f
    }

    private fun testImage(): ByteBuffer {
        val bmp = ctx.assets.open("sinov.png").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inPremultiplied = true })!! }
        return buffer().also { bmp.copyPixelsToBuffer(it); it.rewind() }
    }

    fun buffer(): ByteBuffer = ByteBuffer.allocateDirect(W * H * 4).order(ByteOrder.nativeOrder())

    private fun same(a: FloatArray, b: FloatArray): Boolean {
        val n = a.size / 6; if (n == 0) return false
        var ok = 0
        for (i in 0 until n) for (j in 0 until b.size / 6) {
            if (a[i * 6] == b[j * 6] && (2..5).all { abs(a[i * 6 + it] - b[j * 6 + it]) < 8f }) { ok++; break }
        }
        return ok >= n * 0.75f && abs(b.size / 6 - n) <= 2
    }

    @Synchronized fun run(buf: ByteBuffer): FloatArray {
        buf.rewind()
        OnnxTensor.createTensor(env, buf, longArrayOf(1, H.toLong(), W.toLong(), 4), OnnxJavaType.UINT8).use { t ->
            ses.run(mapOf("rasm" to t)).use { r -> (r[0] as OnnxTensor).floatBuffer.get(out) }
        }
        // best class per anchor, threshold, sort, NMS inside one class
        class B(val k: Int, val p: Float, val x1: Float, val y1: Float, val x2: Float, val y2: Float)
        val l = ArrayList<B>(64)
        for (i in 0 until N) {
            var p = 0.3f; var k = -1
            for (c in 0 until C) { val v = out[(4 + c) * N + i]; if (v > p) { p = v; k = c } }
            if (k < 0) continue
            val cx = out[i]; val cy = out[N + i] - 12f; val w = out[2 * N + i] / 2; val h = out[3 * N + i] / 2
            l.add(B(k, p, (cx - w) * 1.25f, (cy - h) * 1.25f, (cx + w) * 1.25f, (cy + h) * 1.25f))
        }
        l.sortByDescending { it.p }
        val r = ArrayList<B>(16)
        for (b in l) {
            if (r.none { a -> a.k == b.k && iou(a.x1, a.y1, a.x2, a.y2, b.x1, b.y1, b.x2, b.y2) > 0.5f }) r.add(b)
            if (r.size >= 60) break
        }
        val o = FloatArray(r.size * 6)
        r.forEachIndexed { i, b ->
            o[i * 6] = b.k.toFloat(); o[i * 6 + 1] = b.p
            o[i * 6 + 2] = max(0f, b.x1); o[i * 6 + 3] = max(0f, b.y1); o[i * 6 + 4] = min(W.toFloat(), b.x2); o[i * 6 + 5] = min(H.toFloat(), b.y2)
        }
        return o
    }

    private fun iou(ax1: Float, ay1: Float, ax2: Float, ay2: Float, bx1: Float, by1: Float, bx2: Float, by2: Float): Float {
        val w = min(ax2, bx2) - max(ax1, bx1); val h = min(ay2, by2) - max(ay1, by1)
        if (w <= 0 || h <= 0) return 0f
        return w * h / ((ax2 - ax1) * (ay2 - ay1) + (bx2 - bx1) * (by2 - by1) - w * h)
    }

    fun close() { try { ses.close() } catch (e: Exception) {} }
}
