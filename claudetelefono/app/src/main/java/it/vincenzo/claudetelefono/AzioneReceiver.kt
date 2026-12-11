package it.vincenzo.claudetelefono

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// Pulsanti del widget: un broadcast e' piu' affidabile di una activity trasparente lanciata piu' volte.
class AzioneReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        Scorciatoie.lancia(ctx.applicationContext, i.getStringExtra("azione"))
    }
}
