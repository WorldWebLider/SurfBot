package uz.nurbek.soxta

import android.app.Activity
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import kotlin.math.abs

class Oyin : Activity(), TextureView.SurfaceTextureListener {
    private var rang = Color.rgb(40, 60, 120)
    private var x0 = 0f; private var y0 = 0f; private var t0 = 0L

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val f = FrameLayout(this).apply { setBackgroundColor(Color.rgb(40, 60, 120)) }
        val t = TextureView(this).apply { surfaceTextureListener = this@Oyin }
        f.addView(t, FrameLayout.LayoutParams(1, 1, Gravity.CENTER))
        // something always moves, so the screen capture gets new frames; a swipe changes the colour (to measure the delay)
        f.addView(object : View(this) {
            private val q = android.graphics.Paint(); private var n = 0
            override fun onDraw(c: android.graphics.Canvas) {
                n++; q.color = rang; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), q)
                q.color = Color.WHITE; val x = (n * 12 % maxOf(1, width)).toFloat(); c.drawRect(x, height * .4f, x + 60, height * .6f, q)
                postInvalidateOnAnimation()
            }
        }, FrameLayout.LayoutParams(-1, -1))
        // 16:9 picture in the middle, like the real game keeps its picture height
        f.addOnLayoutChangeListener { v: View, l, tp, r, bt, _, _, _, _ ->
            val h = bt - tp; val w = h * 16 / 9; val lp = t.layoutParams
            if (r - l > h && lp.height != h) v.post { lp.width = w; lp.height = h; t.layoutParams = lp }
            Log.i("SOXTA", "ekran ${r - l}x$h")
        }
        setContentView(f)
        window.insetsController?.hide(WindowInsets.Type.systemBars())
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { rang = if (rang == Color.rgb(40, 60, 120)) Color.rgb(120, 60, 40) else Color.rgb(40, 60, 120); x0 = e.x; y0 = e.y; t0 = e.eventTime }
            MotionEvent.ACTION_UP -> {
                val dx = e.x - x0; val dy = e.y - y0
                val n = if (abs(dx) < 40 && abs(dy) < 40) "tegish" else if (abs(dx) > abs(dy)) (if (dx > 0) "ong" else "chap") else if (dy > 0) "sirpanish" else "sakrash"
                Log.i("SOXTA", "$n ${e.eventTime - t0} ms, video ${try { p?.currentPosition } catch (x: Exception) { -1 }}")
            }
        }
        return true
    }

    private var p: MediaPlayer? = null
    override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) {
        if (p != null) { p?.setSurface(Surface(s)); return }
        try {
            val a = assets.openFd("oyin.mp4")
            p = MediaPlayer().apply { setDataSource(a.fileDescriptor, a.startOffset, a.length); setSurface(Surface(s)); isLooping = true; setOnPreparedListener { it.start() }; prepareAsync() }
        } catch (e: Exception) { Log.w("SOXTA", "video yo'q") }
    }
    override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) {}
    override fun onSurfaceTextureDestroyed(s: SurfaceTexture) = false
    override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
}
