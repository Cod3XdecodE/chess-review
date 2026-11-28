// Logique pure (sans interface) : PGN, classification, précision.
// Portage fidèle de app/src/main/java/com/chessreview/core/*.kt
import { Chess } from "./lib/chess.js";

export const START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

/* ------------------------------------------------------------------ */
/* Classifications                                                     */
/* ------------------------------------------------------------------ */
export const CLS = {
  BRILLIANT:  { key: "BRILLIANT",  label: "Brillant",         symbol: "!!", color: "#26C2A3", sentence: "est un coup brillant" },
  GREAT:      { key: "GREAT",      label: "Très bon coup",    symbol: "!",  color: "#5B8BB4", sentence: "est un très bon coup" },
  BEST:       { key: "BEST",       label: "Meilleur",         symbol: "★",  color: "#81B64C", sentence: "est le meilleur coup" },
  EXCELLENT:  { key: "EXCELLENT",  label: "Excellent",        symbol: "👍", color: "#8FB861", sentence: "est excellent" },
  GOOD:       { key: "GOOD",       label: "Bon",              symbol: "✓",  color: "#95B776", sentence: "est un bon coup" },
  BOOK:       { key: "BOOK",       label: "Théorie",          symbol: "📖", color: "#A88865", sentence: "est un coup de théorie" },
  FORCED:     { key: "FORCED",     label: "Forcé",            symbol: "→",  color: "#95A1AC", sentence: "est forcé" },
  INACCURACY: { key: "INACCURACY", label: "Imprécision",      symbol: "?!", color: "#F2C14E", sentence: "est une imprécision" },
  MISTAKE:    { key: "MISTAKE",    label: "Erreur",           symbol: "?",  color: "#E6912C", sentence: "est une erreur" },
  MISS:       { key: "MISS",       label: "Occasion manquée", symbol: "✕",  color: "#EE6B5F", sentence: "rate une occasion" },
  BLUNDER:    { key: "BLUNDER",    label: "Gaffe",            symbol: "??", color: "#CA3431", sentence: "est une gaffe" },
};
export const CLS_ORDER = Object.values(CLS);
export const isBad = c => c === CLS.INACCURACY || c === CLS.MISTAKE || c === CLS.MISS || c === CLS.BLUNDER;

/* ------------------------------------------------------------------ */
/* Scores (point de vue d'un camp)                                     */
/* ------------------------------------------------------------------ */
export const score = (cp = null, mate = null, over = 0) => ({ cp, mate, over });
export const negate = s => score(s.cp == null ? null : -s.cp, s.mate == null ? null : -s.mate, -s.over);
export const MATED = score(null, null, -1);

export function formatEval(s) {
  if (s.over > 0) return "1-0";
  if (s.over < 0) return "0-1";
  if (s.mate != null) return s.mate > 0 ? `M${s.mate}` : `-M${-s.mate}`;
  const v = (s.cp || 0) / 100;
  return (v > 0 ? "+" : "") + v.toFixed(1);
}

/* ------------------------------------------------------------------ */
/* Maths façon Lichess                                                 */
/* ------------------------------------------------------------------ */
const clamp = (x, a, b) => Math.min(b, Math.max(a, x));

export function winPercentCp(cp) {
  const c = clamp(cp, -1000, 1000);
  return 50 + 50 * (2 / (1 + Math.exp(-0.00368208 * c)) - 1);
}
export function winPercent(s) {
  if (s.over !== 0) return s.over > 0 ? 100 : 0;
  if (s.mate != null) return s.mate > 0 ? 100 : 0;
  return winPercentCp(s.cp || 0);
}
export function moveAccuracy(winBefore, winAfter) {
  const diff = Math.max(0, winBefore - winAfter);
  return clamp(103.1668 * Math.exp(-0.04354 * diff) - 3.1669 + 1, 0, 100);
}
export function gameAccuracy(accs, wins) {
  if (!accs.length) return 100;
  const window = clamp(Math.floor(wins.length / 10), 2, 8);
  const weights = accs.map((_, i) => {
    const from = Math.max(0, i - Math.floor(window / 2));
    const to = Math.min(wins.length, from + window);
    const slice = wins.slice(from, to);
    const mean = slice.reduce((a, b) => a + b, 0) / slice.length;
    const sd = Math.sqrt(slice.reduce((a, w) => a + (w - mean) ** 2, 0) / slice.length);
    return clamp(sd, 0.5, 12);
  });
  const weighted = accs.reduce((a, v, i) => a + v * weights[i], 0) / weights.reduce((a, b) => a + b, 0);
  const harmonic = accs.length / accs.reduce((a, v) => a + 1 / Math.max(1, v), 0);
  return clamp((weighted + harmonic) / 2, 0, 100);
}

