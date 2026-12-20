package com.puzzlequest.domain.composite

import com.puzzlequest.domain.model.TaskDefinition
import com.puzzlequest.domain.model.TaskProgress
import com.puzzlequest.domain.model.TaskStatus

/**
 * GoF Composite Pattern — Component interface.
 *
 * Allows individual tasks ([TaskLeaf]) and task groups ([TaskGroup]) to be handled
 * uniformly when computing completion counts, ratios, and membership.
 *
 * NOTE: Group hierarchy is strictly independent from task prerequisite dependencies.
 * Belonging to the same [TaskGroup] NEVER creates an implicit prerequisite.
 */
interface TaskComponent {
    val id: String
    val name: String

    fun totalTaskCount(): Int
    fun completedTaskCount(progressMap: Map<String, TaskProgress>): Int
    fun completionRatio(progressMap: Map<String, TaskProgress>): Float {
        val total = totalTaskCount()
        if (total == 0) return 0f
        return completedTaskCount(progressMap).toFloat() / total.toFloat()
    }

    fun isCompleted(progressMap: Map<String, TaskProgress>): Boolean {
        val total = totalTaskCount()
        return total > 0 && completedTaskCount(progressMap) == total
    }

    fun allTaskIds(): List<String>
}

/**
 * GoF Composite Pattern — Leaf.
 * Wraps a single [TaskDefinition].
 */
class TaskLeaf(val task: TaskDefinition) : TaskComponent {
    override val id: String get() = task.id
    override val name: String get() = task.title

    override fun totalTaskCount(): Int = 1

    override fun completedTaskCount(progressMap: Map<String, TaskProgress>): Int {
        return if (progressMap[task.id]?.status == TaskStatus.COMPLETED) 1 else 0
    }

    override fun allTaskIds(): List<String> = listOf(task.id)
}

/**
 * GoF Composite Pattern — Composite.
 * Aggregates [TaskLeaf] and/or nested [TaskGroup] children and computes progress recursively.
 */
class TaskGroup(
    override val id: String,
    override val name: String,
    val children: List<TaskComponent>
) : TaskComponent {

    override fun totalTaskCount(): Int = children.sumOf { it.totalTaskCount() }

    override fun completedTaskCount(progressMap: Map<String, TaskProgress>): Int {
        return children.sumOf { it.completedTaskCount(progressMap) }
    }

    override fun allTaskIds(): List<String> = children.flatMap { it.allTaskIds() }
}
