package app.combcode

data class WifiNet(val ssid: String, val pass: String, val sec: String, val hidden: Boolean)

object Wifi {
    private fun esc(s: String) = buildString { for (c in s) { if (c == '\\' || c == ';' || c == ',' || c == ':' || c == '"') append('\\'); append(c) } }
    fun payload(ssid: String, pass: String, sec: String, hidden: Boolean = false): String =
        "WIFI:T:" + (if (sec == "nopass") "nopass" else sec) + ";S:" + esc(ssid) + ";" + (if (sec == "nopass") "" else "P:" + esc(pass) + ";") + (if (hidden) "H:true;" else "") + ";"

    fun parse(t: String): WifiNet? {
        if (!t.startsWith("WIFI:", ignoreCase = true)) return null
        val body = t.substring(5)
        val f = HashMap<String, String>()
        var i = 0
        while (i < body.length) {
            val k = body.indexOf(':', i); if (k < 0) break
            val key = body.substring(i, k)
            val sb = StringBuilder(); var j = k + 1
            while (j < body.length && body[j] != ';') { if (body[j] == '\\' && j + 1 < body.length) j++; sb.append(body[j]); j++ }
            f[key.uppercase()] = sb.toString(); i = j + 1
        }
        val ssid = f["S"] ?: return null
        return WifiNet(ssid, f["P"] ?: "", (f["T"] ?: "nopass").let { if (it.isEmpty()) "nopass" else it }, f["H"].equals("true", true))
    }
}
