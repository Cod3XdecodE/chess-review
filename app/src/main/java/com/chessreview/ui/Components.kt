package com.chessreview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chessreview.core.Classification
import com.chessreview.core.Score
import com.chessreview.core.WinMath
import java.util.Locale

@Composable
fun Badge(c: Classification, size: Dp = 22.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(c.uiColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            c.symbol,
            color = Color.White,
            fontWeight = FontWeight.ExtraBold,
            fontSize = (size.value * if (c.symbol.length > 1 && c.symbol.all { it.code < 128 }) 0.42f else 0.5f).sp,
            lineHeight = (size.value * 0.5f).sp,
        )
    }
}

/** Texte d'évaluation, du point de vue des Blancs : +1.3, -0.4, M3, -M2, 1-0… */
fun formatEval(s: Score): String = when {
    s.over > 0 -> "1-0"
    s.over < 0 -> "0-1"
    s.mate != null -> if (s.mate > 0) "M${s.mate}" else "-M${-s.mate}"
    else -> {
        val v = (s.cp ?: 0) / 100.0
        (if (v > 0) "+" else "") + String.format(Locale.US, "%.1f", v)
    }
}

/** Barre d'évaluation verticale (blanc en bas si non retourné). */
@Composable
fun EvalBar(eval: Score, flipped: Boolean, modifier: Modifier = Modifier) {
    val white = (WinMath.winPercent(eval) / 100.0).toFloat()
    val label = formatEval(eval).removePrefix("+")
    Box(modifier.fillMaxHeight().background(Palette.EvalBlack)) {
        Canvas(Modifier.fillMaxHeight().fillMaxWidth()) {
            val h = size.height * white
            if (flipped) drawRect(Palette.EvalWhite, Offset.Zero, androidx.compose.ui.geometry.Size(size.width, h))
            else drawRect(Palette.EvalWhite, Offset(0f, size.height - h), androidx.compose.ui.geometry.Size(size.width, h))
        }
        val whiteAhead = white >= 0.5f
        Text(
            label,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = if (whiteAhead) Palette.EvalBlack else Palette.EvalWhite,
            modifier = Modifier.align(if (whiteAhead != flipped) Alignment.BottomCenter else Alignment.TopCenter),
        )
    }
}

/** Courbe d'évaluation de la partie ; tap pour aller au coup. */
@Composable
fun EvalGraph(
    evals: List<Score>,
    current: Int,
    marks: Map<Int, Classification>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val wins = evals.map { (WinMath.winPercent(it) / 100.0).toFloat() }
    Canvas(
        modifier.background(Palette.EvalBlack).pointerInput(evals.size) {
            detectTapGestures { p ->
                if (wins.size > 1) onSelect(((p.x / size.width) * (wins.size - 1)).toInt().coerceIn(0, wins.size - 1))
            }
        },
    ) {
        if (wins.size < 2) return@Canvas
        val step = size.width / (wins.size - 1)
        val path = Path().apply {
            moveTo(0f, size.height)
            wins.forEachIndexed { i, w -> lineTo(i * step, size.height * (1 - w)) }
            lineTo(size.width, size.height); close()
        }
        drawPath(path, Palette.EvalWhite.copy(alpha = 0.92f), style = Fill)
        drawLine(Color(0x55808080), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f)
        marks.forEach { (pos, c) ->
            val x = pos * step
            drawCircle(c.uiColor, 3.2.dp.toPx(), Offset(x, size.height * (1 - wins[pos])))
        }
        drawLine(Palette.Accent, Offset(current * step, 0f), Offset(current * step, size.height), 2.dp.toPx())
    }
}
