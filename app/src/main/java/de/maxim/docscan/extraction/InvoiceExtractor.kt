package de.maxim.docscan.extraction

import de.maxim.docscan.ocr.OcrResult
import javax.inject.Inject
import javax.inject.Singleton

data class ExtractionResult(
    val invoiceNumber: String?,
    val invoiceDate: String?,
    val confidence: Float
)

@Singleton
class InvoiceExtractor @Inject constructor() {

    private val datePatterns = listOf(
        Regex("""(\d{2})\.(\d{2})\.(\d{4})"""),
        Regex("""(\d{4})-(\d{2})-(\d{2})"""),
        Regex("""(\d{2})/(\d{2})/(\d{4})"""),
        Regex(
            """(\d{1,2})\.\s*(Januar|Februar|März|April|Mai|Juni|Juli|August|September|Oktober|November|Dezember)\s*(\d{4})""",
            RegexOption.IGNORE_CASE
        )
    )

    private val invoiceKeywords = listOf(
        "rechnungsnummer",
        "rechnung nr",
        "invoice no",
        "invoice number",
        "re.-nr",
        "re-nr",
        "belegnr",
        "beleg-nr",
        "rech.-nr",
        "faktura",
        "rechnungs-nr",
        "rechnungs-nummer"
    )

    private val monthMap = mapOf(
        "januar" to "01",
        "februar" to "02",
        "märz" to "03",
        "april" to "04",
        "mai" to "05",
        "juni" to "06",
        "juli" to "07",
        "august" to "08",
        "september" to "09",
        "oktober" to "10",
        "november" to "11",
        "dezember" to "12"
    )

    fun extract(ocrResult: OcrResult): ExtractionResult {
        val text = ocrResult.fullText
        val lines = text.lines()

        val invoiceNumber = extractInvoiceNumber(text, lines)
        val invoiceDate = extractDate(text)

        val confidence = calculateConfidence(invoiceNumber, invoiceDate)

        return ExtractionResult(
            invoiceNumber = invoiceNumber,
            invoiceDate = invoiceDate,
            confidence = confidence
        )
    }

    private fun extractInvoiceNumber(fullText: String, lines: List<String>): String? {
        val lowerText = fullText.lowercase()

        for (keyword in invoiceKeywords) {
            val keywordIndex = lowerText.indexOf(keyword)
            if (keywordIndex == -1) continue

            // Look for the invoice number after the keyword on the same or next line
            val textAfterKeyword = fullText.substring(keywordIndex + keyword.length).trimStart()

            // Try to find a colon separator followed by the number
            val colonPattern = Regex("""^[:\s]*([A-Z0-9][A-Z0-9\-./]{2,30})""", RegexOption.IGNORE_CASE)
            val colonMatch = colonPattern.find(textAfterKeyword)
            if (colonMatch != null) {
                val candidate = colonMatch.groupValues[1].trim()
                if (isValidInvoiceNumber(candidate)) {
                    return candidate
                }
            }

            // Try to find the number on the next line
            val keywordLine = findLineContaining(lines, keyword)
            if (keywordLine != null) {
                val lineIndex = lines.indexOfFirst { it.lowercase().contains(keyword) }
                if (lineIndex >= 0 && lineIndex + 1 < lines.size) {
                    val nextLine = lines[lineIndex + 1].trim()
                    if (isValidInvoiceNumber(nextLine)) {
                        return nextLine
                    }
                    // Extract first token from next line
                    val firstToken = nextLine.split(Regex("\\s+")).firstOrNull()
                    if (firstToken != null && isValidInvoiceNumber(firstToken)) {
                        return firstToken
                    }
                }

                // Also look for the number on the same line after the keyword
                val sameLineAfterKeyword = keywordLine.lowercase().substringAfter(keyword).trim()
                    .trimStart(':', ' ')
                if (sameLineAfterKeyword.isNotEmpty()) {
                    val firstToken = sameLineAfterKeyword.split(Regex("\\s+")).firstOrNull()
                    if (firstToken != null && isValidInvoiceNumber(firstToken)) {
                        return firstToken
                    }
                }
            }
        }

        return null
    }

    private fun findLineContaining(lines: List<String>, keyword: String): String? {
        return lines.firstOrNull { it.lowercase().contains(keyword) }
    }

    private fun isValidInvoiceNumber(candidate: String): Boolean {
        if (candidate.length < 3 || candidate.length > 30) return false
        // Must contain at least one digit
        if (!candidate.any { it.isDigit() }) return false
        // Should not look like a date
        if (datePatterns.any { it.containsMatchIn(candidate) }) return false
        // Should contain alphanumeric characters
        return candidate.matches(Regex("[A-Z0-9][A-Z0-9\\-./_ ]{1,29}", RegexOption.IGNORE_CASE))
    }

    private fun extractDate(fullText: String): String? {
        // Try dd.MM.yyyy
        datePatterns[0].find(fullText)?.let { match ->
            val (day, month, year) = match.destructured
            return normalizeDate(year, month, day)
        }

        // Try yyyy-MM-dd
        datePatterns[1].find(fullText)?.let { match ->
            val (year, month, day) = match.destructured
            return normalizeDate(year, month, day)
        }

        // Try dd/MM/yyyy
        datePatterns[2].find(fullText)?.let { match ->
            val (day, month, year) = match.destructured
            return normalizeDate(year, month, day)
        }

        // Try German long-form date: "01. März 2026"
        datePatterns[3].find(fullText)?.let { match ->
            val (day, monthName, year) = match.destructured
            val monthNumber = monthMap[monthName.lowercase()] ?: return@let
            return normalizeDate(year, monthNumber, day.padStart(2, '0'))
        }

        return null
    }

    private fun normalizeDate(year: String, month: String, day: String): String {
        return "$year-${month.padStart(2, '0')}-${day.padStart(2, '0')}"
    }

    private fun calculateConfidence(invoiceNumber: String?, invoiceDate: String?): Float {
        return when {
            invoiceNumber != null && invoiceDate != null -> 0.9f
            invoiceNumber != null || invoiceDate != null -> 0.5f
            else -> 0.1f
        }
    }
}
