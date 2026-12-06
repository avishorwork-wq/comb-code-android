package app.combcode

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract

data class Parsed(val kind: String, val label: String, val title: String, val detail: String, val action: String?, val run: ((Context) -> Unit)?, val tone: Int = 0)

object Payloads {
    val types = listOf("text" to "Text or link", "wifi" to "Wi-Fi", "contact" to "Contact", "phone" to "Phone", "sms" to "SMS", "email" to "Email", "geo" to "Location", "event" to "Event")

    fun fields(t: String): List<Pair<String, String>> = when (t) {
        "wifi" -> listOf("ssid" to "Network name", "pass" to "Wi-Fi password")
        "contact" -> listOf("name" to "Name", "phone" to "Phone", "email" to "Email", "org" to "Company")
        "phone" -> listOf("phone" to "Phone number")
        "sms" -> listOf("phone" to "Phone number", "msg" to "Message")
        "email" -> listOf("to" to "Email address", "sub" to "Subject", "body" to "Message")
        "geo" -> listOf("lat" to "Latitude", "lon" to "Longitude")
        "event" -> listOf("title" to "Title", "start" to "Start (YYYY-MM-DD HH:MM)", "end" to "End (YYYY-MM-DD HH:MM)", "loc" to "Location")
        else -> emptyList()
    }

