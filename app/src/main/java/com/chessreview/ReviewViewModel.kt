package com.chessreview

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chessreview.core.GameAnalyzer
import com.chessreview.core.GameReport
import com.chessreview.core.OpeningBook
import com.chessreview.core.PgnException
import com.chessreview.core.PgnParser
import com.chessreview.core.UciEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class Depth(val label: String, val value: Int) {
    FAST("Rapide", 12), NORMAL("Normal", 15), DEEP("Profond", 18)
}

sealed interface UiState {
    data object Input : UiState
    data class Analysing(val done: Int, val total: Int, val white: String, val black: String) : UiState
    data class Done(val report: GameReport) : UiState
}

class ReviewViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow<UiState>(UiState.Input)
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _pgn = MutableStateFlow("")
    val pgn: StateFlow<String> = _pgn.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _depth = MutableStateFlow(Depth.NORMAL)
    val depth: StateFlow<Depth> = _depth.asStateFlow()

    private var job: Job? = null

    private val book: OpeningBook by lazy {
        runCatching { app.assets.open("openings.tsv").use { OpeningBook.load(it) } }
            .getOrDefault(OpeningBook.EMPTY)
    }

    fun setPgn(text: String) { _pgn.value = text; _error.value = null }
    fun setDepth(d: Depth) { _depth.value = d }
    fun clearError() { _error.value = null }

    /** Reçoit un PGN venant d'un partage ou d'un fichier et lance l'analyse. */
    fun importAndAnalyse(text: String) {
        if (_state.value is UiState.Analysing) return
        setPgn(text)
        analyse()
    }

    fun analyse() {
        val text = _pgn.value
        val game = try {
            PgnParser.parse(text)
        } catch (e: PgnException) {
            _error.value = e.message; return
        } catch (e: Exception) {
            _error.value = "PGN illisible : ${e.message}"; return
        }
        val engineFile = File(getApplication<Application>().applicationInfo.nativeLibraryDir, "libstockfish.so")
        if (!engineFile.exists()) {
            _error.value = "Moteur Stockfish introuvable sur cet appareil (téléphone ARM 64 bits requis)."
            return
        }
        val depth = _depth.value.value
        _state.value = UiState.Analysing(0, game.moves.size + 1, game.white, game.black)
        job = viewModelScope.launch {
            try {
                val report = withContext(Dispatchers.Default) {
                    val threads = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)
                    UciEngine(engineFile, threads = threads, hashMb = 64).use { engine ->
                        GameAnalyzer(engine, book).analyse(
                            game, depth,
                            onProgress = { done, total ->
                                _state.value = UiState.Analysing(done, total, game.white, game.black)
                            },
                            isCancelled = { !isActive },
                        )
                    }
                }
                _state.value = UiState.Done(report)
            } catch (e: InterruptedException) {
                _state.value = UiState.Input
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.value = UiState.Input
                throw e
            } catch (e: Exception) {
                _state.value = UiState.Input
                _error.value = "L'analyse a échoué : ${e.message}"
            }
        }
    }

    fun cancel() {
        job?.cancel()
        _state.value = UiState.Input
    }

    fun newGame() {
        job?.cancel()
        _state.value = UiState.Input
    }
}
