package it.vincenzo.claudetelefono

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.SecureRandom
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

// Comando interno @chrome: legge e usa le pagine aperte in Chrome del telefono tramite il DevTools (socket
// locale, passando dall'ADB integrato). Solo pagine di reti locali (192.168.x.x, 10.x.x.x, 172.16-31.x.x),
// cioe' pannelli di router e ripetitori: mai siti esterni, mai banche. Niente password, cookie o storage.
//   @chrome tabs            elenca le pagine locali aperte
//   @chrome <js>            esegue il JavaScript nella prima pagina locale e restituisce il risultato
//   @chrome N|<js>          come sopra, sulla N-esima pagina locale (da 0)
object Chrome {
    private val locale = Regex("^https?://(192\\.168\\.\\d+\\.\\d+|10\\.\\d+\\.\\d+\\.\\d+|172\\.(1[6-9]|2\\d|3[01])\\.\\d+\\.\\d+)(:\\d+)?(/.*)?$")
    private val vietato = Regex("password|pwd|passwd|cookie|localstorage|sessionstorage|indexeddb", RegexOption.IGNORE_CASE)
    private const val SOCKET = "localabstract:chrome_devtools_remote"

    fun paginaLocale(url: String) = locale.matches(url)
    fun espressioneVietata(js: String) = vietato.containsMatchIn(js)

    // frame di testo del WebSocket, mascherato come richiede il client
    fun frame(testo: String, maschera: ByteArray = ByteArray(4).also { SecureRandom().nextBytes(it) }): ByteArray {
        val d = testo.toByteArray(Charsets.UTF_8)
        val o = ByteArrayOutputStream()
        o.write(0x81)
        when {
            d.size < 126 -> o.write(0x80 or d.size)
            d.size < 65536 -> { o.write(0x80 or 126); o.write(d.size shr 8); o.write(d.size and 0xFF) }
            else -> { o.write(0x80 or 127); for (i in 7 downTo 0) o.write(((d.size.toLong() shr (8 * i)) and 0xFF).toInt()) }
        }
        o.write(maschera)
        for (i in d.indices) o.write(d[i].toInt() xor maschera[i % 4].toInt())
        return o.toByteArray()
    }

    // legge un messaggio completo (anche a pezzi); null se la connessione si chiude
    fun leggiMessaggio(i: InputStream): String? {
        val tot = ByteArrayOutputStream()
        while (true) {
            val b0 = i.read(); if (b0 < 0) return null
            val b1 = i.read(); if (b1 < 0) return null
            var len = (b1 and 0x7F).toLong()
            if (len == 126L) len = ((i.read() shl 8) or i.read()).toLong()
            else if (len == 127L) { len = 0; repeat(8) { len = (len shl 8) or i.read().toLong() } }
            val mask = if (b1 and 0x80 != 0) ByteArray(4) { i.read().toByte() } else null
            val buf = ByteArray(len.toInt())
            var o = 0
            while (o < buf.size) { val n = i.read(buf, o, buf.size - o); if (n < 0) return null; o += n }
            if (mask != null) for (k in buf.indices) buf[k] = (buf[k].toInt() xor mask[k % 4].toInt()).toByte()
            val op = b0 and 0x0F
            if (op == 8) return null
            if (op == 1 || op == 0) tot.write(buf)
            if (b0 and 0x80 != 0 && op != 9 && op != 10) return tot.toString("UTF-8")
        }
    }

    // lo stream ADB lancia IOException("Stream closed") invece di -1 quando Chrome chiude: lo si tratta come fine
    private fun byte(i: InputStream): Int = try { i.read() } catch (_: java.io.IOException) { -1 }
    private fun blocco(i: InputStream, b: ByteArray, da: Int, n: Int): Int = try { i.read(b, da, n) } catch (_: java.io.IOException) { -1 }

    private fun conTempo(secondi: Long, lavoro: () -> String): String {
        var r = "tempo scaduto"
        val t = Thread { r = try { lavoro() } catch (e: Throwable) { "errore: ${e.message}" } }
        t.isDaemon = true; t.start(); t.join(secondi * 1000)
        return r
    }

    private fun paginaHttp(adb: AdbManager, percorso: String): String {
        val s = adb.openStream(SOCKET)
        try {
            s.openOutputStream().apply { write("GET $percorso HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n".toByteArray()); flush() }
            // Chrome non chiude la connessione: si legge fino a Content-Length
            val i = s.openInputStream()
            val testa = StringBuilder()
            while (!testa.endsWith("\r\n\r\n")) { val b = byte(i); if (b < 0) break; testa.append(b.toChar()) }
            val len = Regex("Content-Length:\\s*(\\d+)", RegexOption.IGNORE_CASE).find(testa)?.groupValues?.get(1)?.toInt() ?: 0
            val buf = ByteArray(len)
            var o = 0
            while (o < len) { val n = blocco(i, buf, o, len - o); if (n < 0) break; o += n }
            return String(buf, 0, o, Charsets.UTF_8)
        } finally { try { s.close() } catch (_: Throwable) {} }
    }