    private fun icsLocal(s: String): String? {
        val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}):(\\d{2})$").find(s.trim()) ?: return null
        val g = m.groupValues
        return g[1] + g[2] + g[3] + "T" + g[4] + g[5] + "00"
    }

    fun build(t: String, f: Map<String, String>): String {
        fun g(k: String) = (f[k] ?: "").trim()
        return when (t) {
            "wifi" -> if (g("ssid").isEmpty()) "" else Wifi.payload(g("ssid"), g("pass"), f["sec"] ?: "WPA")
            "contact" -> if (g("name").isEmpty()) "" else "BEGIN:VCARD\nVERSION:3.0\nFN:" + g("name") + "\n" +
                (if (g("phone").isNotEmpty()) "TEL:" + g("phone") + "\n" else "") +
                (if (g("email").isNotEmpty()) "EMAIL:" + g("email") + "\n" else "") +
                (if (g("org").isNotEmpty()) "ORG:" + g("org") + "\n" else "") + "END:VCARD"
            "phone" -> if (g("phone").isEmpty()) "" else "tel:" + g("phone").filter { it.isDigit() || it == '+' }
            "sms" -> if (g("phone").isEmpty()) "" else "SMSTO:" + g("phone").filter { it.isDigit() || it == '+' } + ":" + g("msg")
            "email" -> if (g("to").isEmpty()) "" else "mailto:" + g("to") +
                listOfNotNull(g("sub").takeIf { it.isNotEmpty() }?.let { "subject=" + Uri.encode(it) }, g("body").takeIf { it.isNotEmpty() }?.let { "body=" + Uri.encode(it) })
                    .let { if (it.isEmpty()) "" else "?" + it.joinToString("&") }
            "geo" -> if (g("lat").isEmpty() || g("lon").isEmpty()) "" else "geo:" + g("lat") + "," + g("lon")
            "event" -> {
                val s = icsLocal(g("start"))
                if (g("title").isEmpty() || s == null) "" else "BEGIN:VEVENT\nSUMMARY:" + g("title") + "\nDTSTART:" + s + "\n" +
                    (icsLocal(g("end"))?.let { "DTEND:$it\n" } ?: "") + (if (g("loc").isNotEmpty()) "LOCATION:" + g("loc") + "\n" else "") + "END:VEVENT"
            }
            else -> ""
        }
    }

    private fun qp(t: String, k: String): String? {
        for (p in t.substringAfter('?', "").split('&')) { val i = p.indexOf('='); if (i > 0 && p.substring(0, i).equals(k, true)) return Uri.decode(p.substring(i + 1)) }
        return null
    }

    private fun go(i: Intent): (Context) -> Unit = { c ->
        try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { android.widget.Toast.makeText(c, "No app can open this", android.widget.Toast.LENGTH_SHORT).show() }
    }

    private fun icsTime(v: String): Pair<Long, Boolean>? {
        val s = v.trim(); val z = s.endsWith("Z"); val c = s.removeSuffix("Z")
        val sdf = java.text.SimpleDateFormat(if (c.length == 8) "yyyyMMdd" else "yyyyMMdd'T'HHmmss", java.util.Locale.US)
        if (z) sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return try { Pair(sdf.parse(c)!!.time, c.length == 8) } catch (e: Exception) { null }
    }

    private fun contact(name: String, phone: String, email: String, org: String): Parsed {
        val i = Intent(Intent.ACTION_INSERT).setType(ContactsContract.Contacts.CONTENT_TYPE)
            .putExtra(ContactsContract.Intents.Insert.NAME, name)
        if (phone.isNotEmpty()) i.putExtra(ContactsContract.Intents.Insert.PHONE, phone)
        if (email.isNotEmpty()) i.putExtra(ContactsContract.Intents.Insert.EMAIL, email)
        if (org.isNotEmpty()) i.putExtra(ContactsContract.Intents.Insert.COMPANY, org)
        return Parsed("contact", "Contact", name, listOf(phone, email, org).filter { it.isNotEmpty() }.joinToString("  "), "Add contact", go(i))
    }

    private val ticketRe = Regex("^PRISM-TICKET/1\\r?\\nEXP:(\\d+)(?:\\r?\\n([\\s\\S]*))?$")

    private fun left(ms: Long): String {
        var s = maxOf(0L, Math.round(ms / 1000.0)); val d = s / 86400; s %= 86400; val h = s / 3600; s %= 3600; val m = s / 60
        return if (d > 0) "$d d $h h" else if (h > 0) "$h h $m min" else if (m > 0) "$m min" else "under a minute"
    }

    /** Expiring ticket: "PRISM-TICKET/1", "EXP:<unix seconds>", then the text. Checked against the phone clock. */
    fun ticket(t: String, nowMs: Long): Parsed? {
        val m = ticketRe.find(t.trim()) ?: return null
        val exp = (m.groupValues[1].toLongOrNull() ?: return null) * 1000
        if (exp / 1000 > 99999999999L) return null
        val fmt = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(exp))
        val body = m.groupValues[2].trim()
        return if (nowMs > exp) Parsed("ticket", "Expired $fmt", body, "The expiry time inside this code has passed, so the reader will not treat it as valid. The content is shown for reference only.", null, null, 2)
        else Parsed("ticket", "Valid until $fmt", body, "Valid for another ${left(exp - nowMs)}. The expiry time is inside the code itself; the reader checks it against your clock.", null, null, 1)
    }

    fun parse(t0: String): Parsed? {
        val t = t0.trim(); val u = t.uppercase()
        ticket(t, System.currentTimeMillis())?.let { return it }
        Wifi.parse(t)?.let { w -> return Parsed("wifi", "Wi-Fi network", w.ssid, if (w.sec == "nopass") "Open network" else "Secured (" + w.sec + ")", "Connect", null) }
        if (u.startsWith("TEL:")) { val n = t.substring(4); return Parsed("phone", "Phone number", n, "", "Call", go(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(n))))) }
        if (u.startsWith("SMSTO:") || u.startsWith("SMS:")) {
            val rest = t.substring(t.indexOf(':') + 1)
            var num = rest; var msg = ""
            val q = rest.indexOf('?'); val c = rest.indexOf(':')
            if (c >= 0 && (q < 0 || c < q)) { num = rest.substring(0, c); msg = rest.substring(c + 1) }
            else if (q >= 0) { num = rest.substring(0, q); msg = qp(rest, "body") ?: "" }
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(num))).putExtra("sms_body", msg)
            return Parsed("sms", "Text message", num, msg, "Text", go(i))
        }
        if (u.startsWith("MAILTO:")) {
            val to = t.substring(7).substringBefore('?')
            val sub = qp(t, "subject") ?: ""
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + to)).putExtra(Intent.EXTRA_SUBJECT, sub).putExtra(Intent.EXTRA_TEXT, qp(t, "body") ?: "")
            return Parsed("email", "Email", to, sub, "Email", go(i))
        }
        if (u.startsWith("MATMSG:")) {
            val f = HashMap<String, String>()
            for (p in t.substring(7).split(';')) { val k = p.indexOf(':'); if (k > 0) f[p.substring(0, k).uppercase()] = p.substring(k + 1) }
            val to = f["TO"] ?: return null
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + to)).putExtra(Intent.EXTRA_SUBJECT, f["SUB"] ?: "").putExtra(Intent.EXTRA_TEXT, f["BODY"] ?: "")
            return Parsed("email", "Email", to, f["SUB"] ?: "", "Email", go(i))
        }
        if (u.startsWith("GEO:")) {
            val co = t.substring(4).substringBefore('?').substringBefore(';')
            return Parsed("geo", "Location", co, "", "Open map", go(Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + co + "?q=" + Uri.encode(co)))))
        }
        if (u.startsWith("BEGIN:VCARD")) {
            val f = HashMap<String, String>()
            for (line in t.lines()) { val k = line.indexOf(':'); if (k > 0) { val key = line.substring(0, k).substringBefore(';').uppercase(); if (!f.containsKey(key)) f[key] = line.substring(k + 1).trim() } }
            val name = f["FN"] ?: f["N"]?.split(';')?.filter { it.isNotEmpty() }?.reversed()?.joinToString(" ") ?: return null
            return contact(name, f["TEL"] ?: "", f["EMAIL"] ?: "", f["ORG"]?.replace(";", " ") ?: "")
        }
        if (u.startsWith("MECARD:")) {
            val f = HashMap<String, String>()
            for (p in t.substring(7).split(';')) { val k = p.indexOf(':'); if (k > 0) f[p.substring(0, k).uppercase()] = p.substring(k + 1) }
            val name = (f["N"] ?: return null).split(',').reversed().joinToString(" ").trim()
            return contact(name, f["TEL"] ?: "", f["EMAIL"] ?: "", f["ORG"] ?: "")
        }
        if (u.contains("BEGIN:VEVENT")) {
            val f = HashMap<String, String>()
            for (line in t.lines()) { val k = line.indexOf(':'); if (k > 0) { val key = line.substring(0, k).substringBefore(';').uppercase(); if (!f.containsKey(key)) f[key] = line.substring(k + 1).trim() } }
            val title = f["SUMMARY"] ?: "Event"
            val st = f["DTSTART"]?.let { icsTime(it) }
            val en = f["DTEND"]?.let { icsTime(it) }
            val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, title)
            f["LOCATION"]?.let { i.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
            if (st != null) { i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, st.first); i.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, st.second) }
            if (en != null) i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, en.first)
            val when_ = st?.let { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(it.first)) } ?: ""
            return Parsed("event", "Event", title, listOf(when_, f["LOCATION"] ?: "").filter { it.isNotEmpty() }.joinToString("  "), "Add to calendar", go(i))
        }
        if (u.startsWith("OTPAUTH://")) {
            val uri = Uri.parse(t)
            val title = uri.getQueryParameter("issuer") ?: (uri.path ?: "").trim('/').substringAfter(':')
            return Parsed("otp", "Authenticator setup", title.ifEmpty { "One-time password" }, "Opens in your authenticator app", "Open authenticator", go(Intent(Intent.ACTION_VIEW, uri)))
        }
        val crypto = listOf("bitcoin", "ethereum", "litecoin", "bitcoincash", "monero", "dogecoin", "dash")
        val sch = t.substringBefore(':').lowercase()
        if (sch in crypto && t.contains(':')) {
            val addr = t.substringAfter(':').substringBefore('?')
            val amt = qp(t, "amount")
            return Parsed("crypto", sch.replaceFirstChar { it.uppercase() } + " payment", addr, if (amt != null) "Amount $amt" else "", "Open wallet", go(Intent(Intent.ACTION_VIEW, Uri.parse(t))))
        }
        if (u.startsWith("MARKET://") || (u.startsWith("HTTP") && t.contains("play.google.com/store/apps"))) {
            val id = Uri.parse(t).getQueryParameter("id") ?: ""
            return Parsed("app", "App", id.ifEmpty { "Google Play app" }, "Google Play", "Open in Play Store", go(Intent(Intent.ACTION_VIEW, Uri.parse(t))))
        }
        return null
    }
}
