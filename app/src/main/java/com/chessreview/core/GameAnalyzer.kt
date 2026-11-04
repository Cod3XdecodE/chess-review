package com.chessreview.core

import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import kotlin.math.exp
import kotlin.math.sqrt

/** Analyse d'un coup joué. Les évaluations sont du point de vue des Blancs. */
data class MoveReport(
    val ply: Int,
    val moveNumber: Int,
    val white: Boolean,
    val san: String,
    val uci: String,
    val fenBefore: String,
    val fenAfter: String,
    val evalBefore: Score,
    val evalAfter: Score,
    val bestUci: String?,
    val bestSan: String?,
    /** Suite principale proposée par le moteur, en SAN, depuis la position avant le coup. */
    val bestLine: List<String>,
    val classification: Classification,
    /** Chances de gain (0-100) du joueur avant / après son coup. */
    val winBefore: Double,
    val winAfter: Double,
    val accuracy: Double,
    val opening: String?,
)

data class PlayerSummary(val accuracy: Double, val counts: Map<Classification, Int>)

data class GameReport(
    val game: ParsedGame,
    val moves: List<MoveReport>,
    /** Évaluation (Blancs) de chaque position, positions.size = moves.size + 1. */
    val positionEvals: List<Score>,
    val white: PlayerSummary,
    val black: PlayerSummary,
    val opening: String?,
    val depth: Int,
)

object WinMath {
    /** Formule de Lichess : centipions -> % de gain pour le camp concerné. */
    fun winPercent(cp: Int): Double {
        val c = cp.coerceIn(-1000, 1000).toDouble()
        return 50 + 50 * (2 / (1 + exp(-0.00368208 * c)) - 1)
    }

    fun winPercent(s: Score): Double = when {
        s.over != 0 -> if (s.over > 0) 100.0 else 0.0
        s.mate != null -> if (s.mate > 0) 100.0 else 0.0
        else -> winPercent(s.cp ?: 0)
    }

    /** Précision d'un coup (Lichess). */
    fun moveAccuracy(winBefore: Double, winAfter: Double): Double {
        val diff = (winBefore - winAfter).coerceAtLeast(0.0)
        return (103.1668 * exp(-0.04354 * diff) - 3.1669 + 1).coerceIn(0.0, 100.0)
    }

    /** Précision globale : moyenne pondérée par la volatilité + moyenne harmonique (façon Lichess). */
    fun gameAccuracy(accuracies: List<Double>, wins: List<Double>): Double {
        if (accuracies.isEmpty()) return 100.0
        val window = (wins.size / 10).coerceIn(2, 8)
        val weights = accuracies.indices.map { i ->
            val from = (i - window / 2).coerceAtLeast(0)
            val to = (from + window).coerceAtMost(wins.size)
            val slice = wins.subList(from, to)
            val mean = slice.average()
            sqrt(slice.sumOf { (it - mean) * (it - mean) } / slice.size).coerceIn(0.5, 12.0)
        }
        val weighted = accuracies.indices.sumOf { accuracies[it] * weights[it] } / weights.sum()
        val harmonic = accuracies.size / accuracies.sumOf { 1.0 / it.coerceAtLeast(1.0) }
        return ((weighted + harmonic) / 2).coerceIn(0.0, 100.0)
    }
}

