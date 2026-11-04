package com.chessreview.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chessreview.Depth
import com.chessreview.ReviewViewModel
import com.chessreview.UiState
import com.chessreview.core.Classification

private const val SAMPLE_PGN = """[Event "Third Rosenwald Trophy"]
[Site "New York"]
[Date "1956.10.17"]
[White "Donald Byrne"]
[Black "Robert James Fischer"]
[Result "0-1"]

1. Nf3 Nf6 2. c4 g6 3. Nc3 Bg7 4. d4 O-O 5. Bf4 d5 6. Qb3 dxc4 7. Qxc4 c6 8. e4 Nbd7 9. Rd1 Nb6 10. Qc5 Bg4 11. Bg5 Na4 12. Qa3 Nxc3 13. bxc3 Nxe4 14. Bxe7 Qb6 15. Bc4 Nxc3 16. Bc5 Rfe8+ 17. Kf1 Be6 18. Bxb6 Bxc4+ 19. Kg1 Ne2+ 20. Kf1 Nxd4+ 21. Kg1 Ne2+ 22. Kf1 Nc3+ 23. Kg1 axb6 24. Qb4 Ra4 25. Qxb6 Nxd1 26. h3 Rxa2 27. Kh2 Nxf2 28. Re1 Rxe1 29. Qd8+ Bf8 30. Nxe1 Bd5 31. Nf3 Ne4 32. Qb8 b5 33. h4 h5 34. Ne5 Kg7 35. Kg1 Bc5+ 36. Kf1 Ng3+ 37. Ke1 Bb4+ 38. Kd1 Bb3+ 39. Kc1 Ne2+ 40. Kb1 Nc3+ 41. Kc1 Rc2# 0-1"""

@Composable
fun HomeScreen(vm: ReviewViewModel) {
    val context = LocalContext.current
    val pgn by vm.pgn.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val depth by vm.depth.collectAsStateWithLifecycle()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()
        if (text.isNullOrBlank()) vm.setPgn("") else vm.setPgn(text)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Bg)
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Badge(Classification.BRILLIANT, 34.dp)
            Spacer(Modifier.size(12.dp))
            Column {
                Text("Bilan de partie", style = MaterialTheme.typography.headlineMedium)
                Text("Colle un PGN, Stockfish fait le reste", color = Palette.TextDim, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = pgn,
            onValueChange = vm::setPgn,
            modifier = Modifier.fillMaxWidth().height(240.dp),
            placeholder = {
                Text(
                    "[White \"…\"]\n[Black \"…\"]\n\n1. e4 e5 2. Nf3 Nc6 3. Bb5 …",
                    fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Palette.TextDim,
                )
            },
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = Palette.Stroke,
                focusedBorderColor = Palette.Accent,
                unfocusedContainerColor = Palette.Surface,
                focusedContainerColor = Palette.Surface,
            ),
            isError = error != null,
        )
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.let(vm::setPgn)
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) { Text("Coller") }
            OutlinedButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) { Text("Fichier .pgn") }
            if (pgn.isNotEmpty()) {
                OutlinedButton(onClick = { vm.setPgn("") }, shape = RoundedCornerShape(12.dp)) { Text("✕") }
            }
        }

        Spacer(Modifier.height(22.dp))
        Text("Profondeur d'analyse", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Surface).padding(4.dp),
        ) {
            Depth.entries.forEach { d ->
                val selected = d == depth
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) Palette.SurfaceHigh else Palette.Surface)
                        .clickable { vm.setDepth(d) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(d.label, fontWeight = FontWeight.SemiBold, color = if (selected) Palette.Text else Palette.TextDim)
                        Text("prof. ${d.value}", fontSize = 11.sp, color = Palette.TextDim)
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Button(
            onClick = vm::analyse,
            enabled = pgn.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent),
        ) { Text("Lancer le bilan", fontSize = 17.sp, fontWeight = FontWeight.Bold) }

        TextButton(onClick = { vm.setPgn(SAMPLE_PGN) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Essayer avec « la partie du siècle » (Byrne – Fischer)", color = Palette.TextDim, fontSize = 13.sp)
        }

        Spacer(Modifier.height(16.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Surface)
                .border(1.dp, Palette.Stroke, RoundedCornerShape(16.dp)).padding(16.dp),
        ) {
            Text("Astuce", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Depuis chess.com ou Lichess : ouvre ta partie → Partager → PGN, puis choisis « Chess Review » " +
                    "ou copie-colle le texte ici. L'analyse tourne entièrement sur ton téléphone, hors ligne.",
                color = Palette.TextDim, fontSize = 13.sp,
            )
        }
    }
}

@Composable
fun AnalysingScreen(state: UiState.Analysing, onCancel: () -> Unit) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val progress = if (state.total == 0) 0f else state.done.toFloat() / state.total
    Column(
        Modifier.fillMaxSize().background(Palette.Bg).safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { progress }, modifier = Modifier.size(120.dp),
                color = Palette.Accent, trackColor = Palette.SurfaceHigh, strokeWidth = 8.dp,
            )
            Text("${(progress * 100).toInt()} %", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(28.dp))
        Text("${state.white}  vs  ${state.black}", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text("Stockfish analyse la position ${state.done} / ${state.total}", color = Palette.TextDim)
        Spacer(Modifier.height(20.dp))
        LinearProgressIndicator(
            progress = { progress }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
            color = Palette.Accent, trackColor = Palette.SurfaceHigh,
        )
        Spacer(Modifier.height(32.dp))
        OutlinedButton(onClick = onCancel, shape = RoundedCornerShape(12.dp)) { Text("Annuler") }
    }
}
