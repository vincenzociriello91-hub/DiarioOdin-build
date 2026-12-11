# Claude Telefono - novità

## 0.1.0 (Fase 1, app minima di prova)
- Collegamento ADB integrato (senza root, senza Shizuku): associazione con il codice a 6 cifre del Debug Wi-Fi, poi ADB su TCP 5555 sul telefono stesso.
- Servizio in primo piano che ascolta i comandi dal ponte Cloudflare (telefono-ponte) e rimanda l'esito.
- Comandi irreversibili (cancellare, disinstallare, riavviare, azzerare dati) bloccati senza la conferma di Vincenzo, sia sul ponte sia nell'app.
- Rapporti completi dopo ogni operazione, a ogni crash e a ogni chiusura; in coda su file se manca la rete.
