package it.vincenzo.claudetelefono

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

// Schermata minima della Fase 1: avvio servizio, scorciatoie, pairing col codice, rapporto di prova.
class MainActivity : Activity() {
    private lateinit var info: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Rapporti.installaGestoreCrash(this)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 60, 40, 40) }
        fun bottone(t: String, az: () -> Unit) = Button(this).apply { text = t; setOnClickListener { az() } }.also { box.addView(it) }

        info = TextView(this).apply { textSize = 15f }
        box.addView(TextView(this).apply { text = "Claude Telefono ${BuildConfig.VERSION_NAME}"; textSize = 22f })
        box.addView(info)

        bottone("1. Avvia il servizio") {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            PonteService.avvia(this)
            aggiorna()
        }
        bottone("2. Apri Opzioni sviluppatore") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }
        bottone("3. Non limitare la batteria") {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (_: Throwable) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
        val codice = EditText(this).apply {
            hint = "Codice a 6 cifre (Associa dispositivo con codice)"
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        box.addView(codice)
        bottone("4. Associa col codice") {
            val c = codice.text.toString().trim()
            codice.setText("")
            Thread { Associazione.esegui(applicationContext, c); runOnUiThread { aggiorna() } }.start()
            info.text = "Associazione in corso..."
        }
        bottone("Invia rapporto di prova") {
            Rapporti.invia(applicationContext, "prova_manuale", "rapporto di prova inviato dalla schermata principale")
            info.text = "Rapporto messo in coda"
        }
        bottone("Aggiorna stato") { aggiorna() }

        setContentView(ScrollView(this).apply {
            addView(box, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        aggiorna()
    }

    private fun aggiorna() {
        info.text = "Servizio: ${PonteService.statoCorrente}\nRegistrato sul ponte: ${Ponte.token(this) != null}\n" +
            "ADB collegato: ${AdbManager.get(this).isConnected}\nUltima associazione: ${Associazione.ultimoEsito}"
    }

    override fun onStop() {
        Rapporti.invia(applicationContext, "chiusura_schermata", "schermata principale chiusa; servizio=${PonteService.statoCorrente}")
        super.onStop()
    }
}
