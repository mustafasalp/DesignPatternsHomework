package com.puzzlequest.domain.engine

import com.puzzlequest.domain.adapter.StationCodeParseResult
import com.puzzlequest.domain.adapter.StationCodeSource
import com.puzzlequest.domain.model.ClueEntry
import com.puzzlequest.domain.model.GameActionResult
import com.puzzlequest.domain.model.GameSession
import com.puzzlequest.domain.model.GroupProgressSummary
import com.puzzlequest.domain.model.Scenario
import com.puzzlequest.domain.model.SessionSnapshot
import com.puzzlequest.domain.model.TaskProgress
import com.puzzlequest.domain.model.TaskStatus
import com.puzzlequest.domain.observer.GameEvent
import com.puzzlequest.domain.observer.GameEventPublisher
import com.puzzlequest.domain.repository.GameRepository
import com.puzzlequest.domain.state.StateTransitionResult
import com.puzzlequest.domain.state.TaskStateContext
import com.puzzlequest.domain.state.TaskStateFactory
import com.puzzlequest.domain.strategy.AnswerValidatorRegistry
import com.puzzlequest.domain.strategy.ScoringStrategy
import com.puzzlequest.domain.strategy.StandardScoringStrategy
import java.util.UUID

/**
 * Core application service orchestrating all domain patterns:
 * - Builder-constructed [Scenario]
 * - Composite [com.puzzlequest.domain.composite.TaskGroup] progress summaries
 * - Adapter [StationCodeSource] station activation
 * - State [com.puzzlequest.domain.state.TaskState] rule enforcement
 * - Strategy [AnswerValidatorRegistry] & [ScoringStrategy]
 * - Observer [GameEventPublisher] (events emitted ONLY after successful persistence)
 * - Repository [GameRepository] for persistence
 */
