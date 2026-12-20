package com.puzzlequest.domain

import com.puzzlequest.domain.adapter.ManualEntryCodeAdapter
import com.puzzlequest.domain.adapter.StationCodeParseResult
import com.puzzlequest.domain.model.AnswerType
import com.puzzlequest.domain.model.MultipleChoiceOption
import com.puzzlequest.domain.model.TaskDefinition
import com.puzzlequest.domain.strategy.MultipleChoiceValidationStrategy
import com.puzzlequest.domain.strategy.NumericValidationStrategy
import com.puzzlequest.domain.strategy.ShortTextValidationStrategy
import com.puzzlequest.domain.strategy.StandardScoringStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for GoF Adapter Pattern and GoF Strategy Pattern (Validation + Scoring).
 */
class AdapterAndStrategyTest {

    @Test
    fun manualEntryAdapter_parsesValidTrimmedCaseInsensitiveCodes() {
        val result = ManualEntryCodeAdapter("  puzzle : s1 : t2  ").parseCode()
        assertTrue(result is StationCodeParseResult.Valid)
        val parsed = (result as StationCodeParseResult.Valid).parsed
        assertEquals("S1", parsed.scenarioId)
        assertEquals("T2", parsed.taskId)
        assertEquals("PUZZLE:S1:T2", parsed.rawCode)
    }

    @Test
    fun manualEntryAdapter_rejectsBlankAndMalformedCodes() {
        assertTrue(ManualEntryCodeAdapter("   ").parseCode() is StationCodeParseResult.Invalid)
        assertTrue(ManualEntryCodeAdapter("INVALID").parseCode() is StationCodeParseResult.Invalid)
        assertTrue(ManualEntryCodeAdapter("WRONG:S1:T1").parseCode() is StationCodeParseResult.Invalid)
        assertTrue(ManualEntryCodeAdapter("PUZZLE:S1:").parseCode() is StationCodeParseResult.Invalid)
    }

    @Test
    fun multipleChoiceStrategy_ignoresSurroundingSpacesAndCase() {
        val strategy = MultipleChoiceValidationStrategy()
        val task = TaskDefinition(
            id = "T1",
            title = "MC",
            prompt = "Q",
            stationCode = "PUZZLE:S1:T1",
            answerType = AnswerType.MULTIPLE_CHOICE,
            correctAnswer = "C",
            options = listOf(MultipleChoiceOption("A", "1"), MultipleChoiceOption("C", "3")),
            hints = listOf("H1"),
            clueTitle = "C",
            clueFragment = "F"
        )
        assertTrue(strategy.validate("  c  ", task))
        assertTrue(strategy.validate("C", task))
        assertFalse(strategy.validate("A", task))
        assertFalse(strategy.validate("", task))
    }

    @Test
    fun numericStrategy_acceptsCommaDotAndTolerance() {
        val strategy = NumericValidationStrategy(tolerance = 0.001)
        val task = TaskDefinition(
            id = "T3",
            title = "Num",
            prompt = "Q",
            stationCode = "PUZZLE:S1:T3",
            answerType = AnswerType.NUMERIC,
            correctAnswer = "26.5",
            hints = listOf("H1"),
            clueTitle = "C",
            clueFragment = "F"
        )
        assertTrue(strategy.validate(" 26.5 ", task))
        assertTrue(strategy.validate("26,5", task))
        assertTrue(strategy.validate("26.5008", task))
        assertFalse(strategy.validate("26.51", task))
        assertFalse(strategy.validate("abc", task))
    }

    @Test
    fun shortTextStrategy_trimsCollapsesSpacesAndIgnoresCase() {
        val strategy = ShortTextValidationStrategy()
        val task = TaskDefinition(
            id = "T2",
            title = "Text",
            prompt = "Q",
            stationCode = "PUZZLE:S1:T2",
            answerType = AnswerType.SHORT_TEXT,
            correctAnswer = "ALFA BETA",
            hints = listOf("H1"),
            clueTitle = "C",
            clueFragment = "F"
        )
        assertTrue(strategy.validate("  alfa    beta  ", task))
        assertTrue(strategy.validate("Alfa Beta", task))
        assertFalse(strategy.validate("ALFABETA", task))
    }

    @Test
    fun standardScoringStrategy_appliesFormulaAndClampsAtZero() {
        val strategy = StandardScoringStrategy()
        assertEquals(100, strategy.calculateScore(distinctHintsUsed = 0, wrongAttempts = 0))
        assertEquals(80, strategy.calculateScore(distinctHintsUsed = 1, wrongAttempts = 2))
        assertEquals(70, strategy.calculateScore(distinctHintsUsed = 2, wrongAttempts = 2))
        assertEquals(0, strategy.calculateScore(distinctHintsUsed = 2, wrongAttempts = 25))
    }
}
