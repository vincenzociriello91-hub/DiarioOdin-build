// Ponte Claude <-> Pixel 8 Pro di Vincenzo (app ClaudeTelefono).
// Claude (connettore MCP di claude.ai) mette un comando in coda; l'app sul telefono lo prende con una richiesta lunga,
// lo esegue con il suo ADB integrato e rimanda l'uscita. Tutto in un Durable Object.
// Nessun segreto in questo file: HASH_MCP in wrangler.toml e' solo l'impronta sha256 del percorso del connettore.
// Il telefono si registra una sola volta (poi la registrazione si chiude) e riceve un gettone suo: qui resta solo l'impronta.

const ATTESA_TEL = 25000;   // richiesta lunga del telefono
const ATTESA_MAX = 55;      // secondi massimi che una chiamata del connettore aspetta l'esito
const TENUTI = 50;          // comandi tenuti in memoria
const RAPPORTI_TENUTI = 60; // rapporti tenuti (al massimo 100 KB ciascuno)
const MAX_RAPPORTO = 100 * 1024;

// Comandi che non si annullano: senza confermato=true (dopo il si' di Vincenzo) non partono. Li ricontrolla anche l'app.
const IRREVERSIBILI = /\b(rm|rmdir|wipe|format|mkfs|dd|reboot|poweroff|shutdown|su|magisk|fastboot|recovery)\b|pm\s+(uninstall|clear|disable-user|disable|hide|suspend)|cmd\s+package\s+(uninstall|clear)|MASTER_CLEAR|factory|lockscreen|locksettings|settings\s+put\s+(secure|global)\s+(adb|development|user_setup|device_provisioned)|>\s*\/(data|system|sdcard)\//i;

const SALUTE = `
echo "== batteria"; dumpsys battery 2>&1 | head -14
echo "== temperature"; dumpsys thermalservice 2>&1 | grep -E "Temperature\\{|mStatus" | head -14
echo "== RAM"; head -6 /proc/meminfo; echo; dumpsys meminfo 2>&1 | grep -E "Total RAM|Free RAM|Used RAM|Lost RAM" | head -6
echo "== spazio"; df -h /data /sdcard 2>&1 | head -4
echo "== tempo acceso"; uptime
echo "== versione"; getprop ro.product.model; getprop ro.build.version.release; getprop ro.build.version.security_patch
echo "== ultimi errori"; logcat -d -b crash -t 15 2>&1 | tail -15
`;

async function sha256(t) {
  const b = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(t));
  return [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, "0")).join("");
}
function casuale() {
  return [...crypto.getRandomValues(new Uint8Array(32))].map((x) => x.toString(16).padStart(2, "0")).join("");
}
const testo = (t, s = 200) => new Response(t, { status: s, headers: { "content-type": "text/plain; charset=utf-8" } });

export class Ponte {
  constructor(state) {
    this.state = state;
    this.attesaTel = [];
    this.attesaEsito = new Map();
  }
  async lavori() { return (await this.state.storage.get("lavori")) || []; }
  async salva(l) { await this.state.storage.put("lavori", l.slice(-TENUTI)); }

  async autorizzato(req) {
    const h = await this.state.storage.get("hash");
    const t = (req.headers.get("authorization") || "").replace(/^Bearer /, "");
    return !!h && !!t && (await sha256(t)) === h;
  }

