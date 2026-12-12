# Claude Telefono - novità

## 0.3.10
- @chrome: richiesta HTTP/1.1 (con HTTP/1.0 Chrome non manda la lunghezza) e Chrome portato davanti anche dopo un errore di apertura.

## 0.3.9
- @chrome: Chrome in secondo piano viene congelato da Android e non risponde: se non risponde in 4 secondi l'app lo porta davanti e riprova. Lo stream chiuso da Chrome non e' piu' un errore.

## 0.3.8
- @chrome raw: diagnosi della risposta di Chrome.

## 0.3.7
- @chrome: legge la risposta di Chrome fino a Content-Length (Chrome non chiude la connessione e il comando andava in tempo scaduto).

## 0.3.6
- Comando @chrome: legge e usa le pagine aperte in Chrome del telefono (DevTools), solo reti locali (pannelli di router e ripetitori). `@chrome tabs`, `@chrome <js>`, `@chrome N|<js>`. Mai siti esterni; password, cookie e storage sono bloccati.

## 0.3.5
- Widget dinamico: Pulisci mostra la RAM libera; Risparmio si colora di verde e cambia testo (ON/OFF) e icona piena o attenuata; Suoneria cambia icona e testo (suoneria, vibrazione, silenzioso). Si aggiorna da solo quando cambia lo stato (anche se lo cambi a mano), quando accendi lo schermo e dopo ogni azione.

## 0.3.4
- I pulsanti del widget ora usano un broadcast invece di una activity trasparente: la seconda pressione di fila a volte non partiva.

## 0.3.3
- Widget più piccolo (3 pulsanti, una riga): Pulisci, Risparmio energetico (un solo pulsante: acceso/spento) e Suoneria (suoneria/solo vibrazione).
- Pulisci ora libera anche la RAM (chiude le app in secondo piano) oltre alla cache, e dice quanto ha liberato.
- Risparmio e Suoneria sono istantanei: non passano più dall'ADB.

## 0.3.2
- Widget per la schermata home: un riquadro con 4 pulsanti (Pulisci, Risparmio ON, Risparmio OFF, Stato). Si aggiunge dal pulsante "Aggiungi il widget" nell'app (Android chiede conferma) oppure dal menu widget della home. Ogni tocco esegue l'azione e manda un rapporto.

## 0.3.1
- Scorciatoie: tenendo premuta l'icona dell'app compaiono 4 azioni (Pulisci telefono, Risparmio energetico ON/OFF, Stato telefono); dalla schermata dell'app si possono aggiungere come pulsanti sulla home. Ogni tocco esegue l'azione, mostra un messaggio breve e manda un rapporto "scorciatoia".

## 0.3.0
- Comando @volume: imposta il volume esatto subito, senza tasti (es. `@volume 8`, `@volume 20%`, `@volume -20%`, `@volume suoneria 50%`).

## 0.2.9
- Comandi più rapidi: ogni comando gira in un filo suo e la manutenzione (pulizia cache, riepilogo) non blocca più i comandi in arrivo.

## 0.2.8
- Robustezza: se un comando scade l'ADB viene richiuso e ricollegato da zero; se l'ADB resta giù oltre 10 minuti arriva un avviso sul telefono e il rapporto adb_giu.
- Controllo salute più solido: se l'ADB non risponde si ricollega, nessun blocco.
- Notifica sul telefono per batteria bassa/calda e poco spazio (una per tipo ogni 3 ore).
- Riepilogo giornaliero (riepilogo_giornaliero): andamento batteria e spazio, app più pesanti per batteria e spazio, eventi, proposte di impostazioni (solo proposte, non applicate).
- Manutenzione: a schermo spento chiude (force-stop) le app utente con CPU alta per due controlli di fila; mai app di sistema, di pagamento o banche.
- Schermata principale: scheda "Telefono" con ultimo controllo, spazio e ultima azione.
- Prove automatiche per analisi della salute, soglie e filtro delle app protette.

## 0.2.7
- Rapporto spegnimento_telefono quando il telefono si spegne o si riavvia.

## 0.2.6
- Pulizia automatica della sola cache delle app: una volta al giorno a schermo spento, o subito se restano meno di 10 GB. Rapporto pulizia_cache con lo spazio prima e dopo.

## 0.2.5
- Aggiornamento automatico verificato: controlla che l'installazione sia partita, ritenta, e manda l'esito nei rapporti.
- Controllo di salute ogni 30 minuti: allarme nei rapporti se batteria bassa, batteria calda o poco spazio; riepilogo ogni 6 ore.

## 0.2.4
- Lo stato "Errore ponte" sparisce da solo appena il collegamento torna normale.

## 0.2.3
- Resta in contatto col ponte anche se l'ADB cade (funziona con soli dati mobili).
- Riaccende da solo debug USB/Wi-Fi dopo un riavvio (permesso WRITE_SECURE_SETTINGS).
- Se l'ADB è giù, i comandi ricevono un errore chiaro invece di bloccarsi.

## 0.2.2
- Corretto il crash all'apertura (cancellazione del canale di notifica mentre il servizio era attivo).

## 0.2.1
- Il servizio parte da solo all'apertura dell'app e si riavvia dopo un aggiornamento.
- Tolta la doppia scritta in alto.

## 0.2.0
- Aggiornamento automatico: Claude scarica e installa la nuova versione da solo (comando @aggiorna), senza tocchi tuoi.
- Corretta l'attesa di 120 secondi su alcuni comandi.
- Notifica del servizio ridotta al minimo; il pulsante "Inserisci codice" compare solo se il telefono non è associato.
- Il servizio riparte da solo dopo un aggiornamento.

## 0.1.1
- Schermata rifatta in stile Pixel (colori di sistema, schede, tema chiaro e scuro).
- Corretta la parte alta tagliata: ora rispetta le barre di sistema.
- Nuova icona (telefono con scintilla), anche tematica.

## 0.1.0 (Fase 1, app minima di prova)
- Collegamento ADB integrato (senza root, senza Shizuku): associazione con il codice a 6 cifre del Debug Wi-Fi, poi ADB su TCP 5555 sul telefono stesso.
- Servizio in primo piano che ascolta i comandi dal ponte Cloudflare (telefono-ponte) e rimanda l'esito.
- Comandi irreversibili (cancellare, disinstallare, riavviare, azzerare dati) bloccati senza la conferma di Vincenzo, sia sul ponte sia nell'app.
- Rapporti completi dopo ogni operazione, a ogni crash e a ogni chiusura; in coda su file se manca la rete.
