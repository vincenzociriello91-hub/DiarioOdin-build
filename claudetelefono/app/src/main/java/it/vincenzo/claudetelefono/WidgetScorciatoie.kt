package it.vincenzo.claudetelefono

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

// Widget della home: 4 pulsanti, ognuno lancia AzioneActivity con l'azione fissa di Scorciatoie.ELENCO.
class WidgetScorciatoie : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) {
        val v = RemoteViews(ctx.packageName, R.layout.widget_scorciatoie)
        mapOf(R.id.w_pulisci to "pulisci", R.id.w_on to "risparmio_on",
              R.id.w_off to "risparmio_off", R.id.w_salute to "salute").forEach { (vista, azione) ->
            val i = Intent(ctx, AzioneActivity::class.java).putExtra("azione", azione)
                .setAction("it.vincenzo.claudetelefono.W_$azione")
            v.setOnClickPendingIntent(vista,
                PendingIntent.getActivity(ctx, azione.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        ids.forEach { m.updateAppWidget(it, v) }
    }

    companion object {
        fun puoAggiungere(ctx: Context) = AppWidgetManager.getInstance(ctx).isRequestPinAppWidgetSupported
        fun chiediAggiunta(ctx: Context) {
            AppWidgetManager.getInstance(ctx).requestPinAppWidget(ComponentName(ctx, WidgetScorciatoie::class.java), null, null)
        }
    }
}
