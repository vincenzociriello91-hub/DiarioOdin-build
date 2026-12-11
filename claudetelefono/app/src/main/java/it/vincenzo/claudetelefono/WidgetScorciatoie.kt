package it.vincenzo.claudetelefono

import android.app.ActivityManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import android.widget.RemoteViews

// Widget della home: 3 pulsanti dinamici. Icone, colori e testi seguono lo stato reale del telefono
// (RAM libera, risparmio acceso/spento, suoneria/vibrazione/silenzioso). I pulsanti lanciano AzioneReceiver.
class WidgetScorciatoie : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) = aggiorna(ctx)

    companion object {
        fun puoAggiungere(ctx: Context) = AppWidgetManager.getInstance(ctx).isRequestPinAppWidgetSupported
        fun chiediAggiunta(ctx: Context) {
            AppWidgetManager.getInstance(ctx).requestPinAppWidget(ComponentName(ctx, WidgetScorciatoie::class.java), null, null)
        }

        // ricalcola lo stato e ridisegna tutte le copie del widget
        fun aggiorna(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val cn = ComponentName(ctx, WidgetScorciatoie::class.java)
            if (m.getAppWidgetIds(cn).isEmpty()) return
            val v = RemoteViews(ctx.packageName, R.layout.widget_scorciatoie)

            val mi = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            v.setTextViewText(R.id.t_pulisci, "RAM %.1f GB".format(mi.availMem / 1e9))
            v.setInt(R.id.w_pulisci, "setBackgroundResource", if (mi.lowMemory) R.drawable.widget_attivo else 0)

            val risp = Settings.Global.getInt(ctx.contentResolver, "low_power", 0) == 1
            v.setTextViewText(R.id.t_risparmio, if (risp) "Risparmio ON" else "Risparmio OFF")
            v.setInt(R.id.w_risparmio, "setBackgroundResource", if (risp) R.drawable.widget_attivo else 0)
            v.setInt(R.id.i_risparmio, "setImageAlpha", if (risp) 255 else 120)

            val (icona, testo, attiva) = when (ctx.getSystemService(AudioManager::class.java).ringerMode) {
                AudioManager.RINGER_MODE_VIBRATE -> Triple(R.drawable.ic_vibrazione, "Vibrazione", true)
                AudioManager.RINGER_MODE_SILENT -> Triple(R.drawable.ic_suoneria, "Silenzioso", true)
                else -> Triple(R.drawable.ic_volume, "Suoneria", false)
            }
            v.setImageViewResource(R.id.i_suoneria, icona)
            v.setTextViewText(R.id.t_suoneria, testo)
            v.setInt(R.id.w_suoneria, "setBackgroundResource", if (attiva) R.drawable.widget_attivo else 0)

            mapOf(R.id.w_pulisci to "pulisci", R.id.w_risparmio to "risparmio", R.id.w_suoneria to "suoneria").forEach { (vista, azione) ->
                val i = Intent(ctx, AzioneReceiver::class.java).putExtra("azione", azione)
                    .setAction("it.vincenzo.claudetelefono.W_$azione")
                v.setOnClickPendingIntent(vista,
                    PendingIntent.getBroadcast(ctx, azione.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
            m.updateAppWidget(cn, v)
        }
    }
}
