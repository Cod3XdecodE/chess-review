package com.chessreview.core

import java.io.InputStream

/**
 * Livre d'ouvertures : position (pièces + trait + roques) -> nom de l'ouverture.
 * Données : lichess-org/chess-openings (domaine public, CC0).
 */
class OpeningBook(private val positions: Map<String, String>) {

    fun nameOf(fen: String): String? = positions[key(fen)]
    fun contains(fen: String) = positions.containsKey(key(fen))
    val size get() = positions.size

    companion object {
        val EMPTY = OpeningBook(emptyMap())

        fun key(fen: String) = fen.split(' ').take(3).joinToString(" ")

        /** Format : une ligne par position, « clé<TAB>nom ». */
        fun load(input: InputStream): OpeningBook {
            val map = HashMap<String, String>(8192)
            input.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val tab = line.indexOf('\t')
                    if (tab > 0) map[line.substring(0, tab)] = line.substring(tab + 1)
                }
            }
            return OpeningBook(map)
        }
    }
}
