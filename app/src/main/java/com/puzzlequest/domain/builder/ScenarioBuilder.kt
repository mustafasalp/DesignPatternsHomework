package com.puzzlequest.domain.builder

import com.puzzlequest.domain.composite.TaskComponent
import com.puzzlequest.domain.composite.TaskGroup
import com.puzzlequest.domain.composite.TaskLeaf
import com.puzzlequest.domain.model.AnswerType
import com.puzzlequest.domain.model.Scenario
import com.puzzlequest.domain.model.TaskDefinition
import java.util.Locale

open class ScenarioValidationException(message: String) : IllegalArgumentException(message)

class DuplicateIdentifierException(val duplicateId: String) :
    ScenarioValidationException("Yinelenen tanımlayıcı bulundu: '$duplicateId'")

class UnknownPrerequisiteException(val taskId: String, val missingPrerequisiteId: String) :
    ScenarioValidationException(
        "Görev '$taskId' bilinmeyen bir önkoşul referansı içeriyor: '$missingPrerequisiteId'"
    )

class CircularPrerequisiteException(val cyclePath: List<String>) :
    ScenarioValidationException(
        "Döngüsel önkoşul bağımlılığı algılandı: ${cyclePath.joinToString(" -> ")}"
    )

/**
 * GoF Builder Pattern — Concrete Builder for [Scenario].
 *
 * Separates step-by-step scenario construction and structural validation (SRP)
 * from the immutable [Scenario] domain model. Rejects:
 * 1. Duplicate task or group identifiers ([DuplicateIdentifierException]).
 * 2. Unknown prerequisite references ([UnknownPrerequisiteException]).
 * 3. Circular prerequisite dependencies via 3-color DFS ([CircularPrerequisiteException]).
 * 4. Invalid task configurations (hint bounds, missing options, answer leaking in QR code).
 */
class ScenarioBuilder {
    private var scenarioId: String = ""
    private var scenarioTitle: String = ""
    private var scenarioDescription: String = ""
    private val rootGroupBuilders: MutableList<TaskGroupBuilder> = mutableListOf()

    // Aşağıdakiler build'in yardımcı fonksiyonları ve hepsi ScenarioBuilder döner.

    fun id(id: String): ScenarioBuilder = apply {
        this.scenarioId = id.trim()
    }

    fun title(title: String): ScenarioBuilder = apply {
        this.scenarioTitle = title.trim()
    }

    fun description(description: String): ScenarioBuilder = apply {
        this.scenarioDescription = description.trim()
    }

    fun addGroup(id: String, name: String, block: TaskGroupBuilder.() -> Unit): ScenarioBuilder =
        apply {
            val builder = TaskGroupBuilder(id.trim(), name.trim()).apply(block)
            rootGroupBuilders.add(builder)
        }

    fun build(): Scenario {
        if (scenarioId.isBlank()) {
            throw ScenarioValidationException("Senaryo kimliği boş olamaz.")
        }
        if (scenarioTitle.isBlank()) {
            throw ScenarioValidationException("Senaryo başlığı boş olamaz.")
        }
        if (rootGroupBuilders.isEmpty()) {
            throw ScenarioValidationException("Senaryoda en az bir görev grubu bulunmalıdır.")
        }

        val seenIds = mutableSetOf<String>()
        val orderedTasks = mutableListOf<TaskDefinition>()

        fun buildGroup(builder: TaskGroupBuilder): TaskGroup {
            if (builder.id.isBlank()) {
                throw ScenarioValidationException("Görev grubu kimliği boş olamaz.")
            }
            if (builder.name.isBlank()) {
                throw ScenarioValidationException("Görev grubu adı boş olamaz: '${builder.id}'")
            }
            if (!seenIds.add(builder.id)) {
                throw DuplicateIdentifierException(builder.id)
            }

            val children = mutableListOf<TaskComponent>()
            for (entry in builder.entries) {
                when (entry) {
                    is GroupEntry.Leaf -> {
                        val task = entry.task
                        validateTaskStructure(task)
                        if (!seenIds.add(task.id)) {
                            throw DuplicateIdentifierException(task.id)
                        }
                        orderedTasks.add(task)
                        children.add(TaskLeaf(task))
                    }

                    is GroupEntry.SubGroup -> {
                        children.add(buildGroup(entry.builder))
                    }
                }
            }
            return TaskGroup(id = builder.id, name = builder.name, children = children)
        }

        val builtGroups = rootGroupBuilders.map { buildGroup(it) }
        if (orderedTasks.isEmpty()) {
            throw ScenarioValidationException("Senaryoda en az bir görev bulunmalıdır.")
        }

        val tasksById = orderedTasks.associateBy { it.id }

        // Check that all prerequisite references exist.
        for (task in orderedTasks) {
            for (prereqId in task.prerequisiteTaskIds) {
                if (prereqId !in tasksById) {
                    throw UnknownPrerequisiteException(task.id, prereqId)
                }
            }
        }

        // Check for circular prerequisite dependencies using 3-color DFS.
        detectCycles(orderedTasks, tasksById)

        val rootGroup = TaskGroup(
            id = "ROOT_$scenarioId",
            name = scenarioTitle,
            children = builtGroups
        )

        return Scenario(
            id = scenarioId,
            title = scenarioTitle,
            description = scenarioDescription,
            rootGroup = rootGroup,
            orderedTasks = orderedTasks,
            tasksById = tasksById
        )
    }

