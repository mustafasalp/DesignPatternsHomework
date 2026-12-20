package com.puzzlequest.domain

import com.puzzlequest.domain.model.ClueEntry
import com.puzzlequest.domain.model.GameSession
import com.puzzlequest.domain.model.SessionStatus
import com.puzzlequest.domain.model.TaskProgress
import com.puzzlequest.domain.model.TaskStatus
import com.puzzlequest.domain.repository.GameRepository

/**
 * Pure Kotlin in-memory [GameRepository] for fast JVM unit tests.
 * Mirrors the exact invariants enforced by SqliteGameRepository.
 */
class InMemoryGameRepository : GameRepository {
    private val sessions = linkedMapOf<String, GameSession>()
    private val progressBySession = mutableMapOf<String, MutableMap<String, TaskProgress>>()
    private val usedHintsBySession = mutableMapOf<String, MutableMap<String, MutableSet<Int>>>()
    private val cluesBySession = mutableMapOf<String, MutableMap<String, ClueEntry>>()

    /** Test hook to simulate a persistence failure during atomic task completion. */
    var failNextAtomicCompletion: Boolean = false

    override fun createSession(
        sessionId: String,
        scenarioId: String,
        playerName: String,
        initialProgress: List<TaskProgress>,
        startedAt: Long
    ): GameSession {
        // Archive any existing ACTIVE session so previous results stay in history.
        sessions.entries
            .filter { it.value.status == SessionStatus.ACTIVE }
            .forEach { (id, active) ->
                sessions[id] = active.copy(status = SessionStatus.ARCHIVED)
            }

        val session = GameSession(
            sessionId = sessionId,
            scenarioId = scenarioId,
            playerName = playerName,
            status = SessionStatus.ACTIVE,
            startedAt = startedAt,
            totalScore = 0,
            completedTaskCount = 0,
            totalTaskCount = initialProgress.size
        )
        sessions[sessionId] = session
        progressBySession[sessionId] = initialProgress.associateBy { it.taskId }.toMutableMap()
        usedHintsBySession[sessionId] = mutableMapOf()
        cluesBySession[sessionId] = linkedMapOf()
        return session
    }

    override fun getActiveSession(): GameSession? {
        return sessions.values.lastOrNull { it.status == SessionStatus.ACTIVE }?.let { enrich(it) }
    }

    override fun getSessionById(sessionId: String): GameSession? {
        return sessions[sessionId]?.let { enrich(it) }
    }

    override fun getSessionHistory(): List<GameSession> {
        return sessions.values
            .sortedByDescending { it.startedAt }
            .map { enrich(it) }
    }

    override fun getTaskProgressMap(sessionId: String): Map<String, TaskProgress> {
        return progressBySession[sessionId]?.toMap().orEmpty()
    }

    override fun getUsedHints(sessionId: String, taskId: String): Set<Int> {
        return usedHintsBySession[sessionId]?.get(taskId)?.toSet().orEmpty()
    }

    override fun getAllUsedHints(sessionId: String): Map<String, Set<Int>> {
        return usedHintsBySession[sessionId]
            ?.mapValues { (_, set) -> set.toSet() }
            .orEmpty()
    }

    override fun getClueJournal(sessionId: String): List<ClueEntry> {
        return cluesBySession[sessionId]?.values?.toList().orEmpty()
    }

    override fun calculateSessionScore(sessionId: String): Int {
        return progressBySession[sessionId]
            ?.values
            ?.filter { it.status == TaskStatus.COMPLETED }
            ?.sumOf { it.awardedScore }
            ?: 0
    }

    override fun updateTaskStatus(sessionId: String, taskId: String, status: TaskStatus): Boolean {
        val map = progressBySession[sessionId] ?: return false
        val existing = map[taskId] ?: return false
        map[taskId] = existing.copy(status = status)
        return true
    }

    override fun recordWrongAttempt(sessionId: String, taskId: String): Int? {
        val map = progressBySession[sessionId] ?: return null
        val existing = map[taskId] ?: return null
        val updatedCount = existing.wrongAttempts + 1
        map[taskId] = existing.copy(wrongAttempts = updatedCount)
        return updatedCount
    }

    override fun recordHintIfNew(
        sessionId: String,
        taskId: String,
        hintIndex: Int,
        revealedAt: Long
    ): Boolean {
        val taskHints = usedHintsBySession[sessionId]?.getOrPut(taskId) { mutableSetOf() }
            ?: return false
        return taskHints.add(hintIndex)
    }

    override fun completeTaskAtomically(
        sessionId: String,
        taskId: String,
        awardedScore: Int,
        clueEntry: ClueEntry,
        unlockedTaskIds: List<String>,
        scenarioCompleted: Boolean,
        completedAt: Long
    ): Boolean {
        if (failNextAtomicCompletion) {
            failNextAtomicCompletion = false
            return false
        }

        val session = sessions[sessionId] ?: return false
        val progressMap = progressBySession[sessionId] ?: return false
        val current = progressMap[taskId] ?: return false

        // Reject duplicate completion / duplicate reward.
        if (current.status == TaskStatus.COMPLETED) {
            return false
        }

        progressMap[taskId] = current.copy(
            status = TaskStatus.COMPLETED,
            awardedScore = awardedScore,
            completedAt = completedAt
        )

        cluesBySession[sessionId]?.putIfAbsent(taskId, clueEntry)

        for (unlockId in unlockedTaskIds) {
            val lockedProgress = progressMap[unlockId]
            if (lockedProgress != null && lockedProgress.status == TaskStatus.LOCKED) {
                progressMap[unlockId] = lockedProgress.copy(status = TaskStatus.READY)
            }
        }

        if (scenarioCompleted) {
            sessions[sessionId] = session.copy(
                status = SessionStatus.COMPLETED,
                completedAt = completedAt
            )
        }
        return true
    }

    private fun enrich(session: GameSession): GameSession {
        val progress = progressBySession[session.sessionId].orEmpty()
        return session.copy(
            totalScore = calculateSessionScore(session.sessionId),
            completedTaskCount = progress.values.count { it.status == TaskStatus.COMPLETED },
            totalTaskCount = progress.size
        )
    }
}
