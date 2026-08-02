package de.maxim.docscan.export

import org.junit.Assert.assertEquals
import org.junit.Test

class FileNameCollisionResolverTest {
    @Test
    fun keepsUnusedFileName() {
        assertEquals(
            "Beleg_4711.pdf",
            createUniqueFileName("Beleg_4711.pdf", emptyList())
        )
    }

    @Test
    fun appendsNextAvailableCopyNumber() {
        assertEquals(
            "Beleg_4711 (3).pdf",
            createUniqueFileName(
                "Beleg_4711.pdf",
                listOf("Beleg_4711.pdf", "Beleg_4711 (2).pdf")
            )
        )
    }

    @Test
    fun comparesNamesCaseInsensitively() {
        assertEquals(
            "SCAN (2).pdf",
            createUniqueFileName("SCAN.pdf", listOf("scan.PDF"))
        )
    }
}
