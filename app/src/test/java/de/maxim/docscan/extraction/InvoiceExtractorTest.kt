package de.maxim.docscan.extraction

import de.maxim.docscan.ocr.OcrBounds
import de.maxim.docscan.ocr.OcrResult
import de.maxim.docscan.ocr.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InvoiceExtractorTest {
    private val extractor = InvoiceExtractor()

    @Test
    fun extractsWrittenBelegnummer() {
        assertEquals("4711-AB", extractNumber("Belegnummer: 4711-AB"))
    }

    @Test
    fun extractsBelegNumberFromFollowingLine() {
        assertEquals("B-2026/0815", extractNumber("Beleg-Nr.\nB - 2026 / 0815"))
    }

    @Test
    fun extractsCommonInvoiceLabels() {
        assertEquals("R-12345", extractNumber("Rechnungsnummer R-12345"))
        assertEquals("INV.2026.42", extractNumber("Invoice No.: INV.2026.42"))
    }

    @Test
    fun doesNotTreatDateAsDocumentNumber() {
        assertNull(extractNumber("Belegnummer: 02.08.2026"))
    }

    @Test
    fun extractsNumberBelowLabelFromHeaderTable() {
        val elements = listOf(
            element("Beleg-Nr.", 600, 100, 720, 130),
            element("Datum", 800, 100, 880, 130),
            element("Kunden-Nr.", 1_000, 100, 1_140, 130),
            element("4711", 620, 160, 690, 190),
            element("02.08.2026", 800, 160, 920, 190),
            element("99999", 1_020, 160, 1_100, 190)
        )

        assertEquals(
            "4711",
            extractNumber("Beleg-Nr. Datum Kunden-Nr.\n4711 02.08.2026 99999", elements)
        )
    }

    @Test
    fun combinesSplitLabelForSpatialLookup() {
        val elements = listOf(
            element("Beleg", 600, 100, 670, 130),
            element("Nr.", 680, 100, 720, 130),
            element("A-8150", 610, 160, 700, 190)
        )

        assertEquals("A-8150", extractNumber("Beleg Nr.\nA-8150", elements))
    }

    private fun extractNumber(
        text: String,
        elements: List<TextBlock> = emptyList()
    ): String? {
        return extractor.extract(
            OcrResult(fullText = text, blocks = emptyList(), elements = elements)
        ).invoiceNumber
    }

    private fun element(
        text: String,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ) = TextBlock(
        text = text,
        boundingBox = OcrBounds(left, top, right, bottom)
    )
}
