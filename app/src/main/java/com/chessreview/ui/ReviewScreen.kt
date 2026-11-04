package com.chessreview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chessreview.core.Classification
import com.chessreview.core.GameReport
import com.chessreview.core.MoveReport
import com.chessreview.core.PlayerSummary
import java.util.Locale

private val SUMMARY_ORDER = listOf(
    Classification.BRILLIANT, Classification.GREAT, Classification.BEST, Classification.EXCELLENT,
    Classification.GOOD, Classification.BOOK, Classification.INACCURACY, Classification.MISTAKE,
    Classification.MISS, Classification.BLUNDER,
)

private fun MoveReport.label() = "$moveNumber${if (white) "." else "…"} $san"

@Composable
fun ReviewScreen(report: GameReport, onNewGame: () -> Unit) {
    val n = report.moves.size
    var pos by rememberSaveable { mutableIntStateOf(0) }
    var flipped by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    fun go(p: Int) { pos = p.coerceIn(0, n) }

    val marks = remember(report) {
        report.moves.filter {
            it.classification in setOf(
                Classification.BRILLIANT, Classification.GREAT, Classification.MISTAKE,
                Classification.MISS, Classification.BLUNDER,
            )
        }.associate { it.ply + 1 to it.classification }
    }

    Column(Modifier.fillMaxSize().background(Palette.Bg).safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextAction("‹  Nouvelle", onNewGame)
            Spacer(Modifier.width(4.dp))
            Box(Modifier.weight(1f)) { Tabs(tab, listOf("Bilan", "Analyse")) { tab = it } }
            Spacer(Modifier.width(4.dp))
            TextAction("⇅") { flipped = !flipped }
        }
        if (tab == 0) {
            SummaryTab(report, marks, pos, onSelect = { go(it); tab = 1 }) { cls, white ->
                val next = report.moves.firstOrNull { it.ply + 1 > pos && it.white == white && it.classification == cls }
                    ?: report.moves.firstOrNull { it.white == white && it.classification == cls }
                next?.let { go(it.ply + 1); tab = 1 }
            }
        } else {
            AnalysisTab(report, pos, flipped, ::go)
        }
    }
}

