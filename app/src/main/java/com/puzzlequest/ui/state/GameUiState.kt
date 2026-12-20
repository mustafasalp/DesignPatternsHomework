package com.puzzlequest.ui.state

import com.puzzlequest.domain.model.GameSession
import com.puzzlequest.domain.model.Scenario
import com.puzzlequest.domain.model.SessionSnapshot

enum class FeedbackType {
    INFO,
    SUCCESS,
    WARNING,
    ERROR
}

data class FeedbackBanner(
    val message: String,
    val type: FeedbackType,
    val id: Long = System.nanoTime()
)

data class GameUiState(
    val isLoading: Boolean = true,
    val scenario: Scenario? = null,
    val activeSession: GameSession? = null,
    val snapshot: SessionSnapshot? = null,
    val sessionHistory: List<GameSession> = emptyList(),
    val feedback: FeedbackBanner? = null,
    val errorMessage: String? = null,
    val lastActivatedTaskId: String? = null
)
