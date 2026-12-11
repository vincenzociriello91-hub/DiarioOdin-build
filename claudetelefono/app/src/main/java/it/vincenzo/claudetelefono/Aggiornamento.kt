package it.vincenzo.claudetelefono

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

// Aggiornamento senza tocchi: scarica l'APK dal repository di Vincenzo, lo copia sul telefono e lo installa con `pm install -r`
// da una shell staccata (l'installazione termina l'app, che poi viene riavviata dalla stessa shell).
// Android accetta solo un APK con la stessa firma dell'app installata.
object Aggiornamento {
    private val URL_OK = Regex("^https://github\\.com/vincenzociriello91-hub/DiarioOdin-build/releases/download/telefono-v\\d+/ClaudeTelefono\\.apk$")
    private const val TMP = "/data/local/tmp/claudetelefono_u.apk"
    private const val LOG = "/data/local/tmp/claudetelefono_u.log"

    fun urlValido(url: String) = URL_OK.matches(url)

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(16384); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun scarica(ctx: Context, url: String): File {
        val f = File(ctx.cacheDir, "aggiornamento.apk")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20000
            c.readTimeout = 60000
            c.instanceFollowRedirects = true
            if (c.responseCode != 200) throw IllegalStateException("download ${c.responseCode}")
            c.inputStream.use { i -> f.outputStream().use { o -> i.copyTo(o, 16384) } }
        } finally {
            c.disconnect()
        }
        if (f.length() < 1_000_000) throw IllegalStateException("file troppo piccolo: ${f.length()} byte")
        return f
    }

    // Restituisce (uscita, testo). L'app muore subito dopo l'avvio dell'installazione: il risultato vero sta in LOG sul telefono.
    fun esegui(ctx: Context, adb: AdbManager, url: String): Pair<Int, String> {
        if (!urlValido(url)) return Pair(126, "indirizzo non ammesso: solo le release telefono-vN di DiarioOdin-build")
        val f = scarica(ctx, url)
        val h = sha256(f)
        adb.caricaFile(f, TMP)
        val (_, risposta) = adb.esegui("sha256sum $TMP", 30)
        if (!risposta.trim().startsWith(h)) {
            return Pair(125, "copia sul telefono diversa dall'originale (atteso $h, trovato ${risposta.trim().take(80)})")
        }
        Rapporti.inviaSubito(ctx, "aggiornamento_avviato", "url=$url\nbyte=${f.length()}\nsha256=$h")
        val installa = "pm install -r $TMP > $LOG 2>&1; am start-foreground-service -n ${ctx.packageName}/.PonteService >> $LOG 2>&1; rm -f $TMP"
        // Parte staccato e si controlla che sia davvero partito (il log compare subito); se no, secondo tentativo con nohup.
        var avviato = false
        for (avvio in listOf("setsid sh -c '$installa'", "nohup sh -c '$installa'")) {
            val r = adb.esegui("rm -f $LOG; $avvio </dev/null >/dev/null 2>&1 & sleep 3; [ -e $LOG ] && echo AVVIATO || echo NO", 20).second
            if (r.contains("AVVIATO")) { avviato = true; break }
        }
        if (!avviato) return Pair(123, "installazione NON partita dopo due tentativi: APK pronto in $TMP, riprova")
        return Pair(0, "scaricato ${f.length()} byte, sha256 $h; installazione avviata: l'app si riavvia da sola (esito in $LOG)")
    }
}