    private fun validateTaskStructure(task: TaskDefinition) {
        if (task.id.isBlank()) {
            throw ScenarioValidationException("Görev kimliği boş olamaz.")
        }
        if (task.title.isBlank() || task.prompt.isBlank()) {
            throw ScenarioValidationException("Görev başlığı ve soru metni boş olamaz: '${task.id}'")
        }
        if (task.stationCode.isBlank()) {
            throw ScenarioValidationException("Görev istasyon kodu boş olamaz: '${task.id}'")
        }
        if (task.correctAnswer.isBlank()) {
            throw ScenarioValidationException("Görev doğru cevabı boş olamaz: '${task.id}'")
        }
        if (task.hints.isEmpty() || task.hints.size > 2) {
            throw ScenarioValidationException(
                "Görev '${task.id}' için en az 1, en fazla 2 ipucu tanımlanmalıdır."
            )
        }
        if (task.hints.any { it.isBlank() }) {
            throw ScenarioValidationException("Görev '${task.id}' boş ipucu metni içeremez.")
        }
        if (task.clueTitle.isBlank() || task.clueFragment.isBlank()) {
            throw ScenarioValidationException(
                "Görev '${task.id}' için günlük ipucu başlığı ve metni boş olamaz."
            )
        }

        // Ensure QR station code does not leak the correct answer.
        val normalizedCode = task.stationCode.trim().uppercase(Locale.ROOT)
        val normalizedAnswer = task.correctAnswer.trim().uppercase(Locale.ROOT)
        val codeSegments = normalizedCode.split(":")
        val leaksAnswer = if (normalizedAnswer.length >= 2) {
            normalizedCode.contains(normalizedAnswer)
        } else {
            codeSegments.any { it == normalizedAnswer }
        }
        if (leaksAnswer) {
            throw ScenarioValidationException(
                "Görev '${task.id}' için istasyon kodu doğru cevabı içeremez."
            )
        }

        if (task.answerType == AnswerType.MULTIPLE_CHOICE) {
            if (task.options.isEmpty()) {
                throw ScenarioValidationException(
                    "Çoktan seçmeli görev '${task.id}' en az bir seçenek içermelidir."
                )
            }
            val optionKeys = task.options.map { it.key.trim().uppercase(Locale.ROOT) }
            if (optionKeys.size != optionKeys.toSet().size) {
                throw ScenarioValidationException(
                    "Görev '${task.id}' yinelenen seçenek anahtarları içeriyor."
                )
            }
            if (normalizedAnswer !in optionKeys) {
                throw ScenarioValidationException(
                    "Görev '${task.id}' doğru cevabı ('${task.correctAnswer}') seçeneklerde bulunamadı."
                )
            }
        }
    }

    private fun detectCycles(
        orderedTasks: List<TaskDefinition>,
        tasksById: Map<String, TaskDefinition>
    ) {
        // 0 = unvisited, 1 = visiting (in current recursion stack), 2 = visited
        val color = mutableMapOf<String, Int>()
        val stack = mutableListOf<String>()

        fun dfs(taskId: String) {
            color[taskId] = 1
            stack.add(taskId)

            val task = tasksById.getValue(taskId)
            for (prereqId in task.prerequisiteTaskIds.sorted()) {
                when (color[prereqId] ?: 0) {
                    1 -> {
                        val cycleStart = stack.indexOf(prereqId)
                        val cycle = stack.subList(cycleStart, stack.size) + prereqId
                        throw CircularPrerequisiteException(cycle)
                    }

                    0 -> dfs(prereqId)
                }
            }

            stack.removeAt(stack.lastIndex)
            color[taskId] = 2
        }

        for (task in orderedTasks) {
            if ((color[task.id] ?: 0) == 0) {
                dfs(task.id)
            }
        }
    }
}

sealed class GroupEntry {
    data class Leaf(val task: TaskDefinition) : GroupEntry()
    data class SubGroup(val builder: TaskGroupBuilder) : GroupEntry()
}

class TaskGroupBuilder internal constructor(
    internal val id: String,
    internal val name: String
) {
    internal val entries: MutableList<GroupEntry> = mutableListOf()

    fun addTask(task: TaskDefinition): TaskGroupBuilder = apply {
        entries.add(GroupEntry.Leaf(task))
    }

    fun addGroup(id: String, name: String, block: TaskGroupBuilder.() -> Unit): TaskGroupBuilder =
        apply {
            val childBuilder = TaskGroupBuilder(id.trim(), name.trim()).apply(block)
            entries.add(GroupEntry.SubGroup(childBuilder))
        }
}
