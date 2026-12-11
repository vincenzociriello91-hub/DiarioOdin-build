package it.vincenzo.claudetelefono

import android.content.Context
import android.media.AudioManager

// Azioni che l'app fa da sola, istantanee e precise (la shell ADB per queste e' lenta o imprecisa).
// @volume [musica|suoneria|notifiche|sveglia|chiamata] N | N% | +N% | -N%
object Azioni {
    sealed class Livello {
        data class Assoluto(val indice: Int) : Livello()
        data class Percento(val p: Int) : Livello()
        data class Relativo(val delta: Int) : Livello()
    }

    private val FLUSSI = mapOf(
        "musica" to AudioManager.STREAM_MUSIC, "suoneria" to AudioManager.STREAM_RING, "notifiche" to AudioManager.STREAM_NOTIFICATION,
        "sveglia" to AudioManager.STREAM_ALARM, "chiamata" to AudioManager.STREAM_VOICE_CALL
    )

    fun leggi(arg: String): Pair<String, Livello>? {
        val parti = arg.trim().split(Regex("\\s+"))
        val nome = if (parti.size == 2) parti[0].lowercase() else "musica"
        val v = parti.last()
        if (nome !in FLUSSI) return null
        val l = Regex("^([+-]?)(\\d{1,3})(%?)$").find(v) ?: return null
        val (segno, n, pc) = l.destructured
        val num = n.toInt()
        return nome to when {
            segno.isNotEmpty() && pc.isNotEmpty() -> Livello.Relativo(if (segno == "-") -num else num)
            pc.isNotEmpty() -> Livello.Percento(num)
            segno.isEmpty() -> Livello.Assoluto(num)
            else -> return null
        }
    }

    fun indiceFinale(l: Livello, attuale: Int, max: Int): Int = when (l) {
        is Livello.Assoluto -> l.indice
        is Livello.Percento -> Math.round(max * l.p / 100f)
        is Livello.Relativo -> attuale + Math.round(max * l.delta / 100f)
    }.coerceIn(0, max)

    fun volume(ctx: Context, arg: String): Pair<Int, String> {
        val (nome, livello) = leggi(arg) ?: return Pair(2, "uso: @volume [musica|suoneria|notifiche|sveglia|chiamata] N | N% | +N% | -N%")
        val am = ctx.getSystemService(AudioManager::class.java)
        val flusso = FLUSSI.getValue(nome)
        val max = am.getStreamMaxVolume(flusso)
        val prima = am.getStreamVolume(flusso)
        am.setStreamVolume(flusso, indiceFinale(livello, prima, max), 0)
        val dopo = am.getStreamVolume(flusso)
        return Pair(0, "$nome: $prima -> $dopo (scala 0-$max)")
    }
}
