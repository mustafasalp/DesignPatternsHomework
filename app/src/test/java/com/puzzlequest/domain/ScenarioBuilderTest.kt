package com.puzzlequest.domain

import com.puzzlequest.domain.builder.CircularPrerequisiteException
import com.puzzlequest.domain.builder.DuplicateIdentifierException
import com.puzzlequest.domain.builder.ScenarioBuilder
import com.puzzlequest.domain.builder.ScenarioValidationException
import com.puzzlequest.domain.builder.UnknownPrerequisiteException
import com.puzzlequest.domain.model.AnswerType
import com.puzzlequest.domain.model.TaskDefinition
import com.puzzlequest.domain.seed.DefaultScenarioFactory
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests for GoF Builder Pattern and Mandatory Acceptance Check #6:
 * Duplicate task IDs, missing prerequisite references, and prerequisite cycles are rejected.
 */
class ScenarioBuilderTest {

    @Test
    fun defaultScenario_buildsValidFiveTaskTwoGroupScenario() {
        val scenario = DefaultScenarioFactory.createDefaultScenario()

        assertEquals("S1", scenario.id)
        assertEquals(5, scenario.orderedTasks.size)
        assertEquals(2, scenario.groups().size)
        assertEquals(500, scenario.maxScore())
        assertEquals(listOf("T1", "T2", "T3"), scenario.groups()[0].allTaskIds())
        assertEquals(listOf("T4", "T5"), scenario.groups()[1].allTaskIds())
    }

    @Test(expected = DuplicateIdentifierException::class)
    fun build_rejectsDuplicateTaskIds() {
        ScenarioBuilder()
            .id("S_DUP")
            .title("Duplicate Task Test")
            .addGroup("G1", "Group 1") {
                addTask(sampleTask(id = "T1"))
                addTask(sampleTask(id = "T1"))
            }
            .build()
    }

    @Test(expected = DuplicateIdentifierException::class)
    fun build_rejectsDuplicateGroupIds() {
        ScenarioBuilder()
            .id("S_DUP_G")
            .title("Duplicate Group Test")
            .addGroup("G1", "Group 1") {
                addTask(sampleTask(id = "T1"))
            }
            .addGroup("G1", "Group 1 Again") {
                addTask(sampleTask(id = "T2"))
            }
            .build()
    }

    @Test(expected = DuplicateIdentifierException::class)
    fun build_rejectsCollisionBetweenGroupAndTaskId() {
        ScenarioBuilder()
            .id("S_COLLIDE")
            .title("Collision Test")
            .addGroup("X1", "Group X1") {
                addTask(sampleTask(id = "X1"))
            }
            .build()
    }

    @Test(expected = UnknownPrerequisiteException::class)
    fun build_rejectsUnknownPrerequisiteReference() {
        ScenarioBuilder()
            .id("S_UNKNOWN")
            .title("Unknown Prereq Test")
            .addGroup("G1", "Group 1") {
                addTask(sampleTask(id = "T1", prerequisites = setOf("T99")))
            }
            .build()
    }

    @Test(expected = CircularPrerequisiteException::class)
    fun build_rejectsSelfPrerequisiteCycle() {
        ScenarioBuilder()
            .id("S_SELF")
            .title("Self Cycle Test")
            .addGroup("G1", "Group 1") {
                addTask(sampleTask(id = "T1", prerequisites = setOf("T1")))
            }
            .build()
    }

    @Test(expected = CircularPrerequisiteException::class)
    fun build_rejectsMultiNodePrerequisiteCycle() {
        ScenarioBuilder()
            .id("S_CYCLE")
            .title("Cycle Test")
            .addGroup("G1", "Group 1") {
                addTask(sampleTask(id = "T1", prerequisites = setOf("T3")))
                addTask(sampleTask(id = "T2", prerequisites = setOf("T1")))
                addTask(sampleTask(id = "T3", prerequisites = setOf("T2")))
            }
            .build()
    }

    @Test(expected = ScenarioValidationException::class)
    fun build_rejectsStationCodeContainingAnswer() {
        ScenarioBuilder()
            .id("S_LEAK")
            .title("Leak Test")
            .addGroup("G1", "Group 1") {
                addTask(
                    sampleTask(
                        id = "T1",
                        stationCode = "PUZZLE:S_LEAK:ALFA",
                        correctAnswer = "ALFA"
                    )
                )
            }
            .build()
    }

    private fun sampleTask(
        id: String,
        stationCode: String = "PUZZLE:TEST:$id",
        correctAnswer: String = "ANSWER",
        prerequisites: Set<String> = emptySet()
    ): TaskDefinition = TaskDefinition(
        id = id,
        title = "Task $id",
        prompt = "Prompt for $id",
        stationCode = stationCode,
        answerType = AnswerType.SHORT_TEXT,
        correctAnswer = correctAnswer,
        hints = listOf("Hint 1"),
        clueTitle = "Clue $id",
        clueFragment = "Fragment $id",
        prerequisiteTaskIds = prerequisites
    )
}
