package it.vincenzo.claudetelefono

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast

// Scorciatoie della schermata home: tocco -> azione preimpostata via ADB locale -> messaggio breve + rapporto.
// Senza interfaccia: si apre trasparente e si chiude subito.
class AzioneActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val id = intent?.getStringExtra("azione")
        val app = applicationContext
        Thread {
            val testo = try { Scorciatoie.esegui(app, id) } catch (e: Throwable) { "Errore: ${e.message}" }
            Handler(Looper.getMainLooper()).post { Toast.makeText(app, testo, Toast.LENGTH_LONG).show() }
            Rapporti.invia(app, "scorciatoia", "azione=$id\n$testo")
        }.start()
        finish()
    }
}
