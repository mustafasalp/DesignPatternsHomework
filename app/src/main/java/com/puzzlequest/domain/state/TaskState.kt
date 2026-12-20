package com.puzzlequest.domain.state

import com.puzzlequest.domain.model.ClueEntry
import com.puzzlequest.domain.model.TaskDefinition
import com.puzzlequest.domain.model.TaskProgress
import com.puzzlequest.domain.model.TaskStatus
import com.puzzlequest.domain.strategy.AnswerValidationStrategy
import com.puzzlequest.domain.strategy.ScoringStrategy

data class TaskStateContext(
    val task: TaskDefinition,
    val progress: TaskProgress,
    val usedHintIndices: Set<Int>,
    val unmetPrerequisites: List<String>,
    val validator: AnswerValidationStrategy,
    val scoringStrategy: ScoringStrategy,
    val existingClue: ClueEntry?,
    val timestamp: Long
)

sealed class StateTransitionResult {
    data class Rejected(
        val message: String,
        val unmetPrerequisites: List<String> = emptyList()
    ) : StateTransitionResult()

    data class Activated(
        val alreadyInProgress: Boolean,
        val message: String
    ) : StateTransitionResult()

    data class AlreadyCompleted(
        val message: String,
        val awardedScore: Int,
        val clueEntry: ClueEntry?
    ) : StateTransitionResult()

    data class HintGranted(
        val hintIndex: Int,
        val hintText: String,
        val isNewHint: Boolean,
        val message: String
    ) : StateTransitionResult()

    data class WrongAnswer(
        val newWrongAttempts: Int,
        val message: String
    ) : StateTransitionResult()

    data class TaskCompletedDecision(
        val awardedScore: Int,
        val clueEntry: ClueEntry,
        val message: String
    ) : StateTransitionResult()
}

/**
 * GoF State Pattern — State interface.
 *
 * Encapsulates allowed and forbidden actions for each [TaskStatus] inside dedicated
 * classes instead of scattering conditional branches across UI or engine code.
 */
interface TaskState {
    val status: TaskStatus

    fun activate(context: TaskStateContext): StateTransitionResult
    fun submitAnswer(context: TaskStateContext, userInput: String): StateTransitionResult
    fun requestHint(context: TaskStateContext, hintIndex: Int): StateTransitionResult
}

object LockedState : TaskState {
    override val status: TaskStatus = TaskStatus.LOCKED

    override fun activate(context: TaskStateContext): StateTransitionResult {
        val missing = context.unmetPrerequisites.joinToString(", ")
        return StateTransitionResult.Rejected(
            message = "Görev kilitli. Önce şu görevleri tamamlayın: $missing",
            unmetPrerequisites = context.unmetPrerequisites
        )
    }

    override fun submitAnswer(context: TaskStateContext, userInput: String): StateTransitionResult {
        val missing = context.unmetPrerequisites.joinToString(", ")
        return StateTransitionResult.Rejected(
            message = "Kilitli göreve cevap gönderilemez. Eksik önkoşullar: $missing",
            unmetPrerequisites = context.unmetPrerequisites
        )
    }

    override fun requestHint(context: TaskStateContext, hintIndex: Int): StateTransitionResult {
        return StateTransitionResult.Rejected(
            message = "İpuçları yalnızca görev başlatıldıktan sonra açılabilir.",
            unmetPrerequisites = context.unmetPrerequisites
        )
    }
}

object ReadyState : TaskState {
    override val status: TaskStatus = TaskStatus.READY

    override fun activate(context: TaskStateContext): StateTransitionResult {
        return StateTransitionResult.Activated(
            alreadyInProgress = false,
            message = "${context.task.id} (${context.task.title}) görevi başlatıldı!"
        )
    }

    override fun submitAnswer(context: TaskStateContext, userInput: String): StateTransitionResult {
        return StateTransitionResult.Rejected(
            message = "Cevap göndermeden önce istasyon kodunu taratarak/girerek görevi başlatın."
        )
    }

    override fun requestHint(context: TaskStateContext, hintIndex: Int): StateTransitionResult {
        return StateTransitionResult.Rejected(
            message = "İpuçları yalnızca görev başlatıldıktan sonra açılabilir."
        )
    }
}

