package com.chessreview.core

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import com.github.bhlangonijr.chesslib.move.Move

object ChessUtil {

    fun boardOf(fen: String) = Board().apply { loadFromFen(fen) }

    private fun letterOf(t: PieceType) = when (t) {
        PieceType.KNIGHT -> "N"; PieceType.BISHOP -> "B"; PieceType.ROOK -> "R"
        PieceType.QUEEN -> "Q"; PieceType.KING -> "K"; else -> ""
    }

    private fun typeOf(letter: Char) = when (letter.uppercaseChar()) {
        'N' -> PieceType.KNIGHT; 'B' -> PieceType.BISHOP; 'R' -> PieceType.ROOK
        'Q' -> PieceType.QUEEN; 'K' -> PieceType.KING; else -> null
    }

    fun isCastle(board: Board, m: Move): Boolean {
        val p = board.getPiece(m.from)
        return p.pieceType == PieceType.KING && kotlin.math.abs(m.from.file.ordinal - m.to.file.ordinal) == 2
    }

    /** Convertit un coup SAN (e4, Nxf3+, O-O, e8=Q…) en coup légal sur [board]. */
    fun sanToMove(board: Board, rawSan: String): Move? {
        val san = rawSan.replace("+", "").replace("#", "").replace("x", "").replace("-", "")
            .replace("e.p.", "").trim()
        val legal = board.legalMoves()
        if (san == "OO" || san == "OOO") {
            val longSide = san == "OOO"
            return legal.firstOrNull { isCastle(board, it) && (it.to.file.ordinal < it.from.file.ordinal) == longSide }
        }
        var s = san
        var promo: PieceType? = null
        val eq = s.indexOf('=')
        if (eq >= 0) {
            promo = typeOf(s.getOrNull(eq + 1) ?: return null); s = s.substring(0, eq)
        } else if (s.length >= 3 && s.last() in "QRBNqrbn" && s[s.length - 2].isDigit() && s.first().isLowerCase()) {
            promo = typeOf(s.last()); s = s.dropLast(1) // forme « e8Q »
        }
        if (s.length < 2) return null
        val dest = Square.fromValue(s.takeLast(2).uppercase()) ?: return null
        var rest = s.dropLast(2)
        val pieceType = if (rest.isNotEmpty() && rest[0].isUpperCase()) {
            typeOf(rest[0]).also { rest = rest.drop(1) } ?: return null
        } else PieceType.PAWN
        val fromFile = rest.firstOrNull { it in 'a'..'h' }
        val fromRank = rest.firstOrNull { it in '1'..'8' }
        val candidates = legal.filter { m ->
            m.to == dest &&
                board.getPiece(m.from).pieceType == pieceType &&
                !isCastle(board, m) &&
                (fromFile == null || m.from.file.notation.lowercase()[0] == fromFile) &&
                (fromRank == null || m.from.rank.notation[0] == fromRank) &&
                (promo == null && m.promotion == Piece.NONE ||
                    promo != null && m.promotion != Piece.NONE && m.promotion.pieceType == promo)
        }
        return candidates.singleOrNull() ?: candidates.firstOrNull()
    }

    /** Convertit un coup UCI (e2e4, e7e8q) en coup légal sur [board]. */
    fun uciToMove(board: Board, uci: String): Move? =
        board.legalMoves().firstOrNull { it.toString() == uci.lowercase() }

    /** Écrit un coup en notation SAN, en tenant compte des ambiguïtés et des échecs. */
    fun toSan(board: Board, m: Move): String {
        val piece = board.getPiece(m.from)
        val sb = StringBuilder()
        if (isCastle(board, m)) {
            sb.append(if (m.to.file.ordinal > m.from.file.ordinal) "O-O" else "O-O-O")
        } else {
            val isCapture = board.getPiece(m.to) != Piece.NONE ||
                (piece.pieceType == PieceType.PAWN && m.from.file != m.to.file)
            if (piece.pieceType == PieceType.PAWN) {
                if (isCapture) sb.append(m.from.file.notation.lowercase()).append('x')
            } else {
                sb.append(letterOf(piece.pieceType))
                val others = board.legalMoves().filter {
                    it.to == m.to && it.from != m.from && board.getPiece(it.from) == piece
                }
                if (others.isNotEmpty()) {
                    val sameFile = others.any { it.from.file == m.from.file }
                    val sameRank = others.any { it.from.rank == m.from.rank }
                    when {
                        !sameFile -> sb.append(m.from.file.notation.lowercase())
                        !sameRank -> sb.append(m.from.rank.notation)
                        else -> sb.append(m.from.value().lowercase())
                    }
                }
                if (isCapture) sb.append('x')
            }
            sb.append(m.to.value().lowercase())
            if (m.promotion != Piece.NONE) sb.append('=').append(letterOf(m.promotion.pieceType))
        }
        board.doMove(m)
        if (board.isKingAttacked) sb.append(if (board.isMated) '#' else '+')
        board.undoMove()
        return sb.toString()
    }

    fun pieceValue(t: PieceType?): Int = when (t) {
        PieceType.PAWN -> 1; PieceType.KNIGHT -> 3; PieceType.BISHOP -> 3
        PieceType.ROOK -> 5; PieceType.QUEEN -> 9; PieceType.KING -> 100; else -> 0
    }

    /** Matériel (sans le roi) du camp [side]. */
    fun material(board: Board, side: Side): Int =
        Square.values().filter { it != Square.NONE }.sumOf { sq ->
            val p = board.getPiece(sq)
            if (p != Piece.NONE && p.pieceSide == side && p.pieceType != PieceType.KING) pieceValue(p.pieceType) else 0
        }

    /**
     * [board] a l'adversaire de [owner] au trait. La pièce de [owner] sur [sq] peut-elle être
     * prise avec gain ? Retourne le gain matériel approximatif pour l'adversaire (0 sinon).
     */
    fun hangingValue(board: Board, sq: Square, owner: Side, legal: List<Move> = board.legalMoves()): Int {
        val piece = board.getPiece(sq)
        if (piece == Piece.NONE || piece.pieceType == PieceType.KING || piece.pieceSide != owner) return 0
        val value = pieceValue(piece.pieceType)
        val attacker = legal.filter { it.to == sq }
            .minOfOrNull { pieceValue(board.getPiece(it.from).pieceType) } ?: return 0
        val defended = board.squareAttackedBy(sq, owner) != 0L
        if (attacker >= 100 && defended) return 0       // seul le roi attaque, mais la case est défendue
        if (!defended) return value
        return (value - attacker).coerceAtLeast(0)
    }
}
