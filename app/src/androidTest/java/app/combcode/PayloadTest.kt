package app.combcode

import org.junit.Test

class PayloadTest {
    private fun chk(name: String, ok: Boolean, info: String = "") { android.util.Log.i("PAYLOAD", (if (ok) "PASS " else "FAIL ") + name + " " + info) }
    private fun exp(name: String, raw: String, kind: String, title: String) {
        val p = Payloads.parse(raw)
        chk(name, p != null && p.kind == kind && p.title == title, "got=" + p?.kind + "/" + p?.title + "/" + p?.detail + "/" + p?.action)
    }
    @Test fun payloads() {
        for (m in 0..1) for (e in 0..3) android.util.Log.i("PAYLOAD", "CAP mode=" + m + " ecc=" + e + " sizes0-5=" + (0..5).map { Native.capacity(it, e, m) })
        // standard strings from other generators
        exp("wifi escaped", "WIFI:T:WPA;S:Cafe\\;Net;P:pa\\:ss;;", "wifi", "Cafe;Net")
        exp("wifi open", "WIFI:T:nopass;S:Guest;;", "wifi", "Guest")
        exp("tel", "tel:+972501234567", "phone", "+972501234567")
        exp("smsto", "SMSTO:+972501234567:hello there", "sms", "+972501234567")
        exp("sms uri", "sms:+15551234?body=hi", "sms", "+15551234")
        exp("mailto", "mailto:a@b.com?subject=Hi&body=yo", "email", "a@b.com")
        exp("matmsg", "MATMSG:TO:a@b.com;SUB:Hello;BODY:Body;;", "email", "a@b.com")
        exp("geo", "geo:32.0853,34.7818", "geo", "32.0853,34.7818")
        exp("vcard", "BEGIN:VCARD\nVERSION:3.0\nFN:Avi Shor\nTEL;TYPE=CELL:+972500000000\nEMAIL:a@b.com\nORG:Comb\nEND:VCARD", "contact", "Avi Shor")
        exp("vcard N only", "BEGIN:VCARD\nVERSION:3.0\nN:Shor;Avi;;;\nEND:VCARD", "contact", "Avi Shor")
        exp("mecard", "MECARD:N:Shor,Avi;TEL:+972500000000;EMAIL:a@b.com;;", "contact", "Avi Shor")
        exp("vevent", "BEGIN:VCALENDAR\nBEGIN:VEVENT\nSUMMARY:Launch\nDTSTART:20261225T180000Z\nDTEND:20261225T190000Z\nLOCATION:Tel Aviv\nEND:VEVENT\nEND:VCALENDAR", "event", "Launch")
        exp("otpauth", "otpauth://totp/Acme:avi@x.com?secret=ABCDEF&issuer=Acme", "otp", "Acme")
        exp("bitcoin", "bitcoin:bc1qxyz?amount=0.01", "crypto", "bc1qxyz")
        exp("ethereum", "ethereum:0xabc123", "crypto", "0xabc123")
        exp("play", "https://play.google.com/store/apps/details?id=com.example.app", "app", "com.example.app")
        chk("plain url not typed", Payloads.parse("https://getcombcode.github.io/") == null)
        chk("plain text not typed", Payloads.parse("hello world") == null)
        val nowS = System.currentTimeMillis() / 1000
        val fut = Payloads.parse("PRISM-TICKET/1\nEXP:" + (nowS + 7200) + "\nGate 4")
        chk("ticket valid", fut != null && fut.kind == "ticket" && fut.tone == 1 && fut.title == "Gate 4" && fut.label.startsWith("Valid until "), "got=" + fut?.label + "/" + fut?.detail)
        val past = Payloads.parse("PRISM-TICKET/1\nEXP:" + (nowS - 60) + "\nGate 4")
        chk("ticket expired", past != null && past.tone == 2 && past.label.startsWith("Expired "), "got=" + past?.label)
        chk("ticket malformed is plain", Payloads.parse("PRISM-TICKET/1\nEXP:xx\nGate 4") == null)
        // create -> parse roundtrip
        fun rt(t: String, f: Map<String, String>, kind: String, title: String) {
            val raw = Payloads.build(t, f); exp("roundtrip " + t, raw, kind, title)
        }
        rt("wifi", mapOf("ssid" to "My;Net", "pass" to "p:w,1", "sec" to "WPA"), "wifi", "My;Net")
        rt("contact", mapOf("name" to "Dana Levi", "phone" to "+9725", "email" to "d@x.com", "org" to "X"), "contact", "Dana Levi")
        rt("phone", mapOf("phone" to "+972 50-123"), "phone", "+97250123")
        rt("sms", mapOf("phone" to "+97250", "msg" to "yo"), "sms", "+97250")
        rt("email", mapOf("to" to "a@b.com", "sub" to "S s", "body" to "B"), "email", "a@b.com")
        rt("geo", mapOf("lat" to "1.5", "lon" to "2.5"), "geo", "1.5,2.5")
        rt("event", mapOf("title" to "Party", "start" to "2026-12-25 18:00", "end" to "2026-12-25 20:00", "loc" to "Home"), "event", "Party")
    }
}
