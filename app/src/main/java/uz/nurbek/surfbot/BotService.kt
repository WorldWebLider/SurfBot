package uz.nurbek.surfbot

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
import android.widget.TextView
import android.widget.Toast
import com.pedro.common.ConnectChecker
import com.pedro.encoder.input.gl.render.RenderMode
import com.pedro.encoder.input.gl.render.filters.`object`.ImageFilterRender
import com.pedro.encoder.input.sources.audio.AudioSource
import com.pedro.encoder.input.sources.audio.InternalAudioSource
import com.pedro.encoder.input.sources.audio.NoAudioSource
import com.pedro.encoder.input.sources.video.ScreenSource
import com.pedro.library.multiple.MultiStream
import com.pedro.library.multiple.MultiType
import com.pedro.library.view.GlStreamInterface
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One screen capture feeds everything, because Android lets only one app capture the screen at a time:
 * screen -> (a) small picture for the bot, (b) encoder for YouTube / TikTok / mp4.
 */
class BotService : Service() {
    companion object {
        @Volatile var instance: BotService? = null
        const val EXTRA_DATA = "data"
        const val STOP = "stop"
        const val GAME = "com.kiloo.subwaysurf"
        const val YOUTUBE = 0
        const val TIKTOK = 1
        const val HOT = 46f       // battery °C at which the bot rests
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private val cfg by lazy { Settings(this) }
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var eye: Eye? = null
    private var miya: Miya? = null
    private var turner: View? = null
    private var bubble: TextView? = null
    private var screenW = 0
    private var screenH = 0

    @Volatile var active = false; private set
    @Volatile var ready = false; private set
    /** One line for the app's screen. */
    @Volatile var state = "Tayyorlanmoqda…"; private set
    @Volatile var stats = "{}"; private set
    val eyeInfo get() = eye?.let { "${it.name}, ${Miya.f(it.ms)} ms" } ?: "…"
    val eyeNote get() = eye?.note ?: ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { stopSelf(); return START_NOT_STICKY }
        if (intent == null || projection != null) return START_NOT_STICKY
        foreground()
        @Suppress("DEPRECATION")
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_DATA, Intent::class.java) else intent.getParcelableExtra(EXTRA_DATA)
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val p = getSystemService(MediaProjectionManager::class.java).getMediaProjection(Activity.RESULT_OK, data)
        if (p == null) { toast("Ekranga ruxsat berilmadi"); stopSelf(); return START_NOT_STICKY }
        p.registerCallback(object : MediaProjection.Callback() { override fun onStop() { main.post { stopSelf() } } }, main)
        projection = p
        registerReceiver(guard, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_BATTERY_CHANGED) })
        turnLandscape()
        thread = HandlerThread("bot", Process.THREAD_PRIORITY_DISPLAY).also { it.start() }
        waitLandscape(0)
        Thread {
            try {
                eye = Eye(this).also { it.load() }
                miya = Miya(this).also { it.boards(cfg.boards) }
                ready = true; say("Tayyor. O'yinda suzuvchi tugmani bosing")
                toast("Bot tayyor ✅ Suzuvchi tugmani bosing")
            } catch (e: Throwable) { Log.e("SurfBot", "init", e); say("Xato: ${e.message}"); toast("Xato: ${e.message}") }
            main.post { paint() }
        }.start()
        return START_NOT_STICKY
    }

    private fun say(s: String) { state = s }
    private fun toast(s: String) = main.post { Toast.makeText(this, s, Toast.LENGTH_LONG).show() }

    private fun foreground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("bot", "NB Plays Bot", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, BotService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "bot").setContentTitle("NB Plays Bot ishlayapti").setSmallIcon(R.drawable.ic_bot)
            .setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Butunlay to'xtatish", stop).build()).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) else startForeground(1, n)
    }

    // ---------- landscape ----------

    /** An invisible 1-pixel window that asks for landscape: the game then runs exactly like on the computer. */
    private fun turnLandscape() {
        val lp = WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            screenOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            preferredRefreshRate = 60f      // 120 Hz only heats the phone
            wholeScreen(this)
        }
        turner = View(this).also { wm.addView(it, lp) }
    }

    /** Overlay coordinates start at the real edge of the screen, not after the camera hole. */
    private fun wholeScreen(lp: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= 30) { lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; lp.fitInsetsTypes = 0 }
        else if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    private fun measure() {
        if (Build.VERSION.SDK_INT >= 30) { val b = wm.maximumWindowMetrics.bounds; screenW = b.width(); screenH = b.height() }
        else { val m = DisplayMetrics(); @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m); screenW = m.widthPixels; screenH = m.heightPixels }
    }

    private fun waitLandscape(n: Int) {
        measure()
        if (screenW > screenH) { main.postDelayed({ begin() }, 300); return }
        if (n > 40) { toast("Ekran yotiq holatga o'tmadi. Bot faqat yotiq ekranda ishlaydi."); stopSelf(); return }
        main.postDelayed({ waitLandscape(n + 1) }, 100)
    }

    private fun begin() {
        val p = projection ?: return
        measure()
        try { capture(p) } catch (e: Exception) { Log.e("SurfBot", "capture", e); toast("Ekranni olishda xato: ${e.message}"); stopSelf(); return }
        showBubble()
        main.postDelayed({ launchGame() }, 400)
    }

    private fun launchGame() {
        packageManager.getLaunchIntentForPackage(GAME)?.let {
            try { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { toast("Subway Surfers'ni o'zingiz oching") }
        } ?: toast("Telefonda Subway Surfers topilmadi")
    }

    // ---------- capture ----------

    private var viewW = 0
    private val viewH = Eye.H
    private var full = ByteArray(0)
    private var eyeBuf: ByteBuffer? = null

    private fun capture(p: MediaProjection) {
        val audio: AudioSource = if (Build.VERSION.SDK_INT >= 29 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            InternalAudioSource(p) else NoAudioSource()
        val s = MultiStream(this, arrayOf(checker(YOUTUBE), checker(TIKTOK)), null, null, null, ScreenSource(this, p), audio)
        val h = 720; val w = (h.toDouble() * screenW / screenH / 8).roundToInt() * 8
        val v = s.prepareVideo(w, h, cfg.bitrate * 1000, 60)
        val a = s.prepareAudio(44100, true, 128_000)
        Log.i("SurfBot", "ekran ${screenW}x$screenH, strim ${w}x$h, video $v, ovoz $a (${audio.javaClass.simpleName})")
        if (!v) toast("Bu telefonda strim videosi tayyorlanmadi. Bot baribir ishlaydi")
        stream = s; streamW = w; streamH = h
        viewW = w * viewH / h
        full = ByteArray(viewW * viewH * 4)
        eyeBuf = ByteBuffer.allocateDirect(Eye.W * viewH * 4).order(java.nio.ByteOrder.nativeOrder())
        startReader(s, glFormat())
        main.postDelayed(watch, 4000)
        addLabel()
    }

    /** Small picture for the bot. Phones disagree whether it is RGBX or RGBA; if the first guess is wrong, onImage switches to the other one. */
    private fun startReader(s: MultiStream, format: Int) {
        val r = ImageReader.newInstance(viewW, viewH, format, 3)
        r.setOnImageAvailableListener({ onImage(it) }, Handler(thread!!.looper))
        val old = reader; reader = r; readerFormat = format
        val gl = s.getGlInterface() as? GlStreamInterface
        // stopPreview() would end the screen capture, and Android 14+ does not allow to start it a second time: only the picture target is replaced
        if (s.isOnPreview && gl != null) { gl.deAttachPreview(); gl.attachPreview(r.surface); gl.setPreviewResolution(viewW, viewH) }
        else s.startPreview(r.surface, viewW, viewH)
        old?.close()
    }

    /** The picture type this phone's graphics chip will produce for the setup used by the stream library. */
    private fun glFormat(): Int = try {
        val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); val v = IntArray(2); EGL14.eglInitialize(d, v, 0, v, 1)
        val a = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, 0x3142, 1, EGL14.EGL_NONE)
        val c = arrayOfNulls<EGLConfig>(1); val n = IntArray(1); val id = IntArray(1)
        EGL14.eglChooseConfig(d, a, 0, c, 0, 1, n, 0); EGL14.eglGetConfigAttrib(d, c[0], EGL14.EGL_NATIVE_VISUAL_ID, id, 0)
        Log.i("SurfBot", "rasm turi: ${id[0]}")
        if (id[0] == PixelFormat.RGBA_8888) PixelFormat.RGBA_8888 else PixelFormat.RGBX_8888
    } catch (e: Exception) { PixelFormat.RGBX_8888 }
    private var readerFormat = PixelFormat.RGBX_8888
    private var switches = 0

    // Some phones leave a black strip beside the camera hole. The bot looks only at the part where the game is drawn.
    private var barL = 0
    private var barR = 0
    private var barN = 0
    private var gameX = 0
    private var gameW = 0

    private fun bars(b: ByteBuffer, rs: Int) {
        if (barN++ > 40 && barN % 60 != 0) return
        fun black(x: Int): Boolean {
            var y = 4
            while (y < viewH) {
                val o = y * rs + x * 4
                if ((b.get(o).toInt() and 255) > 8 || (b.get(o + 1).toInt() and 255) > 8 || (b.get(o + 2).toInt() and 255) > 8) return false
                y += 9
            }
            return true
        }
        val lim = viewW / 7
        var l = 0; while (l < lim && black(l)) l++
        var r = 0; while (r < lim && black(viewW - 1 - r)) r++
        if (barN == 1 || l < barL) barL = l
        if (barN == 1 || r < barR) barR = r
        val w = (viewW - barL - barR) and 1.inv()
        val x = if (w >= Eye.W) barL else 0; val nw = if (w >= Eye.W) w else viewW
        if (x != gameX || nw != gameW) { gameX = x; gameW = nw; Log.i("SurfBot", "o'yin joyi: $x + $nw / $viewW") }
    }

    private fun copy(img: Image) {
        val pl = img.planes[0]; val b = pl.buffer; val rs = pl.rowStride; val e = eyeBuf!!
        bars(b, rs)
        val x0 = (gameW - Eye.W) / 2 * 4
        e.rewind()
        for (y in 0 until viewH) {
            b.position(y * rs + gameX * 4); b.get(full, y * gameW * 4, gameW * 4)
            e.put(full, y * gameW * 4 + x0, Eye.W * 4)
        }
        e.rewind()
    }

    /** The bot looks at 45 pictures a second (30 when the phone is hot or has no NPU), so that the game itself stays smooth. */
    private var next = 0L
    private var heat = 0
    private var heatAt = 0L
    val heatInfo get() = "%.0f°C%s".format(temp, if (heat >= PowerManager.THERMAL_STATUS_MODERATE) ", telefon qizigan" else "")
    @Volatile private var temp = 0f
    private fun inTime(now: Long, npu: Boolean): Boolean {
        if (now - heatAt > 2_000_000_000L) { heatAt = now; heat = getSystemService(PowerManager::class.java).currentThermalStatus }
        val gap = 1_000_000_000L / if (npu && heat < PowerManager.THERMAL_STATUS_MODERATE) 45 else 30
        if (now < next - 2_000_000L) return false
        next = maxOf(next + gap, now + gap / 2)
        return true
    }

    private var pausedAt = 0L
    private var lastStats = 0L
    private var errors = 0

    /** If the phone gives no picture, say so instead of silently doing nothing. */
    private val watch = object : Runnable { override fun run() {
        if (instance == null) return
        if (active && System.nanoTime() - lastFrame > 4_000_000_000L) { say("Ekran tasviri kelmayapti. Botni butunlay to'xtatib, qayta ishga tushiring"); Log.w("SurfBot", "kadr yo'q, jami $frames") }
        main.postDelayed(this, 4000)
    } }
    private var frames = 0L
    @Volatile private var lastFrame = 0L

    private fun onImage(r: ImageReader) {
        val img = try { r.acquireLatestImage() } catch (e: UnsupportedOperationException) {
            if (r === reader && switches < 4) {
                switches++; val f = if (readerFormat == PixelFormat.RGBX_8888) PixelFormat.RGBA_8888 else PixelFormat.RGBX_8888
                Log.w("SurfBot", "rasm turi almashtirildi: $readerFormat -> $f (${e.message})"); reader = null
                main.post { stream?.let { startReader(it, f) } }
            }
            null
        } catch (e: Exception) { null } ?: return
        val now = System.nanoTime(); lastFrame = now
        if (frames++ % 600 == 0L) Log.i("SurfBot", "kadr $frames, faol $active, oldinda ${GestureService.instance?.front}")
        val t = if (now - img.timestamp in 0..300_000_000L) img.timestamp else now
        try {
            val m = miya; val e = eye; val g = GestureService.instance
            if (!ready || !active || m == null || e == null || g == null) return
            if (g.front != GAME) { waiting(g); return }
            if (pausedAt != 0L) { pausedAt = 0L; main.post { paint() } }
            if (!inTime(now, e.name == "NPU")) return
            copy(img)
            m.image(full, gameW, viewH)
            val d = e.run(eyeBuf!!)
            act(m.step(t / 1e9, d, (System.nanoTime() - t) / 1e9), g)
            if (now - lastStats > 1_000_000_000L) { lastStats = now; stats = m.stats(); state = "O'ynayapti"; pauseCard(m.outside()) }
            errors = 0
        } catch (e: Throwable) {
            Log.e("SurfBot", "kadr", e)      // one bad frame must not break the stream
            if (++errors == 30) { say("Xato: ${e.message}"); toast("Bot xatosi: ${e.message}"); main.post { if (active) toggle() } }
        } finally { img.close() }
    }

    /** Another app is in front: the bot does not touch anything. If an ad threw us into the shop, go back. */
    private fun waiting(g: GestureService) {
        val now = SystemClock.uptimeMillis()
        if (pausedAt == 0L) { pausedAt = now; miya?.stop(); state = "O'yin oldinda emas, bot kutyapti"; main.post { paint() }; adLeft = false }
        if (g.front == "com.android.vending" && !adLeft && now - pausedAt > 1500) { adLeft = true; main.post { g.back() } }
    }
    private var adLeft = false

    private fun act(a: String, g: GestureService) {
        if (a.isEmpty()) return
        val s = a.split(";")
        when (s[0]) {
            "teg" -> {
                val x = (gameX + gameW / 2f) * screenW / viewW + (s[1].toFloat() - 640f) * screenH / 720f; val y = s[2].toFloat() * screenH / 720f
                g.perform(Human.tap(x, y), Human.tapMs())
            }
            "orqaga" -> main.post { g.back() }
            "skeyt" -> {
                val x = screenW * 0.55f; val y = screenH * 0.45f
                g.doubleTap(Human.tap(x, y), Human.tap(x, y), 35, Human.doubleGap(), 35)
            }
            else -> { val (p, ms) = Human.swipe(s[0], screenW, screenH); g.perform(p, ms) }
        }
    }

    // ---------- on / off ----------

    fun toggle() = main.post {
        if (!ready) { toast("Bot hali tayyorlanmoqda…"); return@post }
        if (GestureService.instance == null) { toast("Maxsus imkoniyatlardan SurfBot'ni yoqing"); return@post }
        active = !active
        miya?.boards(cfg.boards)
        thread?.let { Handler(it.looper).post { miya?.stop() } }
        pausedAt = 0L; barN = 0
        state = if (active) "O'ynayapti" else "O'chiq. O'zingiz o'ynashingiz mumkin"
        if (!active) pauseCard(false)
        paint()
    }

    private val guard = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_SCREEN_OFF -> if (active) toggle()
                Intent.ACTION_BATTERY_CHANGED -> {
                    val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f; temp = t
                    if (t >= HOT && active) { toast("Telefon qizib ketdi (${t}°C). Bot to'xtadi, telefon dam olsin."); toggle() }
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        val d = resources.displayMetrics.density; val size = (40 * d).toInt()
        val tv = TextView(this).apply { textSize = 15f; gravity = Gravity.CENTER; setTextColor(Color.WHITE) }
        val lp = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START; x = screenW - size - (10 * d).toInt(); y = (screenH * 0.62f).toInt()
            wholeScreen(this)
        }
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var t0 = 0L; var moved = false
        tv.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; t0 = SystemClock.uptimeMillis(); moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - dx) > 14 || abs(e.rawY - dy) > 14) moved = true
                    if (moved) { lp.x = sx + (e.rawX - dx).toInt(); lp.y = sy + (e.rawY - dy).toInt(); wm.updateViewLayout(tv, lp) }
                }
                MotionEvent.ACTION_UP -> if (!moved) {
                    if (SystemClock.uptimeMillis() - t0 > 600) startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    else toggle()
                }
            }
            true
        }
        wm.addView(tv, lp); bubble = tv; paint()
    }

    private fun paint() {
        val tv = bubble ?: return
        val c = when { !ready -> Color.rgb(200, 150, 30); !active -> Color.rgb(90, 95, 105); pausedAt != 0L -> Color.rgb(200, 150, 30); else -> Color.rgb(30, 160, 70) }
        tv.text = when { !ready -> "…"; active -> "■"; else -> "▶" }
        tv.alpha = if (active) 0.55f else 0.85f
        tv.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c); setStroke((2 * resources.displayMetrics.density).toInt(), Color.WHITE) }
    }

    // ---------- YouTube + TikTok ----------

    private var stream: MultiStream? = null
    private var streamW = 0
    private var streamH = 0
    private val wanted = BooleanArray(2)
    private val urls = arrayOf("", "")
    val live = BooleanArray(2)
    private val names = arrayOf("YouTube", "TikTok")
    val isRecording get() = stream?.isRecording == true

    private fun checker(i: Int) = object : ConnectChecker {
        override fun onConnectionStarted(url: String) {}
        override fun onConnectionSuccess() { live[i] = true; toast("${names[i]}: efir boshlandi ✅"); main.post { stream?.requestKeyframe() } }
        override fun onConnectionFailed(reason: String) {
            live[i] = false
            if (!wanted[i]) return
            toast("${names[i]}: uzildi, 5 soniyadan keyin qayta ulanadi")
            main.post { stopOne(i) }
            main.postDelayed({ if (wanted[i]) connect(i) }, 5000)
        }
        override fun onDisconnect() { live[i] = false }
        override fun onAuthError() { live[i] = false; wanted[i] = false; toast("${names[i]}: strim kaliti noto'g'ri") }
        override fun onAuthSuccess() {}
    }

    /** Returns an error text or null. */
    fun startStreams(): String? {
        val yt = cfg.youtubeOn && cfg.youtubeKey.isNotEmpty(); val tt = cfg.tiktokOn && cfg.tiktokKey.isNotEmpty() && cfg.tiktokUrl.startsWith("rtmp")
        if (!yt && !tt) return "Avval YouTube yoki TikTok kalitini kiriting"
        if (stream == null) return "Avval botni ishga tushiring"
        if (yt) { urls[YOUTUBE] = "rtmps://a.rtmps.youtube.com:443/live2/${cfg.youtubeKey}"; wanted[YOUTUBE] = true; connect(YOUTUBE) }
        if (tt) { urls[TIKTOK] = cfg.tiktokUrl.trimEnd('/') + "/" + cfg.tiktokKey; wanted[TIKTOK] = true; connect(TIKTOK) }
        return null
    }

    private fun stopOne(i: Int) {
        val s = stream ?: return
        try { s.stopStream(MultiType.RTMP, i) } catch (e: Exception) {}
        // when the last output stops, the encoder must stop too, or the next connection is refused
        if ((0..1).none { it != i && live[it] } && s.isStreaming) try { s.stopStream() } catch (e: Exception) {}
    }

    private fun connect(i: Int) {
        val s = stream ?: return
        try { s.startStream(MultiType.RTMP, i, urls[i]) } catch (e: Exception) { Log.e("SurfBot", "strim", e); toast("${names[i]}: ${e.message}") }
    }

    fun stopStreams() {
        wanted.fill(false)
        val s = stream ?: return
        for (i in 0..1) try { s.stopStream(MultiType.RTMP, i) } catch (e: Exception) {}
        main.postDelayed({ if (!wanted.any { it } && s.isStreaming) try { s.stopStream() } catch (e: Exception) {}; live.fill(false) }, 700)
    }

    private fun overlay(b: Bitmap, sx: Float, sy: Float, x: Float, y: Float) = ImageFilterRender().apply {
        setImage(b); setScale(sx, sy); setPosition(x, y); renderMode = RenderMode.OUTPUT      // viewers only, the bot does not see it
    }

    private fun addLabel() {
        val t = cfg.label; if (t.isEmpty()) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f; color = Color.WHITE }
        val w = p.measureText(t) + 36; val h = 46f
        val b = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.drawRoundRect(RectF(0f, 0f, w, h), 23f, 23f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 10, 15, 25) })
        c.drawText(t, 18f, 32f, p)
        val sx = 100f * w / streamW; val sy = 100f * h / streamH
        stream?.getGlInterface()?.addFilter(overlay(b, sx, sy, 50f - sx / 2, 97f - sy))
    }

    private var card: ImageFilterRender? = null

    /** While an ad or an unknown screen is up, viewers see a card. */
    private fun pauseCard(on: Boolean) {
        val want = on && cfg.hideAds && (stream?.isStreaming == true || isRecording)
        if (want == (card != null)) return
        val gl = stream?.getGlInterface() ?: return
        if (want) {
            val b = Bitmap.createBitmap(640, 296, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.rgb(16, 24, 32))
            c.drawText("One moment…", 320f, 160f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 44f; textAlign = Paint.Align.CENTER })
            card = overlay(b, 100f, 100f, 0f, 0f).also { gl.addFilter(it) }
        } else { card?.let { gl.removeFilter(it) }; card = null }
    }

    // ---------- mp4 ----------

    private var file: File? = null

    fun startRecording() {
        val s = stream ?: return; if (s.isRecording) return
        val f = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir, "nbplays_${System.currentTimeMillis()}.mp4"); file = f
        try { s.startRecord(f.absolutePath) { }; toast("Video yozilyapti") } catch (e: Exception) { toast("Yozish xatosi: ${e.message}") }
    }

    fun stopRecording() {
        val s = stream ?: return; if (!s.isRecording) return
        s.stopRecord(); val f = file ?: return
        main.postDelayed({ Thread { gallery(f) }.start() }, 800)
    }

    private fun gallery(f: File) {
        if (Build.VERSION.SDK_INT < 29 || !f.exists()) return
        try {
            val v = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, f.name); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/NBPlays")
            }
            val u = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v) ?: return
            contentResolver.openOutputStream(u)?.use { o -> f.inputStream().use { it.copyTo(o) } }
            f.delete(); toast("Video Galereyaga saqlandi")
        } catch (e: Exception) { toast("Saqlanmadi: ${e.message}") }
    }

    override fun onDestroy() {
        active = false; ready = false; instance = null
        wanted.fill(false)
        try { unregisterReceiver(guard) } catch (e: Exception) {}
        for (v in listOf(bubble, turner)) v?.let { try { wm.removeView(it) } catch (e: Exception) {} }
        stream?.let { s ->
            try {
                for (i in 0..1) s.stopStream(MultiType.RTMP, i)
                if (s.isRecording) { s.stopRecord(); file?.let { f -> Thread { gallery(f) }.start() } }
                s.release()
            } catch (e: Exception) { Log.w("SurfBot", "stop", e) }
        }
        thread?.quitSafely(); reader?.close(); projection?.stop()
        val e = eye; Thread { Thread.sleep(300); e?.close() }.start()
        super.onDestroy()
    }
}