@Composable
private fun AnalysisTab(report: GameReport, pos: Int, flipped: Boolean, go: (Int) -> Unit) {
    val n = report.moves.size
    val move = if (pos > 0) report.moves[pos - 1] else null
    val fen = move?.fenAfter ?: report.game.fens[0]
    val eval = report.positionEvals[pos]
    val showArrow = move != null && move.bestUci != null && move.bestUci != move.uci &&
        move.classification != Classification.BOOK && move.classification != Classification.BRILLIANT

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PlayerRow(
            name = if (flipped) report.game.white else report.game.black,
            elo = if (flipped) report.game.whiteElo else report.game.blackElo,
            summary = if (flipped) report.white else report.black,
            isWhite = flipped,
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val barW = 14.dp
            val boardSize = maxWidth - barW
            Row(Modifier.height(boardSize)) {
                EvalBar(eval, flipped, Modifier.width(barW))
                ChessBoard(
                    fen = fen,
                    modifier = Modifier.size(boardSize),
                    flipped = flipped,
                    lastMoveUci = move?.uci,
                    badge = move?.classification,
                    arrowUci = if (showArrow) move?.bestUci else null,
                    onSwipe = { go(pos + it) },
                )
            }
        }
        PlayerRow(
            name = if (flipped) report.game.black else report.game.white,
            elo = if (flipped) report.game.blackElo else report.game.whiteElo,
            summary = if (flipped) report.black else report.white,
            isWhite = !flipped,
        )
        Column(Modifier.padding(horizontal = 12.dp)) {
            CommentCard(report, move, eval = formatEval(eval))
            Spacer(Modifier.height(8.dp))
            MoveStrip(report, pos, go)
            Spacer(Modifier.height(8.dp))
            NavRow(
                onFirst = { go(0) }, onPrev = { go(pos - 1) },
                onNext = { go(pos + 1) }, onLast = { go(n) },
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun TextAction(text: String, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        color = Palette.TextDim, fontSize = 14.sp, fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun PlayerRow(name: String, elo: String?, summary: PlayerSummary, isWhite: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(5.dp))
                .background(if (isWhite) Palette.EvalWhite else Palette.EvalBlack)
                .border(1.dp, Palette.Stroke, RoundedCornerShape(5.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        elo?.let { Text("  ($it)", color = Palette.TextDim, fontSize = 13.sp) }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.clip(RoundedCornerShape(6.dp))
                .background(if (isWhite) Palette.EvalWhite else Palette.SurfaceHigh)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                String.format(Locale.US, "%.1f", summary.accuracy),
                color = if (isWhite) Palette.Bg else Palette.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            )
        }
    }
}

@Composable
private fun CommentCard(report: GameReport, move: MoveReport?, eval: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (move != null) {
                Badge(move.classification, 26.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    "${move.san} ${move.classification.sentence}",
                    fontWeight = FontWeight.Bold, fontSize = 16.sp, color = move.classification.uiColor,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Text(
                    report.opening ?: "Position de départ",
                    fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f),
                )
            }
            Box(
                Modifier.clip(RoundedCornerShape(6.dp)).background(Palette.SurfaceHigh).padding(horizontal = 8.dp, vertical = 3.dp),
            ) { Text(eval, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
        }
        val detail = when {
            move == null -> "Glisse sur l'échiquier ou utilise les flèches pour parcourir la partie."
            move.classification == Classification.BOOK -> move.opening ?: "Coup de théorie connu."
            move.bestSan != null && move.bestUci != move.uci && move.classification != Classification.BRILLIANT ->
                "Le meilleur coup était ${move.bestSan}" +
                    if (move.bestLine.size > 1) "  ·  ${move.bestLine.joinToString(" ")}" else ""
            move.bestLine.size > 1 -> "Suite : ${move.bestLine.drop(1).joinToString(" ")}"
            else -> null
        }
        detail?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = Palette.TextDim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NavRow(onFirst: () -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onLast: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("«" to onFirst, "‹" to onPrev, "›" to onNext, "»" to onLast).forEachIndexed { i, (t, f) ->
            Box(
                Modifier.weight(if (i == 1 || i == 2) 1.6f else 1f).height(46.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (i == 2) Palette.Accent else Palette.SurfaceHigh).clickable(onClick = f),
                contentAlignment = Alignment.Center,
            ) {
                Text(t, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = if (i == 2) Palette.Bg else Palette.Text)
            }
        }
    }
}

@Composable
private fun Tabs(selected: Int, titles: List<String>, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Surface).padding(3.dp)) {
        titles.forEachIndexed { i, t ->
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                    .background(if (i == selected) Palette.SurfaceHigh else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Text(t, fontWeight = FontWeight.SemiBold, color = if (i == selected) Palette.Text else Palette.TextDim) }
        }
    }
}

@Composable
private fun SummaryTab(
    report: GameReport,
    marks: Map<Int, Classification>,
    pos: Int,
    onSelect: (Int) -> Unit,
    onJump: (Classification, Boolean) -> Unit,
) {
    LazyColumn(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item {
            Spacer(Modifier.height(8.dp))
            Text("Bilan de partie", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            report.opening?.let { Text(it, color = Palette.TextDim, fontSize = 13.sp) }
            Spacer(Modifier.height(14.dp))
            EvalGraph(
                report.positionEvals, pos, marks, onSelect = onSelect,
                modifier = Modifier.fillMaxWidth().height(90.dp).clip(RoundedCornerShape(12.dp)),
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(report.game.white, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Précision", color = Palette.TextDim, fontSize = 12.sp)
                Text(report.game.black, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                AccuracyBox(report.white.accuracy, true, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                AccuracyBox(report.black.accuracy, false, Modifier.weight(1f))
            }
        }
        itemsIndexed(SUMMARY_ORDER) { _, c ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CountCell(report.white.counts[c] ?: 0, c) { onJump(c, true) }
                Spacer(Modifier.width(8.dp))
                Badge(c, 20.dp)
                Spacer(Modifier.width(8.dp))
                Text(c.label, Modifier.weight(1f), color = c.uiColor, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                CountCell(report.black.counts[c] ?: 0, c) { onJump(c, false) }
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            Text(
                "Stockfish 17.1 · profondeur ${report.depth} · touche un nombre pour voir le coup",
                color = Palette.TextDim, fontSize = 12.sp,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CountCell(count: Int, c: Classification, onClick: () -> Unit) {
    Box(
        Modifier.width(44.dp).clip(RoundedCornerShape(6.dp)).clickable(enabled = count > 0, onClick = onClick).padding(vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            count.toString(), fontWeight = FontWeight.Bold, fontSize = 15.sp,
            color = if (count > 0) c.uiColor else Palette.TextDim.copy(alpha = 0.5f),
        )
    }
}

@Composable
private fun AccuracyBox(value: Double, white: Boolean, modifier: Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(if (white) Palette.EvalWhite else Palette.SurfaceHigh).padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            String.format(Locale.US, "%.1f", value), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
            color = if (white) Palette.Bg else Palette.Text,
        )
    }
}

@Composable
private fun MoveStrip(report: GameReport, pos: Int, onSelect: (Int) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(pos) { if (pos > 0) state.animateScrollToItem((pos - 3).coerceAtLeast(0)) }
    LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(report.moves) { _, m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (m.white) Text("${m.moveNumber}.", color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                else if (m.ply == 0) Text("${m.moveNumber}…", color = Palette.TextDim, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                MoveCell(m, pos, onSelect, Modifier)
            }
        }
    }
}

private val QUIET = setOf(Classification.BEST, Classification.EXCELLENT, Classification.GOOD, Classification.FORCED)

@Composable
private fun MoveCell(m: MoveReport?, pos: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    if (m == null) { Text("…", modifier.padding(8.dp), color = Palette.TextDim); return }
    val selected = m.ply + 1 == pos
    Row(
        modifier.padding(2.dp).clip(RoundedCornerShape(6.dp))
            .background(if (selected) Palette.SurfaceHigh else Color.Transparent)
            .clickable { onSelect(m.ply + 1) }.padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (m.classification !in QUIET) {
            Badge(m.classification, 16.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            m.san, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 14.sp,
            color = if (m.classification in QUIET || m.classification == Classification.BOOK) Palette.Text else m.classification.uiColor,
        )
    }
}
