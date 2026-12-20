package com.puzzlequest.domain

import com.puzzlequest.domain.adapter.ManualEntryCodeAdapter
import com.puzzlequest.domain.engine.GameEngine
import com.puzzlequest.domain.model.TaskStatus
import com.puzzlequest.domain.observer.GameEvent
import com.puzzlequest.domain.observer.GameEventListener
import com.puzzlequest.domain.seed.DefaultScenarioFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies GoF State Pattern, Observer-after-persistence guarantee, Session history,
 * and Mandatory Acceptance Checks #1, #2, #3, and #4.
 */
class TaskStateAndAcceptanceTest {

    private fun createEngine(repo: InMemoryGameRepository = InMemoryGameRepository()): GameEngine {
        var fakeTime = 1_000L
        return GameEngine(
            scenario = DefaultScenarioFactory.createDefaultScenario(),
            repository = repo,
            clock = { fakeTime++ }
        )
    }

    @Test
    fun acceptance1_t2ThenT3_keepsT4LockedUntilBothCompleted() {
        val engine = createEngine()
        val session = engine.startNewSession()

        // Initially only T1 is READY; T2..T5 are LOCKED.
        val initial = engine.getSessionSnapshot(session.sessionId)!!
        assertEquals(TaskStatus.READY, initial.progressByTaskId["T1"]?.status)
        assertEquals(TaskStatus.LOCKED, initial.progressByTaskId["T2"]?.status)
        assertEquals(TaskStatus.LOCKED, initial.progressByTaskId["T3"]?.status)
        assertEquals(TaskStatus.LOCKED, initial.progressByTaskId["T4"]?.status)

        // Complete T1 -> T2 and T3 unlock, T4 remains LOCKED.
        assertTrue(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T1")).success)
        assertTrue(engine.submitAnswer(session.sessionId, "T1", "C").success)

        // Complete T2 first -> T4 MUST still remain LOCKED even when scanned/answered.
        assertTrue(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T2")).success)
        assertTrue(engine.submitAnswer(session.sessionId, "T2", "alfa").success)

        val lockedT4Scan = engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T4"))
        assertFalse(lockedT4Scan.success)
        assertEquals(listOf("T3"), lockedT4Scan.unmetPrerequisites)
        assertFalse(engine.submitAnswer(session.sessionId, "T4", "170").success)

        // Complete T3 -> T4 unlocks!
        assertTrue(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T3")).success)
        assertTrue(engine.submitAnswer(session.sessionId, "T3", "26").success)
        val afterBoth = engine.getSessionSnapshot(session.sessionId)!!
        assertEquals(TaskStatus.READY, afterBoth.progressByTaskId["T4"]?.status)
        assertTrue(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T4")).success)
    }

    @Test
    fun acceptance1_t3ThenT2_worksInReverseOrder() {
        val engine = createEngine()
        val session = engine.startNewSession()

        engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T1"))
        engine.submitAnswer(session.sessionId, "T1", "C")

        // Solve T3 before T2.
        assertTrue(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T3")).success)
        assertTrue(engine.submitAnswer(session.sessionId, "T3", "26").success)

        val lockedT4Scan = engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T4"))
        assertFalse(lockedT4Scan.success)
        assertEquals(listOf("T2"), lockedT4Scan.unmetPrerequisites)

        // Solve T2 -> T4 unlocks.
        assertTrue(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T2")).success)
        assertTrue(engine.submitAnswer(session.sessionId, "T2", "ALFA").success)
        assertTrue(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T4")).success)
    }

    @Test
    fun acceptance2_wrongAnswersDoNotCompleteAndInvalidCodesDoNotChangeProgress() {
        val engine = createEngine()
        val session = engine.startNewSession()

        // Invalid, wrong-scenario, and unknown codes must not modify score or wrong attempts.
        assertFalse(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("BAD_CODE")).success)
        assertFalse(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S9:T1")).success)
        assertFalse(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T99")).success)

        val afterBadCodes = engine.getSessionSnapshot(session.sessionId)!!
        assertEquals(0, afterBadCodes.totalScore)
        assertEquals(0, afterBadCodes.progressByTaskId["T1"]?.wrongAttempts)
        assertEquals(TaskStatus.READY, afterBadCodes.progressByTaskId["T1"]?.status)

        // Answering before starting is rejected.
        assertFalse(engine.submitAnswer(session.sessionId, "T1", "C").success)

        // Start T1 and submit two wrong answers.
        assertTrue(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T1")).success)
        assertFalse(engine.submitAnswer(session.sessionId, "T1", "A").success)
        assertFalse(engine.submitAnswer(session.sessionId, "T1", "B").success)

        val duringT1 = engine.getSessionSnapshot(session.sessionId)!!
        assertEquals(TaskStatus.IN_PROGRESS, duringT1.progressByTaskId["T1"]?.status)
        assertEquals(2, duringT1.progressByTaskId["T1"]?.wrongAttempts)
        assertEquals(0, duringT1.totalScore)

        // Invalid QR scan while IN_PROGRESS must preserve progress and wrongAttempts.
        assertFalse(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("NOPE")).success)
        assertTrue(engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T1")).success)
        val afterRescan = engine.getSessionSnapshot(session.sessionId)!!
        assertEquals(2, afterRescan.progressByTaskId["T1"]?.wrongAttempts)
    }

    @Test
    fun acceptance3_reopeningSameHintDoesNotApplyExtraPenalty() {
        val engine = createEngine()
        val session = engine.startNewSession()

        // Hint requested before starting task must be rejected.
        assertFalse(engine.requestHint(session.sessionId, "T1", 0).success)

        engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T1"))

        // Open hint 0 twice -> only 1 distinct hint penalty (-10).
        val firstHint = engine.requestHint(session.sessionId, "T1", 0)
        val repeatedHint = engine.requestHint(session.sessionId, "T1", 0)
        assertTrue(firstHint.success)
        assertTrue(repeatedHint.success)
        assertEquals(firstHint.hintText, repeatedHint.hintText)

        // 2 wrong answers (-10) + 1 distinct hint (-10) = 80 points.
        engine.submitAnswer(session.sessionId, "T1", "A")
        engine.submitAnswer(session.sessionId, "T1", "D")
        val done = engine.submitAnswer(session.sessionId, "T1", "C")
        assertTrue(done.success)
        assertEquals(80, done.awardedScore)
        assertEquals(80, engine.getSessionSnapshot(session.sessionId)!!.totalScore)

        // Re-viewing already unlocked hint after completion applies zero penalty.
        assertTrue(engine.requestHint(session.sessionId, "T1", 0).success)
        assertFalse(engine.requestHint(session.sessionId, "T1", 1).success)
        assertEquals(80, engine.getSessionSnapshot(session.sessionId)!!.totalScore)
    }

    @Test
    fun acceptance4_repeatedCorrectAnswersAndScansNeverAwardDuplicatePoints() {
        val engine = createEngine()
        val session = engine.startNewSession()

        engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T1"))
        assertEquals(100, engine.submitAnswer(session.sessionId, "T1", "C").awardedScore)

        val repeatScan = engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T1"))
        val repeatAnswer = engine.submitAnswer(session.sessionId, "T1", "C")
        assertTrue(repeatScan.alreadyCompleted)
        assertTrue(repeatAnswer.alreadyCompleted)
        assertEquals(100, engine.getSessionSnapshot(session.sessionId)!!.totalScore)

        // Complete all remaining tasks cleanly -> max score 500.
        engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T2"))
        engine.submitAnswer(session.sessionId, "T2", "ALFA")
        engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T3"))
        engine.submitAnswer(session.sessionId, "T3", "26")
        engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T4"))
        engine.submitAnswer(session.sessionId, "T4", "170")
        engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T5"))
        engine.submitAnswer(session.sessionId, "T5", "final")

        val finalSnapshot = engine.getSessionSnapshot(session.sessionId)!!
        assertEquals(500, finalSnapshot.totalScore)
        assertEquals(5, finalSnapshot.clueJournal.size)
        assertEquals(1f, finalSnapshot.groupSummaries[0].ratio, 0.0001f)
        assertEquals(1f, finalSnapshot.groupSummaries[1].ratio, 0.0001f)
    }

    @Test
    fun observer_publishesTaskCompletedOnlyAfterSuccessfulPersistence() {
        val repo = InMemoryGameRepository()
        val engine = createEngine(repo)
        val receivedEvents = mutableListOf<GameEvent>()
        var scoreSeenInsideListener: Int? = null

        engine.eventPublisher.subscribe(object : GameEventListener {
            override fun onGameEvent(event: GameEvent) {
                receivedEvents.add(event)
                if (event is GameEvent.TaskCompleted) {
                    scoreSeenInsideListener = repo.calculateSessionScore(event.sessionId)
                }
            }
        })

        val session = engine.startNewSession()
        engine.activateStation(session.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T1"))

        // Simulate atomic DB failure -> NO TaskCompleted event may be published.
        repo.failNextAtomicCompletion = true
        val failedResult = engine.submitAnswer(session.sessionId, "T1", "C")
        assertFalse(failedResult.success)
        assertTrue(receivedEvents.none { it is GameEvent.TaskCompleted })

        // Now allow persistence -> TaskCompleted fires AFTER DB already holds score 100.
        val okResult = engine.submitAnswer(session.sessionId, "T1", "C")
        assertTrue(okResult.success)
        assertEquals(1, receivedEvents.count { it is GameEvent.TaskCompleted })
        assertEquals(100, scoreSeenInsideListener)
    }

    @Test
    fun newSession_resetsProgressAndPreservesPreviousSessionInHistory() {
        val engine = createEngine()
        val first = engine.startNewSession(playerName = "Oyuncu-1")
        engine.activateStation(first.sessionId, ManualEntryCodeAdapter("PUZZLE:S1:T1"))
        engine.submitAnswer(first.sessionId, "T1", "C")

        val second = engine.startNewSession(playerName = "Oyuncu-2")
        val secondSnap = engine.getSessionSnapshot(second.sessionId)!!
        assertEquals(0, secondSnap.totalScore)
        assertEquals(TaskStatus.READY, secondSnap.progressByTaskId["T1"]?.status)

        val history = engine.getSessionHistory()
        assertEquals(2, history.size)
        val archivedFirst = history.find { it.sessionId == first.sessionId }
        assertNotNull(archivedFirst)
        assertEquals(100, archivedFirst?.totalScore)
    }
}
