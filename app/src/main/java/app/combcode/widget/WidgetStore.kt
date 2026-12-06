package app.combcode.widget

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.combcode.Secure
import app.combcode.SigningKey
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Per-widget protection: plain, signed with this device's key, locked with a password, or both. The password is kept encrypted under a key that never leaves the Android Keystore. */
object WidgetStore {
    const val PLAIN = "plain"; const val SIGNED = "signed"; const val LOCKED = "locked"; const val BOTH = "both"
    private const val ALIAS = "comb_widget_pw"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun mode(ctx: Context, id: Int): String = prefs(ctx).getString("m$id", PLAIN) ?: PLAIN

    fun set(ctx: Context, id: Int, mode: String, password: String) {
        val e = prefs(ctx).edit().putString("m$id", mode)
        if (mode == LOCKED || mode == BOTH) e.putString("p$id", encrypt(password)) else e.remove("p$id")
        e.apply()
    }

    fun forget(ctx: Context, id: Int) { prefs(ctx).edit().remove("m$id").remove("p$id").apply(); Code.delete(ctx, id) }

    /** The bytes to draw for [text] in this widget's mode. Locking takes a moment, so call this off the main thread. */
    fun payload(ctx: Context, id: Int, text: String): ByteArray {
        val raw = text.take(1500).toByteArray(Charsets.UTF_8)
        val m = mode(ctx, id)
        val lock = m == LOCKED || m == BOTH
        val sign = m == SIGNED || m == BOTH
        if (!lock && !sign) return raw
        val pw = if (lock) decrypt(prefs(ctx).getString("p$id", null)) ?: "" else ""
        val keys = if (sign) SigningKey.get(ctx) else null
        return Secure.seal(raw, pw, "argon2id", keys?.first, keys?.second)
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return g.generateKey()
    }
    private fun encrypt(pw: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(pw.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }
    private fun decrypt(s: String?): String? {
        if (s == null) return null
        return try {
        val b = Base64.decode(s, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12))
        String(c.doFinal(b, 12, b.size - 12), Charsets.UTF_8)
    } catch (e: Exception) { null }
    }
}
