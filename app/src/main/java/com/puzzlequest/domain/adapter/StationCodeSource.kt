package com.puzzlequest.domain.adapter

import java.util.Locale

data class ParsedStationCode(
    val scenarioId: String,
    val taskId: String,
    val rawCode: String
)

sealed class StationCodeParseResult {
    data class Valid(val parsed: ParsedStationCode) : StationCodeParseResult()
    data class Invalid(val rawCode: String, val reason: String) : StationCodeParseResult()
}

/**
 * GoF Adapter Pattern — Target interface.
 *
 * Normalizes different station code input sources (QR camera scanner, manual text entry,
 * or future sources such as NFC) into a single contract consumed by [com.puzzlequest.domain.engine.GameEngine].
 */
interface StationCodeSource {
    fun parseCode(): StationCodeParseResult
}

/**
 * Shared station code format parser: `PUZZLE:<scenarioId>:<taskId>`.
 * Station codes identify a task within a scenario and never contain the answer.
 */
object StationCodeParser {
    private const val EXPECTED_PREFIX = "PUZZLE"

    fun parse(rawInput: String?): StationCodeParseResult {
        val raw = rawInput?.trim().orEmpty()
        if (raw.isEmpty()) {
            return StationCodeParseResult.Invalid(
                rawCode = raw,
                reason = "İstasyon kodu boş olamaz."
            )
        }

        val parts = raw.split(":").map { it.trim() }
        if (parts.size != 3) {
            return StationCodeParseResult.Invalid(
                rawCode = raw,
                reason = "Hatalı kod biçimi. Beklenen biçim: PUZZLE:<SENARYO>:<GÖREV>"
            )
        }

        val prefix = parts[0].uppercase(Locale.ROOT)
        val scenarioId = parts[1].uppercase(Locale.ROOT)
        val taskId = parts[2].uppercase(Locale.ROOT)

        if (prefix != EXPECTED_PREFIX || scenarioId.isEmpty() || taskId.isEmpty()) {
            return StationCodeParseResult.Invalid(
                rawCode = raw,
                reason = "Geçersiz istasyon kodu. Beklenen biçim: PUZZLE:S1:T1"
            )
        }

        return StationCodeParseResult.Valid(
            ParsedStationCode(
                scenarioId = scenarioId,
                taskId = taskId,
                rawCode = "$EXPECTED_PREFIX:$scenarioId:$taskId"
            )
        )
    }
}

/**
 * GoF Adapter Pattern — Concrete Adapter for manual text input.
 * Feeds manual station code entries through the exact same activation pipeline as QR scans.
 */
class ManualEntryCodeAdapter(
    private val rawInput: String
) : StationCodeSource {
    override fun parseCode(): StationCodeParseResult = StationCodeParser.parse(rawInput)
}
