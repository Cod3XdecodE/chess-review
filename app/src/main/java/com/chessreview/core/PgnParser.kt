package com.chessreview.core

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.move.Move

const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

/** Une partie lue depuis un PGN, prête à être analysée. */
data class ParsedGame(
    val headers: Map<String, String>,
    val startFen: String,
    val moves: List<Move>,
    val sans: List<String>,
    /** fens[i] = position AVANT le coup i ; fens[moves.size] = position finale. */
    val fens: List<String>,
) {
    val white get() = headers["White"]?.takeIf { it.isNotBlank() && it != "?" } ?: "Blancs"
    val black get() = headers["Black"]?.takeIf { it.isNotBlank() && it != "?" } ?: "Noirs"
    val whiteElo get() = headers["WhiteElo"]?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
    val blackElo get() = headers["BlackElo"]?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
    val result get() = headers["Result"] ?: "*"
    /** true si le premier coup de la partie est joué par les Blancs. */
    val whiteStarts get() = startFen.split(" ").getOrNull(1) != "b"
}

class PgnException(message: String) : Exception(message)

object PgnParser {

    private val headerRegex = Regex("""\[\s*(\w+)\s+"((?:[^"\\]|\\.)*)"\s*]""")

    fun parse(pgn: String): ParsedGame {
        val text = pgn.replace("\r", "").replace("﻿", "").trim()
        if (text.isEmpty()) throw PgnException("Le PGN est vide.")

        // On ne garde que la première partie si le fichier en contient plusieurs.
        val headers = linkedMapOf<String, String>()
        val lines = text.lines()
        var i = 0
        while (i < lines.size && (lines[i].isBlank() || lines[i].trimStart().startsWith("["))) {
            headerRegex.findAll(lines[i]).forEach { headers[it.groupValues[1]] = it.groupValues[2] }
            i++
        }
        val movetextLines = mutableListOf<String>()
        while (i < lines.size) {
            if (lines[i].trimStart().startsWith("[Event ")) break // début de la partie suivante
            movetextLines += lines[i]
            i++
        }
        val tokens = tokenize(movetextLines.joinToString(" "))
        if (tokens.isEmpty()) throw PgnException("Aucun coup trouvé dans le PGN.")

        val startFen = headers["FEN"]?.takeIf { headers["SetUp"] != "0" && it.isNotBlank() } ?: START_FEN
        val board = try { Board().apply { loadFromFen(startFen) } } catch (e: Exception) {
            throw PgnException("Position de départ (FEN) invalide.")
        }
        val whiteFirst = board.sideToMove == Side.WHITE
        val fens = mutableListOf(board.fen)
        val sans = mutableListOf<String>()
        val moves = mutableListOf<Move>()
        tokens.forEachIndexed { idx, token ->
            val move = ChessUtil.sanToMove(board, token)
            if (move == null) {
                val ply = idx + if (whiteFirst) 0 else 1
                val no = ply / 2 + 1
                val dots = if (ply % 2 == 0) "." else "..."
                throw PgnException("Coup illégal ou illisible : « $no$dots $token ».")
            }
            sans += ChessUtil.toSan(board, move)
            moves += move
            board.doMove(move)
            fens += board.fen
        }
        return ParsedGame(headers, startFen, moves, sans, fens)
    }

    /** Nettoie le texte des coups : commentaires, variantes, NAG, numéros, résultat, annotations. */
    internal fun tokenize(movetext: String): List<String> {
        val sb = StringBuilder()
        var depthParen = 0
        var inBrace = false
        var inLineComment = false
        for (c in movetext) {
            when {
                inLineComment -> if (c == '\n') inLineComment = false
                inBrace -> if (c == '}') inBrace = false
                c == '{' -> inBrace = true
                c == ';' -> inLineComment = true
                c == '(' -> depthParen++
                c == ')' -> if (depthParen > 0) depthParen--
                depthParen > 0 -> {}
                else -> sb.append(c)
            }
        }
        return sb.toString()
            .replace(Regex("""\$\d+"""), " ")
            .replace(Regex("""\d+\.(\.\.)?"""), " ")
            .split(Regex("""\s+"""))
            .map { it.trim().trimEnd('!', '?').replace("0-0-0", "O-O-O").replace("0-0", "O-O") }
            .filter { it.isNotEmpty() && it !in setOf("1-0", "0-1", "1/2-1/2", "½-½", "*", "...") }
    }
}
