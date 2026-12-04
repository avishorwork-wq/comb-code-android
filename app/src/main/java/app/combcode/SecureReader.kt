package app.combcode

import android.content.Context

/** Signature state shown on the result card. */
data class SigInfo(val state: Int, val name: String?, val fp: String) {
    companion object { const val NONE = 0; const val VERIFIED = 1; const val UNKNOWN = 2; const val INVALID = 3
        val none = SigInfo(NONE, null, "") }
}

sealed class Reading {
    abstract val sig: SigInfo
    class Plain(val text: String, override val sig: SigInfo, val wasLocked: Boolean = false) : Reading()
    class Locked(val bytes: ByteArray, override val sig: SigInfo) : Reading()
    class Bad(val msg: String, override val sig: SigInfo) : Reading()
}

object SecureReader {
    fun issuers(ctx: Context): List<Issuers.Issuer> = try {
        val json = ctx.assets.open("issuers.json").bufferedReader().use { it.readText() }
        val fields = Issuers.extractStringFields(json)
        val out = ArrayList<Issuers.Issuer>(); var n: String? = null
        for ((k, v) in fields) { if (k == "name") n = v else if (k == "fingerprint" && n != null) { out.add(Issuers.Issuer(n, v)); n = null } }
        out
    } catch (e: Exception) { emptyList() }

    private fun sigOf(r: Secure.Result, list: List<Issuers.Issuer>): SigInfo = when {
        !r.signed -> SigInfo.none
        r.signatureValid != 1 -> SigInfo(SigInfo.INVALID, null, r.signerFingerprint)
        else -> { val i = Issuers.find(list, r.signerFingerprint)
            if (i != null) SigInfo(SigInfo.VERIFIED, i.name, r.signerFingerprint) else SigInfo(SigInfo.UNKNOWN, null, r.signerFingerprint) }
    }

    fun interpret(bytes: ByteArray, list: List<Issuers.Issuer>): Reading {
        if (!Secure.isSecure(bytes)) return Reading.Plain(String(bytes, Charsets.UTF_8), SigInfo.none)
        val r = Secure.open(bytes, "", null)
        val sig = sigOf(r, list)
        return when {
            r.needsPassword -> Reading.Locked(bytes, sig)
            r.err != null -> Reading.Bad(r.err!!, sig)
            else -> Reading.Plain(String(r.bytes!!, Charsets.UTF_8), sig)
        }
    }

    /** Heavy (Argon2id): call off the main thread. */
    fun unlock(bytes: ByteArray, password: String, list: List<Issuers.Issuer>): Reading {
        val r = Secure.open(bytes, password, null)
        val sig = sigOf(r, list)
        return if (r.bytes != null) Reading.Plain(String(r.bytes!!, Charsets.UTF_8), sig, true) else Reading.Bad(r.err ?: "Could not open", sig)
    }
}
