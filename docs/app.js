import { parsePgn, analyseGame, OpeningBook, CLS, CLS_ORDER, formatEval, winPercent, boardOf, PgnError } from "./core.js";
import { Engine } from "./engine.js";

const $ = s => document.querySelector(s);
const $$ = s => [...document.querySelectorAll(s)];
const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const store = {
  get(k, d) { try { const v = localStorage.getItem(k); return v == null ? d : v; } catch { return d; } },
  set(k, v) { try { localStorage.setItem(k, v); } catch {} },
};

const SAMPLE_PGN = `[Event "Third Rosenwald Trophy"]
[Site "New York"]
[Date "1956.10.17"]
[White "Donald Byrne"]
[Black "Robert James Fischer"]
[Result "0-1"]

1. Nf3 Nf6 2. c4 g6 3. Nc3 Bg7 4. d4 O-O 5. Bf4 d5 6. Qb3 dxc4 7. Qxc4 c6 8. e4 Nbd7 9. Rd1 Nb6 10. Qc5 Bg4 11. Bg5 Na4 12. Qa3 Nxc3 13. bxc3 Nxe4 14. Bxe7 Qb6 15. Bc4 Nxc3 16. Bc5 Rfe8+ 17. Kf1 Be6 18. Bxb6 Bxc4+ 19. Kg1 Ne2+ 20. Kf1 Nxd4+ 21. Kg1 Ne2+ 22. Kf1 Nc3+ 23. Kg1 axb6 24. Qb4 Ra4 25. Qxb6 Nxd1 26. h3 Rxa2 27. Kh2 Nxf2 28. Re1 Rxe1 29. Qd8+ Bf8 30. Nxe1 Bd5 31. Nf3 Ne4 32. Qb8 b5 33. h4 h5 34. Ne5 Kg7 35. Kg1 Bc5+ 36. Kf1 Ng3+ 37. Ke1 Bb4+ 38. Kd1 Bb3+ 39. Kc1 Ne2+ 40. Kb1 Nc3+ 41. Kc1 Rc2# 0-1`;

/* ================================================================== */
/* Écrans                                                              */
/* ================================================================== */
const show = id => { for (const s of ["home", "busy", "review"]) $("#" + s).classList.toggle("hidden", s !== id); scrollTo(0, 0); };

/* ================================================================== */
/* Accueil                                                             */
/* ================================================================== */
const ta = $("#pgn");
let depth = parseInt(store.get("depth", "15"), 10) || 15;

function setPgn(text) {
  ta.value = text;
  ta.classList.remove("err");
  $("#err").classList.add("hidden");
  refreshHome();
}
function refreshHome() {
  const has = ta.value.trim().length > 0;
  $("#go").disabled = !has;
  $("#clear").classList.toggle("hidden", !has);
  $$("#depth button").forEach(b => b.classList.toggle("on", +b.dataset.d === depth));
  store.set("pgn", ta.value);
}
function showError(msg) {
  ta.classList.add("err");
  const e = $("#err"); e.textContent = msg; e.classList.remove("hidden");
}
ta.addEventListener("input", () => { ta.classList.remove("err"); $("#err").classList.add("hidden"); refreshHome(); });
$("#clear").onclick = () => setPgn("");
$("#sample").onclick = () => setPgn(SAMPLE_PGN);
$("#paste").onclick = async () => {
  try { const t = await navigator.clipboard.readText(); if (t) setPgn(t); }
  catch { ta.focus(); showError("Ton navigateur bloque le collage automatique : appuie longuement dans la zone de texte puis « Coller »."); }
};
$("#file").onchange = async e => {
  const f = e.target.files[0];
  if (f) setPgn(await f.text());
  e.target.value = "";
};
$$("#depth button").forEach(b => b.onclick = () => { depth = +b.dataset.d; store.set("depth", depth); refreshHome(); });
$("#go").onclick = () => start(ta.value);

/* ---------- import chess.com / Lichess ---------- */
let site = store.get("site", "chesscom");
const refreshSite = () => $$("#site button").forEach(b => b.classList.toggle("on", b.dataset.s === site));
$$("#site button").forEach(b => b.onclick = () => { site = b.dataset.s; store.set("site", site); refreshSite(); $("#games").innerHTML = ""; });
$("#user").value = store.get("user", "");
refreshSite();