    private fun pagineLocali(adb: AdbManager): List<JSONObject> {
        val a = JSONArray(paginaHttp(adb, "/json"))
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("type") == "page" && paginaLocale(it.optString("url")) }
    }

    fun esegui(adb: AdbManager, arg: String): Pair<Int, String> {
        val a = arg.trim()
        if (a.isEmpty()) return Pair(2, "uso: @chrome tabs | @chrome <js> | @chrome N|<js>")
        return try {
            if (conTempo(4) { paginaHttp(adb, "/json/version") }.let { it == "tempo scaduto" || it.startsWith("errore") || it.isEmpty() }) {
                adb.esegui("am start -n com.android.chrome/com.google.android.apps.chrome.Main </dev/null", 10)
                Thread.sleep(2500)
            }
            val pagine = conTempo(15) { pagineLocali(adb).mapIndexed { i, p -> "$i|${p.optString("title")}|${p.optString("url")}" }.joinToString("\n").ifEmpty { "nessuna pagina locale aperta" } }
            if (a == "tabs") return Pair(0, pagine)
            if (a == "raw") return Pair(0, grezzo(adb))
            val m = Regex("^(\\d+)\\|(.*)$", RegexOption.DOT_MATCHES_ALL).find(a)
            val n = m?.groupValues?.get(1)?.toInt() ?: 0
            val js = m?.groupValues?.get(2) ?: a
            if (espressioneVietata(js)) return Pair(126, "BLOCCATO: password, cookie e storage non si leggono")
            Pair(0, conTempo(30) { valuta(adb, n, js) })
        } catch (e: Throwable) { Pair(125, "errore: ${e.message}") }
    }

    // diagnosi: cosa risponde Chrome a una richiesta semplice
    private fun grezzo(adb: AdbManager): String {
        val s = adb.openStream(SOCKET)
        val out = StringBuilder()
        try {
            val buf = ByteArray(400)
            var n = -2
            val t = Thread { n = try { s.openInputStream().read(buf) } catch (e: Throwable) { out.append("lettura: ${e.message}\n"); -3 } }
            t.isDaemon = true; t.start()
            s.openOutputStream().apply { write("GET /json/version HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n".toByteArray()); flush() }
            t.join(6000)
            out.append("byte letti=$n\n").append(if (n > 0) String(buf, 0, n) else "")
        } catch (e: Throwable) { out.append("errore: ${e.message}") }
        finally { try { s.close() } catch (_: Throwable) {} }
        return out.toString()
    }

    private fun valuta(adb: AdbManager, n: Int, js: String): String {
        val pag = pagineLocali(adb).getOrNull(n) ?: return "nessuna pagina locale numero $n"
        val id = pag.getString("id")
        val s = adb.openStream(SOCKET)
        try {
            val o = s.openOutputStream(); val i = s.openInputStream()
            val chiave = Base64.getEncoder().encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) })
            o.write(("GET /devtools/page/$id HTTP/1.1\r\nHost: localhost\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                "Sec-WebSocket-Key: $chiave\r\nSec-WebSocket-Version: 13\r\n\r\n").toByteArray()); o.flush()
            val testa = StringBuilder()
            while (!testa.endsWith("\r\n\r\n")) { val b = i.read(); if (b < 0) return "connessione chiusa"; testa.append(b.toChar()) }
            if (!testa.startsWith("HTTP/1.1 101")) return "Chrome ha rifiutato: ${testa.lineSequence().first()}"
            val rich = JSONObject().put("id", 1).put("method", "Runtime.evaluate")
                .put("params", JSONObject().put("expression", js).put("returnByValue", true).put("awaitPromise", true))
            o.write(frame(rich.toString())); o.flush()
            while (true) {
                val msg = leggiMessaggio(i) ?: return "connessione chiusa"
                val r = JSONObject(msg)
                if (r.optInt("id") != 1) continue
                r.optJSONObject("error")?.let { return "errore Chrome: ${it.optString("message")}" }
                val res = r.getJSONObject("result")
                res.optJSONObject("exceptionDetails")?.let { return "errore JavaScript: ${it.optJSONObject("exception")?.optString("description") ?: it.optString("text")}" }
                val v = res.getJSONObject("result")
                val val_ = if (v.has("value")) v.get("value") else v.optString("description", v.optString("type"))
                return val_.toString().take(20000)
            }
        } finally { try { s.close() } catch (_: Throwable) {} }
    }
}