class GameAnalyzer(
    private val engine: Engine,
    private val book: OpeningBook = OpeningBook.EMPTY,
) {

    /**
     * Analyse complète. [onProgress] reçoit (positions analysées, total).
     * [isCancelled] permet d'interrompre proprement.
     */
    fun analyse(
        game: ParsedGame,
        depth: Int = 16,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ): GameReport {
        val n = game.moves.size
        val total = n + 1
        // 1) Évaluation moteur de chaque position (point de vue du camp au trait).
        val lines = ArrayList<List<EngineLine>>(total)
        for (k in 0..n) {
            if (isCancelled()) throw InterruptedException()
            val board = ChessUtil.boardOf(game.fens[k])
            lines += when {
                board.isMated -> listOf(EngineLine(1, 0, Score.MATED, emptyList()))
                board.isStaleMate || board.isInsufficientMaterial ->
                    listOf(EngineLine(1, 0, Score(cp = 0), emptyList()))
                else -> engine.analyse(game.fens[k], depth, if (k < n) 2 else 1)
                    .ifEmpty { listOf(EngineLine(1, 0, Score(cp = 0), emptyList())) }
            }
            onProgress(k + 1, total)
        }

        val stmWhite = (0..n).map { ChessUtil.boardOf(game.fens[it]).sideToMove == Side.WHITE }
        val evalsWhite = (0..n).map { k -> lines[k][0].score.let { if (stmWhite[k]) it else it.negate() } }

        // 2) Classification coup par coup.
        val reports = ArrayList<MoveReport>(n)
        var inBook = true
        var lastOpening: String? = book.nameOf(game.fens[0])
        for (i in 0 until n) {
            val boardBefore = ChessUtil.boardOf(game.fens[i])
            val boardAfter = ChessUtil.boardOf(game.fens[i + 1])
            val move = game.moves[i]
            val mover = boardBefore.sideToMove
            val best = lines[i][0]
            val second = lines[i].getOrNull(1)
            val uci = move.toString()

            val winBefore = WinMath.winPercent(best.score)
            // Score après le coup = score de la position suivante, inversé (l'adversaire est au trait).
            val scoreAfterMover = lines[i + 1][0].score.negate()
            var winAfter = WinMath.winPercent(scoreAfterMover)
            val playedBest = best.move == uci
            if (playedBest) winAfter = maxOf(winAfter, winBefore) // évite le bruit de profondeur
            val loss = (winBefore - winAfter).coerceAtLeast(0.0)

            val legalCount = boardBefore.legalMoves().size
            val opening = book.nameOf(game.fens[i + 1])
            if (opening != null) lastOpening = opening

            var cls = when {
                inBook && opening != null -> Classification.BOOK
                legalCount == 1 -> Classification.FORCED
                playedBest || loss < 0.5 -> Classification.BEST
                loss <= 2.0 -> Classification.EXCELLENT
                loss <= 5.0 -> Classification.GOOD
                loss <= 10.0 -> Classification.INACCURACY
                loss <= 20.0 -> Classification.MISTAKE
                else -> Classification.BLUNDER
            }
            if (cls != Classification.BOOK) inBook = false

            // Coup brillant : sacrifice correct, au moins aussi bon que le meilleur coup ou presque.
            if ((cls == Classification.BEST || cls == Classification.EXCELLENT) && loss <= 2.0 &&
                winAfter >= 50.0 && !alreadyCrushing(boardBefore, mover, second) &&
                isSacrifice(boardBefore, boardAfter, move, mover)
            ) {
                cls = Classification.BRILLIANT
            }

            // Très bon coup : le seul coup qui garde l'avantage ou sauve la partie.
            if (cls == Classification.BEST && second != null && winAfter >= 30.0 && !boardAfter.isMated) {
                val winSecond = WinMath.winPercent(second.score)
                val prev = reports.lastOrNull()
                val isRecapture = prev != null && game.moves[i - 1].to == move.to &&
                    ChessUtil.boardOf(game.fens[i - 1]).getPiece(move.to) != Piece.NONE
                if (winBefore - winSecond >= 20.0 && winSecond <= 60.0 && !isRecapture) cls = Classification.GREAT
            }

            // Occasion manquée : l'adversaire vient de se tromper et on ne le punit pas.
            val prev = reports.lastOrNull()
            if (cls.isBad && cls != Classification.INACCURACY && prev != null &&
                (prev.classification == Classification.MISTAKE || prev.classification == Classification.BLUNDER ||
                    prev.classification == Classification.MISS) && winAfter >= 30.0
            ) {
                cls = Classification.MISS
            }

            val bestMove = best.move?.let { ChessUtil.uciToMove(boardBefore, it) }
            reports += MoveReport(
                ply = i,
                moveNumber = moveNumberOf(game, i),
                white = mover == Side.WHITE,
                san = game.sans[i],
                uci = uci,
                fenBefore = game.fens[i],
                fenAfter = game.fens[i + 1],
                evalBefore = evalsWhite[i],
                evalAfter = evalsWhite[i + 1],
                bestUci = best.move,
                bestSan = bestMove?.let { ChessUtil.toSan(boardBefore, it) },
                bestLine = pvToSan(game.fens[i], best.pv, 6),
                classification = cls,
                winBefore = winBefore,
                winAfter = winAfter,
                accuracy = if (cls == Classification.BOOK || cls == Classification.FORCED) 100.0
                else WinMath.moveAccuracy(winBefore, winAfter),
                opening = lastOpening,
            )
        }

        fun summary(white: Boolean): PlayerSummary {
            val mine = reports.filter { it.white == white }
            // Pour la pondération : % de gain des Blancs sur toute la partie.
            val wins = evalsWhite.map { WinMath.winPercent(it) }
            val acc = if (mine.isEmpty()) 100.0 else WinMath.gameAccuracy(
                mine.map { it.accuracy },
                mine.map { wins[it.ply] },
            )
            return PlayerSummary(acc, Classification.entries.associateWith { c -> mine.count { it.classification == c } })
        }

        return GameReport(
            game = game,
            moves = reports,
            positionEvals = evalsWhite,
            white = summary(true),
            black = summary(false),
            opening = lastOpening ?: game.headers["Opening"],
            depth = depth,
        )
    }

    private fun moveNumberOf(game: ParsedGame, ply: Int): Int {
        val startNo = game.startFen.split(' ').getOrNull(5)?.toIntOrNull() ?: 1
        val offset = if (game.whiteStarts) 0 else 1
        return startNo + (ply + offset) / 2
    }

    /** Le joueur avait-il déjà une avance écrasante, rendant le « sacrifice » banal ? */
    private fun alreadyCrushing(board: com.github.bhlangonijr.chesslib.Board, mover: Side, second: EngineLine?): Boolean {
        val materialEdge = ChessUtil.material(board, mover) - ChessUtil.material(board, mover.flip())
        if (materialEdge >= 7) return true
        // Si une alternative simple gagnait déjà facilement sans mat forcé, le sacrifice n'est pas « brillant ».
        if (second != null && second.score.mate == null && WinMath.winPercent(second.score) >= 97.0) return true
        return false
    }

    /** Un coup sacrifie-t-il du matériel (pièce ≥ cavalier laissée en prise) ? */
    private fun isSacrifice(
        before: com.github.bhlangonijr.chesslib.Board,
        after: com.github.bhlangonijr.chesslib.Board,
        move: com.github.bhlangonijr.chesslib.move.Move,
        mover: Side,
    ): Boolean {
        val captured = before.getPiece(move.to).let { if (it == Piece.NONE) 0 else ChessUtil.pieceValue(it.pieceType) }
        val legal = after.legalMoves()
        var worst = 0
        for (sq in Square.values()) {
            if (sq == Square.NONE) continue
            val p = after.getPiece(sq)
            if (p == Piece.NONE || p.pieceSide != mover) continue
            if (p.pieceType == PieceType.PAWN || p.pieceType == PieceType.KING) continue
            worst = maxOf(worst, ChessUtil.hangingValue(after, sq, mover, legal))
        }
        // Une promotion « sacrifiée » juste après n'est pas un vrai sacrifice.
        if (move.promotion != Piece.NONE) return false
        return worst - captured >= 2
    }

    private fun pvToSan(fen: String, pv: List<String>, max: Int): List<String> {
        val b = ChessUtil.boardOf(fen)
        val out = mutableListOf<String>()
        for (u in pv.take(max)) {
            val m = ChessUtil.uciToMove(b, u) ?: break
            out += ChessUtil.toSan(b, m)
            b.doMove(m)
        }
        return out
    }
}
