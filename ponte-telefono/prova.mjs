// Prova del ponte: registrazione una sola volta, gettone, coda comandi, esito, rapporti, comandi irreversibili.
// Uso: cp worker.js worker.mjs && node prova.mjs
import assert from "node:assert/strict";
import { Ponte } from "./worker.mjs";

const mem = new Map();
const storage = { get: async (k) => mem.get(k), put: async (k, v) => void mem.set(k, v), delete: async (k) => void mem.delete(k) };
const p = new Ponte({ storage });
const chiama = (percorso, init = {}) => p.fetch(new Request("https://p" + percorso, init));
const bearer = (t) => ({ headers: { authorization: "Bearer " + t } });

// registrazione: la prima riesce, la seconda no
const r1 = await chiama("/registra", { method: "POST" });
assert.equal(r1.status, 200);
const token = await r1.text();
assert.equal(token.length, 64);
assert.equal((await chiama("/registra", { method: "POST" })).status, 409);

// senza gettone o con gettone sbagliato: 403
assert.equal((await chiama("/prossimo")).status, 403);
assert.equal((await chiama("/prossimo", bearer("sbagliato"))).status, 403);

// comando: aggiungi -> il telefono lo prende -> esito -> chi aspetta lo riceve
const { id } = await (await chiama("/aggiungi", { method: "POST", body: JSON.stringify({ script: "getprop ro.product.model", conferma: false }) })).json();
const preso = await (await chiama("/prossimo", bearer(token))).json();
assert.equal(preso.id, id);
assert.equal(preso.script, "getprop ro.product.model");
assert.equal((await chiama(`/esito?id=${id}&uscita=0`, { method: "POST", body: "husky", ...bearer(token) })).status, 200);
const fatto = await (await chiama(`/aspetta?id=${id}&s=1`)).json();
assert.equal(fatto.stato, "fatto");
assert.equal(fatto.testo, "husky");

// rapporti
assert.equal((await chiama("/rapporto", { method: "POST", body: '{"ok":1}', ...bearer(token) })).status, 201);
assert.equal((await (await chiama("/rapporti?n=1")).json())[0].testo, '{"ok":1}');
assert.equal((await chiama("/rapporto", { method: "POST", body: "x".repeat(100 * 1024 + 1), ...bearer(token) })).status, 413);

// riapri: dopo si puo' registrare di nuovo e il vecchio gettone non vale piu'
await chiama("/riapri");
assert.equal((await chiama("/prossimo", bearer(token))).status, 403);
assert.equal((await chiama("/registra", { method: "POST" })).status, 200);

console.log("ponte: tutte le prove passate");
