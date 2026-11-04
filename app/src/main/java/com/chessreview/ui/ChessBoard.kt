package com.chessreview.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import com.chessreview.core.Classification
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private const val VS = "︎" // force l'affichage « texte » (pas emoji)
private val glyphs = mapOf(
    'k' to "♚$VS", 'q' to "♛$VS", 'r' to "♜$VS",
    'b' to "♝$VS", 'n' to "♞$VS", 'p' to "♟$VS",
)

/** Renvoie la grille 8x8 (rang 8 en premier) depuis un FEN. */
private fun parseBoard(fen: String): Array<CharArray> {
    val rows = fen.substringBefore(' ').split('/')
    return Array(8) { r ->
        val out = CharArray(8) { ' ' }
        var f = 0
        rows.getOrNull(r)?.forEach { c ->
            if (c.isDigit()) f += c.digitToInt() else { if (f < 8) out[f] = c; f++ }
        }
        out
    }
}

/** « e4 » -> (colonne 0-7, rangée 0-7 depuis le rang 1). */
private fun sq(name: String): Pair<Int, Int>? {
    if (name.length < 2) return null
    val f = name[0] - 'a'; val r = name[1] - '1'
    return if (f in 0..7 && r in 0..7) f to r else null
}

@Composable
fun ChessBoard(
    fen: String,
    modifier: Modifier = Modifier,
    flipped: Boolean = false,
    lastMoveUci: String? = null,
    badge: Classification? = null,
    arrowUci: String? = null,
    onSwipe: (Int) -> Unit = {},
) {
    val board = remember(fen) { parseBoard(fen) }
    val piecePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT }
    }
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    }
    val badgePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER; color = android.graphics.Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    Canvas(
        modifier
            .aspectRatio(1f)
            .pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total < -60) onSwipe(1) else if (total > 60) onSwipe(-1) },
                    onHorizontalDrag = { _, d -> total += d },
                )
            },
    ) {
        val s = size.width / 8f
        // Coordonnées écran d'une case (fichier, rangée depuis le rang 1).
        fun topLeft(file: Int, rank: Int): Offset {
            val col = if (flipped) 7 - file else file
            val row = if (flipped) rank else 7 - rank
            return Offset(col * s, row * s)
        }
        fun center(file: Int, rank: Int) = topLeft(file, rank) + Offset(s / 2, s / 2)

        // Cases
        for (f in 0..7) for (r in 0..7) {
            val light = (f + r) % 2 == 1
            drawRect(if (light) Palette.BoardLight else Palette.BoardDark, topLeft(f, r), Size(s, s))
        }
        // Dernier coup
        lastMoveUci?.let { u ->
            listOfNotNull(sq(u.take(2)), sq(u.drop(2).take(2))).forEach { (f, r) ->
                val tint = badge?.uiColor?.copy(alpha = 0.45f) ?: Palette.LastMove
                drawRect(tint, topLeft(f, r), Size(s, s))
            }
        }
        // Coordonnées
        drawIntoCanvas { c ->
            labelPaint.textSize = s * 0.2f
            fun contrast(file: Int, rank: Int) =
                (if ((file + rank) % 2 == 1) Palette.BoardDark else Palette.BoardLight).toArgb()
            val bottomRank = if (flipped) 7 else 0
            val leftFile = if (flipped) 7 else 0
            for (i in 0..7) {
                val file = if (flipped) 7 - i else i
                labelPaint.color = contrast(file, bottomRank)
                c.nativeCanvas.drawText(('a' + file).toString(), i * s + s * 0.80f, 8 * s - s * 0.07f, labelPaint)
                val rank = if (flipped) i else 7 - i
                labelPaint.color = contrast(leftFile, rank)
                c.nativeCanvas.drawText(('1' + rank).toString(), s * 0.06f, i * s + s * 0.24f, labelPaint)
            }
        }
        // Pièces
        drawIntoCanvas { c ->
            piecePaint.textSize = s * 0.86f
            val fm = piecePaint.fontMetrics
            val yOff = -(fm.ascent + fm.descent) / 2
            for (r in 0..7) for (f in 0..7) {
                val ch = board[7 - r][f]
                if (ch == ' ') continue
                val g = glyphs[ch.lowercaseChar()] ?: continue
                val p = center(f, r)
                val white = ch.isUpperCase()
                piecePaint.style = Paint.Style.FILL
                piecePaint.color = if (white) 0xFFFAFAFA.toInt() else 0xFF262421.toInt()
                c.nativeCanvas.drawText(g, p.x, p.y + yOff, piecePaint)
                piecePaint.style = Paint.Style.STROKE
                piecePaint.strokeWidth = s * (if (white) 0.035f else 0.02f)
                piecePaint.color = if (white) 0xFF262421.toInt() else 0x66FFFFFF
                c.nativeCanvas.drawText(g, p.x, p.y + yOff, piecePaint)
            }
        }
        // Flèche du meilleur coup
        arrowUci?.let { u ->
            val a = sq(u.take(2)); val b = sq(u.drop(2).take(2))
            if (a != null && b != null) drawArrow(center(a.first, a.second), center(b.first, b.second), s)
        }
        // Badge de classification
        if (badge != null && lastMoveUci != null) {
            sq(lastMoveUci.drop(2).take(2))?.let { (f, r) ->
                val tl = topLeft(f, r)
                val rad = s * 0.24f
                val cx = (tl.x + s - rad * 0.55f).coerceAtMost(size.width - rad)
                val cy = (tl.y + rad * 0.55f).coerceAtLeast(rad)
                drawCircle(Color(0x55000000), rad * 1.08f, Offset(cx, cy + s * 0.02f))
                drawCircle(badge.uiColor, rad, Offset(cx, cy))
                drawIntoCanvas { c ->
                    badgePaint.textSize = rad * if (badge.symbol.length > 1 && badge.symbol[0].code < 0x2000) 1.0f else 1.15f
                    val fm = badgePaint.fontMetrics
                    c.nativeCanvas.drawText(badge.symbol, cx, cy - (fm.ascent + fm.descent) / 2, badgePaint)
                }
            }
        }
    }
}

private fun DrawScope.drawArrow(from: Offset, to: Offset, s: Float) {
    val color = Color(0xCC4FA3E0)
    val angle = atan2(to.y - from.y, to.x - from.x)
    val len = hypot(to.x - from.x, to.y - from.y)
    val head = s * 0.42f
    val end = Offset(from.x + cos(angle) * (len - head * 0.8f), from.y + sin(angle) * (len - head * 0.8f))
    drawLine(color, from, end, strokeWidth = s * 0.17f, cap = StrokeCap.Round)
    val path = Path().apply {
        moveTo(to.x, to.y)
        lineTo(to.x - cos(angle - 0.5f) * head, to.y - sin(angle - 0.5f) * head)
        lineTo(to.x - cos(angle + 0.5f) * head, to.y - sin(angle + 0.5f) * head)
        close()
    }
    drawPath(path, color)
}
