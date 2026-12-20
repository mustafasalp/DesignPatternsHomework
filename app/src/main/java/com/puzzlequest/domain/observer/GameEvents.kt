package com.puzzlequest.domain.observer

import com.puzzlequest.domain.model.ClueEntry

/**
 * Domain events published strictly AFTER successful persistence.
 * Observers (UI ViewModel, journal refreshers, notifications) must react to events
 * and must NEVER independently award points.
 */
sealed class GameEvent {
    data class SessionStarted(
        val sessionId: String,
        val scenarioId: String,
        val timestamp: Long
    ) : GameEvent()

    data class TaskStarted(
        val sessionId: String,
        val taskId: String,
        val alreadyInProgress: Boolean,
        val timestamp: Long
    ) : GameEvent()

    data class HintRevealed(
        val sessionId: String,
        val taskId: String,
        val hintIndex: Int,
        val isNewHint: Boolean,
        val timestamp: Long
    ) : GameEvent()

    data class WrongAnswerRecorded(
        val sessionId: String,
        val taskId: String,
        val wrongAttempts: Int,
        val timestamp: Long
    ) : GameEvent()

    data class TaskCompleted(
        val sessionId: String,
        val taskId: String,
        val awardedScore: Int,
        val totalScore: Int,
        val clueEntry: ClueEntry,
        val unlockedTaskIds: List<String>,
        val timestamp: Long
    ) : GameEvent()

    data class ScenarioCompleted(
        val sessionId: String,
        val scenarioId: String,
        val totalScore: Int,
        val maxScore: Int,
        val timestamp: Long
    ) : GameEvent()

    data class InvalidStationCode(
        val sessionId: String,
        val rawCode: String,
        val reason: String,
        val timestamp: Long
    ) : GameEvent()
}

/**
 * GoF Observer Pattern — Observer interface.
 */
interface GameEventListener {
    fun onGameEvent(event: GameEvent)
}

/**
 * GoF Observer Pattern — Subject / Publisher.
 * Uses snapshot iteration so listeners can safely subscribe/unsubscribe during callbacks.
 */
class GameEventPublisher {
    private val listeners: MutableList<GameEventListener> = mutableListOf()

    @Synchronized
    fun subscribe(listener: GameEventListener) {
        if (listener !in listeners) {
            listeners.add(listener)
        }
    }

    @Synchronized
    fun unsubscribe(listener: GameEventListener) {
        listeners.remove(listener)
    }

    fun publish(event: GameEvent) {
        val snapshot = synchronized(this) { listeners.toList() }
        for (listener in snapshot) {
            listener.onGameEvent(event)
        }
    }
}
