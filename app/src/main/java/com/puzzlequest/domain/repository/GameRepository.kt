package com.puzzlequest.domain.repository

import com.puzzlequest.domain.model.ClueEntry
import com.puzzlequest.domain.model.GameSession
import com.puzzlequest.domain.model.TaskProgress
import com.puzzlequest.domain.model.TaskStatus

/**
 * Repository Pattern — Persistence abstraction for the domain layer (DIP).
 *
 * Concrete implementations live in the data layer (e.g. SqliteGameRepository)
 * and in unit tests (InMemoryGameRepository).
 */

 // Veritabanı işlemleri ile, Bussines Logic'i ayıran arayüz.
interface GameRepository {
    /**
     * Creates a new ACTIVE session with initial task progress rows.
     * Any previously active session is preserved in session history as ARCHIVED.
     */
    fun createSession(
        sessionId: String,
        scenarioId: String,
        playerName: String,
        initialProgress: List<TaskProgress>,
        startedAt: Long
    ): GameSession

    fun getActiveSession(): GameSession?
    fun getSessionById(sessionId: String): GameSession?
    fun getSessionHistory(): List<GameSession>

    fun getTaskProgressMap(sessionId: String): Map<String, TaskProgress>
    fun getUsedHints(sessionId: String, taskId: String): Set<Int>
    fun getAllUsedHints(sessionId: String): Map<String, Set<Int>>
    fun getClueJournal(sessionId: String): List<ClueEntry>

    /** Computes session total score exclusively from persisted completed task scores. */
    fun calculateSessionScore(sessionId: String): Int

    fun updateTaskStatus(sessionId: String, taskId: String, status: TaskStatus): Boolean
    fun recordWrongAttempt(sessionId: String, taskId: String): Int?

    /** Records a revealed hint idempotently. Returns true only if inserted for the first time. */
    fun recordHintIfNew(sessionId: String, taskId: String, hintIndex: Int, revealedAt: Long): Boolean

    /**
     * Atomically marks the task COMPLETED with its score, inserts its discovered clue entry,
     * transitions newly unlocked prerequisite-free tasks from LOCKED to READY, and marks the
     * session COMPLETED when [scenarioCompleted] is true.
     *
     * Returns false without modifying state if the task was already COMPLETED or persistence fails.
     */
    fun completeTaskAtomically(
        sessionId: String,
        taskId: String,
        awardedScore: Int,
        clueEntry: ClueEntry,
        unlockedTaskIds: List<String>,
        scenarioCompleted: Boolean,
        completedAt: Long
    ): Boolean
}
