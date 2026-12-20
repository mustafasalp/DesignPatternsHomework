package com.puzzlequest.data

import com.puzzlequest.data.scanner.QrScannerCodeAdapter
import com.puzzlequest.domain.InMemoryGameRepository
import com.puzzlequest.domain.adapter.ManualEntryCodeAdapter
import com.puzzlequest.domain.adapter.StationCodeParseResult
import com.puzzlequest.domain.engine.GameEngine
import com.puzzlequest.domain.model.TaskStatus
import com.puzzlequest.domain.seed.DefaultScenarioFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies [QrScannerCodeAdapter] adapts raw QR payloads into the exact same
 * domain [com.puzzlequest.domain.adapter.StationCodeSource] contract as manual entry.
 */
class QrScannerCodeAdapterTest {

    @Test
    fun qrAdapter_parsesValidPayloadAndRejectsNullOrMalformedValues() {
        val valid = QrScannerCodeAdapter.fromRawQrValue("PUZZLE:S1:T1").parseCode()
        assertTrue(valid is StationCodeParseResult.Valid)
        val parsed = (valid as StationCodeParseResult.Valid).parsed
        assertEquals("S1", parsed.scenarioId)
        assertEquals("T1", parsed.taskId)

        assertTrue(QrScannerCodeAdapter.fromRawQrValue(null).parseCode() is StationCodeParseResult.Invalid)
        assertTrue(QrScannerCodeAdapter.fromRawQrValue("   ").parseCode() is StationCodeParseResult.Invalid)
        assertTrue(QrScannerCodeAdapter.fromRawQrValue("https://example.com").parseCode() is StationCodeParseResult.Invalid)
    }

    @Test
    fun qrAdapterAndManualAdapter_followIdenticalActivationRules() {
        val qrRepo = InMemoryGameRepository()
        val manualRepo = InMemoryGameRepository()
        val scenario = DefaultScenarioFactory.createDefaultScenario()

        val qrEngine = GameEngine(scenario, qrRepo, clock = { 1_000L })
        val manualEngine = GameEngine(scenario, manualRepo, clock = { 1_000L })

        val qrSession = qrEngine.startNewSession()
        val manualSession = manualEngine.startNewSession()

        val qrStart = qrEngine.activateStation(
            qrSession.sessionId,
            QrScannerCodeAdapter.fromRawQrValue("PUZZLE:S1:T1")
        )
        val manualStart = manualEngine.activateStation(
            manualSession.sessionId,
            ManualEntryCodeAdapter("PUZZLE:S1:T1")
        )

        assertEquals(manualStart.success, qrStart.success)
        assertEquals(manualStart.taskId, qrStart.taskId)
        assertEquals(
            TaskStatus.IN_PROGRESS,
            qrEngine.getSessionSnapshot(qrSession.sessionId)!!.progressByTaskId["T1"]?.status
        )

        val lockedQr = qrEngine.activateStation(
            qrSession.sessionId,
            QrScannerCodeAdapter.fromRawQrValue("PUZZLE:S1:T4")
        )
        val lockedManual = manualEngine.activateStation(
            manualSession.sessionId,
            ManualEntryCodeAdapter("PUZZLE:S1:T4")
        )
        assertFalse(lockedQr.success)
        assertEquals(lockedManual.unmetPrerequisites, lockedQr.unmetPrerequisites)
    }
}
