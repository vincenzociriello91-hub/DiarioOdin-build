package it.vincenzo.claudetelefono

import android.content.Context

// Azioni preimpostate delle scorciatoie. Solo cose reversibili: niente cancellazioni, niente riavvii.
object Scorciatoie {
    data class Azione(val id: String, val etichetta: String, val icona: Int)

    val ELENCO = listOf(
        Azione("pulisci", "Pulisci telefono", R.drawable.ic_pulisci),
        Azione("risparmio_on", "Risparmio energetico ON", R.drawable.ic_risparmio),
        Azione("risparmio_off", "Risparmio energetico OFF", R.drawable.ic_risparmio),
        Azione("salute", "Stato telefono", R.drawable.ic_salute)
    )

    fun esegui(ctx: Context, id: String?): String {
        if (ELENCO.none { it.id == id }) return "Azione sconosciuta"
        val adb = AdbManager.get(ctx)
        if (!adb.collegaLocale()) return "ADB non collegato: riprova tra poco"
        return when (id) {
            "pulisci" -> {
                val prima = Salute.analizza(adb.esegui("df -k /data | tail -1", 10).second).liberoKb
                adb.esegui("pm trim-caches 60G", 120)
                val dopo = Salute.analizza(adb.esegui("df -k /data | tail -1", 10).second).liberoKb
                val mb = if (prima != null && dopo != null) ((dopo - prima).coerceAtLeast(0) / 1000) else 0
                "Cache pulita: liberati $mb MB"
            }
            "risparmio_on" -> { adb.esegui("settings put global low_power 1", 10); "Risparmio energetico acceso" }
            "risparmio_off" -> { adb.esegui("settings put global low_power 0", 10); "Risparmio energetico spento" }
            else -> {
                val m = Salute.analizza(adb.esegui("dumpsys battery | grep -E 'level|temperature|powered'; df -k /data | tail -1", 15).second)
                "Batteria ${m.livello}%${if (m.inCarica) " (in carica)" else ""}, ${(m.tempDecimi ?: 0) / 10.0} C, liberi ${(m.liberoKb ?: 0) / 1_000_000} GB"
            }
        }
    }
}
