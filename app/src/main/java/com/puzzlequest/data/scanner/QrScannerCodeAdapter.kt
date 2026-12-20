package com.puzzlequest.data.scanner

import com.google.mlkit.vision.barcode.common.Barcode
import com.puzzlequest.domain.adapter.StationCodeParseResult
import com.puzzlequest.domain.adapter.StationCodeParser
import com.puzzlequest.domain.adapter.StationCodeSource

/**
 * GoF Adapter Pattern — Concrete Adapter for Google ML Kit QR barcode results.
 *
 * Translates ML Kit's [Barcode] output (`rawValue`) into the domain's [StationCodeSource]
 * contract so camera scanning and manual entry share the exact same activation workflow.
 */
class QrScannerCodeAdapter private constructor(
    private val rawQrValue: String?
) : StationCodeSource {

    constructor(barcode: Barcode) : this(barcode.rawValue)

    override fun parseCode(): StationCodeParseResult {
        if (rawQrValue == null) {
            return StationCodeParseResult.Invalid(
                rawCode = "",
                reason = "QR kodundan okunabilir metin alınamadı."
            )
        }
        return StationCodeParser.parse(rawQrValue)
    }

    companion object {
        fun fromRawQrValue(rawValue: String?): QrScannerCodeAdapter {
            return QrScannerCodeAdapter(rawValue)
        }
    }
}
