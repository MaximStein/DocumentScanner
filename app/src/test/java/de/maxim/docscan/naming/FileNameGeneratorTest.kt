package de.maxim.docscan.naming

import org.junit.Assert.assertEquals
import org.junit.Test

class FileNameGeneratorTest {
    private val generator = FileNameGenerator()

    @Test
    fun defaultNameStartsWithDocumentNumber() {
        assertEquals(
            "DOK-2026-123_2026-03-25.pdf",
            generator.generateFileName(
                date = "2026-03-25",
                invoiceNumber = "DOK-2026-123"
            )
        )
    }
}