/* ------------------------------------------------------------------ */
/* Échiquier                                                           */
/* ------------------------------------------------------------------ */
const VALUE = { p: 1, n: 3, b: 3, r: 5, q: 9, k: 100 };
export const pieceValue = t => VALUE[t] || 0;
export const boardOf = fen => new Chess(fen, { skipValidation: true });
export const uciOf = m => m.from + m.to + (m.promotion || "");
const isCastle = m => m.flags.includes("k") || m.flags.includes("q");
const legal = b => b.moves({ verbose: true });

export function material(b, color) {
  let sum = 0;
  for (const row of b.board()) for (const p of row) if (p && p.color === color && p.type !== "k") sum += VALUE[p.type];
  return sum;
}

/** Coup SAN tolérant (e4, Nxf3+, O-O, 0-0, e8=Q, e8Q, e2e4…) -> coup verbeux légal, ou null. */
export function sanToMove(b, raw) {
  const moves = legal(b);
  const t = raw.trim();
  // UCI direct (e2e4, e7e8q)
  if (/^[a-h][1-8][a-h][1-8][qrbn]?$/i.test(t)) {
    const m = moves.find(m => uciOf(m) === t.toLowerCase());
    if (m) return m;
  }
  const san = t.replace(/[+#x-]/g, "").replace("e.p.", "").trim();
  if (san === "OO" || san === "OOO") {
    return moves.find(m => isCastle(m) && (san === "OOO") === m.flags.includes("q")) || null;
  }
  let s = san, promo = null;
  const eq = s.indexOf("=");
  if (eq >= 0) { promo = (s[eq + 1] || "").toLowerCase(); s = s.slice(0, eq); if (!"qrbn".includes(promo) || !promo) return null; }
  else if (s.length >= 3 && /[QRBNqrbn]/.test(s.at(-1)) && /\d/.test(s.at(-2)) && /[a-h]/.test(s[0])) { promo = s.at(-1).toLowerCase(); s = s.slice(0, -1); }
  if (s.length < 2) return null;
  const dest = s.slice(-2).toLowerCase();
  if (!/^[a-h][1-8]$/.test(dest)) return null;
  let rest = s.slice(0, -2);
  let type = "p";
  if (rest && /[KQRBN]/.test(rest[0])) { type = rest[0].toLowerCase(); rest = rest.slice(1); }
  else if (rest && /[A-Z]/.test(rest[0])) return null;
  const fromFile = [...rest].find(c => c >= "a" && c <= "h");
  const fromRank = [...rest].find(c => c >= "1" && c <= "8");
  const cands = moves.filter(m =>
    m.to === dest && m.piece === type && !isCastle(m) &&
    (!fromFile || m.from[0] === fromFile) && (!fromRank || m.from[1] === fromRank) &&
    ((promo == null && !m.promotion) || (promo != null && m.promotion === promo)));
  return cands[0] || null;
}

/* ------------------------------------------------------------------ */
/* PGN                                                                 */
/* ------------------------------------------------------------------ */
export class PgnError extends Error {}

export function tokenize(movetext) {
  let out = "", paren = 0, brace = false, line = false;
  for (const c of movetext) {
    if (line) { if (c === "\n") line = false; }
    else if (brace) { if (c === "}") brace = false; }
    else if (c === "{") brace = true;
    else if (c === ";") line = true;
    else if (c === "(") paren++;
    else if (c === ")") { if (paren > 0) paren--; }
    else if (paren > 0) {}
    else out += c;
  }
  const skip = new Set(["1-0", "0-1", "1/2-1/2", "½-½", "*", "..."]);
  return out.replace(/\$\d+/g, " ").replace(/\d+\.(\.\.)?/g, " ").split(/\s+/)
    .map(t => t.trim().replace(/[!?]+$/, "").replace("0-0-0", "O-O-O").replace("0-0", "O-O"))
    .filter(t => t && !skip.has(t));
}

export function parsePgn(pgn) {
  const text = pgn.replace(/\r/g, "").replace(/﻿/g, "").trim();
  if (!text) throw new PgnError("Le PGN est vide.");
  const headers = {};
  const lines = text.split("\n");
  const hre = /\[\s*(\w+)\s+"((?:[^"\\]|\\.)*)"\s*]/g;
  let i = 0;
  while (i < lines.length && (!lines[i].trim() || lines[i].trimStart().startsWith("["))) {
    for (const m of lines[i].matchAll(hre)) headers[m[1]] = m[2];
    i++;
  }
  const mt = [];
  for (; i < lines.length; i++) {
    if (lines[i].trimStart().startsWith("[Event ")) break;
    mt.push(lines[i]);
  }
  const tokens = tokenize(mt.join("\n"));
  if (!tokens.length) throw new PgnError("Aucun coup trouvé dans le PGN.");

  const startFen = (headers.FEN && headers.SetUp !== "0" && headers.FEN.trim()) ? headers.FEN.trim() : START_FEN;
  let b;
  try { b = new Chess(startFen); } catch { throw new PgnError("Position de départ (FEN) invalide."); }
  const whiteFirst = b.turn() === "w";
  const fens = [b.fen()], sans = [], moves = [];
  tokens.forEach((tok, idx) => {
    const m = sanToMove(b, tok);
    if (!m) {
      const ply = idx + (whiteFirst ? 0 : 1);
      throw new PgnError(`Coup illégal ou illisible : « ${Math.floor(ply / 2) + 1}${ply % 2 === 0 ? "." : "..."} ${tok} ».`);
    }
    const done = b.move({ from: m.from, to: m.to, promotion: m.promotion });
    sans.push(done.san);
    moves.push(done);
    fens.push(b.fen());
  });
  const named = (v, d) => (v && v.trim() && v !== "?") ? v : d;
  const elo = v => (v && /^\d+$/.test(v)) ? v : null;
  return {
    headers, startFen, moves, sans, fens,
    white: named(headers.White, "Blancs"), black: named(headers.Black, "Noirs"),
    whiteElo: elo(headers.WhiteElo), blackElo: elo(headers.BlackElo),
    result: headers.Result || "*",
    whiteStarts: startFen.split(" ")[1] !== "b",
  };
}

