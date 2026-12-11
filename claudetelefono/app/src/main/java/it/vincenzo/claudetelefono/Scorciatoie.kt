package it.vincenzo.claudetelefono

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import android.media.AudioManager
import android.provider.Settings

// Azioni preimpostate delle scorciatoie. Solo cose reversibili: niente cancellazioni, niente riavvii.
object Scorciatoie {
    data class Azione(val id: String, val etichetta: String, val icona: Int)

    val ELENCO = listOf(
        Azione("pulisci", "Pulisci telefono", R.drawable.ic_pulisci),
        Azione("risparmio_on", "Risparmio energetico ON", R.drawable.ic_risparmio),
        Azione("risparmio_off", "Risparmio energetico OFF", R.drawable.ic_risparmio),
        Azione("salute", "Stato telefono", R.drawable.ic_salute),
        Azione("risparmio", "Risparmio energetico (acceso/spento)", R.drawable.ic_risparmio),
        Azione("suoneria", "Suoneria / vibrazione", R.drawable.ic_suoneria)
    )

    // esegue in un thread, mostra il messaggio e manda il rapporto (usato da widget e scorciatoie)
    fun lancia(app: Context, id: String?) {
        Thread {
            val testo = try { esegui(app, id) } catch (e: Throwable) { "Errore: ${e.message}" }
            Handler(Looper.getMainLooper()).post { Toast.makeText(app, testo, Toast.LENGTH_LONG).show() }
            Rapporti.invia(app, "scorciatoia", "azione=$id\n$testo")
            WidgetScorciatoie.aggiorna(app)
        }.start()
    }

    fun esegui(ctx: Context, id: String?): String {
        if (ELENCO.none { it.id == id }) return "Azione sconosciuta"
        // azioni istantanee dentro l'app (WRITE_SECURE_SETTINGS e AudioManager), senza ADB
        if (id == "risparmio" || id == "risparmio_on" || id == "risparmio_off") {
            val acceso = when (id) { "risparmio_on" -> true; "risparmio_off" -> false
                else -> Settings.Global.getInt(ctx.contentResolver, "low_power", 0) == 0 }
            Settings.Global.putInt(ctx.contentResolver, "low_power", if (acceso) 1 else 0)
            return if (acceso) "Risparmio energetico acceso" else "Risparmio energetico spento"
        }
        if (id == "suoneria") {
            val am = ctx.getSystemService(AudioManager::class.java)
            val vib = am.ringerMode == AudioManager.RINGER_MODE_NORMAL
            am.ringerMode = if (vib) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
            return if (vib) "Solo vibrazione" else "Suoneria attiva"
        }
        val adb = AdbManager.get(ctx)
        if (!adb.collegaLocale()) return "ADB non collegato: riprova tra poco"
        return when (id) {
            "pulisci" -> {
                fun ram() = Regex("\\d+").find(adb.esegui("grep MemAvailable /proc/meminfo", 10).second)?.value?.toLongOrNull() ?: 0L
                val disco0 = Salute.analizza(adb.esegui("df -k /data | tail -1", 10).second).liberoKb
                val ram0 = ram()
                adb.esegui("am kill-all", 30) // chiude solo le app in secondo piano
                adb.esegui("pm trim-caches 60G", 120)
                val disco1 = Salute.analizza(adb.esegui("df -k /data | tail -1", 10).second).liberoKb
                val ram1 = ram()
                val mb = if (disco0 != null && disco1 != null) ((disco1 - disco0).coerceAtLeast(0) / 1000) else 0
                "Pulito: RAM +${((ram1 - ram0).coerceAtLeast(0)) / 1000} MB, cache liberata $mb MB"
            }
            else -> {
                val m = Salute.analizza(adb.esegui("dumpsys battery | grep -E 'level|temperature|powered'; df -k /data | tail -1", 15).second)
                "Batteria ${m.livello}%${if (m.inCarica) " (in carica)" else ""}, ${(m.tempDecimi ?: 0) / 10.0} C, liberi ${(m.liberoKb ?: 0) / 1_000_000} GB"
            }
        }
    }
}