$("#userform").onsubmit = async e => {
  e.preventDefault();
  const user = $("#user").value.trim();
  if (!user) return;
  store.set("user", user);
  const msg = $("#games-msg"), list = $("#games");
  msg.classList.add("hidden");
  list.innerHTML = `<p class="dim" style="font-size:13px">Recherche…</p>`;
  try {
    const games = site === "lichess" ? await lichessGames(user) : await chesscomGames(user);
    if (!games.length) throw new Error("Aucune partie trouvée pour ce pseudo.");
    list.innerHTML = "";
    for (const g of games) {
      const b = document.createElement("button");
      b.className = "game";
      b.innerHTML = `<span class="who">${esc(g.white)} – ${esc(g.black)}</span>
        <span class="res ${g.outcome}">${esc(g.result)}</span>
        <span class="meta">${esc(g.meta)}</span>`;
      b.onclick = () => { setPgn(g.pgn); start(g.pgn); };
      list.appendChild(b);
    }
  } catch (err) {
    list.innerHTML = "";
    msg.textContent = err.message || "Impossible de récupérer les parties.";
    msg.classList.remove("hidden");
  }
};

const fmtDate = ms => new Date(ms).toLocaleDateString("fr-FR", { day: "numeric", month: "short", year: "numeric" });
const outcomeFor = (user, white, black, winner) => {
  const me = user.toLowerCase();
  const side = white.toLowerCase() === me ? "white" : black.toLowerCase() === me ? "black" : null;
  if (!winner) return "d";
  if (!side) return "";
  return winner === side ? "w" : "l";
};

async function chesscomGames(user) {
  const base = `https://api.chess.com/pub/player/${encodeURIComponent(user.toLowerCase())}/games/archives`;
  const r = await fetch(base);
  if (r.status === 404) throw new Error("Pseudo chess.com introuvable.");
  if (!r.ok) throw new Error("chess.com ne répond pas, réessaie plus tard.");
  const archives = (await r.json()).archives || [];
  const games = [];
  for (const url of archives.slice(-3).reverse()) {
    const m = await fetch(url);
    if (!m.ok) continue;
    games.push(...((await m.json()).games || []).filter(g => g.pgn && (!g.rules || g.rules === "chess")).reverse());
    if (games.length >= 15) break;
  }
  return games.slice(0, 15).map(g => {
    const w = g.white?.username || "?", b = g.black?.username || "?";
    const winner = g.white?.result === "win" ? "white" : g.black?.result === "win" ? "black" : null;
    return {
      pgn: g.pgn, white: w, black: b,
      result: winner === "white" ? "1-0" : winner === "black" ? "0-1" : "½-½",
      outcome: outcomeFor(user, w, b, winner),
      meta: [g.time_class && ({ bullet: "Bullet", blitz: "Blitz", rapid: "Rapide", daily: "Quotidien" }[g.time_class] || g.time_class), g.end_time && fmtDate(g.end_time * 1000)].filter(Boolean).join(" · "),
    };
  });
}

async function lichessGames(user) {
  const r = await fetch(`https://lichess.org/api/games/user/${encodeURIComponent(user)}?max=15&pgnInJson=true&clocks=false&evals=false&opening=false`, {
    headers: { Accept: "application/x-ndjson" },
  });
  if (r.status === 404) throw new Error("Pseudo Lichess introuvable.");
  if (!r.ok) throw new Error("Lichess ne répond pas, réessaie plus tard.");
  const text = await r.text();
  return text.split("\n").filter(Boolean).map(l => JSON.parse(l)).filter(g => g.pgn && g.variant === "standard").map(g => {
    const w = g.players?.white?.user?.name || (g.players?.white?.aiLevel ? `Stockfish niv. ${g.players.white.aiLevel}` : "?");
    const b = g.players?.black?.user?.name || (g.players?.black?.aiLevel ? `Stockfish niv. ${g.players.black.aiLevel}` : "?");
    return {
      pgn: g.pgn, white: w, black: b,
      result: g.winner === "white" ? "1-0" : g.winner === "black" ? "0-1" : "½-½",
      outcome: outcomeFor(user, w, b, g.winner),
      meta: [g.speed && ({ ultraBullet: "UltraBullet", bullet: "Bullet", blitz: "Blitz", rapid: "Rapide", classical: "Classique", correspondence: "Correspondance" }[g.speed] || g.speed), g.createdAt && fmtDate(g.createdAt)].filter(Boolean).join(" · "),
    };
  });
}

