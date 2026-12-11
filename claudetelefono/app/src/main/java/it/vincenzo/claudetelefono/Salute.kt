package it.vincenzo.claudetelefono

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import java.io.File

// Manutenzione del telefono, tutta con permessi shell e senza cancellare dati:
// - ogni 30 minuti controlla batteria, temperatura e spazio e scrive lo storico;
// - allarme (rapporto + notifica sul telefono) se qualcosa non va;
// - pulizia della sola cache (una volta al giorno a schermo spento, o subito se restano meno di 10 GB);
// - a schermo spento chiude le app utente che tengono la CPU alta per due controlli di fila (mai app di pagamento o di sistema);
// - ogni 24 ore un riepilogo con andamento, app piu' pesanti e impostazioni da migliorare (solo proposte, non le applica).
object Salute {
    private const val CONTROLLO_MS = 30 * 60 * 1000L
    private const val RIEPILOGO_MS = 6 * 60 * 60 * 1000L
    private const val GIORNO_MS = 24 * 60 * 60 * 1000L
    private const val CPU_ALTA = 40.0
    private val ultimoAllarme = HashMap<String, Long>()
    private val cpuAltaConsecutiva = HashMap<String, Int>()
    private var ultimoControllo = 0L
    private var ultimoRiepilogo = 0L
    private var ultimaPulizia = 0L
    private var ultimoGiornaliero = 0L

    // App che non si chiudono mai da sole: sistema, la nostra, telefono, launcher, pagamenti e banche.
    private val PROTETTE = Regex(
        "^(com\\.android\\.|com\\.google\\.android\\.(gms|gsf|apps\\.nexuslauncher|dialer|apps\\.walletnfcrel|apps\\.messaging)|android$|it\\.vincenzo\\.claudetelefono|system_server)|" +
            "bank|banca|banco|pay|wallet|paypal|intesa|unicredit|poste|revolut|satispay|nexi|isybank|n26|hype|bnl|mps|bper",
        RegexOption.IGNORE_CASE
    )

    private const val SCRIPT_MISURA =
        "dumpsys battery | grep -E 'level|temperature|AC powered|USB powered|Wireless powered'; df -k /data | tail -1"

    data class Misura(val livello: Int?, val tempDecimi: Int?, val inCarica: Boolean, val liberoKb: Long?)

    fun analizza(testo: String): Misura {
        val livello = Regex("level: (\\d+)").find(testo)?.groupValues?.get(1)?.toInt()
        val temp = Regex("temperature: (\\d+)").find(testo)?.groupValues?.get(1)?.toInt()
        val inCarica = Regex("(AC|USB|Wireless) powered: true").containsMatchIn(testo)
        val libero = testo.lines().lastOrNull { it.contains("/dev/") }?.trim()?.split(Regex("\\s+"))?.getOrNull(3)?.toLongOrNull()
        return Misura(livello, temp, inCarica, libero)
    }

    fun problemi(m: Misura): List<String> {
        val p = ArrayList<String>()
        if (m.livello != null && m.livello <= 15 && !m.inCarica) p.add("batteria_bassa:${m.livello}%")
        if (m.tempDecimi != null && m.tempDecimi >= 450) p.add("batteria_calda:${m.tempDecimi / 10.0}C")
        if (m.liberoKb != null && m.liberoKb < 3_000_000) p.add("poco_spazio:${m.liberoKb / 1_000_000.0}GB")
        return p
    }

    // Righe di `dumpsys cpuinfo`: "  33% 32227/com.pkg: 23% user + 10% kernel". Restituisce (pacchetto, %cpu).
    fun cpu(testo: String): List<Pair<String, Double>> =
        Regex("^\\s*([0-9.]+)% \\d+/([^:\\s]+):", RegexOption.MULTILINE).findAll(testo)
            .map { it.groupValues[2] to it.groupValues[1].toDouble() }.toList()

    fun protetta(pacchetto: String) = PROTETTE.containsMatchIn(pacchetto)

    // Pacchetti utente (con un punto nel nome, non protetti) sopra la soglia di CPU.
    fun cpuAlta(testo: String): List<String> =
        cpu(testo).filter { it.second >= CPU_ALTA && it.first.contains('.') && !protetta(it.first) }.map { it.first }

