package com.chessreview

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chessreview.ui.AnalysingScreen
import com.chessreview.ui.ChessReviewTheme
import com.chessreview.ui.HomeScreen
import com.chessreview.ui.ReviewScreen

class MainActivity : ComponentActivity() {

    private val vm: ReviewViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent { ChessReviewTheme { App(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val text: String? = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                ?.takeIf { it.isNotBlank() }
                ?: streamUri(intent)?.let { readUri(it) }
            Intent.ACTION_VIEW -> intent.data?.let { readUri(it) }
            else -> null
        }
        if (!text.isNullOrBlank()) vm.importAndAnalyse(text)
    }

    @Suppress("DEPRECATION")
    private fun streamUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    fun readUri(uri: Uri): String? = runCatching {
        contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
    }.getOrNull()
}

@Composable
private fun App(vm: ReviewViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    when (val s = state) {
        UiState.Input -> HomeScreen(vm)
        is UiState.Analysing -> {
            BackHandler { vm.cancel() }
            AnalysingScreen(s, onCancel = vm::cancel)
        }
        is UiState.Done -> {
            BackHandler { vm.newGame() }
            ReviewScreen(s.report, onNewGame = vm::newGame)
        }
    }
}
