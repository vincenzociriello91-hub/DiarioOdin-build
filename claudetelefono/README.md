# Claude Telefono

App Android (Pixel 8 Pro) che permette a Claude di aiutare Vincenzo sul telefono: salute, pulizia, apertura di app e pagine, configurazione di app.

## Come funziona
- L'app contiene un client ADB (libadb-android) e parla con l'adbd del suo stesso telefono con permessi shell (nessun root, bootloader bloccato).
- Una volta, dal Debug Wi-Fi (qualsiasi Wi-Fi, anche senza internet) l'app si associa con il codice a 6 cifre, poi si dà `tcpip 5555` da sola e si collega a 127.0.0.1:5555: da lì lavora anche con soli dati mobili.
- I comandi arrivano dal Worker Cloudflare `telefono-ponte` (cartella `ponte-telefono/` del repository), che l'app interroga in uscita: nessuna porta aperta sul telefono.
- Dopo un riavvio serve di nuovo un Wi-Fi una volta (senza PC).

## Sicurezza
- Comandi irreversibili solo con conferma esplicita di Vincenzo (controllo sul ponte e di nuovo nell'app).
- Nessuna password, PIN o pagamento gestiti. Nei rapporti non finiscono codici.
- La chiave di firma dell'APK è nel repository pubblico (come per le altre app di Vincenzo): l'APK vale solo per lui.

## Compilazione
Workflow `.github/workflows/app-claudetelefono.yml`: prove, APK firmato, release `telefono-v<versionCode>`, esito in `claudetelefono/esiti/ultimo.txt`.

Vedi RICETTE.md per i comandi collaudati.