/** Lien de partie Lichess (lichess.org/AbCdEfGh) -> PGN. */
async function maybeFetchLichessLink(text) {
  const m = text.trim().match(/^(?:https?:\/\/)?(?:www\.)?lichess\.org\/([A-Za-z0-9]{8})(?:[A-Za-z0-9]{4})?(?:\/(?:white|black))?\/?(?:#\d+)?$/);
  if (!m) return null;
  const r = await fetch(`https://lichess.org/game/export/${m[1]}?clocks=false&evals=false`, { headers: { Accept: "application/x-chess-pgn" } });
  if (!r.ok) throw new PgnError("Partie Lichess introuvable.");
  return r.text();
}

/* ================================================================== */
/* Analyse                                                             */
/* ================================================================== */
let engine = null;
let book = null;
let cancelled = false;

async function loadBook() {
  if (book) return book;
  try { const r = await fetch("openings.tsv"); book = OpeningBook.parse(await r.text()); }
  catch { book = new OpeningBook(); }
  return book;
}

async function start(text) {
  let game;
  try {
    const fromLink = await maybeFetchLichessLink(text);
    if (fromLink) { text = fromLink; setPgn(text); }
    game = parsePgn(text);
  } catch (e) {
    showError(e instanceof PgnError ? e.message : "Impossible de lire ce PGN.");
    return;
  }

  cancelled = false;
  show("busy");
  $("#busy-players").textContent = `${game.white}  vs  ${game.black}`;
  setProgress(0, game.moves.length + 1, "Chargement de Stockfish…");
  let wake = null;
  try { wake = await navigator.wakeLock?.request("screen"); } catch {}

  try {
    if (!engine) engine = new Engine();
    await Promise.all([engine.ready, loadBook()]);
    const t0 = performance.now();
    const report = await analyseGame(game, engine, book, depth,
      (done, total) => setProgress(done, total, null, t0),
      () => cancelled);
    openReview(report);
  } catch (e) {
    if (e?.name !== "AbortError") {
      console.error(e);
      show("home");
      showError("L'analyse a échoué : " + (e?.message || e));
    }
  } finally {
    try { await wake?.release(); } catch {}
  }
}

function setProgress(done, total, label, t0) {
  const p = total ? done / total : 0;
  $("#pct").textContent = Math.floor(p * 100) + " %";
  $("#ringbar").style.strokeDashoffset = 326.7 * (1 - p);
  $("#bar").style.width = p * 100 + "%";
  let txt = label || `Stockfish analyse la position ${done} / ${total}`;
  if (!label && t0 && done > 3 && done < total) {
    const left = (performance.now() - t0) / done * (total - done) / 1000;
    txt += left > 60 ? ` · ~${Math.ceil(left / 60)} min` : ` · ~${Math.max(1, Math.round(left))} s`;
  }
  $("#busy-step").textContent = txt;
}

$("#cancel").onclick = () => {
  cancelled = true;
  // On coupe net le moteur pour ne pas attendre la fin de la recherche en cours.
  engine?.terminate(); engine = null;
  show("home");
};

/* ================================================================== */
/* Bilan                                                               */
/* ================================================================== */
let R = null;       // rapport
let pos = 0;        // position affichée (0 = départ, n = finale)
let flipped = false;

function openReview(report) {
  R = report;
  const g = report.game;
  // Si on a importé avec son pseudo et qu'on joue les Noirs, on retourne l'échiquier.
  const me = ($("#user").value || "").trim().toLowerCase();
  flipped = !!me && g.black.toLowerCase() === me;
  pos = 0;
  setTab(matchMedia("(min-width: 900px)").matches ? "board" : "summary");
  renderSummary();
  renderMoves();
  render();
  show("review");
}

function setTab(t) {
  $("#review").dataset.tab = t;
  $$("#tabs button").forEach(b => b.classList.toggle("on", b.dataset.t === t));
}
$$("#tabs button").forEach(b => b.onclick = () => setTab(b.dataset.t));
$("#new").onclick = () => show("home");
$("#flip").onclick = () => { flipped = !flipped; render(); };

const badge = (c, extra = "") => `<span class="badge ${extra}" style="background:${c.color}" title="${esc(c.label)}">${c.symbol}</span>`;
const moveLabel = m => `${m.moveNumber}${m.white ? "." : "…"} ${m.san}`;

function renderSummary() {
  const g = R.game;
  const acc = v => v.toFixed(1);
  const firstOf = (white, c) => R.moves.find(m => m.white === white && m.cls === c);
  $("#summary").innerHTML = `
    <h2>Bilan de partie</h2>
    <p class="op">${esc(R.opening || "")}</p>
    <div class="vs">
      <span class="nm">${esc(g.white)}</span><span class="dim" style="font-size:12px">Précision</span><span class="nm">${esc(g.black)}</span>
      <span class="big w">${acc(R.white.accuracy)}</span><span></span><span class="big b">${acc(R.black.accuracy)}</span>
    </div>
    <div class="counts">
      ${CLS_ORDER.map(c => {
        const w = R.white.counts[c.key], b = R.black.counts[c.key];
        return `<div class="c">
          <button data-w="1" data-c="${c.key}" ${w ? "" : "disabled"} style="color:${c.color}">${w}</button>
          <span class="mid">${badge(c)}<span style="color:${c.color}">${esc(c.label)}</span></span>
          <button data-w="0" data-c="${c.key}" ${b ? "" : "disabled"} style="color:${c.color}">${b}</button>
        </div>`;
      }).join("")}
    </div>
    <p class="footnote">Stockfish 17.1 · profondeur ${R.depth} · touche un nombre pour voir le coup</p>`;
  $$("#summary .counts button").forEach(b => b.onclick = () => {
    const m = firstOf(b.dataset.w === "1", CLS[b.dataset.c]);
    if (m) { go(m.ply + 1); setTab("board"); }
  });
}

function renderMoves() {
  const rows = [];
  let row = null;
  R.moves.forEach((m, i) => {
    if (m.white || !row) { row = { no: m.moveNumber, w: null, b: null }; rows.push(row); }
    if (m.white) row.w = i; else row.b = i;
  });
  const cell = i => {
    if (i == null) return `<span></span>`;
    const m = R.moves[i];
    return `<button class="mv" data-i="${i}">${badge(m.cls)}${esc(m.san)}</button>`;
  };
  $("#moves").innerHTML = rows.map(r => `<div class="mr"><span class="no">${r.no}.</span>${cell(r.w)}${cell(r.b)}</div>`).join("");
  $$("#moves .mv").forEach(b => b.onclick = () => { go(+b.dataset.i + 1); setTab("board"); });
}

function go(p) {
  pos = Math.max(0, Math.min(R.moves.length, p));
  render();
}

function render() {
  const g = R.game, n = R.moves.length;
  const move = pos > 0 ? R.moves[pos - 1] : null;
  const fen = move ? move.fenAfter : g.fens[0];
  const ev = R.positionEvals[pos];

  // Joueurs
  const pl = white => `<span class="badge" style="background:${white ? "#f4f4f4" : "#3a3c40"};--s:14px"></span>
    <span class="name">${esc(white ? g.white : g.black)}</span>
    ${(white ? g.whiteElo : g.blackElo) ? `<span class="elo">(${esc(white ? g.whiteElo : g.blackElo)})</span>` : ""}
    <span class="acc ${white ? "w" : "b"}">${(white ? R.white : R.black).accuracy.toFixed(1)}</span>`;
  $("#p-top").innerHTML = pl(flipped);
  $("#p-bottom").innerHTML = pl(!flipped);

  // Barre d'éval
  const w = winPercent(ev);
  const bar = $("#evalbar");
  bar.classList.toggle("flip", flipped);
  $("#evalfill").style.height = w + "%";
  const num = $("#evalnum");
  num.textContent = formatEval(ev).replace(/^\+/, "");
  const whiteAhead = w >= 50;
  num.style.color = whiteAhead ? "#3A3C40" : "#F4F4F4";
  num.style.top = whiteAhead !== flipped ? "auto" : "0";
  num.style.bottom = whiteAhead !== flipped ? "0" : "auto";

  // Échiquier
  // Pas de « meilleur coup » concurrent quand le coup joué est déjà jugé au top (ex. un autre mat en 1).
  const top = move && [CLS.BOOK, CLS.BRILLIANT, CLS.GREAT, CLS.BEST, CLS.FORCED].includes(move.cls);
  const showArrow = move && move.bestUci && move.bestUci !== move.uci && !top;
  drawBoard(fen, move, showArrow ? move.bestUci : null);

  // Carte d'info
  let more;
  if (!move) more = "Glisse sur l'échiquier ou utilise les flèches pour parcourir la partie.";
  else if (move.cls === CLS.BOOK) more = move.opening || "Coup de théorie connu.";
  else if (!top && move.bestSan && move.bestUci !== move.uci) more = `Le meilleur coup était <b>${esc(move.bestSan)}</b>` + (move.bestLine.length > 1 ? `  ·  ${esc(move.bestLine.join(" "))}` : "");
  else if (move.bestLine.length > 1) more = `Suite : ${esc(move.bestLine.slice(1).join(" "))}`;
  else more = "";
  const pill = `<span class="pill" style="background:${w >= 50 ? "#f4f4f4" : "#3a3c40"};color:${w >= 50 ? "#111" : "#fff"}">${esc(formatEval(ev))}</span>`;
  $("#info").innerHTML = move
    ? `<div class="head">${badge(move.cls, "big")}<div class="what" style="color:${move.cls.color}">${esc(moveLabel(move))} ${esc(move.cls.sentence)}<div class="op">${esc(move.opening || "")}</div></div>${pill}</div>${more ? `<p class="more">${more}</p>` : ""}`
    : `<div class="head"><div class="what">Position de départ<div class="op">${esc(R.opening || "")}</div></div>${pill}</div><p class="more">${more}</p>`;

  // Navigation
  $("#first").disabled = $("#prev").disabled = pos === 0;
  $("#next").disabled = $("#last").disabled = pos === n;

  // Liste des coups
  $$("#moves .mv").forEach(b => b.classList.toggle("on", +b.dataset.i === pos - 1));
  const cur = $("#moves .mv.on");
  if (cur && !$("#review").classList.contains("hidden")) {
    const box = $("#moves"), r1 = cur.getBoundingClientRect(), r2 = box.getBoundingClientRect();
    if (r1.top < r2.top || r1.bottom > r2.bottom) box.scrollTop += r1.top - r2.top - r2.height / 2;
  }

  drawGraph();
}

const FILES = "abcdefgh";
function sqXY(sq) {
  const f = FILES.indexOf(sq[0]), r = +sq[1] - 1;
  return flipped ? { x: 7 - f, y: r } : { x: f, y: 7 - r };
}

function drawBoard(fen, move, arrowUci) {
  const b = boardOf(fen).board(); // b[0] = 8e rangée
  const hl = move ? { [move.from]: 1, [move.to]: 1 } : {};
  const tint = move ? move.cls.color + "73" : null;
  let html = "";
  for (let y = 0; y < 8; y++) for (let x = 0; x < 8; x++) {
    const f = flipped ? 7 - x : x, r = flipped ? y : 7 - y; // r : 0 = 1re rangée
    const sq = FILES[f] + (r + 1);
    const p = b[7 - r][f];
    const light = (f + r) % 2 === 1;
    html += `<div class="sq ${light ? "l" : "d"}">` +
      (hl[sq] ? `<div class="hl" style="background:${tint}"></div>` : "") +
      (y === 7 ? `<span class="coord f">${FILES[f]}</span>` : "") +
      (x === 0 ? `<span class="coord r">${r + 1}</span>` : "") +
      (p ? `<div class="pc ${p.color}${p.type}"></div>` : "") + `</div>`;
  }
  if (arrowUci) {
    const a = sqXY(arrowUci.slice(0, 2)), c = sqXY(arrowUci.slice(2, 4));
    const ax = a.x + .5, ay = a.y + .5, cx = c.x + .5, cy = c.y + .5;
    const len = Math.hypot(cx - ax, cy - ay), ux = (cx - ax) / len, uy = (cy - ay) / len;
    const ex = cx - ux * .32, ey = cy - uy * .32; // le trait s'arrête avant la pointe
    html += `<svg class="arrows" viewBox="0 0 8 8">
      <defs><marker id="ah" markerWidth="3.2" markerHeight="3.2" refX="1.2" refY="1.6" orient="auto" markerUnits="strokeWidth"><path d="M0,0 L3.2,1.6 L0,3.2 Z" fill="rgba(129,182,76,.9)"/></marker></defs>
      <line x1="${ax}" y1="${ay}" x2="${ex}" y2="${ey}" stroke="rgba(129,182,76,.9)" stroke-width=".2" stroke-linecap="round" marker-end="url(#ah)"/></svg>`;
  }
  if (move) {
    const t = sqXY(move.to);
    const left = Math.min(96, (t.x + 1) * 12.5 - 1.5), top = Math.max(4, t.y * 12.5 + 1.5);
    html += `<span class="badge" style="background:${move.cls.color};left:${left}%;top:${top}%">${move.cls.symbol}</span>`;
  }
  $("#board").innerHTML = html;
}

function drawGraph() {
  const svg = $("#graph");
  const W = 100, H = 40, n = R.positionEvals.length;
  const xs = i => n > 1 ? i / (n - 1) * W : 0;
  const ys = s => H - winPercent(s) / 100 * H;
  let d = `M0,${H}`;
  R.positionEvals.forEach((s, i) => { d += ` L${xs(i).toFixed(2)},${ys(s).toFixed(2)}`; });
  d += ` L${W},${H} Z`;
  const marks = R.moves.map((m, i) => (m.cls === CLS.BRILLIANT || m.cls === CLS.GREAT || m.cls === CLS.MISTAKE || m.cls === CLS.BLUNDER || m.cls === CLS.MISS)
    ? `<circle cx="${xs(i + 1)}" cy="${ys(R.positionEvals[i + 1])}" r="1.3" fill="${m.cls.color}" vector-effect="non-scaling-stroke"/>` : "").join("");
  svg.setAttribute("viewBox", `0 0 ${W} ${H}`);
  svg.innerHTML = `<path d="${d}" fill="#F4F4F4"/>
    <line x1="0" y1="${H / 2}" x2="${W}" y2="${H / 2}" stroke="#888" stroke-width=".3" stroke-dasharray="1 1"/>
    <line x1="${xs(pos)}" y1="0" x2="${xs(pos)}" y2="${H}" stroke="#81B64C" stroke-width=".6"/>${marks}`;
}

function graphPick(e) {
  const r = $("#graph").getBoundingClientRect();
  const t = Math.max(0, Math.min(1, (e.clientX - r.left) / r.width));
  go(Math.round(t * R.moves.length));
}
$("#graph").addEventListener("pointerdown", e => {
  graphPick(e);
  const mv = ev => graphPick(ev);
  const up = () => { removeEventListener("pointermove", mv); removeEventListener("pointerup", up); };
  addEventListener("pointermove", mv); addEventListener("pointerup", up);
});

$("#first").onclick = () => go(0);
$("#prev").onclick = () => go(pos - 1);
$("#next").onclick = () => go(pos + 1);
$("#last").onclick = () => go(R.moves.length);
addEventListener("keydown", e => {
  if ($("#review").classList.contains("hidden") || e.target.matches("input, textarea")) return;
  if (e.key === "ArrowLeft") { go(pos - 1); e.preventDefault(); }
  else if (e.key === "ArrowRight") { go(pos + 1); e.preventDefault(); }
  else if (e.key === "Home" || e.key === "ArrowUp") { go(0); e.preventDefault(); }
  else if (e.key === "End" || e.key === "ArrowDown") { go(R.moves.length); e.preventDefault(); }
  else if (e.key === "f") { flipped = !flipped; render(); }
});

// Glisser sur l'échiquier : gauche/droite = coup suivant/précédent.
(() => {
  let x0 = null, last = 0;
  const el = $("#boardwrap");
  el.addEventListener("pointerdown", e => { x0 = e.clientX; last = 0; el.setPointerCapture?.(e.pointerId); });
  el.addEventListener("pointermove", e => {
    if (x0 == null) return;
    const steps = Math.trunc((e.clientX - x0) / 36);
    if (steps !== last) { go(pos - (steps - last)); last = steps; }
  });
  const end = e => {
    if (x0 != null && last === 0 && Math.abs(e.clientX - x0) < 6) {
      // simple tap : moitié droite = suivant, moitié gauche = précédent
      const r = el.getBoundingClientRect();
      go(pos + (e.clientX > r.left + r.width / 2 ? 1 : -1));
    }
    x0 = null;
  };
  el.addEventListener("pointerup", end);
  el.addEventListener("pointercancel", () => { x0 = null; });
})();

/* ================================================================== */
/* Démarrage                                                           */
/* ================================================================== */
(() => {
  const q = new URLSearchParams(location.search);
  const shared = [q.get("text"), q.get("url"), q.get("title")].filter(Boolean).join("\n").trim();
  if (shared) {
    history.replaceState(null, "", location.pathname);
    const link = shared.match(/https?:\/\/(?:www\.)?lichess\.org\/[A-Za-z0-9]{8,12}\S*/);
    setPgn(link && !/\d+\.\s*\S/.test(shared) ? link[0] : shared);
  } else {
    setPgn(store.get("pgn", ""));
  }
  // Précharge le moteur et le livre pendant que l'utilisateur colle sa partie.
  setTimeout(() => { if (!engine) engine = new Engine(); loadBook(); }, 400);
})();

// Pour les tests automatisés.
window.__cr = { start, setPgn, get report() { return R; }, go };
