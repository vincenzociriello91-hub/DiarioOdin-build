package it.vincenzo.claudetelefono

import android.content.Context

// Controllo di salute periodico (sola lettura). Ogni 30 minuti guarda batteria, temperatura e spazio:
// manda un rapporto "allarme_salute" subito se qualcosa non va, e un rapporto "salute" di riepilogo ogni 6 ore.
object Salute {
    private const val CONTROLLO_MS = 30 * 60 * 1000L
    private const val RIEPILOGO_MS = 6 * 60 * 60 * 1000L
    private var ultimoControllo = 0L
    private var ultimoRiepilogo = 0L
    private val ultimoAllarme = HashMap<String, Long>()
    private var ultimaPulizia = 0L
    private const val PULIZIA_MS = 24 * 60 * 60 * 1000L

    private const val SCRIPT =
        "dumpsys battery | grep -E 'level|temperature|AC powered|USB powered|Wireless powered'; df -k /data | tail -1"

    fun seDovuto(ctx: Context, adb: AdbManager) {
        val ora = System.currentTimeMillis()
        if (ora - ultimoControllo < CONTROLLO_MS) return
        ultimoControllo = ora
        val testo = adb.esegui(SCRIPT, 20).second
        val livello = Regex("level: (\\d+)").find(testo)?.groupValues?.get(1)?.toInt()
        val temp = Regex("temperature: (\\d+)").find(testo)?.groupValues?.get(1)?.toInt()   // decimi di grado
        val inCarica = Regex("(AC|USB|Wireless) powered: true").containsMatchIn(testo)
        val libero = testo.lines().lastOrNull { it.contains("/dev/") }?.trim()?.split(Regex("\\s+"))?.getOrNull(3)?.toLongOrNull() // KB

        val problemi = ArrayList<String>()
        if (livello != null && livello <= 15 && !inCarica) problemi.add("batteria_bassa:$livello%")
        if (temp != null && temp >= 450) problemi.add("batteria_calda:${temp / 10.0}C")
        if (libero != null && libero < 3_000_000) problemi.add("poco_spazio:${libero / 1_000_000.0}GB")
        for (p in problemi) {
            val chiave = p.substringBefore(':')
            if (ora - (ultimoAllarme[chiave] ?: 0L) < 60 * 60 * 1000L) continue
            ultimoAllarme[chiave] = ora
            Rapporti.invia(ctx, "allarme_salute", "$p\n$testo")
        }
        pulisciCache(ctx, adb, ora, libero)
        if (ora - ultimoRiepilogo >= RIEPILOGO_MS) {
            ultimoRiepilogo = ora
            Rapporti.invia(ctx, "salute", "batteria=$livello% carica=$inCarica temp=${temp?.div(10.0)}C libero_kb=$libero")
        }
    }

    // Pulizia automatica: SOLO la cache delle app (le app la ricreano), mai dati, foto o impostazioni.
    // Parte a schermo spento se e' passato un giorno dall'ultima volta, oppure subito se lo spazio libero e' sotto 10 GB.
    private fun pulisciCache(ctx: Context, adb: AdbManager, ora: Long, liberoPrima: Long?) {
        val poco = liberoPrima != null && liberoPrima < 10_000_000
        val scaduta = ora - ultimaPulizia >= PULIZIA_MS
        if (!poco && !scaduta) return
        val schermoSpento = !adb.esegui("dumpsys power | grep -m1 mWakefulness=", 10).second.contains("Awake")
        if (!poco && !schermoSpento) return
        ultimaPulizia = ora
        val dopo = adb.esegui("pm trim-caches 60G; df -k /data | tail -1", 120).second
        val libero = dopo.lines().lastOrNull { it.contains("/dev/") }?.trim()?.split(Regex("\\s+"))?.getOrNull(3)?.toLongOrNull()
        Rapporti.invia(ctx, "pulizia_cache", "motivo=${if (poco) "poco spazio" else "giornaliera"} libero_prima_kb=$liberoPrima libero_dopo_kb=$libero")
    }
}
