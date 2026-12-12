package it.vincenzo.claudetelefono

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.provider.Settings
import android.os.IBinder

// Servizio in primo piano: tiene la connessione ADB locale e ascolta i comandi del ponte Cloudflare.
class PonteService : Service() {
    @Volatile private var attivo = false
    @Volatile private var collegato = false
    @Volatile private var esitoAggiornamentoLetto = false
    private var filo: Thread? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Rapporti.installaGestoreCrash(this)
        // Spegnimento e riavvio del telefono: ultimo rapporto prima che il sistema si fermi (in coda se manca la rete).
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                Rapporti.inviaSubito(c, "spegnimento_telefono", "azione=${i.action}")
            }
        }, android.content.IntentFilter(Intent.ACTION_SHUTDOWN).apply { addAction(Intent.ACTION_REBOOT) }, Context.RECEIVER_EXPORTED)
        osservaPerWidget()
    }

    // il widget segue lo stato reale: risparmio, suoneria, schermo acceso (RAM libera)
    private fun osservaPerWidget() {
        val ridisegna = { WidgetScorciatoie.aggiorna(applicationContext) }
        contentResolver.registerContentObserver(Settings.Global.getUriFor("low_power"), false,
            object : android.database.ContentObserver(android.os.Handler(mainLooper)) {
                override fun onChange(selfChange: Boolean) = ridisegna()
            })
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = ridisegna()
        }, android.content.IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION).apply { addAction(Intent.ACTION_SCREEN_ON) },
            Context.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        avviaInPrimoPiano("Avvio...")
        if (!attivo) {
            attivo = true
            filo = Thread { ciclo() }.also { it.start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        attivo = false
        Rapporti.invia(this, "chiusura", "servizio fermato (onDestroy)")
        super.onDestroy()
    }

    private fun avviaInPrimoPiano(testo: String) {
        val nm = getSystemService(NotificationManager::class.java)
        // importanza minima: niente suono, niente icona nella barra di stato, scheda piccola in fondo alle notifiche
        nm.createNotificationChannel(NotificationChannel(CANALE, "Claude Telefono (in ascolto)", NotificationManager.IMPORTANCE_MIN))
        val n = costruisciNotifica(testo)
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    private fun costruisciNotifica(testo: String): Notification {
        val codice = RemoteInput.Builder(CHIAVE_CODICE).setLabel("Codice a 6 cifre").build()
        val pi = PendingIntent.getBroadcast(
            this, 0, Intent(this, CodiceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val azione = Notification.Action.Builder(android.R.drawable.ic_menu_edit, "Inserisci codice", pi)
            .addRemoteInput(codice).build()
        val b = Notification.Builder(this, CANALE)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Claude Telefono")
            .setContentText(testo)
            .setOngoing(true)
        // il pulsante serve solo finche' il telefono non e' associato
        if (!collegato) b.addAction(azione)
        return b.build()
    }

    private fun stato(testo: String) {
        statoCorrente = testo
        try { getSystemService(NotificationManager::class.java).notify(1, costruisciNotifica(testo)) } catch (_: Throwable) {}
    }

    private fun ciclo() {
        val adb = AdbManager.get(this)
        val log = StringBuilder()
        try {
            log.append("registrazione: ").append(try { Ponte.registra(this) } catch (e: Throwable) { "errore ${e.message}" }).append('\n')
        } catch (_: Throwable) {}
        Rapporti.invia(this, "avvio", log.toString())
        var fallimenti = 0
        while (attivo) {
            try {
                // ADB giu': riprova in background ma continua a parlare col ponte (dati mobili).
                if (!adb.isConnected && !adb.collegaLocale()) {
                    collegato = false
                    DebugAdb.riattiva(this)
                    val w = adb.collegaWifi(this)
                    adbGiuDa = if (adbGiuDa == 0L) System.currentTimeMillis() else adbGiuDa
                    if (System.currentTimeMillis() - adbGiuDa > 10 * 60 * 1000L && System.currentTimeMillis() - ultimoAvvisoAdb > 3 * 60 * 60 * 1000L) {
                        ultimoAvvisoAdb = System.currentTimeMillis()
                        Rapporti.invia(this, "adb_giu", "ADB non collegato da oltre 10 minuti; wifi=$w")
                        Salute.avvisa(this, "Claude Telefono: ADB giu'", "Non riesco a collegarmi all'ADB da piu' di 10 minuti. Serve un Wi-Fi (debug wireless) oppure il cavo.")
                    }
                    if (w == 1) { collegato = true; stato("Collegato, in ascolto") }
                    else stato(if (w == -1) "Serve il pairing (Opzioni sviluppatore)" else "ADB giu': riprovo")
                } else { adbGiuDa = 0L; if (!collegato) { collegato = true; stato("Collegato, in ascolto") } }
                val lavoro = Ponte.prossimo(this)
                fallimenti = 0
                if (statoCorrente.startsWith("Errore")) stato("Collegato, in ascolto")
                if (lavoro == null) { if (adb.isConnected) { riferisciAggiornamento(adb); manutenzione(adb) }; continue }
                // Ogni comando va in un filo suo: il ciclo torna subito ad ascoltare e un comando lungo non ritarda gli altri.
                comandi.execute { eseguiLavoro(adb, lavoro); manutenzione(adb) }
            } catch (e: InterruptedException) {
                break
            } catch (e: Throwable) {
                fallimenti++
                stato("Errore ponte (${e.message})")
                if (fallimenti in listOf(1, 5, 20)) Rapporti.invia(this, "errore_ponte", e.stackTraceToString())
                try { Thread.sleep(minOf(60000L, 3000L * fallimenti)) } catch (_: InterruptedException) { break }
            }
        }
    }

    // La manutenzione (a volte lunga: pulizia cache, riepilogo) gira in un filo suo e mai due insieme, cosi' non fa aspettare i comandi.
    private fun manutenzione(adb: AdbManager) {
        if (!inManutenzione.compareAndSet(false, true)) return
        Thread { try { Salute.seDovuto(this, adb) } catch (_: Throwable) {} finally { inManutenzione.set(false) } }.start()
    }

    // Dopo un aggiornamento automatico manda l'esito scritto dalla shell staccata (poi lo cancella).
    private fun riferisciAggiornamento(adb: AdbManager) {
        if (esitoAggiornamentoLetto) return
        esitoAggiornamentoLetto = true
        try {
            val t = adb.esegui("cat /data/local/tmp/claudetelefono_u.log 2>/dev/null; rm -f /data/local/tmp/claudetelefono_u.log", 15).second.trim()
            if (t.isNotEmpty()) Rapporti.invia(this, "aggiornamento_esito", t)
        } catch (_: Throwable) {}
    }

    private fun eseguiLavoro(adb: AdbManager, lavoro: Ponte.Lavoro) {
        val inizio = System.currentTimeMillis()
        // Seconda barriera: anche se il ponte lo lascia passare, un comando irreversibile parte solo con la conferma.
        if (Sicurezza.irreversibile(lavoro.script) && !lavoro.conferma) {
            Ponte.esito(this, lavoro.id, 126, "BLOCCATO dall'app: comando irreversibile senza conferma di Vincenzo")
            Rapporti.invia(this, "comando_bloccato", "id=${lavoro.id}\n${lavoro.script}")
            return
        }
        val (uscita, testo) = try {
            if (lavoro.script.startsWith("@volume ")) Azioni.volume(this, lavoro.script.removePrefix("@volume "))
            else if (!adb.isConnected && !adb.collegaLocale()) Pair(127, "ADB non collegato sul telefono (riprovo in background): ripeti tra poco")
            else if (lavoro.script.startsWith("@chrome ")) Chrome.esegui(adb, lavoro.script.removePrefix("@chrome "))
            else if (lavoro.script.startsWith("@aggiorna ")) Aggiornamento.esegui(this, adb, lavoro.script.removePrefix("@aggiorna ").trim())
            else adb.esegui(lavoro.script, Config.COMANDO_MAX_SECONDI)
        } catch (e: Throwable) {
            Pair(125, "errore: ${e.message}")
        }
        // Comando scaduto: lo stream ADB puo' essere bloccato, si chiude cosi' il giro dopo si ricollega da zero.
        if (uscita == 124) try { adb.disconnect() } catch (_: Throwable) {}
        Ponte.esito(this, lavoro.id, uscita, testo)
        val ms = System.currentTimeMillis() - inizio
        Rapporti.invia(
            this, "comando",
            "id=${lavoro.id} uscita=$uscita durata_ms=$ms conferma=${lavoro.conferma}\n--- script\n${lavoro.script}\n--- uscita\n${testo.take(8000)}"
        )
    }

    companion object {
        const val CANALE = "ponte"
        const val CHIAVE_CODICE = "codice"
        @Volatile var statoCorrente: String = "fermo"
        private val comandi = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }
        private val inManutenzione = java.util.concurrent.atomic.AtomicBoolean(false)
        @Volatile private var adbGiuDa = 0L
        @Volatile private var ultimoAvvisoAdb = 0L

        fun avvia(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, PonteService::class.java))
        }
    }
}

// Riceve il codice a 6 cifre scritto nella notifica mentre e' aperta la schermata "Associa dispositivo con codice".
class CodiceReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val codice = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(PonteService.CHIAVE_CODICE)?.toString()?.trim()
        if (codice.isNullOrEmpty()) return
        val pending = goAsync()
        Thread {
            try {
                Associazione.esegui(ctx.applicationContext, codice)
            } finally {
                pending.finish()
            }
        }.start()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        try { PonteService.avvia(ctx) } catch (_: Throwable) {}
    }
}
