package com.puzzlequest.domain.strategy

/**
 * GoF Strategy Pattern — Scoring Policy interface.
 *
 * Decouples score calculation from task activation and answer validation so
 * alternative scoring policies can be swapped cleanly (OCP, DIP).
 */
interface ScoringStrategy {
    fun calculateScore(distinctHintsUsed: Int, wrongAttempts: Int): Int
}

/**
 * Standard individual assignment scoring policy:
 * TaskScore = max(0, 100 - 10 * H - 5 * W)
 * where H is distinct hints revealed and W is wrong attempts before completion.
 */
class StandardScoringStrategy : ScoringStrategy {
    override fun calculateScore(distinctHintsUsed: Int, wrongAttempts: Int): Int {
        require(distinctHintsUsed >= 0) { "İpucu sayısı negatif olamaz." }
        require(wrongAttempts >= 0) { "Yanlış deneme sayısı negatif olamaz." }
        val raw = BASE_SCORE - (HINT_PENALTY * distinctHintsUsed) - (WRONG_ATTEMPT_PENALTY * wrongAttempts)
        return maxOf(0, raw)
    }

    companion object {
        const val BASE_SCORE = 100
        const val HINT_PENALTY = 10
        const val WRONG_ATTEMPT_PENALTY = 5
    }
}
