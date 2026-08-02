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

    private val invoiceLabelPatterns = listOf(
        Regex(
            """\brechnungs?\s*[-.]?\s*(?:nummer|nr\.?)""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """\b(?:re|rech)\.?\s*[-.]?\s*nr\.?""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """\bbeleg\s*[-.]?\s*(?:nummer|nr\.?)""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """\bdokument\s*[-.]?\s*(?:nummer|nr\.?)""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """\binvoice\s*(?:number|no\.?|#)""",
            RegexOption.IGNORE_CASE
        )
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

        val invoiceNumber = extractInvoiceNumber(text)
        val invoiceDate = extractDate(text)

        val confidence = calculateConfidence(invoiceNumber, invoiceDate)

        return ExtractionResult(
            invoiceNumber = invoiceNumber,
            invoiceDate = invoiceDate,
            confidence = confidence
        )
    }

    private fun extractInvoiceNumber(fullText: String): String? {
        for (labelPattern in invoiceLabelPatterns) {
            for (labelMatch in labelPattern.findAll(fullText)) {
                val textAfterLabel = fullText
                    .substring(labelMatch.range.last + 1)
                    .take(100)
                val candidate = extractCandidate(textAfterLabel)
                if (candidate != null) {
                    return candidate
                }
            }
        }

        return null
    }

    private fun extractCandidate(textAfterLabel: String): String? {
        val normalized = textAfterLabel
            .trimStart()
            .trimStart(':', '#', '-', '–', '—')
            .trimStart()
            .replace(Regex("""\s*([./_-])\s*"""), "$1")

        val candidate = Regex(
            """^[A-Z0-9][A-Z0-9./_-]{1,30}""",
            RegexOption.IGNORE_CASE
        ).find(normalized)?.value
            ?.trimEnd('.', ',', ';', ':')
            ?: return null

        return candidate.takeIf(::isValidInvoiceNumber)
    }

    private fun isValidInvoiceNumber(candidate: String): Boolean {
        if (candidate.length < 2 || candidate.length > 30) return false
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