  async fetch(req) {
    const u = new URL(req.url);
    const p = u.pathname;

    if (p === "/registra") {                       // una sola volta: poi la registrazione e' chiusa
      if (await this.state.storage.get("hash")) return testo("registrazione chiusa", 409);
      const t = casuale();
      await this.state.storage.put("hash", await sha256(t));
      await this.state.storage.put("registrato", Date.now());
      return testo(t);
    }
    if (p === "/riapri") {                         // solo dal connettore (ultima risorsa se il gettone si perde)
      await this.state.storage.delete("hash");
      return testo("registrazione riaperta");
    }
    if (p === "/aggiungi") {
      const { script, conferma } = await req.json();
      const l = await this.lavori();
      const n = ((await this.state.storage.get("seq")) || 0) + 1;
      await this.state.storage.put("seq", n);
      l.push({ id: n, script, conferma: conferma === true, stato: "coda", creato: Date.now() });
      await this.salva(l);
      this.attesaTel.splice(0).forEach((r) => r());
      return Response.json({ id: n });
    }

    if (p === "/prossimo" || p === "/esito" || p === "/rapporto") {
      if (!(await this.autorizzato(req))) return testo("no", 403);
    }
    if (p === "/prossimo") {
      await this.state.storage.put("visto", Date.now());
      const fine = Date.now() + ATTESA_TEL;
      while (true) {
        const l = await this.lavori();
        // comandi "preso" da piu' di 5 minuti: l'app si e' riavviata o e' caduta, chiudili come scaduti
        let scaduti = false;
        for (const x of l) {
          if (x.stato === "preso" && Date.now() - (x.preso || x.creato) > 300000) {
            x.stato = "fatto"; x.uscita = "124"; x.testo = "scaduto: il telefono non ha risposto entro 5 minuti"; x.finito = Date.now(); scaduti = true;
          }
        }
        if (scaduti) await this.salva(l);
        const j = l.find((x) => x.stato === "coda");
        if (j) {
          j.stato = "preso"; j.preso = Date.now();
          await this.salva(l);
          return Response.json({ id: j.id, script: j.script, conferma: j.conferma });
        }
        const resto = fine - Date.now();
        if (resto <= 0) return new Response(null, { status: 204 });
        await new Promise((r) => { this.attesaTel.push(r); setTimeout(r, resto); });
      }
    }
    if (p === "/esito") {
      const id = Number(u.searchParams.get("id"));
      const t = await req.text();
      const l = await this.lavori();
      const j = l.find((x) => x.id === id);
      if (!j) return testo("sconosciuto", 404);
      j.stato = "fatto"; j.uscita = u.searchParams.get("uscita"); j.testo = t.slice(0, 60000); j.finito = Date.now();
      await this.salva(l);
      (this.attesaEsito.get(id) || []).forEach((r) => r());
      this.attesaEsito.delete(id);
      return testo("ok");
    }
    if (p === "/rapporto") {
      const t = await req.text();
      if (t.length > MAX_RAPPORTO) return testo("troppo grande", 413);
      const r = (await this.state.storage.get("rapporti")) || [];
      r.push({ quando: new Date().toISOString(), testo: t });
      await this.state.storage.put("rapporti", r.slice(-RAPPORTI_TENUTI));
      await this.state.storage.put("visto", Date.now());
      return testo("ricevuto", 201);
    }
    if (p === "/rapporti") {
      const n = Math.max(1, Math.min(Number(u.searchParams.get("n")) || 3, 10));
      return Response.json(((await this.state.storage.get("rapporti")) || []).slice(-n));
    }
    if (p === "/aspetta") {
      const id = Number(u.searchParams.get("id"));
      const s = Math.min(Number(u.searchParams.get("s")) || 0, ATTESA_MAX);
      const fine = Date.now() + s * 1000;
      while (true) {
        const j = (await this.lavori()).find((x) => x.id === id);
        if (!j) return Response.json({ errore: "comando sconosciuto" });
        const resto = fine - Date.now();
        if (j.stato === "fatto" || resto <= 0) return Response.json(j);
        await new Promise((r) => {
          if (!this.attesaEsito.has(id)) this.attesaEsito.set(id, []);
          this.attesaEsito.get(id).push(r);
          setTimeout(r, resto);
        });
      }
    }
    if (p === "/stato") {
      const l = await this.lavori();
      return Response.json({
        registrato: !!(await this.state.storage.get("hash")),
        visto: (await this.state.storage.get("visto")) || 0,
        in_coda: l.filter((x) => x.stato === "coda").length,
        in_corso: l.filter((x) => x.stato === "preso").length,
        ultimi: l.slice(-5).map(({ id, stato, uscita, creato }) => ({ id, stato, uscita, creato })),
      });
    }
    return testo("?", 404);
  }
}

