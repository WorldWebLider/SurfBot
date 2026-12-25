package uz.nurbek.surfbot

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.provider.Settings as Sys

class MainActivity : Activity() {
    private val cfg by lazy { Settings(this) }
    private val ink = Color.rgb(235, 238, 245)
    private val dim = Color.rgb(150, 158, 175)
    private val bg = Color.rgb(14, 18, 28)
    private val cardBg = Color.rgb(26, 32, 46)
    private val green = Color.rgb(38, 170, 90)
    private val red = Color.rgb(205, 60, 60)
    private val blue = Color.rgb(48, 98, 190)
    private lateinit var info: TextView
    private lateinit var bigBtn: TextView
    private lateinit var p1: TextView
    private lateinit var p2: TextView
    private lateinit var liveBtn: TextView
    private lateinit var liveInfo: TextView
    private lateinit var recBtn: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(c: Int, r: Int = 14) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = bg
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(20), dp(16), dp(32)) }

        root.addView(text("NB Plays Bot", 26f, ink, true))
        info = text("", 14f, dim).also { root.addView(it) }

        val run = card(root, "1. Ruxsatlar (bir marta)")
        p1 = button(run, "Suzuvchi oyna") { startActivity(Intent(Sys.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        p2 = button(run, "Maxsus imkoniyatlar") { startActivity(Intent(Sys.ACTION_ACCESSIBILITY_SETTINGS)) }
        run.addView(text("Ikkinchisi yoqilmasa: Настройки → Приложения → NB Plays Bot → ⋮ → «Разрешить ограниченные настройки», keyin qayta urinib ko'ring.", 12f, dim))

        val go = card(root, "2. Bot")
        bigBtn = button(go, "") { if (BotService.instance == null) start() else stopService(Intent(this, BotService::class.java)) }
        go.addView(text("Ruxsat oynasida «Весь экран» ni tanlang. O'yin yotiq holatda ochiladi. O'ng tomondagi dumaloq tugma botni yoqadi va o'chiradi (▶ / ■). Ovozni pasaytirish tugmasini 2 marta tez bossangiz ham bo'ladi.", 13f, dim))

        val st = card(root, "3. Strim")
        st.addView(text("Kalitlar shu telefonda shifrlanib saqlanadi. Ularni hech kimga ko'rsatmang.", 12f, dim))
        switch(st, "YouTube", cfg.youtubeOn) { cfg.youtubeOn = it }
        val yk = field(st, "YouTube strim kaliti", cfg.youtubeKey, true)
        switch(st, "TikTok", cfg.tiktokOn) { cfg.tiktokOn = it }
        val tu = field(st, "TikTok server manzili (rtmp://…)", cfg.tiktokUrl, false)
        val tk = field(st, "TikTok strim kaliti", cfg.tiktokKey, true)
        val lb = field(st, "Strimdagi yozuv (ixtiyoriy, bo'sh qoldirsa bo'ladi)", cfg.label, false)
        liveBtn = button(st, "") {
            cfg.youtubeKey = yk.text.toString(); cfg.tiktokUrl = tu.text.toString(); cfg.tiktokKey = tk.text.toString(); cfg.label = lb.text.toString()
            val s = BotService.instance
            when {
                s == null -> toast("Avval 2-bo'limda botni ishga tushiring")
                s.live.any { it } -> { s.stopStreams(); toast("Strim to'xtatildi") }
                else -> toast(s.startStreams() ?: "Ulanmoqda…")
            }
        }
        liveInfo = text("", 13f, dim).also { st.addView(it) }
        recBtn = button(st, "") { BotService.instance?.let { if (it.isRecording) it.stopRecording() else it.startRecording() } ?: toast("Avval botni ishga tushiring") }
        switch(st, "Reklama paytida tomoshabinga pauza ekrani", cfg.hideAds) { cfg.hideAds = it }

        val se = card(root, "4. Skeytlar")
        val bt = text("", 15f, ink)
        fun showBoards() { bt.text = if (cfg.boards == 0) "Bot skeyt ishlatmaydi" else "Bir ishga tushirishda ko'pi bilan ${cfg.boards} ta" }
        se.addView(bt); showBoards()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }.also { se.addView(it) }
        for ((t, d) in listOf("−5" to -5, "+5" to 5)) row.addView(chip(t) { cfg.boards = (cfg.boards + d).coerceIn(0, 50); showBoards() })
        se.addView(text("O'yindagi skeytlaringiz sonidan 5 ta kam qilib qo'ying: masalan 25 ta bo'lsa, 20. Shunda tugab qolmaydi. Bot hech narsa sotib olmaydi, kalit sarflamaydi va reklama tugmasini bosmaydi.", 12f, dim))

        setContentView(ScrollView(this).apply { setBackgroundColor(bg); isFillViewport = true; addView(root) })
        val ask = mutableListOf(android.Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) ask += android.Manifest.permission.POST_NOTIFICATIONS
        requestPermissions(ask.toTypedArray(), 9)
    }

    private fun text(t: String, s: Float, c: Int, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = s; setTextColor(c); if (bold) typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(4), 0, dp(4))
    }

    private fun card(root: LinearLayout, t: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = round(cardBg); setPadding(dp(16), dp(12), dp(16), dp(14))
        addView(text(t, 17f, ink, true))
    }.also { root.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(14) }) }

    private fun button(to: LinearLayout, t: String, f: () -> Unit) = TextView(this).apply {
        text = t; textSize = 16f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        background = round(blue, 12); setPadding(dp(14), dp(14), dp(14), dp(14)); isClickable = true; setOnClickListener { f(); refresh() }
    }.also { to.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8); bottomMargin = dp(4) }) }

    private fun chip(t: String, f: () -> Unit) = TextView(this).apply {
        text = t; textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; background = round(blue, 12); setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(dp(72), dp(48)).apply { rightMargin = dp(10); topMargin = dp(6); bottomMargin = dp(6) }
    }

    private fun switch(to: LinearLayout, t: String, v: Boolean, f: (Boolean) -> Unit) = Switch(this).apply {
        text = t; textSize = 15f; setTextColor(ink); isChecked = v; setPadding(0, dp(10), 0, dp(6)); setOnCheckedChangeListener { _, x -> f(x) }
    }.also { to.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }

    private fun field(to: LinearLayout, h: String, v: String, secret: Boolean) = EditText(this).apply {
        hint = h; setText(v); setTextColor(ink); setHintTextColor(dim); textSize = 15f; isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or (if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }.also { to.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); Sinov.intent(cfg, i) }

    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { refresh(); ui.postDelayed(this, 1000) } }
    override fun onResume() { super.onResume(); ui.post(tick) }
    override fun onPause() { ui.removeCallbacks(tick); super.onPause() }

    private fun refresh() {
        val o = Sys.canDrawOverlays(this); val a = GestureService.instance != null; val s = BotService.instance
        val ok = Color.rgb(36, 60, 50)
        put(p1, if (o) "✅ Suzuvchi oyna" else "Suzuvchi oynaga ruxsat berish", if (o) ok else blue)
        put(p2, if (a) "✅ Maxsus imkoniyatlar" else "Maxsus imkoniyatlarda yoqish", if (a) ok else blue)
        put(bigBtn, if (s == null) "Ishga tushirish" else "Butunlay to'xtatish", if (s == null) green else red)
        val live = s?.live ?: BooleanArray(2); val any = live.any { it }
        put(liveBtn, if (any) "Strimni to'xtatish" else "Strimni boshlash", if (any) red else green)
        put(liveInfo, "YouTube: ${if (live[0]) "efirda 🔴" else "yo'q"}   TikTok: ${if (live[1]) "efirda 🔴" else "yo'q"}")
        put(recBtn, if (s?.isRecording == true) "Videoni to'xtatish va saqlash" else "Video yozish (Galereyaga)")
        val j = s?.stats ?: "{}"
        put(info, if (s == null) "O'chiq" else buildString {
            append(s.state)
            if (s.ready) append("\nKo'z: ${s.eyeInfo}\n${s.eyeNote}\nBatareya: ${s.heatInfo}")
            if (j.length > 5) append("\n${Miya.num(j, "fps")} kadr/s, kechikish ${Miya.num(j, "ms")} ms (+${Miya.num(j, "qosh")})\nO'yinlar: ${Miya.num(j, "oyin")}, o'rtacha ${Miya.num(j, "ortacha")} s, eng uzuni ${Miya.num(j, "rekord")} s")
        })
    }

    /** Faqat o'zgargan narsani qayta chizadi: oyna har soniyada behuda yangilanmaydi. */
    private fun put(v: TextView, t: String, c: Int? = null) {
        if (v.text.toString() != t) v.text = t
        if (c != null && v.tag != c) { v.tag = c; v.background = round(c, 12) }
    }

    private fun start() {
        if (!Sys.canDrawOverlays(this) || GestureService.instance == null) { toast("Avval 1-bo'limdagi ikkala ruxsatni bering"); return }
        val m = getSystemService(MediaProjectionManager::class.java)
        val i = if (Build.VERSION.SDK_INT >= 34) m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else m.createScreenCaptureIntent()
        startActivityForResult(i, 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(q: Int, r: Int, d: Intent?) {
        super.onActivityResult(q, r, d)
        if (q == 1 && r == RESULT_OK && d != null) startForegroundService(Intent(this, BotService::class.java).putExtra(BotService.EXTRA_DATA, d))
    }
}
