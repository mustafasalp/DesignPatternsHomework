package com.puzzlequest.domain.strategy

import com.puzzlequest.domain.model.AnswerType
import com.puzzlequest.domain.model.TaskDefinition
import java.util.Locale
import kotlin.math.abs

/**
 * GoF Strategy Pattern — Answer Validation Strategy interface.
 *
 * Encapsulates validation rules per [AnswerType] so new puzzle answer types
 * can be added by introducing a new strategy class and registering it in
 * [AnswerValidatorRegistry] without modifying task state or engine logic (OCP).
 */
interface AnswerValidationStrategy {
    fun validate(userInput: String, task: TaskDefinition): Boolean
}

/**
 * Compares trimmed option keys case-insensitively (e.g. "c" == "C").
 */
class MultipleChoiceValidationStrategy : AnswerValidationStrategy {
    override fun validate(userInput: String, task: TaskDefinition): Boolean {
        val normalizedInput = userInput.trim().uppercase(Locale.ROOT)
        val normalizedExpected = task.correctAnswer.trim().uppercase(Locale.ROOT)
        return normalizedInput.isNotEmpty() && normalizedInput == normalizedExpected
    }
}

/**
 * Compares trimmed numeric values, accepting both '.' and ',' decimal separators,
 * within an absolute tolerance (default: 0.001).
 */
class NumericValidationStrategy(
    private val tolerance: Double = 0.001
) : AnswerValidationStrategy {
    override fun validate(userInput: String, task: TaskDefinition): Boolean {
        val parsedInput = parseNumber(userInput) ?: return false
        val parsedExpected = parseNumber(task.correctAnswer) ?: return false
        return abs(parsedInput - parsedExpected) <= tolerance
    }

    private fun parseNumber(raw: String): Double? {
        val normalized = raw.trim().replace(',', '.')
        if (normalized.isEmpty()) return null
        return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
    }
}

/**
 * Compares trimmed short text case-insensitively using Locale.ROOT,
 * collapsing consecutive internal whitespace characters to a single space.
 */
class ShortTextValidationStrategy : AnswerValidationStrategy {
    override fun validate(userInput: String, task: TaskDefinition): Boolean {
        val normalizedInput = normalize(userInput)
        val normalizedExpected = normalize(task.correctAnswer)
        return normalizedInput.isNotEmpty() && normalizedInput == normalizedExpected
    }

    private fun normalize(raw: String): String {
        return raw.trim()
            .replace(WHITESPACE_REGEX, " ")
            .uppercase(Locale.ROOT)
    }

    companion object {
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}

/**
 * Registry mapping each [AnswerType] to its corresponding [AnswerValidationStrategy].
 */
class AnswerValidatorRegistry(
    initialStrategies: Map<AnswerType, AnswerValidationStrategy> = defaultStrategies()
) {
    private val strategies: MutableMap<AnswerType, AnswerValidationStrategy> =
        initialStrategies.toMutableMap()

    fun getStrategy(answerType: AnswerType): AnswerValidationStrategy {
        return strategies[answerType]
            ?: throw IllegalStateException("Bu cevap türü için doğrulama stratejisi yok: $answerType")
    }

    fun register(answerType: AnswerType, strategy: AnswerValidationStrategy) {
        strategies[answerType] = strategy
    }

    companion object {
        fun defaultStrategies(): Map<AnswerType, AnswerValidationStrategy> = mapOf(
            AnswerType.MULTIPLE_CHOICE to MultipleChoiceValidationStrategy(),
            AnswerType.NUMERIC to NumericValidationStrategy(tolerance = 0.001),
            AnswerType.SHORT_TEXT to ShortTextValidationStrategy()
        )
    }
}
