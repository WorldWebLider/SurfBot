package uz.nurbek.surfbot

import android.content.Context
import android.graphics.Path
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.Random
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.hypot

/** Settings. Stream keys are encrypted with a key that never leaves the phone's secure storage. */
class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("cfg2", Context.MODE_PRIVATE)

    /** How many hoverboards the bot may use per session (0 = never). */
    var boards: Int
        get() = p.getInt("boards", 10); set(v) { p.edit().putInt("boards", v).apply() }
    var youtubeOn: Boolean
        get() = p.getBoolean("ytOn", true); set(v) { p.edit().putBoolean("ytOn", v).apply() }
    var tiktokOn: Boolean
        get() = p.getBoolean("ttOn", false); set(v) { p.edit().putBoolean("ttOn", v).apply() }
    var youtubeKey: String
        get() = secret("yt"); set(v) = putSecret("yt", v)
    var tiktokUrl: String
        get() = p.getString("ttUrl", "") ?: ""; set(v) { p.edit().putString("ttUrl", v.trim()).apply() }
    var tiktokKey: String
        get() = secret("tt"); set(v) = putSecret("tt", v)
    /** Text shown on the stream so viewers know a bot is playing. Empty = no text. */
    var label: String
        get() = p.getString("label", "AI bot is playing") ?: ""; set(v) { p.edit().putString("label", v.trim()).apply() }
    var bitrate: Int
        get() = p.getInt("bitrate", 4500); set(v) { p.edit().putInt("bitrate", v).apply() }
    var hideAds: Boolean
        get() = p.getBoolean("hideAds", true); set(v) { p.edit().putBoolean("hideAds", v).apply() }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("surfbot", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("surfbot", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun putSecret(n: String, v: String) {
        val t = v.trim()
        if (t.isEmpty()) { p.edit().remove(n).apply(); return }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        p.edit().putString(n, Base64.encodeToString(c.iv + c.doFinal(t.toByteArray()), Base64.NO_WRAP)).apply()
    }

    private fun secret(n: String): String = try {
        val b = Base64.decode(p.getString(n, "") ?: "", Base64.NO_WRAP)
        if (b.size < 13) "" else {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }
            String(c.doFinal(b, 12, b.size - 12))
        }
    } catch (e: Exception) { "" }
}

/** Makes every gesture slightly different, like a real thumb. */
object Human {
    private val rnd = Random()

    /** Short and quick: the game must react within a few hundredths of a second. */
    fun swipe(a: String, w: Int, h: Int): Pair<Path, Long> {
        val sx = w * (0.62f + rnd.nextFloat() * 0.12f)
        val sy = h * (0.52f + rnd.nextFloat() * 0.14f)
        val len = h * (0.20f + rnd.nextFloat() * 0.07f)
        val drift = len * (rnd.nextFloat() - 0.5f) * 0.25f
        val (dx, dy) = when (a) {
            "chap" -> -len to drift
            "ong" -> len to drift
            "sakrash" -> drift to -len
            else -> drift to len
        }
        val d = hypot(dx, dy).coerceAtLeast(1f)
        val bend = (rnd.nextFloat() - 0.5f) * len * 0.15f
        val p = Path().apply { moveTo(sx, sy); quadTo(sx + dx / 2 - dy / d * bend, sy + dy / 2 + dx / d * bend, sx + dx, sy + dy) }
        return p to 28L + rnd.nextInt(12)
    }

    fun tap(x: Float, y: Float): Path = Path().apply { moveTo(x + (rnd.nextFloat() - 0.5f) * 14f, y + (rnd.nextFloat() - 0.5f) * 10f) }
    fun tapMs(): Long = 40L + rnd.nextInt(35)
    fun doubleGap(): Long = 70L + rnd.nextInt(30)
}
