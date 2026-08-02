package de.maxim.docscan.extraction

import de.maxim.docscan.ocr.OcrResult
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

    private fun extractNumber(text: String): String? {
        return extractor.extract(OcrResult(fullText = text, blocks = emptyList())).invoiceNumber
    }
}