class GameEngine(
    val scenario: Scenario,
    private val repository: GameRepository,
    val eventPublisher: GameEventPublisher = GameEventPublisher(),
    private val validatorRegistry: AnswerValidatorRegistry = AnswerValidatorRegistry(),
    private val scoringStrategy: ScoringStrategy = StandardScoringStrategy(),
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    fun startNewSession(playerName: String = "Oyuncu"): GameSession {
        val now = clock()
        val sessionId = UUID.randomUUID().toString()
        val normalizedPlayer = playerName.trim().ifEmpty { "Oyuncu" }

        val initialProgress = scenario.orderedTasks.map { task ->
            val initialStatus = if (task.prerequisiteTaskIds.isEmpty()) {
                TaskStatus.READY
            } else {
                TaskStatus.LOCKED
            }
            TaskProgress(
                taskId = task.id,
                status = initialStatus,
                wrongAttempts = 0,
                awardedScore = 0,
                completedAt = null
            )
        }

        val session = repository.createSession(
            sessionId = sessionId,
            scenarioId = scenario.id,
            playerName = normalizedPlayer,
            initialProgress = initialProgress,
            startedAt = now
        )

        eventPublisher.publish(
            GameEvent.SessionStarted(
                sessionId = session.sessionId,
                scenarioId = scenario.id,
                timestamp = now
            )
        )
        return session
    }

    fun getActiveSession(): GameSession? = repository.getActiveSession()

    fun getSessionHistory(): List<GameSession> = repository.getSessionHistory()

    fun getSessionSnapshot(sessionId: String): SessionSnapshot? {
        val session = repository.getSessionById(sessionId) ?: return null
        val progressMap = repository.getTaskProgressMap(sessionId)
        val usedHintsMap = repository.getAllUsedHints(sessionId)
        val clues = repository.getClueJournal(sessionId)
        val totalScore = repository.calculateSessionScore(sessionId)

        // Composite pattern: calculate completion per group uniformly.
        val groupSummaries = scenario.groups().map { group ->
            GroupProgressSummary(
                groupId = group.id,
                groupName = group.name,
                completedCount = group.completedTaskCount(progressMap),
                totalCount = group.totalTaskCount(),
                ratio = group.completionRatio(progressMap),
                taskIds = group.allTaskIds()
            )
        }

        val completedCount = progressMap.values.count { it.status == TaskStatus.COMPLETED }
        val updatedSession = session.copy(
            totalScore = totalScore,
            completedTaskCount = completedCount,
            totalTaskCount = scenario.orderedTasks.size
        )

        return SessionSnapshot(
            session = updatedSession,
            progressByTaskId = progressMap,
            usedHintsByTaskId = usedHintsMap,
            clueJournal = clues,
            groupSummaries = groupSummaries,
            totalScore = totalScore,
            maxScore = scenario.maxScore()
        )
    }

    fun activateStation(sessionId: String, codeSource: StationCodeSource): GameActionResult {
        val now = clock()
        val parseResult = codeSource.parseCode()
        if (parseResult is StationCodeParseResult.Invalid) {
            eventPublisher.publish(
                GameEvent.InvalidStationCode(
                    sessionId = sessionId,
                    rawCode = parseResult.rawCode,
                    reason = parseResult.reason,
                    timestamp = now
                )
            )
            return GameActionResult(success = false, message = parseResult.reason)
        }

        val parsed = (parseResult as StationCodeParseResult.Valid).parsed
        if (parsed.scenarioId != scenario.id.uppercase(java.util.Locale.ROOT)) {
            val reason = "Bu kod '${parsed.scenarioId}' senaryosuna ait; aktif senaryo '${scenario.id}'."
            eventPublisher.publish(
                GameEvent.InvalidStationCode(
                    sessionId = sessionId,
                    rawCode = parsed.rawCode,
                    reason = reason,
                    timestamp = now
                )
            )
            return GameActionResult(success = false, message = reason)
        }

        val task = scenario.tasksById[parsed.taskId]
        if (task == null) {
            val reason = "Bilinmeyen görev kodu: '${parsed.taskId}'."
            eventPublisher.publish(
                GameEvent.InvalidStationCode(
                    sessionId = sessionId,
                    rawCode = parsed.rawCode,
                    reason = reason,
                    timestamp = now
                )
            )
            return GameActionResult(success = false, message = reason, taskId = parsed.taskId)
        }

        val context = buildContext(sessionId, task.id, now)
            ?: return GameActionResult(success = false, message = "Oturum veya görev bulunamadı.")

        val state = TaskStateFactory.fromStatus(context.progress.status)
        return when (val decision = state.activate(context)) {
            is StateTransitionResult.Rejected -> GameActionResult(
                success = false,
                message = decision.message,
                taskId = task.id,
                unmetPrerequisites = decision.unmetPrerequisites
            )

            is StateTransitionResult.Activated -> {
                if (!decision.alreadyInProgress) {
                    val saved = repository.updateTaskStatus(sessionId, task.id, TaskStatus.IN_PROGRESS)
                    if (!saved) {
                        return GameActionResult(
                            success = false,
                            message = "Görev başlatma durumu kaydedilemedi.",
                            taskId = task.id
                        )
                    }
                }
                eventPublisher.publish(
                    GameEvent.TaskStarted(
                        sessionId = sessionId,
                        taskId = task.id,
                        alreadyInProgress = decision.alreadyInProgress,
                        timestamp = now
                    )
                )
                GameActionResult(
                    success = true,
                    message = decision.message,
                    taskId = task.id
                )
            }

            is StateTransitionResult.AlreadyCompleted -> GameActionResult(
                success = true,
                message = decision.message,
                taskId = task.id,
                awardedScore = decision.awardedScore,
                alreadyCompleted = true
            )

            else -> GameActionResult(
                success = false,
                message = "Beklenmeyen durum geçişi.",
                taskId = task.id
            )
        }
    }

    fun requestHint(sessionId: String, taskId: String, hintIndex: Int): GameActionResult {
        val now = clock()
        val context = buildContext(sessionId, taskId, now)
            ?: return GameActionResult(success = false, message = "Oturum veya görev bulunamadı.")

        val state = TaskStateFactory.fromStatus(context.progress.status)
        return when (val decision = state.requestHint(context, hintIndex)) {
            is StateTransitionResult.Rejected -> GameActionResult(
                success = false,
                message = decision.message,
                taskId = taskId,
                unmetPrerequisites = decision.unmetPrerequisites
            )

            is StateTransitionResult.HintGranted -> {
                val persistedAsNew = if (decision.isNewHint) {
                    repository.recordHintIfNew(sessionId, taskId, decision.hintIndex, now)
                } else {
                    false
                }
                eventPublisher.publish(
                    GameEvent.HintRevealed(
                        sessionId = sessionId,
                        taskId = taskId,
                        hintIndex = decision.hintIndex,
                        isNewHint = persistedAsNew,
                        timestamp = now
                    )
                )
                GameActionResult(
                    success = true,
                    message = decision.message,
                    taskId = taskId,
                    hintText = decision.hintText
                )
            }

            else -> GameActionResult(
                success = false,
                message = "Beklenmeyen ipucu sonucu.",
                taskId = taskId
            )
        }
    }

    fun submitAnswer(sessionId: String, taskId: String, userInput: String): GameActionResult {
        val now = clock()
        val context = buildContext(sessionId, taskId, now)
            ?: return GameActionResult(success = false, message = "Oturum veya görev bulunamadı.")

        val state = TaskStateFactory.fromStatus(context.progress.status)
        return when (val decision = state.submitAnswer(context, userInput)) {
            is StateTransitionResult.Rejected -> GameActionResult(
                success = false,
                message = decision.message,
                taskId = taskId,
                unmetPrerequisites = decision.unmetPrerequisites
            )

            is StateTransitionResult.AlreadyCompleted -> GameActionResult(
                success = true,
                message = decision.message,
                taskId = taskId,
                awardedScore = decision.awardedScore,
                alreadyCompleted = true
            )

            is StateTransitionResult.WrongAnswer -> {
                val persistedWrongCount = repository.recordWrongAttempt(sessionId, taskId)
                    ?: return GameActionResult(
                        success = false,
                        message = "Yanlış deneme kaydedilemedi.",
                        taskId = taskId
                    )
                eventPublisher.publish(
                    GameEvent.WrongAnswerRecorded(
                        sessionId = sessionId,
                        taskId = taskId,
                        wrongAttempts = persistedWrongCount,
                        timestamp = now
                    )
                )
                GameActionResult(
                    success = false,
                    message = "Yanlış cevap. Tekrar deneyin (Toplam yanlış deneme: $persistedWrongCount).",
                    taskId = taskId
                )
            }

            is StateTransitionResult.TaskCompletedDecision -> {
                val currentProgress = repository.getTaskProgressMap(sessionId)
                val simulatedProgress = currentProgress.toMutableMap().apply {
                    this[taskId] = context.progress.copy(
                        status = TaskStatus.COMPLETED,
                        awardedScore = decision.awardedScore,
                        completedAt = now
                    )
                }

                // Determine LOCKED tasks whose prerequisites are now fully satisfied.
                val unlockedTaskIds = scenario.orderedTasks
                    .filter { candidate ->
                        simulatedProgress[candidate.id]?.status == TaskStatus.LOCKED &&
                            scenario.getUnmetPrerequisites(candidate.id, simulatedProgress).isEmpty()
                    }
                    .map { it.id }

                val scenarioCompleted = scenario.orderedTasks.all { candidate ->
                    simulatedProgress[candidate.id]?.status == TaskStatus.COMPLETED
                }

                val committed = repository.completeTaskAtomically(
                    sessionId = sessionId,
                    taskId = taskId,
                    awardedScore = decision.awardedScore,
                    clueEntry = decision.clueEntry,
                    unlockedTaskIds = unlockedTaskIds,
                    scenarioCompleted = scenarioCompleted,
                    completedAt = now
                )

                // Publish completion events ONLY AFTER persistence succeeds.
                if (!committed) {
                    val refreshed = repository.getTaskProgressMap(sessionId)[taskId]
                    if (refreshed?.status == TaskStatus.COMPLETED) {
                        return GameActionResult(
                            success = true,
                            message = "$taskId zaten tamamlandı (${refreshed.awardedScore} puan). Ek puan eklenmedi.",
                            taskId = taskId,
                            awardedScore = refreshed.awardedScore,
                            alreadyCompleted = true
                        )
                    }
                    return GameActionResult(
                        success = false,
                        message = "Görev tamamlanma kaydı başarısız oldu; puan ve bildirim yayımlanmadı.",
                        taskId = taskId
                    )
                }

                val updatedTotalScore = repository.calculateSessionScore(sessionId)
                eventPublisher.publish(
                    GameEvent.TaskCompleted(
                        sessionId = sessionId,
                        taskId = taskId,
                        awardedScore = decision.awardedScore,
                        totalScore = updatedTotalScore,
                        clueEntry = decision.clueEntry,
                        unlockedTaskIds = unlockedTaskIds,
                        timestamp = now
                    )
                )

                if (scenarioCompleted) {
                    eventPublisher.publish(
                        GameEvent.ScenarioCompleted(
                            sessionId = sessionId,
                            scenarioId = scenario.id,
                            totalScore = updatedTotalScore,
                            maxScore = scenario.maxScore(),
                            timestamp = now
                        )
                    )
                }

                GameActionResult(
                    success = true,
                    message = decision.message,
                    taskId = taskId,
                    awardedScore = decision.awardedScore
                )
            }

            else -> GameActionResult(
                success = false,
                message = "Beklenmeyen cevap işleme sonucu.",
                taskId = taskId
            )
        }
    }

    private fun buildContext(
        sessionId: String,
        taskId: String,
        timestamp: Long
    ): TaskStateContext? {
        repository.getSessionById(sessionId) ?: return null
        val task = scenario.tasksById[taskId] ?: return null
        val progressMap = repository.getTaskProgressMap(sessionId)
        val progress = progressMap[taskId] ?: return null
        val usedHints = repository.getUsedHints(sessionId, taskId)
        val unmetPrerequisites = scenario.getUnmetPrerequisites(taskId, progressMap)
        val validator = validatorRegistry.getStrategy(task.answerType)
        val existingClue: ClueEntry? = repository.getClueJournal(sessionId).find { it.taskId == taskId }

        return TaskStateContext(
            task = task,
            progress = progress,
            usedHintIndices = usedHints,
            unmetPrerequisites = unmetPrerequisites,
            validator = validator,
            scoringStrategy = scoringStrategy,
            existingClue = existingClue,
            timestamp = timestamp
        )
    }
}