object InProgressState : TaskState {
    override val status: TaskStatus = TaskStatus.IN_PROGRESS

    override fun activate(context: TaskStateContext): StateTransitionResult {
        return StateTransitionResult.Activated(
            alreadyInProgress = true,
            message = "${context.task.id} görevi zaten devam ediyor; mevcut ilerleme korundu."
        )
    }

    override fun submitAnswer(context: TaskStateContext, userInput: String): StateTransitionResult {
        if (userInput.trim().isEmpty()) {
            return StateTransitionResult.Rejected(
                message = "Lütfen boş olmayan bir cevap girin."
            )
        }

        val isCorrect = context.validator.validate(userInput, context.task)
        if (!isCorrect) {
            val newWrongCount = context.progress.wrongAttempts + 1
            return StateTransitionResult.WrongAnswer(
                newWrongAttempts = newWrongCount,
                message = "Yanlış cevap. Tekrar deneyin (Toplam yanlış deneme: $newWrongCount)."
            )
        }

        val score = context.scoringStrategy.calculateScore(
            distinctHintsUsed = context.usedHintIndices.size,
            wrongAttempts = context.progress.wrongAttempts
        )
        val clueEntry = ClueEntry(
            taskId = context.task.id,
            title = context.task.clueTitle,
            text = context.task.clueFragment,
            discoveredAt = context.timestamp
        )
        return StateTransitionResult.TaskCompletedDecision(
            awardedScore = score,
            clueEntry = clueEntry,
            message = "Doğru cevap! ${context.task.id} tamamlandı ve $score puan kazanıldı."
        )
    }

    override fun requestHint(context: TaskStateContext, hintIndex: Int): StateTransitionResult {
        if (hintIndex !in context.task.hints.indices) {
            return StateTransitionResult.Rejected(
                message = "Geçersiz ipucu numarası."
            )
        }
        val isNewHint = hintIndex !in context.usedHintIndices
        val message = if (isNewHint) {
            "İpucu ${hintIndex + 1} açıldı (-10 puan ceza kaydedildi)."
        } else {
            "İpucu ${hintIndex + 1} tekrar görüntülendi (ek ceza uygulanmadı)."
        }
        return StateTransitionResult.HintGranted(
            hintIndex = hintIndex,
            hintText = context.task.hints[hintIndex],
            isNewHint = isNewHint,
            message = message
        )
    }
}

object CompletedState : TaskState {
    override val status: TaskStatus = TaskStatus.COMPLETED

    override fun activate(context: TaskStateContext): StateTransitionResult {
        return StateTransitionResult.AlreadyCompleted(
            message = "${context.task.id} zaten tamamlandı (${context.progress.awardedScore} puan). Tekrar ödül verilmedi.",
            awardedScore = context.progress.awardedScore,
            clueEntry = context.existingClue
        )
    }

    override fun submitAnswer(context: TaskStateContext, userInput: String): StateTransitionResult {
        return StateTransitionResult.AlreadyCompleted(
            message = "${context.task.id} zaten tamamlandı (${context.progress.awardedScore} puan). Ek puan eklenmedi.",
            awardedScore = context.progress.awardedScore,
            clueEntry = context.existingClue
        )
    }

    override fun requestHint(context: TaskStateContext, hintIndex: Int): StateTransitionResult {
        if (hintIndex !in context.task.hints.indices) {
            return StateTransitionResult.Rejected(message = "Geçersiz ipucu numarası.")
        }
        if (hintIndex in context.usedHintIndices) {
            return StateTransitionResult.HintGranted(
                hintIndex = hintIndex,
                hintText = context.task.hints[hintIndex],
                isNewHint = false,
                message = "İpucu ${hintIndex + 1} tekrar görüntülendi (ek ceza uygulanmadı)."
            )
        }
        return StateTransitionResult.Rejected(
            message = "Görev zaten tamamlandığı için yeni ipucu açılamaz."
        )
    }
}

object TaskStateFactory {
    fun fromStatus(status: TaskStatus): TaskState = when (status) {
        TaskStatus.LOCKED -> LockedState
        TaskStatus.READY -> ReadyState
        TaskStatus.IN_PROGRESS -> InProgressState
        TaskStatus.COMPLETED -> CompletedState
    }
}