/* ------------------------------------------------------------------ */
/* Livre d'ouvertures                                                  */
/* ------------------------------------------------------------------ */
export class OpeningBook {
  constructor(map = new Map()) { this.map = map; }
  static key(fen) { return fen.split(" ").slice(0, 3).join(" "); }
  static parse(tsv) {
    const map = new Map();
    for (const line of tsv.split("\n")) {
      const t = line.indexOf("\t");
      if (t > 0) map.set(line.slice(0, t), line.slice(t + 1).trim());
    }
    return new OpeningBook(map);
  }
  nameOf(fen) { return this.map.get(OpeningBook.key(fen)) || null; }
}

/* ------------------------------------------------------------------ */
/* Analyse                                                             */
/* ------------------------------------------------------------------ */
function hangingValue(b, sq, owner, moves) {
  const p = b.get(sq);
  if (!p || p.type === "k" || p.color !== owner) return 0;
  const value = VALUE[p.type];
  let attacker = Infinity;
  for (const m of moves) if (m.to === sq) attacker = Math.min(attacker, VALUE[m.piece]);
  if (attacker === Infinity) return 0;
  const defended = b.isAttacked(sq, owner);
  if (attacker >= 100 && defended) return 0;
  if (!defended) return value;
  return Math.max(0, value - attacker);
}

function isSacrifice(before, after, move, mover) {
  const cap = before.get(move.to);
  const captured = cap ? VALUE[cap.type] : 0;
  const moves = legal(after);
  let worst = 0;
  for (const row of after.board()) for (const p of row) {
    if (!p || p.color !== mover || p.type === "p" || p.type === "k") continue;
    worst = Math.max(worst, hangingValue(after, p.square, mover, moves));
  }
  if (move.promotion) return false;
  return worst - captured >= 2;
}

function alreadyCrushing(b, mover, second) {
  const opp = mover === "w" ? "b" : "w";
  if (material(b, mover) - material(b, opp) >= 7) return true;
  if (second && second.score.mate == null && winPercent(second.score) >= 97) return true;
  return false;
}

function pvToSan(fen, pv, max) {
  const b = boardOf(fen), out = [];
  for (const u of pv.slice(0, max)) {
    try { out.push(b.move({ from: u.slice(0, 2), to: u.slice(2, 4), promotion: u[4] }).san); } catch { break; }
  }
  return out;
}

function moveNumberOf(game, ply) {
  const startNo = parseInt(game.startFen.split(" ")[5], 10) || 1;
  return startNo + Math.floor((ply + (game.whiteStarts ? 0 : 1)) / 2);
}

/**
 * Analyse complète.
 * engine.analyse(fen, depth, multiPv) -> Promise<[{multipv, depth, score, pv}]>
 */
