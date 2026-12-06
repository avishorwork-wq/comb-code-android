package app.combcode

import android.content.Context

/** Signer fingerprints this phone trusts: its own key, plus any the user confirms from a scan. */
object TrustStore {
    const val NAME = "Trusted signer"
    private const val FILE = "trust"
    private const val KEY = "fps"

    fun list(ctx: Context): List<Issuers.Issuer> {
        val own = try { Secure.fingerprint(SigningKey.get(ctx).second) } catch (e: Throwable) { null }
        val out = ArrayList<Issuers.Issuer>()
        if (own != null) out.add(Issuers.Issuer("you", own))
        for (fp in prefs(ctx).getStringSet(KEY, emptySet()).orEmpty()) out.add(Issuers.Issuer(NAME, fp))
        return out
    }

    fun add(ctx: Context, fp: String) {
        val p = prefs(ctx)
        p.edit().putStringSet(KEY, HashSet(p.getStringSet(KEY, emptySet()).orEmpty()) + fp).apply()
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
