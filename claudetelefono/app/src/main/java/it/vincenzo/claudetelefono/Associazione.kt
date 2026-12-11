package it.vincenzo.claudetelefono

import android.content.Context

// Pairing una tantum col Debug Wi-Fi, poi passaggio ad ADB su TCP 5555 (funziona anche senza Wi-Fi).
// Il codice a 6 cifre non finisce mai nei rapporti.
object Associazione {
    @Volatile var ultimoEsito: String = "nessun tentativo"

    fun esegui(ctx: Context, codice: String): String {
        val adb = AdbManager.get(ctx)
        val r = StringBuilder()
        try {
            val porta = adb.trovaPortaPairing(ctx, 30)
            if (porta < 0) {
                r.append("porta di pairing non trovata: apri 'Associa dispositivo con codice' e riprova")
            } else {
                r.append("porta pairing trovata; ")
                val ok = adb.accoppia(ctx, porta, codice)
                r.append("pairing: ").append(if (ok) "riuscito" else "rifiutato").append("; ")
                if (ok) {
                    val w = adb.collegaWifi(ctx)
                    r.append("collegamento Wi-Fi: ").append(w).append("; ")
                    if (w == 1) {
                        val tcp = adb.passaATcp()
                        r.append("tcpip ").append(Config.PORTA_TCP).append(": ").append(if (tcp) "attivo" else "NON riuscito").append("; ")
                        if (tcp) {
                            val (u, o) = adb.esegui("getprop ro.product.model; getprop ro.build.version.release; id", 30)
                            r.append("prova shell uscita=").append(u).append(" -> ").append(o.trim().replace("\n", " | "))
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            r.append("errore: ").append(e.stackTraceToString())
        }
        ultimoEsito = r.toString()
        Rapporti.invia(ctx, "associazione", ultimoEsito)
        return ultimoEsito
    }
}