    // Proposte di impostazioni (nessuna viene applicata). Valori: timeout schermo in ms, modalita' luminosita' (1 = automatica).
    fun proposte(timeoutMs: Long?, luminositaAuto: Int?): List<String> {
        val p = ArrayList<String>()
        if (timeoutMs != null && timeoutMs > 120_000) p.add("timeout schermo ${timeoutMs / 1000}s: proposta 60s per risparmiare batteria")
        if (luminositaAuto == 0) p.add("luminosita' manuale: proposta luminosita' adattiva")
        return p
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("salute", Context.MODE_PRIVATE)

    // Conta gli eventi (crash, errori, comandi) tra un riepilogo giornaliero e l'altro.
    fun conta(ctx: Context, evento: String) {
        try { prefs(ctx).let { it.edit().putInt("n_$evento", it.getInt("n_$evento", 0) + 1).apply() } } catch (_: Throwable) {}
    }

    // Testo per il cruscotto della schermata principale.
    fun cruscotto(ctx: Context): String {
        val p = prefs(ctx)
        val ctrl = p.getLong("t_controllo", 0)
        if (ctrl == 0L) return "nessun controllo ancora"
        val sb = StringBuilder("ultimo controllo ${minutiFa(ctrl)}: batteria ${p.getInt("livello", -1)}%, liberi ${p.getLong("libero_kb", 0) / 1_000_000} GB")
        val pul = p.getLong("t_pulizia", 0)
        if (pul > 0) sb.append("\nultima pulizia cache ${minutiFa(pul)}: liberati ${p.getLong("liberati_kb", 0) / 1000} MB")
        p.getString("ultima_azione", null)?.let { sb.append("\nultima azione: ").append(it) }
        return sb.toString()
    }

    private fun minutiFa(t: Long): String {
        val m = (System.currentTimeMillis() - t) / 60000
        return if (m < 60) "$m min fa" else "${m / 60} h fa"
    }

    private fun notifica(ctx: Context, titolo: String, testo: String) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("allarmi", "Avvisi del telefono", NotificationManager.IMPORTANCE_DEFAULT))
            val n = android.app.Notification.Builder(ctx, "allarmi")
                .setSmallIcon(android.R.drawable.stat_sys_warning).setContentTitle(titolo).setContentText(testo)
                .setStyle(android.app.Notification.BigTextStyle().bigText(testo)).setAutoCancel(true).build()
            nm.notify((titolo + testo).hashCode(), n)
        } catch (_: Throwable) {}
    }

    // Avviso locale generico (usato anche dal servizio quando l'ADB resta giu').
    fun avvisa(ctx: Context, titolo: String, testo: String) = notifica(ctx, titolo, testo)

    fun seDovuto(ctx: Context, adb: AdbManager) {
        val ora = System.currentTimeMillis()
        if (ora - ultimoControllo < CONTROLLO_MS) return
        ultimoControllo = ora
        val testo = adb.esegui(SCRIPT_MISURA, 20).second
        if (testo.isBlank()) { try { adb.disconnect() } catch (_: Throwable) {}; return }   // ADB bloccato: si ricollega al giro dopo
        val m = analizza(testo)
        val p = prefs(ctx)
        p.edit().putLong("t_controllo", ora).putInt("livello", m.livello ?: -1).putLong("libero_kb", m.liberoKb ?: 0).apply()
        storico(ctx, ora, m)

        for (pr in problemi(m)) {
            val chiave = pr.substringBefore(':')
            if (ora - (ultimoAllarme[chiave] ?: 0L) < 3 * 60 * 60 * 1000L) continue
            ultimoAllarme[chiave] = ora
            Rapporti.invia(ctx, "allarme_salute", "$pr\n$testo")
            notifica(ctx, "Telefono: attenzione", when (chiave) {
                "batteria_bassa" -> "Batteria al ${m.livello}%: mettilo in carica."
                "batteria_calda" -> "La batteria e' calda (${(m.tempDecimi ?: 0) / 10.0} C): toglilo dal sole o dalla carica."
                else -> "Restano meno di 3 GB di spazio."
            })
        }

        val schermoSpento = !adb.esegui("dumpsys power | grep -m1 mWakefulness=", 10).second.contains("Awake")
        pulisciCache(ctx, adb, ora, m.liberoKb, schermoSpento)
        if (schermoSpento) chiudiAppPesanti(ctx, adb)

        if (ora - ultimoRiepilogo >= RIEPILOGO_MS) {
            ultimoRiepilogo = ora
            Rapporti.invia(ctx, "salute", "batteria=${m.livello}% carica=${m.inCarica} temp=${m.tempDecimi?.div(10.0)}C libero_kb=${m.liberoKb}")
        }
        if (ora - ultimoGiornaliero >= GIORNO_MS) { ultimoGiornaliero = ora; riepilogoGiornaliero(ctx, adb) }
    }

    private fun storico(ctx: Context, ora: Long, m: Misura) {
        try {
            val f = File(ctx.filesDir, "storico_salute.csv")
            val righe = if (f.exists()) f.readLines().toMutableList() else mutableListOf()
            righe.add("$ora,${m.livello},${m.tempDecimi},${m.liberoKb},${m.inCarica}")
            while (righe.size > 340) righe.removeAt(0)   // circa 7 giorni
            f.writeText(righe.joinToString("\n") + "\n")
        } catch (_: Throwable) {}
    }

    // Solo cache delle app (le app la ricreano), mai dati, foto o impostazioni.
    private fun pulisciCache(ctx: Context, adb: AdbManager, ora: Long, liberoPrima: Long?, schermoSpento: Boolean) {
        val poco = liberoPrima != null && liberoPrima < 10_000_000
        val scaduta = ora - ultimaPulizia >= GIORNO_MS
        if (!poco && !(scaduta && schermoSpento)) return
        ultimaPulizia = ora
        val dopo = adb.esegui("pm trim-caches 60G; df -k /data | tail -1", 120).second
        val libero = analizza(dopo).liberoKb
        val liberati = if (libero != null && liberoPrima != null) (libero - liberoPrima).coerceAtLeast(0) else 0L
        prefs(ctx).edit().putLong("t_pulizia", ora).putLong("liberati_kb", liberati).putString("ultima_azione", "pulizia cache (${liberati / 1000} MB)").apply()
        Rapporti.invia(ctx, "pulizia_cache", "motivo=${if (poco) "poco spazio" else "giornaliera"} libero_prima_kb=$liberoPrima libero_dopo_kb=$libero")
    }

    // A schermo spento: app utente con CPU alta per due controlli di fila (circa un'ora di consumo) vengono chiuse con force-stop.
    private fun chiudiAppPesanti(ctx: Context, adb: AdbManager) {
        val alte = cpuAlta(adb.esegui("dumpsys cpuinfo | head -25", 15).second).toSet()
        cpuAltaConsecutiva.keys.retainAll(alte)
        for (pkg in alte) {
            val n = (cpuAltaConsecutiva[pkg] ?: 0) + 1
            cpuAltaConsecutiva[pkg] = n
            if (n >= 2) {
                adb.esegui("am force-stop $pkg", 10)
                cpuAltaConsecutiva.remove(pkg)
                prefs(ctx).edit().putString("ultima_azione", "chiusa $pkg (CPU alta)").apply()
                Rapporti.invia(ctx, "app_chiusa", "pacchetto=$pkg motivo=CPU sopra ${CPU_ALTA.toInt()}% per due controlli a schermo spento")
            }
        }
    }

    private fun riepilogoGiornaliero(ctx: Context, adb: AdbManager) {
        val righe = try { File(ctx.filesDir, "storico_salute.csv").readLines().takeLast(48).map { it.split(",") } } catch (_: Throwable) { emptyList() }
        val liv = righe.mapNotNull { it.getOrNull(1)?.toIntOrNull() }
        val lib = righe.mapNotNull { it.getOrNull(3)?.toLongOrNull() }
        val sb = StringBuilder()
        if (liv.isNotEmpty()) sb.append("batteria min ${liv.min()}% max ${liv.max()}%; ")
        if (lib.isNotEmpty()) sb.append("spazio libero min ${lib.min() / 1_000_000} GB, variazione ${(lib.last() - lib.first()) / 1000} MB; ")
        val p = prefs(ctx)
        sb.append("eventi: crash=${p.getInt("n_crash", 0)} errori_ponte=${p.getInt("n_errore_ponte", 0)} comandi=${p.getInt("n_comando", 0)} bloccati=${p.getInt("n_comando_bloccato", 0)}\n")
        p.edit().remove("n_crash").remove("n_errore_ponte").remove("n_comando").remove("n_comando_bloccato").apply()

        // app piu' pesanti: batteria (mAh stimati) e spazio (app + dati)
        val bat = adb.esegui("dumpsys batterystats --charged | grep -E 'Uid u0a[0-9]+: [0-9.]+' | head -3", 20).second
        val uids = Regex("Uid u0a(\\d+): ([0-9.]+)").findAll(bat).map { (10000 + it.groupValues[1].toInt()) to it.groupValues[2] }.toList()
        val nomi = adb.esegui("pm list packages -U", 20).second
        sb.append("batteria (app piu' pesanti): ")
        for ((uid, mah) in uids) {
            val pkg = Regex("package:(\\S+) uid:$uid").find(nomi)?.groupValues?.get(1) ?: "uid$uid"
            sb.append("$pkg=${mah}mAh ")
        }
        val dsk = adb.esegui("dumpsys diskstats | grep -E '^(Package Names|App Sizes|App Data Sizes):'", 30).second
        fun lista(n: String) = Regex("$n: \\[(.*?)]").find(dsk)?.groupValues?.get(1)?.split(",")?.map { it.trim() } ?: emptyList()
        val pn = lista("Package Names").map { it.trim('"') }
        val a = lista("App Sizes").map { it.toLongOrNull() ?: 0L }
        val d = lista("App Data Sizes").map { it.toLongOrNull() ?: 0L }
        val grandi = pn.indices.filter { it < a.size && it < d.size }.sortedByDescending { a[it] + d[it] }.take(3)
        sb.append("\nspazio (app piu' grandi): ").append(grandi.joinToString(" ") { "${pn[it]}=${(a[it] + d[it]) / 1_000_000}MB" })

        val to = adb.esegui("settings get system screen_off_timeout", 5).second.trim().toLongOrNull()
        val lu = adb.esegui("settings get system screen_brightness_mode", 5).second.trim().toIntOrNull()
        val prop = proposte(to, lu)
        sb.append("\nproposte impostazioni (non applicate): ").append(if (prop.isEmpty()) "nessuna" else prop.joinToString("; "))
        Rapporti.invia(ctx, "riepilogo_giornaliero", sb.toString())
    }
}
