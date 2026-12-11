package it.vincenzo.claudetelefono

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Rapporti completi ("vita, morte e miracoli"): dopo ogni operazione, a ogni crash, a ogni chiusura.
// Se non c'e' rete finiscono in coda su file e partono appena possibile. Mai password, PIN o codici.
object Rapporti {
    private const val MAX_CODA = 40
    private val lock = Any()

    private fun coda(ctx: Context) = File(ctx.filesDir, "coda_rapporti")

    private fun ora() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ITALY).format(Date())

    fun crea(ctx: Context, evento: String, dettagli: String): String {
        val j = JSONObject()
        j.put("app", "ClaudeTelefono")
        j.put("versione", BuildConfig.VERSION_NAME)
        j.put("ora", ora())
        j.put("evento", evento)
        j.put("dettagli", dettagli.take(40000))
        j.put("dispositivo", "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        return j.toString()
    }

    // Mette in coda e prova a spedire tutto. Da chiamare fuori dal thread principale (se no parte un thread).
    fun invia(ctx: Context, evento: String, dettagli: String) {
        Salute.conta(ctx, evento)
        val testo = crea(ctx, evento, dettagli)
        synchronized(lock) {
            try {
                val f = coda(ctx)
                val righe = if (f.exists()) f.readLines().toMutableList() else mutableListOf()
                righe.add(testo.replace("\n", " "))
                while (righe.size > MAX_CODA) righe.removeAt(0)
                f.writeText(righe.joinToString("\n") + "\n")
            } catch (_: Throwable) {
            }
        }
        val t = Thread { svuota(ctx) }
        t.start()
    }

    // Variante sincrona per il crash: il processo sta per morire.
    fun inviaSubito(ctx: Context, evento: String, dettagli: String) {
        val testo = crea(ctx, evento, dettagli)
        synchronized(lock) {
            try { coda(ctx).appendText(testo.replace("\n", " ") + "\n") } catch (_: Throwable) {}
        }
        svuota(ctx)
    }

    fun svuota(ctx: Context) {
        synchronized(lock) {
            val f = coda(ctx)
            if (!f.exists()) return
            val rimaste = mutableListOf<String>()
            val righe = f.readLines().filter { it.isNotBlank() }
            for ((i, r) in righe.withIndex()) {
                val ok = try { Ponte.rapporto(ctx, r) } catch (_: Throwable) { false }
                if (!ok) { rimaste.addAll(righe.subList(i, righe.size)); break }
            }
            try { if (rimaste.isEmpty()) f.delete() else f.writeText(rimaste.joinToString("\n") + "\n") } catch (_: Throwable) {}
        }
    }

    // Rapporto a ogni chiusura per errore: poi lascia fare al gestore di sistema.
    fun installaGestoreCrash(ctx: Context) {
        val app = ctx.applicationContext
        val precedente = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, e ->
            try {
                inviaSubito(app, "crash", "thread=${th.name}\n" + e.stackTraceToString())
            } catch (_: Throwable) {
            }
            precedente?.uncaughtException(th, e)
        }
    }
}
