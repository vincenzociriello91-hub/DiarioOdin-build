# Ricette collaudate (comandi per telefono_esegui)

Tutte girano come utente shell, senza root. Il blocco di sicurezza ferma parole come rm, reboot, pm clear, lockscreen:
in quel caso serve il si' di Vincenzo e confermato=true.

## Vedere lo schermo (testo, non immagini)
    uiautomator dump /data/local/tmp/ui.xml </dev/null; cat /data/local/tmp/ui.xml | tr '>' '>\n' | grep -oE '(text|content-desc|resource-id|bounds)="[^"]+"'
Collaudato sulla schermata di blocco: restituisce testo, descrizioni e coordinate dei pulsanti.

## Stato schermo e blocco
    dumpsys window | grep -m2 -iE "keyguardShowing|mCurrentFocus"
Se isKeyguardShowing=true il telefono e' bloccato: Claude non inserisce PIN, serve Vincenzo.

## Accendere / spegnere lo schermo
    input keyevent 224    (accende)
    input keyevent 223    (spegne)   - NON usare 26: e' un interruttore.

## Aprire app e pagine (collaudato a telefono sbloccato il 11/12/2026)
    am start -a android.intent.action.VIEW -d "https://esempio.it"
    monkey -p NOME.PACCHETTO -c android.intent.category.LAUNCHER 1
    am force-stop NOME.PACCHETTO        (chiude un'app)

## Tocchi, scorrimenti, testo (collaudato a telefono sbloccato il 11/12/2026: tap sulla barra di ricerca di Impostazioni, input text "batteria", risultati letti con uiautomator)
    input tap X Y
    input swipe X1 Y1 X2 Y2 300
    input text "ciao"        (spazi come %s)
    input keyevent 4         (indietro)    input keyevent 3 (home)

## Salute
Strumento telefono_salute. Batteria, temperature, RAM, spazio e ultimi errori.

## Funzionamento a schermo spento
Verificato: risponde in 0,4 s con schermo spento e anche con Doze profondo forzato (dumpsys deviceidle force-idle, poi unforce).
App messa in lista bianca: dumpsys deviceidle whitelist +it.vincenzo.claudetelefono

## Consumo batteria dell'app
    dumpsys batterystats --charged | grep -A3 "Uid u0a404:"
Misura del 11/12/2026: 15,2 mAh in 6 ore di batteria (include le prove).

## Non permesso dal sistema di controllo
pm trim-caches (pulizia cache) e' stato bloccato dal classificatore di sicurezza di questa sessione: serve il si' esplicito di Vincenzo.

## Controllo di salute automatico (app 0.2.5)
Ogni 30 minuti l'app controlla batteria (<=15% senza carica), temperatura batteria (>=45 C) e spazio (<3 GB): rapporto allarme_salute. Riepilogo "salute" ogni 6 ore. Si leggono con telefono_rapporti.

## Aggiornamento automatico (app 0.2.5)
@aggiorna URL: controlla che l'installazione parta (ritenta con nohup) e manda il rapporto aggiornamento_esito.
