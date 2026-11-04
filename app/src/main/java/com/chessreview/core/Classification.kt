package com.chessreview.core

/** Catégories de coups, inspirées du « Bilan de partie » de chess.com. */
enum class Classification(
    val label: String,
    val symbol: String,
    val color: Long,
    /** Phrase affichée : « Cf3 est un coup brillant ». */
    val sentence: String,
) {
    BRILLIANT("Brillant", "!!", 0xFF26C2A3, "est un coup brillant"),
    GREAT("Très bon coup", "!", 0xFF5B8BB4, "est un très bon coup"),
    BEST("Meilleur", "★", 0xFF81B64C, "est le meilleur coup"),
    EXCELLENT("Excellent", "👍", 0xFF8FB861, "est excellent"),
    GOOD("Bon", "✓", 0xFF95B776, "est un bon coup"),
    BOOK("Théorie", "📖", 0xFFA88865, "est un coup de théorie"),
    FORCED("Forcé", "→", 0xFF95A1AC, "est forcé"),
    INACCURACY("Imprécision", "?!", 0xFFF2C14E, "est une imprécision"),
    MISTAKE("Erreur", "?", 0xFFE6912C, "est une erreur"),
    MISS("Occasion manquée", "✕", 0xFFEE6B5F, "rate une occasion"),
    BLUNDER("Gaffe", "??", 0xFFCA3431, "est une gaffe");

    val isBad get() = this == INACCURACY || this == MISTAKE || this == MISS || this == BLUNDER
}