const STRUMENTI = [
  {
    name: "telefono_esegui",
    description: "Esegue un comando shell (livello ADB, non root) sul Pixel 8 Pro di Vincenzo tramite l'app ClaudeTelefono e " +
      "restituisce l'uscita. Funziona anche con soli dati mobili, se l'app e' collegata. Comandi che non si annullano " +
      "(cancellare, disinstallare, riavviare, svuotare dati) partono solo con confermato=true, dopo il si' esplicito di Vincenzo.",
    inputSchema: {
      type: "object",
      properties: {
        comando: { type: "string", description: "Script shell da eseguire." },
        confermato: { type: "boolean", description: "true solo se Vincenzo ha detto si' a questa azione precisa." },
        attesa_secondi: { type: "integer", description: "Quanto aspettare l'esito (1-55, predefinito 40)." },
      },
      required: ["comando"],
    },
  },
  {
    name: "telefono_risultato",
    description: "Esito di un comando gia' mandato con telefono_esegui (per id), aspettando fino ad 'attesa_secondi'.",
    inputSchema: { type: "object", properties: { id: { type: "integer" }, attesa_secondi: { type: "integer" } }, required: ["id"] },
  },
  {
    name: "telefono_salute",
    description: "Stato di salute del Pixel in pochi secondi: batteria, temperature, RAM, spazio, tempo acceso, versione, ultimi crash. Solo letture.",
    inputSchema: { type: "object", properties: {} },
  },
  {
    name: "telefono_stato",
    description: "Dice se l'app sul telefono e' collegata al ponte (ultimo contatto) e gli ultimi comandi.",
    inputSchema: { type: "object", properties: {} },
  },
  {
    name: "telefono_rapporti",
    description: "Ultimi rapporti mandati dall'app ClaudeTelefono (dopo ogni operazione, a ogni errore e a ogni chiusura).",
    inputSchema: { type: "object", properties: { n: { type: "integer", description: "Quanti (1-10, predefinito 3)." } } },
  },
  {
    name: "telefono_riapri_registrazione",
    description: "Riapre la registrazione del telefono (cancella il gettone). Solo se l'app non si collega piu' e va reinstallata o azzerata.",
    inputSchema: { type: "object", properties: {} },
  },
];

function testoEsito(j) {
  if (j.errore) return j.errore;
  if (j.stato !== "fatto") return `Comando ${j.id}: ancora ${j.stato === "coda" ? "in coda (il telefono non l'ha ancora preso)" : "in esecuzione"}. Controlla con telefono_risultato id=${j.id}.`;
  return `Comando ${j.id} finito (uscita ${j.uscita}, ${((j.finito - j.creato) / 1000).toFixed(1)} s):\n${j.testo}`;
}
async function manda(ponte, script, att, conferma) {
  const { id } = await (await ponte.fetch("https://p/aggiungi", { method: "POST", body: JSON.stringify({ script, conferma }) })).json();
  return (await ponte.fetch(`https://p/aspetta?id=${id}&s=${att}`)).json();
}

