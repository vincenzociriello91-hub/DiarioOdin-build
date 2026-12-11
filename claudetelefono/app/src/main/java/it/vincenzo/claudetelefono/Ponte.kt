package it.vincenzo.claudetelefono

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// Client del Worker Cloudflare telefono-ponte: registrazione, richiesta lunga dei comandi, esiti, rapporti.
object Ponte {
    class Lavoro(val id: Int, val script: String, val conferma: Boolean)

    private class Risposta(val codice: Int, val corpo: String)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ponte", Context.MODE_PRIVATE)

    fun token(ctx: Context): String? = prefs(ctx).getString("token", null)

    private fun chiedi(percorso: String, metodo: String, corpo: String?, timeoutMs: Int, token: String?): Risposta {
        val c = URL(Config.BASE + percorso).openConnection() as HttpURLConnection
        try {
            c.requestMethod = metodo
            c.connectTimeout = 15000
            c.readTimeout = timeoutMs
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            if (corpo != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                c.outputStream.use { it.write(corpo.toByteArray(Charsets.UTF_8)) }
            }
            val codice = c.responseCode
            val flusso = if (codice in 200..299) c.inputStream else c.errorStream
            return Risposta(codice, flusso?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "")
        } finally {
            c.disconnect()
        }
    }

    // Una sola volta: il Worker consegna un gettone e poi chiude la registrazione.
    fun registra(ctx: Context): String {
        if (token(ctx) != null) return "gia' registrato"
        val r = chiedi("/tel/registra", "POST", "", 15000, null)
        if (r.codice == 200 && r.corpo.length == 64) {
            prefs(ctx).edit().putString("token", r.corpo).apply()
            return "registrato"
        }
        return "registrazione rifiutata (${r.codice})"
    }

    // Richiesta lunga (il Worker risponde entro ~25 s): null se non ci sono comandi.
    fun prossimo(ctx: Context): Lavoro? {
        val t = token(ctx) ?: return null
        val r = chiedi("/tel/prossimo", "GET", null, 40000, t)
        if (r.codice == 204) return null
        if (r.codice != 200) throw IllegalStateException("ponte ${r.codice}")
        val j = JSONObject(r.corpo)
        return Lavoro(j.getInt("id"), j.getString("script"), j.optBoolean("conferma", false))
    }

    fun esito(ctx: Context, id: Int, uscita: Int, testo: String) {
        val t = token(ctx) ?: return
        chiedi("/tel/esito?id=$id&uscita=$uscita", "POST", testo, 20000, t)
    }

    fun rapporto(ctx: Context, json: String): Boolean {
        val t = token(ctx) ?: return false
        return chiedi("/tel/rapporto", "POST", json, 20000, t).codice == 201
    }
}
