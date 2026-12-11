package it.vincenzo.claudetelefono

import android.app.Activity
import android.os.Bundle

// Scorciatoie a pressione lunga sull'icona: lancia l'azione e si chiude subito (trasparente).
class AzioneActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Scorciatoie.lancia(applicationContext, intent?.getStringExtra("azione"))
        finish()
    }
}