export async function analyseGame(game, engine, book, depth, onProgress = () => {}, isCancelled = () => false) {
  const n = game.moves.length, total = n + 1;
  const lines = [];
  for (let k = 0; k <= n; k++) {
    if (isCancelled()) throw new DOMException("Annulé", "AbortError");
    const b = boardOf(game.fens[k]);
    let l;
    if (b.isCheckmate()) l = [{ multipv: 1, depth: 0, score: MATED, pv: [] }];
    else if (b.isStalemate() || b.isInsufficientMaterial()) l = [{ multipv: 1, depth: 0, score: score(0), pv: [] }];
    else {
      l = await engine.analyse(game.fens[k], depth, k < n ? 2 : 1);
      if (!l.length) l = [{ multipv: 1, depth: 0, score: score(0), pv: [] }];
    }
    lines.push(l);
    onProgress(k + 1, total);
  }

  const stmWhite = game.fens.map(f => f.split(" ")[1] === "w");
  const evalsWhite = lines.map((l, k) => stmWhite[k] ? l[0].score : negate(l[0].score));

  const reports = [];
  let inBook = true;
  let lastOpening = book.nameOf(game.fens[0]);
  for (let i = 0; i < n; i++) {
    const before = boardOf(game.fens[i]);
    const after = boardOf(game.fens[i + 1]);
    const move = game.moves[i];
    const mover = before.turn();
    const best = lines[i][0];
    const second = lines[i][1] || null;
    const uci = uciOf(move);
    const bestMove = best.pv[0] || null;

    const winBefore = winPercent(best.score);
    let winAfter = winPercent(negate(lines[i + 1][0].score));
    const playedBest = bestMove === uci;
    if (playedBest) winAfter = Math.max(winAfter, winBefore);
    const loss = Math.max(0, winBefore - winAfter);

    const legalCount = legal(before).length;
    const opening = book.nameOf(game.fens[i + 1]);
    if (opening) lastOpening = opening;

    let cls =
      inBook && opening ? CLS.BOOK :
      legalCount === 1 ? CLS.FORCED :
      playedBest || loss < 0.5 ? CLS.BEST :
      loss <= 2 ? CLS.EXCELLENT :
      loss <= 5 ? CLS.GOOD :
      loss <= 10 ? CLS.INACCURACY :
      loss <= 20 ? CLS.MISTAKE : CLS.BLUNDER;
    if (cls !== CLS.BOOK) inBook = false;

    if ((cls === CLS.BEST || cls === CLS.EXCELLENT) && loss <= 2 && winAfter >= 50 &&
        !alreadyCrushing(before, mover, second) && isSacrifice(before, after, move, mover)) {
      cls = CLS.BRILLIANT;
    }

    if (cls === CLS.BEST && second && winAfter >= 30 && !after.isCheckmate()) {
      const winSecond = winPercent(second.score);
      const isRecapture = i > 0 && game.moves[i - 1].to === move.to && !!boardOf(game.fens[i - 1]).get(move.to);
      if (winBefore - winSecond >= 20 && winSecond <= 60 && !isRecapture) cls = CLS.GREAT;
    }

    const prev = reports.at(-1);
    if (isBad(cls) && cls !== CLS.INACCURACY && prev &&
        (prev.cls === CLS.MISTAKE || prev.cls === CLS.BLUNDER || prev.cls === CLS.MISS) && winAfter >= 30) {
      cls = CLS.MISS;
    }

    let bestSan = null;
    if (bestMove) { try { bestSan = boardOf(game.fens[i]).move({ from: bestMove.slice(0, 2), to: bestMove.slice(2, 4), promotion: bestMove[4] }).san; } catch {} }

    reports.push({
      ply: i,
      moveNumber: moveNumberOf(game, i),
      white: mover === "w",
      san: game.sans[i],
      uci,
      from: move.from, to: move.to,
      fenBefore: game.fens[i],
      fenAfter: game.fens[i + 1],
      evalBefore: evalsWhite[i],
      evalAfter: evalsWhite[i + 1],
      bestUci: bestMove,
      bestSan,
      bestLine: pvToSan(game.fens[i], best.pv, 6),
      cls,
      winBefore, winAfter,
      accuracy: (cls === CLS.BOOK || cls === CLS.FORCED) ? 100 : moveAccuracy(winBefore, winAfter),
      opening: lastOpening,
    });
  }

  const wins = evalsWhite.map(winPercent);
  const summary = white => {
    const mine = reports.filter(r => r.white === white);
    const acc = mine.length ? gameAccuracy(mine.map(r => r.accuracy), mine.map(r => wins[r.ply])) : 100;
    const counts = {};
    for (const c of CLS_ORDER) counts[c.key] = mine.filter(r => r.cls === c).length;
    return { accuracy: acc, counts };
  };

  return {
    game, moves: reports, positionEvals: evalsWhite,
    white: summary(true), black: summary(false),
    opening: lastOpening || game.headers.Opening || null,
    depth,
  };
}
