package app.combcode

import android.content.Context
import java.io.File

/** Device signing key (P-256). Private scalar stays in app-private no-backup storage. */
object SigningKey {
    fun get(ctx: Context): Pair<ByteArray, ByteArray> {
        val f = File(ctx.noBackupFilesDir, "signing_key.bin")
        if (f.exists() && f.length() == 32L) { val priv = f.readBytes(); return priv to Secure.p256Keygen(priv) }
        val (priv, pub) = Secure.generateSigningKey()
        f.writeBytes(priv)
        return priv to pub
    }
}
