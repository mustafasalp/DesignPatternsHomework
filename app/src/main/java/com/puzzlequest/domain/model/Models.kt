package com.puzzlequest.domain.model

import com.puzzlequest.domain.composite.TaskGroup

enum class AnswerType {
    MULTIPLE_CHOICE,
    NUMERIC,
    SHORT_TEXT
}

data class MultipleChoiceOption(
    val key: String,
    val label: String
)

enum class TaskStatus {
    LOCKED,
    READY,
    IN_PROGRESS,
    COMPLETED
}

enum class SessionStatus {
    ACTIVE,
    COMPLETED,
    ARCHIVED
}

data class TaskDefinition(
    val id: String,
    val title: String,
    val prompt: String,
    val stationCode: String,
    val answerType: AnswerType,
    val correctAnswer: String,
    val options: List<MultipleChoiceOption> = emptyList(),
    val hints: List<String>,
    val clueTitle: String,
    val clueFragment: String,
    val prerequisiteTaskIds: Set<String> = emptySet()
)

data class TaskProgress(
    val taskId: String,
    val status: TaskStatus,
    val wrongAttempts: Int = 0,
    val awardedScore: Int = 0,
    val completedAt: Long? = null
)

data class ClueEntry(
    val taskId: String,
    val title: String,
    val text: String,
    val discoveredAt: Long
)

data class GameSession(
    val sessionId: String,
    val scenarioId: String,
    val playerName: String,
    val status: SessionStatus,
    val startedAt: Long,
    val completedAt: Long? = null,
    val totalScore: Int = 0,
    val completedTaskCount: Int = 0,
    val totalTaskCount: Int = 0
)

data class GroupProgressSummary(
    val groupId: String,
    val groupName: String,
    val completedCount: Int,
    val totalCount: Int,
    val ratio: Float,
    val taskIds: List<String>
)

data class SessionSnapshot(
    val session: GameSession,
    val progressByTaskId: Map<String, TaskProgress>,
    val usedHintsByTaskId: Map<String, Set<Int>>,
    val clueJournal: List<ClueEntry>,
    val groupSummaries: List<GroupProgressSummary>,
    val totalScore: Int,
    val maxScore: Int
)

data class GameActionResult(
    val success: Boolean,
    val message: String,
    val taskId: String? = null,
    val hintText: String? = null,
    val awardedScore: Int? = null,
    val unmetPrerequisites: List<String> = emptyList(),
    val alreadyCompleted: Boolean = false
)

data class Scenario(
    val id: String,
    val title: String,
    val description: String,
    val rootGroup: TaskGroup,
    val orderedTasks: List<TaskDefinition>,
    val tasksById: Map<String, TaskDefinition>
) {
    /** Top-level named task groups inside this scenario. */
    fun groups(): List<TaskGroup> = rootGroup.children.filterIsInstance<TaskGroup>()

    /** Maximum achievable score (100 points per task under StandardScoringStrategy). */
    fun maxScore(): Int = orderedTasks.size * 100

    /** Returns prerequisite task IDs that are not yet COMPLETED in the given progress map. */
    fun getUnmetPrerequisites(
        taskId: String,
        progressMap: Map<String, TaskProgress>
    ): List<String> {
        val task = tasksById[taskId] ?: return emptyList()
        return task.prerequisiteTaskIds
            .filter { prereqId -> progressMap[prereqId]?.status != TaskStatus.COMPLETED }
            .sorted()
    }
}
