package com.puzzlequest.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.puzzlequest.data.sqlite.PuzzleDbHelper
import com.puzzlequest.data.sqlite.SqliteGameRepository
import com.puzzlequest.domain.adapter.ManualEntryCodeAdapter
import com.puzzlequest.domain.adapter.StationCodeSource
import com.puzzlequest.domain.engine.GameEngine
import com.puzzlequest.domain.model.GameActionResult
import com.puzzlequest.domain.observer.GameEvent
import com.puzzlequest.domain.observer.GameEventListener
import com.puzzlequest.domain.seed.DefaultScenarioFactory
import com.puzzlequest.ui.state.FeedbackBanner
import com.puzzlequest.ui.state.FeedbackType
import com.puzzlequest.ui.state.GameUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * MVVM ViewModel acting as a GoF Observer ([GameEventListener]) on [GameEngine.eventPublisher].
 *
 * Strictly separates UI state from domain rules:
 * - Delegates all actions to [GameEngine].
 * - Never calculates or awards points independently.
 * - Refreshes [uiState] from persisted repository state after domain events fire.
 */
class GameViewModel(
    private val engine: GameEngine,
    private val onClose: () -> Unit = {}
) : ViewModel(), GameEventListener {

    private val _uiState = MutableStateFlow(
        GameUiState(
            isLoading = true,
            scenario = engine.scenario
        )
    )
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    init {
        engine.eventPublisher.subscribe(this)
        refresh()
    }

    override fun onGameEvent(event: GameEvent) {
        val banner = when (event) {
            is GameEvent.SessionStarted -> FeedbackBanner(
                message = "Yeni oyun oturumu başlatıldı. T1 görevi hazır!",
                type = FeedbackType.INFO
            )

            is GameEvent.TaskStarted -> FeedbackBanner(
                message = if (event.alreadyInProgress) {
                    "${event.taskId} görevi devam ediyor; ilerlemeniz korundu."
                } else {
                    "${event.taskId} görevi başlatıldı!"
                },
                type = if (event.alreadyInProgress) FeedbackType.INFO else FeedbackType.SUCCESS
            )

            is GameEvent.HintRevealed -> FeedbackBanner(
                message = if (event.isNewHint) {
                    "${event.taskId}: İpucu ${event.hintIndex + 1} açıldı (-10 puan)."
                } else {
                    "${event.taskId}: İpucu ${event.hintIndex + 1} tekrar görüntülendi (ek ceza yok)."
                },
                type = FeedbackType.INFO
            )

            is GameEvent.WrongAnswerRecorded -> FeedbackBanner(
                message = "${event.taskId}: Yanlış cevap (Toplam yanlış: ${event.wrongAttempts}).",
                type = FeedbackType.WARNING
            )

            is GameEvent.TaskCompleted -> {
                val unlockText = if (event.unlockedTaskIds.isNotEmpty()) {
                    " Açılan görevler: ${event.unlockedTaskIds.joinToString(", ")}."
                } else {
                    ""
                }
                FeedbackBanner(
                    message = "${event.taskId} tamamlandı! +${event.awardedScore} puan.$unlockText",
                    type = FeedbackType.SUCCESS
                )
            }

            is GameEvent.ScenarioCompleted -> FeedbackBanner(
                message = "Tebrikler! Tüm görevler tamamlandı (${event.totalScore}/${event.maxScore} puan).",
                type = FeedbackType.SUCCESS
            )

            is GameEvent.InvalidStationCode -> FeedbackBanner(
                message = event.reason,
                type = FeedbackType.ERROR
            )
        }

        _uiState.update { current -> current.copy(feedback = banner) }
        refresh()
    }

    fun refresh() {
        runCatching {
            val activeSession = engine.getActiveSession()
            val history = engine.getSessionHistory()
            val snapshotSessionId = activeSession?.sessionId ?: history.firstOrNull()?.sessionId
            val snapshot = snapshotSessionId?.let { engine.getSessionSnapshot(it) }

            _uiState.update { current ->
                current.copy(
                    isLoading = false,
                    scenario = engine.scenario,
                    activeSession = activeSession,
                    snapshot = snapshot,
                    sessionHistory = history,
                    errorMessage = null
                )
            }
        }.onFailure { throwable ->
            _uiState.update { current ->
                current.copy(
                    isLoading = false,
                    errorMessage = "Veriler yüklenirken bir hata oluştu: ${throwable.message ?: "Bilinmeyen hata"}"
                )
            }
        }
    }

    fun startNewGame(playerName: String = "Oyuncu"): String {
        val session = engine.startNewSession(playerName)
        refresh()
        return session.sessionId
    }

    fun resumeActiveGame(): Boolean {
        refresh()
        return _uiState.value.activeSession != null
    }

    fun activateStation(codeSource: StationCodeSource): GameActionResult {
        val sessionId = _uiState.value.activeSession?.sessionId
            ?: run {
                val result = GameActionResult(
                    success = false,
                    message = "Aktif oyun oturumu yok. Lütfen önce yeni bir oyun başlatın."
                )
                _uiState.update {
                    it.copy(feedback = FeedbackBanner(result.message, FeedbackType.WARNING))
                }
                return result
            }

        val result = engine.activateStation(sessionId, codeSource)
        if (result.success && result.taskId != null) {
            _uiState.update {
                it.copy(
                    lastActivatedTaskId = result.taskId,
                    feedback = FeedbackBanner(result.message, FeedbackType.SUCCESS)
                )
            }
        } else if (!result.success) {
            _uiState.update {
                it.copy(feedback = FeedbackBanner(result.message, FeedbackType.ERROR))
            }
        }
        refresh()
        return result
    }

    fun activateManualCode(rawCode: String): GameActionResult {
        return activateStation(ManualEntryCodeAdapter(rawCode))
    }

    fun submitAnswer(taskId: String, answerInput: String): GameActionResult {
        val sessionId = _uiState.value.activeSession?.sessionId
            ?: run {
                val result = GameActionResult(
                    success = false,
                    message = "Aktif oyun oturumu bulunamadı."
                )
                _uiState.update {
                    it.copy(feedback = FeedbackBanner(result.message, FeedbackType.WARNING))
                }
                return result
            }

        val result = engine.submitAnswer(sessionId, taskId, answerInput)
        if (!result.success && result.unmetPrerequisites.isNotEmpty()) {
            _uiState.update {
                it.copy(feedback = FeedbackBanner(result.message, FeedbackType.ERROR))
            }
        } else if (result.alreadyCompleted) {
            _uiState.update {
                it.copy(feedback = FeedbackBanner(result.message, FeedbackType.INFO))
            }
        } else if (!result.success) {
            _uiState.update {
                it.copy(feedback = FeedbackBanner(result.message, FeedbackType.WARNING))
            }
        }
        refresh()
        return result
    }

    fun requestHint(taskId: String, hintIndex: Int): GameActionResult {
        val sessionId = _uiState.value.activeSession?.sessionId
            ?: run {
                val result = GameActionResult(
                    success = false,
                    message = "Aktif oyun oturumu bulunamadı."
                )
                _uiState.update {
                    it.copy(feedback = FeedbackBanner(result.message, FeedbackType.WARNING))
                }
                return result
            }

        val result = engine.requestHint(sessionId, taskId, hintIndex)
        if (!result.success) {
            _uiState.update {
                it.copy(feedback = FeedbackBanner(result.message, FeedbackType.WARNING))
            }
        }
        refresh()
        return result
    }

    fun dismissFeedback() {
        _uiState.update { it.copy(feedback = null) }
    }

    fun consumeLastActivatedTask() {
        _uiState.update { it.copy(lastActivatedTaskId = null) }
    }

    override fun onCleared() {
        engine.eventPublisher.unsubscribe(this)
        onClose()
        super.onCleared()
    }
}

class GameViewModelFactory(context: Context) : ViewModelProvider.Factory {
    private val appContext = context.applicationContext

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(GameViewModel::class.java)) {
            val scenario = DefaultScenarioFactory.createDefaultScenario()
            val repository = SqliteGameRepository(PuzzleDbHelper(appContext))
            val engine = GameEngine(
                scenario = scenario,
                repository = repository
            )
            return GameViewModel(
                engine = engine,
                onClose = { repository.close() }
            ) as T
        }
        throw IllegalArgumentException("Bilinmeyen ViewModel sınıfı: ${modelClass.name}")
    }
}