async function strumento(nome, arg, ponte) {
  const att = Math.max(1, Math.min(Number(arg.attesa_secondi) || 40, ATTESA_MAX));
  if (nome === "telefono_salute") {
    const j = await manda(ponte, SALUTE, ATTESA_MAX, false);
    return j.stato === "fatto" ? j.testo : testoEsito(j);
  }
  if (nome === "telefono_esegui") {
    if (!arg.comando || typeof arg.comando !== "string") return "comando mancante";
    if (IRREVERSIBILI.test(arg.comando) && arg.confermato !== true)
      return "Comando fermato: contiene un'azione che non si annulla facilmente. Chiedi a Vincenzo il si' per questa azione precisa, poi rimanda con confermato=true.";
    return testoEsito(await manda(ponte, arg.comando, att, arg.confermato === true));
  }
  if (nome === "telefono_risultato") return testoEsito(await (await ponte.fetch(`https://p/aspetta?id=${Number(arg.id)}&s=${att}`)).json());
  if (nome === "telefono_rapporti") {
    const r = await (await ponte.fetch(`https://p/rapporti?n=${Number(arg.n) || 3}`)).json();
    return r.length ? r.map((x) => `--- ${x.quando}\n${x.testo}`).join("\n") : "Nessun rapporto ancora.";
  }
  if (nome === "telefono_riapri_registrazione") return (await ponte.fetch("https://p/riapri")).text();
  if (nome === "telefono_stato") {
    const s = await (await ponte.fetch("https://p/stato")).json();
    const fa = s.visto ? Math.round((Date.now() - s.visto) / 1000) : null;
    return `Telefono: ${!s.registrato ? "mai registrato" : fa === null ? "registrato, mai collegato" : fa <= 60 ? `collegato (ultimo contatto ${fa} s fa)` : `NON collegato (ultimo contatto ${fa} s fa)`}\n` +
      `in coda: ${s.in_coda}, in esecuzione: ${s.in_corso}\nultimi: ${JSON.stringify(s.ultimi)}`;
  }
  throw new Error("strumento sconosciuto");
}

async function mcp(req, ponte) {
  if (req.method !== "POST") return new Response("Solo POST", { status: 405, headers: { allow: "POST" } });
  let corpo;
  try { corpo = await req.json(); } catch { return Response.json({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "JSON non valido" } }, { status: 400 }); }
  const uno = async (m) => {
    if (m.id === undefined || m.id === null) return null;
    try {
      if (m.method === "initialize")
        return { jsonrpc: "2.0", id: m.id, result: { protocolVersion: m.params?.protocolVersion || "2025-06-18", capabilities: { tools: {} }, serverInfo: { name: "telefono-ponte", version: "1.0.0" }, instructions: "Controllo del Pixel 8 Pro di Vincenzo senza root (ADB integrato nell'app). Niente azioni irreversibili senza il si' di Vincenzo. Password, PIN e pagamenti non si toccano." } };
      if (m.method === "ping") return { jsonrpc: "2.0", id: m.id, result: {} };
      if (m.method === "tools/list") return { jsonrpc: "2.0", id: m.id, result: { tools: STRUMENTI } };
      if (m.method === "tools/call") {
        const t = await strumento(m.params?.name, m.params?.arguments || {}, ponte);
        return { jsonrpc: "2.0", id: m.id, result: { content: [{ type: "text", text: t }] } };
      }
      return { jsonrpc: "2.0", id: m.id, error: { code: -32601, message: "metodo sconosciuto" } };
    } catch (e) {
      return { jsonrpc: "2.0", id: m.id, error: { code: -32603, message: String(e.message || e) } };
    }
  };
  if (Array.isArray(corpo)) {
    const r = (await Promise.all(corpo.map(uno))).filter(Boolean);
    return r.length ? Response.json(r) : new Response(null, { status: 202 });
  }
  const r = await uno(corpo);
  return r ? Response.json(r) : new Response(null, { status: 202 });
}

export default {
  async fetch(req, env) {
    const u = new URL(req.url);
    const ponte = env.PONTE.get(env.PONTE.idFromName("pixel"));
    if (u.pathname === "/") return new Response("telefono-ponte");
    if (u.pathname.startsWith("/mcp/")) {
      if ((await sha256(u.pathname.slice(5))) !== env.HASH_MCP) return new Response("no", { status: 404 });
      return mcp(req, ponte);
    }
    if (["/tel/registra", "/tel/prossimo", "/tel/esito", "/tel/rapporto"].includes(u.pathname)) {
      if (u.pathname === "/tel/registra" && req.method !== "POST") return new Response("no", { status: 405 });
      return ponte.fetch(new Request("https://p/" + u.pathname.slice(5) + u.search, req));
    }
    return new Response("no", { status: 404 });
  },
};
