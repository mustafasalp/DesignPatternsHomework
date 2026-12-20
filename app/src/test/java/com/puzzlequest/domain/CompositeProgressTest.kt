package com.puzzlequest.domain

import com.puzzlequest.domain.composite.TaskGroup
import com.puzzlequest.domain.composite.TaskLeaf
import com.puzzlequest.domain.model.AnswerType
import com.puzzlequest.domain.model.TaskDefinition
import com.puzzlequest.domain.model.TaskProgress
import com.puzzlequest.domain.model.TaskStatus
import com.puzzlequest.domain.seed.DefaultScenarioFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for GoF Composite Pattern.
 * Verifies recursive group completion calculation and independence from prerequisites.
 */
class CompositeProgressTest {

    @Test
    fun groupCompletion_isComputedRecursivelyAcrossNestedGroups() {
        val t1 = leaf("T1")
        val t2 = leaf("T2")
        val t3 = leaf("T3")

        val subGroup = TaskGroup(id = "SG1", name = "Sub", children = listOf(t2, t3))
        val rootGroup = TaskGroup(id = "ROOT", name = "Root", children = listOf(t1, subGroup))

        val progress = mapOf(
            "T1" to TaskProgress("T1", TaskStatus.COMPLETED, awardedScore = 100),
            "T2" to TaskProgress("T2", TaskStatus.IN_PROGRESS),
            "T3" to TaskProgress("T3", TaskStatus.COMPLETED, awardedScore = 90)
        )

        assertEquals(3, rootGroup.totalTaskCount())
        assertEquals(2, rootGroup.completedTaskCount(progress))
        assertEquals(2f / 3f, rootGroup.completionRatio(progress), 0.0001f)
        assertFalse(rootGroup.isCompleted(progress))
        assertEquals(1, subGroup.completedTaskCount(progress))
        assertEquals(0.5f, subGroup.completionRatio(progress), 0.0001f)
        assertEquals(listOf("T1", "T2", "T3"), rootGroup.allTaskIds())
    }

    @Test
    fun defaultScenario_groupMembershipCreatesNoImplicitDependencyBetweenSiblings() {
        val scenario = DefaultScenarioFactory.createDefaultScenario()
        val g1 = scenario.groups().first { it.id == "G1" }

        assertEquals(listOf("T1", "T2", "T3"), g1.allTaskIds())
        val progressAfterT1 = mapOf(
            "T1" to TaskProgress("T1", TaskStatus.COMPLETED, awardedScore = 100),
            "T2" to TaskProgress("T2", TaskStatus.READY),
            "T3" to TaskProgress("T3", TaskStatus.READY)
        )
        assertTrue(scenario.getUnmetPrerequisites("T2", progressAfterT1).isEmpty())
        assertTrue(scenario.getUnmetPrerequisites("T3", progressAfterT1).isEmpty())
    }

    private fun leaf(id: String): TaskLeaf = TaskLeaf(
        TaskDefinition(
            id = id,
            title = id,
            prompt = "Prompt",
            stationCode = "PUZZLE:S:$id",
            answerType = AnswerType.SHORT_TEXT,
            correctAnswer = "OK",
            hints = listOf("H1"),
            clueTitle = "C",
            clueFragment = "F"
        )
    )
}
