// Pilote Stockfish (WebAssembly, mono-thread) dans un Web Worker via le protocole UCI.
import { score } from "./core.js";

export class Engine {
  constructor(url = new URL("./engine/stockfish.js", import.meta.url).href) {
    this.worker = new Worker(url);
    this.listeners = new Set();
    this.pending = new Set();
    this.worker.onmessage = e => { const line = typeof e.data === "string" ? e.data : String(e.data); for (const f of [...this.listeners]) f(line); };
    this.queue = Promise.resolve();
    this.multiPv = -1;
    this.ready = this.#init();
  }

  send(cmd) { this.worker.postMessage(cmd); }

  waitFor(pred) {
    return new Promise((resolve, reject) => {
      const f = line => { if (pred(line)) { this.listeners.delete(f); this.pending.delete(reject); resolve(line); } };
      this.listeners.add(f);
      this.pending.add(reject);
      this.worker.onerror = err => { for (const r of this.pending) r(new Error("Stockfish n'a pas pu démarrer.")); this.pending.clear(); };
    });
  }

  async #init() {
    const ok = this.waitFor(l => l.startsWith("uciok"));
    this.send("uci");
    await ok;
    this.send("setoption name Hash value 32");
    await this.isReady();
  }

  async isReady() {
    const r = this.waitFor(l => l.startsWith("readyok"));
    this.send("isready");
    await r;
  }

  analyse(fen, depth, multiPv) {
    const job = this.queue.then(() => this.#analyse(fen, depth, multiPv));
    this.queue = job.catch(() => {});
    return job;
  }

  async #analyse(fen, depth, multiPv) {
    await this.ready;
    if (multiPv !== this.multiPv) { this.send(`setoption name MultiPV value ${multiPv}`); this.multiPv = multiPv; }
    this.send(`position fen ${fen}`);
    await this.isReady();
    const lines = new Map();
    const collect = line => {
      if (line.startsWith("info") && line.includes(" pv ") && line.includes(" score ")) {
        const l = parseInfo(line);
        if (l) lines.set(l.multipv, l);
      }
    };
    this.listeners.add(collect);
    const done = this.waitFor(l => l.startsWith("bestmove"));
    this.send(`go depth ${depth}`);
    await done;
    this.listeners.delete(collect);
    return [...lines.values()].sort((a, b) => a.multipv - b.multipv);
  }

  stop() { this.send("stop"); }
  terminate() {
    this.worker.terminate();
    for (const r of this.pending) r(new DOMException("Annulé", "AbortError"));
    this.pending.clear();
    this.listeners.clear();
  }
}

function parseInfo(line) {
  if (line.includes("lowerbound") || line.includes("upperbound")) return null;
  const t = line.split(" ");
  let depth = 0, multipv = 1, cp = null, mate = null, pv = [];
  for (let i = 0; i < t.length; i++) {
    switch (t[i]) {
      case "depth": depth = parseInt(t[i + 1], 10) || 0; break;
      case "multipv": multipv = parseInt(t[i + 1], 10) || 1; break;
      case "cp": cp = parseInt(t[i + 1], 10); break;
      case "mate": mate = parseInt(t[i + 1], 10); break;
      case "pv": pv = t.slice(i + 1).filter(Boolean); i = t.length; break;
    }
  }
  if (cp == null && mate == null) return null;
  return { multipv, depth, score: score(cp, mate), pv };
}
