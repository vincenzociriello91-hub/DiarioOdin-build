package it.vincenzo.claudetelefono

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

// Schermata in stile Pixel (Material You): colori di sistema, schede arrotondate, margini delle barre di sistema.
class MainActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private val giro = object : Runnable {
        override fun run() { aggiorna(); ui.postDelayed(this, 3000) }
    }

    private var scuro = false
    private lateinit var cServizio: TextView
    private lateinit var cPonte: TextView
    private lateinit var cAdb: TextView
    private lateinit var cAssoc: TextView
    private lateinit var cCruscotto: TextView

    private val sfondo get() = if (scuro) 0xFF121316.toInt() else 0xFFF8F9FC.toInt()
    private val scheda get() = if (scuro) 0xFF1E2024.toInt() else 0xFFFFFFFF.toInt()
    private val testo get() = if (scuro) 0xFFE3E2E6.toInt() else 0xFF1B1B1F.toInt()
    private val testo2 get() = if (scuro) 0xFFC4C6D0.toInt() else 0xFF44474F.toInt()
    private val accento get() = getColor(if (scuro) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
    private val sullAccento get() = if (scuro) 0xFF002F67.toInt() else Color.WHITE
    private val tonale get() = getColor(if (scuro) android.R.color.system_accent2_700 else android.R.color.system_accent2_100)
    private val sulTonale get() = getColor(if (scuro) android.R.color.system_accent2_100 else android.R.color.system_accent2_900)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun forma(colore: Int, raggio: Int) = GradientDrawable().apply { setColor(colore); cornerRadius = dp(raggio).toFloat() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Rapporti.installaGestoreCrash(this)
        try { PonteService.avvia(this) } catch (_: Throwable) {}
        scuro = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        window.statusBarColor = sfondo
        window.navigationBarColor = sfondo
        window.decorView.systemUiVisibility = if (scuro) 0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(24)) }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(sfondo)
            clipToPadding = false
            addView(box, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            // Android 15+: l'app va a tutto schermo, quindi i margini delle barre vanno aggiunti a mano
            setOnApplyWindowInsetsListener { v, ins ->
                val s = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(s.left, s.top, s.right, s.bottom)
                ins
            }
        }

        box.addView(TextView(this).apply {
            text = "Claude Telefono"; textSize = 30f; setTextColor(testo); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        box.addView(TextView(this).apply {
            text = "Versione ${BuildConfig.VERSION_NAME}"; textSize = 14f; setTextColor(testo2); setPadding(0, dp(2), 0, dp(16))
        })

        // scheda stato
        val st = scheda()
        st.addView(titolo("Stato"))
        cServizio = riga(st, "Servizio")
        cPonte = riga(st, "Ponte Cloudflare")
        cAdb = riga(st, "ADB sul telefono")
        cAssoc = riga(st, "Ultima associazione")
        box.addView(st, margine())

        // scheda cruscotto: salute e ultime azioni di manutenzione
        val cr = scheda()
        cr.addView(titolo("Telefono"))
        cCruscotto = TextView(this).apply { textSize = 15f; setTextColor(testo) }
        cr.addView(cCruscotto)
        box.addView(cr, margine())

        // scheda scorciatoie: metti un pulsante sulla schermata home (Android chiede conferma)
        val sc = scheda()
        sc.addView(titolo("Widget e scorciatoie"))
        sc.addView(passo("Aggiungi il widget (4 pulsanti)", true) { WidgetScorciatoie.chiediAggiunta(this) })
        Scorciatoie.ELENCO.forEach { a -> sc.addView(passo("Aggiungi: ${a.etichetta}", false) { aggiungiScorciatoia(a) }) }
        box.addView(sc, margine())

        // scheda passi
        val pa = scheda()
        pa.addView(titolo("Prima configurazione"))
        pa.addView(passo("1  Avvia il servizio", true) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            PonteService.avvia(this)
            aggiorna()
        })
        pa.addView(passo("2  Apri Opzioni sviluppatore", false) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        })
        pa.addView(passo("3  Non limitare la batteria", false) {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (_: Throwable) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        })
        val codice = EditText(this).apply {
            hint = "Codice a 6 cifre"
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(testo); setHintTextColor(testo2); textSize = 18f
            background = forma(0, 14).apply { setStroke(dp(1), testo2) }
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        pa.addView(codice, margine(12))
        pa.addView(passo("4  Associa col codice", true) {
            val c = codice.text.toString().trim()
            codice.setText("")
            cAssoc.text = "in corso..."
            Thread { Associazione.esegui(applicationContext, c); runOnUiThread { aggiorna() } }.start()
        })
        box.addView(pa, margine())

        // scheda strumenti
        val ut = scheda()
        ut.addView(titolo("Strumenti"))
        ut.addView(passo("Invia rapporto di prova", false) {
            Rapporti.invia(applicationContext, "prova_manuale", "rapporto di prova inviato dalla schermata principale")
            cAssoc.text = "rapporto messo in coda"
        })
        ut.addView(passo("Aggiorna stato", false) { aggiorna() })
        box.addView(ut, margine())

        setContentView(scroll)
        scroll.requestApplyInsets()
    }

    private fun margine(alto: Int = 12) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { topMargin = dp(alto) }

    private fun scheda() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = forma(scheda, 24)
        setPadding(dp(18), dp(16), dp(18), dp(16))
    }

    private fun titolo(t: String) = TextView(this).apply {
        text = t; textSize = 16f; setTextColor(accento); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(0, 0, 0, dp(8))
    }

    // riga "etichetta: valore"; restituisce il valore da aggiornare
    private fun riga(parent: LinearLayout, etichetta: String): TextView {
        parent.addView(TextView(this).apply { text = etichetta; textSize = 12f; setTextColor(testo2); setPadding(0, dp(6), 0, 0) })
        val v = TextView(this).apply { textSize = 15f; setTextColor(testo) }
        parent.addView(v)
        return v
    }

    private fun passo(t: String, primario: Boolean, az: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        textSize = 15f
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setTextColor(if (primario) sullAccento else sulTonale)
        background = forma(if (primario) accento else tonale, 100)
        stateListAnimator = null
        setPadding(dp(22), 0, dp(22), 0)
        minHeight = dp(52)
        setOnClickListener { az() }
        layoutParams = margine(10)
    }

    private fun aggiungiScorciatoia(a: Scorciatoie.Azione) {
        val sm = getSystemService(android.content.pm.ShortcutManager::class.java)
        if (!sm.isRequestPinShortcutSupported) return
        val i = Intent(this, AzioneActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("azione", a.id)
        val info = android.content.pm.ShortcutInfo.Builder(this, "pin_" + a.id)
            .setShortLabel(a.etichetta).setIcon(android.graphics.drawable.Icon.createWithResource(this, a.icona)).setIntent(i).build()
        sm.requestPinShortcut(info, null)
    }

    private fun aggiorna() {
        val adb = try { AdbManager.get(this).isConnected } catch (_: Throwable) { false }
        cServizio.text = PonteService.statoCorrente
        cPonte.text = if (Ponte.token(this) != null) "registrato" else "non registrato"
        cAdb.text = if (adb) "collegato" else "non collegato"
        cAssoc.text = Associazione.ultimoEsito
        cCruscotto.text = Salute.cruscotto(this)
    }

    override fun onResume() { super.onResume(); ui.post(giro) }

    override fun onPause() { ui.removeCallbacks(giro); super.onPause() }

    override fun onStop() {
        Rapporti.invia(applicationContext, "chiusura_schermata", "schermata principale chiusa; servizio=${PonteService.statoCorrente}")
        super.onStop()
    }
}
