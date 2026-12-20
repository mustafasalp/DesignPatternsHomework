package com.puzzlequest.ui

import com.puzzlequest.domain.InMemoryGameRepository
import com.puzzlequest.domain.engine.GameEngine
import com.puzzlequest.domain.model.SessionStatus
import com.puzzlequest.domain.model.TaskStatus
import com.puzzlequest.domain.seed.DefaultScenarioFactory
import com.puzzlequest.ui.viewmodel.GameViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests verifying MVVM [GameViewModel] state updates via Observer events.
 */
class GameViewModelTest {

    @Test
    fun fullUserFlow_updatesUiStateAndPreservesSessionHistory() {
        var fakeTime = 5_000L
        val engine = GameEngine(
            scenario = DefaultScenarioFactory.createDefaultScenario(),
            repository = InMemoryGameRepository(),
            clock = { fakeTime++ }
        )
        val viewModel = GameViewModel(engine)

        assertNull(viewModel.uiState.value.activeSession)
        assertEquals(false, viewModel.uiState.value.isLoading)

        val firstSessionId = viewModel.startNewGame("Mustafa")
        assertNotNull(viewModel.uiState.value.activeSession)
        assertEquals(0, viewModel.uiState.value.snapshot?.totalScore)

        val startResult = viewModel.activateManualCode("PUZZLE:S1:T1")
        assertTrue(startResult.success)
        assertEquals("T1", viewModel.uiState.value.lastActivatedTaskId)
        viewModel.consumeLastActivatedTask()
        assertNull(viewModel.uiState.value.lastActivatedTaskId)

        assertTrue(viewModel.requestHint("T1", 0).success)
        assertTrue(viewModel.submitAnswer("T1", "C").success)

        val snapAfterT1 = viewModel.uiState.value.snapshot!!
        assertEquals(90, snapAfterT1.totalScore)
        assertEquals(1, snapAfterT1.clueJournal.size)
        assertEquals(TaskStatus.READY, snapAfterT1.progressByTaskId["T2"]?.status)
        assertEquals(TaskStatus.READY, snapAfterT1.progressByTaskId["T3"]?.status)
        assertEquals(TaskStatus.LOCKED, snapAfterT1.progressByTaskId["T4"]?.status)

        // Start a second game -> resets active progress and archives first session
        viewModel.startNewGame("Yeni Oyuncu")
        assertEquals(0, viewModel.uiState.value.snapshot?.totalScore)
        assertEquals(2, viewModel.uiState.value.sessionHistory.size)
        val archived = viewModel.uiState.value.sessionHistory.first { it.sessionId == firstSessionId }
        assertEquals(SessionStatus.ARCHIVED, archived.status)
        assertEquals(90, archived.totalScore)
    }
}
