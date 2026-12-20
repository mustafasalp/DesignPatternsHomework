package com.puzzlequest.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.puzzlequest.data.sqlite.PuzzleDbHelper
import com.puzzlequest.data.sqlite.SqliteGameRepository
import com.puzzlequest.domain.adapter.ManualEntryCodeAdapter
import com.puzzlequest.domain.engine.GameEngine
import com.puzzlequest.domain.model.ClueEntry
import com.puzzlequest.domain.model.SessionStatus
import com.puzzlequest.domain.model.TaskStatus
import com.puzzlequest.domain.seed.DefaultScenarioFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented SQLite persistence tests verifying Mandatory Acceptance Check #5:
 * App restart restores completed/active tasks, wrong attempts, revealed hints,
 * clue journal entries, and earned scores from SQLite.
 */
@RunWith(AndroidJUnit4::class)
class SqlitePersistenceTest {

    private val testDbName = "test_puzzle_quest.db"

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(testDbName)
    }

    @After
    fun tearDown() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(testDbName)
    }

    @Test
    fun acceptance5_appRestartRestoresProgressHintsCluesWrongAttemptsAndScore() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scenario = DefaultScenarioFactory.createDefaultScenario()

        // First app lifecycle
        var time = 10_000L
        val repo1 = SqliteGameRepository(PuzzleDbHelper(context, testDbName))
        val engine1 = GameEngine(scenario, repo1, clock = { time++ })

        val session = engine1.startNewSession(playerName = "Mustafa")
        assertTrue(engine1.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T1")).success)
        assertTrue(engine1.requestHint(session.sessionId, "T1", 0).success)
        assertTrue(engine1.requestHint(session.sessionId, "T1", 0).success) // repeated -> no extra penalty
        assertFalse(engine1.submitAnswer(session.sessionId, "T1", "A").success) // 1 wrong attempt
        assertTrue(engine1.submitAnswer(session.sessionId, "T1", "C").success) // 100 - 10 - 5 = 85

        // Start T2, reveal hint 1, record 1 wrong attempt, leave IN_PROGRESS
        assertTrue(engine1.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T2")).success)
        assertTrue(engine1.requestHint(session.sessionId, "T2", 1).success)
        assertFalse(engine1.submitAnswer(session.sessionId, "T2", "WRONG").success)
        repo1.close()

        // Simulate full app restart with brand-new helper, repository, and engine instances
        val repo2 = SqliteGameRepository(PuzzleDbHelper(context, testDbName))
        try {
            val engine2 = GameEngine(scenario, repo2)
            val restoredSession = engine2.getActiveSession()
            assertNotNull(restoredSession)
            assertEquals(session.sessionId, restoredSession!!.sessionId)
            assertEquals(85, restoredSession.totalScore)

            val snap = engine2.getSessionSnapshot(restoredSession.sessionId)!!
            assertEquals(85, snap.totalScore)

            val t1 = snap.progressByTaskId["T1"]!!
            assertEquals(TaskStatus.COMPLETED, t1.status)
            assertEquals(85, t1.awardedScore)
            assertEquals(1, t1.wrongAttempts)
            assertEquals(setOf(0), snap.usedHintsByTaskId["T1"])

            val t2 = snap.progressByTaskId["T2"]!!
            assertEquals(TaskStatus.IN_PROGRESS, t2.status)
            assertEquals(1, t2.wrongAttempts)
            assertEquals(setOf(1), snap.usedHintsByTaskId["T2"])

            assertEquals(TaskStatus.READY, snap.progressByTaskId["T3"]?.status)
            assertEquals(TaskStatus.LOCKED, snap.progressByTaskId["T4"]?.status)
            assertEquals(TaskStatus.LOCKED, snap.progressByTaskId["T5"]?.status)

            assertEquals(1, snap.clueJournal.size)
            assertEquals("T1", snap.clueJournal.first().taskId)
        } finally {
            repo2.close()
        }
    }

    @Test
    fun atomicCompletion_rejectsDuplicateRewardAndNewSessionPreservesHistory() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scenario = DefaultScenarioFactory.createDefaultScenario()
        val repo = SqliteGameRepository(PuzzleDbHelper(context, testDbName))
        try {
            var time = 20_000L
            val engine = GameEngine(scenario, repo, clock = { time++ })

            val firstSession = engine.startNewSession(playerName = "Ilk Oyun")
            assertTrue(engine.activateStation(firstSession.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T1")).success)
            assertTrue(engine.submitAnswer(firstSession.sessionId, "T1", "C").success)

            // Direct duplicate atomic completion attempt must return false and never double score
            val duplicate = repo.completeTaskAtomically(
                sessionId = firstSession.sessionId,
                taskId = "T1",
                awardedScore = 100,
                clueEntry = ClueEntry("T1", "Dup", "Dup", time),
                unlockedTaskIds = emptyList(),
                scenarioCompleted = false,
                completedAt = time
            )
            assertFalse(duplicate)
            assertEquals(100, repo.calculateSessionScore(firstSession.sessionId))

            // Starting a new session resets progress and preserves previous session in history
            val secondSession = engine.startNewSession(playerName = "Ikinci Oyun")
            assertEquals(0, repo.calculateSessionScore(secondSession.sessionId))

            val history = engine.getSessionHistory()
            assertEquals(2, history.size)

            val archived = history.first { it.sessionId == firstSession.sessionId }
            assertEquals(SessionStatus.ARCHIVED, archived.status)
            assertEquals(100, archived.totalScore)
        } finally {
            repo.close()
        }
    }
}
