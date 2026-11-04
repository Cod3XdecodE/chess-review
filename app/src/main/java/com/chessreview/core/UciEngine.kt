package com.chessreview.core

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * Évaluation du point de vue d'un camp.
 * [over] : partie terminée par mat (-1 = ce camp est mat, +1 = ce camp a maté).
 */
data class Score(val cp: Int? = null, val mate: Int? = null, val over: Int = 0) {
    /** Valeur en centipions utilisable pour les calculs (les mats deviennent ±10000). */
    val asCp: Int get() = when {
        over != 0 -> over * 10000
        mate != null -> if (mate > 0) 10000 - mate * 10 else -10000 - mate * 10
        else -> cp ?: 0
    }
    fun negate() = Score(cp?.let { -it }, mate?.let { -it }, -over)

    companion object {
        val MATED = Score(over = -1)
    }
}

data class EngineLine(val multipv: Int, val depth: Int, val score: Score, val pv: List<String>) {
    val move: String? get() = pv.firstOrNull()
}

interface Engine : AutoCloseable {
    /** Analyse une position et retourne les meilleures lignes (1 = meilleure). */
    fun analyse(fen: String, depth: Int, multiPv: Int): List<EngineLine>
}

/** Pilote un exécutable Stockfish via le protocole UCI. */
class UciEngine(executable: File, threads: Int = 2, hashMb: Int = 64) : Engine {

    private val process: Process = ProcessBuilder(executable.absolutePath)
        .redirectErrorStream(true)
        .start()
    private val reader = BufferedReader(InputStreamReader(process.inputStream))
    private val writer = BufferedWriter(OutputStreamWriter(process.outputStream))
    private var currentMultiPv = -1

    init {
        send("uci"); waitFor("uciok")
        send("setoption name Threads value $threads")
        send("setoption name Hash value $hashMb")
        send("isready"); waitFor("readyok")
    }

    private fun send(cmd: String) {
        writer.write(cmd); writer.newLine(); writer.flush()
    }

    private fun waitFor(token: String) {
        while (true) {
            val line = reader.readLine() ?: throw IllegalStateException("Le moteur s'est arrêté.")
            if (line.startsWith(token)) return
        }
    }

    @Synchronized
    override fun analyse(fen: String, depth: Int, multiPv: Int): List<EngineLine> {
        if (multiPv != currentMultiPv) {
            send("setoption name MultiPV value $multiPv"); currentMultiPv = multiPv
        }
        send("position fen $fen")
        send("isready"); waitFor("readyok")
        send("go depth $depth")
        val lines = HashMap<Int, EngineLine>()
        while (true) {
            val line = reader.readLine() ?: throw IllegalStateException("Le moteur s'est arrêté.")
            if (line.startsWith("bestmove")) break
            if (line.startsWith("info") && " pv " in line && " score " in line) {
                parseInfo(line)?.let { lines[it.multipv] = it }
            }
        }
        return lines.values.sortedBy { it.multipv }
    }

    private fun parseInfo(line: String): EngineLine? {
        if ("lowerbound" in line || "upperbound" in line) return null
        val t = line.split(' ')
        var depth = 0; var multipv = 1; var cp: Int? = null; var mate: Int? = null
        var pv = emptyList<String>()
        var i = 0
        while (i < t.size) {
            when (t[i]) {
                "depth" -> depth = t.getOrNull(i + 1)?.toIntOrNull() ?: 0
                "multipv" -> multipv = t.getOrNull(i + 1)?.toIntOrNull() ?: 1
                "cp" -> cp = t.getOrNull(i + 1)?.toIntOrNull()
                "mate" -> mate = t.getOrNull(i + 1)?.toIntOrNull()
                "pv" -> { pv = t.drop(i + 1); break }
            }
            i++
        }
        if (cp == null && mate == null) return null
        return EngineLine(multipv, depth, Score(cp, mate), pv)
    }

    override fun close() {
        runCatching { send("quit") }
        runCatching { process.waitFor() }
        process.destroy()
    }
}
